package com.kcube.md.export;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.preview.ExportedBody;
import com.kcube.md.preview.MarkdownBrowser;

/**
 * Markdown 문서를 스타일·이미지·다이어그램·수식 글꼴까지 담은 HTML 파일 하나로 내보낸다.
 * <p>
 * 본문은 JS 뷰어가 렌더링하고({@link MarkdownBrowser#exportBody}), 여기서는 번들의 CSS 와 로컬 이미지를 넣어 완성한다.
 */
public final class HtmlExporter {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(HtmlExporter.class);

	/** 내보낸 파일에 넣을 CSS (적용 순서대로) */
	private static final String[] STYLES = { "css/bootstrap.css", "css/default.min.css", "css/MarkDownViewer.css",
			"css/viewer.css", "css/export.css" };

	/** KaTeX CSS 의 글꼴 주소. 번들에는 woff2 만 있으므로 뒤의 woff·ttf 는 함께 걷어 낸다. */
	private static final Pattern KATEX_FONT = Pattern.compile(
			"url\\((fonts/[\\w-]+\\.woff2)\\) format\\(\"woff2\"\\)(?:,url\\([^)]*\\) format\\(\"\\w+\"\\))*");

	/** 넣을 수 있는 이미지 확장자와 MIME 타입 */
	private static final Map<String, String> IMAGE_TYPES = Map.of("png", "image/png", "jpg", "image/jpeg", "jpeg",
			"image/jpeg", "gif", "image/gif", "svg", "image/svg+xml", "webp", "image/webp", "bmp", "image/bmp", "ico",
			"image/x-icon", "avif", "image/avif");

	private HtmlExporter() {
	}

	/**
	 * 문서를 HTML 파일로 내보낸다. UI 스레드에서 호출해야 하며, 결과도 UI 스레드에서 완료된다.
	 *
	 * @param browser      렌더링에 쓸 미리보기 브라우저
	 * @param markdown     Markdown 원문
	 * @param baseUri      md 파일 폴더 URI (없으면 빈 문자열)
	 * @param defaultTitle 문서에 h1 이 없을 때 쓸 제목
	 * @param target       저장할 파일 (있으면 덮어쓴다)
	 * @return 저장한 파일. 렌더링이나 저장에 실패하면 예외로 완료된다
	 */
	public static CompletableFuture<Path> export(MarkdownBrowser browser, String markdown, String baseUri,
			String defaultTitle, Path target) {
		return browser.exportBody(markdown, baseUri, false).thenApply(body -> {
			try {
				return Files.writeString(target, toDocument(body, defaultTitle), StandardCharsets.UTF_8);
			} catch (IOException e) {
				throw new UncheckedIOException(e);
			}
		});
	}

	/**
	 * 클립보드에 넣을 서식 있는 HTML 을 만든다. 서식은 태그에 직접 들어 있고 로컬 이미지와 다이어그램은 data URI 다.
	 * UI 스레드에서 호출해야 하며, 결과도 UI 스레드에서 완료된다.
	 *
	 * @param browser  렌더링에 쓸 미리보기 브라우저
	 * @param markdown Markdown 원문
	 * @param baseUri  md 파일 폴더 URI (없으면 빈 문자열)
	 * @return HTML 조각. 렌더링에 실패하면 예외로 완료된다
	 */
	public static CompletableFuture<String> richText(MarkdownBrowser browser, String markdown, String baseUri) {
		// charset 을 밝히지 않으면 macOS 의 일부 프로그램이 한글을 잘못 읽는다
		return browser.exportBody(markdown, baseUri, true)
				.thenApply(body -> "<meta charset=\"utf-8\"><div style=\"font-family:-apple-system,'Segoe UI','Malgun Gothic',"
						+ "'Apple SD Gothic Neo',sans-serif;font-size:11pt;line-height:1.6;color:#1f2328;\">" + embedImages(body)
						+ "</div>");
	}

	/**
	 * 본문에 스타일과 이미지를 넣어 HTML 문서를 완성한다.
	 *
	 * @param body         JS 가 만든 본문
	 * @param defaultTitle 본문에 h1 이 없을 때 쓸 제목
	 * @return HTML 문서
	 * @throws IOException 번들의 CSS 를 읽을 수 없는 경우
	 */
	private static String toDocument(ExportedBody body, String defaultTitle) throws IOException {
		StringBuilder css = new StringBuilder();
		for (String style : STYLES) {
			css.append(readText(style)).append('\n');
		}
		// 부트스트랩의 인쇄 규칙은 배경색을 지우고 링크마다 주소를 덧붙이며, 글꼴 파일은 번들에 없다
		String styles = removeBlocks(removeBlocks(css.toString(), "@media print {\n  * {"), "@font-face");
		if (body.html().contains("class=\"katex")) {
			styles = katexStyles() + '\n' + styles;
		}
		String title = body.title().isBlank() ? defaultTitle : body.title();
		return "<!DOCTYPE html>\n<html>\n<head>\n<meta charset=\"UTF-8\">\n"
				+ "<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n"
				+ "<meta name=\"generator\" content=\"KCube Markdown Viewer\">\n"
				+ "<title>" + escape(title) + "</title>\n<style>\n" + styles + "</style>\n</head>\n<body>\n"
				+ "<div class=\"MarkDownViewer\">\n" + embedImages(body) + "</div>\n</body>\n</html>\n";
	}

	/**
	 * 글꼴 파일을 data URI 로 넣은 KaTeX CSS 를 만든다.
	 *
	 * @return KaTeX CSS
	 * @throws IOException 번들 파일을 읽을 수 없는 경우
	 */
	private static String katexStyles() throws IOException {
		Matcher m = KATEX_FONT.matcher(readText("katex/katex.min.css"));
		StringBuilder sb = new StringBuilder();
		while (m.find()) {
			String data = Base64.getEncoder().encodeToString(read("katex/" + m.group(1)));
			m.appendReplacement(sb, Matcher.quoteReplacement("url(data:font/woff2;base64," + data + ") format(\"woff2\")"));
		}
		return m.appendTail(sb).toString();
	}

	/**
	 * CSS 에서 주어진 글자로 시작하는 블록을 중괄호 짝에 맞춰 모두 지운다.
	 *
	 * @param css   CSS
	 * @param start 블록의 시작 글자
	 * @return 블록을 지운 CSS
	 */
	private static String removeBlocks(String css, String start) {
		StringBuilder sb = new StringBuilder(css);
		int from = sb.indexOf(start);
		while (from >= 0) {
			int pos = sb.indexOf("{", from);
			int depth = 0;
			while (pos >= 0 && pos < sb.length()) {
				char c = sb.charAt(pos++);
				if (c == '{') {
					depth++;
				} else if (c == '}' && --depth == 0) {
					break;
				}
			}
			if (pos < 0) {
				break;
			}
			sb.delete(from, pos);
			from = sb.indexOf(start, from);
		}
		return sb.toString();
	}

	/**
	 * 본문의 이미지 자리 표시 이름을 data URI 로 바꾼다. 읽을 수 없는 이미지는 원래 src 로 되돌린다.
	 *
	 * @param body JS 가 만든 본문
	 * @return 이미지를 넣은 본문 HTML
	 */
	private static String embedImages(ExportedBody body) {
		Matcher m = Pattern.compile("\"" + Pattern.quote(body.token()) + "-(\\d+)\"").matcher(body.html());
		StringBuilder sb = new StringBuilder();
		while (m.find()) {
			int index = Integer.parseInt(m.group(1));
			String data = imageData(body.imageUrls().get(index));
			String src = data == null ? escape(body.imageSources().get(index)) : data;
			m.appendReplacement(sb, Matcher.quoteReplacement('"' + src + '"'));
		}
		return m.appendTail(sb).toString();
	}

	/**
	 * 이미지 파일을 data URI 로 읽는다.
	 *
	 * @param url 이미지 file: 주소 (뒤에 ?쿼리나 #조각이 붙을 수 있다)
	 * @return data URI. 지원하지 않는 형식이거나 읽을 수 없으면 null
	 */
	private static String imageData(String url) {
		try {
			Path path = Path.of(URI.create(url.replaceFirst("[?#].*$", "")));
			String name = path.getFileName().toString().toLowerCase(Locale.ROOT);
			String type = IMAGE_TYPES.get(name.substring(name.lastIndexOf('.') + 1));
			if (type == null) {
				return null;
			}
			return "data:" + type + ";base64," + Base64.getEncoder().encodeToString(Files.readAllBytes(path));
		} catch (IOException | RuntimeException e) {
			if (_log.isWarnEnabled()) {
				_log.warn("Failed to embed image {}: {}", url, e.toString());
			}
			return null;
		}
	}

	/**
	 * @param text 텍스트
	 * @return HTML 텍스트·속성값에 넣을 수 있게 이스케이프한 문자열
	 */
	private static String escape(String text) {
		return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
	}

	/**
	 * @param path web/ 아래 경로
	 * @return UTF-8 텍스트 (줄 끝은 \n 으로 맞춘다)
	 * @throws IOException 읽을 수 없는 경우
	 */
	private static String readText(String path) throws IOException {
		return new String(read(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
	}

	/**
	 * 번들의 web/ 리소스를 읽는다.
	 *
	 * @param path web/ 아래 경로
	 * @return 파일 내용
	 * @throws IOException 읽을 수 없는 경우
	 */
	private static byte[] read(String path) throws IOException {
		Bundle bundle = FrameworkUtil.getBundle(HtmlExporter.class);
		URL entry = bundle.getEntry("web/" + path);
		if (entry == null) {
			throw new IOException("Missing viewer resource: " + path);
		}
		try (InputStream in = entry.openStream()) {
			return in.readAllBytes();
		}
	}
}

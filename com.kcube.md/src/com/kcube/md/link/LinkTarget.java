package com.kcube.md.link;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemNotFoundException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * 링크 주소가 가리키는 대상.
 *
 * @param kind     종류
 * @param url      링크 주소 (문서에 적힌 값 그대로)
 * @param path     {@link Kind#FILE} 이면 가리키는 파일, 아니면 null
 * @param fragment {@code #} 뒤의 조각 (디코딩한 값, 없으면 빈 문자열)
 */
public record LinkTarget(Kind kind, String url, Path path, String fragment) {

	/** 주소의 스킴 (http: 등) */
	private static final Pattern SCHEME = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*:.*", Pattern.DOTALL);

	/** 시스템 기본 프로그램으로 여는 주소 */
	private static final Pattern WEB = Pattern.compile("(?i)^(?:https?://|mailto:).*", Pattern.DOTALL);

	/**
	 * 링크 종류.
	 */
	public enum Kind {
		/** 웹 주소·메일 */
		WEB,
		/** 로컬 파일이나 폴더 */
		FILE,
		/** 같은 문서 안의 자리 (#이름) */
		ANCHOR,
		/** 열 수 없는 주소 */
		OTHER
	}

	/**
	 * 링크 주소를 해석한다.
	 *
	 * @param folder 링크를 적은 문서의 폴더 (모르면 null)
	 * @param url    링크 주소 (null 허용)
	 * @return 링크 대상
	 */
	public static LinkTarget of(Path folder, String url) {
		String text = url == null ? "" : url.strip();
		int hash = text.indexOf('#');
		String fragment = hash < 0 ? "" : decode(text.substring(hash + 1));
		if (hash == 0) {
			return new LinkTarget(Kind.ANCHOR, text, null, fragment);
		}
		if (WEB.matcher(text).matches()) {
			return new LinkTarget(Kind.WEB, text, null, fragment);
		}
		Path path = path(folder, hash < 0 ? text : text.substring(0, hash));
		return new LinkTarget(path == null ? Kind.OTHER : Kind.FILE, text, path, fragment);
	}

	/**
	 * @param folder  기준 폴더 (모르면 null)
	 * @param address 조각을 뺀 주소
	 * @return 가리키는 파일. 로컬 파일 주소가 아니거나 해석할 수 없으면 null
	 */
	private static Path path(Path folder, String address) {
		int query = address.indexOf('?');
		String encoded = query < 0 ? address : address.substring(0, query);
		if (encoded.isEmpty()) {
			return null;
		}
		try {
			if (encoded.toLowerCase(Locale.ROOT).startsWith("file:")) {
				return filePath(encoded.substring("file:".length()));
			}
			if (folder == null || encoded.startsWith("//") || SCHEME.matcher(encoded).matches()) {
				return null;
			}
			return folder.resolve(decode(encoded)).normalize();
		} catch (URISyntaxException | IllegalArgumentException | FileSystemNotFoundException e) {
			return null;
		}
	}

	/**
	 * @param rest {@code file:} 뒤의 주소
	 * @return 파일 경로
	 * @throws URISyntaxException 주소를 해석할 수 없는 경우
	 */
	private static Path filePath(String rest) throws URISyntaxException {
		String host = null;
		String path = rest;
		if (rest.startsWith("//")) {
			int slash = rest.indexOf('/', 2);
			host = slash < 0 ? rest.substring(2) : rest.substring(2, slash);
			path = slash < 0 ? "/" : rest.substring(slash);
		}
		// 인코딩되지 않은 채로 온 글자([ ] 등)도 받도록, 풀었다가 다시 만든다
		URI uri = new URI("file", host == null || host.isEmpty() || "localhost".equals(host) ? null : host, decode(path), null);
		return Paths.get(uri).normalize();
	}

	/**
	 * URL 인코딩({@code %EA%B0%80})을 푼다. 잘못된 표기는 그대로 둔다.
	 *
	 * @param text 주소
	 * @return 푼 값
	 */
	static String decode(String text) {
		if (text.indexOf('%') < 0) {
			return text;
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		for (int i = 0; i < bytes.length; i++) {
			int high = bytes[i] == '%' && i + 2 < bytes.length ? Character.digit(bytes[i + 1], 16) : -1;
			int low = high < 0 ? -1 : Character.digit(bytes[i + 2], 16);
			if (low < 0) {
				out.write(bytes[i]);
			} else {
				out.write(high * 16 + low);
				i += 2;
			}
		}
		return out.toString(StandardCharsets.UTF_8);
	}

	/**
	 * 파일 이름을 링크 주소에 쓸 수 있게 바꾼다. 한글은 읽기 쉽도록 그대로 둔다.
	 *
	 * @param name   파일 이름
	 * @param angled 꺾쇠 안에 쓰면 true
	 * @return 주소에 넣을 이름
	 */
	public static String encode(String name, boolean angled) {
		String encoded = name.replace("%", "%25").replace("#", "%23").replace("?", "%3F").replace("<", "%3C")
				.replace(">", "%3E");
		return angled ? encoded : encoded.replace(" ", "%20").replace("(", "%28").replace(")", "%29");
	}
}

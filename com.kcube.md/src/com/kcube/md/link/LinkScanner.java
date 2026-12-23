package com.kcube.md.link;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.kcube.md.util.BlockScanner;
import com.kcube.md.util.BlockScanner.Block;
import com.kcube.md.util.BlockScanner.View;

/**
 * Markdown 원문에서 링크와 이미지를 찾는다: <code>[글](주소)</code>, <code>![대체글](주소)</code>, 참조 정의
 * <code>[참조]: 주소</code>. 코드·수식·HTML 안은 건너뛴다. 표시 글이 여러 줄에 걸친 링크는 찾지 않는다.
 */
public final class LinkScanner {

	/** 줄바꿈 */
	private static final Pattern LINE_BREAK = Pattern.compile("\\r\\n|\\r|\\n");

	/** 링크 제목 ("...", '...', (...)) */
	private static final String TITLE = "(?:[ \\t]+(?:\"(?:[^\"\\\\]++|\\\\.)*+\"|'(?:[^'\\\\]++|\\\\.)*+'|\\((?:[^()\\\\]++|\\\\.)*+\\)))?";

	/** {@code (} 뒤의 주소와 제목. 그룹 1 은 꺾쇠로 감싼 주소, 그룹 2 는 그냥 쓴 주소 */
	private static final Pattern TARGET = Pattern.compile("[ \\t]*(?:<((?:[^<>\\\\]++|\\\\.)*+)>"
			+ "|((?:[^\\s()\\\\]++|\\\\.|\\((?:[^\\s()\\\\]++|\\\\.)*+\\))*+))" + TITLE + "[ \\t]*\\)");

	/** 참조 정의. 그룹은 {@link #TARGET} 과 같다 */
	private static final Pattern DEFINITION = Pattern.compile("[ \\t>]*\\[(?!\\^)(?:[^\\[\\]\\\\]++|\\\\.)++\\]:[ \\t]*"
			+ "(?:<([^<>]*+)>|([^\\s<]\\S*+))" + TITLE + "[ \\t]*");

	/** 문법을 해석하지 않는 인라인: 코드, HTML 주석 */
	private static final Pattern OPAQUE = Pattern.compile("(?<![\\\\`])(`+)(?!`).+?(?<!`)\\1(?!`)|<!--.*?-->");

	/** 이스케이프한 문장부호 */
	private static final Pattern ESCAPE = Pattern.compile("\\\\(\\p{Punct})");

	private LinkScanner() {
	}

	/**
	 * @param text Markdown 원문
	 * @return 문서 순서의 링크 목록
	 */
	public static List<MarkdownLink> scan(String text) {
		List<MarkdownLink> links = new ArrayList<>();
		List<String> lines = new ArrayList<>();
		List<Integer> offsets = new ArrayList<>();
		Matcher m = LINE_BREAK.matcher(text);
		int from = 0;
		while (m.find()) {
			lines.add(text.substring(from, m.start()));
			offsets.add(from);
			from = m.end();
		}
		lines.add(text.substring(from));
		offsets.add(from);
		BlockScanner scanner = new BlockScanner(lines);
		boolean code = false;
		for (int i = 0; i < lines.size(); i++) {
			int next = scanner.skipOpaque(i);
			if (next > i) {
				i = next - 1;
				code = false;
				continue;
			}
			String line = lines.get(i);
			if (!line.contains("](") && !line.contains("]:")) {
				code &= line.isBlank() || line.startsWith(" ") || line.startsWith("\t");
				continue;
			}
			code = isIndentedCode(lines, scanner, i, code);
			if (!code) {
				scanLine(line, offsets.get(i), links);
			}
		}
		return links;
	}

	/**
	 * 들여쓴 코드 블록의 줄인지 본다. 문단에 바로 이어진 줄은 들여써도 코드가 아니다.
	 *
	 * @param lines   원문 줄 목록
	 * @param scanner 블록 해석기
	 * @param line    줄 번호
	 * @param code    앞에서 코드 블록이 이어지고 있으면 true
	 * @return 코드 블록이면 true
	 */
	private static boolean isIndentedCode(List<String> lines, BlockScanner scanner, int line, boolean code) {
		Block block = scanner.open(line);
		if (block.view().indent() < BlockScanner.CODE_INDENT) {
			return false;
		}
		if (code || line == 0) {
			return true;
		}
		View above = scanner.strip(line - 1, block.containers());
		return above == null || above.start() >= lines.get(line - 1).length()
				|| above.indent() >= BlockScanner.CODE_INDENT;
	}

	/**
	 * 한 줄에서 링크를 찾는다.
	 *
	 * @param line   줄
	 * @param offset 줄의 문서 안 위치
	 * @param links  찾은 링크를 넣을 목록
	 */
	private static void scanLine(String line, int offset, List<MarkdownLink> links) {
		String masked = OPAQUE.matcher(line).replaceAll(r -> " ".repeat(r.group().length()));
		Matcher definition = DEFINITION.matcher(masked);
		if (definition.matches()) {
			int start = masked.indexOf('[');
			links.add(link(line, offset, start, definition.end(), definition, false));
			return;
		}
		for (int at = masked.indexOf("]("); at >= 0; at = masked.indexOf("](", at + 1)) {
			int open = isEscaped(masked, at) ? -1 : openBracket(masked, at);
			Matcher target = TARGET.matcher(masked).region(at + 2, masked.length());
			if (open >= 0 && target.lookingAt()) {
				boolean image = open > 0 && masked.charAt(open - 1) == '!' && !isEscaped(masked, open - 1);
				links.add(link(line, offset, image ? open - 1 : open, target.end(), target, image));
			}
		}
	}

	/**
	 * @param line   줄
	 * @param offset 줄의 문서 안 위치
	 * @param start  링크가 시작하는 줄 안 위치
	 * @param end    링크가 끝나는 줄 안 위치
	 * @param target 주소를 찾은 매처
	 * @param image  이미지면 true
	 * @return 링크
	 */
	private static MarkdownLink link(String line, int offset, int start, int end, Matcher target, boolean image) {
		int group = target.group(1) != null ? 1 : 2;
		int from = target.start(group);
		int length = target.end(group) - from;
		String url = ESCAPE.matcher(line.substring(from, from + length)).replaceAll("$1").replace("&amp;", "&");
		return new MarkdownLink(offset + start, end - start, offset + from, length, url, image);
	}

	/**
	 * 닫는 대괄호의 짝을 찾는다.
	 *
	 * @param line  줄
	 * @param close 닫는 대괄호 위치
	 * @return 여는 대괄호 위치. 없으면 -1
	 */
	private static int openBracket(String line, int close) {
		int depth = 0;
		for (int i = close - 1; i >= 0; i--) {
			char c = line.charAt(i);
			if (c == ']' && !isEscaped(line, i)) {
				depth++;
			} else if (c == '[' && !isEscaped(line, i) && depth-- == 0) {
				return i;
			}
		}
		return -1;
	}

	/**
	 * @param line 줄
	 * @param at   글자 위치
	 * @return 앞의 역슬래시로 이스케이프된 글자면 true
	 */
	private static boolean isEscaped(String line, int at) {
		int count = 0;
		while (at - count > 0 && line.charAt(at - count - 1) == '\\') {
			count++;
		}
		return count % 2 == 1;
	}
}

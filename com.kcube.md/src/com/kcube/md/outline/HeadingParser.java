package com.kcube.md.outline;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.kcube.md.util.BlockScanner;
import com.kcube.md.util.BlockScanner.Block;
import com.kcube.md.util.HtmlTags;

/**
 * Markdown 원문에서 헤딩(ATX {@code # 제목}, Setext {@code ===}/{@code ---} 밑줄)을 찾는다. Outline 은 트리로, 링크
 * 이동은 인용·목록 안의 헤딩까지 포함한 목록으로 쓴다.
 * <p>
 * 렌더링은 JS(markdown-it)가 하므로 여기서는 가볍게 해석한다. 펜스 코드·수식·HTML 블록 안은 건너뛴다.
 * 줄 번호는 markdown-it 토큰의 map[0] 과 같은 기준(0 부터)이라 Preview 의 data-line 과 맞는다.
 */
public final class HeadingParser {

	/** ATX 헤딩: 들여쓰기 3칸 이하, # 1~6 개 뒤 공백 또는 줄 끝 */
	private static final Pattern ATX = Pattern.compile("^ {0,3}(#{1,6})(?:[ \\t]+(.*?))?[ \\t]*$");

	/** ATX 헤딩 끝의 닫는 # (앞에 공백 필요) */
	private static final Pattern ATX_CLOSING = Pattern.compile("(?:^|[ \\t]+)#+$");

	/** Setext 밑줄 */
	private static final Pattern SETEXT = Pattern.compile("^ {0,3}(=+|-+)[ \\t]*$");

	/** 구분선 (-, *, _ 가 3개 이상) */
	private static final Pattern RULE = Pattern.compile("^ {0,3}([-*_])[ \\t]*(?:\\1[ \\t]*){2,}$");

	/** 인용·목록 안의 ATX 헤딩일 수 있는 줄 */
	private static final Pattern NESTED_ATX = Pattern
			.compile("^[ \\t]*(?:(?:>|[-*+](?=[ \\t])|\\d{1,9}[.)](?=[ \\t]))[ \\t]*)*#{1,6}(?:[ \\t].*)?$");

	/** 문단이 아닌 블록 시작 (인용, 목록, 표) */
	private static final Pattern NON_PARAGRAPH = Pattern.compile("^ {0,3}(?:>|[-*+][ \\t]|\\d{1,9}[.)][ \\t]|\\|)");

	/** 빈 줄 없이도 앞 문단을 끝내는 줄 (인용, 내용이 있는 글머리 목록과 1번 목록) */
	private static final Pattern INTERRUPT = Pattern.compile("^ {0,3}(?:>|(?:[-*+]|0*1[.)])[ \\t]+\\S)");

	/** 인라인 링크/이미지: [텍스트](url) → 텍스트 */
	private static final Pattern LINK = Pattern.compile("!?\\[([^\\]]*)\\]\\([^)]*\\)");

	/** 강조·코드 표시 문자 */
	private static final Pattern EMPHASIS = Pattern.compile("(\\*\\*|__|\\*|`|~~)");

	/**
	 * 원문에서 찾은 헤딩.
	 *
	 * @param level  헤딩 수준 (1~6)
	 * @param text   헤딩 원문 (인라인 문법 포함, 닫는 # 제외)
	 * @param line   원본 줄 번호 (0 부터)
	 * @param nested 인용이나 목록 안에 있으면 true
	 */
	public record Source(int level, String text, int line, boolean nested) {
	}

	private HeadingParser() {
	}

	/**
	 * 원문에서 헤딩 트리를 만든다. 인용·목록 안의 헤딩은 문서의 뼈대가 아니므로 뺀다.
	 *
	 * @param markdown Markdown 원문 (null 허용)
	 * @return 최상위 헤딩 목록 (수준이 더 낮은 헤딩은 앞선 상위 헤딩의 자식이 된다)
	 */
	public static List<MarkdownHeading> parse(String markdown) {
		List<MarkdownHeading> roots = new ArrayList<>();
		Deque<MarkdownHeading> stack = new ArrayDeque<>();
		for (Source heading : scan(markdown)) {
			if (!heading.nested()) {
				add(roots, stack, new MarkdownHeading(heading.level(), clean(heading.text()), heading.line()));
			}
		}
		return roots;
	}

	/**
	 * 원문에서 헤딩을 모두 찾는다.
	 *
	 * @param markdown Markdown 원문 (null 허용)
	 * @return 문서 순서의 헤딩 목록 (인용·목록 안의 ATX 헤딩 포함)
	 */
	public static List<Source> scan(String markdown) {
		List<Source> found = new ArrayList<>();
		if (markdown == null || markdown.isEmpty()) {
			return found;
		}
		List<String> lines = Arrays.asList(markdown.split("\\r\\n|\\r|\\n", -1));
		BlockScanner scanner = new BlockScanner(lines);
		int paragraphStart = -1;
		// 인용·목록·표 바로 뒤에 빈 줄 없이 이어진 글은 그 블록에 속하므로 새 문단이 아니다
		boolean attached = false;
		StringBuilder paragraph = new StringBuilder();
		for (int i = 0; i < lines.size(); i++) {
			int next = scanner.skipOpaque(i);
			if (next > i) {
				i = next - 1;
				paragraphStart = -1;
				attached = false;
				continue;
			}
			String line = lines.get(i);
			if (line.isBlank()) {
				paragraphStart = -1;
				attached = false;
				continue;
			}
			if (paragraphStart >= 0 && SETEXT.matcher(line).matches()) {
				int level = line.trim().charAt(0) == '=' ? 1 : 2;
				found.add(new Source(level, paragraph.toString(), paragraphStart, false));
				paragraphStart = -1;
				continue;
			}
			if (RULE.matcher(line).matches()) {
				paragraphStart = -1;
				attached = false;
				continue;
			}
			Source heading = atx(line, i, false);
			if (heading == null && NESTED_ATX.matcher(line).matches()) {
				Block block = scanner.open(i);
				if (!block.containers().isEmpty() && block.view().indent() < BlockScanner.CODE_INDENT) {
					heading = atx(line.substring(block.view().start()), i, true);
				}
			}
			if (heading != null) {
				found.add(heading);
				paragraphStart = -1;
				attached = false;
				continue;
			}
			if (paragraphStart >= 0 && !INTERRUPT.matcher(line).find()) {
				paragraph.append(' ').append(line.trim());
			} else if (NON_PARAGRAPH.matcher(line).find()) {
				paragraphStart = -1;
				attached = true;
			} else if (!attached && !line.startsWith("    ") && !line.startsWith("\t")) {
				paragraphStart = i;
				paragraph.setLength(0);
				paragraph.append(line.trim());
			}
		}
		return found;
	}

	/**
	 * @param text   줄 (인용·목록 표시 제외)
	 * @param line   원본 줄 번호 (0 부터)
	 * @param nested 인용이나 목록 안에 있으면 true
	 * @return ATX 헤딩. 아니면 null
	 */
	private static Source atx(String text, int line, boolean nested) {
		Matcher m = ATX.matcher(text);
		if (!m.matches()) {
			return null;
		}
		String title = m.group(2) == null ? "" : ATX_CLOSING.matcher(m.group(2)).replaceFirst("");
		return new Source(m.group(1).length(), title, line, nested);
	}

	/**
	 * 헤딩을 수준에 맞는 위치에 넣는다.
	 *
	 * @param roots   최상위 헤딩 목록
	 * @param stack   현재 경로의 헤딩 스택 (맨 위가 가장 깊은 헤딩)
	 * @param heading 새 헤딩
	 */
	private static void add(List<MarkdownHeading> roots, Deque<MarkdownHeading> stack, MarkdownHeading heading) {
		while (!stack.isEmpty() && stack.peek().getLevel() >= heading.getLevel()) {
			stack.pop();
		}
		if (stack.isEmpty()) {
			roots.add(heading);
		} else {
			stack.peek().addChild(heading);
		}
		stack.push(heading);
	}

	/**
	 * 표시용으로 HTML 태그와 링크·강조·코드 표시를 걷어 낸다.
	 *
	 * @param text 헤딩 원문
	 * @return 정리된 텍스트
	 */
	private static String clean(String text) {
		String result = LINK.matcher(HtmlTags.strip(text)).replaceAll("$1");
		result = EMPHASIS.matcher(result).replaceAll("");
		return result.trim();
	}
}

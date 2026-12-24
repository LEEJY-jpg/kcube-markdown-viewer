package com.kcube.md.link;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.kcube.md.link.HeadingAnchors.Anchor;
import com.kcube.md.util.BlockScanner;
import com.kcube.md.util.HtmlTags;

/**
 * 헤딩으로 가는 링크 목록(목차)을 만들고, 이미 넣은 목차를 새로 고친다.
 * <p>
 * 목차는 {@code <!-- toc -->} 와 {@code <!-- tocstop -->} 사이에 둔다. markdown-toc 등 다른 도구와 같은 표시이고 화면에는
 * 보이지 않는다.
 */
public final class TableOfContents {

	/** 목차 시작 표시 */
	private static final String START = "<!-- toc -->";

	/** 목차 끝 표시 */
	private static final String STOP = "<!-- tocstop -->";

	/** 목차 시작 표시로 보는 줄 */
	private static final Pattern START_LINE = Pattern.compile("(?i) {0,3}<!--\\s*toc\\s*-->\\s*");

	/** 목차 끝 표시로 보는 줄 */
	private static final Pattern STOP_LINE = Pattern.compile("(?i) {0,3}<!--\\s*(?:tocstop|/toc)\\s*-->\\s*");

	/** 끝 표시가 없을 때 목차의 일부로 보는 줄 */
	private static final Pattern ENTRY = Pattern.compile("\\s*(?:[-*+]|\\d+[.)])\\s+\\[.*\\]\\(#.*\\)\\s*");

	/** 인라인 코드 */
	private static final Pattern CODE = Pattern.compile("(`+)(?!`)(.+?)(?<!`)\\1(?!`)");

	/** 이미지와 각주 표시. 목차에는 넣지 않는다 */
	private static final Pattern DROPPED = Pattern.compile("!\\[[^\\]]*\\]\\([^)]*\\)|\\[\\^[^\\]]*\\]");

	/** 링크. 링크 안에 링크를 넣을 수 없으므로 글만 남긴다 */
	private static final Pattern LINK = Pattern.compile("\\[([^\\]]*)\\](?:\\([^)]*\\)|\\[[^\\]]*\\])");

	/** 목차 링크를 끊을 수 있는 대괄호 */
	private static final Pattern BRACKET = Pattern.compile("(?<!\\\\)[\\[\\]]");

	private TableOfContents() {
	}

	/**
	 * 문서에 목차가 있으면 새로 고치고, 없으면 커서 아래에 넣는다. 목차에는 그 아래의 헤딩만 들어간다.
	 *
	 * @param lines 원문 줄 목록 (줄바꿈 문자 제외)
	 * @param caret 커서가 있는 줄 번호
	 * @return 바꾼 줄 목록. 넣을 헤딩이 없으면 null
	 */
	public static List<String> update(List<String> lines, int caret) {
		BlockScanner scanner = new BlockScanner(lines);
		int start = find(lines, scanner, 0, START_LINE);
		if (start >= 0) {
			return replace(lines, start, end(lines, scanner, start));
		}
		int line = 0;
		// 커서가 있는 문단이나 코드 블록을 가르지 않도록 그 뒤의 빈 줄까지 내려간다
		while (line < lines.size() && (line < caret || !lines.get(line).isBlank())) {
			line = Math.max(line + 1, scanner.skipOpaque(line));
		}
		List<String> padded = new ArrayList<>(lines.subList(0, line));
		if (line > 0 && !lines.get(line - 1).isBlank()) {
			padded.add("");
		}
		int at = padded.size();
		padded.add(START);
		List<String> rest = lines.subList(Math.min(line + 1, lines.size()), lines.size());
		if (!rest.isEmpty() && !rest.get(0).isBlank()) {
			padded.add("");
		}
		padded.addAll(rest);
		return replace(padded, at, at + 1);
	}

	/**
	 * 문서에 있는 목차만 새로 고친다.
	 *
	 * @param lines 원문 줄 목록 (줄바꿈 문자 제외)
	 * @return 바꾼 줄 목록. 목차가 없거나 넣을 헤딩이 없으면 받은 목록 그대로
	 */
	public static List<String> refresh(List<String> lines) {
		List<String> updated = find(lines, new BlockScanner(lines), 0, START_LINE) < 0 ? null : update(lines, 0);
		return updated == null ? lines : updated;
	}

	/**
	 * @param lines   원문 줄 목록
	 * @param scanner 줄 해석기
	 * @param from    찾기 시작할 줄 번호
	 * @param pattern 찾을 표시
	 * @return 코드 블록 밖에서 처음 나오는 표시의 줄 번호. 없으면 -1
	 */
	private static int find(List<String> lines, BlockScanner scanner, int from, Pattern pattern) {
		int line = from;
		while (line < lines.size()) {
			if (pattern.matcher(lines.get(line)).matches()) {
				return line;
			}
			line = Math.max(line + 1, scanner.skipOpaque(line));
		}
		return -1;
	}

	/**
	 * @param lines   원문 줄 목록
	 * @param scanner 줄 해석기
	 * @param start   시작 표시의 줄 번호
	 * @return 목차 다음 줄 번호. 끝 표시가 없으면 이어지는 링크 목록까지를 목차로 본다
	 */
	private static int end(List<String> lines, BlockScanner scanner, int start) {
		int stop = find(lines, scanner, start + 1, STOP_LINE);
		int next = find(lines, scanner, start + 1, START_LINE);
		if (stop >= 0 && (next < 0 || stop < next)) {
			return stop + 1;
		}
		int end = start + 1;
		for (int i = end; i < lines.size() && (lines.get(i).isBlank() || ENTRY.matcher(lines.get(i)).matches()); i++) {
			if (!lines.get(i).isBlank()) {
				end = i + 1;
			}
		}
		return end;
	}

	/**
	 * @param lines 원문 줄 목록
	 * @param start 지금 목차의 첫 줄 번호
	 * @param end   지금 목차의 다음 줄 번호
	 * @return 목차를 바꾼 줄 목록. 넣을 헤딩이 없으면 null
	 */
	private static List<String> replace(List<String> lines, int start, int end) {
		List<String> entries = entries(lines, end);
		if (entries.isEmpty()) {
			return null;
		}
		List<String> result = new ArrayList<>(lines.subList(0, start));
		result.add(START);
		result.add("");
		result.addAll(entries);
		result.add("");
		result.add(STOP);
		result.addAll(lines.subList(end, lines.size()));
		return result;
	}

	/**
	 * @param lines 원문 줄 목록
	 * @param from  이 줄부터의 헤딩만 넣는다
	 * @return 목차의 항목 목록. 문서 제목(하나뿐인 첫 H1)과 인용·목록 안의 헤딩은 뺀다
	 */
	private static List<String> entries(List<String> lines, int from) {
		List<Anchor> headings = new ArrayList<>(new HeadingAnchors(String.join("\n", lines)).anchors());
		headings.removeIf(heading -> heading.nested() || heading.line() < from || label(heading.source()).isEmpty());
		if (headings.size() > 1 && headings.get(0).level() == 1
				&& headings.stream().filter(heading -> heading.level() == 1).count() == 1) {
			headings.remove(0);
		}
		List<String> entries = new ArrayList<>();
		// 수준을 건너뛰어도(H2 다음 H4) 들여쓰기는 한 단계씩만 늘린다. 더 들여쓰면 코드 블록이 된다
		Deque<Integer> parents = new ArrayDeque<>();
		for (Anchor heading : headings) {
			while (!parents.isEmpty() && parents.peek() >= heading.level()) {
				parents.pop();
			}
			entries.add("  ".repeat(parents.size()) + "- [" + label(heading.source()) + "](#" + heading.name() + ")");
			parents.push(heading.level());
		}
		return entries;
	}

	/**
	 * @param source 헤딩 원문
	 * @return 링크 글로 쓸 헤딩. 강조와 인라인 코드는 남기고 링크·이미지·태그는 걷어 낸다
	 */
	private static String label(String source) {
		StringBuilder text = new StringBuilder();
		String visible = HtmlTags.strip(source);
		Matcher m = CODE.matcher(visible);
		int from = 0;
		while (m.find()) {
			text.append(plain(visible.substring(from, m.start()))).append(m.group());
			from = m.end();
		}
		return text.append(plain(visible.substring(from))).toString().strip();
	}

	/**
	 * @param source 인라인 코드를 뺀 헤딩 원문
	 * @return 링크 안에 넣을 수 있는 글
	 */
	private static String plain(String source) {
		String text = LINK.matcher(DROPPED.matcher(source).replaceAll("")).replaceAll("$1");
		return BRACKET.matcher(text).replaceAll("\\\\$0");
	}
}

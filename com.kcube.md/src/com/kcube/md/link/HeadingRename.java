package com.kcube.md.link;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 헤딩 이름을 바꾸고, 바뀐 이름({@code #앵커})을 가리키는 링크를 고친다.
 */
public final class HeadingRename {

	/** 줄바꿈 */
	private static final Pattern LINE_BREAK = Pattern.compile("\\r\\n|\\r|\\n");

	/** Setext 헤딩의 밑줄 */
	private static final Pattern UNDERLINE = Pattern.compile("[ \\t>]*(?:=+|-+)[ \\t]*");

	/**
	 * 고칠 자리 하나.
	 *
	 * @param offset 문서 안 위치
	 * @param length 바꿀 길이
	 * @param text   새 글
	 */
	public record Edit(int offset, int length, String text) {
	}

	/**
	 * 이름을 바꾼 결과.
	 *
	 * @param heading 헤딩 글을 바꾸는 자리
	 * @param anchors 옛 앵커 이름 → 새 이름. 같은 이름의 헤딩이 있으면 뒤의 번호({@code -1})가 바뀐 것도 든다
	 */
	public record Plan(Edit heading, Map<String, String> anchors) {
	}

	private HeadingRename() {
	}

	/**
	 * @param markdown Markdown 원문
	 * @param line     커서가 있는 줄 (0 부터)
	 * @return 그 줄의 헤딩 (Setext 밑줄에 있어도 된다). 헤딩이 아니면 null
	 */
	public static HeadingAnchors.Anchor headingAt(String markdown, int line) {
		String[] lines = LINE_BREAK.split(markdown, -1);
		for (HeadingAnchors.Anchor anchor : new HeadingAnchors(markdown).anchors()) {
			if (anchor.line() == line || anchor.line() == line - 1 && line < lines.length
					&& !lines[anchor.line()].contains("#") && UNDERLINE.matcher(lines[line]).matches()) {
				return anchor;
			}
		}
		return null;
	}

	/**
	 * @param markdown Markdown 원문
	 * @param heading  바꿀 헤딩 ({@link #headingAt} 의 결과)
	 * @param text     새 헤딩 원문
	 * @return 바꿀 내용. 여러 줄에 걸친 헤딩이거나 새 글이 헤딩 구조를 바꾸면 null
	 */
	public static Plan plan(String markdown, HeadingAnchors.Anchor heading, String text) {
		int start = 0;
		Matcher m = LINE_BREAK.matcher(markdown);
		for (int i = 0; i < heading.line() && m.find(); i++) {
			start = m.end();
		}
		int end = m.find(start) ? m.start() : markdown.length();
		String line = markdown.substring(start, end);
		int marker = line.indexOf('#');
		int at = line.indexOf(heading.source(), marker >= 0 && line.substring(0, marker).matches("[ \\t>*+\\-\\d.)]*")
				? marker + heading.level() : 0);
		if (heading.source().isEmpty() || at < 0) {
			return null;
		}
		Edit edit = new Edit(start + at, heading.source().length(), text.strip());
		List<HeadingAnchors.Anchor> before = new HeadingAnchors(markdown).anchors();
		List<HeadingAnchors.Anchor> after = new HeadingAnchors(apply(markdown, List.of(edit))).anchors();
		if (before.size() != after.size()) {
			return null;
		}
		Map<String, String> anchors = new HashMap<>();
		for (int i = 0; i < before.size(); i++) {
			if (!before.get(i).name().equals(after.get(i).name()) && !after.get(i).name().isEmpty()) {
				anchors.put(before.get(i).name(), after.get(i).name());
			}
		}
		return new Plan(edit, anchors);
	}

	/**
	 * @param markdown 링크를 적은 문서의 원문
	 * @param file     그 문서의 파일 (모르면 null)
	 * @param renamed  헤딩을 바꾼 파일 (모르면 null)
	 * @param anchors  옛 앵커 이름 → 새 이름
	 * @return 고칠 링크 주소
	 */
	public static List<Edit> linkEdits(String markdown, Path file, Path renamed, Map<String, String> anchors) {
		List<Edit> edits = new ArrayList<>();
		boolean same = file == null ? renamed == null : file.equals(renamed);
		for (MarkdownLink link : LinkScanner.scan(markdown)) {
			LinkTarget target = LinkTarget.of(file == null ? null : file.getParent(), link.target());
			boolean points = target.kind() == LinkTarget.Kind.ANCHOR ? same
					: target.kind() == LinkTarget.Kind.FILE && renamed != null && renamed.equals(target.path());
			String name = anchors.get(target.fragment());
			if (name == null) {
				name = anchors.get(target.fragment().toLowerCase(Locale.ROOT));
			}
			int hash = markdown.substring(link.targetOffset(), link.targetOffset() + link.targetLength()).indexOf('#');
			if (points && name != null && hash >= 0) {
				edits.add(new Edit(link.targetOffset() + hash + 1, link.targetLength() - hash - 1, name));
			}
		}
		return edits;
	}

	/**
	 * @param text  원문
	 * @param edits 겹치지 않는 고칠 자리
	 * @return 고친 글
	 */
	private static String apply(String text, List<Edit> edits) {
		StringBuilder result = new StringBuilder(text);
		edits.stream().sorted((a, b) -> b.offset() - a.offset())
				.forEach(e -> result.replace(e.offset(), e.offset() + e.length(), e.text()));
		return result.toString();
	}
}

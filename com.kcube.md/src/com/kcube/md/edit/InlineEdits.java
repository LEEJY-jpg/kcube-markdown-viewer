package com.kcube.md.edit;

import java.util.List;
import java.util.regex.Pattern;

import com.kcube.md.edit.InlineText.Range;
import com.kcube.md.edit.InlineText.Span;
import com.kcube.md.link.MarkdownLink;

/**
 * 한 줄 본문에 굵게·기울임·링크를 넣거나 빼는 규칙.
 */
final class InlineEdits {

	/** 기울임 표시 글자 수 */
	static final int ITALIC = 1;

	/** 굵게 표시 글자 수 */
	static final int BOLD = 2;

	/** 주소로 볼 선택 글자 */
	private static final Pattern URL = Pattern.compile("(?i)(?:https?://|mailto:)\\S+");

	/**
	 * 바꾼 결과.
	 *
	 * @param text  바뀐 본문
	 * @param from  새 선택 영역의 시작
	 * @param to    새 선택 영역의 끝
	 * @param shown Preview 가 넣은 문법을 알아보면 true (뺐거나 바꾸지 않았을 때도 true)
	 */
	record Result(String text, int from, int to, boolean shown) {
	}

	private InlineEdits() {
	}

	/**
	 * @param text 줄 본문
	 * @param from 선택 영역의 시작
	 * @param to   선택 영역의 끝
	 * @param mark {@link #BOLD} 또는 {@link #ITALIC}
	 * @return 선택 영역(커서면 닿은 낱말)이 이미 그 강조 안에 있으면 true
	 */
	static boolean isEmphasized(String text, int from, int to, int mark) {
		InlineText inline = new InlineText(text);
		Range range = target(inline, from, to);
		return covering(inline, range, mark) != null;
	}

	/**
	 * 강조를 넣거나 뺀다. 강조 안의 일부만 골랐어도 그 강조 전체를 뺀다.
	 * 커서가 강조의 끝에 있으면 (방금 입력을 마친 경우) 빼지 않고 닫는 표시 밖으로 나간다.
	 *
	 * @param text 줄 본문
	 * @param from 선택 영역의 시작
	 * @param to   선택 영역의 끝 (from 과 같으면 커서)
	 * @param mark {@link #BOLD} 또는 {@link #ITALIC}
	 * @return 바꾼 결과
	 */
	static Result toggleEmphasis(String text, int from, int to, int mark) {
		int empty = from == to ? emptyMark(text, from) : 0;
		if (empty > 0) {
			// 빈 강조(**|**)는 짝으로 해석되지 않으므로 표시 글자 수만 보고 넣거나 뺀다
			boolean present = mark == BOLD ? empty >= BOLD : empty % 2 == 1;
			return present ? new Result(text.substring(0, from - mark) + text.substring(from + mark), from - mark,
					from - mark, true) : wrap(text, from, from, mark);
		}
		InlineText inline = new InlineText(text);
		Range range = target(inline, from, to);
		Span span = covering(inline, range, mark);
		if (span == null) {
			return add(inline, text, range, new Range(from, to), mark);
		}
		if (from == to && from <= span.textEnd() && text.substring(from, span.textEnd()).matches("[*_]*")) {
			return new Result(text, span.end(), span.end(), true);
		}
		String after = text.substring(0, span.start()) + text.substring(span.textStart(), span.textEnd())
				+ text.substring(span.end());
		return new Result(after, removed(from, span), removed(to, span), true);
	}

	/**
	 * 고른 글자(커서면 닿은 낱말)를 링크로 만들고, 이어서 쓸 자리를 고른다. 이미 링크 안이면 바꾸지 않고 주소를 고른다.
	 *
	 * @param text 줄 본문
	 * @param from 선택 영역의 시작
	 * @param to   선택 영역의 끝 (from 과 같으면 커서)
	 * @return 바꾼 결과. 고른 글자 안에 다른 링크가 있어 만들 수 없으면 null
	 */
	static Result link(String text, int from, int to) {
		InlineText inline = new InlineText(text);
		MarkdownLink inner = null;
		for (MarkdownLink link : inline.links()) {
			boolean covers = link.offset() <= from && to <= link.offset() + link.length();
			if (covers && (inner == null || link.length() < inner.length())) {
				inner = link;
			}
		}
		if (inner != null) {
			return new Result(text, inner.targetOffset(), inner.targetOffset() + inner.targetLength(), true);
		}
		Range range = target(inline, from, to);
		String label = text.substring(range.from(), range.to());
		if (inline.links().stream().anyMatch(link -> !link.image() && link.offset() < range.to()
				&& link.offset() + link.length() > range.from())) {
			return null;
		}
		String before = text.substring(0, range.from());
		String after = text.substring(range.to());
		if (URL.matcher(label).matches()) {
			int caret = range.from() + 1;
			return new Result(before + "[](" + label + ")" + after, caret, caret, true);
		}
		int caret = label.isEmpty() ? range.from() + 1 : range.to() + 3;
		return new Result(before + "[" + label + "]()" + after, caret, caret, true);
	}

	/**
	 * 편집할 범위를 정한다. 커서면 닿은 낱말, 선택 영역이면 양 끝 공백을 뺀 범위이고, 문법을 가르지 않게 넓힌다.
	 *
	 * @param inline 본문
	 * @param from   선택 영역의 시작
	 * @param to     선택 영역의 끝
	 * @return 편집할 범위
	 */
	private static Range target(InlineText inline, int from, int to) {
		if (from != to) {
			return inline.expand(inline.trim(new Range(from, to)));
		}
		// 커서가 코드나 주소 안에 있으면 낱말이 아니라 그 문법 전체가 대상이다
		Range caret = inline.expand(new Range(from, to));
		return caret.from() == caret.to() ? inline.expand(inline.word(from)) : caret;
	}

	/**
	 * @param inline 본문
	 * @param range  범위
	 * @param mark   강조 표시 글자 수
	 * @return 범위를 담은 가장 안쪽 강조. 없으면 null
	 */
	private static Span covering(InlineText inline, Range range, int mark) {
		return inline.emphasis(mark).stream().filter(span -> span.covers(range.from(), range.to())).findFirst()
				.orElse(null);
	}

	/**
	 * 범위 안에 있던 같은 강조를 빼고 범위 전체를 강조로 감싼다.
	 *
	 * @param inline    본문
	 * @param text      본문 글자
	 * @param range     감쌀 범위
	 * @param selection 원래 선택 영역
	 * @param mark      강조 표시 글자 수
	 * @return 바꾼 결과
	 */
	private static Result add(InlineText inline, String text, Range range, Range selection, int mark) {
		List<Span> inside = inline.emphasis(mark).stream()
				.filter(span -> range.from() <= span.start() && span.end() <= range.to()).toList();
		boolean[] drop = new boolean[text.length()];
		for (Span span : inside) {
			for (int i = 0; i < mark; i++) {
				drop[span.start() + i] = true;
				drop[span.textEnd() + i] = true;
			}
		}
		StringBuilder kept = new StringBuilder(text.substring(0, range.from()));
		int caret = selection.from();
		for (int i = range.from(); i < range.to(); i++) {
			if (!drop[i]) {
				kept.append(text.charAt(i));
			} else if (i < selection.from()) {
				caret--;
			}
		}
		int end = kept.length();
		Result result = wrap(kept + text.substring(range.to()), range.from(), end, mark);
		return selection.from() == selection.to()
				? new Result(result.text(), caret + mark, caret + mark, result.shown())
				: result;
	}

	/**
	 * @param text 본문
	 * @param from 감쌀 범위의 시작
	 * @param to   감쌀 범위의 끝
	 * @param mark 강조 표시 글자 수
	 * @return 범위를 강조 표시로 감싼 결과. 선택 영역은 안쪽 글자다
	 */
	private static Result wrap(String text, int from, int to, int mark) {
		String sign = "*".repeat(mark);
		String after = text.substring(0, from) + sign + text.substring(from, to) + sign + text.substring(to);
		int start = from + mark;
		int end = to + mark;
		boolean shown = from == to || new InlineText(after).emphasis(mark).stream()
				.anyMatch(span -> span.textStart() <= start && end <= span.textEnd());
		return new Result(after, start, end, shown);
	}

	/**
	 * @param text  본문
	 * @param caret 커서 위치
	 * @return 커서를 사이에 둔 빈 강조의 한쪽 표시 글자 수. 빈 강조가 아니면 0
	 */
	private static int emptyMark(String text, int caret) {
		int left = 0;
		while (caret - left > 0 && text.charAt(caret - left - 1) == '*') {
			left++;
		}
		int right = 0;
		while (caret + right < text.length() && text.charAt(caret + right) == '*') {
			right++;
		}
		return left == right && left <= BOLD + ITALIC ? left : 0;
	}

	/**
	 * @param at   글자 위치
	 * @param span 표시를 뺀 강조
	 * @return 표시를 뺀 뒤의 위치
	 */
	private static int removed(int at, Span span) {
		int open = Math.min(Math.max(at - span.start(), 0), span.mark());
		int close = Math.min(Math.max(at - span.textEnd(), 0), span.mark());
		return at - open - close;
	}
}

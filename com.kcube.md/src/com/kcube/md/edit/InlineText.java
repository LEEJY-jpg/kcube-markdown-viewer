package com.kcube.md.edit;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.kcube.md.link.LinkScanner;
import com.kcube.md.link.MarkdownLink;

/**
 * 한 줄 본문 안에서 강조·코드·링크가 차지하는 자리. 강조를 짝짓는 규칙은 CommonMark(markdown-it)와 같다.
 */
final class InlineText {

	/** 강조가 해석되지 않는 자리: 인라인 코드, {@code <...>}, 수식 */
	private static final Pattern ATOM = Pattern.compile("(?<!`)(`+)(?!`).+?(?<!`)\\1(?!`)|<[^<>\\s][^<>]*>"
			+ "|\\$(?![\\s$])(?:[^$\\\\]|\\\\.)*?(?<!\\s)\\$(?!\\d)");

	/**
	 * 문법 하나가 차지하는 자리.
	 *
	 * @param start     여는 표시의 시작
	 * @param textStart 안쪽 글자의 시작
	 * @param textEnd   안쪽 글자의 끝 (안쪽을 나눌 수 없는 문법이면 textStart 보다 작다)
	 * @param end       닫는 표시의 끝
	 * @param mark      강조 표시 글자 수 (1 기울임, 2 굵게, 0 은 강조가 아닌 문법)
	 */
	record Span(int start, int textStart, int textEnd, int end, int mark) {

		/**
		 * @param from 범위 시작
		 * @param to   범위 끝
		 * @return 범위가 표시까지 포함한 이 자리 안에 있으면 true
		 */
		boolean covers(int from, int to) {
			return start <= from && to <= end;
		}

		/**
		 * @param from 범위 시작
		 * @param to   범위 끝
		 * @return 범위가 이 자리의 표시나 나눌 수 없는 글자를 가르면 true
		 */
		boolean isCutBy(int from, int to) {
			boolean apart = from == to ? from <= start || from >= end : to <= start || from >= end;
			boolean inside = textStart <= from && to <= textEnd;
			return !apart && !inside && !(from <= start && end <= to);
		}
	}

	/**
	 * 글자 범위.
	 *
	 * @param from 시작
	 * @param to   끝
	 */
	record Range(int from, int to) {
	}

	/** 강조 표시 글자가 이어진 묶음 */
	private static final class Run {

		/** 표시 글자 (* 또는 _) */
		private char _sign;

		/** 아직 짝을 찾지 못한 글자의 시작 위치 */
		private int _start;

		/** 아직 짝을 찾지 못한 글자 수 */
		private int _length;

		/** 처음 글자 수 */
		private int _original;

		/** 강조를 열 수 있으면 true */
		private boolean _opens;

		/** 강조를 닫을 수 있으면 true */
		private boolean _closes;

		/** 이 표시를 담은 가장 안쪽 링크의 시작 위치 (없으면 -1). 같은 링크 안에서만 짝이 된다 */
		private int _scope;
	}

	/** 줄 본문 */
	private final String _text;

	/** 본문 안의 링크와 이미지 */
	private final List<MarkdownLink> _links;

	/** 강조·코드·링크의 자리 */
	private final List<Span> _spans = new ArrayList<>();

	/**
	 * @param text 줄 본문 (목록·인용·헤딩 표시 제외)
	 */
	InlineText(String text) {
		_text = text;
		_links = LinkScanner.scan(text);
		// 글자마다 넘어가야 할 끝 위치. 나눌 수 없는 자리의 첫 글자에만 값이 있다
		int[] skip = new int[text.length() + 1];
		Matcher m = ATOM.matcher(text);
		for (int at = 0; m.find(at);) {
			if (isEscaped(m.start())) {
				at = m.start() + 1;
				continue;
			}
			skip[m.start()] = m.end();
			_spans.add(new Span(m.start(), m.end(), m.start(), m.end(), 0));
			at = m.end();
		}
		for (MarkdownLink link : _links) {
			int end = link.offset() + link.length();
			int close = closeBracket(link);
			if (link.image() || close < 0) {
				skip[link.offset()] = end;
				_spans.add(new Span(link.offset(), end, link.offset(), end, 0));
			} else {
				skip[close] = end;
				_spans.add(new Span(link.offset(), link.offset() + 1, close, end, 0));
			}
		}
		pair(runs(skip));
	}

	/**
	 * @return 본문 안의 링크와 이미지
	 */
	List<MarkdownLink> links() {
		return _links;
	}

	/**
	 * @param mark 강조 표시 글자 수 (1 기울임, 2 굵게)
	 * @return 그 강조의 자리들. 안쪽 것이 먼저 온다
	 */
	List<Span> emphasis(int mark) {
		return _spans.stream().filter(span -> span.mark() == mark).toList();
	}

	/**
	 * 강조·코드·링크가 중간에서 잘리지 않도록 범위를 넓힌다.
	 *
	 * @param range 범위
	 * @return 넓힌 범위
	 */
	Range expand(Range range) {
		int from = range.from();
		int to = range.to();
		for (boolean moved = true; moved;) {
			moved = false;
			for (Span span : _spans) {
				if (span.isCutBy(from, to)) {
					from = Math.min(from, span.start());
					to = Math.max(to, span.end());
					moved = true;
				}
			}
		}
		return new Range(from, to);
	}

	/**
	 * @param caret 커서 위치
	 * @return 커서에 닿은 낱말. 낱말이 없으면 커서 자리의 빈 범위
	 */
	Range word(int caret) {
		int from = caret;
		int to = caret;
		while (from > 0 && isWord(_text.charAt(from - 1))) {
			from--;
		}
		while (to < _text.length() && isWord(_text.charAt(to))) {
			to++;
		}
		while (from < to && _text.charAt(from) == '_') {
			from++;
		}
		while (to > from && _text.charAt(to - 1) == '_') {
			to--;
		}
		return from <= caret && caret <= to ? new Range(from, to) : new Range(caret, caret);
	}

	/**
	 * @param range 범위
	 * @return 양 끝의 공백을 뺀 범위
	 */
	Range trim(Range range) {
		int from = range.from();
		int to = range.to();
		while (from < to && Character.isWhitespace(_text.charAt(from))) {
			from++;
		}
		while (to > from && Character.isWhitespace(_text.charAt(to - 1))) {
			to--;
		}
		return new Range(from, to);
	}

	/**
	 * @param c 글자
	 * @return 낱말을 이루는 글자면 true
	 */
	private static boolean isWord(char c) {
		int type = Character.getType(c);
		return Character.isLetterOrDigit(c) || c == '_' || type == Character.NON_SPACING_MARK
				|| type == Character.COMBINING_SPACING_MARK;
	}

	/**
	 * @param link 링크
	 * @return 링크 글자를 닫는 대괄호 위치. 참조 정의처럼 {@code [글자](주소)} 모양이 아니면 -1
	 */
	private int closeBracket(MarkdownLink link) {
		int close = _text.lastIndexOf("](", link.targetOffset());
		return close > link.offset() ? close : -1;
	}

	/**
	 * @param at 글자 위치
	 * @return 앞의 역슬래시로 이스케이프된 글자면 true
	 */
	private boolean isEscaped(int at) {
		int count = 0;
		while (at - count > 0 && _text.charAt(at - count - 1) == '\\') {
			count++;
		}
		return count % 2 == 1;
	}

	/**
	 * 강조 표시 묶음을 찾는다.
	 *
	 * @param skip 나눌 수 없는 자리의 첫 글자에 끝 위치를 담은 배열
	 * @return 문서 순서의 묶음
	 */
	private List<Run> runs(int[] skip) {
		List<Run> runs = new ArrayList<>();
		for (int i = 0; i < _text.length();) {
			char c = _text.charAt(i);
			if (skip[i] > i) {
				i = skip[i];
			} else if (c == '\\') {
				i += 2;
			} else if (c == '*' || c == '_') {
				int end = i;
				while (end < _text.length() && _text.charAt(end) == c) {
					end++;
				}
				runs.add(run(i, end));
				i = end;
			} else {
				i++;
			}
		}
		return runs;
	}

	/**
	 * @param start 묶음 시작
	 * @param end   묶음 끝
	 * @return 앞뒤 글자를 보고 열고 닫을 수 있는지 정한 묶음
	 */
	private Run run(int start, int end) {
		char before = start > 0 ? _text.charAt(start - 1) : ' ';
		char after = end < _text.length() ? _text.charAt(end) : ' ';
		boolean left = !isSpace(after) && (!isPunctuation(after) || isSpace(before) || isPunctuation(before));
		boolean right = !isSpace(before) && (!isPunctuation(before) || isSpace(after) || isPunctuation(after));
		Run run = new Run();
		run._sign = _text.charAt(start);
		run._start = start;
		run._length = end - start;
		run._original = end - start;
		boolean word = run._sign == '_';
		run._opens = left && (!word || !right || isPunctuation(before));
		run._closes = right && (!word || !left || isPunctuation(after));
		run._scope = -1;
		for (MarkdownLink link : _links) {
			if (link.offset() < start && start < link.offset() + link.length()) {
				run._scope = Math.max(run._scope, link.offset());
			}
		}
		return run;
	}

	/**
	 * 여는 표시와 닫는 표시를 안쪽부터 짝지어 강조 자리를 만든다.
	 *
	 * @param runs 강조 표시 묶음
	 */
	private void pair(List<Run> runs) {
		for (int c = 0; c < runs.size(); c++) {
			Run closer = runs.get(c);
			for (int o = c - 1; closer._closes && closer._length > 0 && o >= 0;) {
				Run opener = runs.get(o);
				if (!matches(opener, closer)) {
					o--;
					continue;
				}
				int mark = Math.min(2, Math.min(opener._length, closer._length));
				int open = opener._start + opener._length - mark;
				_spans.add(new Span(open, open + mark, closer._start, closer._start + mark, mark));
				opener._length -= mark;
				closer._start += mark;
				closer._length -= mark;
				for (int i = o + 1; i < c; i++) {
					// 짝지은 강조 안에 남은 표시는 바깥과 짝이 될 수 없다
					if (runs.get(i)._scope == closer._scope) {
						runs.get(i)._length = 0;
					}
				}
			}
		}
	}

	/**
	 * @param opener 앞쪽 묶음
	 * @param closer 뒤쪽 묶음
	 * @return 서로 짝이 될 수 있으면 true
	 */
	private static boolean matches(Run opener, Run closer) {
		if (opener._length == 0 || !opener._opens || opener._sign != closer._sign || opener._scope != closer._scope) {
			return false;
		}
		// 양쪽으로 쓰일 수 있는 표시는 길이 합이 3의 배수면 짝이 되지 않는다 (둘 다 3의 배수일 때는 예외)
		return !((opener._closes || closer._opens) && (opener._original + closer._original) % 3 == 0
				&& (opener._original % 3 != 0 || closer._original % 3 != 0));
	}

	/**
	 * @param c 글자
	 * @return 공백이면 true
	 */
	private static boolean isSpace(char c) {
		return c == ' ' || c >= '\t' && c <= '\r' || Character.getType(c) == Character.SPACE_SEPARATOR;
	}

	/**
	 * @param c 글자
	 * @return 문장부호면 true (ASCII 는 기호도 포함)
	 */
	private static boolean isPunctuation(char c) {
		if (c < 128) {
			return c > ' ' && c < 127 && !Character.isLetterOrDigit(c);
		}
		return switch (Character.getType(c)) {
		case Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
				Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
				Character.OTHER_PUNCTUATION -> true;
		default -> false;
		};
	}
}

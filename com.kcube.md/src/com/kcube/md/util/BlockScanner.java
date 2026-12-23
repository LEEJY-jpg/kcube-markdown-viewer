package com.kcube.md.util;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown 원문의 줄을 인용({@code >})과 목록 안쪽에서 본 모습으로 풀어 주고, 문법을 해석하지 않는 블록(펜스 코드, 수식,
 * HTML)의 범위를 찾는다. Preview 의 markdown-it 과 같은 규칙을 따르며, 애매하면 "해석하지 않는 블록" 쪽으로 판단한다.
 */
public final class BlockScanner {

	/** 이 칸 수 이상 들여쓰면 코드 블록이다 */
	public static final int CODE_INDENT = 4;

	/** 탭 간격 */
	private static final int TAB = 4;

	/** 목록 표식 (-, *, +, 1., 1)). 뒤에 공백이나 줄 끝이 와야 한다 */
	private static final Pattern MARKER = Pattern.compile("([-*+]|\\d{1,9}[.)])(?=[ \\t]|$)");

	/** 헤딩. 문단이 아니므로 바로 뒤에서 목록이 시작될 수 있다 */
	private static final Pattern HEADING = Pattern.compile("#{1,6}(?:[ \\t]|$)");

	/** 펜스 코드 블록 시작 */
	private static final Pattern FENCE = Pattern.compile("(`{3,})[^`]*|(~{3,}).*");

	/** 한 줄 안에서 끝나지 않으면 닫는 태그까지 이어지는 HTML 블록 */
	private static final Pattern HTML_RAW = Pattern.compile("(?i)<(script|pre|style|textarea)(?=\\s|>|$).*");

	/** 빈 줄까지 이어지는 HTML 블록: 블록 태그로 시작하거나 태그 하나만 있는 줄 */
	private static final Pattern HTML = Pattern.compile("(?i)<\\?.*|<![a-z].*|</?(?:address|article|aside|base|basefont"
			+ "|blockquote|body|caption|center|col|colgroup|dd|details|dialog|dir|div|dl|dt|fieldset|figcaption|figure"
			+ "|footer|form|frame|frameset|h[1-6]|head|header|hr|html|iframe|legend|li|link|main|menu|menuitem|nav"
			+ "|noframes|ol|optgroup|option|p|param|search|section|summary|table|tbody|td|tfoot|th|thead|title|tr"
			+ "|track|ul)(?=\\s|/?>|$).*|<[a-z][a-z0-9-]*(?:\\s[^<>]*)?/?>\\s*|</[a-z][a-z0-9-]*\\s*>\\s*");

	/** 원문 줄 목록 (줄바꿈 문자 제외) */
	private final List<String> _lines;

	/** front matter 다음 줄 번호. 이 줄부터가 Markdown 본문이다 (front matter 가 없으면 0) */
	private final int _body;

	/**
	 * 인용 또는 목록 한 겹.
	 *
	 * @param quote  인용이면 true, 목록이면 false
	 * @param offset 목록 항목 본문이 시작되는 칸 (인용이면 0)
	 */
	public record Container(boolean quote, int offset) {
	}

	/**
	 * 인용·목록을 벗겨 낸 줄.
	 *
	 * @param start  본문 첫 글자의 줄 안 위치 (빈 줄이면 줄 끝)
	 * @param indent 본문 앞에 남은 들여쓰기 칸 수
	 */
	public record View(int start, int indent) {
	}

	/**
	 * 가장 안쪽 본문까지 풀어 낸 줄.
	 *
	 * @param containers 바깥쪽부터 차례로 감싼 인용·목록
	 * @param view       가장 안쪽에서 본 줄
	 */
	public record Block(List<Container> containers, View view) {
	}

	/**
	 * @param lines 원문 줄 목록 (줄바꿈 문자 제외)
	 */
	public BlockScanner(List<String> lines) {
		_lines = lines;
		_body = FrontMatter.count(lines.iterator());
	}

	/**
	 * 줄에서 주어진 인용·목록을 차례로 벗긴다.
	 *
	 * @param line       줄 번호
	 * @param containers 벗길 인용·목록
	 * @return 벗겨 낸 줄. 이 줄이 그 안에 있지 않으면 null (빈 줄은 목록 안에 있는 것으로 본다)
	 */
	public View strip(int line, List<Container> containers) {
		String text = _lines.get(line);
		View view = view(text, 0, 0);
		for (Container c : containers) {
			if (c.quote()) {
				view = stripQuote(text, view);
				if (view == null) {
					return null;
				}
			} else if (view.start() < text.length()) {
				if (view.indent() < c.offset()) {
					return null;
				}
				view = new View(view.start(), view.indent() - c.offset());
			}
		}
		return view;
	}

	/**
	 * 바로 안쪽의 인용 또는 목록 한 겹을 찾아 벗긴다.
	 *
	 * @param line  줄 번호
	 * @param outer 지금까지 벗긴 줄
	 * @return 한 겹(containers 에 하나)과 그 안쪽에서 본 줄. 인용·목록이 아니면 null
	 */
	public Block enter(int line, View outer) {
		String text = _lines.get(line);
		if (outer.indent() >= CODE_INDENT) {
			return null;
		}
		View quote = stripQuote(text, outer);
		if (quote != null) {
			return new Block(List.of(new Container(true, 0)), quote);
		}
		Matcher m = MARKER.matcher(text).region(outer.start(), text.length());
		if (!m.lookingAt()) {
			return null;
		}
		View inner = view(text, m.end(1), 0);
		if (inner.start() >= text.length()) {
			return new Block(List.of(new Container(false, outer.indent() + m.end(1) - m.start(1) + 1)),
					new View(inner.start(), 0));
		}
		// 표식 뒤 공백이 5칸 이상이면 한 칸만 표식에 딸린 공백이고 나머지는 본문(코드 블록)의 들여쓰기다
		int gap = inner.indent() > CODE_INDENT ? 1 : inner.indent();
		int offset = outer.indent() + m.end(1) - m.start(1) + gap;
		return new Block(List.of(new Container(false, offset)), new View(inner.start(), inner.indent() - gap));
	}

	/**
	 * 앞줄에서 시작한 목록 항목 안에 있는 줄이면, 그 항목의 본문이 시작되는 칸을 구한다.
	 *
	 * @param line       줄 번호
	 * @param containers 이미 벗긴 인용·목록
	 * @param indent     그 안쪽에서 본 이 줄의 들여쓰기 칸 수
	 * @return 가장 안쪽 목록 항목의 본문 시작 칸. 목록 안이 아니면 0
	 */
	public int listOffset(int line, List<Container> containers, int indent) {
		int limit = indent;
		// 덜 들여쓴 줄도 빈 줄 없이 이어지면 목록 항목의 문단일 수 있으므로, 빈 줄을 만났을 때 한도에 반영한다
		int lazy = indent;
		for (int i = line - 1; i >= _body && limit > 0; i--) {
			View view = strip(i, containers);
			if (view == null) {
				return 0;
			}
			if (view.start() >= _lines.get(i).length()) {
				limit = Math.min(limit, lazy);
				continue;
			}
			int found = 0;
			int base = 0;
			View inner = view;
			Block next = enter(i, new View(view.start(), Math.min(view.indent(), CODE_INDENT - 1)));
			while (next != null && !next.containers().get(0).quote()) {
				// 한 줄에 표식이 겹쳐 있으면(- - 항목) 들여쓰기에 맞는 가장 안쪽 것을 고른다
				base += next.containers().get(0).offset() + (inner == view ? Math.max(0, view.indent() - CODE_INDENT + 1) : 0);
				if (base > limit) {
					break;
				}
				found = base;
				inner = next.view();
				next = enter(i, inner);
			}
			if (found > 0 && !isPlainNumber(i, containers, view)) {
				return found;
			}
			lazy = Math.min(lazy, view.indent());
			if (inner != view || _lines.get(i).charAt(view.start()) == '#') {
				limit = Math.min(limit, lazy);
			}
		}
		return 0;
	}

	/**
	 * 빈 줄 없이 이어진 윗줄 중에 더 안쪽 인용·목록이 있는지 본다. 그러면 이 줄은 그 안의 문단에 이어진 글자로 그려질 수 있다.
	 *
	 * @param line       줄 번호
	 * @param containers 이 줄을 감싼 인용·목록
	 * @return 윗줄 문단에 이어질 수 있는 줄이면 true
	 */
	public boolean continuesInner(int line, List<Container> containers) {
		for (int i = line - 1; i >= _body; i--) {
			Block above = open(i);
			if (above.containers().size() > containers.size()) {
				return true;
			}
			if (above.view().start() >= _lines.get(i).length()) {
				return false;
			}
		}
		return false;
	}

	/**
	 * @param line       줄 번호
	 * @param containers 인용·목록
	 * @return 그 안쪽에서 빈 줄이거나, 그 안에 있지 않은 줄이면 true
	 */
	private boolean isBlank(int line, List<Container> containers) {
		View view = strip(line, containers);
		return view == null || view.start() >= _lines.get(line).length();
	}

	/**
	 * 번호 목록 표식이 목록을 시작할 수 있는지 본다. 1 이 아닌 번호는 문단 바로 뒤에서 목록이 되지 못한다.
	 *
	 * @param line       줄 번호
	 * @param containers 이 줄을 감싼 인용·목록
	 * @param view       그 안쪽에서 본 줄
	 * @return 목록을 시작할 수 없으면 true
	 */
	public boolean isPlainNumber(int line, List<Container> containers, View view) {
		Matcher m = MARKER.matcher(_lines.get(line)).region(view.start(), _lines.get(line).length());
		if (!m.lookingAt() || !Character.isDigit(m.group(1).charAt(0)) || m.group(1).matches("0*1[.)]")) {
			return false;
		}
		for (int i = line - 1; i >= _body && !isBlank(i, containers); i--) {
			View above = strip(i, containers);
			Block item = enter(i, above);
			if (item != null && above.indent() <= view.indent() && item.containers().get(0).offset() > view.indent()) {
				return false;
			}
		}
		if (line <= _body || isBlank(line - 1, containers)) {
			return false;
		}
		View above = strip(line - 1, containers);
		String text = _lines.get(line - 1);
		return above.indent() >= CODE_INDENT || !HEADING.matcher(text).region(above.start(), text.length()).lookingAt();
	}

	/**
	 * 줄을 가장 안쪽 본문까지 푼다.
	 *
	 * @param line 줄 번호
	 * @return 감싼 인용·목록과 본문
	 */
	public Block open(int line) {
		List<Container> containers = new ArrayList<>();
		View view = strip(line, containers);
		while (true) {
			int offset = listOffset(line, containers, view.indent());
			if (offset > 0) {
				containers.add(new Container(false, offset));
				view = new View(view.start(), view.indent() - offset);
			}
			Block next = enter(line, view);
			if (next == null) {
				return new Block(containers, view);
			}
			containers.addAll(next.containers());
			view = next.view();
		}
	}

	/**
	 * 들여쓴 코드 블록의 줄인지 본다. 문단에 빈 줄 없이 이어진 줄은 들여써도 코드가 아니다.
	 *
	 * @param line 줄 번호
	 * @return 들여쓴 코드 블록이면 true
	 */
	public boolean isIndentedCode(int line) {
		Block block = open(line);
		if (block.view().indent() < CODE_INDENT) {
			return false;
		}
		boolean gap = false;
		for (int i = line - 1; i >= _body; i--) {
			View above = strip(i, block.containers());
			if (above == null) {
				return true;
			}
			if (above.start() >= _lines.get(i).length()) {
				gap = true;
			} else if (above.indent() < CODE_INDENT) {
				return gap || _lines.get(i).charAt(above.start()) == '#';
			}
		}
		return true;
	}

	/**
	 * Markdown 으로 해석하지 않는 블록(front matter, 펜스 코드, 수식, HTML)이 이 줄에서 시작하면 끝나는 줄을 찾는다.
	 *
	 * @param line 줄 번호
	 * @return 블록 다음 줄 번호. 그런 블록이 아니면 line 그대로
	 */
	public int skipOpaque(int line) {
		if (line < _body) {
			return _body;
		}
		String raw = _lines.get(line);
		if (raw.indexOf("```") < 0 && raw.indexOf("~~~") < 0 && raw.indexOf("$$") < 0 && raw.indexOf('<') < 0) {
			return line;
		}
		Block block = open(line);
		if (block.view().indent() >= CODE_INDENT) {
			return line;
		}
		String text = raw.substring(block.view().start());
		Matcher fence = FENCE.matcher(text);
		if (fence.matches()) {
			String mark = fence.group(1) != null ? fence.group(1) : fence.group(2);
			String close = Pattern.quote(mark) + mark.charAt(0) + "*[ \\t]*";
			return find(line + 1, block.containers(), Pattern.compile(close), true);
		}
		if (text.startsWith("$$")) {
			String first = text.substring(2).strip();
			if (first.length() >= 2 && first.endsWith("$$")) {
				return line + 1;
			}
			int end = find(line + 1, block.containers(), Pattern.compile(".*\\$\\$\\s*"), false);
			return end < 0 ? line : end;
		}
		if (text.startsWith("<!--")) {
			return text.contains("-->") ? line + 1 : find(line + 1, block.containers(), Pattern.compile(".*-->.*"), true);
		}
		Matcher html = HTML_RAW.matcher(text);
		if (html.matches()) {
			Pattern close = Pattern.compile("(?i).*</(?:script|pre|style|textarea)>.*");
			return close.matcher(text).matches() ? line + 1 : find(line + 1, block.containers(), close, true);
		}
		return HTML.matcher(text).matches() ? find(line + 1, block.containers(), Pattern.compile(""), true) : line;
	}

	/**
	 * 블록을 닫는 줄을 찾는다. 감싼 인용·목록이 끝나면 블록도 끝난다.
	 *
	 * @param from       찾기 시작할 줄
	 * @param containers 블록을 감싼 인용·목록
	 * @param close      닫는 줄 모양
	 * @param open       true 면 닫는 줄이 없을 때 문서 끝까지를 블록으로 본다
	 * @return 블록 다음 줄 번호. 닫는 줄이 없고 open 이 false 면 -1
	 */
	private int find(int from, List<Container> containers, Pattern close, boolean open) {
		for (int i = from; i < _lines.size(); i++) {
			View view = strip(i, containers);
			if (view == null) {
				return open ? i : -1;
			}
			if (view.indent() < CODE_INDENT && close.matcher(_lines.get(i).substring(view.start())).matches()) {
				return i + 1;
			}
		}
		return open ? _lines.size() : -1;
	}

	/**
	 * 인용 표시 한 겹을 벗긴다.
	 *
	 * @param text 원문 줄
	 * @param view 지금까지 벗긴 줄
	 * @return 인용 안쪽에서 본 줄. 인용이 아니면 null
	 */
	private static View stripQuote(String text, View view) {
		if (view.indent() >= CODE_INDENT || view.start() >= text.length() || text.charAt(view.start()) != '>') {
			return null;
		}
		return view(text, view.start() + 1, 1);
	}

	/**
	 * @param text 원문 줄
	 * @param from 공백을 세기 시작할 위치
	 * @param eat  들여쓰기에서 뺄 칸 수 (인용 표시 뒤 공백 한 칸)
	 * @return from 뒤의 공백을 건너뛴 줄
	 */
	private static View view(String text, int from, int eat) {
		int column = 0;
		for (int i = 0; i < from; i++) {
			column += text.charAt(i) == '\t' ? TAB - column % TAB : 1;
		}
		int begin = column;
		int pos = from;
		while (pos < text.length() && (text.charAt(pos) == ' ' || text.charAt(pos) == '\t')) {
			column += text.charAt(pos) == '\t' ? TAB - column % TAB : 1;
			pos++;
		}
		return new View(pos, Math.max(0, column - begin - eat));
	}
}

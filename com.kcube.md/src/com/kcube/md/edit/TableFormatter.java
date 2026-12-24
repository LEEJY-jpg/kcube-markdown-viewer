package com.kcube.md.edit;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import com.kcube.md.util.BlockScanner;
import com.kcube.md.util.BlockScanner.Block;
import com.kcube.md.util.BlockScanner.Container;
import com.kcube.md.util.BlockScanner.View;

/**
 * Markdown 표의 열 너비를 맞춘다. 공백과 구분 줄의 {@code -} 개수만 바꾸므로 Preview 결과는 그대로다.
 * <p>
 * 표를 찾고 칸을 나누는 규칙은 Preview 의 markdown-it 과 같다. 특히 인라인 코드 안의 {@code |} 도 칸을 나누며,
 * {@code \|} 만 글자로 본다.
 */
public final class TableFormatter {

	/** 구분 줄 후보 (인용 표시 허용). 자세한 검사는 {@link #alignments} 가 한다 */
	private static final Pattern DELIMITER_LINE = Pattern.compile("[\\s>|:-]*-[\\s|:-]*");

	/** 구분 줄의 칸 하나 */
	private static final Pattern DELIMITER_CELL = Pattern.compile(":?-+:?");

	/** 표를 끝내는 다른 블록의 시작 ({@code |} 로 시작하지 않는 줄에만 검사한다) */
	private static final Pattern OTHER_BLOCK = Pattern.compile(
			"(?:#{1,6}(?:\\s|$)|>|[-*+](?:\\s|$)|\\d{1,9}[.)](?:\\s|$)|`{3,}[^`]*$|~{3,}|\\$\\$|</?[a-zA-Z]|<[!?]"
					+ "|([-*_])(?:[ \\t]*\\1){2,}[ \\t]*$).*");

	/** 표를 끝내지 못하고 표의 행이 될 수도 있는 줄 (HTML 태그, 닫히지 않은 수식) */
	private static final Pattern UNSURE_END = Pattern.compile("[\\s>]*(?:<|\\$\\$).*");

	/** 표로 그려지지만 줄을 고치면 다른 블록으로 바뀔 수 있어 건드리지 않는 표 */
	private static final Table UNSAFE = new Table(-1, List.of());

	/** 열 최소 너비 (가운데 정렬 구분 {@code :-:} 이 들어가는 크기) */
	private static final int MIN_WIDTH = 3;

	/**
	 * 원문에서 찾은 표.
	 *
	 * @param first 머리글 줄 번호 (0 부터)
	 * @param lines 표의 줄마다 열을 맞춘 텍스트 (머리글, 구분 줄, 본문 순. 줄 수는 원문과 같다)
	 */
	public record Table(int first, List<String> lines) {

		/**
		 * @return 표의 마지막 줄 번호
		 */
		public int last() {
			return first + lines.size() - 1;
		}
	}

	private TableFormatter() {
	}

	/**
	 * 원문의 모든 표를 찾아 열을 맞춘다. 코드 블록 등 표로 그려지지 않는 곳은 건드리지 않는다.
	 *
	 * @param lines 원문 줄 목록 (줄바꿈 문자 제외)
	 * @return 찾은 표 목록 (위에서부터)
	 */
	public static List<Table> format(List<String> lines) {
		List<Table> tables = new ArrayList<>();
		BlockScanner scanner = new BlockScanner(lines);
		int line = 0;
		// 앞 표가 끝났는지 확실하지 않은 동안 true. 줄 맨 앞에 | 를 넣으면 앞 표의 행이 될 수 있어 빈 줄까지 건드리지 않는다
		boolean unsure = false;
		while (line < lines.size()) {
			unsure &= !lines.get(line).isBlank();
			Table table = !unsure && line + 1 < lines.size() && DELIMITER_LINE.matcher(lines.get(line + 1)).matches()
					? tableAt(lines, scanner, line)
					: null;
			if (table == UNSAFE) {
				line++;
				unsure = true;
			} else if (table != null) {
				tables.add(table);
				line = table.last() + 1;
				unsure = line < lines.size() && UNSURE_END.matcher(lines.get(line)).matches();
			} else {
				line = Math.max(line + 1, scanner.skipOpaque(line));
			}
		}
		return tables;
	}

	/**
	 * 줄 내용이 같은 칸의 같은 글자에 머물도록, 맞춘 줄에서의 커서 위치를 구한다.
	 *
	 * @param before 맞추기 전 줄
	 * @param after  맞춘 줄
	 * @param column 맞추기 전 줄에서의 커서 위치
	 * @return 맞춘 줄에서의 커서 위치
	 */
	public static int moveCaret(String before, String after, int column) {
		int old = Math.min(column, before.length());
		int prefix = 0;
		while (prefix < before.length() && prefix < after.length() && before.charAt(prefix) == after.charAt(prefix)
				&& after.charAt(prefix) != '|') {
			prefix++;
		}
		if (old < prefix) {
			return old;
		}
		List<int[]> from = cellRanges(before, prefix);
		List<int[]> to = cellRanges(after, prefix);
		for (int i = 0; i < from.size() && i < to.size(); i++) {
			int[] cell = from.get(i);
			if (old <= cell[1]) {
				int length = trimEnd(before, cell[0], cell[1]) - trimStart(before, cell[0], cell[1]);
				int offset = old - trimStart(before, cell[0], cell[1]);
				int start = trimStart(after, to.get(i)[0], to.get(i)[1]);
				if (length <= 0) {
					return Math.min(to.get(i)[0] + 1, to.get(i)[1]);
				}
				return Math.min(start + Math.max(0, Math.min(offset, length)), after.length());
			}
		}
		return after.length();
	}

	/**
	 * 머리글 줄에서 시작하는 표를 찾는다. markdown-it 처럼 바깥쪽부터 인용·목록을 한 겹씩 벗기며 표인지 본다.
	 *
	 * @param lines   원문 줄 목록
	 * @param scanner 줄 해석기
	 * @param line    머리글 후보 줄 번호
	 * @return 열을 맞춘 표. 표가 아니면 null, 고치면 안 되는 표면 {@link #UNSAFE}
	 */
	private static Table tableAt(List<String> lines, BlockScanner scanner, int line) {
		List<Container> containers = new ArrayList<>();
		View view = scanner.strip(line, containers);
		boolean item = false;
		while (true) {
			int offset = item ? 0 : scanner.listOffset(line, containers, view.indent());
			if (offset > 0) {
				containers.add(new Container(false, offset));
				view = new View(view.start(), view.indent() - offset);
			}
			if (view.indent() >= BlockScanner.CODE_INDENT) {
				return null;
			}
			Table table = tableAt(lines, scanner, line, containers, view);
			if (table != null) {
				return item || !scanner.continuesInner(line, containers) ? table : UNSAFE;
			}
			Block next = scanner.enter(line, view);
			if (next == null || !item && scanner.isPlainNumber(line, containers, view)) {
				return null;
			}
			item = !next.containers().get(0).quote();
			containers.addAll(next.containers());
			view = next.view();
		}
	}

	/**
	 * @param lines      원문 줄 목록
	 * @param scanner    줄 해석기
	 * @param line       머리글 후보 줄 번호
	 * @param containers 표를 감싼 인용·목록
	 * @param header     그 안쪽에서 본 머리글 줄
	 * @return 열을 맞춘 표. 표가 아니면 null, 고치면 안 되는 표면 {@link #UNSAFE}
	 */
	private static Table tableAt(List<String> lines, BlockScanner scanner, int line, List<Container> containers,
			View header) {
		View delimiter = scanner.strip(line + 1, containers);
		if (delimiter == null || delimiter.indent() >= BlockScanner.CODE_INDENT) {
			return null;
		}
		List<String> aligns = alignments(lines.get(line + 1).substring(delimiter.start()));
		String headerText = trim(lines.get(line).substring(header.start()));
		if (aligns == null || headerText.indexOf('|') < 0) {
			return null;
		}
		List<String> headerCells = split(headerText);
		if (headerCells.size() != aligns.size()) {
			return null;
		}
		if (isOtherBlock(headerText)) {
			// 예: "- a | b" 다음 줄이 구분 줄인 경우. 앞에 목록이 있으면 목록 항목, 없으면 표가 된다
			return UNSAFE;
		}
		List<String> prefixes = new ArrayList<>();
		List<List<String>> rows = new ArrayList<>();
		prefixes.add(lines.get(line).substring(0, header.start()));
		rows.add(headerCells);
		prefixes.add(lines.get(line + 1).substring(0, delimiter.start()));
		rows.add(null);
		for (int i = line + 2; i < lines.size(); i++) {
			View view = scanner.strip(i, containers);
			String text = view == null ? "" : trim(lines.get(i).substring(view.start()));
			if (text.isEmpty() || view.indent() >= BlockScanner.CODE_INDENT || isOtherBlock(text)) {
				break;
			}
			prefixes.add(lines.get(i).substring(0, view.start()));
			rows.add(split(text));
		}
		return new Table(line, layout(prefixes, rows, aligns));
	}

	/**
	 * @param text 앞뒤 공백을 뺀 줄 (빈 줄 제외)
	 * @return 표의 줄이 아니라 헤딩·목록 등 다른 블록이 시작되는 줄이면 true
	 */
	private static boolean isOtherBlock(String text) {
		return text.charAt(0) != '|' && OTHER_BLOCK.matcher(text).matches();
	}

	/**
	 * 칸마다 공백을 채워 줄을 다시 만든다.
	 *
	 * @param prefixes 줄마다 표 앞에 있던 텍스트 (들여쓰기, 인용·목록 표식)
	 * @param rows     줄마다의 칸 (구분 줄은 null). 머리글보다 칸이 많은 줄은 남는 칸도 그대로 둔다
	 * @param aligns   열마다의 정렬 ("", left, right, center)
	 * @return 열을 맞춘 줄 목록
	 */
	private static List<String> layout(List<String> prefixes, List<List<String>> rows, List<String> aligns) {
		List<Integer> widths = new ArrayList<>(Collections.nCopies(aligns.size(), MIN_WIDTH));
		for (List<String> row : rows) {
			for (int c = 0; row != null && c < row.size(); c++) {
				if (c == widths.size()) {
					widths.add(MIN_WIDTH);
				}
				widths.set(c, Math.max(widths.get(c), TextWidth.of(row.get(c))));
			}
		}
		List<String> result = new ArrayList<>();
		for (int r = 0; r < rows.size(); r++) {
			List<String> row = rows.get(r);
			StringBuilder line = new StringBuilder(prefixes.get(r)).append('|');
			int count = row == null ? aligns.size() : Math.max(aligns.size(), row.size());
			for (int c = 0; c < count; c++) {
				String align = c < aligns.size() ? aligns.get(c) : "";
				String cell = row == null ? delimiter(align, widths.get(c)) : c < row.size() ? row.get(c) : "";
				int space = widths.get(c) - TextWidth.of(cell);
				int left = align.equals("right") ? space : align.equals("center") ? space / 2 : 0;
				line.append(' ').append(" ".repeat(left)).append(cell).append(" ".repeat(space - left)).append(" |");
			}
			result.add(line.toString());
		}
		return result;
	}

	/**
	 * @param align 정렬 ("", left, right, center)
	 * @param width 열 너비
	 * @return 구분 줄의 칸 하나
	 */
	private static String delimiter(String align, int width) {
		String left = align.equals("left") || align.equals("center") ? ":" : "";
		String right = align.equals("right") || align.equals("center") ? ":" : "";
		return left + "-".repeat(width - left.length() - right.length()) + right;
	}

	/**
	 * 구분 줄({@code |---|:-:|})에서 열마다의 정렬을 읽는다.
	 *
	 * @param text 인용·목록을 벗긴 줄
	 * @return 정렬 목록 ("", left, right, center). 구분 줄이 아니면 null
	 */
	private static List<String> alignments(String text) {
		if (text.length() < 2 || text.charAt(0) == '>' || text.charAt(0) == '-' && Character.isWhitespace(text.charAt(1))) {
			return null;
		}
		String[] cells = text.split("\\|", -1);
		List<String> aligns = new ArrayList<>();
		for (int i = 0; i < cells.length; i++) {
			String cell = cells[i].strip();
			if (cell.isEmpty() && (i == 0 || i == cells.length - 1)) {
				continue;
			}
			if (!DELIMITER_CELL.matcher(cell).matches()) {
				return null;
			}
			boolean left = cell.startsWith(":");
			boolean right = cell.endsWith(":");
			aligns.add(left && right ? "center" : right ? "right" : left ? "left" : "");
		}
		return aligns;
	}

	/**
	 * 줄을 칸으로 나눈다. 바로 앞에 {@code \} 가 있는 {@code |} 는 글자로 본다.
	 *
	 * @param text 앞뒤 공백을 뺀 줄
	 * @return 앞뒤 공백을 뺀 칸 목록
	 */
	private static List<String> split(String text) {
		List<String> cells = new ArrayList<>();
		List<int[]> ranges = cellRanges(text, 0);
		for (int[] range : ranges) {
			cells.add(trim(text.substring(range[0], range[1])));
		}
		return cells;
	}

	/**
	 * @param text 줄
	 * @param from 표가 시작되는 위치
	 * @return 칸마다의 [시작, 끝) 위치. 줄 맨 앞·맨 뒤의 {@code |} 바깥쪽은 칸으로 치지 않는다
	 */
	static List<int[]> cellRanges(String text, int from) {
		List<int[]> ranges = new ArrayList<>();
		int start = from;
		for (int i = from; i < text.length(); i++) {
			if (text.charAt(i) == '|' && (i == from || text.charAt(i - 1) != '\\')) {
				if (i > from) {
					ranges.add(new int[] { start, i });
				}
				start = i + 1;
			}
		}
		if (start < text.length()) {
			ranges.add(new int[] { start, text.length() });
		}
		return ranges;
	}

	/**
	 * @param text  줄
	 * @param range {@link #cellRanges} 가 찾은 칸
	 * @return 칸에서 앞뒤 공백을 뺀 내용의 [시작, 끝) 위치. 빈 칸이면 첫 공백 다음의 빈 범위
	 */
	static int[] content(String text, int[] range) {
		int start = trimStart(text, range[0], range[1]);
		if (start == range[1]) {
			int inside = Math.min(range[0] + 1, range[1]);
			return new int[] { inside, inside };
		}
		return new int[] { start, trimEnd(text, start, range[1]) };
	}

	/**
	 * JS 의 trim() 과 같은 문자(줄바꿈 없는 공백, BOM 포함)를 앞뒤에서 뺀다. 칸 나누기가 Preview 와 어긋나지 않게 한다.
	 *
	 * @param text 원본
	 * @return 앞뒤 공백을 뺀 텍스트
	 */
	private static String trim(String text) {
		int start = trimStart(text, 0, text.length());
		return text.substring(start, Math.max(start, trimEnd(text, start, text.length())));
	}

	/**
	 * @param text  원본
	 * @param start 시작 위치
	 * @param end   끝 위치 (제외)
	 * @return 앞쪽 공백을 건너뛴 위치
	 */
	private static int trimStart(String text, int start, int end) {
		int pos = start;
		while (pos < end && isSpace(text.charAt(pos))) {
			pos++;
		}
		return pos;
	}

	/**
	 * @param text  원본
	 * @param start 시작 위치
	 * @param end   끝 위치 (제외)
	 * @return 뒤쪽 공백을 뺀 끝 위치
	 */
	private static int trimEnd(String text, int start, int end) {
		int pos = end;
		while (pos > start && isSpace(text.charAt(pos - 1))) {
			pos--;
		}
		return pos;
	}

	/**
	 * @param c 문자
	 * @return JS 의 trim() 이 공백으로 보는 문자면 true
	 */
	private static boolean isSpace(char c) {
		return c == '\uFEFF' || Character.isSpaceChar(c) || c >= '\t' && c <= '\r';
	}
}

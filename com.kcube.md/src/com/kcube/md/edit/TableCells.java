package com.kcube.md.edit;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.jface.text.TextUtilities;
import org.eclipse.ui.texteditor.ITextEditor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.edit.TableFormatter.Table;

/**
 * Source 의 표에서 칸을 옮겨 다니고 행과 열을 넣고 뺀다. 그때마다 열 너비도 맞춘다.
 */
public final class TableCells {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(TableCells.class);

	/** 구분 줄({@code |---|})의 표 안 줄 번호 */
	private static final int DELIMITER = 1;

	/**
	 * 행과 열을 바꾸는 작업.
	 */
	enum Change {
		/** 아래에 행 넣기 */
		INSERT_ROW,
		/** 오른쪽에 열 넣기 */
		INSERT_COLUMN,
		/** 행 지우기 */
		DELETE_ROW,
		/** 열 지우기 */
		DELETE_COLUMN
	}

	/**
	 * 커서가 있는 칸.
	 *
	 * @param lines  원문 줄 목록
	 * @param table  열을 맞춘 표
	 * @param row    표 안의 줄 번호 (0 은 머리글, 1 은 구분 줄)
	 * @param column 열 번호
	 */
	private record Cell(List<String> lines, Table table, int row, int column) {
	}

	private TableCells() {
	}

	/**
	 * Tab 또는 Shift+Tab 으로 옆 칸으로 옮기고 그 내용을 고른다. 마지막 칸에서 Tab 을 누르면 행을 더한다.
	 *
	 * @param editor 텍스트 에디터
	 * @param back   앞 칸으로 가면 true
	 * @return 옮겼으면 true. 표 안이 아니거나 여러 줄을 골랐으면 false
	 */
	public static boolean move(ITextEditor editor, boolean back) {
		IDocument document = SourceEdits.document(editor);
		if (document == null || !(editor.getSelectionProvider().getSelection() instanceof ITextSelection selection)) {
			return false;
		}
		try {
			Cell cell = cell(document, selection, true);
			if (cell == null) {
				return false;
			}
			List<String> rows = cell.table().lines();
			int row = cell.row();
			int column = cell.column() + (back ? -1 : 1);
			if (row == DELIMITER || column < 0 || column >= count(rows, row)) {
				row = back ? row - 1 : row + 1;
				row = row != DELIMITER ? row : back ? 0 : DELIMITER + 1;
				column = back && row >= 0 ? count(rows, row) - 1 : 0;
			}
			if (row == rows.size()) {
				rows = reformat(cell, insertRow(rows, row));
			}
			if (rows != null) {
				write(editor, document, cell, rows, Math.max(0, row), column);
			}
			return true;
		} catch (BadLocationException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to move in the table", e);
			}
			return false;
		}
	}

	/**
	 * 커서가 있는 칸을 기준으로 행이나 열을 넣거나 뺀다. 할 수 없으면 상태 줄로 알린다.
	 *
	 * @param editor    텍스트 에디터
	 * @param document  문서
	 * @param selection 커서
	 * @param change    할 작업
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	static void change(ITextEditor editor, IDocument document, ITextSelection selection, Change change)
			throws BadLocationException {
		Cell cell = cell(document, selection, false);
		if (cell == null) {
			SourceEdits.status(editor, "No table at the cursor.");
			return;
		}
		List<String> rows = cell.table().lines();
		int row = cell.row();
		int column = Math.min(cell.column(), count(rows, DELIMITER) - 1);
		List<String> next;
		switch (change) {
		case INSERT_ROW:
			row = Math.max(row, DELIMITER) + 1;
			column = 0;
			next = insertRow(rows, row);
			break;
		case DELETE_ROW:
			if (row <= DELIMITER) {
				SourceEdits.status(editor, "The header row cannot be deleted.");
				return;
			}
			next = new ArrayList<>(rows);
			next.remove(row);
			row = Math.min(row, next.size() - 1);
			break;
		case INSERT_COLUMN:
			next = insertColumn(rows, column++);
			break;
		default:
			if (count(rows, DELIMITER) == 1) {
				SourceEdits.status(editor, "The only column cannot be deleted.");
				return;
			}
			next = deleteColumn(rows, column);
			column = Math.min(column, count(rows, DELIMITER) - 2);
			break;
		}
		List<String> formatted = reformat(cell, next);
		if (formatted != null) {
			SourceEdits.status(editor, null);
			write(editor, document, cell, formatted, row == DELIMITER ? 0 : row, column);
		}
	}

	/**
	 * @param document  문서
	 * @param selection 커서 또는 한 줄 안의 선택 영역
	 * @param inside    true 면 커서가 첫 {@code |} 앞에 있을 때(줄 들여쓰기) 표 밖으로 본다
	 * @return 커서가 있는 칸. 표 안이 아니거나 여러 줄을 골랐으면 null
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static Cell cell(IDocument document, ITextSelection selection, boolean inside) throws BadLocationException {
		int line = document.getLineOfOffset(selection.getOffset());
		IRegion region = document.getLineInformation(line);
		int caret = selection.getOffset() - region.getOffset();
		String before = document.get(region.getOffset(), region.getLength());
		// 문서 전체를 해석하기 전에 빠르게 거른다
		if (before.indexOf('|') < 0 || caret + selection.getLength() > region.getLength()) {
			return null;
		}
		List<String> lines = SourceLines.of(document);
		for (Table table : TableFormatter.format(lines)) {
			if (table.first() <= line && line <= table.last()) {
				int row = line - table.first();
				String after = table.lines().get(row);
				int start = after.indexOf('|');
				if (inside && caret <= start && before.startsWith("|", start)) {
					return null;
				}
				int moved = TableFormatter.moveCaret(before, after, caret);
				List<int[]> cells = TableFormatter.cellRanges(after, start);
				int column = 0;
				while (column < cells.size() - 1 && moved > cells.get(column)[1]) {
					column++;
				}
				return new Cell(lines, table, row, column);
			}
		}
		return null;
	}

	/**
	 * @param rows 열을 맞춘 표의 줄 목록
	 * @param row  표 안의 줄 번호
	 * @return 그 줄의 칸 수
	 */
	private static int count(List<String> rows, int row) {
		return TableFormatter.cellRanges(rows.get(row), rows.get(row).indexOf('|')).size();
	}

	/**
	 * @param rows 열을 맞춘 표의 줄 목록
	 * @param row  새 행이 들어갈 줄 번호
	 * @return 빈 행을 넣은 줄 목록
	 */
	private static List<String> insertRow(List<String> rows, int row) {
		String delimiter = rows.get(DELIMITER);
		List<String> next = new ArrayList<>(rows);
		// 구분 줄 앞의 들여쓰기와 인용 표시를 따른다. 머리글 줄에는 목록 표시가 있을 수 있다
		next.add(row, delimiter.substring(0, delimiter.indexOf('|')) + "|" + "  |".repeat(count(rows, DELIMITER)));
		return next;
	}

	/**
	 * @param rows   열을 맞춘 표의 줄 목록
	 * @param column 새 열의 왼쪽 열 번호
	 * @return 빈 열을 넣은 줄 목록
	 */
	private static List<String> insertColumn(List<String> rows, int column) {
		List<String> next = new ArrayList<>();
		for (String row : rows) {
			int end = TableFormatter.cellRanges(row, row.indexOf('|')).get(column)[1];
			next.add(row.substring(0, end) + (next.size() == DELIMITER ? "| --- " : "|  ") + row.substring(end));
		}
		return next;
	}

	/**
	 * @param rows   열을 맞춘 표의 줄 목록
	 * @param column 지울 열 번호
	 * @return 열을 뺀 줄 목록
	 */
	private static List<String> deleteColumn(List<String> rows, int column) {
		List<String> next = new ArrayList<>();
		for (String row : rows) {
			int[] range = TableFormatter.cellRanges(row, row.indexOf('|')).get(column);
			next.add(row.substring(0, range[0]) + row.substring(range[1] + 1));
		}
		return next;
	}

	/**
	 * 바꾼 표의 열 너비를 다시 맞춘다.
	 *
	 * @param cell 바꾸기 전의 칸
	 * @param rows 바꾼 표의 줄 목록
	 * @return 열을 맞춘 줄 목록. 바꾸면 표가 달라져 버리는 경우 null
	 */
	private static List<String> reformat(Cell cell, List<String> rows) {
		Table table = cell.table();
		List<String> lines = new ArrayList<>(cell.lines().subList(0, table.first()));
		lines.addAll(rows);
		lines.addAll(cell.lines().subList(table.last() + 1, cell.lines().size()));
		return TableFormatter.format(lines).stream()
				.filter(next -> next.first() == table.first() && next.lines().size() == rows.size()).map(Table::lines)
				.findFirst().orElse(null);
	}

	/**
	 * 바뀐 줄만 문서에 쓰고, 칸의 내용을 고른다. 빈 칸이면 그 안에 커서를 둔다.
	 *
	 * @param editor   텍스트 에디터
	 * @param document 문서
	 * @param cell     바꾸기 전의 칸
	 * @param rows     새 표의 줄 목록
	 * @param row      고를 칸의 표 안 줄 번호
	 * @param column   고를 칸의 열 번호
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static void write(ITextEditor editor, IDocument document, Cell cell, List<String> rows, int row, int column)
			throws BadLocationException {
		int first = cell.table().first();
		List<String> old = cell.lines().subList(first, cell.table().last() + 1);
		if (!old.equals(rows) && !SourceEdits.apply(editor, target -> replace(target, first, old, rows))) {
			return;
		}
		String text = rows.get(row);
		int[] content = TableFormatter.content(text, TableFormatter.cellRanges(text, text.indexOf('|')).get(column));
		editor.selectAndReveal(document.getLineOffset(first + row) + content[0], content[1] - content[0]);
	}

	/**
	 * @param document 문서
	 * @param first    표의 첫 줄 번호
	 * @param old      지금 줄 목록
	 * @param rows     새 줄 목록
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static void replace(IDocument document, int first, List<String> old, List<String> rows)
			throws BadLocationException {
		int same = Math.min(old.size(), rows.size());
		int head = 0;
		while (head < same && old.get(head).equals(rows.get(head))) {
			head++;
		}
		int tail = 0;
		while (tail < same - head && old.get(old.size() - 1 - tail).equals(rows.get(rows.size() - 1 - tail))) {
			tail++;
		}
		String newLine = TextUtilities.getDefaultLineDelimiter(document);
		// 줄을 통째로 넣거나 뺄 때는 윗줄 끝부터 바꾼다
		boolean whole = head > 0 && (head + tail == old.size() || head + tail == rows.size());
		int start = whole ? end(document, first + head - 1) : document.getLineOffset(first + head);
		int end = end(document, first + old.size() - tail - 1);
		StringBuilder text = new StringBuilder();
		for (int i = head; i < rows.size() - tail; i++) {
			text.append(whole || i > head ? newLine : "").append(rows.get(i));
		}
		document.replace(start, end - start, text.toString());
	}

	/**
	 * @param document 문서
	 * @param line     줄 번호
	 * @return 줄바꿈을 뺀 줄 끝의 위치
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static int end(IDocument document, int line) throws BadLocationException {
		IRegion region = document.getLineInformation(line);
		return region.getOffset() + region.getLength();
	}
}

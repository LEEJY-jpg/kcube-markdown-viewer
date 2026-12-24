package com.kcube.md.edit;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;

import com.kcube.md.edit.TableFormatter.Table;
import com.kcube.md.util.BlockScanner.Block;
import com.kcube.md.util.BlockScanner.Container;

/**
 * 스프레드시트에서 복사한 셀(탭으로 나눈 글)을 Markdown 표로 바꾼다.
 */
final class PastedTable {

	private PastedTable() {
	}

	/**
	 * 탭으로 나눈 글을 표의 줄로 바꾼다. 첫 줄이 머리글이 된다.
	 *
	 * @param text 붙여 넣을 글
	 * @return 열을 맞춘 표의 줄 목록. 줄마다 칸 수가 같은 두 줄 이상의 표가 아니면 null
	 */
	static List<String> lines(String text) {
		if (text.indexOf('\t') < 0) {
			return null;
		}
		List<List<String>> rows = rows(text.replace("\r\n", "\n").replace('\r', '\n'));
		int columns = rows.get(0).size();
		// 첫 칸이 모두 비었으면 표가 아니라 탭으로 들여쓴 글이다
		if (rows.size() < 2 || columns < 2 || rows.stream().anyMatch(row -> row.size() != columns)
				|| rows.stream().allMatch(row -> row.get(0).isBlank())) {
			return null;
		}
		List<String> lines = new ArrayList<>();
		for (List<String> row : rows) {
			StringBuilder line = new StringBuilder("|");
			for (String cell : row) {
				line.append(' ').append(escape(cell)).append(" |");
			}
			lines.add(line.toString());
			if (lines.size() == 1) {
				lines.add("|" + "---|".repeat(columns));
			}
		}
		List<Table> tables = TableFormatter.format(lines);
		return tables.size() == 1 && tables.get(0).lines().size() == lines.size() ? tables.get(0).lines() : lines;
	}

	/**
	 * @param cell 칸의 내용
	 * @return 표 안에서 글자 그대로 보이는 내용. 칸 안의 줄바꿈은 {@code <br>} 로 바꾼다
	 */
	private static String escape(String cell) {
		return cell.strip().replace("|", "\\|").replaceAll("<(?=[a-zA-Z/!?])", "\\\\<").replaceAll("[ \\t]*\\n[ \\t]*", "<br>")
				.replace('\t', ' ');
	}

	/**
	 * 줄과 칸으로 나눈다. 줄바꿈이나 탭이 든 칸은 스프레드시트가 큰따옴표로 감싸고, 안의 큰따옴표는 두 번 쓴다.
	 *
	 * @param text 줄바꿈을 \n 으로 맞춘 글
	 * @return 줄마다의 칸 목록 (맨 끝의 빈 줄은 뺀다)
	 */
	private static List<List<String>> rows(String text) {
		List<List<String>> rows = new ArrayList<>();
		List<String> row = new ArrayList<>();
		int at = 0;
		while (at <= text.length()) {
			int end = quotedEnd(text, at);
			if (end > 0) {
				row.add(text.substring(at + 1, end - 1).replace("\"\"", "\""));
			} else {
				end = at;
				while (end < text.length() && text.charAt(end) != '\t' && text.charAt(end) != '\n') {
					end++;
				}
				row.add(text.substring(at, end));
			}
			if (end >= text.length() || text.charAt(end) == '\n') {
				rows.add(row);
				row = new ArrayList<>();
			}
			at = end + 1;
		}
		while (rows.size() > 1 && rows.get(rows.size() - 1).equals(List.of(""))) {
			rows.remove(rows.size() - 1);
		}
		return rows;
	}

	/**
	 * @param text 글
	 * @param at   칸의 시작
	 * @return 큰따옴표로 감싼 칸이고 안에 줄바꿈이나 탭이 있으면 닫는 따옴표 다음 위치, 아니면 -1
	 */
	private static int quotedEnd(String text, int at) {
		if (at >= text.length() || text.charAt(at) != '"') {
			return -1;
		}
		boolean needed = false;
		for (int i = at + 1; i < text.length(); i++) {
			char c = text.charAt(i);
			needed |= c == '\n' || c == '\t';
			if (c == '"') {
				if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
					i++;
				} else {
					boolean closed = i + 1 == text.length() || text.charAt(i + 1) == '\t' || text.charAt(i + 1) == '\n';
					return needed && closed ? i + 1 : -1;
				}
			}
		}
		return -1;
	}

	/**
	 * 표를 넣을 자리에 맞춘다. 앞뒤 글과는 빈 줄로 나누고, 목록이나 인용 안이면 그 안에 들어가도록 줄마다 표시를 붙인다.
	 *
	 * @param document 문서
	 * @param offset   바꿀 영역의 시작
	 * @param length   바꿀 영역의 길이
	 * @param table    표의 줄 목록
	 * @param newLine  줄바꿈 문자
	 * @return 넣을 글. 다른 표 안이라 넣을 수 없으면 null
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	static String fit(IDocument document, int offset, int length, List<String> table, String newLine)
			throws BadLocationException {
		int line = document.getLineOfOffset(offset);
		int last = document.getLineOfOffset(offset + length);
		List<String> lines = SourceLines.of(document);
		if (TableFormatter.format(lines).stream().anyMatch(other -> other.first() <= last && line <= other.last())) {
			return null;
		}
		Block block = new SourceLines(lines, line).scanner().open(line);
		StringBuilder prefix = new StringBuilder();
		for (Container container : block.containers()) {
			prefix.append(container.quote() ? "> " : " ".repeat(container.offset()));
		}
		String blank = newLine + prefix.toString().stripTrailing();
		int start = offset - document.getLineOffset(line);
		boolean text = start > block.view().start();
		IRegion end = document.getLineInformation(last);
		boolean rest = !document.get(offset + length, end.getOffset() + end.getLength() - offset - length).isBlank();
		StringBuilder result = new StringBuilder();
		if (text) {
			result.append(blank).append(newLine).append(prefix);
		} else if (block.containers().isEmpty() && line > 0 && !lines.get(line - 1).isBlank()) {
			result.append(newLine);
		}
		result.append(String.join(newLine + prefix, table));
		if (rest) {
			result.append(blank).append(newLine).append(prefix);
		} else if (last + 1 < lines.size() && !lines.get(last + 1).isBlank()) {
			result.append(blank);
		}
		return result.toString();
	}
}

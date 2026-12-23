package com.kcube.md.edit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;

import com.kcube.md.edit.InlineText.Range;
import com.kcube.md.edit.TableFormatter.Table;
import com.kcube.md.util.BlockScanner;
import com.kcube.md.util.BlockScanner.Block;
import com.kcube.md.util.BlockScanner.Container;

/**
 * 원문 줄에서 강조나 링크를 넣을 수 있는 본문 자리를 찾는다. 목록·인용·헤딩 표시와 코드 블록은 뺀다.
 */
final class SourceLines {

	/** 헤딩 표시 */
	private static final Pattern HEADING = Pattern.compile("#{1,6}(?:[ \\t]+|$)");

	/** 작업 목록의 체크박스 */
	private static final Pattern TASK = Pattern.compile("\\[[ xX]\\](?:[ \\t]+|$)");

	/** 구분선이나 Setext 헤딩 밑줄 */
	private static final Pattern RULE = Pattern.compile("([-*_])(?:[ \\t]*\\1){2,}[ \\t]*|=+[ \\t]*|-+[ \\t]*");

	/** 원문 줄 목록 (줄바꿈 문자 제외) */
	private final List<String> _lines;

	/** 인용·목록·코드 블록 해석기 */
	private final BlockScanner _scanner;

	/** 줄마다, 문법을 해석하지 않는 블록(펜스 코드·수식·HTML) 안이면 true */
	private final boolean[] _opaque;

	/**
	 * @param lines 원문 줄 목록 (줄바꿈 문자 제외)
	 * @param last  살펴볼 마지막 줄 번호
	 */
	SourceLines(List<String> lines, int last) {
		_lines = lines;
		_scanner = new BlockScanner(lines);
		_opaque = new boolean[lines.size()];
		for (int i = 0; i <= last; i++) {
			int next = _scanner.skipOpaque(i);
			if (next > i) {
				Arrays.fill(_opaque, i, next, true);
				i = next - 1;
			}
		}
	}

	/**
	 * @param document 문서
	 * @return 문서의 줄 목록 (줄바꿈 문자 제외)
	 * @throws BadLocationException 읽는 동안 문서가 바뀐 경우
	 */
	static List<String> of(IDocument document) throws BadLocationException {
		List<String> lines = new ArrayList<>(document.getNumberOfLines());
		for (int i = 0; i < document.getNumberOfLines(); i++) {
			IRegion region = document.getLineInformation(i);
			lines.add(document.get(region.getOffset(), region.getLength()));
		}
		return lines;
	}

	/**
	 * @return 인용·목록·코드 블록 해석기
	 */
	BlockScanner scanner() {
		return _scanner;
	}

	/**
	 * @param line 줄 번호
	 * @return 코드·수식·HTML 블록 안이면 true
	 */
	boolean isCode(int line) {
		return _opaque[line] || _scanner.isIndentedCode(line);
	}

	/**
	 * 강조나 링크를 넣을 수 있는 자리를 찾는다. 표의 줄은 칸마다 따로 나눈다.
	 *
	 * @param line 줄 번호
	 * @return 줄 안의 범위 목록. 코드 블록·구분선처럼 넣을 수 없는 줄이면 빈 목록
	 */
	List<Range> texts(int line) {
		if (isCode(line)) {
			return List.of();
		}
		String text = _lines.get(line);
		Block block = _scanner.open(line);
		int start = block.view().start();
		List<Container> containers = block.containers();
		if (!containers.isEmpty() && !containers.get(containers.size() - 1).quote()) {
			start = skip(TASK, text, start);
		}
		start = skip(HEADING, text, start);
		if (RULE.matcher(text).region(start, text.length()).matches()) {
			return List.of();
		}
		if (text.indexOf('|') >= 0) {
			for (Table table : TableFormatter.format(_lines)) {
				if (table.first() <= line && line <= table.last()) {
					return line == table.first() + 1 ? List.of() : cells(text, start);
				}
			}
		}
		return List.of(new Range(start, text.length()));
	}

	/**
	 * @param pattern 건너뛸 표시
	 * @param text    줄
	 * @param start   찾을 위치
	 * @return 그 자리에 표시가 있으면 표시 다음 위치, 없으면 start
	 */
	private static int skip(Pattern pattern, String text, int start) {
		Matcher m = pattern.matcher(text).region(start, text.length());
		return m.lookingAt() ? m.end() : start;
	}

	/**
	 * 표의 줄을 칸으로 나눈다.
	 *
	 * @param text  줄
	 * @param start 본문이 시작되는 위치
	 * @return 양 끝 공백을 뺀 칸의 범위 목록
	 */
	private static List<Range> cells(String text, int start) {
		List<Range> cells = new ArrayList<>();
		int from = start;
		for (int i = start; i <= text.length(); i++) {
			if (i < text.length() && text.charAt(i) == '\\') {
				i++;
			} else if (i >= text.length() || text.charAt(i) == '|') {
				int end = Math.min(i, text.length());
				if (end > from || i < text.length() && from > start) {
					cells.add(cell(text, from, end));
				}
				from = i + 1;
			}
		}
		return cells;
	}

	/**
	 * @param text 줄
	 * @param from 칸의 시작
	 * @param to   칸의 끝
	 * @return 양 끝 공백을 뺀 범위. 빈 칸이면 첫 공백 다음의 빈 범위
	 */
	private static Range cell(String text, int from, int to) {
		int start = from;
		int end = to;
		while (start < end && Character.isWhitespace(text.charAt(start))) {
			start++;
		}
		while (end > start && Character.isWhitespace(text.charAt(end - 1))) {
			end--;
		}
		return start < end ? new Range(start, end) : new Range(Math.min(from + 1, to), Math.min(from + 1, to));
	}
}

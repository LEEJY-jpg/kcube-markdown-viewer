package com.kcube.md.edit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.DefaultIndentLineAutoEditStrategy;
import org.eclipse.jface.text.DocumentCommand;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;

import com.kcube.md.util.BlockScanner;
import com.kcube.md.util.BlockScanner.Block;
import com.kcube.md.util.BlockScanner.Container;
import com.kcube.md.util.BlockScanner.View;

/**
 * 목록이나 인용에서 Enter 를 누르면 다음 항목의 표시를 넣는다. 내용이 없는 항목에서 누르면 그 표시를 지워 목록을 끝낸다.
 * 그 밖의 줄에서는 기본 동작(앞줄 들여쓰기 유지)을 따른다.
 */
public class ListContinuation extends DefaultIndentLineAutoEditStrategy {

	/** 목록이나 인용일 수 있는 줄. 문서 전체를 해석하기 전에 빠르게 거른다 */
	private static final Pattern CANDIDATE = Pattern.compile("[ \\t]*(?:>|(?:[-*+]|\\d{1,9}[.)])(?:[ \\t]|$)).*");

	/** 번호 목록 표식. 그룹 1 은 번호, 2 는 구분 기호 */
	private static final Pattern NUMBER = Pattern.compile("(\\d{1,9})([.)])");

	/** 작업 목록의 체크박스와 뒤따르는 공백 */
	private static final Pattern TASK = Pattern.compile("\\[[ xX]\\](?:([ \\t]+)|$)");

	/** 구분선 */
	private static final Pattern RULE = Pattern.compile("([-*_])(?:[ \\t]*\\1){2,}[ \\t]*");

	/** 번호 표식이 될 수 있는 가장 큰 수 */
	private static final int MAX_NUMBER = 999_999_999;

	/**
	 * 줄에 직접 쓰인 목록·인용 표시 하나.
	 *
	 * @param depth 바깥에서부터 센 겹 수 (0 부터)
	 * @param quote 인용이면 true
	 * @param start 표시의 줄 안 위치
	 * @param end   표시와 뒤 공백 다음의 줄 안 위치
	 */
	private record Level(int depth, boolean quote, int start, int end) {
	}

	/**
	 * Enter 입력이면 목록·인용을 잇고, 아니면 기본 동작을 한다.
	 *
	 * @param document 문서
	 * @param command  문서를 바꾸려는 명령
	 */
	@Override
	public void customizeDocumentCommand(IDocument document, DocumentCommand command) {
		if (command.length == 0 && command.text != null
				&& Arrays.asList(document.getLegalLineDelimiters()).contains(command.text)) {
			try {
				if (continueList(document, command)) {
					return;
				}
			} catch (BadLocationException e) {
				// 위치를 벗어나면 기본 동작을 한다
			}
		}
		super.customizeDocumentCommand(document, command);
	}

	/**
	 * @param document 문서
	 * @param command  줄바꿈을 넣으려는 명령
	 * @return 목록이나 인용을 잇거나 끝냈으면 true
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static boolean continueList(IDocument document, DocumentCommand command) throws BadLocationException {
		int line = document.getLineOfOffset(command.offset);
		IRegion region = document.getLineInformation(line);
		String text = document.get(region.getOffset(), region.getLength());
		if (!CANDIDATE.matcher(text).matches()) {
			return false;
		}
		List<String> lines = SourceLines.of(document);
		SourceLines source = new SourceLines(lines, line);
		if (source.isCode(line)) {
			return false;
		}
		List<Level> levels = levels(source.scanner(), lines, line);
		if (levels.isEmpty()) {
			return false;
		}
		Level last = levels.get(levels.size() - 1);
		Matcher task = TASK.matcher(text).region(last.end(), text.length());
		boolean hasTask = !last.quote() && task.lookingAt();
		int content = hasTask ? task.end() : last.end();
		int caret = command.offset - region.getOffset();
		if (text.substring(content).isBlank()) {
			if (caret < last.end()) {
				return false;
			}
			command.offset = region.getOffset();
			command.length = text.length();
			command.text = outer(source.scanner(), lines, line, levels);
			return true;
		}
		if (caret < content) {
			return false;
		}
		int next = caret;
		while (next < text.length() && Character.isWhitespace(text.charAt(next))) {
			next++;
		}
		command.length = next - caret;
		String box = hasTask ? "[ ]" + (task.group(1) != null ? task.group(1) : " ") : "";
		command.text += prefix(source.scanner(), lines, line, levels) + box;
		return true;
	}

	/**
	 * 줄에 직접 쓰인 목록·인용 표시를 바깥쪽부터 찾는다.
	 *
	 * @param scanner 블록 해석기
	 * @param lines   원문 줄 목록
	 * @param line    줄 번호
	 * @return 표시 목록. 구분선이거나 표시가 없으면 빈 목록
	 */
	private static List<Level> levels(BlockScanner scanner, List<String> lines, int line) {
		String text = lines.get(line);
		List<Container> containers = new ArrayList<>();
		List<Level> levels = new ArrayList<>();
		View view = scanner.strip(line, containers);
		while (true) {
			int offset = scanner.listOffset(line, containers, view.indent());
			if (offset > 0) {
				containers.add(new Container(false, offset));
				view = new View(view.start(), view.indent() - offset);
			}
			if (RULE.matcher(text).region(view.start(), text.length()).matches()) {
				return List.of();
			}
			Block next = scanner.enter(line, view);
			if (next == null) {
				return levels;
			}
			boolean quote = next.containers().get(0).quote();
			if (!quote && scanner.isPlainNumber(line, containers, view)) {
				return levels;
			}
			levels.add(new Level(containers.size(), quote, view.start(), next.view().start()));
			containers.addAll(next.containers());
			view = next.view();
		}
	}

	/**
	 * 다음 줄 앞에 넣을 글자를 만든다. 가장 안쪽 표시는 잇고, 그 바깥의 목록 표시는 같은 너비의 공백으로 바꾼다.
	 *
	 * @param scanner 블록 해석기
	 * @param lines   원문 줄 목록
	 * @param line    줄 번호
	 * @param levels  그 줄의 표시 목록
	 * @return 다음 줄 앞에 넣을 글자
	 */
	private static String prefix(BlockScanner scanner, List<String> lines, int line, List<Level> levels) {
		String text = lines.get(line);
		StringBuilder prefix = new StringBuilder(text.substring(0, levels.get(0).start()));
		for (Level level : levels) {
			String sign = text.substring(level.start(), level.end());
			if (level.quote()) {
				prefix.append(sign.length() > 1 ? sign : "> ");
			} else if (level == levels.get(levels.size() - 1)) {
				prefix.append(next(sign, isSameNumber(scanner, lines, line, level)));
			} else {
				prefix.append(sign.replaceAll("[^\\t]", " "));
			}
		}
		return prefix.toString();
	}

	/**
	 * 내용이 없는 항목을 끝낸 뒤 줄에 남길 글자를 만든다. 다른 항목 안의 목록이었으면 바깥 목록의 다음 항목이 된다.
	 *
	 * @param scanner 블록 해석기
	 * @param lines   원문 줄 목록
	 * @param line    줄 번호
	 * @param levels  그 줄의 표시 목록
	 * @return 줄에 남길 글자
	 */
	private static String outer(BlockScanner scanner, List<String> lines, int line, List<Level> levels) {
		Level last = levels.get(levels.size() - 1);
		String kept = lines.get(line).substring(0, last.start());
		if (levels.size() > 1 || last.depth() == 0) {
			return kept.isBlank() ? "" : kept;
		}
		for (int i = line - 1; i >= 0; i--) {
			List<Level> above = levels(scanner, lines, i);
			for (int k = 0; k < above.size(); k++) {
				if (above.get(k).depth() == last.depth() - 1) {
					return above.get(k).quote() ? kept : prefix(scanner, lines, i, above.subList(0, k + 1));
				}
			}
		}
		return kept;
	}

	/**
	 * 바로 앞 항목과 번호가 같은지 본다. 모든 항목을 1. 로 쓰는 문서에서는 번호를 올리지 않기 위해서다.
	 *
	 * @param scanner 블록 해석기
	 * @param lines   원문 줄 목록
	 * @param line    줄 번호
	 * @param level   그 줄의 목록 표시
	 * @return 앞 항목과 번호가 같으면 true
	 */
	private static boolean isSameNumber(BlockScanner scanner, List<String> lines, int line, Level level) {
		String own = lines.get(line).substring(level.start(), level.end()).strip();
		if (!NUMBER.matcher(own).matches()) {
			return false;
		}
		for (int i = line - 1; i >= 0; i--) {
			for (Level above : levels(scanner, lines, i)) {
				if (above.depth() == level.depth() && !above.quote()) {
					return lines.get(i).substring(above.start(), above.end()).strip().equals(own);
				}
				if (above.depth() < level.depth() && !above.quote()) {
					return false;
				}
			}
			if (!lines.get(i).isBlank() && lines.get(i).charAt(0) > ' ' && levels(scanner, lines, i).isEmpty()) {
				return false;
			}
		}
		return false;
	}

	/**
	 * @param sign 목록 표시와 뒤 공백
	 * @param same 번호를 올리지 않으면 true
	 * @return 다음 항목의 표시와 뒤 공백
	 */
	private static String next(String sign, boolean same) {
		String marker = sign.strip();
		String gap = sign.length() > marker.length() ? sign.substring(marker.length()) : " ";
		Matcher m = NUMBER.matcher(marker);
		if (same || !m.matches()) {
			return marker + gap;
		}
		int number = Math.min(Integer.parseInt(m.group(1)) + 1, MAX_NUMBER);
		// 01. 처럼 자릿수를 맞춰 쓴 번호는 자릿수를 유지한다
		String digits = m.group(1).startsWith("0") && m.group(1).length() > 1
				? String.format("%0" + m.group(1).length() + "d", number) : Integer.toString(number);
		return digits + m.group(2) + gap;
	}
}

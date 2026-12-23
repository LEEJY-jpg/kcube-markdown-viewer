package com.kcube.md.edit;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.ui.texteditor.ITextEditor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.edit.TableFormatter.Table;

/**
 * 커서가 있는 표(선택 영역이 있으면 걸친 표 모두)의 열 너비를 맞추는 명령. 저장할 때 자동으로 하지는 않는다.
 */
public class FormatTableHandler extends AbstractHandler {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(FormatTableHandler.class);

	/**
	 * 표를 맞추고 커서를 같은 칸의 같은 글자에 둔다.
	 *
	 * @param event 명령 실행 이벤트
	 * @return 항상 null
	 */
	@Override
	public Object execute(ExecutionEvent event) {
		ITextEditor editor = SourceEdits.textEditor(event);
		IDocument document = SourceEdits.document(editor);
		if (document == null || !(editor.getSelectionProvider().getSelection() instanceof ITextSelection selection)) {
			return null;
		}
		try {
			format(editor, document, selection);
		} catch (BadLocationException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to format table", e);
			}
		}
		return null;
	}

	/**
	 * @param editor    텍스트 에디터
	 * @param document  문서
	 * @param selection 선택 영역 또는 커서
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static void format(ITextEditor editor, IDocument document, ITextSelection selection)
			throws BadLocationException {
		int first = document.getLineOfOffset(selection.getOffset());
		int last = document.getLineOfOffset(selection.getOffset() + selection.getLength());
		List<String> lines = new ArrayList<>();
		for (int i = 0; i < document.getNumberOfLines(); i++) {
			IRegion region = document.getLineInformation(i);
			lines.add(document.get(region.getOffset(), region.getLength()));
		}
		List<Table> tables = TableFormatter.format(lines);
		tables.removeIf(table -> table.last() < first || table.first() > last);
		if (tables.isEmpty()) {
			SourceEdits.status(editor, "No table at the cursor.");
			return;
		}
		SourceEdits.status(editor, null);
		int column = selection.getOffset() - document.getLineOffset(first);
		boolean changed = tables.stream().anyMatch(table -> isChanged(table, lines));
		if (!changed || !SourceEdits.apply(editor, target -> replace(target, tables, lines))) {
			return;
		}
		if (selection.getLength() > 0) {
			int start = document.getLineOffset(first);
			IRegion end = document.getLineInformation(last);
			editor.selectAndReveal(start, end.getOffset() + end.getLength() - start);
		} else {
			String after = tables.get(0).lines().get(first - tables.get(0).first());
			int moved = TableFormatter.moveCaret(lines.get(first), after, column);
			editor.selectAndReveal(document.getLineOffset(first) + moved, 0);
		}
	}

	/**
	 * @param table 열을 맞춘 표
	 * @param lines 원문 줄 목록
	 * @return 원문과 다른 줄이 있으면 true
	 */
	private static boolean isChanged(Table table, List<String> lines) {
		return !table.lines().equals(lines.subList(table.first(), table.last() + 1));
	}

	/**
	 * 바뀐 줄만 문서에 쓴다.
	 *
	 * @param document 문서
	 * @param tables   열을 맞춘 표 목록
	 * @param lines    원문 줄 목록
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static void replace(IDocument document, List<Table> tables, List<String> lines)
			throws BadLocationException {
		for (Table table : tables) {
			for (int i = table.first(); i <= table.last(); i++) {
				String text = table.lines().get(i - table.first());
				if (!text.equals(lines.get(i))) {
					IRegion region = document.getLineInformation(i);
					document.replace(region.getOffset(), region.getLength(), text);
				}
			}
		}
	}
}

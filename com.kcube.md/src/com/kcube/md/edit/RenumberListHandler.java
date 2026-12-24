package com.kcube.md.edit;

import java.util.List;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.ui.texteditor.ITextEditor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 커서가 있거나 선택 영역이 걸친 번호 목록의 번호를 다시 매기는 명령.
 */
public class RenumberListHandler extends AbstractHandler {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(RenumberListHandler.class);

	/**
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
			List<String> lines = SourceLines.of(document);
			int first = document.getLineOfOffset(selection.getOffset());
			int last = document.getLineOfOffset(selection.getOffset() + Math.max(0, selection.getLength() - 1));
			ListNumbering.Result result = ListNumbering.renumber(lines, first, last);
			if (!result.found()) {
				SourceEdits.status(editor, "No numbered list here.");
			} else if (result.lines().equals(lines)) {
				SourceEdits.status(editor, "The list is already numbered in order.");
			} else if (SourceEdits.apply(editor, target -> SourceEdits.replaceLines(target, 0, lines, result.lines()))) {
				SourceEdits.status(editor, "List renumbered.");
			}
		} catch (BadLocationException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to renumber the list", e);
			}
		}
		return null;
	}
}

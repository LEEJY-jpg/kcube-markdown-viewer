package com.kcube.md.edit;

import java.util.Map;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.ui.texteditor.ITextEditor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.edit.TableCells.Change;

/**
 * 커서가 있는 표에 행과 열을 넣고 빼는 명령.
 */
public class TableHandler extends AbstractHandler {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(TableHandler.class);

	/** 명령 ID 마다의 작업 */
	private static final Map<String, Change> CHANGES = Map.of(
			"com.kcube.md.command.insertTableRow", Change.INSERT_ROW,
			"com.kcube.md.command.insertTableColumn", Change.INSERT_COLUMN,
			"com.kcube.md.command.deleteTableRow", Change.DELETE_ROW,
			"com.kcube.md.command.deleteTableColumn", Change.DELETE_COLUMN);

	/**
	 * @param event 명령 실행 이벤트
	 * @return 항상 null
	 */
	@Override
	public Object execute(ExecutionEvent event) {
		ITextEditor editor = SourceEdits.textEditor(event);
		IDocument document = SourceEdits.document(editor);
		Change change = CHANGES.get(event.getCommand().getId());
		if (document != null && change != null
				&& editor.getSelectionProvider().getSelection() instanceof ITextSelection selection) {
			try {
				TableCells.change(editor, document, selection, change);
			} catch (BadLocationException e) {
				if (_log.isErrorEnabled()) {
					_log.error("Failed to change table", e);
				}
			}
		}
		return null;
	}
}

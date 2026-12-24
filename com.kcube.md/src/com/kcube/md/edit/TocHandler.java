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

import com.kcube.md.link.TableOfContents;

/**
 * 목차를 넣거나, 이미 있으면 새로 고치는 명령.
 */
public class TocHandler extends AbstractHandler {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(TocHandler.class);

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
			List<String> updated = TableOfContents.update(lines, document.getLineOfOffset(selection.getOffset()));
			if (updated == null) {
				SourceEdits.status(editor, "No headings below the table of contents.");
			} else if (updated.equals(lines)) {
				SourceEdits.status(editor, "The table of contents is up to date.");
			} else if (SourceEdits.apply(editor, target -> SourceEdits.replaceLines(target, 0, lines, updated))) {
				SourceEdits.status(editor, "Table of contents updated.");
			}
		} catch (BadLocationException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to update the table of contents", e);
			}
		}
		return null;
	}

	/**
	 * 문서에 목차가 있고 헤딩과 다르면 새로 고친다. 없으면 넣지 않는다.
	 *
	 * @param editor 텍스트 에디터
	 */
	public static void refresh(ITextEditor editor) {
		IDocument document = SourceEdits.document(editor);
		if (document == null) {
			return;
		}
		try {
			List<String> lines = SourceLines.of(document);
			List<String> updated = TableOfContents.refresh(lines);
			if (!updated.equals(lines)) {
				SourceEdits.apply(editor, target -> SourceEdits.replaceLines(target, 0, lines, updated));
			}
		} catch (BadLocationException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to update the table of contents", e);
			}
		}
	}
}

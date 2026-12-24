package com.kcube.md.export;

import java.util.concurrent.CompletionException;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.editor.MarkdownMultiPageEditor;

/**
 * 활성 Markdown 에디터의 문서(또는 고른 줄)를 서식 있는 글자로 복사하는 명령. 끝나면 상태 줄에 알린다.
 */
public class CopyRichTextHandler extends AbstractHandler {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(CopyRichTextHandler.class);

	/**
	 * 복사를 시작한다. 렌더링은 비동기로 끝난다.
	 *
	 * @param event 명령 실행 이벤트
	 * @return 항상 null
	 */
	@Override
	public Object execute(ExecutionEvent event) {
		if (!(HandlerUtil.getActiveEditor(event) instanceof MarkdownMultiPageEditor editor)) {
			return null;
		}
		Shell shell = editor.getSite().getShell();
		editor.copyRichText().whenComplete((done, error) -> {
			if (shell.isDisposed()) {
				return;
			}
			if (error == null) {
				editor.getEditorSite().getActionBars().getStatusLineManager().setMessage("Copied as rich text");
				return;
			}
			Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
			if (_log.isErrorEnabled()) {
				_log.error("Failed to copy as rich text", cause);
			}
			MessageDialog.openError(shell, "Copy as Rich Text", "Failed to copy.\n\n" + cause.getMessage());
		});
		return null;
	}
}

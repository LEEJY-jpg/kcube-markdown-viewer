package com.kcube.md.edit;

import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.action.IStatusLineManager;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRewriteTarget;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.texteditor.ITextEditor;
import org.eclipse.ui.texteditor.ITextEditorExtension2;

import com.kcube.md.editor.MarkdownMultiPageEditor;

/**
 * Source 편집 명령들이 함께 쓰는 기능: 활성 에디터 찾기, 한 번에 되돌릴 수 있는 편집, 상태 줄 안내.
 */
final class SourceEdits {

	/**
	 * 문서를 바꾸는 작업.
	 */
	@FunctionalInterface
	interface Change {

		/**
		 * @param document 바꿀 문서
		 * @throws BadLocationException 위치가 문서를 벗어난 경우
		 */
		void apply(IDocument document) throws BadLocationException;
	}

	private SourceEdits() {
	}

	/**
	 * @param event 명령 실행 이벤트
	 * @return 활성 Markdown 에디터의 텍스트 에디터 (없으면 null)
	 */
	static ITextEditor textEditor(ExecutionEvent event) {
		IEditorPart editor = HandlerUtil.getActiveEditor(event);
		return editor instanceof MarkdownMultiPageEditor ? editor.getAdapter(ITextEditor.class) : null;
	}

	/**
	 * @param editor 텍스트 에디터 (null 허용)
	 * @return 에디터의 문서 (없으면 null)
	 */
	static IDocument document(ITextEditor editor) {
		return editor == null || editor.getDocumentProvider() == null ? null
				: editor.getDocumentProvider().getDocument(editor.getEditorInput());
	}

	/**
	 * @param editor 텍스트 에디터
	 * @return 고칠 수 있으면 true. 읽기 전용이면 이클립스가 쓰기 가능으로 바꿀지 묻는다
	 */
	static boolean editable(ITextEditor editor) {
		return !(editor instanceof ITextEditorExtension2 ext) || ext.validateEditorInputState();
	}

	/**
	 * 실행 취소 한 번으로 모두 되돌아가도록 묶어서 문서를 바꾼다. 읽기 전용이면 (이클립스의 확인을 거쳐) 바꾸지 않는다.
	 *
	 * @param editor 텍스트 에디터
	 * @param change 문서를 바꾸는 작업
	 * @return 바꿨으면 true
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	static boolean apply(ITextEditor editor, Change change) throws BadLocationException {
		if (!editable(editor)) {
			return false;
		}
		IRewriteTarget target = editor.getAdapter(IRewriteTarget.class);
		target.setRedraw(false);
		target.beginCompoundChange();
		try {
			change.apply(target.getDocument());
		} finally {
			target.endCompoundChange();
			target.setRedraw(true);
		}
		return true;
	}

	/**
	 * 상태 줄에 안내를 보여 준다.
	 *
	 * @param editor  텍스트 에디터
	 * @param message 안내 문구 (null 이면 지운다)
	 */
	static void status(ITextEditor editor, String message) {
		IStatusLineManager status = editor.getEditorSite().getActionBars().getStatusLineManager();
		if (status != null) {
			status.setMessage(message);
		}
	}
}

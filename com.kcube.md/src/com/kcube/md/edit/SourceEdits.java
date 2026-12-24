package com.kcube.md.edit;

import java.util.List;

import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.jface.action.IStatusLineManager;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.IRewriteTarget;
import org.eclipse.jface.text.TextUtilities;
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
	 * 이어진 줄들을 새 줄로 바꾼다. 앞뒤에서 같은 줄은 그대로 두고 달라진 줄만 쓴다.
	 *
	 * @param document 문서
	 * @param first    바꿀 첫 줄 번호
	 * @param old      지금 줄 목록 (한 줄 이상)
	 * @param lines    새 줄 목록 (한 줄 이상)
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	static void replaceLines(IDocument document, int first, List<String> old, List<String> lines)
			throws BadLocationException {
		int same = Math.min(old.size(), lines.size());
		int head = 0;
		while (head < same && old.get(head).equals(lines.get(head))) {
			head++;
		}
		int tail = 0;
		while (tail < same - head && old.get(old.size() - 1 - tail).equals(lines.get(lines.size() - 1 - tail))) {
			tail++;
		}
		String newLine = TextUtilities.getDefaultLineDelimiter(document);
		int from = first + head;
		int to = first + old.size() - tail;
		String text = String.join(newLine, lines.subList(head, lines.size() - tail));
		// 줄을 통째로 넣거나 뺄 때는 줄바꿈도 함께 넣거나 뺀다
		boolean whole = from == to || head + tail == lines.size();
		int start = whole && head > 0 ? end(document, from - 1) : document.getLineOffset(from);
		int end = !whole || head > 0 ? end(document, to - 1) : document.getLineOffset(to);
		if (from == to) {
			text = head > 0 ? newLine + text : text + newLine;
		}
		document.replace(start, end - start, text);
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

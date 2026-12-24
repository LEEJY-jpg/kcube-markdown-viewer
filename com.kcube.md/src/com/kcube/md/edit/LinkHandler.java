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

import com.kcube.md.edit.InlineEdits.Result;
import com.kcube.md.edit.InlineText.Range;

/**
 * 고른 글자나 커서가 닿은 낱말을 링크로 만드는 명령. 이미 링크 안이면 주소를 골라 고칠 수 있게 한다.
 */
public class LinkHandler extends AbstractHandler {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(LinkHandler.class);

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
			SourceEdits.status(editor, link(editor, document, selection.getOffset(), selection.getLength(), null));
		} catch (BadLocationException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to insert link", e);
			}
		}
		return null;
	}

	/**
	 * 고른 글자를 링크로 만든다. 주소를 주지 않으면 주소를 쓸 자리에 커서를 둔다.
	 *
	 * @param editor   텍스트 에디터
	 * @param document 문서
	 * @param offset   선택 영역의 시작 또는 커서
	 * @param length   선택 영역의 길이
	 * @param url      넣을 주소 (null 이면 비워 둔다)
	 * @return 링크를 만들 수 없는 이유 (만들었으면 null)
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	static String link(ITextEditor editor, IDocument document, int offset, int length, String url)
			throws BadLocationException {
		int line = document.getLineOfOffset(offset);
		if (line != document.getLineOfOffset(offset + length)) {
			return "Select text on a single line to make a link.";
		}
		List<String> lines = SourceLines.of(document);
		int start = document.getLineOffset(line);
		int from = offset - start;
		int to = from + length;
		List<Range> texts = new SourceLines(lines, line).texts(line);
		if (texts.isEmpty()) {
			return "Links cannot be used here.";
		}
		int first = texts.get(0).from();
		if (from == to && from < first) {
			from = first;
			to = first;
		}
		for (Range range : texts) {
			int a = Math.max(from, range.from());
			int b = Math.min(to, range.to());
			boolean covers = from == to ? a <= b : a < b;
			if (!covers) {
				continue;
			}
			if (to > b && !lines.get(line).substring(b, to).isBlank()) {
				return "Select text in a single table cell to make a link.";
			}
			String text = lines.get(line).substring(range.from(), range.to());
			Result result = InlineEdits.link(text, a - range.from(), b - range.from());
			boolean unchanged = result != null && result.text().equals(text);
			if (result == null || unchanged && url != null) {
				return "The selection already contains a link.";
			}
			int at = start + range.from();
			String address = url == null ? "" : url;
			String linked = new StringBuilder(result.text()).insert(result.from(), address).toString();
			if (unchanged || SourceEdits.apply(editor, target -> target.replace(at, text.length(), linked))) {
				// 주소까지 넣었으면 링크 뒤에서 이어 쓴다
				int caret = url == null ? result.from() : result.from() + url.length() + 1;
				editor.selectAndReveal(at + caret, url == null ? result.to() - result.from() : 0);
			}
			return null;
		}
		return "Links cannot be used here.";
	}
}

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
			SourceEdits.status(editor, link(editor, document, selection));
		} catch (BadLocationException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to insert link", e);
			}
		}
		return null;
	}

	/**
	 * @param editor    텍스트 에디터
	 * @param document  문서
	 * @param selection 선택 영역 또는 커서
	 * @return 링크를 만들 수 없는 이유 (만들었으면 null)
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static String link(ITextEditor editor, IDocument document, ITextSelection selection)
			throws BadLocationException {
		int line = document.getLineOfOffset(selection.getOffset());
		if (line != document.getLineOfOffset(selection.getOffset() + selection.getLength())) {
			return "Select text on a single line to make a link.";
		}
		List<String> lines = SourceLines.of(document);
		int start = document.getLineOffset(line);
		int from = selection.getOffset() - start;
		int to = from + selection.getLength();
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
			if (result == null) {
				return "The selection already contains a link.";
			}
			int offset = start + range.from();
			if (result.text().equals(text)
					|| SourceEdits.apply(editor, target -> target.replace(offset, text.length(), result.text()))) {
				editor.selectAndReveal(offset + result.from(), result.to() - result.from());
			}
			return null;
		}
		return "Links cannot be used here.";
	}
}

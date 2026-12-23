package com.kcube.md.edit;

import java.util.ArrayList;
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
 * 고른 글자나 커서가 닿은 낱말을 굵게 또는 기울임으로 바꾸는 명령. 이미 그 강조면 뺀다.
 * 여러 줄을 고르면 줄마다(표는 칸마다) 따로 감싼다. 강조는 문단이나 칸을 넘지 못하기 때문이다.
 */
public class EmphasisHandler extends AbstractHandler {

	/** 굵게 명령 ID. 다른 명령은 기울임으로 본다 */
	private static final String BOLD_COMMAND = "com.kcube.md.command.bold";

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(EmphasisHandler.class);

	/**
	 * 바꿀 본문 한 곳.
	 *
	 * @param offset 본문의 문서 안 위치
	 * @param text   본문
	 * @param from   그 안의 선택 시작
	 * @param to     그 안의 선택 끝
	 */
	private record Part(int offset, String text, int from, int to) {
	}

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
		boolean bold = BOLD_COMMAND.equals(event.getCommand().getId());
		try {
			toggle(editor, document, selection, bold);
		} catch (BadLocationException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to toggle emphasis", e);
			}
		}
		return null;
	}

	/**
	 * @param editor    텍스트 에디터
	 * @param document  문서
	 * @param selection 선택 영역 또는 커서
	 * @param bold      굵게면 true, 기울임이면 false
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static void toggle(ITextEditor editor, IDocument document, ITextSelection selection, boolean bold)
			throws BadLocationException {
		int mark = bold ? InlineEdits.BOLD : InlineEdits.ITALIC;
		List<Part> parts = parts(document, selection);
		if (parts.isEmpty()) {
			SourceEdits.status(editor, "Emphasis cannot be used here.");
			return;
		}
		// 하나라도 강조가 아니면 모두 강조로 맞추고, 모두 강조일 때만 뺀다
		boolean remove = parts.stream().allMatch(p -> InlineEdits.isEmphasized(p.text(), p.from(), p.to(), mark));
		List<Result> results = new ArrayList<>();
		for (Part p : parts) {
			boolean keep = !remove && InlineEdits.isEmphasized(p.text(), p.from(), p.to(), mark);
			results.add(keep ? new Result(p.text(), p.from(), p.to(), true)
					: InlineEdits.toggleEmphasis(p.text(), p.from(), p.to(), mark));
		}
		boolean changed = false;
		for (int i = 0; i < parts.size(); i++) {
			changed |= !results.get(i).text().equals(parts.get(i).text());
		}
		if (changed && !SourceEdits.apply(editor, target -> replace(target, parts, results))) {
			return;
		}
		select(editor, parts, results);
		boolean shown = results.stream().allMatch(Result::shown);
		SourceEdits.status(editor, shown ? null
				: "The Preview will not show this as " + (bold ? "bold" : "italic")
						+ ": put a space between the closing mark and the next letter.");
	}

	/**
	 * 선택 영역이 걸친 본문을 모은다.
	 *
	 * @param document  문서
	 * @param selection 선택 영역 또는 커서
	 * @return 바꿀 수 있는 본문 목록 (문서 순서)
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static List<Part> parts(IDocument document, ITextSelection selection) throws BadLocationException {
		int from = selection.getOffset();
		int to = from + selection.getLength();
		int first = document.getLineOfOffset(from);
		int last = document.getLineOfOffset(to);
		List<String> lines = SourceLines.of(document);
		SourceLines source = new SourceLines(lines, last);
		List<Part> parts = new ArrayList<>();
		for (int i = first; i <= last; i++) {
			int start = document.getLineOffset(i);
			List<Range> texts = source.texts(i);
			for (Range range : texts) {
				String text = lines.get(i).substring(range.from(), range.to());
				int offset = start + range.from();
				int a = Math.min(Math.max(from - offset, 0), text.length());
				int b = Math.min(Math.max(to - offset, 0), text.length());
				// 목록·헤딩 표시 앞에 있는 커서는 첫 본문에 있는 것으로 본다
				boolean before = range == texts.get(0) && from < offset;
				boolean caret = from == to && (before || offset <= from && from <= offset + text.length());
				if (caret || !text.substring(a, b).isBlank()) {
					parts.add(new Part(offset, text, a, b));
				}
			}
		}
		return parts;
	}

	/**
	 * 바뀐 본문을 뒤에서부터 문서에 쓴다.
	 *
	 * @param document 문서
	 * @param parts    원래 본문 목록
	 * @param results  바뀐 본문 목록
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static void replace(IDocument document, List<Part> parts, List<Result> results)
			throws BadLocationException {
		for (int i = parts.size() - 1; i >= 0; i--) {
			Part part = parts.get(i);
			if (!results.get(i).text().equals(part.text())) {
				document.replace(part.offset(), part.text().length(), results.get(i).text());
			}
		}
	}

	/**
	 * 바꾼 글자를 다시 고른다. 한 번 더 실행하면 되돌아가도록 표시 안쪽 글자만 고른다.
	 *
	 * @param editor  텍스트 에디터
	 * @param parts   원래 본문 목록
	 * @param results 바뀐 본문 목록
	 */
	private static void select(ITextEditor editor, List<Part> parts, List<Result> results) {
		int shift = 0;
		int from = parts.get(0).offset() + results.get(0).from();
		int to = from;
		for (int i = 0; i < parts.size(); i++) {
			to = parts.get(i).offset() + shift + results.get(i).to();
			shift += results.get(i).text().length() - parts.get(i).text().length();
		}
		editor.selectAndReveal(from, to - from);
	}
}

package com.kcube.md.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;

/**
 * Preview 의 작업 목록 체크박스 토글을 Source 문서의 <code>[ ]</code> / <code>[x]</code> 로 반영한다.
 */
public final class TaskToggle {

	/** 목록 표식 뒤의 체크박스 표기 ([ ], [x], [X]) */
	private static final Pattern BOX = Pattern.compile("^((?:\\s*>)*\\s*(?:[-+*]|\\d+[.)])\\s+)\\[([ xX])\\]");

	private TaskToggle() {
	}

	/**
	 * 문서의 해당 줄 체크박스를 바꾼다.
	 *
	 * @param document 대상 문서
	 * @param line     줄 번호 (0 부터)
	 * @param checked  체크 여부
	 * @return 줄을 바꿨거나 이미 같은 상태면 true, 체크박스를 찾지 못하면 false
	 */
	public static boolean apply(IDocument document, int line, boolean checked) {
		if (document == null || line < 0 || line >= document.getNumberOfLines()) {
			return false;
		}
		try {
			int offset = document.getLineOffset(line);
			String text = document.get(offset, document.getLineLength(line));
			Matcher m = BOX.matcher(text);
			if (!m.find()) {
				return false;
			}
			int pos = offset + m.end(1) + 1;
			String mark = checked ? "x" : " ";
			if (!document.get(pos, 1).equals(mark)) {
				document.replace(pos, 1, mark);
			}
			return true;
		} catch (BadLocationException e) {
			return false;
		}
	}
}

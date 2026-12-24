package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.eclipse.jface.text.ITextOperationTarget;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Event;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Source 의 표에서 칸 이동과 행·열 편집, 목차 넣기.
 */
class TableUiTest {

	/** 테스트 프로젝트와 에디터 */
	private Workspace _ws;

	@BeforeEach
	void open() throws Exception {
		_ws = new Workspace();
		_ws.open(_ws.file("a.md", ""), Workspace.SOURCE);
	}

	@AfterEach
	void close() throws Exception {
		_ws.close();
	}

	/**
	 * Tab 키를 누른다.
	 *
	 * @param text 커서를 표시한 내용
	 * @return 누른 뒤의 내용
	 */
	private String tab(String text) {
		_ws.setText(text);
		Event event = new Event();
		event.character = SWT.TAB;
		event.keyCode = SWT.TAB;
		_ws.text().notifyListeners(SWT.KeyDown, event);
		return _ws.marked();
	}

	/**
	 * Shift+Tab 에 묶인 동작을 한다.
	 *
	 * @param text 커서를 표시한 내용
	 * @return 실행한 뒤의 내용
	 */
	private String back(String text) {
		_ws.setText(text);
		((ITextOperationTarget) _ws.viewer()).doOperation(ITextOperationTarget.SHIFT_LEFT);
		return _ws.marked();
	}

	/**
	 * @param command 명령 ID 의 끝부분
	 * @param text    커서를 표시한 내용
	 * @return 실행한 뒤의 내용
	 * @throws Exception 명령을 실행할 수 없는 경우
	 */
	private String run(String command, String text) throws Exception {
		_ws.setText(text);
		_ws.run("com.kcube.md.command." + command);
		return _ws.marked();
	}

	/** Tab 은 다음 칸을 고르고, 마지막 칸에서는 행을 더한다 */
	@Test
	void next() {
		assertEquals("| 가나 | ‸b‸   |\n| ---- | --- |\n| 1    | 2   |", tab("|가‸나|b|\n|-|-|\n|1|2|"));
		assertEquals("| a   | b   |\n| --- | --- |\n| ‸1‸   | 2   |", tab("|a|b‸|\n|-|-|\n|1|2|"));
		assertEquals("| a   | b   |\n| --- | --- |\n| ‸1‸   | 2   |", tab("|a|b|\n|-‸|-|\n|1|2|"));
		assertEquals("> | a   |\n> | --- |\n> | 1   |\n> | ‸    |\n\n끝", tab("> |a|\n> |-|\n> |1‸|\n\n끝"));
		assertEquals("- | a   |\n  | --- |\n  | ‸    |", tab("- |a‸|\n  |-|"));
		assertEquals("| a   | b   |\n| --- | --- |\n| 1   | 2   |\n| ‸    |     |\n",
				tab("| a   | b   |\n| --- | --- |\n| 1   | ‸2‸   |\n"));
	}

	/** 표 밖과 여러 줄 선택에서는 원래 동작을 한다 */
	@Test
	void plainTab() {
		assertEquals("a | b\t‸", tab("a | b‸"));
		assertEquals("\t‸| a |\n|---|", tab("‸| a |\n|---|"));
		assertEquals("```\n|a|\t‸\n|-|\n```", tab("```\n|a|‸\n|-|\n```"));
		assertEquals("|a|\n|-|\n|1|\n|2|", back("‸\t|a|\n\t|-|\n\t|1|\n\t|2|‸").replace("‸", ""));
	}

	/** Shift+Tab 은 앞 칸으로 가고, 첫 칸에서는 그대로 있다 */
	@Test
	void previous() {
		assertEquals("| a   | ‸b‸   |\n| --- | --- |\n| 1   | 2   |", back("|a|b|\n|-|-|\n|‸1|2|"));
		assertEquals("| a   | b   |\n| --- | --- |\n| ‸1‸   | 2   |", back("|a|b|\n|-|-|\n|1|2‸|"));
		assertEquals("| ‸a‸   | b   |\n| --- | --- |", back("|a‸|b|\n|-|-|"));
	}

	/** 행과 열을 넣고 뺀다 */
	@Test
	void rowsAndColumns() throws Exception {
		String table = "| a   | b   |\n| --- | :-: |\n| 1   |  2  |\n| 3   |  4  |\n";
		assertEquals("| a   |  b  |\n| --- | :-: |\n| ‸    |     |\n| 1   |  2  |\n| 3   |  4  |\n",
				run("insertTableRow", table.replace("b", "‸b")));
		assertEquals("| a   |  b  |\n| --- | :-: |\n| 1   |  2  |\n| ‸    |     |\n| 3   |  4  |\n",
				run("insertTableRow", table.replace("1", "1‸")));
		assertEquals("| a   |     |  b  |\n| --- | --- | :-: |\n| 1   | ‸    |  2  |\n| 3   |     |  4  |\n",
				run("insertTableColumn", table.replace("1", "1‸")));
		assertEquals("| a   |  b  |\n| --- | :-: |\n| 1   |  ‸2‸  |\n", run("deleteTableRow", table.replace("4", "4‸")));
		assertEquals("|  b  |\n| :-: |\n|  ‸2‸  |\n|  4  |\n", run("deleteTableColumn", table.replace("1", "1‸")));
		assertEquals("| a   |\n| --- |\n| 1   |\n| ‸3‸   |\n", run("deleteTableColumn", table.replace("4", "4‸")));
		assertEquals(table.replace("a", "a‸"), run("deleteTableRow", table.replace("a", "a‸")));
		assertEquals("|a‸|\n|-|\n", run("deleteTableColumn", "|a‸|\n|-|\n"));
	}

	/** 실행 취소 한 번으로 되돌아가고, Windows 줄바꿈을 지킨다 */
	@Test
	void undo() {
		String text = "|a|b|\r\n|-|-|\r\n|1|2|\r\n끝";
		assertEquals("| a   | b   |\r\n| --- | --- |\r\n| 1   | 2   |\r\n| ‸    |     |\r\n",
				tab("|a|b|\r\n|-|-|\r\n|1|2‸|\r\n"));
		tab(text.replace("1", "1‸").replace("\r\n끝", "\r\n\r\n끝"));
		((ITextOperationTarget) _ws.viewer()).doOperation(ITextOperationTarget.UNDO);
		assertEquals(text.replace("\r\n끝", "\r\n\r\n끝"), _ws.document().get());
	}

	/** 목차 명령은 문서 맨 앞에도 넣고, 실행 취소 한 번으로 되돌아간다 */
	@Test
	void tableOfContents() throws Exception {
		assertEquals("<!-- toc -->\r\n\r\n- [가](#가)\r\n\r\n<!-- tocstop -->\r\n\r\n## 가\r\n",
				run("toc", "‸\r\n## 가\r\n").replace("‸", ""));
		((ITextOperationTarget) _ws.viewer()).doOperation(ITextOperationTarget.UNDO);
		assertEquals("\r\n## 가\r\n", _ws.document().get());
	}
}

package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.graphics.Point;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 실제 브라우저에서 본 Preview.
 */
class PreviewUiTest {

	/** 테스트 프로젝트 */
	private Workspace _ws;

	@BeforeEach
	void create() throws Exception {
		_ws = new Workspace();
	}

	@AfterEach
	void close() throws Exception {
		_ws.close();
	}

	/** 접힌 details 안의 헤딩으로 이동하면 펼쳐지고, 다시 렌더링해도 펼친 상태가 남는다 */
	@Test
	void detailsStayOpen() throws Exception {
		String text = "# 제목\n\n<details>\n<summary>펼치기</summary>\n\n## 안쪽\n\n</details>\n\n<p align=\"center\">가운데</p>\n\n<!-- 숨김 -->\n";
		_ws.open(_ws.file("a.md", text), Workspace.SPLIT);
		Browser browser = _ws.browser();
		assertEquals(Boolean.FALSE, browser.evaluate("return content.querySelector('details').open;"));
		assertEquals("list-item", browser.evaluate("return getComputedStyle(content.querySelector('summary')).display;"));
		assertEquals("center", browser.evaluate("return getComputedStyle(content.querySelector('p[align]')).textAlign;"));
		assertEquals(Boolean.FALSE, browser.evaluate("return content.textContent.indexOf('숨김') >= 0;"));
		browser.execute("scrollToAnchor('안쪽');");
		assertEquals(Boolean.TRUE, browser.evaluate("return content.querySelector('details').open;"));
		_ws.document().replace(_ws.document().getLength(), 0, "\n추가\n");
		Workspace.waitFor("render", () -> Boolean.TRUE.equals(browser.evaluate("return content.textContent.indexOf('추가') >= 0;")));
		assertEquals(Boolean.TRUE, browser.evaluate("return content.querySelector('details').open;"));
		assertTrue(((Number) browser.evaluate("return lineAnchors().length;")).intValue() > 3);
	}

	/** 원시 HTML 이 스크립트를 실행하지 못한다 */
	@Test
	void htmlDoesNotRun() throws Exception {
		_ws.open(_ws.file("a.md", "글\n\n<img src=x onerror=\"window.hacked=1\">\n\n<svg onload=\"window.hacked=1\"></svg>\n\n"
				+ "<script>window.hacked=1</script>\n\n끝\n"), Workspace.PREVIEW);
		Browser browser = _ws.browser();
		Workspace.waitFor("render", () -> Boolean.TRUE.equals(browser.evaluate("return content.textContent.indexOf('끝') >= 0;")));
		long until = System.currentTimeMillis() + 300;
		Workspace.waitFor("events", () -> System.currentTimeMillis() > until);
		assertEquals("undefined", browser.evaluate("return typeof window.hacked;"));
	}

	/**
	 * 미리보기에서 글자를 골라 더블클릭한 것처럼 하고, Source 에서 고른 부분을 돌려준다.
	 *
	 * @param browser 미리보기
	 * @param word    더블클릭할 낱말
	 * @return 줄 번호와 고른 글자
	 */
	private String doubleClick(Browser browser, String word) {
		_ws.viewer().setSelectedRange(0, 0);
		browser.execute("var w = document.createTreeWalker(content, NodeFilter.SHOW_TEXT), n;"
				+ "while ((n = w.nextNode())) { var i = n.nodeValue.indexOf('" + word + "'); if (i >= 0) {"
				+ "getSelection().setBaseAndExtent(n, i, n, i + " + word.length() + ");"
				+ "n.parentElement.dispatchEvent(new MouseEvent('dblclick', { bubbles: true })); break; } }");
		Workspace.waitFor("selection of " + word, () -> _ws.viewer().getSelectedRange().y > 0);
		Point range = _ws.viewer().getSelectedRange();
		try {
			return _ws.document().getLineOfOffset(range.x) + ":" + _ws.document().get(range.x, range.y);
		} catch (BadLocationException e) {
			throw new AssertionError(e);
		}
	}

	/** 더블클릭한 줄을 Source 에서 연다 */
	@Test
	void doubleClickOpensSource() throws Exception {
		String text = "# 제목\n\n첫줄 가\n둘째 **나** 줄\n\n```java\nint a;\nint bb;\n```\n\n- 하나\n- 둘\n  셋\n\n"
				+ "| 머리 | b |\n|---|---|\n| 칸 | 칸칸 |\n| 끝 | c |\n\n    들여\n    코드\n";
		_ws.open(_ws.file("a.md", text), Workspace.SPLIT);
		Browser browser = _ws.browser();
		assertEquals("0:제목", doubleClick(browser, "제목"));
		assertEquals("3:나", doubleClick(browser, "나"));
		assertEquals("7:bb", doubleClick(browser, "bb"));
		assertEquals("12:셋", doubleClick(browser, "셋"));
		assertEquals("16:| 칸 | 칸칸 |", doubleClick(browser, "칸"));
		assertEquals("17:끝", doubleClick(browser, "끝"));
		assertEquals("20:코드", doubleClick(browser, "코드"));
		_ws.show(Workspace.PREVIEW);
		assertEquals("7:bb", doubleClick(_ws.browser(), "bb"));
		assertEquals("Source", _ws.folder().getSelection().getText());
	}
}

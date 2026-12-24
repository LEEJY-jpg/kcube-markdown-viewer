package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.swt.browser.Browser;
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
}

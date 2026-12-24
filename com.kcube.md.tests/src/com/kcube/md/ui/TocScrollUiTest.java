package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.swt.browser.Browser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Preview 목차 사이드바와 Split 탭의 역방향 스크롤.
 */
class TocScrollUiTest {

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

	/**
	 * @return 헤딩 사이에 긴 글이 있는 문서
	 */
	private static String document() {
		StringBuilder text = new StringBuilder();
		for (int i = 0; i < 10; i++) {
			text.append("## 제목").append(i).append("\n\n").append("글\n\n".repeat(20));
		}
		return text.toString();
	}

	/**
	 * @param millis 화면 이벤트를 처리하며 기다릴 시간
	 */
	private static void sleep(int millis) {
		long until = System.currentTimeMillis() + millis;
		Workspace.waitFor("pause", () -> System.currentTimeMillis() > until);
	}

	/** 버튼으로 목차를 열고 항목을 눌러 이동하면 그 항목이 표시된다 */
	@Test
	void sidebar() throws Exception {
		_ws.open(_ws.file("a.md", document()), Workspace.PREVIEW);
		Browser browser = _ws.browser();
		Workspace.waitFor("toc", () -> Boolean.TRUE.equals(browser.evaluate("return tocHeadings.length === 10;")));
		assertEquals("none", browser.evaluate("return getComputedStyle(tocPanel).display;"));
		browser.execute("tocButton.click();");
		assertEquals("block", browser.evaluate("return getComputedStyle(tocPanel).display;"));
		browser.execute("tocPanel.children[4].click();");
		Workspace.waitFor("scroll", () -> Boolean.TRUE.equals(browser.evaluate(
				"return Math.abs(tocHeadings[4].getBoundingClientRect().top) < 40;")));
		sleep(200);
		assertEquals("제목4", browser.evaluate("return tocPanel.querySelector('.kc-toc-current').textContent;"));
		browser.execute("tocButton.click();");
		assertEquals("none", browser.evaluate("return getComputedStyle(tocPanel).display;"));
	}

	/** 미리보기를 스크롤하면 Source 가 따라오고, 그 Source 스크롤은 미리보기를 다시 옮기지 않는다 */
	@Test
	void previewMovesSource() throws Exception {
		_ws.open(_ws.file("a.md", document()), Workspace.SPLIT);
		Browser browser = _ws.browser();
		Workspace.waitFor("render", () -> Boolean.TRUE.equals(browser.evaluate("return tocHeadings.length === 10;")));
		sleep(300);
		assertEquals(0, _ws.viewer().getTopIndex());
		browser.setFocus();
		browser.execute("window.scrollTo(0, content.querySelectorAll('h2')[5].getBoundingClientRect().top + window.pageYOffset + 7);");
		Workspace.waitFor("source", () -> _ws.viewer().getTopIndex() > 100);
		int top = _ws.viewer().getTopIndex();
		double y = ((Number) browser.evaluate("return window.pageYOffset;")).doubleValue();
		sleep(300);
		assertEquals(y, ((Number) browser.evaluate("return window.pageYOffset;")).doubleValue(), 1);
		assertEquals(top, _ws.viewer().getTopIndex());
		// Source 를 스크롤하면 미리보기가 따라가고, Source 는 그대로 있다
		_ws.viewer().setTopIndex(0);
		Workspace.waitFor("preview", () -> ((Number) browser.evaluate("return window.pageYOffset;")).doubleValue() < 5);
		sleep(300);
		assertTrue(_ws.viewer().getTopIndex() == 0);
	}
}

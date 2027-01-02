package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.widgets.Control;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.kcube.md.util.JsUtils;

/**
 * 다시 렌더링할 때 바뀐 블록만 바꾸는 동작과 스크롤 위치 보관, 검색 강조, 가려진 Markdown Preview 뷰의 일시 중지.
 */
class RenderUiTest {

	/** Markdown Preview 뷰 ID */
	private static final String PREVIEW_VIEW = "com.kcube.md.preview";

	/** Markdown Preview 뷰를 가리려고 같은 자리에 열어 보는 뷰 */
	private static final List<String> OTHER_VIEWS = List.of("org.eclipse.ui.views.ProgressView", "org.eclipse.ui.views.TaskList",
			"org.eclipse.ui.views.BookmarkView", "org.eclipse.ui.views.ProblemView", "org.eclipse.ui.views.PropertySheet",
			"org.eclipse.ui.views.ContentOutline");

	/** 1x1 PNG 그림 */
	private static final byte[] PNG = Base64.getDecoder()
			.decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==");

	/** 테스트 프로젝트 */
	private Workspace _ws;

	@BeforeEach
	void create() throws Exception {
		_ws = new Workspace();
	}

	@AfterEach
	void close() throws Exception {
		IWorkbenchPage page = Workspace.page();
		IViewPart view = page.findView(PREVIEW_VIEW);
		if (view != null) {
			page.hideView(view);
		}
		_ws.close();
	}

	/**
	 * 테이블에 색과 이름을 지정한 ER 다이어그램을 오류 없이 그린다.
	 */
	@Test
	void drawsStyledErDiagram() throws Exception {
		_ws.open(_ws.file("erd.md", "```mermaid\nerDiagram\n  ofUser ||..o{ tm_note : \"보낸 사람\"\n"
				+ "  ofUser[\"ofUser (Openfire)\"]\n  classDef default fill:#dbeafe,stroke:#2563eb\n"
				+ "  classDef openfire fill:#e5e7eb,stroke-dasharray:5 4\n  class ofUser openfire\n```\n"), Workspace.PREVIEW);
		Browser browser = _ws.browser();
		Workspace.waitFor("ER 다이어그램 그리기", () -> Boolean.TRUE
				.equals(browser.evaluate("return !!document.querySelector('pre.kc-mermaid svg, .kc-mermaid-error');")));
		assertEquals("", browser.evaluate(
				"var e = document.querySelector('.kc-mermaid-error'); return e ? e.textContent : '';"));
		assertEquals(Boolean.TRUE, browser.evaluate(
				"return document.querySelector('pre.kc-mermaid').textContent.indexOf('ofUser (Openfire)') >= 0;"));
	}

	/**
	 * @param sections 절의 수
	 * @return 그림, 접는 블록, 코드 다음에 절이 이어지는 문서
	 */
	private static String document(int sections) {
		StringBuilder text = new StringBuilder("# 제목\n\n처음 글\n\n![그림](images/a.png)\n\n<details>\n<summary>펼치기</summary>\n\n안쪽 글\n\n</details>\n\n"
				+ "```java\nint value = 1;\n```\n\n");
		for (int i = 0; i < sections; i++) {
			text.append("## 절").append(i).append("\n\n").append("글 ").append(i).append("\n\n- 하나\n- 둘\n\n");
		}
		return text.append("마지막 글\n").toString();
	}

	/**
	 * @param millis 화면 이벤트를 처리하며 기다릴 시간
	 */
	private static void sleep(int millis) {
		long until = System.currentTimeMillis() + millis;
		Workspace.waitFor("pause", () -> System.currentTimeMillis() > until);
	}

	/**
	 * @param browser 미리보기
	 * @param text    본문에 나타나기를 기다릴 글
	 */
	private static void waitForText(Browser browser, String text) {
		Workspace.waitFor("text " + text, () -> Boolean.TRUE
				.equals(browser.evaluate("return content.textContent.indexOf(" + JsUtils.toJsString(text) + ") >= 0;")));
	}

	/**
	 * @param browser 미리보기
	 * @param script  숫자를 돌려주는 스크립트
	 * @return 스크립트의 값
	 */
	private static double number(Browser browser, String script) {
		return ((Number) browser.evaluate(script)).doubleValue();
	}

	/**
	 * @param text 문서 내용
	 * @param find 찾을 글
	 * @return 찾은 글이 있는 줄 번호 (0부터)
	 */
	private static int lineOf(String text, String find) {
		return (int) text.substring(0, text.indexOf(find)).chars().filter(c -> c == '\n').count();
	}

	/** 가운데를 고치면 앞뒤 블록의 노드와 상태는 그대로 남고, 줄 번호가 맞으며, 결과가 전체 렌더링과 같다 */
	@Test
	void keepsUnchangedBlocks() throws Exception {
		_ws.file("images/a.png", "").setContents(new ByteArrayInputStream(PNG), true, false, null);
		_ws.open(_ws.file("a.md", document(30)), Workspace.SPLIT);
		Browser browser = _ws.browser();
		waitForText(browser, "마지막 글");
		Workspace.waitFor("image", () -> Boolean.TRUE.equals(browser.evaluate("return content.querySelector('img').naturalWidth > 0;")));
		// 그대로 남아야 할 노드에 표시를 하고, 사용자가 바꾼 상태를 만든다
		browser.execute("window.kcImage = content.querySelector('img'); window.kcLast = content.lastElementChild;"
				+ "window.kcDetails = content.querySelector('details'); kcDetails.open = true;"
				+ "window.kcCalls = 0; var kcOrig = hljs.highlight;"
				+ "hljs.highlight = function() { kcCalls++; return kcOrig.apply(hljs, arguments); };");
		sleep(100);
		int at = _ws.document().get().indexOf("글 15");
		_ws.document().replace(at, 0, "새로 넣은 글\n\n새 줄 둘\n\n");
		waitForText(browser, "새로 넣은 글");
		assertEquals(Boolean.TRUE, browser.evaluate("return content.querySelector('img') === kcImage;"), "image node kept");
		assertEquals(Boolean.TRUE, browser.evaluate("return content.lastElementChild === kcLast;"), "last node kept");
		assertEquals(Boolean.TRUE, browser.evaluate("return content.querySelector('details') === kcDetails && kcDetails.open;"),
				"details kept open");
		assertEquals(0, (int) number(browser, "return kcCalls;"), "unchanged code is not highlighted again");
		String text = _ws.document().get();
		assertEquals(lineOf(text, "마지막 글"), (int) number(browser, "return Number(kcLast.getAttribute('data-line'));"));
		assertEquals(lineOf(text, "## 절20"),
				(int) number(browser, "return Number(content.querySelectorAll('h2')[20].getAttribute('data-line'));"));
		// 전체를 새로 그린 결과와 같아야 한다
		String patched = (String) browser.evaluate("return content.innerHTML;");
		browser.execute("contentBlocks = null; renderMarkdown(" + JsUtils.toJsString(text) + ", currentBaseUri);");
		assertEquals(Boolean.FALSE, browser.evaluate("return content.lastElementChild === kcLast;"), "full render");
		browser.execute("content.querySelector('details').open = true;");
		assertEquals(patched, browser.evaluate("return content.innerHTML;"));
	}

	/** 다시 렌더링해도 글꼴이 그대로면 스타일을 다시 넣지 않고, 글꼴이 바뀌면 바로 반영한다 */
	@Test
	void keepsUnchangedFontStyle() throws Exception {
		_ws.open(_ws.file("a.md", document(3)), Workspace.SPLIT);
		Browser browser = _ws.browser();
		waitForText(browser, "마지막 글");
		browser.execute("window.kcStyle = document.getElementById('eclipse-font').firstChild;");
		_ws.document().replace(_ws.document().getLength(), 0, "\n덧붙인 글\n");
		waitForText(browser, "덧붙인 글");
		assertEquals(Boolean.TRUE, browser.evaluate("return document.getElementById('eclipse-font').firstChild === kcStyle;"),
				"font style kept");
		browser.execute("applyFont('Courier', 30);");
		assertEquals("30px", browser.evaluate("return getComputedStyle(content).fontSize;"), "new font applied");
	}

	/** 위쪽에 줄을 넣거나 빼도 Source 와 미리보기의 줄이 맞고, 보관한 블록 위치가 새로 잰 것과 같다 */
	@Test
	void scrollFollowsAfterEdits() throws Exception {
		_ws.open(_ws.file("a.md", document(120)), Workspace.SPLIT);
		Browser browser = _ws.browser();
		waitForText(browser, "마지막 글");
		sleep(300);
		String fresh = "var cached = lineAnchors().map(function(a) { return a.line + ':' + Math.round(a.top); }).join();"
				+ "invalidateLineAnchors();"
				+ "return cached === lineAnchors().map(function(a) { return a.line + ':' + Math.round(a.top); }).join();";
		assertEquals(Boolean.TRUE, browser.evaluate(fresh), "cached anchors");
		_ws.viewer().setTopIndex(400);
		Workspace.waitFor("preview follows", () -> Math.abs(number(browser, "return getTopLine();") - _ws.viewer().getTopIndex()) < 3);
		_ws.document().replace(0, 0, "위에 넣은 글\n\n둘째 글\n\n셋째 글\n\n");
		waitForText(browser, "위에 넣은 글");
		sleep(400);
		assertEquals(Boolean.TRUE, browser.evaluate(fresh), "cached anchors after insert");
		assertEquals(_ws.viewer().getTopIndex(), number(browser, "return getTopLine();"), 3, "top line after insert");
		_ws.document().replace(0, "위에 넣은 글\n\n둘째 글\n\n".length(), "");
		Workspace.waitFor("render", () -> Boolean.FALSE.equals(browser.evaluate("return content.textContent.indexOf('위에 넣은 글') >= 0;")));
		sleep(400);
		assertEquals(Boolean.TRUE, browser.evaluate(fresh), "cached anchors after delete");
		assertEquals(_ws.viewer().getTopIndex(), number(browser, "return getTopLine();"), 3, "top line after delete");
		_ws.viewer().setTopIndex(700);
		Workspace.waitFor("preview follows again",
				() -> Math.abs(number(browser, "return getTopLine();") - _ws.viewer().getTopIndex()) < 3);
		// details 를 펼쳐 아래 블록이 밀리면 보관한 위치를 버린다
		browser.execute("content.querySelector('details').open = true;");
		sleep(200);
		assertEquals(Boolean.TRUE, browser.evaluate(fresh), "cached anchors after toggle");
	}

	/** 없던 그림 파일이 생기면, 그 블록을 고치지 않아도 다음 렌더링에서 그림이 뜬다 */
	@Test
	void retriesFailedImage() throws Exception {
		// 다른 테스트가 불러온 그림이 브라우저 캐시에 남아 있을 수 있어 이름을 달리한다
		_ws.open(_ws.file("a.md", document(3).replace("images/a.png", "images/late.png")), Workspace.SPLIT);
		Browser browser = _ws.browser();
		waitForText(browser, "마지막 글");
		Workspace.waitFor("failed image", () -> Boolean.TRUE.equals(browser.evaluate("return failedImages.size === 1;")));
		browser.execute("window.kcImage = content.querySelector('img');");
		assertEquals(0, (int) number(browser, "return kcImage.naturalWidth;"));
		IFile image = _ws.file("images/late.png", "");
		image.setContents(new ByteArrayInputStream(PNG), true, false, null);
		_ws.document().replace(_ws.document().getLength(), 0, "\n덧붙인 글\n");
		waitForText(browser, "덧붙인 글");
		Workspace.waitFor("image loads", () -> Boolean.TRUE.equals(browser.evaluate("return kcImage.naturalWidth > 0;")));
		assertEquals(Boolean.TRUE, browser.evaluate("return content.querySelector('img') === kcImage && failedImages.size === 0;"));
	}

	/** 검색 강조는 1000곳까지만 하고, 다시 렌더링해도 일치 항목으로 스크롤하지 않는다 */
	@Test
	void searchLimitsHitsAndKeepsScroll() throws Exception {
		_ws.open(_ws.file("a.md", "찾기\n\n" + "가 ".repeat(1500) + "\n\n" + document(60)), Workspace.SPLIT);
		Browser browser = _ws.browser();
		waitForText(browser, "마지막 글");
		sleep(300);
		browser.execute("openSearch(); searchInput.value = '가'; runSearch(false, true);");
		assertEquals("1/1000+", browser.evaluate("return searchCount.textContent;"));
		assertEquals(1000, (int) number(browser, "return content.querySelectorAll('mark.kc-hit').length;"));
		browser.execute("searchInput.value = '찾기'; runSearch(false, true);");
		assertEquals("1/1", browser.evaluate("return searchCount.textContent;"));
		browser.execute("window.scrollTo(0, 900);");
		double y = number(browser, "return window.pageYOffset;");
		assertTrue(y > 500, "preview scrolled: " + y);
		browser.execute("renderMarkdown(" + JsUtils.toJsString(_ws.document().get() + "\n덧붙인 글\n") + ", currentBaseUri);");
		assertEquals("1/1", browser.evaluate("return searchCount.textContent;"));
		assertEquals(y, number(browser, "return window.pageYOffset;"), 1, "scroll kept");
	}

	/**
	 * @return 에디터 밖에 있는 미리보기 브라우저 (Markdown Preview 뷰의 것)
	 */
	private Browser viewBrowser() {
		CTabFolder folder = _ws.folder();
		return Workspace.find(_ws.text().getShell(), Browser.class).stream().filter(b -> !inside(b, folder)).findFirst().orElseThrow();
	}

	/**
	 * @param control 컨트롤
	 * @param parent  부모일 수 있는 컨트롤
	 * @return control 이 parent 안에 있으면 true
	 */
	private static boolean inside(Control control, Control parent) {
		for (Control c = control; c != null; c = c.getParent()) {
			if (c == parent) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Markdown Preview 뷰를 같은 자리의 다른 뷰로 가린다.
	 *
	 * @param page 워크벤치 페이지
	 * @param view Markdown Preview 뷰
	 * @throws Exception 뷰를 열 수 없는 경우
	 */
	private static void hide(IWorkbenchPage page, IViewPart view) throws Exception {
		for (String id : OTHER_VIEWS) {
			if (!page.isPartVisible(view)) {
				break;
			}
			page.showView(id, null, IWorkbenchPage.VIEW_VISIBLE);
			Workspace.pump();
		}
		assertFalse(page.isPartVisible(view), "Markdown Preview view is hidden");
	}

	/** 가려진 Markdown Preview 뷰는 렌더링하지 않고, 다시 보이면 고친 내용을 반영하며, 고친 것이 없으면 스크롤 위치를 둔다 */
	@Test
	void hiddenViewPauses() throws Exception {
		_ws.open(_ws.file("a.md", document(60)), Workspace.SOURCE);
		IWorkbenchPage page = Workspace.page();
		IViewPart view = page.showView(PREVIEW_VIEW, null, IWorkbenchPage.VIEW_VISIBLE);
		page.activate(_ws.editor);
		Workspace.pump();
		Browser browser = viewBrowser();
		Workspace.waitFor("view page", () -> Boolean.TRUE.equals(browser.evaluate("return typeof renderMarkdown === 'function';")));
		waitForText(browser, "마지막 글");
		// 보이는 동안에는 고친 내용을 따라간다
		_ws.document().replace(_ws.document().getLength(), 0, "\n보이는 동안\n");
		waitForText(browser, "보이는 동안");
		sleep(400);

		// 가린 동안 고친 내용은 다시 보일 때 반영한다
		hide(page, view);
		_ws.document().replace(_ws.document().getLength(), 0, "\n가린 동안\n");
		sleep(1000);
		assertEquals(Boolean.FALSE, browser.evaluate("return content.textContent.indexOf('가린 동안') >= 0;"), "paused while hidden");
		page.bringToTop(view);
		Workspace.pump();
		assertTrue(page.isPartVisible(view));
		waitForText(browser, "가린 동안");
		sleep(400);

		// 고친 것이 없으면 미리보기의 스크롤 위치를 그대로 둔다
		browser.execute("window.scrollTo(0, 900);");
		sleep(300);
		double y = number(browser, "return window.pageYOffset;");
		assertTrue(y > 500, "preview scrolled: " + y);
		hide(page, view);
		sleep(300);
		page.bringToTop(view);
		Workspace.pump();
		sleep(600);
		assertEquals(y, number(browser, "return window.pageYOffset;"), 1, "scroll kept");

		// 가린 동안 Source 를 스크롤했으면 다시 보일 때 따라간다
		hide(page, view);
		_ws.viewer().setTopIndex(200);
		sleep(300);
		page.bringToTop(view);
		Workspace.pump();
		Workspace.waitFor("view follows source",
				() -> Math.abs(number(browser, "return getTopLine();") - _ws.viewer().getTopIndex()) < 3);
	}
}

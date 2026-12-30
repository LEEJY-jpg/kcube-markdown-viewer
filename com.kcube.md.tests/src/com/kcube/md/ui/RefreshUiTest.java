package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

import org.eclipse.core.filesystem.EFS;
import org.eclipse.core.resources.IFile;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.widgets.Control;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.IHandlerService;
import org.eclipse.ui.ide.IDE;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.kcube.md.editor.MarkdownMultiPageEditor;

/**
 * 파일이 밖에서 바뀌었을 때 Preview 탭의 자동 갱신과, 에디터·Markdown Preview 뷰의 F5.
 */
class RefreshUiTest {

	/** 이클립스의 Refresh(F5) 명령 */
	private static final String REFRESH = "org.eclipse.ui.file.refresh";

	/** Markdown Preview 뷰 ID */
	private static final String PREVIEW_VIEW = "com.kcube.md.preview";

	/** 뷰어에서 F5 를 누른 것처럼 하는 스크립트. 브라우저 기본 동작을 막았으면 true 를 돌려준다 */
	private static final String PRESS_F5 = "return !document.dispatchEvent("
			+ "new KeyboardEvent('keydown', { key: 'F5', bubbles: true, cancelable: true }));";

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
	 * 이클립스를 거치지 않고 파일을 고친다. 수정 시각이 반드시 달라지게 한다.
	 *
	 * @param path 파일
	 * @param text 새 내용
	 * @throws IOException 쓸 수 없는 경우
	 */
	private static void writeOutside(Path path, String text) throws IOException {
		FileTime before = Files.getLastModifiedTime(path);
		Files.writeString(path, text);
		Files.setLastModifiedTime(path, FileTime.fromMillis(before.toMillis() + 5000));
	}

	/**
	 * @param browser 미리보기
	 * @param text    찾을 글자
	 * @return 미리보기에 글자가 있으면 true
	 */
	private static boolean shows(Browser browser, String text) {
		return Boolean.TRUE.equals(browser.evaluate("return content.textContent.indexOf('" + text + "') >= 0;"));
	}

	/**
	 * @param millis UI 이벤트를 처리하며 기다릴 시간(ms)
	 */
	private static void sleep(long millis) {
		long until = System.currentTimeMillis() + millis;
		Workspace.waitFor("time", () -> System.currentTimeMillis() > until);
	}

	/** 이클립스가 파일 변경을 알아채면 탭을 바꾸지 않아도 스크롤을 유지한 채 갱신된다 */
	@Test
	void updatesWhenFileChanges() throws Exception {
		String text = "# 처음\n\n" + "문단\n\n".repeat(200);
		IFile file = _ws.file("a.md", text);
		_ws.open(file, Workspace.PREVIEW);
		Browser browser = _ws.browser();
		browser.execute("window.scrollTo(0, 500);");
		file.setContents(new ByteArrayInputStream((text + "바뀜\n").getBytes(StandardCharsets.UTF_8)), true, false, null);
		Workspace.waitFor("update", () -> shows(browser, "바뀜"));
		assertEquals(500, ((Number) browser.evaluate("return window.pageYOffset;")).doubleValue(), 1);
		// 다른 탭에 다녀와도 계속 갱신된다
		_ws.show(Workspace.SOURCE);
		_ws.show(Workspace.PREVIEW);
		file.setContents(new ByteArrayInputStream("# 다시\n\n글\n".getBytes(StandardCharsets.UTF_8)), true, false, null);
		Workspace.waitFor("second update", () -> shows(browser, "다시"));
	}

	/** Refresh 명령이 이클립스 밖에서 바뀐 파일을 다시 읽는다 */
	@Test
	void refreshCommandReadsDisk() throws Exception {
		IFile file = _ws.file("a.md", "# 처음\n\n글\n");
		_ws.open(file, Workspace.PREVIEW);
		Browser browser = _ws.browser();
		writeOutside(file.getLocation().toFile().toPath(), "# 바뀜\n\n글\n");
		_ws.run(REFRESH);
		Workspace.waitFor("update", () -> shows(browser, "바뀜"));
		assertFalse(_ws.editor.isDirty());
	}

	/** 뷰어가 받은 F5 도 파일을 다시 읽는다. Split 탭의 미리보기도 같다 */
	@Test
	void viewerKeyReadsDisk() throws Exception {
		IFile file = _ws.file("a.md", "# 처음\n\n글\n");
		_ws.open(file, Workspace.PREVIEW);
		Browser browser = _ws.browser();
		writeOutside(file.getLocation().toFile().toPath(), "# 바뀜\n\n글\n");
		assertEquals(Boolean.TRUE, browser.evaluate(PRESS_F5));
		Workspace.waitFor("update", () -> shows(browser, "바뀜"));
		_ws.show(Workspace.SPLIT);
		Browser split = _ws.browser();
		writeOutside(file.getLocation().toFile().toPath(), "# 또바뀜\n\n글\n");
		assertEquals(Boolean.TRUE, split.evaluate(PRESS_F5));
		Workspace.waitFor("split update", () -> shows(split, "또바뀜"));
	}

	/** Source 에 포커스가 있는 Split 탭에서도 F5 가 동작하고, Source 의 커서와 스크롤이 남는다 */
	@Test
	void refreshWorksInSplit() throws Exception {
		String text = "# 처음\n\n" + "문단\n\n".repeat(200);
		IFile file = _ws.file("a.md", text);
		_ws.open(file, Workspace.SPLIT);
		Browser browser = _ws.browser();
		_ws.viewer().setSelectedRange(_ws.document().getLineOffset(110), 0);
		_ws.viewer().setTopIndex(100);
		sleep(200);
		int top = _ws.viewer().getTopIndex();
		writeOutside(file.getLocation().toFile().toPath(), text + "바뀜\n");
		_ws.run(REFRESH);
		Workspace.waitFor("update", () -> shows(browser, "바뀜"));
		sleep(500);
		assertEquals(110, _ws.document().getLineOfOffset(_ws.viewer().getSelectedRange().x));
		assertEquals(top, _ws.viewer().getTopIndex());
		assertTrue(((Number) browser.evaluate("return window.pageYOffset;")).doubleValue() > 0);
	}

	/** 커서가 화면 밖에 있어도, 파일을 다시 읽은 뒤 커서 쪽으로 튀지 않는다 (자동 갱신과 작업 공간 밖의 파일의 F5) */
	@Test
	void reloadKeepsScrollAwayFromCaret(@TempDir Path folder) throws Exception {
		String text = "# 처음\n\n" + "문단\n\n".repeat(200);
		IFile file = _ws.file("a.md", text);
		_ws.open(file, Workspace.SPLIT);
		_ws.browser();
		_ws.viewer().setSelectedRange(0, 0);
		_ws.viewer().setTopIndex(100);
		file.setContents(new ByteArrayInputStream((text + "바뀜\n").getBytes(StandardCharsets.UTF_8)), true, false, null);
		Workspace.waitFor("reload", () -> _ws.document().get().contains("바뀜"));
		sleep(500);
		assertEquals(100, _ws.viewer().getTopIndex());

		Path path = Files.writeString(folder.resolve("out.md"), text);
		_ws.editor = (MarkdownMultiPageEditor) IDE.openEditorOnFileStore(Workspace.page(), EFS.getStore(path.toUri()));
		_ws.show(Workspace.SPLIT);
		_ws.browser();
		_ws.viewer().setSelectedRange(0, 0);
		_ws.viewer().setTopIndex(100);
		writeOutside(path, text + "바뀜\n");
		_ws.run(REFRESH);
		Workspace.waitFor("external reload", () -> _ws.document().get().contains("바뀜"));
		sleep(500);
		assertEquals(100, _ws.viewer().getTopIndex());
	}

	/** Source 탭에서도 F5 로 다시 읽는다 */
	@Test
	void refreshWorksInSource() throws Exception {
		IFile file = _ws.file("a.md", "# 처음\n\n글\n");
		_ws.open(file, Workspace.SOURCE);
		writeOutside(file.getLocation().toFile().toPath(), "# 바뀜\n\n글\n");
		_ws.run(REFRESH);
		Workspace.waitFor("update", () -> _ws.document().get().contains("바뀜"));
	}

	/**
	 * Markdown Preview 뷰를 활성화하고, 이클립스의 Refresh 명령과 뷰어의 F5 가 모두 파일을 다시 읽는지 본다.
	 *
	 * @param path 에디터에 열린 파일
	 * @throws Exception 뷰를 열거나 명령을 실행할 수 없는 경우
	 */
	private static void checkViewRefresh(Path path) throws Exception {
		IWorkbenchPage page = Workspace.page();
		IViewPart view = page.showView(PREVIEW_VIEW);
		try {
			// Source 탭이나 기본 텍스트 에디터를 열어 두므로 보이는 브라우저는 뷰의 것뿐이다
			List<Browser> browsers = Workspace.find(view.getSite().getShell(), Browser.class).stream()
					.filter(Control::isVisible).toList();
			assertEquals(1, browsers.size());
			Browser browser = browsers.get(0);
			Workspace.waitFor("view", () -> Boolean.TRUE.equals(browser.evaluate("return typeof renderMarkdown === 'function';"))
					&& shows(browser, "처음"));
			assertEquals(view, page.getActivePart());
			writeOutside(path, "# 바뀜\n\n글\n");
			PlatformUI.getWorkbench().getService(IHandlerService.class).executeCommand(REFRESH, null);
			Workspace.waitFor("command", () -> shows(browser, "바뀜"));
			writeOutside(path, "# 키\n\n글\n");
			assertEquals(Boolean.TRUE, browser.evaluate(PRESS_F5));
			Workspace.waitFor("key", () -> shows(browser, "키"));
		} finally {
			page.hideView(view);
		}
	}

	/** Markdown Preview 뷰의 F5 가 따라가는 에디터의 파일을 다시 읽는다 */
	@Test
	void refreshWorksInView() throws Exception {
		IFile file = _ws.file("a.md", "# 처음\n\n글\n");
		_ws.open(file, Workspace.SOURCE);
		checkViewRefresh(file.getLocation().toFile().toPath());
	}

	/** 이클립스 기본 텍스트 에디터를 따라가는 뷰에서도 F5 가 동작한다 */
	@Test
	void refreshWorksInViewOfPlainEditor() throws Exception {
		IFile file = _ws.file("a.md", "# 처음\n\n글\n");
		IDE.openEditor(Workspace.page(), file, "org.eclipse.ui.DefaultTextEditor");
		checkViewRefresh(file.getLocation().toFile().toPath());
	}

	/** 저장하지 않은 변경은 F5 를 눌러도 남는다 */
	@Test
	void refreshKeepsUnsavedEdits() throws Exception {
		IFile file = _ws.file("a.md", "# 처음\n\n글\n");
		_ws.open(file, Workspace.PREVIEW);
		Browser browser = _ws.browser();
		_ws.document().replace(_ws.document().getLength(), 0, "\n편집중\n");
		writeOutside(file.getLocation().toFile().toPath(), "# 바뀜\n\n글\n");
		_ws.run(REFRESH);
		Workspace.waitFor("update", () -> shows(browser, "편집중"));
		sleep(700);
		assertTrue(shows(browser, "편집중"));
		assertFalse(shows(browser, "바뀜"));
		assertTrue(_ws.editor.isDirty());
	}

	/** 작업 공간 밖의 파일도 F5 로 다시 읽고, 저장하지 않은 변경은 남긴다 */
	@Test
	void refreshReadsExternalFile(@TempDir Path folder) throws Exception {
		Path path = Files.writeString(folder.resolve("out.md"), "# 처음\n\n글\n");
		_ws.editor = (MarkdownMultiPageEditor) IDE.openEditorOnFileStore(Workspace.page(), EFS.getStore(path.toUri()));
		_ws.show(Workspace.PREVIEW);
		Browser browser = _ws.browser();
		writeOutside(path, "# 바뀜\n\n글\n");
		_ws.run(REFRESH);
		Workspace.waitFor("update", () -> shows(browser, "바뀜"));
		_ws.document().replace(_ws.document().getLength(), 0, "\n편집중\n");
		writeOutside(path, "# 또\n\n글\n");
		_ws.run(REFRESH);
		Workspace.waitFor("edit", () -> shows(browser, "편집중"));
		assertTrue(shows(browser, "바뀜"));
	}
}

package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.preference.IPreferenceNode;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.jface.text.source.projection.ProjectionViewer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.kcube.md.edit.SmartPaste;
import com.kcube.md.edit.SmartPaste.Clip;
import com.kcube.md.editor.MarkdownMultiPageEditor;
import com.kcube.md.prefs.Settings;

/**
 * 설정 화면과 설정값의 적용.
 */
class SettingsUiTest {

	/** 워크스페이스에 저장된 설정 */
	private static final IEclipsePreferences PREFS = InstanceScope.INSTANCE.getNode("com.kcube.md");

	/** 이 테스트가 바꾸는 설정 키 */
	private static final List<String> KEYS = List.of("editor.firstTab", "editor.folding", "preview.doubleClick",
			"image.folder", "toc.updateOnSave");

	/** 프로젝트 밖의 폴더 */
	@TempDir
	Path _outside;

	/** 테스트 프로젝트 */
	private Workspace _ws;

	@BeforeEach
	void create() throws Exception {
		_ws = new Workspace();
	}

	@AfterEach
	void close() throws Exception {
		KEYS.forEach(PREFS::remove);
		_ws.close();
	}

	/**
	 * @param name 새 파일 이름
	 * @return 파일을 열었을 때 보이는 탭
	 * @throws Exception 열 수 없는 경우
	 */
	private int firstTab(String name) throws Exception {
		IFile file = _ws.file(name, "# a\n\n글\n");
		Workspace.page().closeAllEditors(false);
		_ws.editor = (MarkdownMultiPageEditor) IDE.openEditor(Workspace.page(), file, true);
		Workspace.pump();
		return _ws.folder().getSelectionIndex();
	}

	/** 화면에서 바꾼 값이 저장되고, 잘못된 폴더는 저장할 수 없다 */
	@Test
	void page() {
		IPreferenceNode node = PlatformUI.getWorkbench().getPreferenceManager().find(Settings.PAGE_ID);
		// 이클립스가 설정 화면을 만들면서 init 까지 부른다
		node.createPage();
		PreferencePage page = (PreferencePage) node.getPage();
		Shell shell = new Shell();
		try {
			shell.setLayout(new FillLayout());
			page.createControl(shell);
			shell.setSize(600, 400);
			shell.layout(true, true);
			Combo tab = Workspace.find(shell, Combo.class).get(0);
			assertEquals("Preview", tab.getText());
			tab.select(tab.indexOf("Split"));
			tab.notifyListeners(SWT.Selection, new Event());
			Text folder = Workspace.find(shell, Text.class).get(0);
			assertEquals("images", folder.getText());
			folder.setText("/tmp");
			folder.notifyListeners(SWT.KeyUp, new Event());
			assertFalse(page.isValid());
			folder.setText("../그림");
			folder.notifyListeners(SWT.KeyUp, new Event());
			assertTrue(page.isValid());
			Workspace.find(shell, Button.class).stream().filter(b -> b.getText().contains("table of contents")).findFirst()
					.orElseThrow().setSelection(true);
			assertTrue(page.performOk());
			assertEquals(Settings.Tab.SPLIT, Settings.firstTab());
			assertEquals("../그림", Settings.imageFolder());
			assertTrue(Settings.tocOnSave());
			assertTrue(Settings.doubleClick());
			assertTrue(Settings.folding());
		} finally {
			shell.dispose();
			node.disposeResources();
		}
	}

	/** 정한 탭으로 열린다 */
	@Test
	void firstTab() throws Exception {
		assertEquals(Workspace.PREVIEW, firstTab("a.md"));
		PREFS.put("editor.firstTab", "source");
		assertEquals(Workspace.SOURCE, firstTab("b.md"));
		PREFS.put("editor.firstTab", "split");
		assertEquals(Workspace.SPLIT, firstTab("c.md"));
		assertTrue(_ws.browser().isVisible());
		assertTrue(((ProjectionViewer) _ws.viewer()).isProjectionMode());
		PREFS.put("editor.firstTab", "?");
		PREFS.putBoolean("editor.folding", false);
		assertEquals(Workspace.PREVIEW, firstTab("d.md"));
		assertFalse(((ProjectionViewer) _ws.viewer()).isProjectionMode());
	}

	/** 이미지를 정한 폴더에 저장한다. 쓸 수 없는 값이면 기본 폴더를 쓴다 */
	@Test
	void imageFolder() throws Exception {
		String image = Files.writeString(_outside.resolve("a.png"), "a").toString();
		_ws.open(_ws.file("docs/a.md", ""), Workspace.SOURCE);
		String[][] cases = { { "../그림/새 폴더", "../그림/새%20폴더/a.png" }, { ".", "a.png" }, { "C:\\x", "images/a.png" } };
		for (String[] c : cases) {
			PREFS.put("image.folder", c[0]);
			_ws.setText("‸");
			assertTrue(SmartPaste.paste(_ws.source(), new Clip(new String[] { image }, null, null)));
			assertEquals("![a](" + c[1] + ")", _ws.document().get());
		}
		assertTrue(_ws.project.getFile("그림/새 폴더/a.png").exists());
		assertTrue(_ws.project.getFile("docs/a.png").exists());
	}

	/** 켰을 때만 저장하면서 목차를 새로 고치고, 목차가 없는 문서에는 넣지 않는다 */
	@Test
	void tocOnSave() throws Exception {
		String old = "<!-- toc -->\n\n- [가](#가)\n\n<!-- tocstop -->\n\n## 나\n";
		IFile file = _ws.file("a.md", old);
		_ws.open(file, Workspace.SOURCE);
		_ws.document().replace(old.length(), 0, "글\n");
		_ws.editor.doSave(null);
		assertTrue(_ws.document().get().contains("(#가)"));
		PREFS.putBoolean("toc.updateOnSave", true);
		_ws.document().replace(_ws.document().getLength(), 0, "글\n");
		_ws.editor.doSave(null);
		String updated = old.replace("[가](#가)", "[나](#나)") + "글\n글\n";
		assertEquals(updated, _ws.document().get());
		assertEquals(updated, Files.readString(file.getLocation().toPath()));
		assertFalse(_ws.editor.isDirty());
		_ws.document().set("## 나\n");
		_ws.editor.doSave(null);
		assertEquals("## 나\n", _ws.document().get());
	}

	/** 끄면 더블클릭해도 Preview 에 머문다 */
	@Test
	void doubleClick() throws Exception {
		PREFS.putBoolean("preview.doubleClick", false);
		_ws.open(_ws.file("a.md", "# a\n\n글\n"), Workspace.PREVIEW);
		Browser browser = _ws.browser();
		String click = "document.querySelector('#content p').dispatchEvent(new MouseEvent('dblclick', { bubbles: true }));";
		assertTrue(browser.execute(click));
		Workspace.pump();
		assertEquals(Workspace.PREVIEW, _ws.folder().getSelectionIndex());
		PREFS.putBoolean("preview.doubleClick", true);
		assertTrue(browser.execute(click));
		Workspace.waitFor("Source tab", () -> _ws.folder().getSelectionIndex() == Workspace.SOURCE);
	}
}

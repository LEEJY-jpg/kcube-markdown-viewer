package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 헤딩 이름 바꾸기 명령과 다이어그램 크게 보기·저장.
 */
class HeadingLightboxUiTest {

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

	/** 헤딩과 이 문서·다른 문서의 링크를 함께 고친다 */
	@Test
	void renameHeading() throws Exception {
		var other = _ws.file("b.md", "[가](a.md#옛-제목)\n");
		_ws.open(_ws.file("a.md", "x\n"), Workspace.SOURCE);
		_ws.setText("# 옛 ‸제목\n\n[위](#옛-제목)\n");
		Display.getCurrent().asyncExec(this::answer);
		_ws.run("com.kcube.md.command.renameHeading");
		assertEquals("# 새 제목\n\n[위](#새-제목)\n", _ws.document().get());
		assertEquals("[가](a.md#새-제목)\n", new String(other.getContents().readAllBytes(), other.getCharset()));
	}

	/** 이름 입력 창과 확인 창에 답한다. */
	private void answer() {
		for (Shell shell : Display.getCurrent().getShells()) {
			if (shell.getData() instanceof InputDialog) {
				Workspace.find(shell, Text.class).get(0).setText("새 제목");
				// 확인을 누르면 뜨는 창에도 답한다
				Display.getCurrent().timerExec(300, this::answer);
				press(shell, IDialogConstants.OK_LABEL);
				return;
			}
			if (shell.getData() instanceof MessageDialog) {
				press(shell, IDialogConstants.OK_LABEL);
				return;
			}
		}
	}

	/**
	 * @param shell 대화상자
	 * @param label 누를 버튼
	 */
	private static void press(Shell shell, String label) {
		Workspace.find(shell, Button.class).stream().filter(b -> b.getText().replace("&", "").equals(label)).findFirst()
				.orElseThrow().notifyListeners(SWT.Selection, new org.eclipse.swt.widgets.Event());
	}

	/** 크게 보기에서 다이어그램을 SVG 와 PNG 로 저장한다 */
	@Test
	void lightbox() throws Exception {
		_ws.open(_ws.file("d.md", "```mermaid\nflowchart LR\n  A[시작] --> B[끝]\n```\n"), Workspace.PREVIEW);
		Browser browser = _ws.browser();
		Workspace.waitFor("diagram", () -> Boolean.TRUE
				.equals(browser.evaluate("return !!document.querySelector('pre.kc-mermaid svg');")));
		assertTrue((Boolean) browser.evaluate(
				"openBox(document.querySelector('pre.kc-mermaid')); return !!document.querySelector('#kc-box svg');"));
		Path folder = Files.createTempDirectory("kc-image");
		Class<?> saver = Class.forName("com.kcube.md.preview.ImageSaver", true,
				com.kcube.md.link.LinkScanner.class.getClassLoader());
		var chooser = saver.getDeclaredField("_chooser");
		chooser.setAccessible(true);
		Object original = chooser.get(null);
		chooser.set(null, (java.util.function.BiFunction<Shell, String, String>) (s, name) -> folder.resolve(name)
				.toString());
		try {
			for (String label : new String[] { "Save SVG", "Save PNG" }) {
				browser.execute("Array.from(document.querySelectorAll('#kc-box button')).find(function(b) {"
						+ "return b.textContent === '" + label + "'; }).click();");
			}
			Workspace.waitFor("saved files", () -> Files.exists(folder.resolve("diagram.svg"))
					&& Files.exists(folder.resolve("diagram.png")));
		} finally {
			chooser.set(null, original);
		}
		assertTrue(Files.readString(folder.resolve("diagram.svg")).contains("시작"));
		assertEquals('P', Files.readAllBytes(folder.resolve("diagram.png"))[1]);
		System.out.println("kc-image-folder " + folder);
		browser.execute("closeBox();");
	}
}

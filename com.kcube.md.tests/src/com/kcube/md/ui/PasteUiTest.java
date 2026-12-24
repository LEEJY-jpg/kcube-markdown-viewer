package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResource;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.DropTarget;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.PaletteData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Event;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.kcube.md.edit.SmartPaste;
import com.kcube.md.edit.SmartPaste.Clip;

/**
 * 붙여넣기와 끌어다 놓기. 시스템 클립보드는 건드리지 않고 내용만 넘긴다.
 */
class PasteUiTest {

	/** 프로젝트 밖의 폴더 */
	@TempDir
	Path _outside;

	/** 테스트 프로젝트 */
	private Workspace _ws;

	@BeforeEach
	void create() throws Exception {
		_ws = new Workspace();
		_ws.open(_ws.file("docs/a.md", "글\n"), Workspace.SOURCE);
	}

	@AfterEach
	void close() throws Exception {
		_ws.close();
	}

	/**
	 * @param marked 커서나 선택 영역을 표시한 원문
	 * @param text   붙여 넣을 글
	 * @return 붙여 넣은 결과. 보통의 붙여넣기에 맡기면 null
	 */
	private String paste(String marked, String text) {
		_ws.setText(marked);
		return SmartPaste.paste(_ws.source(), new Clip(null, text, null)) ? _ws.marked() : null;
	}

	/** 고른 글자에 주소를 붙여 넣으면 링크가 된다 */
	@Test
	void url() {
		assertEquals("앞 [문서](https://a.b/c)‸ 뒤\n", paste("앞 ‸문서‸ 뒤\n", " https://a.b/c\n"));
		assertEquals("[a](https://a.b/c_(d))‸", paste("‸a‸", "https://a.b/c_(d)"));
		assertEquals("[a](https://a.b/c%29)‸", paste("‸a‸", "https://a.b/c)"));
		assertEquals("- [x] **[a](https://a.b)‸**", paste("- [x] **‸a‸**", "https://a.b"));
		assertEquals("| a |\n|---|\n| [b](http://c?d%7Ce)‸ |\n", paste("| a |\n|---|\n| ‸b‸ |\n", "http://c?d|e"));
	}

	/** 스프레드시트의 셀은 표가 되고, 앞뒤 글과 빈 줄로 나뉜다 */
	@Test
	void cells() {
		String cells = "이름\t값\r\n가\t1|2\r\n";
		String table = "| 이름 | 값   |\n| ---- | ---- |\n| 가   | 1\\|2 |";
		assertEquals(table + "‸", paste("‸", cells));
		assertEquals("앞\n\n" + table + "‸\n\n뒤", paste("앞‸\n뒤", cells));
		assertEquals("앞\n\n" + table + "‸\n\n뒤", paste("앞\n‸\n뒤", cells));
		assertEquals("앞\n\n" + table + "‸\n\n뒤", paste("앞‸x‸뒤", cells));
		assertEquals("- 항목\n\n  " + table.replace("\n", "\n  ") + "‸\n", paste("- 항목‸\n", cells));
		assertEquals("> " + table.replace("\n", "\n> ") + "‸\n", paste("> ‸\n", cells));
		assertEquals(null, paste("| a |\n|---|\n| ‸b‸ |\n", cells));
		assertEquals(null, paste("```\n‸\n```\n", cells));
	}

	/** 링크를 만들 자리가 아니면 보통의 붙여넣기를 한다 */
	@Test
	void plain() {
		assertEquals(null, paste("앞 ‸뒤", "https://a.b"));
		assertEquals(null, paste("‸문서‸", "그냥 글"));
		assertEquals(null, paste("‸https://old.com‸", "https://a.b"));
		assertEquals(null, paste("[문‸서‸](x)", "https://a.b"));
		assertEquals(null, paste("```\n‸문서‸\n```\n", "https://a.b"));
		assertEquals(null, paste("‸두\n줄‸", "https://a.b"));
		assertEquals("두\n줄", _ws.document().get());
	}

	/** 이미지를 저장하고, 실행 취소 한 번으로 되돌린다 */
	@Test
	void image() throws Exception {
		_ws.setText("앞 ‸뒤");
		ImageData image = new ImageData(2, 2, 24, new PaletteData(0xff0000, 0xff00, 0xff));
		image.setPixel(1, 1, 0x3366cc);
		assertTrue(SmartPaste.paste(_ws.source(), new Clip(null, null, image)));
		assertTrue(_ws.marked().matches("앞 !\\[\\]\\(images/image-\\d{8}-\\d{6}\\.png\\)‸뒤"), _ws.marked());
		IResource[] saved = ((IFolder) _ws.project.findMember("docs/images")).members();
		assertEquals(1, saved.length);
		ImageData read = new ImageData(saved[0].getLocation().toOSString());
		assertEquals(image.palette.getRGB(image.getPixel(1, 1)), read.palette.getRGB(read.getPixel(1, 1)));
		_ws.run("org.eclipse.ui.edit.undo");
		assertEquals("앞 뒤", _ws.document().get());
	}

	/** 프로젝트 안의 파일은 그대로 가리키고, 밖의 파일은 복사한다 */
	@Test
	void imageFiles() throws Exception {
		_ws.file("그림/로고 (1).png", "inside");
		Path inside = _ws.project.getLocation().toPath().resolve("그림/로고 (1).png");
		Path outside = Files.writeString(_outside.resolve("a[b].png"), "outside");
		_ws.setText("‸");
		assertTrue(SmartPaste.paste(_ws.source(), new Clip(new String[] { inside.toString(), outside.toString() }, "이름", null)));
		assertEquals("![로고 (1)](../그림/로고%20%281%29.png) ![a\\[b\\]](images/a[b].png)‸", _ws.marked());
		// 내용이 같으면 다시 쓰고, 다르면 번호를 붙인다
		_ws.setText("‸");
		SmartPaste.paste(_ws.source(), new Clip(new String[] { outside.toString() }, null, null));
		Files.writeString(outside, "changed");
		SmartPaste.paste(_ws.source(), new Clip(new String[] { outside.toString() }, null, null));
		assertEquals("![a\\[b\\]](images/a[b].png)![a\\[b\\]](images/a[b]-1.png)‸", _ws.marked());
		assertEquals(2, ((IContainer) _ws.project.findMember("docs/images")).members().length);
		Path other = Files.writeString(_outside.resolve("a.zip"), "x");
		assertFalse(SmartPaste.paste(_ws.source(), new Clip(new String[] { other.toString() }, "a.zip", null)));
	}

	/** 이미지를 놓으면 그 자리에 넣고, 다른 파일은 이클립스가 받는다 */
	@Test
	void drop() throws Exception {
		_ws.setText("‸첫 줄\n둘째 줄\n");
		StyledText text = _ws.text();
		DropTarget target = (DropTarget) text.getData(DND.DROP_TARGET_KEY);
		Path image = Files.writeString(_outside.resolve("a.png"), "x");
		Point point = text.toDisplay(text.getSize().x - 5, text.getLinePixel(1) + 3);
		Event event = new Event();
		event.x = point.x;
		event.y = point.y;
		event.data = new String[] { image.toString() };
		assertEquals(1, target.getListeners(DND.Drop).length);
		target.getListeners(DND.Drop)[0].handleEvent(event);
		assertEquals("첫 줄\n둘째 줄![a](images/a.png)‸\n", _ws.marked());
		assertArrayEquals(new String[] { image.toString() }, (String[]) event.data);
		assertEquals(1, Workspace.page().getEditorReferences().length);
	}
}

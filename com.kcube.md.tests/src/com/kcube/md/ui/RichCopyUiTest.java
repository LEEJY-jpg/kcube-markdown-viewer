package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.HTMLTransfer;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.widgets.Display;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 서식 있는 복사가 클립보드에 넣는 내용.
 */
class RichCopyUiTest {

	/** 명령 ID */
	private static final String COMMAND = "com.kcube.md.command.copyRichText";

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

	/** 서식은 태그에 넣고, 다이어그램은 PNG, 수식은 원문, 체크박스는 글자로 바꾼다 */
	@Test
	void copiesDocument() throws Exception {
		String text = "# 제목\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\n- [x] 끝\n- [ ] 남음\n\n[밖](https://example.com) [안](other.md)\n\n"
				+ "식 $a^2$\n\n```java\nint x = 1;\n```\n\n```mermaid\nflowchart LR\n  A[시작] --> B[끝]\n```\n\n"
				+ "```mermaid\nsequenceDiagram\n  A->>B: 요청\n```\n\n```mermaid\nclassDiagram\n  class Animal\n```\n\n"
				+ "```mermaid\nstateDiagram-v2\n  [*] --> Idle\n```\n";
		_ws.open(_ws.file("a.md", text), Workspace.PREVIEW);
		String html = copy("Animal");
		assertTrue(html.contains("제목</h1>"), html);
		assertTrue(html.contains("border:1px solid #d0d7de"), html);
		assertTrue(html.contains("\u2611") && html.contains("\u2610"), html);
		assertTrue(html.contains("href=\"https://example.com\""), html);
		assertFalse(html.contains("other.md\""), html);
		assertTrue(html.contains("$a^2$"), html);
		assertFalse(html.contains("<svg"), html);
		assertTrue(html.split("data:image/png;base64,", -1).length - 1 == 4, "diagrams drawn as PNG: "
				+ (html.split("data:image/png;base64,", -1).length - 1));
		assertFalse(html.contains("class=\"copy-btn\""), html);
	}

	/** Source 에서 글자를 고르면 그 줄들만 복사한다 */
	@Test
	void copiesSelectedLines() throws Exception {
		_ws.open(_ws.file("a.md", "x\n"), Workspace.SOURCE);
		_ws.setText("# 첫째\n\n## 둘‸째‸\n\n셋째\n");
		String html = copy("둘째");
		assertTrue(html.contains("둘째</h2>"), html);
		assertFalse(html.contains("첫째") || html.contains("셋째"), html);
	}

	/**
	 * @param expected 새로 복사한 글자에 있어야 하는 글자
	 * @return 복사한 HTML
	 * @throws Exception 명령을 실행할 수 없는 경우
	 */
	private String copy(String expected) throws Exception {
		Clipboard clipboard = new Clipboard(Display.getCurrent());
		try {
			clipboard.setContents(new Object[] { "-" }, new Transfer[] { TextTransfer.getInstance() });
			_ws.run(COMMAND);
			Workspace.waitFor("clipboard",
					() -> clipboard.getContents(TextTransfer.getInstance()) instanceof String s && s.contains(expected));
			return (String) clipboard.getContents(HTMLTransfer.getInstance());
		} finally {
			clipboard.dispose();
		}
	}
}

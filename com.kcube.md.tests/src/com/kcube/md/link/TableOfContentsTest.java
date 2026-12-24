package com.kcube.md.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 목차 넣기와 새로 고치기.
 */
class TableOfContentsTest {

	/**
	 * @param text  원문
	 * @param caret 커서가 있는 줄 번호
	 * @return 바꾼 원문. 넣을 헤딩이 없으면 null
	 */
	private static String update(String text, int caret) {
		List<String> lines = TableOfContents.update(List.of(text.split("\n", -1)), caret);
		return lines == null ? null : String.join("\n", lines);
	}

	/** 제목 아래에 넣고, 다시 실행해도 그대로다 */
	@Test
	void insert() {
		String toc = "<!-- toc -->\n\n- [가](#가)\n  - [나 다](#나-다)\n- [가](#가-1)\n\n<!-- tocstop -->\n";
		String body = "\n## 가\n\n#### 나 다\n\n> ## 인용\n\n## 가\n";
		String expected = "# 제목\n\n" + toc + body;
		assertEquals(expected, update("# 제목\n" + body, 0));
		assertEquals(expected, update("# 제목\n" + body, 1));
		assertEquals(expected, update(expected, 0));
		assertEquals(toc + "\n# 제목\n" + body, update("\n# 제목\n" + body, 0));
	}

	/** 코드 블록이나 front matter 를 가르지 않는다 */
	@Test
	void blocks() {
		assertEquals("```\na\n\n# b\n```\n\n<!-- toc -->\n\n- [c](#c)\n\n<!-- tocstop -->\n\n# c",
				update("```\na\n\n# b\n```\n\n# c", 2));
		assertEquals("---\na: 1\n\nb: 2\n---\n\n<!-- toc -->\n\n- [c](#c)\n\n<!-- tocstop -->\n\n# c",
				update("---\na: 1\n\nb: 2\n---\n\n# c", 0));
		assertNull(update("# a\n\n글", 2));
		assertNull(update("", 0));
	}

	/** 있던 목차를 새로 고친다. 끝 표시가 없어도 목록을 겹쳐 넣지 않는다 */
	@Test
	void refresh() {
		String expected = "<!-- toc -->\n\n- [b](#b)\n\n<!-- tocstop -->\n\n## b\n";
		assertEquals(expected, update("<!-- toc -->\n- [a](#a)\n<!-- tocstop -->\n\n## b\n", 4));
		assertEquals(expected, update("<!--TOC-->\n\n- [a](#a)\n  - [x](#x)\n\n## b\n", 4));
		assertEquals("```\n<!-- toc -->\n```\n\n" + expected, update("```\n<!-- toc -->\n```\n\n## b\n", 0));
	}

	/** 헤딩 안의 문법 */
	@Test
	void labels() {
		assertEquals("<!-- toc -->\n\n- [`a[0]` **b** c \\[d\\]](#a0-b-c-d)\n\n<!-- tocstop -->\n\n# `a[0]` **b** [c](x.md) [d]",
				update("\n# `a[0]` **b** [c](x.md) [d]", 0));
	}
}

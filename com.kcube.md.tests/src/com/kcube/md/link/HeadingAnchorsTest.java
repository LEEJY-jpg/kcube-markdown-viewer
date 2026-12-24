package com.kcube.md.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.kcube.md.outline.HeadingParser;

/**
 * 헤딩 이름과 원시 HTML 이 섞인 헤딩.
 */
class HeadingAnchorsTest {

	/** 허용한 태그와 주석은 이름에 들어가지 않고, 글자로 보이는 태그와 코드는 들어간다 */
	@Test
	void htmlInHeading() {
		assertEquals("H2O", HeadingAnchors.plainText("H<sub>2</sub>O"));
		assertEquals("제목", HeadingAnchors.plainText("제목 <!-- 메모 -->"));
		assertEquals("<div> 쓰기", HeadingAnchors.plainText("`<div>` 쓰기"));
		assertEquals("<script> 쓰기", HeadingAnchors.plainText("<script> 쓰기"));
		assertEquals("로고 이름", HeadingAnchors.plainText("<img src=\"a>b.png\" alt='x'>로고<br/> 이름"));
		assertEquals("H2O", HeadingParser.parse("# H<sub>2</sub>O").get(0).getText());
	}

	/** HTML 로 쓴 헤딩과 이름을 찾는다 */
	@Test
	void htmlHeading() {
		HeadingAnchors anchors = new HeadingAnchors("글\n\n<h1 align=\"center\">\n  내 <b>문서</b>\n</h1>\n\n<a name=\"top2\"></a>\n");
		assertEquals(2, anchors.line("내-문서"));
		assertEquals(6, anchors.line("top2"));
		assertTrue(anchors.mayContain("내-문서"));
		assertFalse(anchors.mayContain("없는-제목"));
	}

	/** 같은 이름의 헤딩에는 번호가 붙는다 */
	@Test
	void duplicates() {
		HeadingAnchors anchors = new HeadingAnchors("# 가\n\n# 가\n");
		assertEquals(0, anchors.line("가"));
		assertEquals(2, anchors.line("가-1"));
	}
}

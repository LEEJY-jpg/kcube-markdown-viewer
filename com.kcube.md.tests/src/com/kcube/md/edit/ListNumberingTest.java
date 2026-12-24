package com.kcube.md.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 번호 목록 다시 매기기.
 */
class ListNumberingTest {

	/**
	 * @param text 원문
	 * @param line 커서가 있는 줄
	 * @return 다시 매긴 원문
	 */
	private static String renumber(String text, int line) {
		return String.join("\n", ListNumbering.renumber(List.of(text.split("\n", -1)), line, line).lines());
	}

	/** 첫 번호부터 차례로 매기고, 같은 번호로 쓴 목록도 늘린다 */
	@Test
	void sequence() {
		assertEquals("1. a\n2. b\n3. c", renumber("1. a\n1. b\n5. c", 0));
		assertEquals("3) a\n\n4) b\n   이어지는 글\n5) c", renumber("3) a\n\n3) b\n   이어지는 글\n9) c", 3));
		assertEquals("01. a\n02. b", renumber("01. a\n07. b", 1));
	}

	/** 하위 목록은 따로 매기고, 글머리 항목과 인용 안에서도 동작한다 */
	@Test
	void nested() {
		assertEquals("1. a\n   1. x\n   2. y\n2. b\n   1. z", renumber("1. a\n   1. x\n   3. y\n4. b\n   1. z", 0));
		assertEquals("- a\n  1. x\n  2. y\n- b\n  5. z", renumber("- a\n  1. x\n  1. y\n- b\n  5. z", 1));
		assertEquals("> 1. a\n> 2. b", renumber("> 1. a\n> 1. b", 1));
	}

	/** 번호의 자릿수가 바뀌면 딸린 줄의 들여쓰기도 맞춘다 */
	@Test
	void indentFollows() {
		assertEquals("9. a\n10. b\n    - x\n\n    글", renumber("9. a\n9. b\n   - x\n\n   글", 0));
		assertEquals("1. a\n2. b\n   - x", renumber("1. a\n10. b\n    - x", 0));
	}

	/** 커서가 있는 목록만 고치고, 헤딩·코드 블록은 목록을 끊거나 건드리지 않는다 */
	@Test
	void onlyTheList() {
		String text = "1. a\n1. b\n\n글\n\n1. c\n1. d";
		assertEquals("1. a\n1. b\n\n글\n\n1. c\n2. d", renumber(text, 6));
		assertEquals("1. a\n# 제목\n1. b", renumber("1. a\n# 제목\n1. b", 0));
		assertEquals("```\n1. a\n1. b\n```", renumber("```\n1. a\n1. b\n```", 1));
		assertFalse(ListNumbering.renumber(List.of("글", "", "1. a"), 0, 0).found());
	}
}

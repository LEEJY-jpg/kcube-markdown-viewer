package com.kcube.md.edit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 스프레드시트 셀을 표로 바꾸기.
 */
class PastedTableTest {

	/** 줄바꿈·따옴표·특수 문자가 든 칸 */
	@Test
	void cells() {
		assertEquals(List.of("| a          | b      |", "| ---------- | ------ |", "| 1<br>\"2\" 3 | \\<b> x |", "| 5\"         |        |"),
				PastedTable.lines("a\tb\n\"1\n\"\"2\"\"\t3\"\t<b> x\n5\"\t\n"));
		assertEquals(List.of("| \"a\" | b   |", "| --- | --- |", "| c   | d   |"), PastedTable.lines("\"a\"\tb\rc\td"));
	}

	/** 표가 아닌 글 */
	@Test
	void notTable() {
		assertNull(PastedTable.lines("한 줄\t뿐"));
		assertNull(PastedTable.lines("한 줄\t뿐\n"));
		assertNull(PastedTable.lines("탭 없음\n둘째"));
		assertNull(PastedTable.lines("\tint a;\n\tint b;\n"));
		assertNull(PastedTable.lines("if (a) {\n\tb();\n}\n"));
	}
}

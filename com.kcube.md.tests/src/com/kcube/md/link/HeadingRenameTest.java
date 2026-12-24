package com.kcube.md.link;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * 헤딩 이름 바꾸기와 앵커 링크 수정.
 */
class HeadingRenameTest {

	/**
	 * @param markdown 원문
	 * @param line     헤딩 줄
	 * @param text     새 헤딩
	 * @return 바꿀 내용
	 */
	private static HeadingRename.Plan plan(String markdown, int line, String text) {
		return HeadingRename.plan(markdown, HeadingRename.headingAt(markdown, line), text);
	}

	/** 닫는 #, 인용 안, Setext 헤딩의 글만 바꾼다 */
	@Test
	void headingText() {
		assertEquals(new HeadingRename.Edit(3, 3, "새 이름"), plan("## old ##", 0, "새 이름").heading());
		assertEquals(4, plan("> # old", 0, "new").heading().offset());
		assertEquals(new HeadingRename.Edit(0, 3, "new"), plan("old\n===\n", 1, "new").heading());
		assertNull(HeadingRename.headingAt("글\n", 0));
	}

	/** 같은 이름의 헤딩은 번호가 당겨지고, 그 링크도 따라 바뀐다 */
	@Test
	void duplicates() {
		assertEquals(Map.of("a", "b", "a-1", "a"), plan("# a\n# a\n", 0, "b").anchors());
	}

	/** 이 문서를 가리키는 링크의 조각만 바꾼다 */
	@Test
	void links() {
		Path renamed = Path.of("/p/a.md");
		Map<String, String> anchors = Map.of("old", "new");
		assertEquals(List.of(new HeadingRename.Edit(5, 3, "new"), new HeadingRename.Edit(19, 3, "new")),
				HeadingRename.linkEdits("[x](#old) [y](a.md#old) [z](b.md#old)", renamed, renamed, anchors));
		assertEquals(1, HeadingRename.linkEdits("[x](#old) [y](../a.md#Old)", Path.of("/p/d/b.md"), renamed, anchors)
				.size());
	}
}

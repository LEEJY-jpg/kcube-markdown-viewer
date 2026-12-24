package com.kcube.md.source;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 접을 수 있는 범위 찾기.
 */
class FoldsTest {

	/**
	 * @param text 원문
	 * @return "{첫 줄=마지막 줄, ...}"
	 */
	private static String folds(String text) {
		return Folds.find(List.of(text.split("\n", -1))).toString();
	}

	/** 헤딩은 같거나 높은 수준의 다음 헤딩 앞까지 접는다 */
	@Test
	void headings() {
		assertEquals("{0=8, 2=5, 4=5, 7=8}", folds("# a\n\n## b\n\n### c\n글\n\n## d\n글\n\n"));
		assertEquals("{0=1, 2=4}", folds("제목\n===\n# b\n\n글"));
		assertEquals("{}", folds("# a\n\n# b\n\n"));
	}

	/** 여러 줄 블록을 접고, 코드 안의 # 은 헤딩으로 보지 않는다 */
	@Test
	void blocks() {
		assertEquals("{0=2, 4=7, 9=10}", folds("---\na: 1\n---\n\n```\n# x\n\n```\n\n<!--\n-->\n\n글"));
		assertEquals("{1=3}", folds("- a\n  ```\n  b\n  ```\n- c"));
		assertEquals("{}", folds(""));
	}
}

package com.kcube.md.source;

import java.util.List;
import java.util.TreeMap;

import com.kcube.md.outline.HeadingParser;
import com.kcube.md.util.BlockScanner;

/**
 * 원문에서 접을 수 있는 범위를 찾는다: 헤딩의 본문, 그리고 여러 줄에 걸친 코드·수식·HTML 블록과 front matter.
 */
final class Folds {

	private Folds() {
	}

	/**
	 * @param lines 원문 줄 목록 (줄바꿈 문자 제외)
	 * @return 접어도 남는 첫 줄 번호 → 접히는 마지막 줄 번호 (0 부터, 첫 줄 순서)
	 */
	static TreeMap<Integer, Integer> find(List<String> lines) {
		TreeMap<Integer, Integer> folds = new TreeMap<>();
		BlockScanner scanner = new BlockScanner(lines);
		int line = 0;
		while (line < lines.size()) {
			int next = Math.max(line + 1, scanner.skipOpaque(line));
			add(folds, lines, line, next);
			line = next;
		}
		List<HeadingParser.Source> headings = HeadingParser.scan(String.join("\n", lines)).stream()
				.filter(heading -> !heading.nested()).toList();
		for (int i = 0; i < headings.size(); i++) {
			int end = lines.size();
			for (int j = i + 1; j < headings.size() && end == lines.size(); j++) {
				if (headings.get(j).level() <= headings.get(i).level()) {
					end = headings.get(j).line();
				}
			}
			add(folds, lines, headings.get(i).line(), end);
		}
		return folds;
	}

	/**
	 * 끝의 빈 줄을 뺀 범위가 두 줄 이상이면 넣는다.
	 *
	 * @param folds 범위를 넣을 곳
	 * @param lines 원문 줄 목록
	 * @param first 첫 줄 번호
	 * @param end   범위 다음 줄 번호
	 */
	private static void add(TreeMap<Integer, Integer> folds, List<String> lines, int first, int end) {
		int last = Math.min(end, lines.size()) - 1;
		while (last > first && lines.get(last).isBlank()) {
			last--;
		}
		if (last > first) {
			folds.put(first, last);
		}
	}
}

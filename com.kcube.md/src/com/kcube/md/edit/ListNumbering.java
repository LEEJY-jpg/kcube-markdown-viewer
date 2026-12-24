package com.kcube.md.edit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.kcube.md.util.BlockScanner;
import com.kcube.md.util.BlockScanner.Block;
import com.kcube.md.util.BlockScanner.Container;
import com.kcube.md.util.BlockScanner.View;

/**
 * 번호 목록의 번호를 첫 항목의 번호부터 차례대로 다시 매긴다. 번호의 자릿수가 바뀌면 그 항목에 딸린 줄의 들여쓰기도 같이
 * 늘리거나 줄여 하위 목록이 풀리지 않게 한다.
 */
public final class ListNumbering {

	/** 번호 표식. 그룹 1 은 번호, 2 는 구분 기호 */
	private static final Pattern NUMBER = Pattern.compile("(\\d{1,9})([.)])");

	/** 빈 줄 없이도 앞의 목록을 끝내는 줄 (헤딩, 펜스 코드, 구분선) */
	private static final Pattern INTERRUPT = Pattern
			.compile("(?:#{1,6}(?:[ \\t]|$)|```|~~~|([-*_])(?:[ \\t]*\\1){2,}[ \\t]*$).*");

	/**
	 * 번호를 다시 매긴 결과.
	 *
	 * @param lines 새 줄 목록 (줄 수는 그대로다)
	 * @param found 범위에 번호 목록이 있었으면 true
	 */
	public record Result(List<String> lines, boolean found) {
	}

	/**
	 * 번호 목록 하나의 진행 상태.
	 *
	 * @param number    직전 항목의 번호
	 * @param delimiter 구분 기호 ({@code .} 또는 {@code )})
	 * @param group     바깥 목록과 하위 목록을 묶는 번호
	 */
	private record Counter(int number, char delimiter, int group) {
	}

	/**
	 * 번호 하나를 바꾸는 일.
	 *
	 * @param line       줄 번호
	 * @param start      번호의 줄 안 위치
	 * @param end        번호 다음 위치
	 * @param text       새 번호
	 * @param containers 그 항목의 본문을 감싼 인용·목록
	 * @param group      목록 묶음 번호
	 */
	private record Change(int line, int start, int end, String text, List<Container> containers, int group) {
	}

	private ListNumbering() {
	}

	/**
	 * 주어진 줄 범위에 걸친 번호 목록(하위 목록 포함)의 번호를 다시 매긴다.
	 *
	 * @param lines 원문 줄 목록 (줄바꿈 문자 제외)
	 * @param first 범위의 첫 줄
	 * @param last  범위의 끝 줄
	 * @return 결과
	 */
	public static Result renumber(List<String> lines, int first, int last) {
		BlockScanner scanner = new BlockScanner(lines);
		TreeMap<Integer, Counter> counters = new TreeMap<>();
		List<Change> changes = new ArrayList<>();
		Set<Integer> touched = new HashSet<>();
		int groups = 0;
		for (int i = 0; i < lines.size(); i++) {
			String line = lines.get(i);
			int next = scanner.skipOpaque(i);
			boolean blankBefore = i > 0 && lines.get(i - 1).isBlank();
			if (!line.isBlank()) {
				List<ListContinuation.Level> levels = next > i ? List.of() : ListContinuation.levels(scanner, lines, i);
				if (levels.isEmpty()) {
					Block block = scanner.open(i);
					if (blankBefore || INTERRUPT.matcher(line.substring(block.view().start())).matches()) {
						counters.tailMap(block.containers().size(), true).clear();
					}
				}
				for (ListContinuation.Level level : levels) {
					int depth = level.depth();
					if (level.quote()) {
						if (blankBefore) {
							counters.tailMap(depth, true).clear();
						}
						continue;
					}
					counters.tailMap(depth, false).clear();
					String marker = line.substring(level.start(), level.end()).strip();
					Matcher m = NUMBER.matcher(marker);
					if (!m.matches()) {
						counters.remove(depth);
						continue;
					}
					char delimiter = m.group(2).charAt(0);
					Counter previous = counters.get(depth);
					Counter current;
					if (previous == null || previous.delimiter() != delimiter) {
						int group = counters.isEmpty() ? ++groups : counters.firstEntry().getValue().group();
						current = new Counter(Integer.parseInt(m.group(1)), delimiter, group);
					} else {
						current = new Counter(previous.number() + 1, delimiter, previous.group());
						String digits = digits(current.number(), m.group(1));
						if (!digits.equals(m.group(1))) {
							changes.add(new Change(i, level.start(), level.start() + m.group(1).length(), digits,
									containers(scanner, i, depth), current.group()));
						}
					}
					counters.put(depth, current);
				}
			}
			// 이 줄이 열려 있는 목록에 속하고 범위 안에 있으면 그 묶음을 고칠 대상으로 삼는다
			if (i >= first && i <= last && !line.isBlank() && !counters.isEmpty()) {
				touched.add(counters.firstEntry().getValue().group());
			}
			i = Math.max(i, next - 1);
		}
		return new Result(apply(scanner, lines, changes.stream().filter(c -> touched.contains(c.group())).toList()),
				!touched.isEmpty());
	}

	/**
	 * @param number 새 번호
	 * @param old    지금 번호
	 * @return 새 번호의 글자. {@code 01} 처럼 자릿수를 맞춰 쓴 번호는 자릿수를 유지한다
	 */
	private static String digits(int number, String old) {
		int value = Math.min(number, 999_999_999);
		return old.length() > 1 && old.startsWith("0") ? String.format("%0" + old.length() + "d", value)
				: Integer.toString(value);
	}

	/**
	 * @param scanner 블록 해석기
	 * @param line    항목의 첫 줄
	 * @param depth   항목 표식의 겹 수
	 * @return 그 항목의 본문을 감싼 인용·목록 (항목 자신까지)
	 */
	private static List<Container> containers(BlockScanner scanner, int line, int depth) {
		List<Container> all = scanner.open(line).containers();
		return List.copyOf(all.subList(0, Math.min(depth + 1, all.size())));
	}

	/**
	 * @param scanner 블록 해석기
	 * @param lines   원문 줄 목록
	 * @param changes 바꿀 번호 (문서 순서)
	 * @return 번호를 바꾸고 딸린 줄의 들여쓰기를 맞춘 줄 목록
	 */
	private static List<String> apply(BlockScanner scanner, List<String> lines, List<Change> changes) {
		int[] shift = new int[lines.size()];
		int[] at = new int[lines.size()];
		for (Change change : changes) {
			int delta = change.text().length() - (change.end() - change.start());
			if (delta == 0) {
				continue;
			}
			List<Container> outer = change.containers().subList(0, change.containers().size() - 1);
			for (int i = change.line() + 1; i < lines.size(); i++) {
				if (lines.get(i).isBlank()) {
					continue;
				}
				View inside = scanner.strip(i, change.containers());
				if (inside == null) {
					break;
				}
				shift[i] += delta;
				at[i] = scanner.strip(i, outer).start();
			}
		}
		List<String> result = new ArrayList<>(lines);
		for (Change change : changes) {
			String line = result.get(change.line());
			result.set(change.line(), line.substring(0, change.start()) + change.text() + line.substring(change.end()));
		}
		for (int i = 0; i < result.size(); i++) {
			String line = result.get(i);
			if (shift[i] > 0) {
				char[] pad = new char[shift[i]];
				Arrays.fill(pad, ' ');
				result.set(i, line.substring(0, at[i]) + new String(pad) + line.substring(at[i]));
			} else if (shift[i] < 0) {
				int from = at[i];
				while (from > 0 && at[i] - from < -shift[i] && line.charAt(from - 1) == ' ') {
					from--;
				}
				result.set(i, line.substring(0, from) + line.substring(at[i]));
			}
		}
		return result;
	}
}

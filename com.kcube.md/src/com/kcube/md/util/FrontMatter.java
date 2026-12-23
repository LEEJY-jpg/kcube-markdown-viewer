package com.kcube.md.util;

import java.util.Iterator;
import java.util.regex.Pattern;

/**
 * 문서 맨 앞의 front matter(<code>---</code> 와 <code>---</code> 또는 <code>...</code> 사이에 적은 YAML 항목)를 찾는다.
 * <p>
 * Preview 의 {@code web/js/frontmatter.js} 와 조건이 같아야 한다.
 */
public final class FrontMatter {

	/** 여는 줄 */
	private static final Pattern OPEN = Pattern.compile("---[ \\t]*");

	/** 닫는 줄 */
	private static final Pattern CLOSE = Pattern.compile("(?:---|\\.\\.\\.)[ \\t]*");

	/** 비었거나 주석인 줄 */
	private static final Pattern SKIP = Pattern.compile("[ \\t]*|#.*", Pattern.DOTALL);

	/** 항목 줄의 앞부분 ("이름:" 뒤에 공백이나 줄 끝) */
	private static final Pattern KEY = Pattern.compile("[^ \\t#\\-|>\\[\\]{}!*&%@`:].*?:(?:[ \\t]|\\z)", Pattern.DOTALL);

	private FrontMatter() {
	}

	/**
	 * front matter 의 줄 수를 센다. 첫 내용이 "이름: 값" 이 아니면 구분선으로 시작한 본문으로 본다.
	 *
	 * @param lines 문서 첫 줄부터의 줄 (줄바꿈 문자 제외). 판단에 필요한 만큼만 읽는다
	 * @return 여는 줄과 닫는 줄을 포함한 줄 수. front matter 가 없으면 0
	 */
	public static int count(Iterator<String> lines) {
		if (!lines.hasNext() || !OPEN.matcher(lines.next()).matches()) {
			return 0;
		}
		boolean found = false;
		for (int count = 2; lines.hasNext(); count++) {
			String line = lines.next();
			// 닫지 않은 긴 문서는 글자를 입력할 때마다 끝까지 보므로 정규식은 꼭 필요한 줄에만 쓴다
			if ((line.startsWith("---") || line.startsWith("...")) && CLOSE.matcher(line).matches()) {
				return found ? count : 0;
			}
			if (!found && !SKIP.matcher(line).matches()) {
				if (!KEY.matcher(line).lookingAt()) {
					return 0;
				}
				found = true;
			}
		}
		return 0;
	}
}

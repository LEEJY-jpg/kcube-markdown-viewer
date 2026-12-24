package com.kcube.md.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Preview 가 태그로 처리하는 원시 HTML. 목록은 {@code web/js/html.js} 의 KC_HTML_TAGS, KC_HTML_UNWRAPPED 와 같아야 한다.
 */
public final class HtmlTags {

	/** Preview 가 태그로 처리하는 이름. 나머지는 글자 그대로 보인다 */
	private static final String NAMES = "a|abbr|b|bdi|bdo|big|blockquote|br|caption|center|cite|code|col|colgroup|dd|del"
			+ "|details|dfn|div|dl|dt|em|figcaption|figure|font|h[1-6]|hr|i|img|ins|kbd|li|mark|ol|p|picture|pre|q|rp|rt"
			+ "|ruby|s|samp|small|source|span|strike|strong|sub|summary|sup|table|tbody|td|tfoot|th|thead|time|tr|tt|u"
			+ "|ul|var|wbr";

	/** 인라인 코드(그룹 1, 태그를 찾지 않는다), 주석, 태그 */
	private static final Pattern HIDDEN = Pattern.compile("(?i)((?<![\\\\`])(`+)(?!`).+?(?<!`)\\2(?!`))|<!--.*?-->"
			+ "|(?<!\\\\)</?(?:" + NAMES + ")(?:\\s(?:[^<>\"']|\"[^\"]*\"|'[^']*')*)?/?>");

	private HtmlTags() {
	}

	/**
	 * 화면에 글자로 보이지 않는 태그와 주석을 걷어 낸다. 인라인 코드 안은 그대로 둔다.
	 *
	 * @param text Markdown 인라인 원문
	 * @return 태그와 주석을 뺀 글
	 */
	public static String strip(String text) {
		return text.indexOf('<') < 0 ? text
				: HIDDEN.matcher(text).replaceAll(m -> m.group(1) == null ? "" : Matcher.quoteReplacement(m.group(1)));
	}
}

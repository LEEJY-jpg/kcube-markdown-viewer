package com.kcube.md.link;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.kcube.md.outline.HeadingParser;
import com.kcube.md.util.HtmlTags;

/**
 * 문서 안에서 {@code #이름} 링크가 가리킬 수 있는 자리. 헤딩마다 GitHub 방식의 이름(소문자, 문장부호 제거, 공백은 '-')을
 * 정한다.
 * <p>
 * Preview 는 렌더링한 헤딩의 글자로 이름을 만든다(viewer.js 의 headingAnchors). 여기서는 원문에서 그 글자를 어림하므로,
 * 링크가 깨졌다고 알릴 때는 확실할 때만 그렇게 말하도록 {@link #mayContain(String)} 을 쓴다.
 */
public final class HeadingAnchors {

	/** 줄 번호 조각 (#L10, #L10-L20, #10) */
	private static final Pattern LINE = Pattern.compile("L?(\\d{1,9})(?:-L?\\d+)?");

	/** 원시 HTML 에 적은 이름 (id="...", name="...") */
	private static final Pattern HTML_NAME = Pattern.compile("<[a-zA-Z][^<>]*?\\s(?:id|name)\\s*=\\s*[\"']([^\"']+)[\"']");

	/** 각주처럼 Preview 가 스스로 만드는 이름 */
	private static final Pattern GENERATED = Pattern.compile("fn(?:ref)?-\\d+(?:-\\d+)?");

	/** 인라인 코드. 안쪽은 문법을 해석하지 않는다 */
	private static final Pattern CODE = Pattern.compile("(`+)(?!`)(.+?)(?<!`)\\1(?!`)");

	/** 이미지 (글자를 남기지 않는다) */
	private static final Pattern IMAGE = Pattern.compile("!\\[[^\\]]*\\]\\([^)]*\\)");

	/** 링크 (표시 글만 남긴다) */
	private static final Pattern LINK = Pattern.compile("\\[([^\\]]*)\\]\\([^)]*\\)");

	/** 원시 HTML 로 쓴 헤딩. 그룹 1 은 수준, 2 는 안쪽 글 */
	private static final Pattern HTML_HEADING = Pattern.compile("(?is)<h([1-6])(?:\\s[^<>]*)?>(.*?)</h\\1\\s*>");

	/** 기호 하나로 바뀌어 표시되는 표기 ((c), (r), (tm), 줄표) */
	private static final Pattern SYMBOL = Pattern.compile("(?i)\\((?:c|r|tm)\\)|(?<!-)-{2,3}(?!-)");

	/** 밑줄로 쓴 강조 */
	private static final Pattern UNDERSCORE = Pattern
			.compile("(?<![\\p{L}\\p{N}_\\\\])(_{1,3})(?=\\S)(.+?)(?<=\\S)\\1(?![\\p{L}\\p{N}_])");

	/** 이름에서 빼는 글자 */
	private static final Pattern DROPPED = Pattern.compile("[^\\p{L}\\p{N}\\s_-]", Pattern.UNICODE_CHARACTER_CLASS);

	/** 공백 */
	private static final Pattern SPACE = Pattern.compile("\\s", Pattern.UNICODE_CHARACTER_CLASS);

	/** 원문만으로는 표시될 글자를 알 수 없는 표기 (수식, 문자 참조, 참조 링크) */
	private static final Pattern UNSURE = Pattern.compile("\\$.*\\$|&#?\\w+;|\\]\\[");

	/** 문서 순서의 헤딩 */
	private final List<Anchor> _anchors = new ArrayList<>();

	/** 이름 → 줄 번호 (같은 이름이면 먼저 나온 것) */
	private final Map<String, Integer> _lines = new HashMap<>();

	/** 글자와 숫자만 남긴 이름 */
	private final Set<String> _loose = new HashSet<>();

	/** 이름을 확신할 수 없는 헤딩이 있는지 여부 */
	private boolean _unsure;

	/**
	 * 링크로 가리킬 수 있는 헤딩.
	 *
	 * @param name   이름 ({@code #} 제외)
	 * @param text   표시할 헤딩 글
	 * @param source 헤딩 원문 (인라인 문법 포함)
	 * @param level  헤딩 수준 (1~6)
	 * @param line   원본 줄 번호 (0 부터)
	 * @param nested 인용이나 목록 안에 있으면 true
	 */
	public record Anchor(String name, String text, String source, int level, int line, boolean nested) {
	}

	/**
	 * @param markdown Markdown 원문
	 */
	public HeadingAnchors(String markdown) {
		Map<String, Integer> seen = new HashMap<>();
		for (HeadingParser.Source heading : HeadingParser.scan(markdown)) {
			String text = plainText(heading.text());
			String slug = slugify(text);
			int count = seen.merge(slug, 1, Integer::sum) - 1;
			String name = count == 0 ? slug : slug + "-" + count;
			_anchors.add(new Anchor(name, text, heading.text(), heading.level(), heading.line(), heading.nested()));
			_lines.putIfAbsent(name, heading.line());
			_loose.add(loosen(name));
			_unsure |= UNSURE.matcher(heading.text()).find();
		}
		if (markdown.contains("id") || markdown.contains("name")) {
			addHtmlNames(markdown);
		}
		if (markdown.contains("<h") || markdown.contains("<H")) {
			addHtmlHeadings(markdown);
		}
	}

	/**
	 * 원시 HTML 에 적은 이름도 찾아 둔다.
	 *
	 * @param markdown Markdown 원문
	 */
	private void addHtmlNames(String markdown) {
		String[] lines = markdown.split("\\r\\n|\\r|\\n", -1);
		for (int i = 0; i < lines.length; i++) {
			Matcher m = HTML_NAME.matcher(lines[i]);
			while (m.find()) {
				_lines.putIfAbsent(m.group(1), i);
			}
		}
	}

	/**
	 * 원시 HTML 로 쓴 헤딩({@code <h1>제목</h1>})도 가리킬 수 있는 자리로 넣는다.
	 *
	 * @param markdown Markdown 원문
	 */
	private void addHtmlHeadings(String markdown) {
		Matcher m = HTML_HEADING.matcher(markdown);
		int line = 0;
		int from = 0;
		while (m.find()) {
			line += (int) markdown.substring(from, m.start()).chars().filter(c -> c == '\n').count();
			from = m.start();
			String name = slugify(HtmlTags.strip(m.group(2)));
			// 같은 이름의 헤딩이 있으면 뒤의 번호(-1, -2)가 원문만으로는 확실하지 않다
			_unsure |= _lines.putIfAbsent(name, line) != null;
			_loose.add(loosen(name));
		}
	}

	/**
	 * @return 문서 순서의 헤딩 목록
	 */
	public List<Anchor> anchors() {
		return List.copyOf(_anchors);
	}

	/**
	 * 링크 조각이 가리키는 줄을 찾는다.
	 *
	 * @param fragment {@code #} 을 뺀 조각 (디코딩한 값)
	 * @return 원본 줄 번호 (0 부터). 없으면 -1
	 */
	public int line(String fragment) {
		Integer line = _lines.get(fragment);
		if (line == null) {
			line = _lines.get(fragment.toLowerCase(Locale.ROOT));
		}
		return line != null ? line : lineNumber(fragment);
	}

	/**
	 * 링크 조각이 가리키는 자리가 있을 수 있는지 본다. 없다고 확신할 때만 false 다.
	 *
	 * @param fragment {@code #} 을 뺀 조각 (디코딩한 값)
	 * @return 있거나, 없다고 확신할 수 없으면 true
	 */
	public boolean mayContain(String fragment) {
		return fragment.isEmpty() || "top".equalsIgnoreCase(fragment) || _unsure || line(fragment) >= 0
				|| _loose.contains(loosen(fragment)) || GENERATED.matcher(fragment).matches();
	}

	/**
	 * @param fragment 링크 조각 (null 허용)
	 * @return {@code #L10} 처럼 줄을 가리키면 그 줄 번호 (0 부터), 아니면 -1
	 */
	static int lineNumber(String fragment) {
		Matcher m = LINE.matcher(fragment == null ? "" : fragment);
		return m.matches() ? Math.max(Integer.parseInt(m.group(1)), 1) - 1 : -1;
	}

	/**
	 * @param text 표시되는 헤딩 글
	 * @return GitHub 방식의 이름
	 */
	static String slugify(String text) {
		String kept = DROPPED.matcher(text.strip().toLowerCase(Locale.ROOT)).replaceAll("");
		return SPACE.matcher(kept).replaceAll("-");
	}

	/**
	 * @param name 이름
	 * @return 글자와 숫자만 남긴 이름
	 */
	private static String loosen(String name) {
		return slugify(name).replaceAll("[\\s_-]", "");
	}

	/**
	 * 헤딩 원문에서 화면에 표시되는 글자를 어림한다.
	 *
	 * @param source 헤딩 원문
	 * @return 표시되는 글자
	 */
	static String plainText(String source) {
		StringBuilder text = new StringBuilder();
		String visible = HtmlTags.strip(source);
		Matcher m = CODE.matcher(visible);
		int from = 0;
		while (m.find()) {
			text.append(stripInline(visible.substring(from, m.start()))).append(m.group(2));
			from = m.end();
		}
		return text.append(stripInline(visible.substring(from))).toString().strip();
	}

	/**
	 * @param source 인라인 코드를 뺀 헤딩 원문
	 * @return 링크·강조 표시를 걷어 낸 글
	 */
	private static String stripInline(String source) {
		String text = IMAGE.matcher(source).replaceAll("");
		text = LINK.matcher(text).replaceAll("$1");
		text = SYMBOL.matcher(text).replaceAll("\u2013");
		text = UNDERSCORE.matcher(text).replaceAll("$2");
		return text.replaceAll("\\*+|~~", "").replaceAll("\\\\(?=\\p{Punct})", "");
	}
}

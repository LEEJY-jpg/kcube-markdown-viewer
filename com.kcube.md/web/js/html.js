/**
 * 문서에 적은 원시 HTML 중 안전한 태그만 골라 보여 준다.
 * <p>
 * 허용한 태그와 속성만 골라 처음부터 다시 쓰므로, 원문의 스크립트·이벤트 속성·스타일시트는 결과에 들어갈 수 없다. 주석은 숨기고,
 * 허용하지 않은 태그는 글자 그대로 보여 준다. 목록을 바꾸면 Java 의 HtmlTags 도 함께 바꾼다.
 */

/** 모든 허용 태그에 쓸 수 있는 속성 */
var KC_HTML_COMMON = 'id title lang dir align style';

/** 허용하는 태그와, 그 태그에만 더 쓸 수 있는 속성 */
var KC_HTML_TAGS = {
	a: 'href', abbr: '', b: '', bdi: '', bdo: '', big: '', blockquote: '', br: '', caption: '', center: '', cite: '',
	code: '', col: 'span width', colgroup: 'span width', dd: '', del: '', details: 'open', dfn: '', div: '', dl: '', dt: '',
	em: '', figcaption: '', figure: '', font: 'color', h1: '', h2: '', h3: '', h4: '', h5: '', h6: '', hr: 'width', i: '',
	img: 'src alt width height', ins: '', kbd: '', li: 'value', mark: '', ol: 'start type reversed', p: '', pre: '', q: '',
	rp: '', rt: '', ruby: '', s: '', samp: '', small: '', span: '', strike: '', strong: '', sub: '', summary: '', sup: '',
	table: 'width', tbody: '', td: 'colspan rowspan width height valign', tfoot: '', th: 'colspan rowspan width height valign',
	thead: '', time: 'datetime', tr: 'valign', tt: '', u: '', ul: '', 'var': '', wbr: ''
};

/** 태그는 버리고 안의 내용만 남기는 태그. picture 안의 img 는 그대로 보인다 */
var KC_HTML_UNWRAPPED = { picture: true, source: true };

/** 값 없이 쓰는 속성 */
var KC_HTML_FLAGS = { open: true, reversed: true };

/** style 속성에서 허용하는 항목 */
var KC_CSS_NAMES = /^(?:color|background-color|text-align|vertical-align|font-(?:size|style|weight)|text-decoration|(?:max-|min-)?(?:width|height)|white-space)$/;

/** style 항목의 값. 괄호는 색 함수에만 쓸 수 있어 url() 로 외부 주소를 부르지 못한다 */
var KC_CSS_VALUE = /^(?:[\w\s.%#-]|(?:rgb|hsl)a?\([\d\s.,%\/deg]*\))+$/i;

/** 주석, 또는 태그 하나. 그룹 1 은 닫는 태그의 /, 2 는 이름, 3 은 속성 */
var KC_HTML_TAG = /<!--[\s\S]*?(?:-->|$)|<(\/?)([a-z][a-z0-9-]*)((?:\s+[^\s"'=<>`\/]+(?:\s*=\s*(?:"[^"]*"|'[^']*'|[^\s"'=<>`]+))?)*)\s*\/?>/gi;

/** 속성 하나. 그룹 1 은 이름, 2~4 는 값 */
var KC_HTML_ATTRIBUTE = /([^\s"'=<>`\/]+)(?:\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s"'=<>`]+)))?/g;

/**
 * 원시 HTML 에 적은 이름(id, name)을 링크로 가리킬 수 있게, 보이지 않는 표시 자리로 바꾼다.
 * @param {string} html 원시 HTML
 * @returns {string} 이름마다 하나씩의 빈 요소 (없으면 빈 문자열)
 */
function namedAnchors(html) {
	var anchors = '';
	html.replace(/<[a-z][^<>]*?\s(?:id|name)\s*=\s*["']([^"']+)["']/gi, function(tag, name) {
		anchors += '<span id="' + escapeHtml(name) + '"></span>';
		return tag;
	});
	return anchors;
}

/**
 * 태그 사이의 글자를 출력할 수 있게 바꾼다. &amp;nbsp; 같은 문자 참조는 살린다.
 * @param {string} text 태그가 아닌 부분
 * @returns {string} 출력 HTML
 */
function kcHtmlText(text) {
	return text.replace(/&(?!(?:#\d{1,7}|#x[\da-f]{1,6}|[a-z][\da-z]{1,31});)/gi, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;');
}

/**
 * 링크나 이미지 주소를 검사한다. javascript: 처럼 실행되는 주소는 받지 않는다.
 * @param {Object} md markdown-it 인스턴스
 * @param {string} value 주소
 * @returns {string|null} 쓸 수 있는 주소. 위험하면 null
 */
function kcHtmlUrl(md, value) {
	// 브라우저는 주소 안의 제어 문자를 무시하므로(java\nscript:) 검사하기 전에 뺀다
	var url = md.normalizeLink(value.replace(/[\u0000-\u001f\u007f]/g, '').trim());
	return md.validateLink(url) ? url : null;
}

/**
 * style 속성에서 허용한 항목만 남긴다.
 * @param {string} value style 값
 * @returns {string} 남긴 값 (없으면 빈 문자열)
 */
function kcHtmlStyle(value) {
	return value.split(';').map(function(item) {
		var colon = item.indexOf(':');
		var name = item.substring(0, colon).trim().toLowerCase();
		var text = item.substring(colon + 1).trim();
		return colon > 0 && KC_CSS_NAMES.test(name) && KC_CSS_VALUE.test(text) ? name + ': ' + text : '';
	}).filter(Boolean).join('; ');
}

/**
 * 태그의 속성 중 허용한 것만 다시 쓴다.
 * @param {Object} md markdown-it 인스턴스
 * @param {string} tag 태그 이름 (소문자)
 * @param {string} source 속성 원문
 * @returns {string} 앞에 공백이 붙은 속성들 (없으면 빈 문자열)
 */
function kcHtmlAttributes(md, tag, source) {
	var allowed = (KC_HTML_COMMON + ' ' + KC_HTML_TAGS[tag]).split(' ');
	var seen = {};
	var result = '';
	source.replace(KC_HTML_ATTRIBUTE, function(whole, rawName, a, b, c) {
		var name = rawName.toLowerCase();
		if (name === 'name' && tag === 'a') {
			name = 'id';
		}
		if (allowed.indexOf(name) < 0 || seen['$' + name]) {
			return whole;
		}
		var raw = a !== undefined ? a : b !== undefined ? b : c || '';
		var value = md.utils.unescapeAll(raw.replace(/\\/g, '\\\\'));
		if (name === 'href' || name === 'src') {
			value = kcHtmlUrl(md, value);
		} else if (name === 'style') {
			value = kcHtmlStyle(value) || null;
		}
		if (value !== null) {
			seen['$' + name] = true;
			result += ' ' + name + (KC_HTML_FLAGS[name] ? '' : '="' + escapeHtml(value) + '"');
		}
		return whole;
	});
	return result;
}

/**
 * 원시 HTML 을 안전한 HTML 로 바꾼다.
 * @param {Object} md markdown-it 인스턴스
 * @param {string} html 원시 HTML
 * @param {number} line 첫 여는 태그에 남길 원본 줄 번호 (남기지 않으면 -1)
 * @returns {{html: string, tags: boolean}} 출력 HTML 과, 허용한 태그가 하나라도 있었는지 여부
 */
function kcSafeHtml(md, html, line) {
	var out = '';
	var from = 0;
	var tags = false;
	var match;
	KC_HTML_TAG.lastIndex = 0;
	while ((match = KC_HTML_TAG.exec(html))) {
		out += kcHtmlText(html.substring(from, match.index));
		from = KC_HTML_TAG.lastIndex;
		var name = (match[2] || '').toLowerCase();
		if (!name || KC_HTML_UNWRAPPED.hasOwnProperty(name)) {
			continue;
		}
		if (!KC_HTML_TAGS.hasOwnProperty(name)) {
			out += namedAnchors(match[0]) + escapeHtml(match[0]);
			continue;
		}
		tags = true;
		if (match[1]) {
			out += '</' + name + '>';
			continue;
		}
		out += '<' + name + (line >= 0 ? ' data-line="' + line + '"' : '') + kcHtmlAttributes(md, name, match[3]) + '>';
		line = -1;
	}
	return { html: out + kcHtmlText(html.substring(from)), tags: tags };
}

/**
 * markdown-it 에 원시 HTML 출력 규칙을 등록한다.
 * @param {Object} md markdown-it 인스턴스
 */
function kcHtml(md) {
	/**
	 * 인라인 원시 HTML(태그 하나 또는 주석)을 렌더링한다.
	 * @param {Array} tokens 토큰 목록
	 * @param {number} idx 현재 토큰 인덱스
	 * @returns {string} 출력 HTML
	 */
	md.renderer.rules.html_inline = function(tokens, idx) {
		return kcSafeHtml(md, tokens[idx].content, -1).html;
	};
	/**
	 * 블록 원시 HTML 을 렌더링한다. 허용한 태그가 없으면 글자만 문단으로 출력한다.
	 * @param {Array} tokens 토큰 목록
	 * @param {number} idx 현재 토큰 인덱스
	 * @returns {string} 출력 HTML
	 */
	md.renderer.rules.html_block = function(tokens, idx) {
		var line = tokens[idx].map ? tokens[idx].map[0] : -1;
		var safe = kcSafeHtml(md, tokens[idx].content, line);
		var text = safe.html.replace(/\n+$/, '');
		if (safe.tags || !text.trim()) {
			return text ? text + '\n' : '';
		}
		return '<p' + (line >= 0 ? ' data-line="' + line + '"' : '') + '>' + text + '</p>\n';
	};
}

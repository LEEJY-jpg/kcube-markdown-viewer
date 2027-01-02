/**
 * KCube Markdown Viewer (Eclipse 임베디드 뷰어).
 * <p>
 * 기존 MarkDownViewer(jQuery/DOMPurify 의존)를 jQuery 없이 동작하도록 옮긴 버전.
 * Java(Eclipse)가 renderMarkdown() 을 호출해 본문을 교체한다.
 */

/** 렌더링 결과를 담는 컨테이너 */
var content = document.getElementById('content');

/** 현재 문서의 폴더 URI (상대 경로 링크·이미지 보정용, 없으면 빈 문자열) */
var currentBaseUri = '';

/** 현재 문서의 원본 줄 수 (스크롤 동기화에서 문서 끝 위치로 쓴다) */
var sourceLineCount = 1;

/**
 * 문자열을 HTML 로 이스케이프한다.
 * @param {string} str 원본 문자열
 * @returns {string} 이스케이프된 문자열
 */
function escapeHtml(str) {
	return String(str).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;');
}

/** 직전 본문 렌더링에서 쓴 문법 강조 결과. 키는 언어 + 코드 원문이며, 바뀌지 않은 코드 블록은 다시 강조하지 않는다. */
var highlightCache = new Map();
/**
 * 직전 본문 렌더링 뒤로 쓴 문법 강조 결과. 본문 렌더링이 끝나면 highlightCache 자리에 들어가므로, 더는 쓰지 않는
 * 결과(고치기 전의 코드 등)는 다음 렌더링 뒤에 버려진다. 큰 코드 블록을 고쳐도 옛 결과가 쌓이지 않는다.
 */
var highlightUsed = new Map();

/**
 * 코드를 highlight.js 로 강조한다. 같은 언어·원문은 캐시를 쓴다.
 * @param {string} str 코드 원문
 * @param {string} lang highlight.js 가 아는 언어
 * @returns {string} 강조한 HTML
 */
function highlightCached(str, lang) {
	var key = lang + '\n' + str;
	var body = highlightUsed.get(key);
	if (body === undefined) {
		body = highlightCache.get(key);
		if (body === undefined) {
			body = hljs.highlight(str, { language: lang }).value;
		}
		highlightUsed.set(key, body);
	}
	return body;
}

/**
 * 코드 블록을 복사/접기 버튼이 있는 HTML 로 렌더링한다. (markdown-it highlight 콜백)
 * @param {string} str 코드 원문
 * @param {string} lang 언어 (없으면 빈 문자열)
 * @returns {string} 코드 블록 HTML
 */
function highlightCode(str, lang) {
	if (lang === 'mermaid') {
		return '<pre class="kc-mermaid" data-source="' + escapeHtml(str) + '"></pre>';
	}
	if (lang === 'math' && typeof mathPlaceholder === 'function') {
		return mathPlaceholder('pre', str.replace(/\n$/, ''), true, null);
	}
	var label = escapeHtml(lang || 'Text');
	var body;
	if (lang && window.hljs && hljs.getLanguage(lang)) {
		body = highlightCached(str, lang);
	} else {
		body = escapeHtml(str);
	}
	return '<pre class="code-container">' +
		'<div class="code-header">' +
		'<div class="code-language-label" onclick="toggleCode(this)" data-language="' + label + '">' + label + ' ▲</div>' +
		'<button class="copy-btn" onclick="copyCode(this)">copy</button>' +
		'</div>' +
		'<code class="hljs ' + label + '">' + body + '</code>' +
		'</pre>';
}

/**
 * markdown-it 인스턴스. html:true 이지만 원시 HTML 은 html.js 가 허용한 태그만 통과시키고 나머지는 이스케이프해
 * 텍스트로 보여준다.
 */
var md = window.markdownit({
	html: true,
	linkify: true,
	typographer: true,
	breaks: false,
	highlight: highlightCode
});

/**
 * 자동 링크의 메일 주소에서 뒤에 붙은 조사를 뺀다 ('a@b.com으로' → 'a@b.com'). linkify 는 한글도 도메인 글자로 보기 때문이다.
 * 'a@b.한국' 처럼 점 뒤가 한글인 도메인은 그대로 둔다.
 */
var linkifyMatch = md.linkify.match;
md.linkify.match = function(text) {
	var matches = linkifyMatch.call(this, text);
	(matches || []).forEach(function(match) {
		var josa = match.schema === 'mailto:' && /@[\x21-\x7e]*[a-z0-9]([ㄱ-ㅎㅏ-ㅣ가-힣]+)$/i.exec(match.raw);
		if (josa) {
			var length = josa[1].length;
			match.lastIndex -= length;
			match.raw = match.raw.slice(0, -length);
			match.text = match.text.slice(0, -length);
			match.url = match.url.slice(0, -length);
		}
	});
	return matches;
};

// 원시 HTML 중 안전한 태그 (html.js)
if (typeof kcHtml === 'function') {
	md.use(kcHtml);
}

// 파일 맨 앞의 front matter 를 표로 (frontmatter.js)
if (typeof kcFrontMatter === 'function') {
	md.use(kcFrontMatter);
}

// GitHub 확장: 작업 목록, 알림 상자, 각주 (gfm.js)
if (typeof kcGfm === 'function') {
	md.use(kcGfm);
}

// 수식: $...$, $$...$$, ```math (math.js, KaTeX 는 수식이 있을 때만 불러온다)
if (typeof kcMath === 'function') {
	md.use(kcMath);
}

/**
 * 인라인 코드를 클릭하면 복사되도록 렌더링한다.
 * @param {Array} tokens 토큰 목록
 * @param {number} idx 현재 토큰 인덱스
 * @returns {string} 인라인 코드 HTML
 */
md.renderer.rules.code_inline = function(tokens, idx) {
	return '<code class="inline-code" onclick="copyInlineCode(this, event)">' + escapeHtml(tokens[idx].content) + '</code>';
};

/** 원본 줄 번호(data-line)를 남기는 블록 토큰 종류 */
var LINE_TOKENS = {
	heading_open: true, paragraph_open: true, blockquote_open: true, bullet_list_open: true,
	ordered_list_open: true, list_item_open: true, table_open: true, tr_open: true, hr: true
};

/**
 * 블록 토큰에 원본 줄 번호(0 부터)를 data-line 속성으로 남긴다. Outline 이동과 Source ↔ Preview
 * 스크롤 동기화가 이 값으로 위치를 찾는다.
 * @param {Object} state markdown-it core 상태
 */
md.core.ruler.push('kc_source_line', function(state) {
	for (var i = 0; i < state.tokens.length; i++) {
		var token = state.tokens[i];
		if (token.map && LINE_TOKENS[token.type]) {
			token.attrSet('data-line', String(token.map[0]));
		}
	}
});

['fence', 'code_block'].forEach(function(name) {
	var render = md.renderer.rules[name];
	/**
	 * 코드 블록 바깥 &lt;pre&gt; 에 원본 줄 번호를 붙인다 (highlight 결과는 토큰 속성을 쓰지 않으므로 직접 넣는다).
	 * @param {Array} tokens 토큰 목록
	 * @param {number} idx 현재 토큰 인덱스
	 * @param {Object} options markdown-it 옵션
	 * @param {Object} env 렌더링 환경
	 * @param {Object} self 렌더러
	 * @returns {string} 출력 HTML
	 */
	md.renderer.rules[name] = function(tokens, idx, options, env, self) {
		var html = render(tokens, idx, options, env, self);
		var map = tokens[idx].map;
		return map && !/^<pre[^>]*data-line=/.test(html) ? html.replace(/^<pre/, '<pre data-line="' + map[0] + '"') : html;
	};
});

/**
 * Eclipse 텍스트 에디터(Source 탭)와 동일한 글꼴을 본문 전체에 적용한다.
 * @param {string} family 글꼴 이름
 * @param {number} sizePx 글꼴 크기(px)
 */
function applyFont(family, sizePx) {
	var style = document.getElementById('eclipse-font');
	if (!style) {
		style = document.createElement('style');
		style.id = 'eclipse-font';
		document.head.appendChild(style);
	}
	var face = '"' + family.replace(/["\\]/g, '') + '", monospace';
	// KaTeX 수식은 자체 수학 글꼴을 써야 하므로 제외한다. mermaid 는 기본 글꼴로 상자 크기를 재므로, 표시할 때
	// 글꼴이 바뀌면 글자가 잘린다. :not() 이 우선순위를 높여 아래 mermaid 규칙을 이기므로 여기서도 제외해야 한다
	var css = '.MarkDownViewer, .MarkDownViewer *:not(.katex):not(.katex *):not(.kc-mermaid):not(.kc-mermaid *) { font-family: ' + face + ' !important; }'
		+ '.MarkDownViewer { font-size: ' + sizePx + 'px !important; }'
		+ '.MarkDownViewer .kc-mermaid, .MarkDownViewer .kc-mermaid * { font-family: Arimo, Arial, "Liberation Sans", Helvetica, sans-serif !important; }'
		+ '.MarkDownViewer pre, .MarkDownViewer code { font-size: 1em !important; }'
		+ '.MarkDownViewer h1 { font-size: 1.6em !important; }'
		+ '.MarkDownViewer h2 { font-size: 1.4em !important; }'
		+ '.MarkDownViewer h3 { font-size: 1.25em !important; }'
		+ '.MarkDownViewer h4 { font-size: 1.1em !important; }';
	// Java 는 렌더링할 때마다 부른다. 같은 내용이라도 다시 넣으면 문서 전체의 스타일을 다시 계산하므로 바뀐 때만 넣는다
	if (style.textContent !== css) {
		style.textContent = css;
		invalidateLineAnchors();
	}
}

/**
 * Eclipse 에디터 배경에 맞춰 밝은/어두운 테마를 적용한다. mermaid 는 다음 렌더링 때 배경색을 보고 테마를 고른다.
 * @param {boolean} dark 어두운 테마면 true
 * @param {string} background 다크 테마 배경색 (CSS 색, 없으면 빈 문자열)
 */
function applyTheme(dark, background) {
	var root = document.documentElement;
	root.classList.toggle('kc-dark', !!dark);
	if (dark && background) {
		root.style.setProperty('--kc-bg', background);
	} else {
		root.style.removeProperty('--kc-bg');
	}
}

/**
 * Java(Eclipse)에서 호출하는 렌더링 진입점. 본문만 교체하므로 스크롤 위치가 유지된다.
 * @param {string} markdown 원본 Markdown 텍스트
 * @param {string} baseUri md 파일이 있는 폴더 URI (상대 경로 이미지 보정용, 없으면 빈 문자열)
 */
function renderMarkdown(markdown, baseUri) {
	var scrollX = window.pageXOffset;
	var scrollY = window.pageYOffset;
	currentBaseUri = baseUri || '';
	sourceLineCount = (markdown || '').split('\n').length;
	var folds = detailsStates();
	var html = md.render(markdown || '');
	highlightCache = highlightUsed; // 이번에 쓴 강조 결과만 다음 렌더링까지 남긴다
	highlightUsed = new Map();
	patchContent(html, currentBaseUri !== renderedBaseUri);
	renderedBaseUri = currentBaseUri;
	invalidateLineAnchors();
	restoreDetails(folds);
	if (typeof renderMath === 'function') {
		renderMath(content); // KaTeX 가 이미 있으면 동기로 채워 스크롤 복원 전에 높이를 확정한다
	}
	window.scrollTo(scrollX, scrollY);
	scriptScrollY = window.pageYOffset;
	if (typeof updateToc === 'function') {
		updateToc();
	}
	if (typeof reapplySearch === 'function') {
		reapplySearch();
	}
	checkLinks();
	renderMermaidBlocks();
}

/**
 * 본문의 최상위 노드마다 마지막으로 렌더링한 모양 (문서 순서). 다시 렌더링할 때 모양이 그대로인 노드는 두고 바뀐
 * 노드만 바꾼다. 본문을 다른 방법으로 채웠으면(비교 화면) null 로 두어 다음에 전체를 새로 그린다.
 * @type {Array<{node: Node, key: string, base: number}>|null}
 */
var contentBlocks = null;
/** contentBlocks 를 그릴 때 쓴 폴더 URI. 달라지면 그림 주소가 모두 바뀌므로 전체를 새로 그린다 */
var renderedBaseUri = '';
/** 원본 줄 번호를 담는 속성 */
var LINE_ATTRIBUTES = ['data-line', 'data-task-line'];

/**
 * 노드와 그 안에서 원본 줄 번호 속성을 가진 요소마다 값을 바꾼다.
 * @param {Node} node 최상위 노드
 * @param {function(string): (string|null)} change 지금 값을 받아 새 값을 돌려주는 함수 (그대로 두려면 null)
 */
function changeLines(node, change) {
	if (node.nodeType !== Node.ELEMENT_NODE) {
		return;
	}
	var elements = Array.prototype.slice.call(node.querySelectorAll('[data-line], [data-task-line]'));
	elements.unshift(node);
	elements.forEach(function(element) {
		LINE_ATTRIBUTES.forEach(function(name) {
			var value = element.getAttribute(name);
			var changed = value === null ? null : change(value);
			if (changed !== null) {
				element.setAttribute(name, changed);
			}
		});
	});
}

/**
 * 새로 만든 최상위 노드의 모양을 줄 번호와 무관한 문자열로 만든다. 위쪽에 줄이 늘거나 줄어 번호만 밀린 노드를 같은
 * 것으로 알아보기 위해서다. 노드의 줄 번호 속성은 기준 줄과의 차이('r3')로 바뀐 채 남으므로, 본문에 넣으려면
 * restoreLines() 로 되돌려야 한다.
 * @param {Node} node 최상위 노드
 * @returns {{node: Node, key: string, base: number}} 노드, 모양, 기준 줄 (노드 안의 첫 줄 번호, 없으면 0)
 */
function describeBlock(node) {
	if (node.nodeType !== Node.ELEMENT_NODE) {
		return { node: node, key: '#' + node.nodeType + ':' + node.nodeValue, base: 0 };
	}
	var base = -1;
	changeLines(node, function(value) {
		var line = Number(value);
		if (!(line >= 0)) {
			return null; // 줄을 모르는 체크박스(-1)는 그대로 둔다
		}
		if (base < 0) {
			base = line;
		}
		return 'r' + (line - base);
	});
	return { node: node, key: node.outerHTML, base: Math.max(base, 0) };
}

/**
 * describeBlock() 이 바꿔 둔 줄 번호 속성을 원본 줄 번호로 되돌린다.
 * @param {{node: Node, key: string, base: number}} block 새로 만든 노드
 */
function restoreLines(block) {
	changeLines(block.node, function(value) {
		return value.charAt(0) === 'r' ? String(Number(value.substring(1)) + block.base) : null;
	});
}

/**
 * 본문에 그대로 두는 노드의 줄 번호를 새 위치에 맞춘다.
 * @param {{node: Node, key: string, base: number}} kept 본문에 있는 노드
 * @param {{node: Node, key: string, base: number}} fresh 같은 모양으로 새로 렌더링한 노드
 * @returns {{node: Node, key: string, base: number}} 새 기준 줄을 가진 본문의 노드
 */
function keepBlock(kept, fresh) {
	var delta = fresh.base - kept.base;
	if (delta) {
		changeLines(kept.node, function(value) {
			return Number(value) >= 0 ? String(Number(value) + delta) : null;
		});
	}
	return { node: kept.node, key: fresh.key, base: fresh.base };
}

/**
 * 새 노드를 본문에 넣을 수 있게 다듬는다 (줄 번호 복원, 코드 안 주소 링크, 그림 경로 보정).
 * @param {Array<{node: Node, key: string, base: number}>} blocks 새로 만든 노드
 * @returns {DocumentFragment} 본문에 넣을 노드 묶음
 */
function prepareBlocks(blocks) {
	var fragment = document.createDocumentFragment();
	blocks.forEach(function(block) {
		restoreLines(block);
		fragment.appendChild(block.node);
	});
	linkCodeUrls(fragment);
	resolveImages(fragment, currentBaseUri);
	return fragment;
}

/**
 * 본문을 새 HTML 로 바꾼다. 앞뒤에서 모양이 그대로인 최상위 노드는 두고 가운데의 바뀐 노드만 바꾸므로, 큰 문서를
 * 고칠 때 전체 레이아웃을 다시 하지 않고 그림·다이어그램·접힌 상태도 유지된다.
 * @param {string} html 렌더링한 본문 HTML
 * @param {boolean} full 그대로인 노드도 모두 새로 그리려면 true
 */
function patchContent(html, full) {
	var template = document.createElement('template');
	template.innerHTML = html;
	var fresh = Array.prototype.map.call(template.content.childNodes, describeBlock);
	var old = contentBlocks;
	// 다른 코드가 최상위 노드를 넣거나 뺐으면 (검색이 글자 노드를 합친 경우 등) 무엇이 어디인지 알 수 없다
	var usable = !full && old && old.length === content.childNodes.length && old.every(function(block, i) {
		return block.node === content.childNodes[i];
	});
	if (!usable) {
		failedImages.clear();
		content.textContent = '';
		content.appendChild(prepareBlocks(fresh));
		contentBlocks = fresh;
		return;
	}
	retryFailedImages();
	var head = 0;
	var limit = Math.min(old.length, fresh.length);
	while (head < limit && old[head].key === fresh[head].key) {
		head++;
	}
	var tail = 0;
	while (tail < limit - head && old[old.length - 1 - tail].key === fresh[fresh.length - 1 - tail].key) {
		tail++;
	}
	var i;
	for (i = 0; i < head; i++) {
		fresh[i] = keepBlock(old[i], fresh[i]);
	}
	for (i = 1; i <= tail; i++) {
		fresh[fresh.length - i] = keepBlock(old[old.length - i], fresh[fresh.length - i]);
	}
	for (i = head; i < old.length - tail; i++) {
		content.removeChild(old[i].node);
	}
	var changed = fresh.slice(head, fresh.length - tail);
	if (changed.length) {
		content.insertBefore(prepareBlocks(changed), tail ? fresh[fresh.length - tail].node : null);
	}
	contentBlocks = fresh;
}

/**
 * 사용자가 직접 펼치거나 접은 details 를 기억한다.
 * @returns {Array<{title: string, open: boolean|null}>} 문서 순서의 details 마다 제목과 바꾼 상태 (바꾸지 않았으면 null)
 */
function detailsStates() {
	return Array.prototype.map.call(content.querySelectorAll('details'), function(details) {
		return { title: detailsTitle(details), open: details.open === details.kcOpen ? null : details.open };
	});
}

/**
 * 다시 렌더링한 본문에 사용자가 바꾼 상태를 되돌린다. 개수나 제목이 다르면 다른 details 로 보고 문서에 적힌 대로 둔다.
 * @param {Array<{title: string, open: boolean|null}>} states 렌더링 전의 상태
 */
function restoreDetails(states) {
	var all = content.querySelectorAll('details');
	for (var i = 0; i < all.length; i++) {
		if (all[i].kcOpen === undefined) {
			all[i].kcOpen = all[i].open; // 문서에 적힌 상태 (그대로 둔 노드는 처음 그릴 때의 값을 지킨다)
		}
		if (all.length === states.length && states[i].open !== null && states[i].title === detailsTitle(all[i])) {
			all[i].open = states[i].open;
		}
	}
}

/**
 * @param {HTMLElement} details details 요소
 * @returns {string} 제목 (summary 의 글자)
 */
function detailsTitle(details) {
	var summary = details.querySelector(':scope > summary');
	return summary ? summary.textContent.trim() : '';
}

/**
 * 접힌 details 안에 있으면 모두 펼친다.
 * @param {Element} element 보여 줄 요소
 */
function openDetails(element) {
	for (var node = closedDetails(element); node; node = closedDetails(node)) {
		node.open = true;
		invalidateLineAnchors();
	}
}

/**
 * @param {Element} element 요소
 * @returns {Element|null} 이 요소를 가리고 있는 접힌 details. 보이면 null (summary 는 접혀도 보인다)
 */
function closedDetails(element) {
	for (var node = element; node && node !== content; node = node.parentElement) {
		var parent = node.parentElement;
		if (parent && parent.tagName === 'DETAILS' && !parent.open && node !== parent.querySelector(':scope > summary')) {
			return parent;
		}
	}
	return null;
}

/** mermaid 렌더링 결과(SVG) 캐시. 키는 테마 + 원문이며 같은 원문은 다시 그리지 않는다. */
var mermaidCache = {};
/** 캐시에 저장된 항목 수 (한도를 넘으면 캐시를 비운다) */
var mermaidCacheSize = 0;
/** 블록 순서별 직전 SVG. 재렌더 중 높이가 줄어 스크롤이 튀는 것을 막는 임시 표시용 */
var mermaidLastSvg = [];
/** 렌더링 세대 번호. 더 새로운 렌더링이 시작되면 이전 비동기 작업은 결과를 버린다. */
var mermaidSeq = 0;
/** mermaid 렌더링 요소 ID 생성용 카운터 */
var mermaidId = 0;
/** mermaid 에 마지막으로 초기화한 테마와 글자 방식 (없으면 빈 문자열) */
var mermaidTheme = '';
/** 그리기 작업을 한 번에 하나씩 실행하는 대기열. 테마가 다른 그리기(HTML 내보내기)가 끼어들어도 섞이지 않게 한다. */
var mermaidQueue = Promise.resolve();
/** 캐시 최대 항목 수 */
var MERMAID_CACHE_LIMIT = 100;
/** mermaid.min.js 로딩 Promise. 크기가 커서(약 2.7MB) mermaid 블록이 처음 나올 때만 불러온다. */
var mermaidLoading = null;

/**
 * mermaid.min.js 를 한 번만 동적으로 불러온다. 실패하면 다음 호출에서 다시 시도한다.
 * @returns {Promise<void>} 로딩이 끝나면 이행되는 Promise
 */
function loadMermaid() {
	if (window.mermaid) {
		return Promise.resolve();
	}
	if (!mermaidLoading) {
		mermaidLoading = new Promise(function(resolve, reject) {
			var script = document.createElement('script');
			script.src = 'js/mermaid.min.js';
			script.onload = function() {
				if (window.mermaid) {
					resolve();
				} else {
					mermaidLoading = null;
					reject(new Error('mermaid is not defined after loading js/mermaid.min.js'));
				}
			};
			script.onerror = function() {
				mermaidLoading = null;
				script.remove();
				reject(new Error('Failed to load js/mermaid.min.js'));
			};
			document.head.appendChild(script);
		});
	}
	return mermaidLoading;
}

/**
 * 본문 배경이 어두운지 판단한다. mermaid 테마(dark/default) 선택에 사용한다.
 * @returns {boolean} 어두운 배경이면 true
 */
function isDarkBackground() {
	var m = /rgba?\((\d+),\s*(\d+),\s*(\d+)/.exec(getComputedStyle(document.body).backgroundColor);
	return !!m && (0.299 * m[1] + 0.587 * m[2] + 0.114 * m[3]) < 128;
}

/**
 * mermaid 원문 하나를 SVG 로 그린다. 같은 테마·원문은 캐시를 쓴다. mermaid.min.js 를 먼저 불러와 두어야 한다.
 * @param {string} theme mermaid 테마 (dark 또는 default)
 * @param {string} source mermaid 원문
 * @param {boolean=} plain 글자를 HTML(foreignObject) 대신 SVG 요소로 그리면 true. PNG 로 바꿀 때 쓴다
 * @returns {Promise<string>} SVG 문자열. 문법 오류면 거부된다
 */
function drawMermaid(theme, source, plain) {
	var config = plain ? theme + ' plain' : theme;
	var key = config + '\n' + source;
	var job = mermaidQueue.then(async function() {
		if (mermaidCache[key] !== undefined) {
			return mermaidCache[key];
		}
		if (config !== mermaidTheme) {
			mermaid.initialize({ startOnLoad: false, securityLevel: 'strict', suppressErrorRendering: true, theme: theme,
				htmlLabels: !plain, flowchart: { htmlLabels: !plain } });
			mermaidTheme = config;
		}
		var id = 'kc-mermaid-' + (++mermaidId);
		var svg;
		try {
			svg = (await mermaid.render(id, source)).svg;
		} catch (err) {
			var leftover = document.getElementById('d' + id);
			if (leftover) {
				leftover.remove();
			}
			throw err;
		}
		if (mermaidCacheSize >= MERMAID_CACHE_LIMIT) {
			mermaidCache = {};
			mermaidCacheSize = 0;
		}
		mermaidCache[key] = svg;
		mermaidCacheSize++;
		return svg;
	});
	mermaidQueue = job.catch(function() {
		// 오류는 호출한 쪽이 처리한다. 다음 작업은 계속 실행한다
	});
	return job;
}

/**
 * 다이어그램 대신 보여 줄 오류 상자를 만든다.
 * @param {*} err 오류
 * @returns {string} 오류 HTML
 */
function mermaidErrorHtml(err) {
	return '<div class="kc-mermaid-error">' + escapeHtml((err && err.message) || err) + '</div>';
}

/**
 * 본문의 mermaid 코드 블록을 SVG 다이어그램으로 바꾼다.
 * 캐시된 블록은 즉시(동기) 채우고, 나머지는 비동기로 그린다. 문법 오류는 해당 블록에만 표시한다.
 * @returns {Promise<void>} 모든 블록 처리가 끝나면 이행되는 Promise
 */
async function renderMermaidBlocks() {
	var seq = ++mermaidSeq;
	var blocks = content.querySelectorAll('pre.kc-mermaid');
	if (!blocks.length) {
		mermaidLastSvg = [];
		return;
	}
	if (!window.mermaid) {
		try {
			await loadMermaid();
		} catch (err) {
			if (seq === mermaidSeq) {
				var message = mermaidErrorHtml(err);
				for (var k = 0; k < blocks.length; k++) {
					blocks[k].innerHTML = message;
				}
				invalidateLineAnchors();
			}
			return;
		}
		if (seq !== mermaidSeq) {
			return;
		}
	}
	var theme = isDarkBackground() ? 'dark' : 'default';
	mermaidLastSvg.length = blocks.length;

	var pending = [];
	for (var i = 0; i < blocks.length; i++) {
		var cached = mermaidCache[theme + '\n' + blocks[i].getAttribute('data-source')];
		if (cached !== undefined) {
			if (blocks[i].kcSvg !== cached) { // 그대로 둔 블록에 이미 그려져 있으면 다시 넣지 않는다
				blocks[i].innerHTML = cached;
				blocks[i].kcSvg = cached;
			}
			mermaidLastSvg[i] = cached;
		} else {
			if (mermaidLastSvg[i] && blocks[i].kcSvg !== mermaidLastSvg[i]) {
				blocks[i].innerHTML = mermaidLastSvg[i];
				blocks[i].kcSvg = mermaidLastSvg[i];
			}
			pending.push(i);
		}
	}
	invalidateLineAnchors();

	for (var j = 0; j < pending.length; j++) {
		var index = pending[j];
		var block = blocks[index];
		var html;
		try {
			html = await drawMermaid(theme, block.getAttribute('data-source'));
			mermaidLastSvg[index] = html;
		} catch (err) {
			html = mermaidErrorHtml(err);
		}
		if (seq !== mermaidSeq) {
			return;
		}
		block.innerHTML = html;
		block.kcSvg = html;
		invalidateLineAnchors();
		keepAnchor();
	}
}

/**
 * 상대 경로 이미지를 md 파일 기준 절대 URI 로 보정한다.
 * @param {HTMLElement} root 렌더링 결과를 담은 요소
 * @param {string} baseUri md 파일이 있는 폴더 URI
 */
function resolveImages(root, baseUri) {
	if (!baseUri) {
		return;
	}
	var images = root.querySelectorAll('img');
	for (var i = 0; i < images.length; i++) {
		var src = images[i].getAttribute('src');
		if (src && !/^([a-z][a-z0-9+.\-]*:|\/\/|#)/i.test(src)) {
			images[i].setAttribute('src', new URL(src, baseUri).href);
		}
	}
}

/**
 * 코드 블록과 인라인 코드 안의 http(s) 주소를 링크로 바꾼다. 주소 범위는 본문 자동 링크와 같은 linkify 로 찾는다.
 * 글자는 그대로 두므로 복사 결과는 달라지지 않는다.
 * @param {HTMLElement} root 렌더링 결과를 담은 요소
 */
function linkCodeUrls(root) {
	var codes = root.querySelectorAll('code');
	for (var i = 0; i < codes.length; i++) {
		var text = codes[i].textContent;
		if (!/https?:\/\//i.test(text) || codes[i].closest('a')) {
			continue;
		}
		var matches = (md.linkify.match(text) || []).filter(function(match) {
			return /^https?:\/\//i.test(match.raw);
		});
		// 뒤에서부터 바꿔야 앞쪽 주소의 위치가 유지된다
		for (var j = matches.length - 1; j >= 0; j--) {
			var url = md.normalizeLink(matches[j].url);
			if (md.validateLink(url)) {
				wrapCodeLink(codes[i], matches[j].index, matches[j].lastIndex, url);
			}
		}
	}
}

/**
 * 코드 요소의 글자 범위를 링크로 감싼다. 문법 강조가 주소를 여러 요소로 나눈 경우(예: '//' 를 주석으로 봄)
 * 조각마다 같은 주소의 링크를 만든다.
 * @param {HTMLElement} code 코드 요소
 * @param {number} start 시작 위치 (textContent 기준)
 * @param {number} end 끝 위치 (포함하지 않음)
 * @param {string} url 링크 주소
 */
function wrapCodeLink(code, start, end, url) {
	var walker = document.createTreeWalker(code, NodeFilter.SHOW_TEXT, null);
	var parts = [];
	var offset = 0;
	while (offset < end && walker.nextNode()) {
		var node = walker.currentNode;
		var from = Math.max(start - offset, 0);
		var to = Math.min(end - offset, node.length);
		if (from < to) {
			parts.push({ node: node, from: from, to: to });
		}
		offset += node.length;
	}
	parts.forEach(function(part) {
		var target = part.from ? part.node.splitText(part.from) : part.node;
		if (part.to - part.from < target.length) {
			target.splitText(part.to - part.from);
		}
		var link = document.createElement('a');
		link.setAttribute('href', url);
		target.parentNode.insertBefore(link, target);
		link.appendChild(target);
	});
}

/**
 * 헤딩 텍스트를 GitHub 방식의 앵커 이름으로 바꾼다 (소문자, 문장부호 제거, 공백은 '-').
 * @param {string} text 헤딩 텍스트
 * @returns {string} 앵커 이름
 */
function slugify(text) {
	return text.trim().toLowerCase().replace(/[^\p{L}\p{N}\s_-]/gu, '').replace(/\s/g, '-');
}

/**
 * 헤딩마다 GitHub 방식의 앵커 이름을 정한다. 같은 이름이 반복되면 GitHub 처럼 -1, -2 ... 를 붙인다.
 * @param {HTMLElement} root 렌더링 결과를 담은 요소
 * @returns {Array<{element: HTMLElement, name: string}>} 문서 순서의 헤딩과 앵커 이름
 */
function headingAnchors(root) {
	var seen = {};
	return Array.prototype.map.call(root.querySelectorAll('h1, h2, h3, h4, h5, h6'), function(heading) {
		var slug = slugify(heading.textContent);
		var count = seen[slug] || 0;
		seen[slug] = count + 1;
		return { element: heading, name: count ? slug + '-' + count : slug };
	});
}

/**
 * lineAnchors() 의 마지막 결과와 그때의 문서 높이·본문 높이·창 폭. 스크롤할 때마다 모든 블록의 위치를 다시 재지
 * 않도록 보관하며, 셋 중 하나라도 달라지면 다시 잰다 (없으면 null)
 */
var lineAnchorCache = null;

/**
 * 보관한 블록 위치를 버린다. 본문의 내용이나 모양을 바꾼 곳에서 부른다 (높이가 그대로여도 블록 위치는 달라질 수 있다).
 */
function invalidateLineAnchors() {
	lineAnchorCache = null;
}

/** 불러오지 못한 본문의 그림. 그대로 두는 블록의 그림도 다시 렌더링할 때 한 번씩 다시 불러 본다 */
var failedImages = new Set();

/**
 * 그림을 불러왔는지 기억한다. (load·error 는 버블링하지 않아 캡처로 받는다)
 * @param {Event} event 본문 안에서 난 load 또는 error 이벤트
 */
function onImageLoaded(event) {
	if (event.target && event.target.tagName === 'IMG') {
		if (event.type === 'error') {
			failedImages.add(event.target);
		} else {
			failedImages.delete(event.target);
		}
	}
}
content.addEventListener('load', onImageLoaded, true);
content.addEventListener('error', onImageLoaded, true);

/**
 * 불러오지 못한 그림을 다시 불러 본다. 그사이 파일이 생겼으면 그림이 나타난다. 본문에서 빠진 그림은 잊는다.
 */
function retryFailedImages() {
	var images = Array.from(failedImages);
	failedImages.clear();
	images.forEach(function(image) {
		if (content.contains(image) && image.hasAttribute('src')) {
			// WebKit 은 같은 값을 다시 넣기만 해서는 다시 불러오지 않으므로 지웠다가 넣는다
			var src = image.getAttribute('src');
			image.removeAttribute('src');
			image.setAttribute('src', src);
		}
	});
}

// 사용자가 details 를 여닫거나 그림이 늦게 뜨면 블록 위치가 달라진다 (둘 다 버블링하지 않아 캡처로 받는다)
['toggle', 'load', 'error'].forEach(function(type) {
	content.addEventListener(type, invalidateLineAnchors, true);
});
window.addEventListener('resize', invalidateLineAnchors);

/**
 * data-line 이 붙은 블록의 (원본 줄, 문서 기준 y) 목록을 만든다. 결과는 본문이 바뀔 때까지 보관한다. 줄과 y 가 모두 증가하는 항목만 남기고,
 * 맨 앞(0줄, y 0)과 맨 끝(마지막 줄, 문서 높이)을 넣어 보간 구간을 닫는다.
 * @returns {Array<{line: number, top: number}>} 줄 순서의 위치 목록
 */
function lineAnchors() {
	// 옛 엔진에서 배율을 바꾸면 잰 위치가 스크롤에 따라 달라질 수 있으므로 그때는 매번 다시 잰다
	var cacheable = typeof zoomRectFactor !== 'function' || zoomRectFactor() === 1;
	var height = document.documentElement.scrollHeight;
	var contentHeight = content.offsetHeight;
	var width = window.innerWidth;
	var cache = lineAnchorCache;
	if (cacheable && cache && cache.height === height && cache.contentHeight === contentHeight && cache.width === width) {
		return cache.anchors;
	}
	var anchors = [{ line: 0, top: 0 }];
	var elements = content.querySelectorAll('[data-line]');
	var toTop = viewportTop();
	for (var i = 0; i < elements.length; i++) {
		var element = elements[i];
		if (!element.getClientRects().length || closedDetails(element)) {
			continue; // 숨겨진 블록 (접힌 코드, 접힌 details 등)
		}
		var line = Number(element.getAttribute('data-line'));
		var top = toTop(element) + window.pageYOffset;
		var last = anchors[anchors.length - 1];
		if (line > last.line && top >= last.top) {
			anchors.push({ line: line, top: top });
		}
	}
	var end = Math.max(sourceLineCount, anchors[anchors.length - 1].line + 1);
	anchors.push({ line: end, top: Math.max(height, anchors[anchors.length - 1].top) });
	lineAnchorCache = cacheable ? { anchors: anchors, height: height, contentHeight: contentHeight, width: width } : null;
	return anchors;
}

/**
 * 원본 줄 번호 위치로 스크롤한다. 블록 사이는 줄 비율로 보간하므로 소수 줄도 받는다.
 * 헤딩 줄을 주면 헤딩이 화면 맨 위에 온다.
 * @param {number} line 원본 줄 번호 (0 부터, 소수 허용)
 */
function scrollToLine(line) {
	var anchors = lineAnchors();
	var i = 0;
	while (i < anchors.length - 2 && anchors[i + 1].line <= line) {
		i++;
	}
	var a = anchors[i];
	var b = anchors[i + 1];
	var ratio = Math.min(Math.max((line - a.line) / (b.line - a.line), 0), 1);
	window.scrollTo(window.pageXOffset, a.top + (b.top - a.top) * ratio);
	scriptScrollY = window.pageYOffset;
}

/** 스크립트가 마지막으로 맞춘 스크롤 위치. 이 위치로의 스크롤은 사용자가 한 것이 아니므로 알리지 않는다 */
var scriptScrollY = 0;
/** 스크롤 위치를 다음 프레임에 알리도록 예약했는지 여부 */
var scrollReportPending = false;

/**
 * 사용자가 스크롤하면 맨 위에 보이는 원본 줄을 Java 의 kcScrolled() 에 알린다. (Split 탭에서 Source 가 따라온다)
 */
function onScroll() {
	if (scrollReportPending || typeof window.kcScrolled !== 'function' || Math.abs(window.pageYOffset - scriptScrollY) <= 1) {
		return;
	}
	scrollReportPending = true;
	requestAnimationFrame(function() {
		scrollReportPending = false;
		scriptScrollY = -10; // 사용자가 스크롤했으므로 같은 자리로 돌아와도 알린다
		window.kcScrolled(getTopLine());
	});
}
window.addEventListener('scroll', onScroll);

/**
 * 화면 맨 위에 보이는 위치를 원본 줄 번호로 환산한다. scrollToLine 의 역함수다.
 * @returns {number} 원본 줄 번호 (0 부터, 소수 포함)
 */
function getTopLine() {
	var y = window.pageYOffset;
	var anchors = lineAnchors();
	var i = 0;
	while (i < anchors.length - 2 && anchors[i + 1].top <= y) {
		i++;
	}
	var a = anchors[i];
	var b = anchors[i + 1];
	var ratio = b.top > a.top ? Math.min(Math.max((y - a.top) / (b.top - a.top), 0), 1) : 0;
	return a.line + (b.line - a.line) * ratio;
}

/** 마지막으로 이동한 앵커 요소와 그때의 스크롤 위치. 사용자가 스크롤하면 버린다 (없으면 null) */
var heldAnchor = null;

/**
 * URL 인코딩된 앵커 이름을 푼다.
 * @param {string} fragment '#' 을 뺀 앵커 이름 (URL 인코딩 허용)
 * @returns {string} 푼 이름 (잘못된 표기면 그대로)
 */
function decodeFragment(fragment) {
	try {
		return decodeURIComponent(fragment);
	} catch (err) {
		return fragment;
	}
}

/**
 * 본문에서 앵커로 가리킬 수 있는 이름을 모은다. 요소의 id 가 헤딩 텍스트의 slug 보다 우선한다.
 * @returns {Map<string, HTMLElement>} 이름 → 요소
 */
function anchorTargets() {
	var targets = new Map();
	headingAnchors(content).forEach(function(anchor) {
		if (!targets.has(anchor.name)) {
			targets.set(anchor.name, anchor.element);
		}
	});
	var named = content.querySelectorAll('[id]');
	for (var i = named.length - 1; i >= 0; i--) {
		if (!named[i].closest('svg')) {
			targets.set(named[i].id, named[i]);
		}
	}
	return targets;
}

/**
 * 문서 안의 앵커(#이름)로 스크롤한다. 그런 이름이 없으면 #L10 처럼 줄을 가리키는지 본다.
 * @param {string} fragment '#' 을 뺀 앵커 이름 (URL 인코딩 허용)
 */
function scrollToAnchor(fragment) {
	var name = decodeFragment(fragment);
	var targets = anchorTargets();
	var target = targets.get(name) || targets.get(name.toLowerCase());
	var line = /^L?(\d+)(?:-L?\d+)?$/.exec(name);
	heldAnchor = null;
	if (target) {
		openDetails(target);
		target.scrollIntoView();
		heldAnchor = { element: target, y: window.pageYOffset };
	} else if (!name || name.toLowerCase() === 'top') {
		window.scrollTo(0, 0);
	} else if (line) {
		scrollToLine(Math.max(Number(line[1]) - 1, 0));
	}
}

/**
 * 앵커로 이동한 뒤 위쪽의 다이어그램이나 이미지가 늦게 그려져 밀렸으면 다시 맞춘다. 사용자가 그사이 스크롤했으면 두고 본다.
 */
function keepAnchor() {
	if (!heldAnchor) {
		return;
	}
	if (!content.contains(heldAnchor.element) || Math.abs(window.pageYOffset - heldAnchor.y) > 1) {
		heldAnchor = null;
		return;
	}
	heldAnchor.element.scrollIntoView();
	heldAnchor.y = window.pageYOffset;
}

content.addEventListener('load', keepAnchor, true);

/** 마지막 확인에서 깨진 것으로 나온 링크 (href → 이유). 다시 렌더링해도 새 결과가 올 때까지 그대로 표시한다 */
var brokenLinks = new Map();

/**
 * 본문 링크가 깨졌는지 확인한다. 문서 안 링크는 바로 확인하고, 파일 링크는 Java 의 kcCheckLinks() 에 맡긴다.
 */
function checkLinks() {
	markBrokenLinks();
	var files = new Set();
	content.querySelectorAll('a[href]').forEach(function(link) {
		var href = link.getAttribute('href');
		if (href && !/^(#|\/|[a-z][a-z0-9+.\-]*:)/i.test(href)) {
			files.add(href);
		}
	});
	if (files.size && currentBaseUri && typeof window.kcCheckLinks === 'function') {
		window.kcCheckLinks(currentBaseUri, Array.from(files));
	}
}

/**
 * Java 가 확인한 결과를 받아 표시한다. 그사이 다른 문서로 바뀌었으면 버린다.
 * @param {string} baseUri 확인한 문서의 폴더 URI
 * @param {Array<string>} hrefs 확인한 링크 주소
 * @param {Array<string>} reasons 링크마다 깨진 이유 (멀쩡하면 빈 문자열)
 */
function showBrokenLinks(baseUri, hrefs, reasons) {
	if (baseUri !== currentBaseUri) {
		return;
	}
	brokenLinks = new Map();
	hrefs.forEach(function(href, i) {
		if (reasons[i]) {
			brokenLinks.set(href, reasons[i]);
		}
	});
	markBrokenLinks();
}

/**
 * 깨진 링크에 표시를 하고 이유를 툴팁으로 단다. 되살아난 링크는 원래대로 돌린다.
 */
function markBrokenLinks() {
	var targets = null;
	content.querySelectorAll('a[href]').forEach(function(link) {
		var href = link.getAttribute('href');
		var reason = brokenLinks.get(href);
		if (href.length > 1 && href.charAt(0) === '#') {
			targets = targets || anchorTargets();
			var name = decodeFragment(href.substring(1));
			var found = targets.has(name) || targets.has(name.toLowerCase()) || /^(top|L?\d+(-L?\d+)?)$/i.test(name);
			reason = found ? '' : 'Heading not found: #' + name;
		}
		if (reason) {
			if (!link.classList.contains('kc-broken')) {
				link.kcTitle = link.title;
			}
			link.classList.add('kc-broken');
			link.title = reason;
		} else if (link.classList.contains('kc-broken')) {
			link.classList.remove('kc-broken');
			link.title = link.kcTitle || '';
		}
	});
}

/**
 * 본문 링크 클릭을 처리한다. 문서 안 앵커는 스크롤하고, 그 밖의 링크는 절대 URI 로 바꿔
 * Java 의 kcOpenLink() 에 넘긴다 (Eclipse 에디터 또는 시스템 브라우저로 열림).
 * @param {MouseEvent} event 클릭 이벤트
 */
function onLinkClick(event) {
	var link = event.target.closest ? event.target.closest('a[href]') : null;
	if (!link || !content.contains(link)) {
		return;
	}
	var href = link.getAttribute('href');
	event.preventDefault();
	if (!href) {
		return;
	}
	if (href.charAt(0) === '#') {
		scrollToAnchor(href.substring(1));
		return;
	}
	var url;
	if (/^[a-z][a-z0-9+.\-]*:/i.test(href)) {
		url = href;
	} else if (currentBaseUri) {
		url = new URL(href, currentBaseUri).href;
	} else {
		return;
	}
	if (typeof window.kcOpenLink === 'function') {
		window.kcOpenLink(url);
	}
}

content.addEventListener('click', onLinkClick);

/**
 * 작업 목록 체크박스 변경을 Java 의 kcToggleTask() 에 넘겨 Source 의 [ ]/[x] 를 바꾼다.
 * 문서가 바뀌면 Preview 가 다시 렌더링되므로, Java 가 처리하지 못하면 원래 상태로 되돌린다.
 * @param {Event} event change 이벤트
 */
function onTaskChange(event) {
	var box = event.target;
	var line = box && box.getAttribute ? box.getAttribute('data-task-line') : null;
	if (line === null || Number(line) < 0) {
		return;
	}
	var handled = typeof window.kcToggleTask === 'function' && window.kcToggleTask(Number(line), box.checked) === true;
	if (!handled) {
		box.checked = !box.checked;
	}
}

content.addEventListener('change', onTaskChange);

/**
 * 텍스트를 클립보드로 복사한다.
 * @param {string} text 복사할 텍스트
 * @returns {boolean} 성공 여부
 */
function copyText(text) {
	var textarea = document.createElement('textarea');
	textarea.value = text;
	textarea.style.cssText = 'position:fixed;top:0;left:0;opacity:0';
	document.body.appendChild(textarea);
	textarea.select();
	var ok = false;
	try {
		ok = document.execCommand('copy');
	} catch (err) {
		console.error('Failed to copy text: ', err);
	}
	document.body.removeChild(textarea);
	return ok;
}

/**
 * 코드 블록 내용을 복사한다.
 * @param {HTMLElement} button copy 버튼
 */
function copyCode(button) {
	var code = button.closest('.code-container').querySelector('code');
	if (copyText(code.textContent)) {
		button.textContent = 'copied';
		setTimeout(function() { button.textContent = 'copy'; }, 600);
	}
}

/**
 * 코드 블록의 표시/숨김을 토글한다.
 * @param {HTMLElement} label 언어 라벨
 */
function toggleCode(label) {
	var code = label.closest('.code-container').querySelector('code');
	var hidden = code.style.display === 'none';
	code.style.display = hidden ? 'block' : 'none';
	invalidateLineAnchors();
	label.textContent = label.getAttribute('data-language') + (hidden ? ' ▲' : ' ▼');
}

/**
 * 인라인 코드를 복사하고 'copied' 오버레이를 잠깐 표시한다.
 * 코드 안의 링크를 클릭했으면 링크만 열리도록 복사하지 않는다.
 * @param {HTMLElement} element 인라인 코드 요소
 * @param {MouseEvent} event 클릭 이벤트
 */
function copyInlineCode(element, event) {
	if (event.target.closest('a[href]')) {
		return;
	}
	if (!copyText(element.textContent.trim())) {
		return;
	}
	var rect = element.getBoundingClientRect();
	var overlay = document.createElement('span');
	overlay.className = 'MarkDownViewer_copy-overlay';
	overlay.style.left = rect.left * zoomRectFactor() + 'px';
	overlay.style.top = (viewportTop()(element) - 20) + 'px';
	overlay.textContent = 'copied';
	document.body.appendChild(overlay);
	setTimeout(function() { document.body.removeChild(overlay); }, 600);
}

/**
 * 더블클릭한 곳의 원본 줄을 구한다. 여러 줄로 쓴 문단과 코드 블록은 블록의 시작부터 줄바꿈을 센다.
 * @param {Node} node 더블클릭으로 고른 글자가 있는 노드
 * @param {number} offset 노드 안의 위치
 * @returns {number} 원본 줄 번호 (0 부터). 원본을 알 수 없으면 -1
 */
function sourceLineAt(node, offset) {
	var element = node.nodeType === Node.TEXT_NODE ? node.parentElement : node;
	var block = element && element.closest('[data-line]');
	if (!block || !content.contains(block)) {
		return -1;
	}
	var line = Number(block.getAttribute('data-line'));
	if (/^(TABLE|TR)$/.test(block.tagName)) {
		return line; // 표의 한 줄은 원본에서도 한 줄이다
	}
	var code = element.closest('.code-container code');
	var range = document.createRange();
	range.setStart(code || block, 0);
	range.setEnd(node, offset);
	// 펜스 코드의 내용은 여는 줄 다음부터다
	return line + (code ? 1 : 0) + range.toString().split('\n').length - 1;
}

/**
 * 본문을 더블클릭하면 Source 에서 그 줄을 연다. 링크·버튼·체크박스처럼 스스로 동작하는 것은 제외한다.
 * @param {MouseEvent} event 더블클릭 이벤트
 */
function onDoubleClick(event) {
	if (typeof window.kcEditSource !== 'function' || event.target.closest('a[href], button, input, summary, .code-header')) {
		return;
	}
	var selection = window.getSelection();
	var selected = selection.rangeCount && content.contains(selection.anchorNode);
	var line = selected ? sourceLineAt(selection.getRangeAt(0).startContainer, selection.getRangeAt(0).startOffset)
			: sourceLineAt(event.target, 0);
	if (line >= 0) {
		window.kcEditSource(line, selected ? String(selection).trim() : '');
	}
}
content.addEventListener('dblclick', onDoubleClick);

// 에디터의 Preview·Split 탭이나 Markdown Preview 뷰에서 F5 를 누르면 Eclipse 가 파일을 다시 읽는다. 처리했을 때만 브라우저의 페이지 새로 고침을 막는다
document.addEventListener('keydown', function(e) {
	if (e.key === 'F5' && !e.ctrlKey && !e.metaKey && !e.altKey && !e.shiftKey
			&& typeof kcRefresh === 'function' && kcRefresh()) {
		e.preventDefault();
	}
});

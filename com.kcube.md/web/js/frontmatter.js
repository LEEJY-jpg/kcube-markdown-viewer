/**
 * markdown-it 에 front matter 를 더하는 플러그인. 파일 맨 앞의 <code>---</code> 와 <code>---</code> (또는
 * <code>...</code>) 사이에 적은 YAML 항목을 GitHub 처럼 표로 보여 준다.
 * <p>
 * YAML 전체를 해석하지는 않는다. 간단한 값과 목록은 읽기 좋게 다듬고, 그 밖의 값은 원문 그대로 보여 준다.
 * front matter 로 보는 조건은 Java 의 FrontMatter 와 같아야 한다 (Outline·표 정렬·링크 확인이 같은 줄을 건너뛴다).
 * viewer.js 가 <code>md.use(kcFrontMatter)</code> 로 붙인다.
 */

/** 여는 줄 */
var KC_FRONT_OPEN = /^---[ \t]*$/;

/** 닫는 줄 */
var KC_FRONT_CLOSE = /^(?:---|\.\.\.)[ \t]*$/;

/** 비었거나 주석인 줄 */
var KC_FRONT_SKIP = /^(?:[ \t]*$|#)/;

/** 항목 줄. 그룹 1 은 이름, 2 는 같은 줄에 쓴 값 */
var KC_FRONT_KEY = /^([^ \t#\-|>\[\]{}!*&%@`:][^\n]*?):(?:[ \t]+([^\n]*))?$/;

/**
 * markdown-it 플러그인 진입점.
 * @param {Object} md markdown-it 인스턴스
 */
function kcFrontMatter(md) {
	md.block.ruler.before('table', 'kc_front_matter', kcFrontMatterRule);

	/**
	 * front matter 를 표로 렌더링한다. 항목으로 나눌 수 없으면 원문을 그대로 보여 준다.
	 * @param {Array} tokens 토큰 목록
	 * @param {number} idx 현재 토큰 인덱스
	 * @returns {string} 출력 HTML
	 */
	md.renderer.rules.kc_front_matter = function(tokens, idx) {
		var escape = md.utils.escapeHtml;
		var rows = kcFrontMatterRows(tokens[idx].content);
		if (!rows) {
			return '<pre class="kc-front-matter" data-line="0">' + escape(tokens[idx].content) + '</pre>\n';
		}
		return '<table class="kc-front-matter" data-line="0"><tbody>\n' + rows.map(function(row) {
			return '<tr data-line="' + row.line + '"><th scope="row">' + escape(row.key) + '</th><td>' + escape(row.value)
				+ '</td></tr>\n';
		}).join('') + '</tbody></table>\n';
	};
}

/**
 * 블록 규칙: 문서 첫 줄에서 시작하는 front matter 를 토큰 하나로 만든다.
 * @param {Object} state markdown-it 블록 상태
 * @param {number} startLine 시작 줄
 * @param {number} endLine 끝 줄
 * @param {boolean} silent 토큰을 만들지 않고 확인만 하면 true
 * @returns {boolean} front matter 면 true
 */
function kcFrontMatterRule(state, startLine, endLine, silent) {
	if (startLine !== 0 || state.level !== 0 || state.src.charCodeAt(0) !== 0x2D) {
		return false;
	}
	var lines = state.src.split('\n');
	var close = kcFrontMatterClose(lines);
	if (close < 0) {
		return false;
	}
	if (!silent) {
		var token = state.push('kc_front_matter', 'table', 0);
		token.block = true;
		token.map = [0, close + 1];
		token.content = lines.slice(1, close).join('\n');
		state.line = close + 1;
	}
	return true;
}

/**
 * front matter 가 끝나는 줄을 찾는다. 첫 내용이 "이름: 값" 이 아니면 구분선으로 시작한 본문으로 본다.
 * @param {Array<string>} lines 문서의 줄 목록
 * @returns {number} 닫는 줄 번호 (0 부터). front matter 가 아니면 -1
 */
function kcFrontMatterClose(lines) {
	if (!KC_FRONT_OPEN.test(lines[0])) {
		return -1;
	}
	var found = false;
	for (var i = 1; i < lines.length; i++) {
		if (KC_FRONT_CLOSE.test(lines[i])) {
			return found ? i : -1;
		}
		if (!found && !KC_FRONT_SKIP.test(lines[i])) {
			if (!KC_FRONT_KEY.test(lines[i])) {
				return -1;
			}
			found = true;
		}
	}
	return -1;
}

/**
 * front matter 를 최상위 항목으로 나눈다.
 * @param {string} text 여는 줄과 닫는 줄을 뺀 YAML 원문
 * @returns {?Array<{key: string, value: string, line: number}>} 항목 목록 (line 은 문서의 줄 번호). 나눌 수 없으면 null
 */
function kcFrontMatterRows(text) {
	var lines = text.split('\n');
	var rows = [];
	for (var i = 0; i < lines.length;) {
		if (KC_FRONT_SKIP.test(lines[i])) {
			i++;
			continue;
		}
		var match = KC_FRONT_KEY.exec(lines[i]);
		if (!match) {
			return null;
		}
		var from = i++;
		// 들여쓴 줄과, 이름과 같은 칸에서 시작하는 목록은 앞 항목의 값이다
		while (i < lines.length && /^(?:[ \t]|-(?:[ \t]|$)|$)/.test(lines[i])) {
			i++;
		}
		rows.push({ key: kcYamlScalar(match[1].trim()), value: kcYamlText(match[2] || '', lines.slice(from + 1, i)), line: from + 1 });
	}
	return rows;
}

/**
 * 항목의 값을 보여 줄 글자로 바꾼다.
 * @param {string} inline 이름과 같은 줄에 쓴 값
 * @param {Array<string>} block 다음 줄부터 이어진 값
 * @returns {string} 보여 줄 글자
 */
function kcYamlText(inline, block) {
	inline = inline.trim();
	if (/^#/.test(inline)) {
		inline = '';
	}
	while (block.length && !block[block.length - 1].trim()) {
		block = block.slice(0, -1);
	}
	var style = /^([|>])[-+0-9]*(?:[ \t]+#.*)?$/.exec(inline);
	if (style) {
		var body = kcDedent(block).join('\n');
		return style[1] === '|' ? body : body.replace(/([^\n])\n(?=[^\s])/g, '$1 ').replace(/\n\n/g, '\n');
	}
	block = block.filter(function(line) { return !/^[ \t]*#/.test(line); });
	if (!block.length) {
		return kcYamlScalar(inline);
	}
	if (inline) {
		return kcYamlScalar(inline + ' ' + block.map(function(line) { return line.trim(); }).join(' '));
	}
	var lines = kcDedent(block);
	var items = lines.map(function(line) {
		var item = /^-[ \t]+(.*)$/.exec(line);
		// "- 이름: 값" 처럼 항목을 품은 목록은 원문 그대로 보여 준다
		return item && !/^[^"'\[{][^:]*:(?:[ \t]|$)/.test(item[1]) ? kcYamlScalar(item[1].trim()) : null;
	});
	return items.indexOf(null) < 0 ? items.join(', ') : lines.join('\n');
}

/**
 * 한 줄로 쓴 YAML 값을 보여 줄 글자로 바꾼다. 따옴표와 주석을 빼고, 간단한 목록은 쉼표로 잇는다.
 * @param {string} text YAML 값
 * @returns {string} 보여 줄 글자
 */
function kcYamlScalar(text) {
	var match = /^"((?:[^"\\]|\\.)*)"[ \t]*(?:#.*)?$/.exec(text);
	if (match) {
		return match[1].replace(/\\(.)/g, function(all, c) {
			return c === 'n' ? '\n' : c === 't' ? '\t' : c === '"' || c === '\\' || c === '/' ? c : all;
		});
	}
	match = /^'((?:[^']|'')*)'[ \t]*(?:#.*)?$/.exec(text);
	if (match) {
		return match[1].replace(/''/g, "'");
	}
	text = text.replace(/([^ \t])[ \t]+#.*$/, '$1');
	match = /^\[([^\[\]{}]*)\]$/.exec(text);
	if (match) {
		var items = match[1].match(/"(?:[^"\\]|\\.)*"|'(?:[^']|'')*'|[^,"'\s][^,]*/g) || [];
		return items.map(function(item) { return kcYamlScalar(item.trim()); }).join(', ');
	}
	return text === '~' || text === 'null' ? '' : text;
}

/**
 * 줄마다 똑같이 들여쓴 만큼 공백을 뺀다.
 * @param {Array<string>} lines 줄 목록
 * @returns {Array<string>} 들여쓰기를 뺀 줄 목록
 */
function kcDedent(lines) {
	var indent = Math.min.apply(null, lines.filter(function(line) { return line.trim(); }).map(function(line) {
		return /^[ \t]*/.exec(line)[0].length;
	}));
	return lines.map(function(line) { return line.slice(indent); });
}

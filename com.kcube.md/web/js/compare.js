/**
 * 렌더링 결과끼리의 비교. 두 원문을 각각 렌더링해 블록 단위로 맞춰 보고, 목록·표·인용은 항목과 행까지 내려간다.
 * 바뀐 블록은 옛것과 새것을 이어 보여 주며 달라진 낱말을 표시한다.
 */

/** 안쪽 항목끼리 다시 맞춰 보는 태그 */
var DIFF_CONTAINERS = /^(UL|OL|TABLE|TBODY|THEAD|BLOCKQUOTE|DETAILS)$/;
/** 낱말이 이 비율 이상 같으면 같은 블록을 고친 것으로 본다 */
var DIFF_SIMILAR = 0.3;
/** 최장 공통 부분열을 구하는 표의 크기 한도 */
var DIFF_LIMIT = 4000000;

/** 변경 위치 이동 막대 */
var diffBar = null;
/** 지금 가리키는 변경 (없으면 -1) */
var diffIndex = -1;

/**
 * @param {Array<string>} a 옛 목록
 * @param {Array<string>} b 새 목록
 * @returns {Array<Array<number>>} 같은 것끼리의 [a 위치, b 위치] 목록. 너무 크면 앞뒤의 같은 부분만 맞춘다
 */
function diffMatches(a, b) {
	var head = 0;
	while (head < a.length && head < b.length && a[head] === b[head]) {
		head++;
	}
	var tail = 0;
	while (tail < a.length - head && tail < b.length - head && a[a.length - 1 - tail] === b[b.length - 1 - tail]) {
		tail++;
	}
	var matches = [];
	for (var h = 0; h < head; h++) {
		matches.push([h, h]);
	}
	var n = a.length - head - tail;
	var m = b.length - head - tail;
	if (n && m && n * m <= DIFF_LIMIT) {
		var width = m + 1;
		var length = new Int32Array((n + 1) * width);
		for (var i = n - 1; i >= 0; i--) {
			for (var j = m - 1; j >= 0; j--) {
				length[i * width + j] = a[head + i] === b[head + j] ? length[(i + 1) * width + j + 1] + 1
						: Math.max(length[(i + 1) * width + j], length[i * width + j + 1]);
			}
		}
		for (var x = 0, y = 0; x < n && y < m;) {
			if (a[head + x] === b[head + y]) {
				matches.push([head + x++, head + y++]);
			} else if (length[(x + 1) * width + y] >= length[x * width + y + 1]) {
				x++;
			} else {
				y++;
			}
		}
	}
	for (var t = tail; t > 0; t--) {
		matches.push([a.length - t, b.length - t]);
	}
	return matches;
}

/**
 * @param {Node} node 블록
 * @returns {string} 비교에 쓰는 값. 원본 줄 번호는 뺀다
 */
function diffKey(node) {
	if (node.nodeType !== Node.ELEMENT_NODE) {
		return node.textContent;
	}
	return node.outerHTML.replace(/ data-(task-)?line="-?\d+"/g, '');
}

/**
 * @param {Node} parent 블록을 담은 요소
 * @returns {Array<Node>} 공백만인 글자를 뺀 자식
 */
function diffChildNodes(parent) {
	return Array.prototype.filter.call(parent.childNodes, function(node) {
		return node.nodeType === Node.ELEMENT_NODE || node.nodeType === Node.TEXT_NODE && node.textContent.trim();
	});
}

/**
 * @param {Node} node 블록
 * @returns {Array<{node: Text, start: number, end: number, text: string}>} 비교할 낱말과 위치
 */
function diffWords(node) {
	var words = [];
	var walker = document.createTreeWalker(node, NodeFilter.SHOW_TEXT, null);
	var pattern = /[\p{L}\p{N}_]+|[^\s\p{L}\p{N}_]/gu;
	for (var text = node.nodeType === Node.TEXT_NODE ? node : walker.nextNode(); text; text = walker.nextNode()) {
		if (text.parentElement && text.parentElement.closest('.code-header, .kc-math, svg')) {
			continue;
		}
		var found;
		while ((found = pattern.exec(text.data))) {
			words.push({ node: text, start: found.index, end: pattern.lastIndex, text: found[0] });
		}
	}
	return words;
}

/**
 * @param {Node} before 옛 블록
 * @param {Node} after 새 블록
 * @returns {boolean} 같은 블록을 고친 것으로 볼 수 있으면 true
 */
function diffSimilar(before, after) {
	if (before.nodeName !== after.nodeName || before.nodeType !== Node.ELEMENT_NODE) {
		return false;
	}
	var a = diffWords(before).map(function(word) { return word.text; });
	var b = diffWords(after).map(function(word) { return word.text; });
	// 글이 없는 블록(다이어그램, 수식, 그림)은 태그가 같으면 고친 것이다
	if (!a.length && !b.length) {
		return true;
	}
	return diffMatches(a, b).length >= DIFF_SIMILAR * Math.max(a.length, b.length);
}

/**
 * 짝이 없는 낱말을 감싼다. 뒤에서부터 잘라야 앞의 위치가 유지된다.
 * @param {Array<{node: Text, start: number, end: number}>} words 낱말
 * @param {Object} same 짝이 있는 낱말의 위치
 * @param {string} tag ins 또는 del
 */
function diffWrap(words, same, tag) {
	var ranges = [];
	words.forEach(function(word, i) {
		if (same[i]) {
			return;
		}
		var last = ranges[ranges.length - 1];
		if (last && last.index === i - 1 && last.node === word.node) {
			last.end = word.end;
			last.index = i;
		} else {
			ranges.push({ node: word.node, start: word.start, end: word.end, index: i });
		}
	});
	for (var i = ranges.length - 1; i >= 0; i--) {
		var range = ranges[i];
		if (range.end < range.node.length) {
			range.node.splitText(range.end);
		}
		var target = range.start ? range.node.splitText(range.start) : range.node;
		var mark = target.ownerDocument.createElement(tag);
		mark.className = 'kc-diff-word';
		target.parentNode.insertBefore(mark, target);
		mark.appendChild(target);
	}
}

/**
 * @param {Node} node 블록
 * @param {string} kind add 또는 del
 * @returns {Element} 표시를 붙인 블록
 */
function diffMark(node, kind) {
	if (node.nodeType !== Node.ELEMENT_NODE) {
		var span = node.ownerDocument.createElement('span');
		span.appendChild(node);
		node = span;
	}
	node.classList.add('kc-diff', 'kc-diff-' + kind);
	if (kind === 'del') {
		// 옛 줄 번호는 스크롤 위치 계산을 흐트러뜨린다
		[node].concat(Array.prototype.slice.call(node.querySelectorAll('[data-line]'))).forEach(function(element) {
			element.removeAttribute('data-line');
		});
	}
	return node;
}

/**
 * 번호 목록은 옛 항목이 끼어도 번호가 밀리지 않게 항목마다 원래 번호를 적는다.
 * @param {Element} list 목록
 */
function diffNumber(list) {
	if (list.nodeName === 'OL') {
		var start = Number(list.getAttribute('start') || 1);
		Array.prototype.forEach.call(list.children, function(item, i) {
			item.kcNumber = start + i;
		});
	}
}

/**
 * 두 요소의 자식을 맞춰 보고 새 요소에 결과를 채운다.
 * @param {Element} before 옛 요소
 * @param {Element} after 새 요소 (결과가 여기에 남는다)
 */
function diffChildren(before, after) {
	diffNumber(before);
	diffNumber(after);
	var a = diffChildNodes(before);
	var b = diffChildNodes(after);
	var matches = diffMatches(a.map(diffKey), b.map(diffKey));
	matches.push([a.length, b.length]);
	var result = [];
	var x = 0;
	var y = 0;
	matches.forEach(function(match) {
		diffGap(a.slice(x, match[0]), b.slice(y, match[1]), result);
		if (match[1] < b.length) {
			result.push(b[match[1]]);
		}
		x = match[0] + 1;
		y = match[1] + 1;
	});
	after.textContent = '';
	result.forEach(function(node) {
		if (node.kcNumber !== undefined) {
			node.setAttribute('value', node.kcNumber);
		}
		after.appendChild(node);
	});
}

/**
 * 서로 다른 구간을 처리한다. 비슷한 블록끼리는 짝을 지어 옛것 바로 뒤에 새것을 둔다.
 * @param {Array<Node>} removed 옛 블록
 * @param {Array<Node>} added 새 블록
 * @param {Array<Node>} result 결과를 넣을 목록
 */
function diffGap(removed, added, result) {
	var pairs = [];
	var from = 0;
	added.forEach(function(node, j) {
		for (var i = from; i < removed.length; i++) {
			if (diffSimilar(removed[i], node)) {
				pairs[j] = i;
				from = i + 1;
				break;
			}
		}
	});
	var next = 0;
	added.forEach(function(node, j) {
		var until = removed.length;
		for (var k = j; k < added.length; k++) {
			if (pairs[k] !== undefined) {
				until = pairs[k];
				break;
			}
		}
		while (next < until) {
			result.push(diffMark(removed[next++], 'del'));
		}
		if (pairs[j] === undefined) {
			result.push(diffMark(node, 'add'));
		} else {
			diffPair(removed[next++], node, result);
		}
	});
	while (next < removed.length) {
		result.push(diffMark(removed[next++], 'del'));
	}
}

/**
 * @param {Element} before 옛 블록
 * @param {Element} after 고친 블록
 * @param {Array<Node>} result 결과를 넣을 목록
 */
function diffPair(before, after, result) {
	if (DIFF_CONTAINERS.test(after.nodeName)) {
		diffChildren(before, after);
		result.push(after);
		return;
	}
	var a = diffWords(before);
	var b = diffWords(after);
	var left = {};
	var right = {};
	diffMatches(a.map(function(w) { return w.text; }), b.map(function(w) { return w.text; })).forEach(function(match) {
		left[match[0]] = true;
		right[match[1]] = true;
	});
	diffWrap(a, left, 'del');
	diffWrap(b, right, 'ins');
	result.push(diffMark(before, 'del'), diffMark(after, 'add'));
}

/**
 * @param {string} markdown 원문
 * @returns {HTMLElement} 화면과 연결되지 않은 문서에 렌더링한 결과
 */
function diffRender(markdown) {
	var root = document.implementation.createHTMLDocument('').createElement('div');
	root.innerHTML = md.render(markdown || '');
	linkCodeUrls(root);
	return root;
}

/**
 * @returns {Array<Element>} 변경마다 첫 요소 (이어진 것은 하나로 센다)
 */
function diffChanges() {
	return Array.prototype.filter.call(content.querySelectorAll('.kc-diff'), function(element) {
		var previous = element.previousElementSibling;
		return !(previous && previous.classList.contains('kc-diff')) && !element.parentElement.closest('.kc-diff');
	});
}

/**
 * @param {number} direction 1 이면 다음, -1 이면 이전 변경으로 간다
 */
function goToChange(direction) {
	var changes = diffChanges();
	if (!changes.length) {
		return;
	}
	diffIndex = diffIndex < 0 && direction < 0 ? changes.length - 1
			: (diffIndex + direction + changes.length) % changes.length;
	openDetails(changes[diffIndex]);
	changes[diffIndex].scrollIntoView({ block: 'center' });
	showDiffBar();
}

/** 변경 수와 이동 버튼을 보인다. */
function showDiffBar() {
	if (!diffBar) {
		diffBar = document.createElement('div');
		diffBar.id = 'kc-diff-bar';
		diffBar.innerHTML = '<span></span><button type="button" title="Previous change">&#9650;</button>'
				+ '<button type="button" title="Next change">&#9660;</button>';
		diffBar.children[1].addEventListener('click', function() { goToChange(-1); });
		diffBar.children[2].addEventListener('click', function() { goToChange(1); });
		document.body.appendChild(diffBar);
	}
	var count = diffChanges().length;
	diffBar.firstChild.textContent = !count ? 'No changes'
			: (diffIndex < 0 ? '' : (diffIndex + 1) + ' / ') + count + (count === 1 ? ' change' : ' changes');
}

/**
 * Java(Eclipse)에서 호출하는 비교 진입점.
 * @param {string} before 옛 Markdown
 * @param {string} after 새 Markdown
 * @param {string} baseUri md 파일이 있는 폴더 URI (없으면 빈 문자열). 옛 문서의 그림도 지금 파일로 보인다
 */
function renderDiff(before, after, baseUri) {
	var scrollY = window.pageYOffset;
	currentBaseUri = baseUri || '';
	sourceLineCount = (after || '').split('\n').length;
	var result = diffRender(after);
	diffChildren(diffRender(before), result);
	content.innerHTML = result.innerHTML;
	contentBlocks = null; // 비교 화면 다음의 렌더링은 전체를 새로 그린다
	invalidateLineAnchors();
	content.querySelectorAll('input[type="checkbox"]').forEach(function(box) {
		box.setAttribute('disabled', '');
	});
	resolveImages(content, baseUri);
	renderMath(content);
	window.scrollTo(0, scrollY);
	updateToc();
	diffIndex = -1;
	showDiffBar();
	renderMermaidBlocks();
}

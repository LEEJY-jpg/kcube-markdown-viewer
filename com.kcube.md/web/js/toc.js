/**
 * Preview 목차 사이드바. 오른쪽 위 버튼으로 열고 닫으며, 항목을 누르면 그 헤딩으로 가고 보고 있는 헤딩을 표시한다.
 * 화면 요소는 본문(#content) 밖에 두므로 내보내기에 섞이지 않는다.
 */

/** 여닫는 버튼 */
var tocButton = null;
/** 사이드바 */
var tocPanel = null;
/** 사이드바가 열려 있는지 여부 */
var tocOpen = false;
/** 문서 순서의 헤딩 (목차 항목과 같은 순서) */
var tocHeadings = [];
/** 보고 있는 헤딩 표시를 다음 프레임에 갱신하도록 예약했는지 여부 */
var tocMarkPending = false;

/** 버튼과 사이드바를 만든다 */
function createToc() {
	tocButton = document.createElement('button');
	tocButton.type = 'button';
	tocButton.id = 'kc-toc-button';
	tocButton.title = 'Table of contents';
	tocButton.textContent = '\u2630';
	tocButton.addEventListener('click', function() {
		setToc(!tocOpen);
		if (typeof window.kcTocChanged === 'function') {
			window.kcTocChanged(tocOpen);
		}
	});
	tocPanel = document.createElement('nav');
	tocPanel.id = 'kc-toc';
	document.body.appendChild(tocPanel);
	document.body.appendChild(tocButton);
}

/** 본문의 헤딩으로 목차를 다시 만든다. 헤딩이 없으면 버튼과 사이드바를 감춘다. */
function updateToc() {
	tocHeadings = Array.prototype.slice.call(content.querySelectorAll('h1, h2, h3, h4, h5, h6'));
	tocPanel.textContent = '';
	tocHeadings.forEach(function(heading) {
		var item = document.createElement('a');
		item.textContent = heading.textContent.trim();
		item.title = item.textContent;
		item.className = 'kc-toc-' + heading.tagName.toLowerCase();
		item.addEventListener('click', function() {
			openDetails(heading);
			heading.scrollIntoView();
			markToc(heading);
		});
		tocPanel.appendChild(item);
	});
	showToc();
	markToc();
}

/** 열림 상태와 헤딩 유무에 맞춰 보이거나 감춘다. */
function showToc() {
	var any = tocHeadings.length > 0;
	tocButton.style.display = any ? 'block' : 'none';
	document.documentElement.classList.toggle('kc-toc-open', tocOpen && any);
	invalidateLineAnchors();
}

/**
 * 사이드바를 열거나 닫는다. 본문 폭이 바뀌어도 화면 맨 위에 보이던 원본 줄은 유지한다. (Java 에서도 호출)
 * @param {boolean} open 열면 true
 */
function setToc(open) {
	if (tocOpen === !!open) {
		return;
	}
	var line = getTopLine();
	tocOpen = !!open;
	showToc();
	scrollToLine(line);
	markToc();
}

/**
 * 화면에서 주어진 높이보다 위에 있는 마지막 헤딩을 찾는다. 헤딩은 문서 순서로 아래에 놓이므로 이진 탐색해, 헤딩이 많아도
 * 몇 개의 위치만 잰다. 접힌 details 안처럼 숨겨진 헤딩은 건너뛴다.
 * @param {number} limit 창 맨 위에서의 높이(px)
 * @returns {number} tocHeadings 의 인덱스 (없으면 -1)
 */
function lastHeadingAbove(limit) {
	var toTop = viewportTop();
	var found = -1;
	var low = 0;
	var high = tocHeadings.length - 1;
	while (low <= high) {
		var middle = (low + high) >> 1;
		var probe = middle;
		while (probe >= low && !tocHeadings[probe].getClientRects().length) {
			probe--;
		}
		if (probe < low) {
			low = middle + 1; // low ~ middle 이 모두 숨겨져 있다
		} else if (toTop(tocHeadings[probe]) <= limit) {
			found = probe;
			low = middle + 1;
		} else {
			high = probe - 1;
		}
	}
	return found;
}

/**
 * 보고 있는 헤딩(화면 위쪽을 지난 마지막 헤딩)을 표시한다.
 * @param {Element=} current 방금 고른 헤딩. 문서 끝이라 맨 위까지 올라가지 않아도 이것을 표시한다
 */
function markToc(current) {
	if (!tocOpen) {
		return;
	}
	var index = current ? tocHeadings.indexOf(current) : -1;
	if (index < 0) {
		index = lastHeadingAbove(40);
	}
	Array.prototype.forEach.call(tocPanel.children, function(item, i) {
		item.classList.toggle('kc-toc-current', i === index);
	});
	if (index >= 0) {
		// scrollIntoView 는 본문까지 스크롤할 수 있으므로 사이드바의 위치만 옮긴다
		var item = tocPanel.children[index];
		if (item.offsetTop < tocPanel.scrollTop || item.offsetTop + item.offsetHeight > tocPanel.scrollTop + tocPanel.clientHeight) {
			tocPanel.scrollTop = item.offsetTop - tocPanel.clientHeight / 2;
		}
	}
}

window.addEventListener('scroll', function() {
	if (tocMarkPending) {
		return;
	}
	tocMarkPending = true;
	requestAnimationFrame(function() {
		tocMarkPending = false;
		markToc();
	});
});

createToc();

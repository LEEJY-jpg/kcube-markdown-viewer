/**
 * Preview 확대/축소.
 * <p>
 * 본문(#content)에 CSS zoom 을 걸어 글자·이미지·수식·다이어그램을 함께 확대한다 (검색바는 그대로).
 * 사용자가 바꾼 배율은 Java 의 kcZoomChanged() 로 넘겨 저장하고 다른 Preview 와 공유한다.
 */

/** 최소 배율(%) */
var ZOOM_MIN = 50;
/** 최대 배율(%) */
var ZOOM_MAX = 300;
/** 한 단계의 배율 변화(%) */
var ZOOM_STEP = 10;
/** 휠 이동량이 이만큼 쌓이면 한 단계 바꾼다(px) */
var ZOOM_WHEEL_DELTA = 40;
/** 같은 키 입력이 키보드와 Eclipse 명령 양쪽에서 들어온 것으로 보는 시간(ms) */
var ZOOM_DUPLICATE_MS = 100;

/** 현재 배율(%) */
var zoomPercent = 100;
/** 아직 한 단계가 되지 못한 휠 이동량(px) */
var zoomWheelSum = 0;
/** 마지막 단계 변경의 출처('key' 또는 'command')와 시각 */
var zoomLastSource = '';
var zoomLastTime = 0;
/** 배율 표시를 숨기는 타이머 */
var zoomLabelTimer = 0;

/**
 * 옛 엔진은 getBoundingClientRect() 를 zoom 으로 나눈 값으로 돌려준다 (Chromium 128 이전, 옛 WebKit).
 * 크기를 아는 요소를 재어 이 엔진이 그런지 확인한다.
 */
var zoomRectsUnscaled = (function() {
	var probe = document.createElement('div');
	probe.style.cssText = 'position:absolute;visibility:hidden;width:10px;height:10px;zoom:2';
	document.body.appendChild(probe);
	var width = probe.getBoundingClientRect().width;
	document.body.removeChild(probe);
	return width < 15;
})();

/**
 * @returns {number} 본문 안의 getBoundingClientRect() 길이를 실제 화면 길이로 바꾸는 배수
 */
function zoomRectFactor() {
	return zoomRectsUnscaled ? zoomPercent / 100 : 1;
}

/**
 * 본문 안 요소의 화면 기준 실제 y 를 구하는 함수를 만든다.
 * 옛 엔진은 스크롤 값을 배율로 나누는지도 서로 달라, 본문 시작점과의 차이만 배율로 보정한다.
 * 본문 시작점은 zoom 이 걸리지 않은 body 로 잰다 (본문의 위쪽 여백은 body 와 겹쳐 둘의 위치가 같다).
 * @returns {function(Element): number} 요소를 받아 화면 기준 y(px) 를 돌려주는 함수
 */
function viewportTop() {
	var factor = zoomRectFactor();
	var start = document.body.getBoundingClientRect().top;
	var contentTop = content.getBoundingClientRect().top;
	return function(element) {
		return start + (element.getBoundingClientRect().top - contentTop) * factor;
	};
}

/**
 * 배율을 적용한다. 화면 맨 위에 보이던 원본 줄은 그대로 유지한다. (Java 에서도 호출)
 * @param {number} percent 배율(%)
 */
function setZoom(percent) {
	percent = Math.min(Math.max(Math.round(percent) || 100, ZOOM_MIN), ZOOM_MAX);
	if (percent === zoomPercent) {
		return;
	}
	var line = getTopLine();
	zoomPercent = percent;
	content.style.zoom = percent === 100 ? '' : String(percent / 100);
	content.style.setProperty('--kc-zoom', String(percent / 100)); // 다이어그램·이미지의 폭 제한 (viewer.css)
	invalidateLineAnchors();
	scrollToLine(line);
}

/**
 * 사용자가 고른 배율을 적용하고 화면에 표시한 뒤 Java 에 알린다.
 * @param {number} percent 배율(%)
 */
function changeZoom(percent) {
	var before = zoomPercent;
	setZoom(percent);
	showZoomLabel();
	if (zoomPercent !== before && typeof window.kcZoomChanged === 'function') {
		window.kcZoomChanged(zoomPercent);
	}
}

/**
 * 한 단계 확대/축소한다. Split 탭에서는 같은 키가 Eclipse 명령으로도 들어올 수 있어 겹친 쪽은 버린다.
 * @param {number} direction 1 이면 확대, -1 이면 축소
 * @param {string} source 'key' 또는 'command' (Java 의 명령 핸들러)
 */
function stepZoom(direction, source) {
	var now = Date.now();
	if (source !== zoomLastSource && now - zoomLastTime < ZOOM_DUPLICATE_MS) {
		return;
	}
	zoomLastSource = source;
	zoomLastTime = now;
	changeZoom(zoomPercent + direction * ZOOM_STEP);
}

/**
 * 현재 배율을 화면 오른쪽 아래에 잠깐 보여 준다.
 */
function showZoomLabel() {
	var label = document.getElementById('zoom-label');
	label.textContent = zoomPercent + '%';
	label.style.display = 'block';
	clearTimeout(zoomLabelTimer);
	zoomLabelTimer = setTimeout(function() { label.style.display = 'none'; }, 900);
}

document.addEventListener('keydown', function(e) {
	if (!(e.ctrlKey || e.metaKey) || e.altKey) {
		return;
	}
	if (e.key === '+' || e.key === '=') {
		stepZoom(1, 'key');
	} else if (e.key === '-' || e.key === '_') {
		stepZoom(-1, 'key');
	} else if (e.key === '0') {
		changeZoom(100);
	} else {
		return;
	}
	e.preventDefault(); // 브라우저 자체 확대/축소를 막는다
});

document.addEventListener('wheel', function(e) {
	if (!e.ctrlKey && !e.metaKey) {
		zoomWheelSum = 0;
		return;
	}
	e.preventDefault();
	var delta = e.deltaMode === 0 ? e.deltaY : e.deltaY * ZOOM_WHEEL_DELTA;
	if (delta * zoomWheelSum < 0) {
		zoomWheelSum = 0;
	}
	zoomWheelSum += delta;
	if (Math.abs(zoomWheelSum) >= ZOOM_WHEEL_DELTA) {
		var direction = zoomWheelSum > 0 ? -1 : 1;
		zoomWheelSum = 0;
		changeZoom(zoomPercent + direction * ZOOM_STEP);
	}
}, { passive: false });

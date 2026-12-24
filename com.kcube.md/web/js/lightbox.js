/**
 * 다이어그램·그림 크게 보기. 마우스를 올리면 나타나는 버튼으로 열고, 휠로 확대하고 끌어서 옮기며, 파일로 저장한다.
 * 화면 요소는 본문(#content) 밖에 두므로 다시 렌더링하거나 내보낼 때 섞이지 않는다.
 */

/** 버튼을 보일 최소 크기(px). 배지나 아이콘에는 보이지 않는다 */
var BOX_MIN_WIDTH = 80;
var BOX_MIN_HEIGHT = 40;
/** 확대 배율의 한계와 한 단계 */
var BOX_MIN_SCALE = 0.1;
var BOX_MAX_SCALE = 8;
var BOX_STEP = 1.25;

/** 그림 위에 뜨는 크게 보기 버튼 */
var boxButton = null;
/** 버튼이 가리키는 다이어그램(pre.kc-mermaid)이나 img */
var boxTarget = null;
/** 열려 있는 크게 보기 화면 (없으면 null) */
var boxOverlay = null;

/**
 * @param {Node} node 마우스가 올라간 노드
 * @returns {Element|null} 크게 볼 수 있는 다이어그램이나 그림
 */
function boxableAt(node) {
	var element = node.nodeType === Node.ELEMENT_NODE ? node : node.parentElement;
	var found = element && element.closest('pre.kc-mermaid, img');
	if (!found || !content.contains(found)) {
		return null;
	}
	if (found.tagName === 'PRE') {
		return found.querySelector('svg') ? found : null;
	}
	var rect = found.getBoundingClientRect();
	return rect.width >= BOX_MIN_WIDTH && rect.height >= BOX_MIN_HEIGHT ? found : null;
}

/**
 * 마우스를 올린 그림의 오른쪽 위에 버튼을 보인다.
 * @param {MouseEvent} event 마우스 이벤트
 */
function onBoxHover(event) {
	if (boxOverlay || event.target === boxButton) {
		return;
	}
	var target = boxableAt(event.target);
	if (!target) {
		hideBoxButton();
		return;
	}
	if (!boxButton) {
		boxButton = document.createElement('button');
		boxButton.type = 'button';
		boxButton.id = 'kc-box-button';
		boxButton.title = 'Enlarge';
		boxButton.textContent = '\u2922';
		boxButton.addEventListener('click', function() {
			if (boxTarget && content.contains(boxTarget)) {
				openBox(boxTarget);
			}
		});
		document.body.appendChild(boxButton);
	}
	boxTarget = target;
	var shape = target.tagName === 'PRE' ? target.querySelector('svg') : target;
	var rect = shape.getBoundingClientRect();
	var right = Math.min(rect.right * zoomRectFactor(), document.documentElement.clientWidth);
	boxButton.style.display = 'block';
	boxButton.style.left = Math.max(0, right - boxButton.offsetWidth - 4) + 'px';
	boxButton.style.top = Math.max(4, viewportTop()(shape) + 4) + 'px';
}

/**
 * 크게 보기 버튼을 감춘다.
 */
function hideBoxButton() {
	if (boxButton) {
		boxButton.style.display = 'none';
	}
}

/**
 * @param {HTMLElement} bar 버튼을 넣을 막대
 * @param {string} label 버튼 글
 * @param {function()} action 눌렀을 때 할 일
 */
function addBoxTool(bar, label, action) {
	var button = document.createElement('button');
	button.type = 'button';
	button.textContent = label;
	button.addEventListener('click', action);
	bar.appendChild(button);
}

/**
 * 크게 보기 화면을 연다. 처음에는 창에 맞춰 보여 준다.
 * @param {Element} target 다이어그램(pre.kc-mermaid)이나 img
 */
function openBox(target) {
	closeBox();
	hideBoxButton();
	var diagram = target.tagName === 'PRE';
	var picture;
	var width;
	var height;
	if (diagram) {
		picture = target.querySelector('svg').cloneNode(true);
		var box = (picture.getAttribute('viewBox') || '').split(/[\s,]+/).map(Number);
		width = box[2];
		height = box[3];
		picture.style.maxWidth = 'none';
	} else {
		picture = document.createElement('img');
		picture.src = target.src;
		width = target.naturalWidth;
		height = target.naturalHeight;
	}
	width = width > 0 ? width : target.getBoundingClientRect().width;
	height = height > 0 ? height : target.getBoundingClientRect().height;

	var overlay = document.createElement('div');
	overlay.id = 'kc-box';
	var bar = document.createElement('div');
	bar.className = 'kc-box-bar';
	var stage = document.createElement('div');
	stage.className = 'kc-box-stage';
	stage.appendChild(picture);
	var scale = 1;

	/**
	 * @param {number} value 새 배율
	 */
	function show(value) {
		scale = Math.min(BOX_MAX_SCALE, Math.max(BOX_MIN_SCALE, value));
		picture.setAttribute('width', width * scale);
		picture.setAttribute('height', height * scale);
	}

	/** 창에 맞춘다. 작은 그림은 두 배까지만 늘린다 */
	function fit() {
		show(Math.min((stage.clientWidth - 24) / width, (stage.clientHeight - 24) / height, 2));
	}

	addBoxTool(bar, '\u2212', function() { show(scale / BOX_STEP); });
	addBoxTool(bar, '+', function() { show(scale * BOX_STEP); });
	addBoxTool(bar, 'Fit', fit);
	addBoxTool(bar, '100%', function() { show(1); });
	if (typeof window.kcSaveImage === 'function') {
		if (diagram) {
			var source = target.getAttribute('data-source');
			addBoxTool(bar, 'Save SVG', function() { saveDiagram(source, 'svg'); });
			addBoxTool(bar, 'Save PNG', function() { saveDiagram(source, 'png'); });
		} else if (/^(file|data):/i.test(picture.src)) {
			addBoxTool(bar, 'Save', function() {
				window.kcSaveImage(/^data:/i.test(picture.src) ? 'png' : 'file', picture.src);
			});
		}
	}
	addBoxTool(bar, '\u2715', closeBox);

	stage.addEventListener('wheel', function(event) {
		event.preventDefault();
		event.stopPropagation();
		if (event.deltaY) {
			show(event.deltaY < 0 ? scale * 1.1 : scale / 1.1);
		}
	}, { passive: false });
	stage.addEventListener('mousedown', function(event) {
		event.preventDefault();
		var x = event.clientX + stage.scrollLeft;
		var y = event.clientY + stage.scrollTop;
		/** @param {MouseEvent} move 끄는 동안의 이벤트 */
		function drag(move) {
			stage.scrollLeft = x - move.clientX;
			stage.scrollTop = y - move.clientY;
		}
		/** 끌기를 끝낸다 */
		function drop() {
			document.removeEventListener('mousemove', drag);
			document.removeEventListener('mouseup', drop);
		}
		document.addEventListener('mousemove', drag);
		document.addEventListener('mouseup', drop);
	});

	overlay.appendChild(bar);
	overlay.appendChild(stage);
	document.body.appendChild(overlay);
	boxOverlay = overlay;
	fit();
}

/**
 * 다이어그램을 밝은 테마의 파일로 저장한다. 글자를 SVG 요소로 다시 그려야 다른 프로그램과 PNG 에서 글자가 보인다.
 * @param {string} source mermaid 원문
 * @param {string} kind svg 또는 png
 * @returns {Promise<void>} Java 에 넘기면 이행되는 Promise
 */
async function saveDiagram(source, kind) {
	try {
		var svg = await drawMermaid('default', source, true);
		if (kind === 'png') {
			window.kcSaveImage('png', (await svgToPngImage(svg)).getAttribute('src'));
			return;
		}
		var holder = document.createElement('div');
		holder.innerHTML = svg;
		window.kcSaveImage('svg', new XMLSerializer().serializeToString(holder.querySelector('svg')));
	} catch (err) {
		window.alert((err && err.message) || String(err));
	}
}

/**
 * 크게 보기 화면을 닫는다.
 */
function closeBox() {
	if (boxOverlay) {
		boxOverlay.remove();
		boxOverlay = null;
	}
}

document.addEventListener('mouseover', onBoxHover);
window.addEventListener('scroll', hideBoxButton);
document.addEventListener('keydown', function(event) {
	if (event.key === 'Escape' && boxOverlay) {
		event.preventDefault();
		event.stopPropagation();
		closeBox();
	}
}, true);

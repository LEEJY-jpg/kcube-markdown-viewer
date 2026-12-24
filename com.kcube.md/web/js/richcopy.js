/**
 * 서식 있는 복사용 본문을 만든다. 메일·위키·워드는 붙여 넣을 때 style 태그와 클래스를 버리므로, export.js 가 만든 본문에
 * 서식을 태그마다 직접 넣고, 붙여 넣을 수 없는 것(다이어그램 SVG, 수식, 체크박스, 상대 링크)은 바꿔 둔다.
 */

/** 그림을 붙여 넣었을 때의 최대 폭(px) */
var KC_COPY_WIDTH = 720;

/** PNG 를 표시 크기의 몇 배로 그릴지. 고해상도 화면에서 글자가 흐려지지 않게 한다. */
var KC_COPY_SCALE = 2;

/** 고정폭 글꼴 */
var KC_COPY_MONO = 'font-family:Menlo,Consolas,\'D2Coding\',monospace;';

/** 태그마다 넣을 서식 (적용 순서대로. 뒤의 것이 앞을 덮는다) */
var KC_COPY_STYLES = [
	['h1', 'font-size:22pt;margin:20px 0 12px;padding-bottom:6px;border-bottom:1px solid #d0d7de;'],
	['h2', 'font-size:17pt;margin:18px 0 10px;padding-bottom:4px;border-bottom:1px solid #d0d7de;'],
	['h3', 'font-size:14pt;margin:16px 0 8px;'],
	['h4,h5,h6', 'font-size:12pt;margin:14px 0 8px;'],
	['p,ul,ol', 'margin:0 0 10px;'],
	['a', 'color:#0969da;'],
	['table', 'border-collapse:collapse;margin:0 0 12px;'],
	['th,td', 'border:1px solid #d0d7de;padding:5px 10px;'],
	['th', 'background-color:#f6f8fa;font-weight:bold;'],
	['blockquote', 'margin:0 0 12px;padding:4px 14px;border-left:4px solid #d0d7de;color:#57606a;'],
	['.markdown-alert', 'color:#1f2328;border-left-color:#0969da;'],
	['.markdown-alert-tip', 'border-left-color:#1a7f37;'],
	['.markdown-alert-important', 'border-left-color:#8250df;'],
	['.markdown-alert-warning', 'border-left-color:#9a6700;'],
	['.markdown-alert-caution', 'border-left-color:#d1242f;'],
	['.markdown-alert-title', 'font-weight:bold;margin:0 0 4px;'],
	['code', KC_COPY_MONO + 'font-size:10pt;background-color:#f0f1f3;padding:1px 4px;'],
	['pre', KC_COPY_MONO + 'font-size:10pt;line-height:1.45;white-space:pre-wrap;background-color:#f6f8fa;'
		+ 'border:1px solid #d0d7de;padding:10px 12px;margin:0 0 12px;'],
	['pre code', 'background-color:transparent;padding:0;'],
	['pre.kc-mermaid', 'background-color:transparent;border:none;padding:0;white-space:normal;'],
	['img', 'max-width:100%;'],
	['.hljs-comment,.hljs-quote', 'color:#6a737d;'],
	['.hljs-keyword,.hljs-selector-tag,.hljs-doctag', 'color:#d73a49;'],
	['.hljs-string,.hljs-regexp', 'color:#032f62;'],
	['.hljs-number,.hljs-literal,.hljs-attr,.hljs-attribute,.hljs-variable,.hljs-template-variable,.hljs-meta,'
		+ '.hljs-selector-class,.hljs-selector-id', 'color:#005cc5;'],
	['.hljs-title,.hljs-section', 'color:#6f42c1;'],
	['.hljs-built_in,.hljs-type,.hljs-symbol', 'color:#e36209;'],
	['.hljs-name,.hljs-tag', 'color:#22863a;']
];

/**
 * 내보내기 본문을 붙여 넣기 좋은 모양으로 바꾼다. 다이어그램은 이미 PNG 로 바뀌어 있어야 한다.
 * @param {HTMLElement} root 렌더링 결과를 담은 요소
 */
function prepareRichCopy(root) {
	root.querySelectorAll('.code-header').forEach(function(header) {
		header.remove();
	});
	// 수식은 글꼴 없이는 깨지므로 TeX 원문으로 남긴다
	root.querySelectorAll('.kc-math').forEach(function(math) {
		var display = math.classList.contains('kc-math-display');
		var code = root.ownerDocument.createElement(display ? 'pre' : 'code');
		var tex = math.getAttribute('data-tex');
		code.textContent = display ? '$$\n' + tex + '\n$$' : '$' + tex + '$';
		math.replaceWith(code);
	});
	// 체크박스는 붙여 넣는 쪽에서 사라지므로 글자로 바꾼다
	root.querySelectorAll('input[type="checkbox"]').forEach(function(box) {
		box.replaceWith(box.hasAttribute('checked') ? '\u2611' : '\u2610');
	});
	root.querySelectorAll('li.task-list-item').forEach(function(item) {
		item.style.listStyleType = 'none';
	});
	root.querySelectorAll('details').forEach(function(details) {
		details.setAttribute('open', '');
	});
	// 문서 안 앵커와 상대 경로 링크는 받는 쪽에서 열 수 없으므로 글자만 남긴다
	root.querySelectorAll('a').forEach(function(link) {
		if (!/^(https?|mailto):/i.test(link.getAttribute('href') || '')) {
			link.replaceWith.apply(link, Array.prototype.slice.call(link.childNodes));
		}
	});
	KC_COPY_STYLES.forEach(function(rule) {
		root.querySelectorAll(rule[0]).forEach(function(element) {
			element.setAttribute('style', (element.getAttribute('style') || '') + ';' + rule[1]);
		});
	});
}

/**
 * mermaid SVG 를 PNG 그림으로 바꾼다. 메일과 워드는 SVG 를 붙여 넣지 못한다.
 * @param {string} svgText mermaid 가 만든 SVG (글자를 HTML 이 아닌 SVG 요소로 그린 것)
 * @returns {Promise<HTMLImageElement>} PNG data URI 를 담은 img. 그릴 수 없으면 거부된다
 */
function svgToPngImage(svgText) {
	var holder = document.createElement('div');
	holder.innerHTML = svgText;
	var svg = holder.querySelector('svg');
	var box = (svg.getAttribute('viewBox') || '').split(/[\s,]+/).map(Number);
	if (!(box[2] > 0 && box[3] > 0)) {
		return Promise.reject(new Error('The diagram has no size.'));
	}
	svg.setAttribute('width', box[2]);
	svg.setAttribute('height', box[3]);
	svg.style.maxWidth = 'none';
	var source = 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(new XMLSerializer().serializeToString(svg));
	return new Promise(function(resolve, reject) {
		var image = new Image();
		image.onload = function() {
			try {
				var canvas = document.createElement('canvas');
				canvas.width = Math.ceil(box[2] * KC_COPY_SCALE);
				canvas.height = Math.ceil(box[3] * KC_COPY_SCALE);
				var context = canvas.getContext('2d');
				context.fillStyle = '#fff';
				context.fillRect(0, 0, canvas.width, canvas.height);
				context.drawImage(image, 0, 0, canvas.width, canvas.height);
				var png = document.createElement('img');
				var width = Math.min(box[2], KC_COPY_WIDTH);
				png.setAttribute('src', canvas.toDataURL('image/png'));
				png.setAttribute('width', Math.round(width));
				png.setAttribute('height', Math.round(width * box[3] / box[2]));
				png.setAttribute('alt', 'diagram');
				resolve(png);
			} catch (err) {
				reject(err);
			}
		};
		image.onerror = function() {
			reject(new Error('Failed to draw the diagram.'));
		};
		image.src = source;
	});
}

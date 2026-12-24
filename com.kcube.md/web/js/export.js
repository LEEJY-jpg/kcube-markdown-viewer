/**
 * 문서를 파일 하나로 된 HTML 로 내보내기 위한 본문을 만든다.
 * <p>
 * 화면의 본문(#content)은 건드리지 않고 별도 문서에서 다시 렌더링하므로, 보고 있는 탭·테마·배율·검색 상태와 관계없이 항상
 * 밝은 테마의 같은 결과가 나온다. 스타일과 이미지 파일을 넣어 완성하는 일은 Java(HtmlExporter)가 한다.
 */

/**
 * Java(Eclipse)에서 호출하는 내보내기 진입점. 끝나면 window.kcExported(token, html, title, imageUrls, imageSources, error)
 * 를 부른다. 실패하면 html 이 null 이고 error 에 이유가 들어간다.
 * @param {string} token 요청을 구분하는 값. 이미지 자리 표시 이름에도 쓴다
 * @param {string} markdown 원본 Markdown 텍스트
 * @param {string} baseUri md 파일이 있는 폴더 URI (없으면 빈 문자열)
 * @param {boolean=} richCopy 서식 있는 복사용이면 true. 서식을 태그에 넣고 다이어그램을 PNG 로 바꾼다
 */
async function exportHtml(token, markdown, baseUri, richCopy) {
	try {
		// 화면과 연결되지 않은 문서에서 만들어 이미지 요청이나 이벤트 처리가 일어나지 않게 한다
		var root = document.implementation.createHTMLDocument('').createElement('div');
		root.innerHTML = md.render(markdown || '');
		linkCodeUrls(root);
		var images = markExportImages(root, token, baseUri);
		if (!richCopy && root.querySelector('.kc-math')) {
			await loadKatex();
			fillMath(root);
		}
		await exportMermaid(root, richCopy);
		headingAnchors(root).forEach(function(anchor) {
			if (anchor.name) {
				anchor.element.id = anchor.name;
			}
		});
		if (richCopy) {
			prepareRichCopy(root);
		}
		stripViewerParts(root);
		window.kcExported(token, root.innerHTML, exportTitle(root), images.urls, images.sources, null);
	} catch (err) {
		window.kcExported(token, null, '', [], [], String((err && err.message) || err));
	}
}

/**
 * 문서 제목을 고른다. front matter 의 title 이 먼저고, 없으면 첫 h1 이다.
 * @param {HTMLElement} root 렌더링 결과를 담은 요소
 * @returns {string} 문서 제목 (없으면 빈 문자열)
 */
function exportTitle(root) {
	var rows = root.querySelectorAll('table.kc-front-matter tr');
	for (var i = 0; i < rows.length; i++) {
		if (rows[i].cells[0].textContent.toLowerCase() === 'title' && rows[i].cells[1].textContent.trim()) {
			return rows[i].cells[1].textContent.trim();
		}
	}
	var h1 = root.querySelector('h1');
	return h1 ? h1.textContent.trim() : '';
}

/**
 * 로컬 이미지의 src 를 자리 표시 이름(token-번호)으로 바꾼다. Java 가 이 자리에 이미지 내용을 넣고, 읽을 수 없으면 원래
 * 값으로 되돌린다. http(s) 이미지는 그대로 둔다.
 * @param {HTMLElement} root 렌더링 결과를 담은 요소
 * @param {string} token 요청을 구분하는 값
 * @param {string} baseUri md 파일이 있는 폴더 URI (없으면 빈 문자열)
 * @returns {{urls: Array<string>, sources: Array<string>}} 번호 순서의 이미지 file: 주소와 원래 src
 */
function markExportImages(root, token, baseUri) {
	var urls = [];
	var sources = [];
	var images = root.querySelectorAll('img[src]');
	for (var i = 0; i < images.length; i++) {
		var source = images[i].getAttribute('src');
		var url;
		try {
			url = baseUri ? new URL(source, baseUri).href : new URL(source).href;
		} catch (err) {
			continue; // 기준 폴더가 없는 상대 경로 등 주소로 볼 수 없는 값
		}
		if (/^file:/i.test(url)) {
			images[i].setAttribute('src', token + '-' + urls.length);
			urls.push(url);
			sources.push(source);
		}
	}
	return { urls: urls, sources: sources };
}

/**
 * mermaid 코드 블록을 밝은 테마 SVG 로 바꾼다. 문법 오류는 해당 블록에만 표시한다.
 * @param {HTMLElement} root 렌더링 결과를 담은 요소
 * @param {boolean=} png SVG 대신 PNG 그림을 넣으면 true. 그릴 수 없는 다이어그램은 원문을 남긴다
 * @returns {Promise<void>} 모든 블록 처리가 끝나면 이행되는 Promise
 */
async function exportMermaid(root, png) {
	var blocks = root.querySelectorAll('pre.kc-mermaid');
	if (!blocks.length) {
		return;
	}
	await loadMermaid();
	for (var i = 0; i < blocks.length; i++) {
		var source = blocks[i].getAttribute('data-source');
		var svg;
		try {
			svg = await drawMermaid('default', source, png);
		} catch (err) {
			blocks[i].innerHTML = mermaidErrorHtml(err);
			continue;
		}
		if (!png) {
			blocks[i].innerHTML = svg;
			continue;
		}
		try {
			var image = await svgToPngImage(svg);
			blocks[i].textContent = '';
			blocks[i].appendChild(image);
		} catch (err) {
			blocks[i].classList.remove('kc-mermaid');
			blocks[i].textContent = source;
		}
	}
}

/**
 * 뷰어 안에서만 쓰는 버튼·이벤트·속성을 걷어 낸다. 내보낸 파일에는 스크립트가 없다.
 * @param {HTMLElement} root 렌더링 결과를 담은 요소
 */
function stripViewerParts(root) {
	root.querySelectorAll('.copy-btn').forEach(function(button) {
		button.remove();
	});
	root.querySelectorAll('.code-language-label').forEach(function(label) {
		label.textContent = label.getAttribute('data-language');
	});
	root.querySelectorAll('input[type="checkbox"]').forEach(function(box) {
		box.setAttribute('disabled', '');
	});
	['onclick', 'data-line', 'data-task-line', 'data-source', 'data-tex', 'data-language'].forEach(function(name) {
		root.querySelectorAll('[' + name + ']').forEach(function(element) {
			element.removeAttribute(name);
		});
	});
}

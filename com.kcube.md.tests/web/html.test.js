/** 원시 HTML 출력 (html.js). 실행 방법은 docs/DEVELOPMENT_ko.md 7장 */
const test = require('node:test');
const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const { load, JS } = require('./render.js');

const viewer = load();
/** @param {string} text Markdown 원문 @returns {string} 렌더링 결과 */
const render = text => viewer.md.render(text).trim();

test('주석은 보이지 않는다', () => {
	assert.equal(render('<!-- 메모 -->'), '');
	assert.equal(render('<!-- 여러\n\n줄 -->\n\n글'), '<p data-line="4">글</p>');
	assert.equal(render('앞 <!-- x --> 뒤'), '<p data-line="0">앞  뒤</p>');
});

test('허용한 태그와 속성만 남는다', () => {
	assert.equal(render('<img src="a.png" width="300" onerror="x()" class="k">'), '<img data-line="0" src="a.png" width="300">');
	assert.equal(render('H<sub>2</sub>O <kbd>Ctrl</kbd>'), '<p data-line="0">H<sub>2</sub>O <kbd>Ctrl</kbd></p>');
	assert.equal(render('<a name="x"></a>'), '<p data-line="0"><a id="x"></a></p>');
	assert.equal(render('줄<br/>바꿈'), '<p data-line="0">줄<br>바꿈</p>');
	assert.equal(render('<details open>\n<summary>제목</summary>\n\n**굵게**\n\n</details>'),
		'<details data-line="0" open>\n<summary>제목</summary>\n<p data-line="3"><strong>굵게</strong></p>\n</details>');
	assert.equal(render('<picture><source srcset="d.png"><img src="l.png"></picture>'), '<p data-line="0"><img src="l.png"></p>');
});

test('여러 줄에 걸친 태그와 문자 참조', () => {
	assert.equal(render('<p align="center">\n<img\n  src="a.png"\n  alt="가 &amp; 나">\n</p>'),
		'<p data-line="0" align="center">\n<img src="a.png" alt="가 &amp; 나">\n</p>');
	assert.equal(render('<div>a&nbsp;b & c < d</div>'), '<div data-line="0">a&nbsp;b &amp; c &lt; d</div>');
});

test('위험한 HTML 은 실행되지 않는다', () => {
	const bad = [
		'<script>alert(1)</script>', '<style>body{display:none}</style>', '<iframe src="http://a"></iframe>',
		'<svg onload=alert(1)>', '<img src=x onerror=alert(1)>', '<img/src=x/onerror=alert(1)>', '<b onclick="x()">a</b>',
		'<a href="javascript:alert(1)">a</a>', '<a href="java&#10;script:alert(1)">a</a>', '<a href="&#x6a;avascript:alert(1)">a</a>',
		'<a href=" \u0001javascript:alert(1)">a</a>', '<a href="data:text/html,<script>alert(1)</script>">a</a>',
		'<p style="background:url(http://a)">a</p>', '<p style="color:red;position:fixed">a</p>', '<p style="width:expression(alert(1))">a</p>',
		'<b title="&quot; onmouseover=&quot;x()">a</b>', '<b title=\'" onmouseover="x()\'>a</b>', '<math><mtext></p><img src=x onerror=x()>',
		'<input type="checkbox" data-task-line="0">', '<pre class="kc-mermaid" data-source="x">a</pre>', '<b <script>alert(1)</script>>'
	];
	for (const html of bad) {
		for (const source of [html, '글 ' + html]) {
			const out = render(source);
			for (const [tag] of out.matchAll(/<[a-z!\/][^>]*>/gi)) {
				const bare = tag.replace(/="[^"]*"/g, '=""');
				assert.doesNotMatch(bare, /<\/?(script|style|iframe|svg|math|input)|\son\w+|class=|data-source|data-task/i, source + ' => ' + out);
				assert.doesNotMatch(tag, /(href|src)="\s*(javascript|data):|url\(|position|expression/i, source + ' => ' + out);
			}
		}
	}
	assert.equal(render('<p style="color:red;position:fixed">a</p>'), '<p data-line="0" style="color: red">a</p>');
});

test('허용하지 않은 태그는 글자로 보인다', () => {
	assert.equal(render('<video src="a.mp4"></video>'), '<p data-line="0">&lt;video src=&quot;a.mp4&quot;&gt;&lt;/video&gt;</p>');
	assert.equal(render('`<b>` 코드'), '<p data-line="0"><code class="inline-code" onclick="copyInlineCode(this, event)">&lt;b&gt;</code> 코드</p>');
});

test('Java 의 HtmlTags 와 목록이 같다', () => {
	const java = fs.readFileSync(path.join(JS, '../../src/com/kcube/md/util/HtmlTags.java'), 'utf8');
	const names = java.match(/NAMES = ([^;]+);/)[1].replace(/["+\s]/g, '').replace('h[1-6]', 'h1|h2|h3|h4|h5|h6').split('|').sort();
	const tags = Object.keys(viewer.KC_HTML_TAGS).concat(Object.keys(viewer.KC_HTML_UNWRAPPED)).sort();
	assert.deepEqual(names, tags);
});

test('자동 링크는 http 주소와 메일 주소에만 건다', () => {
	assert.equal(render('README.md, www.example.com'), '<p data-line="0">README.md, www.example.com</p>');
	assert.equal(render('http://a.kr/b'), '<p data-line="0"><a href="http://a.kr/b">http://a.kr/b</a></p>');
	assert.equal(render('a@b.com으로 보냄, c@d.kr'),
		'<p data-line="0"><a href="mailto:a@b.com">a@b.com</a>으로 보냄, <a href="mailto:c@d.kr">c@d.kr</a></p>');
	assert.equal(viewer.md.linkify.match('a@b.한국')[0].raw, 'a@b.한국');
});

test('따옴표가 아주 많은 문서도 금방 그린다', () => {
	const start = Date.now();
	render('"'.repeat(150000));
	assert.ok(Date.now() - start < 2000);
});

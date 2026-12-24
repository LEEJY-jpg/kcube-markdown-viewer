/**
 * 뷰어의 JS 를 브라우저 없이 불러오는 테스트 도우미. 렌더링 결과는 문자열로만 확인한다.
 */
const fs = require('fs');
const path = require('path');
const vm = require('vm');

/** 플러그인의 JS 폴더 */
const JS = path.join(__dirname, '../../com.kcube.md/web/js');

/** @returns {Object} 아무 일도 하지 않는 DOM 요소 */
function element() {
	return { addEventListener() {}, querySelectorAll() { return []; }, style: {}, classList: {} };
}

/** @returns {Object} 뷰어의 전역 함수와 변수를 담은 컨텍스트 */
function load() {
	const context = {
		document: { getElementById: element, addEventListener() {}, documentElement: element() },
		console, setTimeout, Promise, URL, addEventListener() {}
	};
	context.window = context;
	context.self = context;
	vm.createContext(context);
	const page = fs.readFileSync(path.join(JS, '../viewer.html'), 'utf8');
	const files = [...page.matchAll(/<script src="js\/([^"]+)"/g)].map(m => m[1])
		.filter(name => !/^(search|zoom|export|toc)\.js$/.test(name));
	files.forEach(name => vm.runInContext(fs.readFileSync(path.join(JS, name), 'utf8'), context, { filename: name }));
	return context;
}

module.exports = { load, JS };

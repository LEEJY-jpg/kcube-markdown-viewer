package com.kcube.md.preview;

import java.net.URI;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.link.LinkChecker;
import com.kcube.md.link.LinkOpener;
import com.kcube.md.link.LinkTarget;
import com.kcube.md.util.JsUtils;

/**
 * 미리보기 본문의 링크를 Java 와 이어 준다: 클릭한 링크를 열고, 깨진 링크를 찾아 JS 에 알려 준다.
 */
final class PreviewLinks {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(PreviewLinks.class);

	/** 내부 SWT 브라우저 */
	private final Browser _browser;

	/**
	 * JS 가 부르는 함수를 등록한다. BrowserFunction 은 페이지가 다시 로드돼도 유지되고 브라우저와 함께 해제된다.
	 *
	 * @param browser 내부 SWT 브라우저
	 */
	PreviewLinks(Browser browser) {
		_browser = browser;
		// 링크 클릭 처리(onLinkClick)가 부른다: kcOpenLink(url)
		new BrowserFunction(browser, "kcOpenLink") {
			@Override
			public Object function(Object[] arguments) {
				if (arguments.length > 0 && arguments[0] instanceof String url) {
					openLater(url);
				}
				return null;
			}
		};
		// 렌더링이 끝나면(checkLinks) 부른다: kcCheckLinks(baseUri, hrefs)
		new BrowserFunction(browser, "kcCheckLinks") {
			@Override
			public Object function(Object[] arguments) {
				if (arguments.length > 1 && arguments[0] instanceof String base && arguments[1] instanceof Object[] links) {
					check(base, Arrays.stream(links).map(String::valueOf).toList());
				}
				return null;
			}
		};
	}

	/**
	 * 링크를 다음 UI 이벤트에서 연다. 브라우저 콜백 안에서 바로 열면 포커스·파트 전환이 겹치고,
	 * Edge(WebView2) 는 콜백이 직렬 실행되어 교착이 생길 수 있다.
	 *
	 * @param url 열 링크 (절대 URL)
	 */
	void openLater(String url) {
		_browser.getDisplay().asyncExec(() -> {
			if (!_browser.isDisposed()) {
				LinkOpener.open(_browser.getShell(), LinkTarget.of(null, url));
			}
		});
	}

	/**
	 * 링크된 파일과 헤딩이 있는지 백그라운드에서 확인하고, 결과를 JS 의 showBrokenLinks() 로 넘긴다.
	 *
	 * @param baseUri 문서의 폴더 URI
	 * @param links   확인할 링크 주소 (문서에 적힌 상대 주소)
	 */
	private void check(String baseUri, List<String> links) {
		Display display = _browser.getDisplay();
		Job.createSystem("Check Markdown links", monitor -> {
			List<String> problems = problems(baseUri, links);
			if (!display.isDisposed()) {
				display.asyncExec(() -> showBroken(baseUri, links, problems));
			}
		}).schedule();
	}

	/**
	 * @param baseUri 문서의 폴더 URI
	 * @param links   확인할 링크 주소
	 * @return 링크마다 깨진 이유 (멀쩡하면 빈 문자열)
	 */
	private static List<String> problems(String baseUri, List<String> links) {
		Path folder;
		try {
			folder = Paths.get(URI.create(baseUri));
		} catch (RuntimeException e) {
			if (_log.isDebugEnabled()) {
				_log.debug("Links are not checked because the folder is not local: {}", baseUri, e);
			}
			return links.stream().map(link -> "").toList();
		}
		List<String> problems = new ArrayList<>();
		for (String link : links) {
			String problem = LinkChecker.problem(LinkTarget.of(folder, link), null);
			problems.add(problem == null ? "" : problem);
		}
		return problems;
	}

	/**
	 * @param baseUri  확인한 문서의 폴더 URI
	 * @param links    확인한 링크 주소
	 * @param problems 링크마다 깨진 이유 (멀쩡하면 빈 문자열)
	 */
	private void showBroken(String baseUri, List<String> links, List<String> problems) {
		if (_browser.isDisposed()) {
			return;
		}
		String script = "showBrokenLinks(" + JsUtils.toJsString(baseUri) + "," + array(links) + "," + array(problems) + ");";
		if (!_browser.execute(script) && _log.isWarnEnabled()) {
			_log.warn("Failed to execute showBrokenLinks script");
		}
	}

	/**
	 * @param values 문자열 목록
	 * @return JS 배열 리터럴
	 */
	private static String array(List<String> values) {
		return values.stream().map(JsUtils::toJsString).collect(Collectors.joining(",", "[", "]"));
	}
}

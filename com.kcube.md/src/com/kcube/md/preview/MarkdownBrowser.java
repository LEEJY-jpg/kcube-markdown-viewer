package com.kcube.md.preview;

import java.net.URL;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeoutException;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;
import java.util.function.DoubleConsumer;

import org.eclipse.core.runtime.FileLocator;
import org.eclipse.core.runtime.URIUtil;
import org.eclipse.core.runtime.preferences.IEclipsePreferences.IPreferenceChangeListener;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTError;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.browser.LocationEvent;
import org.eclipse.swt.browser.LocationListener;
import org.eclipse.swt.browser.ProgressAdapter;
import org.eclipse.swt.browser.ProgressEvent;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.RGB;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.editors.text.EditorsUI;
import org.eclipse.ui.swt.IFocusService;
import org.osgi.framework.Bundle;
import org.osgi.framework.FrameworkUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.prefs.Settings;
import com.kcube.md.util.EditorTheme;
import com.kcube.md.util.JsUtils;

/**
 * JS 뷰어(web/viewer.html)를 SWT Browser 에 로드하고 Markdown 텍스트를 전달하는 래퍼.
 * <p>
 * 페이지 로딩이 끝나기 전의 렌더링 요청은 마지막 한 건만 보관했다가 로딩 완료 후 실행한다.
 */
public class MarkdownBrowser {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(MarkdownBrowser.class);

	/** 번들 안의 JS 뷰어 페이지 경로 */
	private static final String VIEWER_PATH = "web/viewer.html";

	/** 포커스 추적 ID. plugin.xml 의 확대/축소 핸들러가 이 값으로 미리보기에 포커스가 있는지 판단한다. */
	private static final String FOCUS_ID = "com.kcube.md.preview.browser";

	/** 브라우저 컨트롤에 이 래퍼를 보관하는 데이터 키 */
	private static final String DATA_KEY = MarkdownBrowser.class.getName();

	/** HTML 내보내기를 포기하기까지의 시간(ms). 큰 다이어그램이 많은 문서도 끝날 만큼 넉넉히 둔다. */
	private static final int EXPORT_TIMEOUT_MS = 60_000;

	/** 배율을 바꾼 뒤 파일에 저장하기까지의 지연(ms) */
	private static final int ZOOM_SAVE_MS = 1000;

	/** Windows 에서 IE 로 동작할 때 뷰어 대신 보여 주는 Edge 전환 안내 페이지 (IE 에서도 보여야 하므로 정적 HTML) */
	private static final String IE_MODE_GUIDE_HTML = """
			<!DOCTYPE html>
			<html>
			<head><meta charset="UTF-8"></head>
			<body style="font-family: 'Segoe UI', 'Malgun Gothic', sans-serif; font-size: 14px; padding: 16px;">
			<h3>브라우저를 Edge 로 변경해 주세요</h3>
			<p>현재 <b>Internet Explorer(IE) 모드</b>로 동작하고 있어 Markdown 미리보기를 표시할 수 없습니다.
			Edge 로 전환하려면 <b>Microsoft Edge WebView2 Runtime</b> 이 필요합니다.</p>
			<ol>
			<li>아래 주소에서 WebView2 Runtime(Evergreen)을 설치합니다. 인터넷이 안 되는 PC 는 Standalone Installer 를 사용합니다.<br>
			https://developer.microsoft.com/microsoft-edge/webview2/</li>
			<li>Eclipse 를 다시 시작합니다.</li>
			</ol>
			<p>이미 설치했는데도 이 안내가 보이면 Error Log 뷰를 확인해 주세요. Source 탭은 그대로 사용할 수 있습니다.</p>
			<hr>
			<h3>Please switch the browser to Edge</h3>
			<p>The Preview is running in <b>Internet Explorer (IE) mode</b>, which cannot display Markdown.
			Switching to Edge requires the <b>Microsoft Edge WebView2 Runtime</b>.</p>
			<ol>
			<li>Install the Evergreen WebView2 Runtime from the address above
			(use the Standalone Installer on a PC without internet access).</li>
			<li>Restart Eclipse.</li>
			</ol>
			<p>If it is already installed, check the Error Log view. The Source tab works as usual.</p>
			</body>
			</html>
			""";

	/** 로컬로 풀어 둔 뷰어 페이지 주소. 브라우저를 만들 때마다 리소스를 다시 풀지 않도록 보관한다 (UI 스레드에서만 쓴다, 아직 풀지 않았으면 null) */
	private static String _viewerUrl;

	/** 내부 SWT 브라우저 */
	private final Browser _browser;

	/** 뷰어 페이지 로딩 완료 여부 */
	private boolean _ready;

	/** 로딩 완료 전에 요청된 Markdown 원문 */
	private String _markdown = "";

	/** 로딩 완료 전에 요청된 이미지 기준 경로 */
	private String _baseUri = "";

	/** 마지막으로 브라우저에 전달한 Markdown 원문 (전달한 적 없으면 null) */
	private String _appliedMarkdown;

	/** 마지막으로 브라우저에 전달한 이미지 기준 경로 (전달한 적 없으면 null) */
	private String _appliedBaseUri;

	/** 마지막으로 적용한 글꼴·테마 스크립트 (적용한 적 없으면 null) */
	private String _appliedStyleScript;

	/** 마지막으로 적용한 배율(%) (적용한 적 없으면 -1) */
	private int _appliedZoom = -1;

	/** 로딩 완료 전에 요청된 스크롤 위치 (원본 줄 번호, 없으면 -1) */
	private double _pendingLine = -1;

	/** 로딩 완료 전에 요청된 이동할 앵커 (없으면 null) */
	private String _pendingAnchor;

	/** 본문 링크 열기와 깨진 링크 확인 */
	private final PreviewLinks _links;

	/** 체크박스 토글을 Source 문서에 반영하는 핸들러 (없으면 null) */
	private BiPredicate<Integer, Boolean> _taskHandler;

	/** 더블클릭한 줄을 Source 에서 여는 핸들러 (없으면 null) */
	private BiConsumer<Integer, String> _editHandler;

	/** Eclipse 텍스트 글꼴이 바뀌면 미리보기 글꼴도 다시 적용하는 리스너 */
	private final IPropertyChangeListener _fontListener = event -> onPropertyChange(event.getProperty());

	/** 에디터 배경색 설정(테마 전환 포함)이 바뀌면 미리보기 테마를 다시 적용하는 리스너 */
	private final IPropertyChangeListener _themeListener = event -> onEditorPreferenceChange(event.getProperty());

	/** 다른 미리보기에서 배율이 바뀌면 따라 바꾸는 리스너 */
	private final IPreferenceChangeListener _zoomListener = event -> onZoomPreferenceChange();

	/** 끝나기를 기다리는 HTML 내보내기 요청 (토큰 → 결과) */
	private final Map<String, CompletableFuture<ExportedBody>> _exports = new HashMap<>();

	/** 뷰어 페이지 로딩이 끝나면 실행할 작업 */
	private final List<Runnable> _readyTasks = new ArrayList<>();

	/** 브라우저에 적용한 목차 사이드바의 열림 상태 */
	private boolean _appliedToc;

	/** 사용자가 미리보기를 스크롤하면 맨 위 줄을 받는 처리 (없으면 null) */
	private DoubleConsumer _scrollHandler;

	/** 뷰어에서 F5 를 눌렀을 때 실행할 동작 (없으면 null) */
	private Runnable _refreshHandler;

	/** 비교 기준 원문. null 이면 비교하지 않고 렌더링한다 */
	private String _diffBase;

	/** 마지막으로 전달한 비교 기준 원문 */
	private String _appliedDiffBase;

	/** 배율을 파일에 저장하는 지연 작업 */
	private final Runnable _zoomSaveTask = PreviewZoom::save;

	/**
	 * 브라우저를 만들고 뷰어 페이지 로딩을 시작한다.
	 *
	 * @param parent 부모 컴포짓
	 */
	public MarkdownBrowser(Composite parent) {
		_browser = createBrowser(parent);
		_links = new PreviewLinks(_browser);
		_browser.addProgressListener(new ProgressAdapter() {
			@Override
			public void completed(ProgressEvent event) {
				String url = _browser.getUrl();
				if (url != null && url.contains("viewer.html")) {
					// 페이지가 (다시) 로드되면 본문이 비어 있으므로 전달 이력을 버린다
					_appliedMarkdown = null;
					_appliedBaseUri = null;
					_appliedStyleScript = null;
					_appliedZoom = -1;
					_ready = true;
					applyZoom();
					_appliedToc = false;
					applyToc();
					apply();
					if (_pendingLine >= 0) {
						scrollToLine(_pendingLine);
						_pendingLine = -1;
					}
					if (_pendingAnchor != null) {
						scrollToAnchor(_pendingAnchor);
						_pendingAnchor = null;
					}
					List<Runnable> tasks = List.copyOf(_readyTasks);
					_readyTasks.clear();
					tasks.forEach(Runnable::run);
				}
			}
		});
		_browser.addLocationListener(new LocationListener() {
			@Override
			public void changing(LocationEvent event) {
				handleNavigation(event);
			}

			@Override
			public void changed(LocationEvent event) {
				// nothing to do
			}
		});
		createTaskFunction();
		createEditFunction();
		createZoomFunction();
		createExportFunction();
		createImageFunction();
		createTocFunction();
		createScrollFunction();
		createRefreshFunction();
		_browser.setData(DATA_KEY, this);
		PlatformUI.getWorkbench().getService(IFocusService.class).addFocusTracker(_browser, FOCUS_ID);
		PreviewZoom.addListener(_zoomListener);
		JFaceResources.getFontRegistry().addListener(_fontListener);
		EditorsUI.getPreferenceStore().addPropertyChangeListener(_themeListener);
		_browser.addDisposeListener(e -> {
			JFaceResources.getFontRegistry().removeListener(_fontListener);
			EditorsUI.getPreferenceStore().removePropertyChangeListener(_themeListener);
			PreviewZoom.removeListener(_zoomListener);
			PreviewZoom.save();
			List.copyOf(_exports.values())
					.forEach(export -> export.completeExceptionally(new IllegalStateException("The preview was closed.")));
		});
		if (!isSupported()) {
			// IE 에서는 뷰어가 동작하지 않는다. _ready 가 false 로 남으므로 이후의 JS 호출은 모두 생략된다
			if (_log.isWarnEnabled()) {
				_log.warn("Preview is disabled because the browser engine is {}", _browser.getBrowserType());
			}
			_browser.setText(IE_MODE_GUIDE_HTML);
		} else {
			loadViewer();
		}
	}

	/**
	 * 내부 브라우저를 만든다. Windows 의 SWT 기본 엔진은 Eclipse 버전에 따라 IE 이므로 Edge(WebView2) 를 먼저 요청한다.
	 * <p>
	 * Edge 를 만들지 못하면 안내 페이지를 보여 줄 수 있도록 기본 엔진으로 다시 만든다.
	 *
	 * @param parent 부모 컴포짓
	 * @return 생성한 브라우저
	 */
	private static Browser createBrowser(Composite parent) {
		if (!isWindows()) {
			return new Browser(parent, SWT.NONE);
		}
		List<Control> existing = Arrays.asList(parent.getChildren());
		try {
			return new Browser(parent, SWT.EDGE);
		} catch (SWTError e) {
			if (_log.isWarnEnabled()) {
				_log.warn("Failed to create Edge (WebView2) browser", e);
			}
			// 생성에 실패해도 만들다 만 컨트롤은 부모에 남으므로 치운다
			for (Control child : parent.getChildren()) {
				if (!existing.contains(child)) {
					child.dispose();
				}
			}
			return new Browser(parent, SWT.NONE);
		}
	}

	/**
	 * @return Windows 에서 실행 중이면 true
	 */
	private static boolean isWindows() {
		return "win32".equals(SWT.getPlatform());
	}

	/**
	 * 렌더링할 Markdown 을 전달한다. 페이지가 준비되지 않았으면 준비된 뒤 반영한다.
	 *
	 * @param markdown Markdown 원문
	 * @param baseUri  md 파일 폴더 URI (상대 경로 이미지 보정용, 없으면 빈 문자열)
	 */
	public void render(String markdown, String baseUri) {
		_markdown = markdown == null ? "" : markdown;
		_baseUri = baseUri == null ? "" : baseUri;
		apply();
	}

	/**
	 * 전달 이력을 버려, 다음 렌더링 요청이 같은 내용이어도 다시 렌더링하게 한다.
	 */
	public void invalidate() {
		_appliedMarkdown = null;
	}

	/**
	 * 두 원문을 렌더링한 모양으로 비교해 보여 준다.
	 *
	 * @param before   옛 Markdown
	 * @param markdown 지금 Markdown
	 * @param baseUri  md 파일 폴더 URI (없으면 빈 문자열)
	 */
	public void renderDiff(String before, String markdown, String baseUri) {
		_diffBase = before;
		render(markdown, baseUri);
	}

	/**
	 * 미리보기 내용을 비운다.
	 */
	public void clear() {
		render("", "");
	}

	/**
	 * @return 브라우저 컨트롤
	 */
	public Control getControl() {
		return _browser;
	}

	/**
	 * 브라우저에 포커스를 준다.
	 */
	public void setFocus() {
		_browser.setFocus();
	}

	/**
	 * 미리보기 안의 검색바를 열고 포커스를 준다.
	 */
	public void openSearch() {
		if (!_ready || _browser.isDisposed()) {
			return;
		}
		_browser.setFocus();
		if (!_browser.execute("openSearch();") && _log.isWarnEnabled()) {
			_log.warn("Failed to execute openSearch script");
		}
	}

	/**
	 * @param control 컨트롤 (null 허용)
	 * @return 컨트롤이 미리보기 브라우저면 그 래퍼, 아니면 null
	 */
	static MarkdownBrowser of(Object control) {
		return control instanceof Browser browser && !browser.isDisposed()
				&& browser.getData(DATA_KEY) instanceof MarkdownBrowser preview ? preview : null;
	}

	/**
	 * 미리보기를 한 단계 확대/축소한다.
	 *
	 * @param direction 1 이면 확대, -1 이면 축소
	 */
	void stepZoom(int direction) {
		if (!_ready || _browser.isDisposed()) {
			return;
		}
		if (!_browser.execute("stepZoom(" + direction + ",'command');") && _log.isWarnEnabled()) {
			_log.warn("Failed to execute stepZoom script");
		}
	}

	/**
	 * 저장된 배율을 적용한다. 이미 같은 배율이면 생략한다.
	 */
	private void applyZoom() {
		int percent = PreviewZoom.get();
		if (!_ready || _browser.isDisposed() || percent == _appliedZoom) {
			return;
		}
		if (!_browser.execute("setZoom(" + percent + ");")) {
			if (_log.isWarnEnabled()) {
				_log.warn("Failed to execute setZoom script");
			}
			return;
		}
		_appliedZoom = percent;
	}

	/**
	 * 저장된 목차 사이드바 상태를 적용한다. 이미 같은 상태면 생략한다.
	 */
	private void applyToc() {
		boolean open = PreviewZoom.toc();
		if (_ready && !_browser.isDisposed() && open != _appliedToc && _browser.execute("setToc(" + open + ");")) {
			_appliedToc = open;
		}
	}

	/**
	 * @param handler 사용자가 미리보기를 스크롤하면 맨 위의 원본 줄(0 부터, 소수 포함)을 받는 처리
	 */
	void setScrollHandler(DoubleConsumer handler) {
		_scrollHandler = handler;
	}

	/**
	 * @return 포커스나 마우스가 미리보기에 있으면 true. 다시 렌더링하며 저절로 밀린 스크롤을 거른다
	 */
	private boolean isUserScrolling() {
		return _browser.isVisible() && (_browser.isFocusControl()
				|| _browser.getClientArea().contains(_browser.toControl(_browser.getDisplay().getCursorLocation())));
	}

	/**
	 * JS 가 사용자의 스크롤을 알리는 kcScrolled(line) 함수를 등록한다. 처리는 콜백이 끝난 뒤로 미룬다.
	 */
	private void createScrollFunction() {
		new BrowserFunction(_browser, "kcScrolled") {
			@Override
			public Object function(Object[] arguments) {
				if (_scrollHandler != null && arguments.length > 0 && arguments[0] instanceof Number line) {
					_browser.getDisplay().asyncExec(() -> {
						if (!_browser.isDisposed() && isUserScrolling()) {
							_scrollHandler.accept(line.doubleValue());
						}
					});
				}
				return null;
			}
		};
	}

	/**
	 * @param handler 뷰어에서 F5 를 눌렀을 때 실행할 동작
	 */
	public void setRefreshHandler(Runnable handler) {
		_refreshHandler = handler;
	}

	/**
	 * 뷰어가 F5 를 받았을 때 호출하는 JS 함수를 만든다. 브라우저가 키를 이클립스로 넘기지 않아도 F5 가 동작하게 한다.
	 */
	private void createRefreshFunction() {
		new BrowserFunction(_browser, "kcRefresh") {
			/**
			 * @param arguments 쓰지 않음
			 * @return 처리했으면 true, 연결된 동작이 없으면 false
			 */
			@Override
			public Object function(Object[] arguments) {
				Runnable handler = _refreshHandler;
				if (handler == null) {
					return false;
				}
				_browser.getDisplay().asyncExec(() -> {
					if (!_browser.isDisposed()) {
						handler.run();
					}
				});
				return true;
			}
		};
	}

	/**
	 * JS 의 목차 버튼이 부르는 kcTocChanged(open) 함수를 등록한다.
	 */
	private void createTocFunction() {
		new BrowserFunction(_browser, "kcTocChanged") {
			@Override
			public Object function(Object[] arguments) {
				if (arguments.length > 0 && arguments[0] instanceof Boolean open) {
					_appliedToc = open; // 이 브라우저에는 이미 적용돼 있다
					PreviewZoom.setToc(open);
					Display display = _browser.getDisplay();
					display.timerExec(-1, _zoomSaveTask);
					display.timerExec(ZOOM_SAVE_MS, _zoomSaveTask);
				}
				return null;
			}
		};
	}

	/**
	 * 저장된 배율이 바뀌면 다음 UI 이벤트에서 적용한다. 다른 브라우저의 콜백 안에서 바로 실행하면 Edge 가 교착될 수 있다.
	 */
	private void onZoomPreferenceChange() {
		if (!_browser.isDisposed()) {
			_browser.getDisplay().asyncExec(() -> {
				applyZoom();
				applyToc();
			});
		}
	}

	/**
	 * 원본 줄 번호 위치로 미리보기를 스크롤한다. 헤딩 줄이면 헤딩이 맨 위에 오고, 블록 사이는 비율로 보간한다.
	 * 페이지가 준비되지 않았으면 준비된 뒤 스크롤한다.
	 *
	 * @param line 원본 줄 번호 (0 부터, 소수 허용, 음수면 무시)
	 */
	public void scrollToLine(double line) {
		if (line < 0 || Double.isNaN(line) || _browser.isDisposed()) {
			return;
		}
		if (!_ready) {
			_pendingLine = line;
			return;
		}
		apply();
		if (!_browser.execute("scrollToLine(" + line + ");") && _log.isWarnEnabled()) {
			_log.warn("Failed to execute scrollToLine script");
		}
	}

	/**
	 * 문서 안의 앵커(헤딩 이름 등)나 {@code L10} 같은 줄로 미리보기를 스크롤한다. 페이지가 준비되지 않았으면 준비된 뒤
	 * 스크롤한다.
	 *
	 * @param fragment {@code #} 을 뺀 앵커 이름 (디코딩한 값)
	 */
	public void scrollToAnchor(String fragment) {
		if (_browser.isDisposed()) {
			return;
		}
		if (!_ready) {
			_pendingAnchor = fragment;
			return;
		}
		apply();
		if (!_browser.execute("scrollToAnchor(" + JsUtils.toJsString(fragment) + ");") && _log.isWarnEnabled()) {
			_log.warn("Failed to execute scrollToAnchor script");
		}
	}

	/**
	 * 깨진 링크를 다시 확인한다. 본문은 그대로인데 링크된 파일이 바뀌었을 수 있을 때 부른다.
	 */
	public void recheckLinks() {
		if (_ready && !_browser.isDisposed() && !_browser.execute("checkLinks();") && _log.isWarnEnabled()) {
			_log.warn("Failed to execute checkLinks script");
		}
	}

	/**
	 * 미리보기 맨 위에 보이는 위치를 원본 줄 번호로 구한다.
	 *
	 * @return 원본 줄 번호 (0 부터, 소수 포함). 페이지가 준비되지 않았거나 실패하면 -1
	 */
	public double getTopLine() {
		if (!_ready || _browser.isDisposed()) {
			return -1;
		}
		try {
			return _browser.evaluate("return getTopLine();") instanceof Number n ? n.doubleValue() : -1;
		} catch (SWTException e) {
			if (_log.isWarnEnabled()) {
				_log.warn("Failed to evaluate getTopLine script", e);
			}
			return -1;
		}
	}

	/**
	 * 내보낼 본문 HTML 을 만든다. 화면에 보이는 내용은 바꾸지 않는다. 페이지가 준비되지 않았으면 준비된 뒤 시작한다.
	 *
	 * @param markdown Markdown 원문
	 * @param baseUri  md 파일 폴더 URI (없으면 빈 문자열)
	 * @param richCopy 서식 있는 복사용(서식을 태그에 넣고 다이어그램은 PNG)이면 true
	 * @return 본문. UI 스레드에서 완료되며, 실패하거나 {@value #EXPORT_TIMEOUT_MS}ms 를 넘기면 예외로 완료된다
	 */
	public CompletableFuture<ExportedBody> exportBody(String markdown, String baseUri, boolean richCopy) {
		if (_browser.isDisposed() || !isSupported()) {
			return CompletableFuture.failedFuture(new IllegalStateException("Preview is not available."));
		}
		String token = "kc-export-" + UUID.randomUUID();
		CompletableFuture<ExportedBody> result = new CompletableFuture<>();
		_exports.put(token, result);
		Runnable timeout = () -> result.completeExceptionally(new TimeoutException("Rendering took too long."));
		_browser.getDisplay().timerExec(EXPORT_TIMEOUT_MS, timeout);
		result.whenComplete((body, error) -> {
			_exports.remove(token);
			if (!_browser.isDisposed()) {
				_browser.getDisplay().timerExec(-1, timeout);
			}
		});
		Runnable start = () -> {
			String script = "exportHtml(" + JsUtils.toJsString(token) + "," + JsUtils.toJsString(markdown) + ","
					+ JsUtils.toJsString(baseUri) + "," + richCopy + ");";
			if (!_browser.execute(script)) {
				result.completeExceptionally(new IllegalStateException("Failed to execute exportHtml script."));
			}
		};
		if (_ready) {
			start.run();
		} else {
			_readyTasks.add(start);
		}
		return result;
	}

	/**
	 * @return 뷰어를 실행할 수 있는 엔진이면 true (Windows 에서 IE 로 만들어졌으면 false)
	 */
	private boolean isSupported() {
		return !isWindows() || "edge".equals(_browser.getBrowserType());
	}

	/**
	 * 보관 중인 Markdown 을 JS 의 renderMarkdown() 으로 전달한다.
	 * <p>
	 * 내용·기준 경로·글꼴·테마가 마지막 전달과 같으면 브라우저 호출을 생략한다.
	 * 테마가 바뀌어도 다시 렌더링하는 것은 mermaid 다이어그램을 새 테마로 그리기 위해서다.
	 */
	private void apply() {
		if (!_ready || _browser.isDisposed()) {
			return;
		}
		String style = fontScript() + themeScript();
		if (_markdown.equals(_appliedMarkdown) && _baseUri.equals(_appliedBaseUri) && style.equals(_appliedStyleScript)
				&& Objects.equals(_diffBase, _appliedDiffBase)) {
			return;
		}
		String call = _diffBase == null ? "renderMarkdown(" : "renderDiff(" + JsUtils.toJsString(_diffBase) + ",";
		String script = style + call + JsUtils.toJsString(_markdown) + "," + JsUtils.toJsString(_baseUri) + ");";
		if (!_browser.execute(script)) {
			if (_log.isWarnEnabled()) {
				_log.warn("Failed to execute renderMarkdown script");
			}
			return;
		}
		_appliedMarkdown = _markdown;
		_appliedBaseUri = _baseUri;
		_appliedStyleScript = style;
		_appliedDiffBase = _diffBase;
	}

	/**
	 * 글꼴 레지스트리 변경을 처리한다. 텍스트 글꼴이 바뀌면 UI 스레드에서 다시 적용한다.
	 *
	 * @param property 변경된 속성 이름
	 */
	private void onPropertyChange(String property) {
		if (JFaceResources.TEXT_FONT.equals(property) && !_browser.isDisposed()) {
			_browser.getDisplay().asyncExec(this::apply);
		}
	}

	/**
	 * 에디터 배경색 관련 설정 변경을 처리한다. Eclipse 테마를 바꾸면 이 설정이 바뀐다.
	 *
	 * @param property 변경된 설정 키
	 */
	private void onEditorPreferenceChange(String property) {
		if (EditorTheme.isBackgroundProperty(property) && !_browser.isDisposed()) {
			_browser.getDisplay().asyncExec(this::apply);
		}
	}

	/**
	 * Source 탭(텍스트 에디터) 배경이 어두우면 다크 테마를, 아니면 밝은 테마를 적용하는 JS 호출문을 만든다.
	 *
	 * @return applyTheme(...) 호출문
	 */
	private String themeScript() {
		RGB bg = EditorTheme.background(_browser.getDisplay());
		boolean dark = EditorTheme.isDark(bg);
		String color = dark ? String.format("#%02x%02x%02x", bg.red, bg.green, bg.blue) : "";
		return "applyTheme(" + dark + "," + JsUtils.toJsString(color) + ");";
	}

	/**
	 * Source 탭(Eclipse 텍스트 글꼴)과 같은 글꼴을 적용하는 JS 호출문을 만든다.
	 *
	 * @return applyFont(...) 호출문 (글꼴 정보가 없으면 빈 문자열)
	 */
	private String fontScript() {
		FontData[] data = JFaceResources.getTextFont().getFontData();
		if (data.length == 0) {
			return "";
		}
		// SWT 글꼴 크기는 pt 이므로 화면 DPI 로 CSS px 로 환산한다 (macOS 72dpi 면 그대로).
		double px = data[0].getHeight() * _browser.getDisplay().getDPI().y / 72.0;
		return "applyFont(" + JsUtils.toJsString(data[0].getName()) + "," + px + ");";
	}

	/**
	 * 번들의 web/ 리소스를 모두 로컬로 풀고 viewer.html 을 브라우저에 로드한다.
	 * <p>
	 * jar 로 설치된 번들은 {@link FileLocator#toFileURL(URL)} 이 요청한 파일 하나만 풀기 때문에,
	 * css/js 등 하위 리소스도 각각 풀어 두어야 한다.
	 * 푸는 일은 처음 한 번만 하고, 그 뒤의 브라우저는 풀어 둔 주소를 그대로 쓴다.
	 */
	private void loadViewer() {
		try {
			if (_viewerUrl == null) {
				Bundle bundle = FrameworkUtil.getBundle(MarkdownBrowser.class);
				Enumeration<URL> entries = bundle.findEntries("web", "*", true);
				while (entries != null && entries.hasMoreElements()) {
					URL entry = entries.nextElement();
					if (!entry.getPath().endsWith("/")) {
						FileLocator.toFileURL(entry);
					}
				}
				URL fileUrl = FileLocator.toFileURL(bundle.getEntry(VIEWER_PATH));
				_viewerUrl = URIUtil.toURI(fileUrl).toString();
			}
			_browser.setUrl(_viewerUrl);
		} catch (Exception e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to load viewer page", e);
			}
		}
	}

	/**
	 * 작업 목록 체크박스 토글을 처리할 핸들러를 지정한다. 핸들러는 (줄 번호 0 기준, 체크 여부) 를 받아 성공 여부를 돌려준다.
	 *
	 * @param handler 토글 핸들러 (null 이면 토글을 되돌린다)
	 */
	public void setTaskToggleHandler(BiPredicate<Integer, Boolean> handler) {
		_taskHandler = handler;
	}

	/**
	 * 본문을 더블클릭했을 때 Source 의 그 줄을 여는 처리를 등록한다.
	 *
	 * @param handler 원본 줄 번호(0 부터)와 더블클릭한 낱말(없으면 빈 문자열)을 받는 처리
	 */
	public void setEditHandler(BiConsumer<Integer, String> handler) {
		_editHandler = handler;
	}

	/**
	 * JS 의 더블클릭 처리(onDoubleClick)가 호출하는 kcEditSource(line, word) 함수를 등록한다.
	 */
	private void createEditFunction() {
		new BrowserFunction(_browser, "kcEditSource") {
			@Override
			public Object function(Object[] arguments) {
				if (_editHandler != null && Settings.doubleClick() && arguments.length > 1 && arguments[0] instanceof Number line
						&& arguments[1] instanceof String word) {
					// Edge 는 콜백 안에서 탭을 바꾸면 교착될 수 있어 콜백이 끝난 뒤에 연다
					_browser.getDisplay().asyncExec(() -> {
						if (!_browser.isDisposed()) {
							_editHandler.accept(line.intValue(), word);
						}
					});
				}
				return null;
			}
		};
	}

	/**
	 * JS 의 체크박스 변경 처리(onTaskChange)가 호출하는 kcToggleTask(line, checked) 함수를 등록한다.
	 */
	private void createTaskFunction() {
		new BrowserFunction(_browser, "kcToggleTask") {
			@Override
			public Object function(Object[] arguments) {
				if (_taskHandler != null && arguments.length > 1 && arguments[0] instanceof Number line
						&& arguments[1] instanceof Boolean checked) {
					return _taskHandler.test(line.intValue(), checked);
				}
				return Boolean.FALSE;
			}
		};
	}

	/**
	 * 사용자가 배율을 바꾸면 JS(zoom.js)가 호출하는 kcZoomChanged(percent) 함수를 등록한다. 배율을 저장하면 다른
	 * 미리보기도 따라 바뀐다.
	 */
	private void createZoomFunction() {
		new BrowserFunction(_browser, "kcZoomChanged") {
			@Override
			public Object function(Object[] arguments) {
				if (arguments.length > 0 && arguments[0] instanceof Number percent) {
					_appliedZoom = percent.intValue(); // 이 브라우저에는 이미 적용돼 있다
					PreviewZoom.set(_appliedZoom);
					Display display = _browser.getDisplay();
					display.timerExec(-1, _zoomSaveTask);
					display.timerExec(ZOOM_SAVE_MS, _zoomSaveTask);
				}
				return null;
			}
		};
	}

	/**
	 * JS 의 내보내기(export.js)가 끝나면 호출하는 kcExported(token, html, title, imageUrls, imageSources, error) 함수를
	 * 등록한다. 결과 처리는 콜백이 끝난 뒤로 미룬다 (대화상자를 띄우면 Edge 가 교착될 수 있다).
	 */
	private void createExportFunction() {
		new BrowserFunction(_browser, "kcExported") {
			@Override
			public Object function(Object[] arguments) {
				CompletableFuture<ExportedBody> result = arguments.length > 5 ? _exports.get(arguments[0]) : null;
				if (result != null) {
					_browser.getDisplay().asyncExec(() -> {
						if (arguments[1] instanceof String html) {
							result.complete(new ExportedBody((String) arguments[0], html, String.valueOf(arguments[2]),
									toStrings(arguments[3]), toStrings(arguments[4])));
						} else {
							result.completeExceptionally(new IllegalStateException(String.valueOf(arguments[5])));
						}
					});
				}
				return null;
			}
		};
	}

	/**
	 * JS 의 크게 보기(lightbox.js)가 저장할 때 부르는 kcSaveImage(kind, data) 함수를 등록한다. 대화상자는 콜백이 끝난 뒤
	 * 띄운다 (Edge 가 교착될 수 있다).
	 */
	private void createImageFunction() {
		new BrowserFunction(_browser, "kcSaveImage") {
			@Override
			public Object function(Object[] arguments) {
				if (arguments.length > 1 && arguments[0] instanceof String kind && arguments[1] instanceof String data) {
					_browser.getDisplay().asyncExec(() -> {
						if (!_browser.isDisposed()) {
							ImageSaver.save(_browser.getShell(), kind, data);
						}
					});
				}
				return null;
			}
		};
	}

	/**
	 * @param value JS 가 넘긴 문자열 배열
	 * @return 문자열 목록 (배열이 아니면 빈 목록)
	 */
	private static List<String> toStrings(Object value) {
		return value instanceof Object[] items ? Arrays.stream(items).map(String::valueOf).toList() : List.of();
	}

	/**
	 * 뷰어 페이지를 벗어나는 이동을 막는다. JS 에서 가로채지 못한 링크는 {@link PreviewLinks} 로 연다.
	 *
	 * @param event 이동 이벤트
	 */
	private void handleNavigation(LocationEvent event) {
		String location = event.location;
		if (!_ready || location == null || location.startsWith("about:") || location.contains("viewer.html")) {
			return;
		}
		event.doit = false;
		_links.openLater(location);
	}
}

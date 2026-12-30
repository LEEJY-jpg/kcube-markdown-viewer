package com.kcube.md.preview;

import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentListener;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.IViewportListener;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.texteditor.IDocumentProvider;
import org.eclipse.ui.part.MultiPageEditorSite;
import org.eclipse.ui.texteditor.ITextEditor;

import com.kcube.md.editor.MarkdownMultiPageEditor;
import com.kcube.md.util.EditorInputs;
import com.kcube.md.util.SourceScroll;
import com.kcube.md.util.TaskToggle;

/**
 * 텍스트 에디터 하나를 따라가며 {@link MarkdownBrowser} 를 실시간으로 갱신한다. 문서가 바뀌면 300ms 디바운스로 다시
 * 렌더링하고, Source 를 스크롤하면 미리보기도 같은 줄로 스크롤한다. 미리보기를 스크롤하면 Source 가 따라온다.
 * <p>
 * Markdown Preview 뷰와 에디터의 Split 탭이 함께 쓴다.
 */
public class LivePreview {

	/** 문서 변경 후 갱신까지의 지연(ms) */
	private static final int DEBOUNCE_MS = 300;

	/** 스크롤 동기화 간격(ms). 그사이의 스크롤 이벤트를 한 번의 JS 호출로 묶는다. */
	private static final int SCROLL_SYNC_MS = 30;

	/** 렌더링 대상 브라우저 */
	private final MarkdownBrowser _preview;

	/** 현재 추적 중인 텍스트 에디터 (없으면 null) */
	private ITextEditor _tracked;

	/** 현재 추적 중인 문서 (없으면 null) */
	private IDocument _document;

	/** 현재 추적 중인 에디터의 텍스트 뷰어 (스크롤 감지용, 없으면 null) */
	private ITextViewer _viewer;

	/** 미리보기를 따라 옮긴 Source 의 맨 위 줄. 이 위치는 미리보기로 되돌려 보내지 않는다 (없으면 NaN) */
	private double _followedTop = Double.NaN;

	/** 미리보기가 가려져 있어 갱신을 미루는 중인지 여부 */
	private boolean _paused;

	/** 멈춘 동안 렌더링을 건너뛰었는지 여부 */
	private boolean _refreshSkipped;

	/** 멈춘 동안 스크롤 동기화를 건너뛰었는지 여부 */
	private boolean _scrollSkipped;

	/** 디바운스되어 실행되는 갱신 작업 */
	private final Runnable _refreshTask = this::refreshNow;

	/** 스크롤 동기화가 예약돼 있는지 여부 */
	private boolean _scrollScheduled;

	/** 스크롤 동기화 작업 */
	private final Runnable _scrollTask = () -> {
		_scrollScheduled = false;
		syncScroll();
	};

	/** Source 스크롤을 감지해 미리보기 스크롤을 예약하는 리스너 */
	private final IViewportListener _viewportListener = verticalOffset -> scheduleScroll();

	/** 문서 변경을 감지해 갱신을 예약하는 리스너 */
	private final IDocumentListener _documentListener = new IDocumentListener() {
		@Override
		public void documentAboutToBeChanged(DocumentEvent event) {
			// nothing to do
		}

		@Override
		public void documentChanged(DocumentEvent event) {
			scheduleRefresh();
		}
	};

	/**
	 * @param preview 렌더링 대상 브라우저
	 */
	public LivePreview(MarkdownBrowser preview) {
		_preview = preview;
		_preview.setTaskToggleHandler((line, checked) -> TaskToggle.apply(_document, line, checked));
		_preview.setEditHandler(this::editSource);
		_preview.setScrollHandler(this::followPreview);
	}

	/**
	 * 미리보기의 스크롤을 Source 가 따라간다.
	 *
	 * @param line 미리보기 맨 위의 원본 줄 (0 부터, 소수 포함)
	 */
	private void followPreview(double line) {
		if (_tracked == null) {
			return;
		}
		SourceScroll.setTopLine(_tracked, line);
		_followedTop = SourceScroll.topLine(_tracked);
	}

	/**
	 * 추적 중인 에디터를 앞으로 가져와 Source 의 줄을 고른다.
	 *
	 * @param line 원본 줄 번호 (0 부터)
	 * @param word 더블클릭한 낱말 (없으면 빈 문자열)
	 */
	private void editSource(int line, String word) {
		if (_tracked == null) {
			return;
		}
		if (_tracked.getSite() instanceof MultiPageEditorSite site
				&& site.getMultiPageEditor() instanceof MarkdownMultiPageEditor editor) {
			editor.getSite().getPage().activate(editor);
			editor.editSource(line, word);
		} else {
			_tracked.getSite().getPage().activate(_tracked);
			SourceScroll.select(_tracked, line, word);
		}
	}

	/**
	 * @return 현재 추적 중인 텍스트 에디터 (없으면 null)
	 */
	public ITextEditor getTracked() {
		return _tracked;
	}

	/**
	 * 텍스트 에디터를 추적 대상으로 삼고 즉시 렌더링한다. 이미 추적 중인 에디터면 아무 일도 하지 않는다.
	 *
	 * @param editor 텍스트 에디터 (null 허용)
	 * @return 추적을 시작했거나 이미 추적 중이면 true, 문서를 얻을 수 없으면 false
	 */
	public boolean track(ITextEditor editor) {
		if (editor == null) {
			return false;
		}
		if (editor == _tracked) {
			return true;
		}
		IDocumentProvider provider = editor.getDocumentProvider();
		IDocument document = provider == null ? null : provider.getDocument(editor.getEditorInput());
		if (document == null) {
			return false;
		}
		untrack();
		_tracked = editor;
		_document = document;
		_document.addDocumentListener(_documentListener);
		_viewer = SourceScroll.viewer(editor);
		if (_viewer != null) {
			_viewer.addViewportListener(_viewportListener);
		}
		refreshNow();
		return true;
	}

	/**
	 * 갱신을 멈추거나 다시 시작한다. 미리보기가 가려져 보이지 않는 동안에는 렌더링과 스크롤 동기화를 하지 않고, 다시
	 * 시작할 때 그사이 건너뛴 것만 한 번에 반영한다. 건너뛴 것이 없으면 미리보기의 스크롤 위치를 그대로 둔다.
	 *
	 * @param paused 멈추면 true, 다시 시작하면 false
	 */
	public void setPaused(boolean paused) {
		if (_paused == paused) {
			return;
		}
		_paused = paused;
		if (paused) {
			return;
		}
		boolean refresh = _refreshSkipped;
		boolean scroll = _scrollSkipped;
		_refreshSkipped = false;
		_scrollSkipped = false;
		if (refresh) {
			refreshNow();
		} else if (scroll) {
			syncScroll();
		}
	}

	/**
	 * 추적 중인 에디터의 리스너를 해제하고 예약된 작업을 취소한다.
	 */
	public void untrack() {
		if (_document != null) {
			_document.removeDocumentListener(_documentListener);
		}
		if (_viewer != null && _viewer.getTextWidget() != null && !_viewer.getTextWidget().isDisposed()) {
			_viewer.removeViewportListener(_viewportListener);
		}
		if (!_preview.getControl().isDisposed()) {
			Display display = _preview.getControl().getDisplay();
			display.timerExec(-1, _refreshTask);
			display.timerExec(-1, _scrollTask);
		}
		_scrollScheduled = false;
		_followedTop = Double.NaN;
		_viewer = null;
		_document = null;
		_tracked = null;
	}

	/**
	 * 렌더링을 지연 실행으로 예약한다. 이미 예약돼 있으면 다시 센다 (debounce).
	 */
	private void scheduleRefresh() {
		if (_preview.getControl().isDisposed()) {
			return;
		}
		Display display = _preview.getControl().getDisplay();
		display.timerExec(-1, _refreshTask);
		display.timerExec(DEBOUNCE_MS, _refreshTask);
	}

	/**
	 * 스크롤 동기화를 예약한다. 이미 예약돼 있으면 그대로 두어, 스크롤이 이어지는 동안에도 일정한 간격으로 따라가게 한다
	 * (throttle). 예약 뒤의 스크롤은 실행할 때 읽는 위치에 반영된다.
	 */
	private void scheduleScroll() {
		if (_scrollScheduled || _preview.getControl().isDisposed()) {
			return;
		}
		_scrollScheduled = true;
		_preview.getControl().getDisplay().timerExec(SCROLL_SYNC_MS, _scrollTask);
	}

	/**
	 * 추적 중인 문서를 즉시 렌더링하고 Source 의 맨 위 줄 위치로 스크롤한다. 갱신을 멈춘 동안에는 건너뛴 것만 기억한다.
	 */
	public void refreshNow() {
		if (_paused) {
			_refreshSkipped = true;
			return;
		}
		if (_preview.getControl().isDisposed() || _document == null) {
			return;
		}
		_preview.render(_document.get(), EditorInputs.baseUri(_tracked.getEditorInput()));
		_followedTop = Double.NaN;
		syncScroll();
	}

	/**
	 * 추적 중인 문서가 있으면 내용이 그대로여도 다시 렌더링한다. 불러오지 못한 그림과 깨진 링크도 다시 확인한다.
	 */
	public void rerender() {
		if (_document != null) {
			_preview.invalidate();
			refreshNow();
		}
	}

	/**
	 * 미리보기를 추적 중인 Source 의 맨 위 줄 위치로 스크롤한다. 갱신을 멈춘 동안에는 건너뛴 것만 기억한다.
	 */
	private void syncScroll() {
		if (_paused) {
			_scrollSkipped = true;
			return;
		}
		if (_preview.getControl().isDisposed() || _tracked == null) {
			return;
		}
		double top = SourceScroll.topLine(_tracked);
		if (top != _followedTop) {
			_followedTop = Double.NaN;
			_preview.scrollToLine(top);
		}
	}
}

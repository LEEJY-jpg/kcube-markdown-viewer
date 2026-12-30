package com.kcube.md.editor;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.dialogs.ErrorDialog;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentListener;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTError;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.HTMLTransfer;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorSite;
import org.eclipse.ui.IURIEditorInput;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.ide.ResourceUtil;
import org.eclipse.ui.part.MultiPageEditorPart;
import org.eclipse.ui.texteditor.IDocumentProviderExtension3;
import org.eclipse.ui.texteditor.ITextEditor;
import org.eclipse.ui.views.contentoutline.IContentOutlinePage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.export.HtmlExporter;
import com.kcube.md.link.AnchorRevealer;
import com.kcube.md.link.LinkOpener;
import com.kcube.md.outline.HeadingParser;
import com.kcube.md.outline.MarkdownHeading;
import com.kcube.md.outline.MarkdownOutlinePage;
import com.kcube.md.outline.QuickOutlineDialog;
import com.kcube.md.prefs.Settings;
import com.kcube.md.preview.LivePreview;
import com.kcube.md.preview.MarkdownBrowser;
import com.kcube.md.util.EditorInputs;
import com.kcube.md.util.TaskToggle;
import com.kcube.md.util.SourceScroll;

/**
 * Source / Preview / Split 세 탭으로 구성된 Markdown 에디터.
 * <p>
 * Source 탭은 이클립스 기본 텍스트 에디터({@link MarkdownTextEditor}), Preview 탭은 JS 뷰어를 로드한 브라우저다.
 * Split 탭은 Source 탭과 같은 에디터 컨트롤을 공유하면서 오른쪽에 실시간 미리보기를 붙여 보여 준다.
 */
public class MarkdownMultiPageEditor extends MultiPageEditorPart implements AnchorRevealer {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(MarkdownMultiPageEditor.class);

	/** Source 탭 페이지 인덱스 */
	private static final int PAGE_SOURCE = 0;

	/** Preview 탭이 보이는 동안 문서가 바뀌었을 때 다시 렌더링하기까지의 지연(ms) */
	private static final int PREVIEW_DEBOUNCE_MS = 300;

	/** Source·Split 탭이 공유하는 텍스트 에디터 */
	private MarkdownTextEditor _textEditor;

	/** Preview 탭의 브라우저 (브라우저 생성 실패 시 null) */
	private MarkdownBrowser _preview;

	/** Preview 탭 페이지 인덱스 */
	private int _previewIndex = -1;

	/** Split 탭 페이지 인덱스 (텍스트 에디터 생성 실패 시 -1) */
	private int _splitIndex = -1;

	/** Split 탭 오른쪽 미리보기 브라우저 (처음 Split 탭을 열 때 만든다) */
	private MarkdownBrowser _splitPreview;

	/** Split 탭 미리보기를 에디터에 맞춰 갱신하는 도우미 (Split 탭을 열 때 추적, 떠나면 해제) */
	private LivePreview _splitLive;

	/** Split 탭 미리보기 브라우저 생성을 시도했는지 여부 (실패 후 재시도하지 않기 위함) */
	private boolean _splitCreated;

	/** 직전에 보이던 페이지 인덱스 (탭 전환 시 스크롤 위치를 넘겨주기 위해 기억한다, 처음엔 -1) */
	private int _activePageIndex = -1;

	/** Outline 뷰에 보여 줄 헤딩 트리 페이지 (Outline 이 처음 요청할 때 만든다) */
	private MarkdownOutlinePage _outlinePage;

	/** Preview 탭이 변경을 지켜보는 문서 (Preview 탭이 보이지 않으면 null) */
	private IDocument _previewDocument;

	/** 디바운스되어 실행되는 Preview 탭 갱신 작업 */
	private final Runnable _previewTask = this::updateVisiblePreview;

	/** Preview 탭이 보이는 동안 디스크에서 다시 읽는 등으로 문서가 바뀌면 갱신을 예약하는 리스너 */
	private final IDocumentListener _previewListener = new IDocumentListener() {
		@Override
		public void documentAboutToBeChanged(DocumentEvent event) {
			// nothing to do
		}

		@Override
		public void documentChanged(DocumentEvent event) {
			schedulePreviewUpdate();
		}
	};

	/**
	 * 파일 기반 입력만 허용한다.
	 *
	 * @param site  에디터 사이트
	 * @param input 에디터 입력
	 * @throws PartInitException 파일 기반 입력이 아닌 경우
	 */
	@Override
	public void init(IEditorSite site, IEditorInput input) throws PartInitException {
		if (!(input instanceof IURIEditorInput)) {
			throw new PartInitException("Unsupported editor input: " + input.getClass().getName());
		}
		super.init(site, input);
		setPartName(input.getName());
	}

	/**
	 * Source / Preview / Split 페이지를 만들고, 설정한 탭을 먼저 보여 준다.
	 */
	@Override
	protected void createPages() {
		createEditPage();
		createPreviewPage();
		createSplitPage();
		setPartName(getEditorInput().getName());
		// 정하지 않으면 이클립스가 Source 탭을 보여 준다
		Settings.Tab tab = Settings.firstTab();
		if (tab == Settings.Tab.PREVIEW && _preview != null) {
			setActivePage(_previewIndex);
		} else if (tab == Settings.Tab.SPLIT && _splitIndex >= 0) {
			setActivePage(_splitIndex);
		}
	}

	/**
	 * Source 탭(텍스트 에디터)을 만든다.
	 */
	private void createEditPage() {
		try {
			_textEditor = new MarkdownTextEditor();
			int index = addPage(_textEditor, getEditorInput());
			setPageText(index, "Source");
		} catch (PartInitException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to create text editor page", e);
			}
			ErrorDialog.openError(getSite().getShell(), "KCube Markdown Viewer", "Failed to create the editor.",
					new Status(IStatus.ERROR, "com.kcube.md", e.getMessage(), e));
		}
	}

	/**
	 * Preview 탭(브라우저)을 만든다. 브라우저를 쓸 수 없으면 안내 문구를 보여 준다.
	 */
	private void createPreviewPage() {
		Composite page = new Composite(getContainer(), SWT.NONE);
		page.setLayout(new FillLayout());
		try {
			_preview = new MarkdownBrowser(page);
			_preview.setTaskToggleHandler((line, checked) -> TaskToggle.apply(getDocument(), line, checked));
			_preview.setEditHandler(this::editSource);
			_preview.setRefreshHandler(this::refreshFromDisk);
		} catch (SWTError | SWTException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to create browser for preview", e);
			}
			new Label(page, SWT.WRAP).setText("Preview is not available: " + e.getMessage());
		}
		_previewIndex = addPage(page);
		setPageText(_previewIndex, "Preview");
	}

	/**
	 * Split 탭을 만든다. 새 컨트롤을 만들지 않고 Source 탭의 에디터 컨트롤을 그대로 공유하며, 탭에 텍스트 에디터를 연결해
	 * Split 탭에서도 편집 단축키·전역 액션이 Source 탭과 똑같이 동작하게 한다.
	 */
	private void createSplitPage() {
		if (_textEditor == null || getControl(PAGE_SOURCE) == null) {
			return;
		}
		_splitIndex = addPage(getControl(PAGE_SOURCE));
		setPageText(_splitIndex, "Split");
		if (getContainer() instanceof CTabFolder folder) {
			folder.getItem(_splitIndex).setData(_textEditor);
		}
	}

	/**
	 * @param pageIndex 페이지 인덱스
	 * @return 텍스트 에디터가 보이는 탭(Source 또는 Split)이면 true
	 */
	private boolean isSourcePage(int pageIndex) {
		return pageIndex == PAGE_SOURCE || pageIndex >= 0 && pageIndex == _splitIndex;
	}

	/**
	 * 탭을 바꿀 때 보던 위치를 이어 준다. Preview 로 가면 최신 내용으로 렌더링하고 Source 맨 위 줄로 스크롤하며,
	 * Source 로 가면 Preview 맨 위에 보이던 줄을 Source 맨 위로 올린다.
	 *
	 * @param newPageIndex 전환된 페이지 인덱스
	 */
	@Override
	protected void pageChange(int newPageIndex) {
		int oldPageIndex = _activePageIndex;
		_activePageIndex = newPageIndex;
		double line = -1;
		if (isSourcePage(oldPageIndex) && newPageIndex == _previewIndex) {
			line = SourceScroll.topLine(_textEditor);
		} else if (oldPageIndex == _previewIndex && isSourcePage(newPageIndex) && _preview != null) {
			line = _preview.getTopLine();
		}
		super.pageChange(newPageIndex);
		if (_textEditor != null) {
			_textEditor.setSidePaneVisible(newPageIndex == _splitIndex);
		}
		if (newPageIndex == _previewIndex) {
			refreshPreview();
			if (_preview != null) {
				_preview.scrollToLine(line);
			}
		} else {
			trackPreview(null);
			if (isSourcePage(newPageIndex)) {
				SourceScroll.setTopLine(_textEditor, line);
			}
		}
		if (newPageIndex == _splitIndex) {
			startSplitPreview();
		} else if (_splitLive != null) {
			_splitLive.untrack();
		}
	}

	/**
	 * Split 탭 오른쪽 미리보기를 (처음이면 만들어서) 에디터에 연결하고 바로 렌더링한다.
	 */
	private void startSplitPreview() {
		if (!_splitCreated) {
			_splitCreated = true;
			Composite side = _textEditor.getSidePane();
			try {
				_splitPreview = new MarkdownBrowser(side);
				_splitPreview.setRefreshHandler(this::refreshFromDisk);
				_splitLive = new LivePreview(_splitPreview);
			} catch (SWTError | SWTException e) {
				if (_log.isErrorEnabled()) {
					_log.error("Failed to create browser for split preview", e);
				}
				new Label(side, SWT.WRAP).setText("Preview is not available: " + e.getMessage());
			}
			side.layout();
		}
		if (_splitLive != null) {
			_splitLive.track(_textEditor);
		}
	}

	/**
	 * 편집 중인 문서를 JS 뷰어로 전달해 렌더링하고, Preview 탭을 떠날 때까지 문서 변경을 지켜본다.
	 */
	private void refreshPreview() {
		if (_preview == null) {
			return;
		}
		IDocument document = getDocument();
		trackPreview(document);
		if (document != null) {
			_preview.render(document.get(), EditorInputs.baseUri(getEditorInput()));
		}
	}

	/**
	 * Preview 탭이 변경을 지켜볼 문서를 바꾼다.
	 *
	 * @param document 지켜볼 문서 (null 이면 그만 지켜본다)
	 */
	private void trackPreview(IDocument document) {
		if (document == _previewDocument) {
			return;
		}
		if (_previewDocument != null) {
			_previewDocument.removeDocumentListener(_previewListener);
		}
		_previewDocument = document;
		if (document != null) {
			document.addDocumentListener(_previewListener);
		}
	}

	/**
	 * Preview 탭 갱신을 지연 실행으로 예약한다. 이미 예약돼 있으면 다시 센다 (debounce).
	 */
	private void schedulePreviewUpdate() {
		if (_preview.getControl().isDisposed()) {
			return;
		}
		Display display = _preview.getControl().getDisplay();
		display.timerExec(-1, _previewTask);
		display.timerExec(PREVIEW_DEBOUNCE_MS, _previewTask);
	}

	/**
	 * Preview 탭이 아직 보이면 다시 렌더링한다. 그사이 탭을 바꿨으면 돌아올 때 렌더링하므로 건너뛴다.
	 */
	private void updateVisiblePreview() {
		if (_previewDocument != null && !_preview.getControl().isDisposed()) {
			refreshPreview();
		}
	}

	/**
	 * 디스크의 파일이 바뀌었는지 확인해 다시 읽고 보이는 미리보기(Preview·Split 탭)를 다시 렌더링한다 (F5). 저장하지 않은 변경이 있으면 디스크
	 * 내용으로 덮어쓰지 않고 편집 중인 내용을 렌더링한다.
	 */
	public void refreshFromDisk() {
		if (_textEditor == null) {
			return;
		}
		IFile file = ResourceUtil.getFile(_textEditor.getEditorInput());
		if (file == null) {
			reloadExternalFile();
			rerenderPreview();
			return;
		}
		// 다른 작업이 작업 공간을 잠그고 있어도 화면이 멈추지 않게 백그라운드에서 확인한다. 바뀐 파일은 이클립스가 문서로
		// 다시 읽고, 그 변경은 문서 리스너가 받아 렌더링한다
		Display display = getSite().getShell().getDisplay();
		Job job = Job.create("Refreshing " + file.getName(), monitor -> {
			try {
				file.refreshLocal(IResource.DEPTH_ZERO, monitor);
			} finally {
				if (!display.isDisposed()) {
					display.asyncExec(this::rerenderPreview);
				}
			}
		});
		job.setRule(file.getWorkspace().getRuleFactory().refreshRule(file));
		job.schedule();
	}

	/**
	 * 작업 공간 밖의 파일이 디스크에서 바뀌었으면 다시 읽는다. 저장하지 않은 변경이 있거나 파일이 없으면 그대로 둔다.
	 */
	private void reloadExternalFile() {
		IEditorInput input = _textEditor.getEditorInput();
		Path path = EditorInputs.localPath(input);
		if (!_textEditor.isDirty() && path != null && Files.exists(path)
				&& _textEditor.getDocumentProvider() instanceof IDocumentProviderExtension3 provider
				&& !provider.isSynchronized(input)) {
			_textEditor.doRevertToSaved();
		}
	}

	/**
	 * Preview 탭이나 Split 탭이 보이면 내용이 그대로여도 미리보기를 다시 렌더링한다. 불러오지 못한 그림과 깨진 링크도 다시 확인한다.
	 */
	private void rerenderPreview() {
		if (_previewDocument != null && !_preview.getControl().isDisposed()) {
			_preview.invalidate();
			refreshPreview();
		} else if (_splitLive != null && _splitLive.getTracked() != null) {
			_splitPreview.invalidate();
			_splitLive.refreshNow();
		}
	}

	/**
	 * Preview 탭의 검색바를 연다. Preview 가 없으면 아무 일도 하지 않는다.
	 */
	public void openPreviewSearch() {
		if (_preview != null) {
			_preview.openSearch();
		}
	}

	/**
	 * 편집 중인 내용(저장하지 않은 변경 포함)을 HTML 파일 하나로 내보낸다.
	 *
	 * @param target 저장할 파일 (있으면 덮어쓴다)
	 * @return 저장한 파일. 실패하면 예외로 완료된다
	 */
	public CompletableFuture<Path> exportHtml(Path target) {
		IDocument document = getDocument();
		if (_preview == null || document == null) {
			return CompletableFuture.failedFuture(new IllegalStateException("Preview is not available."));
		}
		return HtmlExporter.export(_preview, document.get(), EditorInputs.baseUri(getEditorInput()),
				getEditorInput().getName(), target);
	}

	/**
	 * 서식 있는 HTML 과 Markdown 원문을 클립보드에 넣는다. Source 가 보이고 글자를 골랐으면 그 줄들만, 아니면 문서
	 * 전체를 복사한다.
	 *
	 * @return 클립보드에 넣으면 완료된다. 실패하면 예외로 완료된다
	 */
	public CompletableFuture<Void> copyRichText() {
		IDocument document = getDocument();
		if (_preview == null || document == null) {
			return CompletableFuture.failedFuture(new IllegalStateException("Preview is not available."));
		}
		String markdown = isSourcePage(getActivePage()) ? selectedLines(document) : "";
		String source = markdown.isBlank() ? document.get() : markdown;
		Display display = getSite().getShell().getDisplay();
		return HtmlExporter.richText(_preview, source, EditorInputs.baseUri(getEditorInput())).thenAccept(html -> {
			Clipboard clipboard = new Clipboard(display);
			try {
				clipboard.setContents(new Object[] { html, source },
						new Transfer[] { HTMLTransfer.getInstance(), TextTransfer.getInstance() });
			} finally {
				clipboard.dispose();
			}
		});
	}

	/**
	 * 고른 글자가 걸친 줄 전체를 돌려준다. 줄 중간에서 골라도 헤딩·목록·표 서식이 유지된다.
	 *
	 * @param document 편집 중인 문서
	 * @return 고른 줄들. 고른 글자가 없으면 빈 문자열
	 */
	private String selectedLines(IDocument document) {
		if (!(_textEditor.getSelectionProvider().getSelection() instanceof ITextSelection selection)
				|| selection.getLength() <= 0) {
			return "";
		}
		try {
			IRegion first = document.getLineInformationOfOffset(selection.getOffset());
			IRegion last = document.getLineInformationOfOffset(selection.getOffset() + selection.getLength() - 1);
			return document.get(first.getOffset(), last.getOffset() + last.getLength() - first.getOffset());
		} catch (BadLocationException e) {
			if (_log.isWarnEnabled()) {
				_log.warn("Failed to read the selected lines", e);
			}
			return "";
		}
	}

	/**
	 * @return 편집 중인 문서 (없으면 null)
	 */
	private IDocument getDocument() {
		if (_textEditor == null || _textEditor.getDocumentProvider() == null) {
			return null;
		}
		return _textEditor.getDocumentProvider().getDocument(_textEditor.getEditorInput());
	}

	/**
	 * Source 탭의 내용을 저장한다.
	 *
	 * @param monitor 진행 모니터
	 */
	@Override
	public void doSave(IProgressMonitor monitor) {
		_textEditor.doSave(monitor);
	}

	/**
	 * 다른 이름으로 저장하고 새 입력으로 갱신한다.
	 */
	@Override
	public void doSaveAs() {
		_textEditor.doSaveAs();
		IEditorInput input = _textEditor.getEditorInput();
		setInput(input);
		setPartName(input.getName());
		if (_outlinePage != null) {
			_outlinePage.setDocument(getDocument());
		}
		if (getActivePage() == _previewIndex) {
			refreshPreview();
		} else if (getActivePage() == _splitIndex && _splitLive != null) {
			// 다른 이름으로 저장하면 문서 객체가 바뀔 수 있으므로 다시 연결한다.
			_splitLive.untrack();
			_splitLive.track(_textEditor);
		}
	}

	/**
	 * 헤딩 이름으로 이동하는 팝업을 연다. 헤딩이 없으면 상태 줄에 알린다.
	 */
	public void openQuickOutline() {
		IDocument document = getDocument();
		if (document == null) {
			return;
		}
		List<MarkdownHeading> headings = HeadingParser.parse(document.get());
		if (headings.isEmpty()) {
			getEditorSite().getActionBars().getStatusLineManager().setMessage("No headings in this document.");
			return;
		}
		new QuickOutlineDialog(getSite().getShell(), headings, currentLine(), this::revealHeading).open();
	}

	/**
	 * @return 보고 있는 원본 줄. Preview 탭이면 맨 위 줄, 그 밖에는 커서가 있는 줄
	 */
	private int currentLine() {
		if (getActivePage() == _previewIndex && _preview != null) {
			return (int) Math.max(0, _preview.getTopLine());
		}
		return _textEditor.getSelectionProvider().getSelection() instanceof ITextSelection selection
				? selection.getStartLine() : 0;
	}

	/**
	 * Outline 에서 고른 헤딩으로 이동한다. Preview 탭이면 미리보기를 스크롤하고, Source·Split 탭이면 해당 줄을
	 * 선택한다 (Split 미리보기는 Source 스크롤을 따라간다).
	 *
	 * @param heading 고른 헤딩
	 */
	private void revealHeading(MarkdownHeading heading) {
		if (getActivePage() == _previewIndex && _preview != null) {
			_preview.scrollToLine(heading.getLine());
			return;
		}
		SourceScroll.select(_textEditor, heading.getLine(), "");
	}

	/**
	 * Source 의 줄을 골라 바로 고칠 수 있게 한다. Preview 탭이면 Source 탭으로 바꾸고, Split 탭이면 그대로 둔다.
	 *
	 * @param line 원본 줄 번호 (0 부터)
	 * @param word 줄에서 고를 낱말 (없으면 빈 문자열)
	 */
	public void editSource(int line, String word) {
		if (_textEditor == null) {
			return;
		}
		if (!isSourcePage(getActivePage())) {
			setActivePage(PAGE_SOURCE);
		}
		SourceScroll.select(_textEditor, line, word);
		_textEditor.setFocus();
	}

	/**
	 * 다른 문서의 링크({@code 문서.md#제목})로 열렸을 때 그 자리로 이동한다. Preview 탭이면 미리보기를 스크롤하고,
	 * Source·Split 탭이면 해당 줄을 선택한다.
	 *
	 * @param fragment {@code #} 을 뺀 조각 (디코딩한 값)
	 */
	@Override
	public void revealAnchor(String fragment) {
		if (getActivePage() == _previewIndex && _preview != null) {
			_preview.scrollToAnchor(fragment);
		} else if (_textEditor != null) {
			LinkOpener.reveal(_textEditor, fragment, true);
		}
	}

	/**
	 * 에디터로 돌아오면 깨진 링크를 다시 확인한다. 그사이 링크된 파일을 만들거나 고쳤을 수 있다.
	 */
	@Override
	public void setFocus() {
		super.setFocus();
		if (_textEditor != null) {
			_textEditor.recheckLinks();
		}
		if (getActivePage() == _previewIndex && _preview != null) {
			_preview.recheckLinks();
		} else if (getActivePage() == _splitIndex && _splitPreview != null) {
			_splitPreview.recheckLinks();
		}
	}

	/**
	 * Preview 탭의 문서 리스너와 Split 미리보기의 문서·스크롤 리스너를 해제한다.
	 */
	@Override
	public void dispose() {
		trackPreview(null);
		if (_splitLive != null) {
			_splitLive.untrack();
		}
		super.dispose();
	}

	/**
	 * @return 항상 true
	 */
	@Override
	public boolean isSaveAsAllowed() {
		return true;
	}

	/**
	 * Preview 뷰 등이 텍스트 에디터를 얻을 수 있도록 {@link ITextEditor} 어댑터를, Outline 뷰에는 헤딩 트리
	 * ({@link IContentOutlinePage}) 를 제공한다.
	 *
	 * @param adapter 요청 타입
	 * @return 어댑터 객체
	 */
	@Override
	public <T> T getAdapter(Class<T> adapter) {
		if (adapter == ITextEditor.class && _textEditor != null) {
			return adapter.cast(_textEditor);
		}
		if (adapter == IContentOutlinePage.class && _textEditor != null) {
			if (_outlinePage == null || (_outlinePage.getControl() != null && _outlinePage.getControl().isDisposed())) {
				_outlinePage = new MarkdownOutlinePage(getDocument(), this::revealHeading);
			}
			return adapter.cast(_outlinePage);
		}
		return super.getAdapter(adapter);
	}
}

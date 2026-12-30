package com.kcube.md.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.ListResourceBundle;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.text.source.ISourceViewer;
import org.eclipse.jface.text.source.IVerticalRuler;
import org.eclipse.jface.text.source.projection.ProjectionSupport;
import org.eclipse.jface.text.source.projection.ProjectionViewer;
import org.eclipse.jface.util.PropertyChangeEvent;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.editors.text.IFoldingCommandIds;
import org.eclipse.ui.editors.text.TextEditor;
import org.eclipse.ui.texteditor.ContentAssistAction;
import org.eclipse.ui.texteditor.IDocumentProvider;
import org.eclipse.ui.texteditor.IElementStateListener;
import org.eclipse.ui.texteditor.ITextEditorActionConstants;
import org.eclipse.ui.texteditor.ITextEditorActionDefinitionIds;

import com.kcube.md.edit.SmartPaste;
import com.kcube.md.edit.TableCells;
import com.kcube.md.edit.TocHandler;
import com.kcube.md.link.BrokenLinkMarker;
import com.kcube.md.prefs.Settings;
import com.kcube.md.source.FoldingUpdater;
import com.kcube.md.source.MarkdownColors;
import com.kcube.md.source.MarkdownPartitions;
import com.kcube.md.source.MarkdownSourceViewerConfiguration;
import com.kcube.md.util.EditorTheme;
import com.kcube.md.util.SourceScroll;

/**
 * Source 탭과 Split 탭이 함께 쓰는 텍스트 에디터. 에디터 오른쪽에 미리보기를 붙일 수 있는 옆 패널을 둔다.
 * <p>
 * 평소(Source 탭)에는 옆 패널을 숨기고, Split 탭에서만 에디터와 옆 패널을 반반으로 보여 준다. 같은 에디터 컨트롤을 두
 * 탭이 공유하므로 커서·선택·실행 취소 이력이 그대로 이어진다.
 * <p>
 * Markdown 문법(헤딩, 굵게, 코드 등)에 색을 입히며, 에디터 배경이 바뀌면(테마 전환) 색 묶음을 바꿔 다시 칠한다. 링크는
 * Ctrl/Cmd+클릭으로 열고, 주소를 자동 완성하며, 깨진 링크에는 경고 밑줄을 긋는다. 헤딩과 코드 블록은 접을 수 있다.
 */
public class MarkdownTextEditor extends TextEditor {

	/** Source 편집 단축키가 동작하는 키 바인딩 범위 (plugin.xml 에 정의, 기본 텍스트 에디터 범위의 하위) */
	private static final String KEY_SCOPE = "com.kcube.md.sourceScope";

	/**
	 * 문법 색 토큰. 생성자 안에서 호출되는 {@link #initializeEditor()} 가 채우므로 필드 초기값을 두지 않는다
	 * (초기값을 두면 생성자가 끝난 뒤 덮어쓴다).
	 */
	private MarkdownColors _colors;

	/** 깨진 링크에 경고를 표시하는 도우미 (컨트롤 생성 전이면 null) */
	private BrokenLinkMarker _brokenLinks;

	/** 접기 표시를 그리는 도우미 (컨트롤 생성 전이면 null) */
	private ProjectionSupport _folding;

	/** 에디터와 옆 패널을 나누는 분할 컨트롤 */
	private SashForm _sash;

	/** 텍스트 에디터가 들어가는 왼쪽 패널 */
	private Composite _sourcePane;

	/** 미리보기가 들어가는 오른쪽 패널 */
	private Composite _sidePane;

	/** 디스크에서 다시 읽는 내용으로 바뀌기 직전에 화면 맨 위에 있던 원본 줄 */
	private double _topBeforeReload = -1;

	/** {@link #_reloadListener} 를 붙인 문서 제공자 (없으면 null) */
	private IDocumentProvider _watchedProvider;

	/**
	 * 파일을 다시 읽을 때 스크롤 위치를 지키는 리스너. 이클립스는 커서만 되돌리고 커서가 있는 곳으로 스크롤하므로, 그
	 * 뒤에 보던 줄을 다시 맨 위로 올린다.
	 */
	private final IElementStateListener _reloadListener = new IElementStateListener() {
		@Override
		public void elementContentAboutToBeReplaced(Object element) {
			if (element != null && element.equals(getEditorInput())) {
				_topBeforeReload = SourceScroll.topLine(MarkdownTextEditor.this);
			}
		}

		@Override
		public void elementContentReplaced(Object element) {
			if (element != null && element.equals(getEditorInput())) {
				SourceScroll.setTopLine(MarkdownTextEditor.this, _topBeforeReload);
				_topBeforeReload = -1;
			}
		}

		@Override
		public void elementDirtyStateChanged(Object element, boolean isDirty) {
			// nothing to do
		}

		@Override
		public void elementDeleted(Object element) {
			// nothing to do
		}

		@Override
		public void elementMoved(Object originalElement, Object movedElement) {
			// nothing to do
		}
	};

	/**
	 * 기본 텍스트 에디터 설정에 Markdown 문법 색을 더한 뷰어 설정을 쓴다.
	 */
	@Override
	protected void initializeEditor() {
		super.initializeEditor();
		Display display = Display.getCurrent() != null ? Display.getCurrent() : Display.getDefault();
		_colors = new MarkdownColors(EditorTheme.isDark(display));
		setSourceViewerConfiguration(new MarkdownSourceViewerConfiguration(getPreferenceStore(), _colors, this));
	}

	/**
	 * 기본 텍스트 에디터 단축키에 Markdown 편집 단축키를 더한다.
	 */
	@Override
	protected void initializeKeyBindingScopes() {
		setKeyBindingScopes(new String[] { KEY_SCOPE });
	}

	/**
	 * 기본 텍스트 에디터 액션에 자동 완성(Ctrl+Space)과 접기를 더한다.
	 */
	@Override
	protected void createActions() {
		super.createActions();
		ListResourceBundle labels = new ListResourceBundle() {
			@Override
			protected Object[][] getContents() {
				return new Object[][] { { "ContentAssist.label", "Content Assist" } };
			}
		};
		IAction assist = new ContentAssistAction(labels, "ContentAssist.", this);
		assist.setActionDefinitionId(ITextEditorActionDefinitionIds.CONTENT_ASSIST_PROPOSALS);
		setAction(ITextEditorActionConstants.CONTENT_ASSIST, assist);
		addFoldingAction("Expand", ProjectionViewer.EXPAND, IFoldingCommandIds.FOLDING_EXPAND);
		addFoldingAction("Collapse", ProjectionViewer.COLLAPSE, IFoldingCommandIds.FOLDING_COLLAPSE);
		addFoldingAction("Expand All", ProjectionViewer.EXPAND_ALL, IFoldingCommandIds.FOLDING_EXPAND_ALL);
		addFoldingAction("Collapse All", ProjectionViewer.COLLAPSE_ALL, IFoldingCommandIds.FOLDING_COLLAPSE_ALL);
	}

	/**
	 * 이클립스의 접기 명령을 이 에디터에 연결한다.
	 *
	 * @param label     이름
	 * @param operation 뷰어의 접기 동작
	 * @param command   명령 ID
	 */
	private void addFoldingAction(String label, int operation, String command) {
		IAction action = new Action(label) {
			@Override
			public void run() {
				if (getSourceViewer() instanceof ProjectionViewer viewer && viewer.canDoOperation(operation)) {
					viewer.doOperation(operation);
				}
			}
		};
		action.setActionDefinitionId(command);
		setAction(command, action);
	}

	/**
	 * 붙여넣기가 이미지와 주소를 Markdown 으로 바꾸고, 표에서 Tab 과 Shift+Tab 이 칸을 옮기며, 헤딩과 코드 블록을
	 * 접을 수 있는 텍스트 뷰어를 만든다. 나머지는 기본 텍스트 에디터와 같다.
	 *
	 * @param parent 부모 컴포짓
	 * @param ruler  왼쪽 눈금자
	 * @param styles 텍스트 위젯 스타일
	 * @return 텍스트 뷰어
	 */
	@Override
	protected ISourceViewer createSourceViewer(Composite parent, IVerticalRuler ruler, int styles) {
		fAnnotationAccess = getAnnotationAccess();
		fOverviewRuler = createOverviewRuler(getSharedColors());
		ProjectionViewer viewer = new ProjectionViewer(parent, ruler, getOverviewRuler(), isOverviewRulerVisible(), styles) {
			@Override
			public void doOperation(int operation) {
				// Shift+Tab 은 이클립스가 내어쓰기 명령으로 받으므로 여기서 가로챈다
				boolean done = operation == PASTE && SmartPaste.paste(MarkdownTextEditor.this)
						|| operation == SHIFT_LEFT && TableCells.move(MarkdownTextEditor.this, true);
				if (!done) {
					super.doOperation(operation);
				}
			}
		};
		viewer.prependVerifyKeyListener(event -> {
			if (event.doit && event.character == SWT.TAB && (event.stateMask & SWT.MODIFIER_MASK) == 0
					&& !viewer.getTextWidget().getBlockSelection() && TableCells.move(this, false)) {
				event.doit = false;
			}
		});
		getSourceViewerDecorationSupport(viewer);
		return viewer;
	}

	/**
	 * 글자 끌어다 놓기에 더해, 이미지 파일을 놓으면 이미지 문법을 넣는다.
	 *
	 * @param viewer Source 의 텍스트 뷰어
	 */
	@Override
	protected void installTextDragAndDrop(ISourceViewer viewer) {
		super.installTextDragAndDrop(viewer);
		if (viewer != null) {
			SmartPaste.installDrop(this, viewer.getTextWidget());
		}
	}

	/**
	 * 입력을 연 뒤 문서에 Markdown 파티셔너(펜스 코드 블록·HTML 주석)를 붙이고, 파일을 다시 읽는지 지켜본다.
	 *
	 * @param input 에디터 입력
	 * @throws CoreException 입력을 열 수 없는 경우
	 */
	@Override
	protected void doSetInput(IEditorInput input) throws CoreException {
		super.doSetInput(input);
		if (getDocumentProvider() != null) {
			MarkdownPartitions.install(getDocumentProvider().getDocument(input));
		}
		watchReload(getDocumentProvider());
	}

	/**
	 * 파일을 다시 읽는지 지켜볼 문서 제공자를 바꾼다. 커서를 되돌리는 기본 에디터의 리스너보다 뒤에 붙어야 한다.
	 *
	 * @param provider 문서 제공자 (null 이면 그만 지켜본다)
	 */
	private void watchReload(IDocumentProvider provider) {
		if (provider == _watchedProvider) {
			return;
		}
		if (_watchedProvider != null) {
			_watchedProvider.removeElementStateListener(_reloadListener);
		}
		_watchedProvider = provider;
		if (provider != null) {
			provider.addElementStateListener(_reloadListener);
		}
	}

	/**
	 * 에디터 배경색 설정이 바뀌면(테마 전환 포함) 배경에 맞는 문법 색으로 다시 칠한다.
	 *
	 * @param event 설정 변경 이벤트
	 */
	@Override
	protected void handlePreferenceStoreChanged(PropertyChangeEvent event) {
		super.handlePreferenceStoreChanged(event);
		ISourceViewer viewer = getSourceViewer();
		if (_colors != null && viewer != null && EditorTheme.isBackgroundProperty(event.getProperty())) {
			Display display = viewer.getTextWidget().getDisplay();
			display.asyncExec(() -> {
				if (!viewer.getTextWidget().isDisposed()) {
					_colors.update(EditorTheme.isDark(display));
					viewer.invalidateTextPresentation();
				}
			});
		}
	}

	/**
	 * 분할 컨트롤을 만들고 왼쪽에 텍스트 에디터를 만든다. 옆 패널은 숨긴 상태로 시작한다.
	 *
	 * @param parent 부모 컴포짓
	 */
	@Override
	public void createPartControl(Composite parent) {
		_sash = new SashForm(parent, SWT.HORIZONTAL | SWT.SMOOTH);
		_sourcePane = new Composite(_sash, SWT.NONE);
		_sourcePane.setLayout(new FillLayout());
		super.createPartControl(_sourcePane);
		installFolding();
		_brokenLinks = new BrokenLinkMarker(this, getSourceViewer());
		_sidePane = new Composite(_sash, SWT.NONE);
		_sidePane.setLayout(new FillLayout());
		_sash.setWeights(1, 1);
		_sash.setMaximizedControl(_sourcePane);
	}

	/**
	 * 왼쪽 눈금자에 접기 열을 더하고, 문서가 바뀔 때마다 접을 범위를 맞춘다.
	 */
	private void installFolding() {
		ProjectionViewer viewer = (ProjectionViewer) getSourceViewer();
		_folding = new ProjectionSupport(viewer, getAnnotationAccess(), getSharedColors());
		// 접힌 곳에 깨진 링크가 있으면 접힌 줄에 표시한다
		_folding.addSummarizableAnnotationType(BrokenLinkMarker.ANNOTATION_TYPE);
		_folding.install();
		new FoldingUpdater(viewer);
		if (Settings.folding()) {
			viewer.doOperation(ProjectionViewer.TOGGLE);
		}
	}

	/**
	 * @param <T>     요청한 형
	 * @param adapter 요청한 형
	 * @return 접기 모델 등 접기 도우미가 주는 객체. 없으면 기본 텍스트 에디터의 것
	 */
	@Override
	public <T> T getAdapter(Class<T> adapter) {
		T found = _folding == null || getSourceViewer() == null ? null : _folding.getAdapter(getSourceViewer(), adapter);
		return found != null ? found : super.getAdapter(adapter);
	}

	/**
	 * 접기 도우미와 문서 제공자의 리스너를 함께 정리한다.
	 */
	@Override
	public void dispose() {
		watchReload(null);
		if (_folding != null) {
			_folding.dispose();
			_folding = null;
		}
		super.dispose();
	}

	/**
	 * 저장한다. 설정했으면 먼저 목차를 새로 고친다.
	 *
	 * @param monitor 진행 상황
	 */
	@Override
	public void doSave(IProgressMonitor monitor) {
		if (Settings.tocOnSave()) {
			TocHandler.refresh(this);
		}
		super.doSave(monitor);
	}

	/**
	 * @return 오른쪽 클릭 메뉴의 Preferences 에 보일 설정 화면. 이 플러그인의 화면을 앞에 둔다
	 */
	@Override
	protected String[] collectContextMenuPreferencePages() {
		List<String> pages = new ArrayList<>(List.of(super.collectContextMenuPreferencePages()));
		pages.add(0, Settings.PAGE_ID);
		return pages.toArray(String[]::new);
	}

	/**
	 * 깨진 링크를 다시 확인한다. 다른 곳에서 링크된 파일을 만들거나 고쳤을 수 있을 때 부른다.
	 */
	public void recheckLinks() {
		if (_brokenLinks != null) {
			_brokenLinks.recheck();
		}
	}

	/**
	 * @return 미리보기를 넣을 오른쪽 패널 (컨트롤 생성 전이면 null)
	 */
	public Composite getSidePane() {
		return _sidePane;
	}

	/**
	 * 옆 패널을 보이거나 숨긴다.
	 *
	 * @param visible true 면 에디터와 옆 패널을 나란히, false 면 에디터만 보여 준다
	 */
	public void setSidePaneVisible(boolean visible) {
		if (_sash != null && !_sash.isDisposed()) {
			_sash.setMaximizedControl(visible ? null : _sourcePane);
		}
	}
}

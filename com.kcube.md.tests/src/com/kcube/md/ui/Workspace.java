package com.kcube.md.ui;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.source.ISourceViewer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.IHandlerService;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.texteditor.ITextEditor;

import com.kcube.md.editor.MarkdownMultiPageEditor;
import com.kcube.md.util.SourceScroll;

/**
 * UI 테스트에서 쓰는 프로젝트와 에디터. 테스트마다 새로 만들고 {@link #close()} 로 지운다.
 */
final class Workspace implements AutoCloseable {

	/** 탭 순서 */
	static final int SOURCE = 0;
	/** 탭 순서 */
	static final int PREVIEW = 1;
	/** 탭 순서 */
	static final int SPLIT = 2;

	/** 상태가 바뀌기를 기다리는 최대 시간(ms) */
	private static final long TIMEOUT_MS = 10_000;

	/** 테스트 프로젝트 */
	final IProject project;

	/** 열린 에디터 */
	MarkdownMultiPageEditor editor;

	/**
	 * @throws CoreException 프로젝트를 만들 수 없는 경우
	 */
	Workspace() throws CoreException {
		project = ResourcesPlugin.getWorkspace().getRoot().getProject("md-test");
		if (project.exists()) {
			project.delete(true, true, null);
		}
		project.create(null);
		project.open(null);
	}

	/**
	 * @param path 프로젝트 안의 경로 (없는 폴더는 만든다)
	 * @param text 내용
	 * @return 만든 파일
	 * @throws CoreException 파일을 만들 수 없는 경우
	 */
	IFile file(String path, String text) throws CoreException {
		IFile file = project.getFile(path);
		mkdirs(file.getParent());
		file.create(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), true, null);
		return file;
	}

	/**
	 * @param container 만들 폴더
	 * @throws CoreException 폴더를 만들 수 없는 경우
	 */
	private static void mkdirs(IContainer container) throws CoreException {
		if (container instanceof IFolder folder && !folder.exists()) {
			mkdirs(folder.getParent());
			folder.create(true, true, null);
		}
	}

	/**
	 * @param file 파일
	 * @param tab  보여 줄 탭
	 * @return 이 객체
	 * @throws CoreException 에디터를 열 수 없는 경우
	 */
	Workspace open(IFile file, int tab) throws CoreException {
		editor = (MarkdownMultiPageEditor) IDE.openEditor(page(), file, true);
		show(tab);
		return this;
	}

	/**
	 * @param tab 보여 줄 탭
	 */
	void show(int tab) {
		CTabFolder folder = folder();
		folder.setSelection(tab);
		Event event = new Event();
		event.item = folder.getItem(tab);
		folder.notifyListeners(SWT.Selection, event);
		if (tab != PREVIEW) {
			text().setFocus();
		}
		pump();
	}

	/** @return 에디터의 Source / Preview / Split 탭 */
	CTabFolder folder() {
		return find(text().getShell(), CTabFolder.class).stream()
				.filter(f -> f.getItemCount() == 3 && "Split".equals(f.getItem(SPLIT).getText())).findFirst().orElseThrow();
	}

	/** @return 활성 워크벤치 페이지 */
	static IWorkbenchPage page() {
		return PlatformUI.getWorkbench().getWorkbenchWindows()[0].getActivePage();
	}

	/** @return Source 의 텍스트 에디터 */
	ITextEditor source() {
		return editor.getAdapter(ITextEditor.class);
	}

	/** @return Source 의 텍스트 뷰어 */
	ISourceViewer viewer() {
		return (ISourceViewer) SourceScroll.viewer(source());
	}

	/** @return Source 의 텍스트 위젯 */
	StyledText text() {
		return viewer().getTextWidget();
	}

	/** @return 편집 중인 문서 */
	IDocument document() {
		return viewer().getDocument();
	}

	/**
	 * 문서에서 ‸ 로 표시한 자리에 커서를 두거나, 두 개면 그 사이를 고른다. 표시는 지운다.
	 *
	 * @param marked 표시가 있는 내용
	 */
	void setText(String marked) {
		int first = marked.indexOf('‸');
		int last = marked.lastIndexOf('‸');
		document().set(marked.replace("‸", ""));
		viewer().setSelectedRange(first, last > first ? last - first - 1 : 0);
		pump();
	}

	/** @return 커서(또는 선택 영역)를 ‸ 로 표시한 내용 */
	String marked() {
		Point range = viewer().getSelectedRange();
		StringBuilder text = new StringBuilder(document().get());
		if (range.y > 0) {
			text.insert(range.x + range.y, '‸');
		}
		return text.insert(range.x, '‸').toString();
	}

	/**
	 * @param command 실행할 명령 ID
	 * @throws Exception 명령을 실행할 수 없는 경우
	 */
	void run(String command) throws Exception {
		editor.getSite().getWorkbenchWindow().getWorkbench().getService(IHandlerService.class).executeCommand(command, null);
		pump();
	}

	/** @return 지금 보이는 미리보기 브라우저 (뷰어 로딩이 끝날 때까지 기다린다) */
	Browser browser() {
		Browser browser = find(text().getShell(), Browser.class).stream().filter(Control::isVisible).findFirst().orElseThrow();
		waitFor("viewer page", () -> Boolean.TRUE.equals(
				browser.evaluate("return typeof renderMarkdown === 'function' && sourceLineCount > 1;")));
		return browser;
	}

	/**
	 * @param what      기다리는 것 (실패 문구)
	 * @param condition 참이 될 때까지 기다릴 조건
	 */
	static void waitFor(String what, BooleanSupplier condition) {
		long end = System.currentTimeMillis() + TIMEOUT_MS;
		while (!condition.getAsBoolean()) {
			if (System.currentTimeMillis() > end) {
				throw new AssertionError("Timed out waiting for " + what);
			}
			pump();
			try {
				Thread.sleep(10);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
	}

	/** 밀린 UI 이벤트를 처리한다. */
	static void pump() {
		while (Display.getCurrent().readAndDispatch()) {
			// 남은 이벤트를 모두 처리한다
		}
	}

	/**
	 * @param <T>  컨트롤 종류
	 * @param root 찾기 시작할 컨트롤
	 * @param type 찾을 종류
	 * @return 찾은 컨트롤 목록
	 */
	static <T> List<T> find(Control root, Class<T> type) {
		List<T> found = new ArrayList<>();
		if (type.isInstance(root)) {
			found.add(type.cast(root));
		}
		if (root instanceof Composite composite) {
			for (Control child : composite.getChildren()) {
				found.addAll(find(child, type));
			}
		}
		return found;
	}

	@Override
	public void close() throws CoreException {
		page().closeAllEditors(false);
		pump();
		project.delete(true, true, null);
	}
}

package com.kcube.md.link;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.filesystem.EFS;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.texteditor.ITextEditor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.util.EditorInputs;

/**
 * Preview 나 Source 에서 클릭한 링크를 연다.
 * <ul>
 * <li>http(s)/mailto: 시스템 기본 프로그램(브라우저, 메일)으로 연다.</li>
 * <li>파일: Eclipse 에디터로 연다. 워크스페이스 안의 파일은 {@link IFile} 로, 밖의 파일은 파일 스토어로 연다.
 * {@code #제목} 조각이 있으면 그 헤딩으로, {@code #L10} 이면 해당 줄로 이동한다.</li>
 * <li>폴더: 시스템 파일 관리자로 연다.</li>
 * </ul>
 */
public final class LinkOpener {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(LinkOpener.class);

	/** 안내 대화상자 제목 */
	private static final String TITLE = "Markdown Link";

	private LinkOpener() {
	}

	/**
	 * 링크를 연다. UI 스레드에서 호출해야 한다.
	 *
	 * @param shell  오류 메시지를 띄울 셸
	 * @param target 링크 대상 (웹 주소나 파일)
	 */
	public static void open(Shell shell, LinkTarget target) {
		if (target.kind() == LinkTarget.Kind.WEB) {
			Program.launch(target.url());
			return;
		}
		if (target.kind() != LinkTarget.Kind.FILE) {
			if (_log.isInfoEnabled()) {
				_log.info("Ignored link that cannot be opened: {}", target.url());
			}
			return;
		}
		Path path = target.path();
		if (Files.isDirectory(path)) {
			Program.launch(path.toString());
			return;
		}
		if (!Files.isRegularFile(path)) {
			MessageDialog.openInformation(shell, TITLE, "File not found:\n" + path);
			return;
		}
		try {
			IEditorPart editor = openEditor(path);
			if (editor != null && !target.fragment().isEmpty()) {
				reveal(editor, target);
			}
		} catch (Exception e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to open link {}", target.url(), e);
			}
			MessageDialog.openError(shell, TITLE, "Cannot open link:\n" + target.url() + "\n\n" + e.getMessage());
		}
	}

	/**
	 * 파일을 기본 에디터로 연다. 워크스페이스에 연결된 파일이면 워크스페이스 리소스로 연다.
	 *
	 * @param file 로컬 파일
	 * @return 열린 에디터 (활성 페이지가 없으면 null)
	 * @throws Exception 에디터를 열 수 없을 때
	 */
	private static IEditorPart openEditor(Path file) throws Exception {
		IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
		IWorkbenchPage page = window == null ? null : window.getActivePage();
		if (page == null) {
			return null;
		}
		URI location = file.toUri();
		IFile[] files = ResourcesPlugin.getWorkspace().getRoot().findFilesForLocationURI(location);
		for (IFile candidate : files) {
			if (candidate.isAccessible()) {
				return IDE.openEditor(page, candidate);
			}
		}
		return IDE.openEditorOnFileStore(page, EFS.getStore(location));
	}

	/**
	 * 연 에디터에서 링크 조각이 가리키는 자리로 이동한다.
	 *
	 * @param editor 열린 에디터
	 * @param target 조각이 있는 링크 대상
	 */
	private static void reveal(IEditorPart editor, LinkTarget target) {
		if (editor instanceof AnchorRevealer revealer) {
			revealer.revealAnchor(target.fragment());
			return;
		}
		ITextEditor text = editor.getAdapter(ITextEditor.class);
		if (text != null) {
			reveal(text, target.fragment(), EditorInputs.isMarkdown(target.path()));
		}
	}

	/**
	 * 텍스트 에디터에서 링크 조각이 가리키는 줄을 선택한다. 찾지 못하면 아무 일도 하지 않는다.
	 *
	 * @param editor   텍스트 에디터
	 * @param fragment {@code #} 을 뺀 조각 (디코딩한 값)
	 * @param markdown Markdown 문서면 true (줄 번호뿐 아니라 헤딩 이름도 찾는다)
	 */
	public static void reveal(ITextEditor editor, String fragment, boolean markdown) {
		IDocument doc = editor.getDocumentProvider().getDocument(editor.getEditorInput());
		if (doc == null) {
			return;
		}
		int line = markdown ? new HeadingAnchors(doc.get()).line(fragment) : HeadingAnchors.lineNumber(fragment);
		if (line < 0) {
			return;
		}
		try {
			IRegion region = doc.getLineInformation(Math.min(line, doc.getNumberOfLines() - 1));
			editor.selectAndReveal(region.getOffset(), region.getLength());
		} catch (BadLocationException e) {
			if (_log.isDebugEnabled()) {
				_log.debug("Invalid link fragment {}", fragment, e);
			}
		}
	}
}

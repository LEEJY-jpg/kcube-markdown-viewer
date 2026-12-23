package com.kcube.md.export;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CompletionException;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.editor.MarkdownMultiPageEditor;
import com.kcube.md.util.EditorInputs;

/**
 * 활성 Markdown 에디터의 문서를 HTML 파일로 내보내는 명령. 저장할 위치를 묻고, 끝나면 결과를 열지 묻는다.
 */
public class ExportHtmlHandler extends AbstractHandler {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(ExportHtmlHandler.class);

	/** 대화상자 제목 */
	private static final String TITLE = "Export to HTML";

	/**
	 * 저장 위치를 고르게 한 뒤 내보낸다. 저장하지 않은 편집 내용도 포함한다.
	 *
	 * @param event 명령 실행 이벤트
	 * @return 항상 null
	 */
	@Override
	public Object execute(ExecutionEvent event) {
		if (!(HandlerUtil.getActiveEditor(event) instanceof MarkdownMultiPageEditor editor)) {
			return null;
		}
		Shell shell = editor.getSite().getShell();
		Path target = askTarget(shell, editor);
		if (target != null) {
			editor.exportHtml(target).whenComplete((path, error) -> {
				if (shell.isDisposed()) {
					return;
				}
				if (error == null) {
					refreshWorkspace(path);
					showDone(shell, path);
				} else {
					showError(shell, target, error);
				}
			});
		}
		return null;
	}

	/**
	 * 저장할 파일을 묻는다. 기본값은 md 파일과 같은 폴더의 같은 이름(.html)이다.
	 *
	 * @param shell  부모 셸
	 * @param editor 내보낼 에디터
	 * @return 저장할 파일. 취소하면 null
	 */
	private static Path askTarget(Shell shell, MarkdownMultiPageEditor editor) {
		FileDialog dialog = new FileDialog(shell, SWT.SAVE);
		dialog.setText(TITLE);
		dialog.setFilterExtensions(new String[] { "*.html" });
		dialog.setFilterNames(new String[] { "HTML (*.html)" });
		dialog.setOverwrite(true);
		Path source = EditorInputs.localPath(editor.getEditorInput());
		if (source != null && source.getParent() != null) {
			dialog.setFilterPath(source.getParent().toString());
		}
		dialog.setFileName(editor.getEditorInput().getName().replaceFirst("\\.[^.]*$", "") + ".html");
		String chosen = dialog.open();
		if (chosen == null) {
			return null;
		}
		String lower = chosen.toLowerCase(Locale.ROOT);
		if (lower.endsWith(".html") || lower.endsWith(".htm")) {
			return Path.of(chosen);
		}
		// 확장자를 붙인 이름은 대화상자가 덮어쓰기를 확인하지 않았으므로 직접 묻는다
		Path target = Path.of(chosen + ".html");
		boolean ok = !Files.exists(target)
				|| MessageDialog.openConfirm(shell, TITLE, "The file already exists. Overwrite it?\n" + target);
		return ok ? target : null;
	}

	/**
	 * 워크스페이스 안에 저장했으면 Project Explorer 에 바로 보이도록 새로 고친다.
	 *
	 * @param path 저장한 파일
	 */
	private static void refreshWorkspace(Path path) {
		for (IFile file : ResourcesPlugin.getWorkspace().getRoot().findFilesForLocationURI(path.toUri())) {
			try {
				file.refreshLocal(IResource.DEPTH_ZERO, null);
			} catch (CoreException e) {
				if (_log.isDebugEnabled()) {
					_log.debug("Failed to refresh {}", file, e);
				}
			}
		}
	}

	/**
	 * 저장한 위치를 알리고, 원하면 시스템 브라우저로 연다.
	 *
	 * @param shell 부모 셸
	 * @param path  저장한 파일
	 */
	private static void showDone(Shell shell, Path path) {
		int button = MessageDialog.open(MessageDialog.INFORMATION, shell, TITLE, "Exported to:\n" + path, SWT.NONE,
				"Open", "Close");
		if (button == 0) {
			Program.launch(path.toString());
		}
	}

	/**
	 * @param shell  부모 셸
	 * @param target 저장하려던 파일
	 * @param error  실패 원인
	 */
	private static void showError(Shell shell, Path target, Throwable error) {
		Throwable cause = error instanceof CompletionException && error.getCause() != null ? error.getCause() : error;
		if (_log.isErrorEnabled()) {
			_log.error("Failed to export {}", target, cause);
		}
		MessageDialog.openError(shell, TITLE, "Failed to export to:\n" + target + "\n\n" + cause.getMessage());
	}
}

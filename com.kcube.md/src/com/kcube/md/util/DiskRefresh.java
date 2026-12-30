package com.kcube.md.util;

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.ResourceUtil;
import org.eclipse.ui.texteditor.IDocumentProviderExtension3;
import org.eclipse.ui.texteditor.ITextEditor;

/**
 * 텍스트 에디터가 연 파일이 디스크에서 바뀌었는지 확인해 다시 읽는다 (F5). 저장하지 않은 변경은 덮어쓰지 않는다.
 */
public final class DiskRefresh {

	private DiskRefresh() {
	}

	/**
	 * 파일을 확인해 바뀌었으면 에디터가 다시 읽게 한다. UI 스레드에서 불러야 한다.
	 *
	 * @param editor 텍스트 에디터
	 * @param after  확인이 끝난 뒤 UI 스레드에서 실행할 동작. 그사이 에디터가 닫혔을 수 있다
	 */
	public static void run(ITextEditor editor, Runnable after) {
		IFile file = ResourceUtil.getFile(editor.getEditorInput());
		if (file == null) {
			reloadExternal(editor);
			after.run();
			return;
		}
		// 다른 작업이 작업 공간을 잠그고 있어도 화면이 멈추지 않게 백그라운드에서 확인한다. 바뀐 파일은 이클립스가 문서로
		// 다시 읽는다
		Display display = PlatformUI.getWorkbench().getDisplay();
		Job job = Job.create("Refreshing " + file.getName(), monitor -> {
			try {
				file.refreshLocal(IResource.DEPTH_ZERO, monitor);
			} finally {
				if (!display.isDisposed()) {
					display.asyncExec(after);
				}
			}
		});
		job.setRule(file.getWorkspace().getRuleFactory().refreshRule(file));
		job.schedule();
	}

	/**
	 * 작업 공간 밖의 파일이 디스크에서 바뀌었으면 다시 읽는다. 저장하지 않은 변경이 있거나 파일이 없으면 그대로 둔다.
	 *
	 * @param editor 텍스트 에디터
	 */
	private static void reloadExternal(ITextEditor editor) {
		IEditorInput input = editor.getEditorInput();
		Path path = EditorInputs.localPath(input);
		if (!editor.isDirty() && path != null && Files.exists(path)
				&& editor.getDocumentProvider() instanceof IDocumentProviderExtension3 provider
				&& !provider.isSynchronized(input)) {
			editor.doRevertToSaved();
		}
	}
}

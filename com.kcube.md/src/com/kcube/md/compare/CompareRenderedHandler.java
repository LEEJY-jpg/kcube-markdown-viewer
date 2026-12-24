package com.kcube.md.compare;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.handlers.HandlerUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.util.EditorInputs;

/**
 * 탐색기에서 고른 파일이나 활성 편집기의 파일을 렌더링 비교 편집기로 연다.
 */
public class CompareRenderedHandler extends AbstractHandler {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(CompareRenderedHandler.class);

	/**
	 * @param event 명령 실행 이벤트
	 * @return 항상 null
	 */
	@Override
	public Object execute(ExecutionEvent event) {
		IFile file = null;
		if (HandlerUtil.getCurrentSelection(event) instanceof IStructuredSelection selection) {
			file = Adapters.adapt(selection.getFirstElement(), IFile.class);
		}
		if (file == null) {
			IEditorPart editor = HandlerUtil.getActiveEditor(event);
			file = editor != null && editor.getEditorInput() instanceof IFileEditorInput input ? input.getFile() : null;
		}
		if (file == null || !EditorInputs.isMarkdown(file.getName())) {
			MessageDialog.openInformation(HandlerUtil.getActiveShell(event), "Compare with Git",
					"Open or select a Markdown file in the workspace.");
			return null;
		}
		try {
			IWorkbenchPage page = HandlerUtil.getActiveWorkbenchWindow(event).getActivePage();
			RenderedCompareInput input = new RenderedCompareInput(file);
			boolean open = page.findEditor(input) != null;
			IEditorPart part = page.openEditor(input, RenderedCompareEditor.ID);
			// 열려 있던 편집기는 그 사이의 커밋이 보이도록 이력을 다시 읽는다
			if (open && part instanceof RenderedCompareEditor compare) {
				compare.loadHistory();
			}
		} catch (PartInitException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to open the comparison of {}", file.getFullPath(), e);
			}
		}
		return null;
	}
}

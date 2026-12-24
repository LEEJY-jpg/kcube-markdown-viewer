package com.kcube.md.outline;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.ui.handlers.HandlerUtil;

import com.kcube.md.editor.MarkdownMultiPageEditor;

/**
 * 활성 Markdown 에디터의 Quick Outline 을 여는 명령.
 */
public class QuickOutlineHandler extends AbstractHandler {

	/**
	 * @param event 명령 실행 이벤트
	 * @return 항상 null
	 */
	@Override
	public Object execute(ExecutionEvent event) {
		if (HandlerUtil.getActiveEditor(event) instanceof MarkdownMultiPageEditor editor) {
			editor.openQuickOutline();
		}
		return null;
	}
}

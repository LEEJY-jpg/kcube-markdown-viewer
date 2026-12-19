package com.kcube.md.preview;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.ui.ISources;
import org.eclipse.ui.handlers.HandlerUtil;

/**
 * 미리보기에 포커스가 있을 때 Eclipse 의 글꼴 확대/축소 명령(Zoom In/Out)을 미리보기 확대/축소로 바꾼다.
 * <p>
 * Split 탭에서는 텍스트 에디터 단축키가 살아 있어 Ctrl/Cmd +/- 를 Eclipse 가 먼저 가져가므로 필요하다.
 */
public class PreviewZoomHandler extends AbstractHandler {

	/** Eclipse 텍스트 에디터의 확대 명령 ID */
	private static final String ZOOM_IN = "org.eclipse.ui.edit.text.zoomIn";

	/**
	 * 포커스를 가진 미리보기를 한 단계 확대/축소한다.
	 *
	 * @param event 명령 실행 이벤트
	 * @return 항상 null
	 */
	@Override
	public Object execute(ExecutionEvent event) {
		MarkdownBrowser browser = MarkdownBrowser.of(HandlerUtil.getVariable(event, ISources.ACTIVE_FOCUS_CONTROL_NAME));
		if (browser != null) {
			browser.stepZoom(ZOOM_IN.equals(event.getCommand().getId()) ? 1 : -1);
		}
		return null;
	}
}

package com.kcube.md.link;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.Region;
import org.eclipse.jface.text.hyperlink.IHyperlink;
import org.eclipse.jface.text.hyperlink.IHyperlinkDetector;
import org.eclipse.ui.texteditor.ITextEditor;

import com.kcube.md.util.EditorInputs;

/**
 * Source 에서 Ctrl/Cmd 를 누른 채 Markdown 링크를 클릭하면 열리게 한다. 표시 글과 주소 어디를 클릭해도 된다.
 */
public final class MarkdownLinkDetector implements IHyperlinkDetector {

	/** 링크가 있는 텍스트 에디터 */
	private final ITextEditor _editor;

	/**
	 * @param editor 텍스트 에디터
	 */
	public MarkdownLinkDetector(ITextEditor editor) {
		_editor = editor;
	}

	/**
	 * @param viewer  텍스트 뷰어
	 * @param region  마우스가 있는 위치
	 * @param several 여러 개를 돌려줘도 되면 true
	 * @return 그 자리의 링크. 없거나 열 수 없는 주소면 null
	 */
	@Override
	public IHyperlink[] detectHyperlinks(ITextViewer viewer, IRegion region, boolean several) {
		IDocument document = viewer.getDocument();
		if (document == null || region == null) {
			return null;
		}
		try {
			IRegion line = document.getLineInformationOfOffset(region.getOffset());
			String text = document.get(line.getOffset(), line.getLength());
			if (!text.contains("](") && !text.contains("]:")) {
				return null;
			}
		} catch (BadLocationException e) {
			return null;
		}
		MarkdownLink found = null;
		for (MarkdownLink link : LinkScanner.scan(document.get())) {
			// 이미지에 건 링크([![글](그림)](주소))처럼 겹쳐 있으면 안쪽 것을 고른다
			if (link.contains(region.getOffset()) && (found == null || link.length() < found.length())) {
				found = link;
			}
		}
		if (found == null) {
			return null;
		}
		LinkTarget target = LinkTarget.of(EditorInputs.folder(_editor.getEditorInput()), found.target());
		// 웹 주소 위에서는 이클립스가 이미 같은 링크를 보여 준다
		boolean duplicate = target.kind() == LinkTarget.Kind.WEB && found.targetContains(region.getOffset());
		return target.kind() == LinkTarget.Kind.OTHER || duplicate ? null
				: new IHyperlink[] { new Link(new Region(found.offset(), found.length()), target) };
	}

	/**
	 * 클릭할 수 있는 링크.
	 */
	private final class Link implements IHyperlink {

		/** 밑줄을 그을 범위 */
		private final IRegion _region;

		/** 링크 대상 */
		private final LinkTarget _target;

		/**
		 * @param region 밑줄을 그을 범위
		 * @param target 링크 대상
		 */
		Link(IRegion region, LinkTarget target) {
			_region = region;
			_target = target;
		}

		/**
		 * @return 밑줄을 그을 범위
		 */
		@Override
		public IRegion getHyperlinkRegion() {
			return _region;
		}

		/**
		 * @return 링크 종류 이름 (쓰지 않으므로 null)
		 */
		@Override
		public String getTypeLabel() {
			return null;
		}

		/**
		 * @return 링크가 여럿일 때 목록에 보여 줄 글
		 */
		@Override
		public String getHyperlinkText() {
			return "Open " + _target.url();
		}

		/**
		 * 링크를 연다. 같은 문서 안의 링크면 이 에디터에서 이동한다.
		 */
		@Override
		public void open() {
			if (_target.kind() == LinkTarget.Kind.ANCHOR) {
				LinkOpener.reveal(_editor, _target.fragment(), true);
			} else {
				LinkOpener.open(_editor.getSite().getShell(), _target);
			}
		}
	}
}

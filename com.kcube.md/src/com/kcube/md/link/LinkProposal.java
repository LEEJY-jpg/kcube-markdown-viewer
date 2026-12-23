package com.kcube.md.link;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.ITextOperationTarget;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.contentassist.ICompletionProposal;
import org.eclipse.jface.text.contentassist.IContextInformation;
import org.eclipse.jface.text.source.ISourceViewer;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 링크 주소 제안 하나. 폴더를 고르면 그 안의 파일을 이어서 제안한다.
 * <p>
 * 확장 인터페이스를 구현하지 않으므로, 글자를 더 입력할 때마다 {@link LinkCompletion} 이 목록을 새로 계산한다.
 */
final class LinkProposal implements ICompletionProposal {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(LinkProposal.class);

	/** 텍스트 뷰어 */
	private final ITextViewer _viewer;

	/** 바꿀 범위의 시작 위치 */
	private final int _offset;

	/** 바꿀 범위의 길이 */
	private final int _length;

	/** 넣을 글 */
	private final String _replacement;

	/** 목록에 보여 줄 글 */
	private final String _display;

	/** 아이콘 (없으면 null) */
	private final Image _image;

	/** 넣은 뒤 제안을 이어서 띄울지 여부 */
	private final boolean _continues;

	/**
	 * @param viewer      텍스트 뷰어
	 * @param offset      바꿀 범위의 시작 위치
	 * @param length      바꿀 범위의 길이
	 * @param replacement 넣을 글
	 * @param display     목록에 보여 줄 글
	 * @param image       아이콘 (없으면 null)
	 * @param continues   넣은 뒤 제안을 이어서 띄우면 true
	 */
	LinkProposal(ITextViewer viewer, int offset, int length, String replacement, String display, Image image,
			boolean continues) {
		_viewer = viewer;
		_offset = offset;
		_length = length;
		_replacement = replacement;
		_display = display;
		_image = image;
		_continues = continues;
	}

	/**
	 * @param document 바꿀 문서
	 */
	@Override
	public void apply(IDocument document) {
		try {
			document.replace(_offset, _length, _replacement);
		} catch (BadLocationException e) {
			if (_log.isDebugEnabled()) {
				_log.debug("Failed to insert link {}", _replacement, e);
			}
			return;
		}
		if (_continues && _viewer instanceof ITextOperationTarget target) {
			_viewer.getTextWidget().getDisplay().asyncExec(() -> {
				if (_viewer.getTextWidget() != null && !_viewer.getTextWidget().isDisposed()
						&& target.canDoOperation(ISourceViewer.CONTENTASSIST_PROPOSALS)) {
					target.doOperation(ISourceViewer.CONTENTASSIST_PROPOSALS);
				}
			});
		}
	}

	/**
	 * @param document 문서
	 * @return 넣은 뒤의 커서 위치
	 */
	@Override
	public Point getSelection(IDocument document) {
		return new Point(_offset + _replacement.length(), 0);
	}

	/**
	 * @return null (덧붙일 설명이 없다)
	 */
	@Override
	public String getAdditionalProposalInfo() {
		return null;
	}

	/**
	 * @return 목록에 보여 줄 글
	 */
	@Override
	public String getDisplayString() {
		return _display;
	}

	/**
	 * @return 아이콘 (없으면 null)
	 */
	@Override
	public Image getImage() {
		return _image;
	}

	/**
	 * @return null (쓰지 않는다)
	 */
	@Override
	public IContextInformation getContextInformation() {
		return null;
	}
}

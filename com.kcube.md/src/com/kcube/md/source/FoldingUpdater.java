package com.kcube.md.source;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentListener;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.ITextInputListener;
import org.eclipse.jface.text.Position;
import org.eclipse.jface.text.source.Annotation;
import org.eclipse.jface.text.source.projection.IProjectionListener;
import org.eclipse.jface.text.source.projection.ProjectionAnnotation;
import org.eclipse.jface.text.source.projection.ProjectionAnnotationModel;
import org.eclipse.jface.text.source.projection.ProjectionViewer;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Source 의 접기 표시를 문서에 맞춘다. 접어 둔 상태는 그 범위의 첫 줄이 남아 있는 동안 이어진다.
 */
public final class FoldingUpdater {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(FoldingUpdater.class);

	/** 문서 변경 후 다시 찾기까지의 지연(ms) */
	private static final int DELAY_MS = 400;

	/** Source 의 텍스트 뷰어 */
	private final ProjectionViewer _viewer;

	/** 예약된 갱신 작업 */
	private final Runnable _updateTask = this::update;

	/** 문서 변경을 감지해 갱신을 예약하는 리스너 */
	private final IDocumentListener _documentListener = new IDocumentListener() {
		@Override
		public void documentAboutToBeChanged(DocumentEvent event) {
			// nothing to do
		}

		@Override
		public void documentChanged(DocumentEvent event) {
			schedule(DELAY_MS);
		}
	};

	/**
	 * 뷰어에 연결한다. 연결은 뷰어와 함께 해제된다.
	 *
	 * @param viewer Source 의 텍스트 뷰어
	 */
	public FoldingUpdater(ProjectionViewer viewer) {
		_viewer = viewer;
		viewer.addProjectionListener(new IProjectionListener() {
			@Override
			public void projectionEnabled() {
				schedule(0);
			}

			@Override
			public void projectionDisabled() {
				// 접기 모델이 함께 없어진다
			}
		});
		viewer.addTextInputListener(new ITextInputListener() {
			@Override
			public void inputDocumentAboutToBeChanged(IDocument oldInput, IDocument newInput) {
				if (oldInput != null) {
					oldInput.removeDocumentListener(_documentListener);
				}
			}

			@Override
			public void inputDocumentChanged(IDocument oldInput, IDocument newInput) {
				listen(newInput);
			}
		});
		listen(viewer.getDocument());
	}

	/**
	 * @param document 지켜볼 문서 (null 허용)
	 */
	private void listen(IDocument document) {
		if (document != null) {
			document.addDocumentListener(_documentListener);
			schedule(0);
		}
	}

	/**
	 * @param delayMs 갱신까지의 지연(ms)
	 */
	private void schedule(int delayMs) {
		if (_viewer.getTextWidget() != null && !_viewer.getTextWidget().isDisposed()) {
			Display display = _viewer.getTextWidget().getDisplay();
			display.timerExec(-1, _updateTask);
			display.timerExec(delayMs, _updateTask);
		}
	}

	/**
	 * 지금 내용에서 접을 범위를 찾아 표시를 맞춘다. 같은 줄에서 시작하는 표시는 지우지 않고 길이만 바꿔 접힌 상태를 지킨다.
	 */
	private void update() {
		ProjectionAnnotationModel model = _viewer.getTextWidget() == null || _viewer.getTextWidget().isDisposed() ? null
				: _viewer.getProjectionAnnotationModel();
		IDocument document = _viewer.getDocument();
		if (model == null || document == null) {
			return;
		}
		try {
			TreeMap<Integer, Integer> folds = Folds.find(lines(document));
			List<Annotation> deleted = new ArrayList<>();
			List<Annotation> modified = new ArrayList<>();
			for (Iterator<Annotation> it = model.getAnnotationIterator(); it.hasNext();) {
				Annotation annotation = it.next();
				Position position = model.getPosition(annotation);
				if (position == null || position.isDeleted()) {
					deleted.add(annotation);
					continue;
				}
				int line = document.getLineOfOffset(position.getOffset());
				Integer last = folds.remove(line);
				if (last == null) {
					deleted.add(annotation);
					continue;
				}
				Position wanted = position(document, line, last);
				if (!wanted.equals(position)) {
					position.setOffset(wanted.getOffset());
					position.setLength(wanted.getLength());
					modified.add(annotation);
				}
			}
			Map<Annotation, Position> added = new HashMap<>();
			for (Map.Entry<Integer, Integer> fold : folds.entrySet()) {
				added.put(new ProjectionAnnotation(), position(document, fold.getKey(), fold.getValue()));
			}
			if (!deleted.isEmpty() || !added.isEmpty() || !modified.isEmpty()) {
				model.modifyAnnotations(deleted.toArray(Annotation[]::new), added, modified.toArray(Annotation[]::new));
			}
		} catch (BadLocationException e) {
			if (_log.isDebugEnabled()) {
				_log.debug("Failed to update folding", e);
			}
		}
	}

	/**
	 * @param document 문서
	 * @return 문서의 줄 목록 (줄바꿈 문자 제외)
	 * @throws BadLocationException 읽는 동안 문서가 바뀐 경우
	 */
	private static List<String> lines(IDocument document) throws BadLocationException {
		List<String> lines = new ArrayList<>(document.getNumberOfLines());
		for (int i = 0; i < document.getNumberOfLines(); i++) {
			IRegion region = document.getLineInformation(i);
			lines.add(document.get(region.getOffset(), region.getLength()));
		}
		return lines;
	}

	/**
	 * @param document 문서
	 * @param first    첫 줄 번호
	 * @param last     마지막 줄 번호
	 * @return 첫 줄 처음부터 마지막 줄의 줄바꿈까지
	 * @throws BadLocationException 줄이 문서를 벗어난 경우
	 */
	private static Position position(IDocument document, int first, int last) throws BadLocationException {
		int start = document.getLineOffset(first);
		return new Position(start, document.getLineOffset(last) + document.getLineLength(last) - start);
	}
}

package com.kcube.md.link;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentListener;
import org.eclipse.jface.text.ITextInputListener;
import org.eclipse.jface.text.Position;
import org.eclipse.jface.text.source.Annotation;
import org.eclipse.jface.text.source.IAnnotationModel;
import org.eclipse.jface.text.source.IAnnotationModelExtension;
import org.eclipse.jface.text.source.ISourceViewer;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.texteditor.ITextEditor;

import com.kcube.md.util.EditorInputs;

/**
 * Source 에서 깨진 링크(없는 파일, 없는 헤딩)에 경고 밑줄을 긋는다. 문서가 바뀌면 잠시 뒤 다시 확인한다.
 * <p>
 * 파일을 확인하는 일은 백그라운드에서 하고, 그사이 문서가 또 바뀌었으면 결과를 버린다.
 */
public final class BrokenLinkMarker {

	/** 경고 표시 종류 (plugin.xml 에 정의) */
	public static final String ANNOTATION_TYPE = "com.kcube.md.brokenLink";

	/** 문서 변경 후 확인까지의 지연(ms) */
	private static final int DELAY_MS = 700;

	/** 텍스트 에디터 */
	private final ITextEditor _editor;

	/** 에디터의 텍스트 뷰어 */
	private final ISourceViewer _viewer;

	/** 요청 번호. 확인하는 사이 새 요청이 생기면 앞의 결과를 버린다 (UI 스레드에서만 쓴다) */
	private int _request;

	/** 예약된 확인 작업 */
	private final Runnable _checkTask = this::check;

	/** 문서 변경을 감지해 확인을 예약하는 리스너 */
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
	 * 깨진 링크 하나.
	 *
	 * @param link   링크
	 * @param reason 깨진 이유
	 */
	private record Broken(MarkdownLink link, String reason) {
	}

	/**
	 * 뷰어에 연결하고 첫 확인을 예약한다. 연결은 뷰어와 함께 해제된다.
	 *
	 * @param editor 텍스트 에디터
	 * @param viewer 에디터의 텍스트 뷰어
	 */
	public BrokenLinkMarker(ITextEditor editor, ISourceViewer viewer) {
		_editor = editor;
		_viewer = viewer;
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
	 * 링크된 파일이 바뀌었을 수 있을 때 다시 확인한다.
	 */
	public void recheck() {
		schedule(0);
	}

	/**
	 * @param delayMs 확인까지의 지연(ms)
	 */
	private void schedule(int delayMs) {
		if (_viewer.getTextWidget() == null || _viewer.getTextWidget().isDisposed()) {
			return;
		}
		_request++;
		Display display = _viewer.getTextWidget().getDisplay();
		display.timerExec(-1, _checkTask);
		display.timerExec(delayMs, _checkTask);
	}

	/**
	 * 지금 내용을 백그라운드에서 확인하고, 끝나면 표시를 바꾼다.
	 */
	private void check() {
		if (_viewer.getTextWidget() == null || _viewer.getTextWidget().isDisposed() || _viewer.getDocument() == null) {
			return;
		}
		int request = _request;
		String text = _viewer.getDocument().get();
		Path folder = EditorInputs.folder(_editor.getEditorInput());
		Display display = _viewer.getTextWidget().getDisplay();
		Job job = Job.createSystem("Check Markdown links", monitor -> {
			List<Broken> broken = find(text, folder);
			if (!display.isDisposed()) {
				display.asyncExec(() -> {
					if (request == _request) {
						show(broken);
					}
				});
			}
		});
		job.schedule();
	}

	/**
	 * @param text   Markdown 원문
	 * @param folder 문서의 폴더 (모르면 null)
	 * @return 깨진 링크 목록
	 */
	private static List<Broken> find(String text, Path folder) {
		List<Broken> broken = new ArrayList<>();
		HeadingAnchors own = null;
		for (MarkdownLink link : LinkScanner.scan(text)) {
			LinkTarget target = LinkTarget.of(folder, link.target());
			if (own == null && target.kind() == LinkTarget.Kind.ANCHOR) {
				own = new HeadingAnchors(text);
			}
			String reason = LinkChecker.problem(target, own);
			if (reason != null) {
				broken.add(new Broken(link, reason));
			}
		}
		return broken;
	}

	/**
	 * 깨진 링크 표시를 새 결과로 바꾼다.
	 *
	 * @param broken 깨진 링크 목록
	 */
	private void show(List<Broken> broken) {
		IAnnotationModel model = _viewer.getAnnotationModel();
		if (!(model instanceof IAnnotationModelExtension extension)) {
			return;
		}
		List<Annotation> old = new ArrayList<>();
		for (Iterator<Annotation> it = model.getAnnotationIterator(); it.hasNext();) {
			Annotation annotation = it.next();
			if (ANNOTATION_TYPE.equals(annotation.getType())) {
				old.add(annotation);
			}
		}
		if (old.isEmpty() && broken.isEmpty()) {
			return;
		}
		Map<Annotation, Position> added = new HashMap<>();
		for (Broken item : broken) {
			added.put(new Annotation(ANNOTATION_TYPE, false, item.reason()),
					new Position(item.link().targetOffset(), item.link().targetLength()));
		}
		extension.replaceAnnotations(old.toArray(Annotation[]::new), added);
	}
}

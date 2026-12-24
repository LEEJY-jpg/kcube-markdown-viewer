package com.kcube.md.compare;

import java.io.IOException;
import java.io.InputStream;
import java.text.DateFormat;
import java.util.Date;

import org.eclipse.core.filebuffers.FileBuffers;
import org.eclipse.core.filebuffers.ITextFileBuffer;
import org.eclipse.core.filebuffers.LocationKind;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.team.core.history.IFileRevision;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorSite;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.part.FileEditorInput;
import org.eclipse.ui.part.EditorPart;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.link.LinkChecker;
import com.kcube.md.preview.MarkdownBrowser;
import com.kcube.md.util.EditorInputs;

/**
 * 고른 커밋의 문서와 지금 문서(저장하지 않은 변경 포함)를 렌더링한 모양으로 비교해 보여 주는 읽기 전용 편집기.
 */
public class RenderedCompareEditor extends EditorPart {

	/** plugin.xml 의 편집기 ID */
	public static final String ID = "com.kcube.md.compareEditor";

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(RenderedCompareEditor.class);

	/** 비교 기준을 고르는 목록 */
	private Combo _bases;

	/** 안내 문구 */
	private Label _message;

	/** 비교를 보여 주는 브라우저 */
	private MarkdownBrowser _browser;

	/** 새것부터의 커밋 이력 */
	private IFileRevision[] _revisions = {};

	/** 고른 커밋의 내용 (아직 없으면 null) */
	private String _base;

	/** 늦게 도착한 이전 선택의 결과를 버리기 위한 번호 */
	private int _request;

	@Override
	public void init(IEditorSite site, IEditorInput input) throws PartInitException {
		if (!(input instanceof RenderedCompareInput)) {
			throw new PartInitException("Unsupported editor input: " + input.getClass().getName());
		}
		setSite(site);
		setInput(input);
		setPartName(input.getName());
	}

	/** @return 비교하는 파일 */
	private IFile file() {
		return ((RenderedCompareInput) getEditorInput()).file();
	}

	@Override
	public void createPartControl(Composite parent) {
		parent.setLayout(new GridLayout(2, false));
		new Label(parent, SWT.NONE).setText("Compare with:");
		_bases = new Combo(parent, SWT.READ_ONLY);
		_bases.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		_bases.addSelectionListener(SelectionListener.widgetSelectedAdapter(e -> select(_bases.getSelectionIndex())));
		_message = new Label(parent, SWT.WRAP);
		_message.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 2, 1));
		message("Reading the history...");
		Composite page = new Composite(parent, SWT.NONE);
		page.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true, 2, 1));
		page.setLayout(new FillLayout());
		_browser = new MarkdownBrowser(page);
		loadHistory();
	}

	/**
	 * @param text 안내 문구 (null 이면 줄을 감춘다)
	 */
	private void message(String text) {
		_message.setText(text == null ? "" : text);
		GridData data = (GridData) _message.getLayoutData();
		data.exclude = text == null;
		_message.setVisible(text != null);
		_message.getParent().layout();
	}

	/** 커밋 이력을 (다시) 읽고 가장 최근 커밋과 비교한다. */
	void loadHistory() {
		IFile file = file();
		run("Reading the history of " + file.getName(), monitor -> {
			IFileRevision[] revisions = GitHistory.revisions(file, monitor);
			return () -> {
				_revisions = revisions;
				_bases.removeAll();
				for (IFileRevision revision : revisions) {
					_bases.add(label(revision));
				}
				if (revisions.length == 0) {
					message("No Git history. Check that the project is shared with Git and the file has been committed.");
					_browser.render(current(), EditorInputs.baseUri(new FileEditorInput(file)));
				} else {
					_bases.select(0);
					select(0);
				}
			};
		});
	}

	/**
	 * @param revision 커밋
	 * @return 목록에 보일 글
	 */
	private static String label(IFileRevision revision) {
		String id = String.valueOf(revision.getContentIdentifier());
		String comment = revision.getComment() == null ? "" : revision.getComment().strip().lines().findFirst().orElse("");
		return id.substring(0, Math.min(id.length(), 7)) + "  "
				+ DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(revision.getTimestamp()))
				+ "  " + revision.getAuthor() + "  " + comment;
	}

	/**
	 * @param index 비교할 커밋의 순번
	 */
	private void select(int index) {
		if (index < 0 || index >= _revisions.length) {
			return;
		}
		IFileRevision revision = _revisions[index];
		IFile file = file();
		run("Reading " + file.getName(), monitor -> {
			String text = GitHistory.text(revision, file.getCharset(), monitor);
			return () -> {
				_base = text;
				message(null);
				refresh();
			};
		});
	}

	/** 고른 커밋과 지금 내용을 다시 비교한다. 내용이 그대로면 브라우저는 다시 그리지 않는다. */
	private void refresh() {
		if (_base != null) {
			_browser.renderDiff(_base, current(), EditorInputs.baseUri(new FileEditorInput(file())));
		}
	}

	/** @return 지금 내용. 에디터에 열려 있으면 저장하지 않은 내용 */
	private String current() {
		ITextFileBuffer buffer = FileBuffers.getTextFileBufferManager().getTextFileBuffer(file().getFullPath(),
				LocationKind.IFILE);
		if (buffer != null) {
			return buffer.getDocument().get();
		}
		try (InputStream in = file().getContents(true)) {
			return LinkChecker.stripBom(new String(in.readAllBytes(), file().getCharset()));
		} catch (CoreException | IOException e) {
			if (_log.isWarnEnabled()) {
				_log.warn("Failed to read {}", file().getFullPath(), e);
			}
			return "";
		}
	}

	/**
	 * 백그라운드에서 읽고 결과를 UI 에 반영하는 일.
	 */
	@FunctionalInterface
	private interface Loader {

		/**
		 * @param monitor 진행 상황
		 * @return UI 스레드에서 할 일
		 * @throws CoreException 읽을 수 없는 경우
		 * @throws IOException   읽을 수 없는 경우
		 */
		Runnable load(IProgressMonitor monitor) throws CoreException, IOException;
	}

	/**
	 * @param name   작업 이름
	 * @param loader 할 일
	 */
	private void run(String name, Loader loader) {
		int request = ++_request;
		Display display = getSite().getShell().getDisplay();
		Job.create(name, monitor -> {
			Runnable update;
			try {
				update = loader.load(monitor);
			} catch (CoreException | IOException e) {
				if (_log.isWarnEnabled()) {
					_log.warn("Failed to read the history", e);
				}
				update = () -> message("Failed to read the history: " + e.getMessage());
			}
			Runnable task = update;
			display.asyncExec(() -> {
				if (request == _request && !_bases.isDisposed()) {
					task.run();
				}
			});
			return Status.OK_STATUS;
		}).schedule();
	}

	@Override
	public void setFocus() {
		refresh();
		_browser.setFocus();
	}

	@Override
	public void doSave(IProgressMonitor monitor) {
		// 읽기 전용
	}

	@Override
	public void doSaveAs() {
		// 읽기 전용
	}

	@Override
	public boolean isDirty() {
		return false;
	}

	@Override
	public boolean isSaveAsAllowed() {
		return false;
	}
}

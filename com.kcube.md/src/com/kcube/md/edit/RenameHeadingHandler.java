package com.kcube.md.edit;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.filebuffers.FileBuffers;
import org.eclipse.core.filebuffers.ITextFileBuffer;
import org.eclipse.core.filebuffers.ITextFileBufferManager;
import org.eclipse.core.filebuffers.LocationKind;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.texteditor.ITextEditor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.link.HeadingAnchors;
import com.kcube.md.link.HeadingRename;
import com.kcube.md.link.LinkChecker;
import com.kcube.md.link.ProjectLinkCheck;

/**
 * 커서가 있는 헤딩의 이름을 바꾸고, 이 문서와 다른 문서의 {@code #앵커} 링크를 함께 고치는 명령.
 */
public class RenameHeadingHandler extends AbstractHandler {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(RenameHeadingHandler.class);

	/** 대화상자 제목 */
	private static final String TITLE = "Rename Heading";

	/**
	 * @param event 명령 실행 이벤트
	 * @return 항상 null
	 */
	@Override
	public Object execute(ExecutionEvent event) {
		ITextEditor editor = SourceEdits.textEditor(event);
		IDocument document = SourceEdits.document(editor);
		if (document == null || !(editor.getSelectionProvider().getSelection() instanceof ITextSelection selection)) {
			return null;
		}
		String markdown = document.get();
		HeadingAnchors.Anchor heading = HeadingRename.headingAt(markdown, selection.getStartLine());
		if (heading == null) {
			SourceEdits.status(editor, "Place the cursor on a heading.");
			return null;
		}
		Shell shell = editor.getSite().getShell();
		InputDialog dialog = new InputDialog(shell, TITLE, "New heading text:", heading.source(),
				text -> text.isBlank() ? "Enter the heading text." : null);
		if (dialog.open() != Window.OK || dialog.getValue().strip().equals(heading.source())) {
			return null;
		}
		HeadingRename.Plan plan = HeadingRename.plan(markdown, heading, dialog.getValue());
		if (plan == null) {
			SourceEdits.status(editor, "This heading cannot be renamed automatically.");
			return null;
		}
		try {
			rename(editor, document, plan, shell);
		} catch (BadLocationException | CoreException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to rename the heading", e);
			}
			MessageDialog.openError(shell, TITLE, "Failed to update the links: " + e.getMessage());
		}
		return null;
	}

	/**
	 * @param editor   텍스트 에디터
	 * @param document 편집 중인 문서
	 * @param plan     바꿀 내용
	 * @param shell    확인을 물을 창
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 * @throws CoreException        다른 파일을 고칠 수 없는 경우
	 */
	private static void rename(ITextEditor editor, IDocument document, HeadingRename.Plan plan, Shell shell)
			throws BadLocationException, CoreException {
		IFile current = editor.getEditorInput() instanceof IFileEditorInput input ? input.getFile() : null;
		Path path = current == null ? null : path(current);
		Map<IFile, Integer> others = path == null || plan.anchors().isEmpty() ? Map.of() : others(current, path, plan);
		if (!others.isEmpty()) {
			int links = others.values().stream().mapToInt(Integer::intValue).sum();
			if (!MessageDialog.openConfirm(shell, TITLE, "This also updates " + links + " link(s) in " + others.size()
					+ " other file(s). Undo does not revert the other files.")) {
				return;
			}
			IFile[] files = others.keySet().toArray(IFile[]::new);
			if (!ResourcesPlugin.getWorkspace().validateEdit(files, shell).isOK()) {
				return;
			}
		}
		List<HeadingRename.Edit> edits = new ArrayList<>(
				HeadingRename.linkEdits(document.get(), path, path, plan.anchors()));
		edits.add(plan.heading());
		if (!SourceEdits.apply(editor, target -> replace(target, edits))) {
			return;
		}
		for (IFile file : others.keySet()) {
			update(file, path, plan);
		}
		SourceEdits.status(editor, "Heading renamed.");
	}

	/**
	 * @param current 헤딩을 바꾼 파일
	 * @param path    그 파일의 위치
	 * @param plan    바꿀 내용
	 * @return 고칠 링크가 있는 다른 파일과 링크 수
	 * @throws CoreException 파일 목록을 읽을 수 없는 경우
	 */
	private static Map<IFile, Integer> others(IFile current, Path path, HeadingRename.Plan plan) throws CoreException {
		Set<IFile> files = new LinkedHashSet<>();
		for (IProject project : ResourcesPlugin.getWorkspace().getRoot().getProjects()) {
			ProjectLinkCheck.collect(project, files);
		}
		Map<IFile, Integer> found = new LinkedHashMap<>();
		Set<Path> seen = new java.util.HashSet<>();
		seen.add(path);
		for (IFile file : files) {
			Path other = path(file);
			if (other == null || !seen.add(other)) {
				continue;
			}
			int count = HeadingRename.linkEdits(text(file), other, path, plan.anchors()).size();
			if (count > 0) {
				found.put(file, count);
			}
		}
		return found;
	}

	/**
	 * @param file Markdown 파일
	 * @return 지금 내용 (에디터에 열려 있으면 저장하지 않은 내용). 읽을 수 없으면 빈 문자열
	 */
	private static String text(IFile file) {
		ITextFileBuffer buffer = FileBuffers.getTextFileBufferManager().getTextFileBuffer(file.getFullPath(),
				LocationKind.IFILE);
		if (buffer != null) {
			return buffer.getDocument().get();
		}
		try (InputStream in = file.getContents(true)) {
			return LinkChecker.stripBom(new String(in.readAllBytes(), file.getCharset()));
		} catch (CoreException | IOException e) {
			if (_log.isWarnEnabled()) {
				_log.warn("Failed to read {}", file.getFullPath(), e);
			}
			return "";
		}
	}

	/**
	 * 다른 파일의 링크를 고친다. 저장하지 않은 변경이 있는 파일은 저장하지 않고 남긴다.
	 *
	 * @param file    고칠 파일
	 * @param renamed 헤딩을 바꾼 파일의 위치
	 * @param plan    바꿀 내용
	 * @throws CoreException        파일을 열거나 저장할 수 없는 경우
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static void update(IFile file, Path renamed, HeadingRename.Plan plan)
			throws CoreException, BadLocationException {
		ITextFileBufferManager manager = FileBuffers.getTextFileBufferManager();
		manager.connect(file.getFullPath(), LocationKind.IFILE, null);
		try {
			ITextFileBuffer buffer = manager.getTextFileBuffer(file.getFullPath(), LocationKind.IFILE);
			boolean dirty = buffer.isDirty();
			replace(buffer.getDocument(),
					HeadingRename.linkEdits(buffer.getDocument().get(), path(file), renamed, plan.anchors()));
			if (!dirty) {
				buffer.commit(null, false);
			}
		} finally {
			manager.disconnect(file.getFullPath(), LocationKind.IFILE, null);
		}
	}

	/**
	 * @param document 문서
	 * @param edits    겹치지 않는 고칠 자리
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static void replace(IDocument document, List<HeadingRename.Edit> edits) throws BadLocationException {
		for (HeadingRename.Edit edit : edits.stream()
				.sorted(Comparator.comparingInt(HeadingRename.Edit::offset).reversed()).toList()) {
			document.replace(edit.offset(), edit.length(), edit.text());
		}
	}

	/**
	 * @param file 파일
	 * @return 파일 시스템의 위치. 로컬 파일이 아니면 null
	 */
	private static Path path(IFile file) {
		return file.getLocation() == null ? null : file.getLocation().toFile().toPath().normalize();
	}
}

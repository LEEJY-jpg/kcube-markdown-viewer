package com.kcube.md.edit;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.ITextViewerExtension5;
import org.eclipse.jface.text.TextUtilities;
import org.eclipse.swt.SWT;
import org.eclipse.swt.SWTException;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.DropTarget;
import org.eclipse.swt.dnd.FileTransfer;
import org.eclipse.swt.dnd.ImageTransfer;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.graphics.ImageData;
import org.eclipse.swt.graphics.ImageLoader;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Listener;
import org.eclipse.ui.texteditor.ITextEditor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.util.EditorInputs;
import com.kcube.md.util.SourceScroll;

/**
 * Source 에 붙여 넣거나 끌어다 놓은 것을 알맞은 Markdown 으로 바꾼다.
 * <ul>
 * <li>이미지(화면 갈무리, 이미지 파일) → 파일로 저장하고 이미지 문법</li>
 * <li>글자를 고른 채 붙여 넣은 웹 주소 → 링크</li>
 * <li>스프레드시트에서 복사한 셀 → 표</li>
 * </ul>
 * 바꿀 것이 없으면 아무것도 하지 않고, 부른 쪽이 보통의 붙여넣기를 한다. 코드 블록 안에서는 바꾸지 않는다.
 */
public final class SmartPaste {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(SmartPaste.class);

	/** 웹 주소 하나 */
	private static final Pattern URL = Pattern.compile("(?i)https?://[^\\s<>]+");

	/**
	 * 클립보드의 내용.
	 *
	 * @param files 파일 경로 목록 (없으면 null)
	 * @param text  글 (없으면 null)
	 * @param image 이미지 (없으면 null)
	 */
	public record Clip(String[] files, String text, ImageData image) {

		/**
		 * @param widget 클립보드를 읽을 위젯
		 * @return 지금 클립보드에 있는 내용
		 */
		static Clip read(StyledText widget) {
			Clipboard clipboard = new Clipboard(widget.getDisplay());
			try {
				String[] files = (String[]) clipboard.getContents(FileTransfer.getInstance());
				String text = (String) clipboard.getContents(TextTransfer.getInstance());
				// 이미지를 풀어 내는 것은 느리므로 쓸 때만 읽는다
				boolean blank = files == null && (text == null || text.isBlank());
				return new Clip(files, text, blank ? (ImageData) clipboard.getContents(ImageTransfer.getInstance()) : null);
			} finally {
				clipboard.dispose();
			}
		}
	}

	private SmartPaste() {
	}

	/**
	 * 클립보드의 내용을 Markdown 으로 바꿔 넣는다.
	 *
	 * @param editor Markdown 텍스트 에디터
	 * @return 넣었으면 true. false 면 보통의 붙여넣기를 하면 된다
	 */
	public static boolean paste(ITextEditor editor) {
		ITextViewer viewer = SourceScroll.viewer(editor);
		return viewer != null && paste(editor, Clip.read(viewer.getTextWidget()));
	}

	/**
	 * @param editor Markdown 텍스트 에디터
	 * @param clip   붙여 넣을 내용
	 * @return 넣었으면 true
	 */
	public static boolean paste(ITextEditor editor, Clip clip) {
		ITextViewer viewer = SourceScroll.viewer(editor);
		if (viewer == null || !viewer.isEditable() || viewer.getTextWidget().getBlockSelection()
				|| viewer.getTextWidget().getSelectionRanges().length > 2) {
			return false;
		}
		Point selection = viewer.getSelectedRange();
		try {
			if (!isText(viewer.getDocument(), selection.x)) {
				return false;
			}
			List<Path> images = images(clip.files());
			if (!images.isEmpty()) {
				return insertImages(editor, selection, images, null);
			}
			if (clip.text() != null && !clip.text().isBlank()) {
				return pasteUrl(editor, viewer.getDocument(), selection, clip.text().trim())
						|| pasteTable(editor, viewer.getDocument(), selection, clip.text());
			}
			return clip.image() != null && insertImages(editor, selection, List.of(), clip.image());
		} catch (BadLocationException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to paste", e);
			}
			return false;
		}
	}

	/**
	 * 에디터에 이미지 파일을 끌어다 놓으면 이미지 문법을 넣게 한다. 다른 파일은 이클립스가 하던 대로 에디터에서 연다.
	 *
	 * @param editor Markdown 텍스트 에디터
	 * @param text   에디터의 텍스트 위젯. 이클립스가 끌어다 놓기를 받도록 해 둔 상태여야 한다
	 */
	public static void installDrop(ITextEditor editor, StyledText text) {
		if (!(text.getData(DND.DROP_TARGET_KEY) instanceof DropTarget target)) {
			return;
		}
		for (Listener original : target.getListeners(DND.Drop)) {
			target.removeListener(DND.Drop, original);
			target.addListener(DND.Drop, event -> {
				if (!drop(editor, event)) {
					original.handleEvent(event);
				}
			});
		}
	}

	/**
	 * @param editor Markdown 텍스트 에디터
	 * @param event  끌어다 놓은 이벤트. data 는 탐색기에서 끌면 파일 경로, Project Explorer 에서 끌면 리소스다
	 * @return 이미지를 넣었으면 true
	 */
	private static boolean drop(ITextEditor editor, Event event) {
		String[] files = event.data instanceof String[] paths ? paths : null;
		if (event.data instanceof IResource[] resources) {
			files = new String[resources.length];
			for (int i = 0; i < files.length; i++) {
				files[i] = resources[i].getLocation() == null ? "" : resources[i].getLocation().toOSString();
			}
		}
		List<Path> images = images(files);
		ITextViewer viewer = SourceScroll.viewer(editor);
		if (images.isEmpty() || viewer == null || !viewer.isEditable()) {
			return false;
		}
		try {
			int offset = offsetAt(viewer, viewer.getTextWidget().toControl(event.x, event.y));
			if (offset < 0 || !isText(viewer.getDocument(), offset)) {
				return false;
			}
			boolean inserted = insertImages(editor, new Point(offset, 0), images, null);
			if (inserted) {
				editor.setFocus();
			}
			return inserted;
		} catch (BadLocationException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to drop images", e);
			}
			return false;
		}
	}

	/**
	 * @param viewer 텍스트 뷰어
	 * @param point  텍스트 위젯 안의 좌표
	 * @return 그 자리의 문서 위치. 글자가 없는 곳이면 그 줄의 끝
	 */
	private static int offsetAt(ITextViewer viewer, Point point) {
		StyledText text = viewer.getTextWidget();
		int offset = text.getOffsetAtPoint(point);
		if (offset < 0) {
			int line = text.getLineIndex(point.y);
			offset = text.getOffsetAtLine(line) + text.getLine(line).length();
		}
		return viewer instanceof ITextViewerExtension5 ext ? ext.widgetOffset2ModelOffset(offset) : offset;
	}

	/**
	 * @param files 파일 경로 목록 (null 허용)
	 * @return 모두 이미지 파일이면 그 목록, 아니면 빈 목록
	 */
	private static List<Path> images(String[] files) {
		List<Path> images = new ArrayList<>();
		for (String file : files == null ? new String[0] : files) {
			try {
				Path path = Path.of(file);
				if (!ImageFiles.isImage(path)) {
					return List.of();
				}
				images.add(path);
			} catch (InvalidPathException e) {
				return List.of();
			}
		}
		return images;
	}

	/**
	 * @param document 문서
	 * @param offset   위치
	 * @return 링크나 이미지를 넣을 수 있는 줄이면 true (코드 블록·구분선 등이면 false)
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static boolean isText(IDocument document, int offset) throws BadLocationException {
		int line = document.getLineOfOffset(offset);
		return !new SourceLines(SourceLines.of(document), line).texts(line).isEmpty();
	}

	/**
	 * 고른 글자를 붙여 넣은 주소로 가는 링크로 만든다.
	 *
	 * @param editor    텍스트 에디터
	 * @param document  문서
	 * @param selection 선택 영역 (시작, 길이)
	 * @param url       붙여 넣은 글
	 * @return 링크를 만들었으면 true. 고른 글자가 없거나, 주소가 아니거나, 이미 링크면 false
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static boolean pasteUrl(ITextEditor editor, IDocument document, Point selection, String url)
			throws BadLocationException {
		String selected = document.get(selection.x, selection.y);
		if (selected.isBlank() || !URL.matcher(url).matches() || URL.matcher(selected.trim()).matches()) {
			return false;
		}
		String address = url.replace("|", "%7C");
		if (address.chars().filter(c -> c == '(').count() != address.chars().filter(c -> c == ')').count()) {
			address = address.replace("(", "%28").replace(")", "%29");
		}
		return LinkHandler.link(editor, document, selection.x, selection.y, address) == null;
	}

	/**
	 * 스프레드시트에서 복사한 셀을 표로 넣고, 표 뒤에 커서를 둔다.
	 *
	 * @param editor    텍스트 에디터
	 * @param document  문서
	 * @param selection 바꿀 영역 (시작, 길이)
	 * @param text      붙여 넣은 글
	 * @return 표를 넣었으면 true. 셀이 아니거나 다른 표 안이면 false
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static boolean pasteTable(ITextEditor editor, IDocument document, Point selection, String text)
			throws BadLocationException {
		List<String> lines = PastedTable.lines(text);
		String table = lines == null ? null
				: PastedTable.fit(document, selection.x, selection.y, lines, TextUtilities.getDefaultLineDelimiter(document));
		if (table == null) {
			return false;
		}
		if (SourceEdits.apply(editor, target -> target.replace(selection.x, selection.y, table))) {
			int end = table.lastIndexOf(lines.get(lines.size() - 1)) + lines.get(lines.size() - 1).length();
			editor.selectAndReveal(selection.x + end, 0);
		}
		return true;
	}

	/**
	 * 이미지를 저장하고 문법을 넣은 뒤, 그 뒤에 커서를 둔다.
	 *
	 * @param editor    텍스트 에디터
	 * @param selection 바꿀 영역 (시작, 길이)
	 * @param files     이미지 파일 목록
	 * @param image     클립보드의 이미지 (없으면 null)
	 * @return 처리했으면 true. 문서가 로컬 파일이 아니라 저장할 곳이 없으면 false
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static boolean insertImages(ITextEditor editor, Point selection, List<Path> files, ImageData image)
			throws BadLocationException {
		Path folder = EditorInputs.folder(editor.getEditorInput());
		if (folder == null) {
			SourceEdits.status(editor, "Images can be added only to a document saved on this computer.");
			return false;
		}
		if (!SourceEdits.editable(editor)) {
			return true;
		}
		List<String> links = new ArrayList<>();
		try {
			for (Path file : files) {
				links.add(ImageFiles.link(folder, file));
			}
			if (image != null) {
				links.add(ImageFiles.link(folder, png(image)));
			}
		} catch (IOException | CoreException | SWTException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to save image", e);
			}
			SourceEdits.status(editor, "The image could not be saved: " + e.getMessage());
			return true;
		}
		String text = String.join(" ", links);
		if (SourceEdits.apply(editor, document -> document.replace(selection.x, selection.y, text))) {
			editor.selectAndReveal(selection.x + text.length(), 0);
			SourceEdits.status(editor, null);
		}
		return true;
	}

	/**
	 * @param image 이미지
	 * @return PNG 파일 내용
	 */
	private static byte[] png(ImageData image) {
		ImageLoader loader = new ImageLoader();
		loader.data = new ImageData[] { image };
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		loader.save(out, SWT.IMAGE_PNG);
		return out.toByteArray();
	}
}

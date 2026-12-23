package com.kcube.md.link;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.contentassist.ICompletionProposal;
import org.eclipse.jface.text.contentassist.IContentAssistProcessor;
import org.eclipse.jface.text.contentassist.IContextInformation;
import org.eclipse.jface.text.contentassist.IContextInformationValidator;
import org.eclipse.swt.graphics.Image;
import org.eclipse.ui.ISharedImages;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.texteditor.ITextEditor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.util.EditorInputs;

/**
 * Source 에서 링크 주소를 쓸 때 파일·폴더 이름과 헤딩 이름을 제안한다. {@code [글](} 뒤에서는 파일을, {@code #} 뒤에서는
 * 헤딩을 보여 준다. 링크 밖에서는 아무것도 제안하지 않는다.
 */
public final class LinkCompletion implements IContentAssistProcessor {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(LinkCompletion.class);

	/** 커서 앞이 링크 주소를 쓰는 중인지 본다. 그룹 1 은 이미지의 !, 그룹 2 는 지금까지 쓴 주소 */
	private static final Pattern INLINE = Pattern
			.compile("(!?)\\[(?:[^\\[\\]\\\\]++|\\\\.|!?\\[[^\\[\\]]*\\](?:\\([^()]*\\))?)*+\\]\\((<[^<>]*|[^\\s()<>]*)$");

	/** 커서 앞이 참조 정의의 주소를 쓰는 중인지 본다. 그룹은 {@link #INLINE} 과 같다 (그룹 1 은 늘 비어 있다) */
	private static final Pattern DEFINITION = Pattern.compile("^[ \\t>]*()\\[(?!\\^)[^\\[\\]]+\\]:[ \\t]*(<[^<>]*|[^\\s<>]*)$");

	/** 이미지 파일 */
	private static final Pattern IMAGE_FILE = Pattern.compile("(?i).+\\.(?:png|jpe?g|gif|svg|webp|bmp|ico|avif)");

	/** 한 폴더에서 제안하는 최대 항목 수 */
	private static final int MAX_FILES = 1000;

	/** 링크를 쓰는 텍스트 에디터 */
	private final ITextEditor _editor;

	/**
	 * 커서가 있는 링크 주소.
	 *
	 * @param typed  커서 앞까지 쓴 주소 (꺾쇠 제외)
	 * @param angled {@code <주소>} 로 쓰고 있으면 true (공백을 그대로 쓸 수 있다)
	 * @param image  이미지 주소면 true
	 * @param offset 커서의 문서 안 위치
	 */
	private record Typing(String typed, boolean angled, boolean image, int offset) {
	}

	/**
	 * @param editor 텍스트 에디터
	 */
	public LinkCompletion(ITextEditor editor) {
		_editor = editor;
	}

	/**
	 * @param viewer 텍스트 뷰어
	 * @param offset 커서 위치
	 * @return 제안 목록. 링크 주소를 쓰는 자리가 아니면 null
	 */
	@Override
	public ICompletionProposal[] computeCompletionProposals(ITextViewer viewer, int offset) {
		try {
			Typing typing = typing(viewer.getDocument(), offset);
			if (typing == null) {
				return null;
			}
			int hash = typing.typed().indexOf('#');
			List<ICompletionProposal> proposals = hash < 0 ? files(viewer, typing) : headings(viewer, typing, hash);
			return proposals.isEmpty() ? null : proposals.toArray(ICompletionProposal[]::new);
		} catch (BadLocationException e) {
			return null;
		}
	}

	/**
	 * @param document 문서
	 * @param offset   커서 위치
	 * @return 커서가 있는 링크 주소. 링크 주소를 쓰는 자리가 아니면 null
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static Typing typing(IDocument document, int offset) throws BadLocationException {
		IRegion line = document.getLineInformationOfOffset(offset);
		String before = document.get(line.getOffset(), offset - line.getOffset());
		Matcher m = INLINE.matcher(before);
		if (!m.find()) {
			m = DEFINITION.matcher(before);
			if (!m.find()) {
				return null;
			}
		}
		boolean angled = m.group(2).startsWith("<");
		return new Typing(angled ? m.group(2).substring(1) : m.group(2), angled, !m.group(1).isEmpty(), offset);
	}

	/**
	 * 쓰고 있는 폴더의 파일과 하위 폴더를 제안한다. 폴더, Markdown 파일, 나머지 순서다. 이미지면 이미지 파일만 보여 준다.
	 *
	 * @param viewer 텍스트 뷰어
	 * @param typing 쓰고 있는 주소
	 * @return 제안 목록
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private List<ICompletionProposal> files(ITextViewer viewer, Typing typing) throws BadLocationException {
		int slash = typing.typed().lastIndexOf('/');
		String prefix = LinkTarget.decode(typing.typed().substring(slash + 1)).toLowerCase(Locale.ROOT);
		LinkTarget parent = LinkTarget.of(EditorInputs.folder(_editor.getEditorInput()),
				slash < 0 ? "." : typing.typed().substring(0, slash + 1));
		List<ICompletionProposal> proposals = new ArrayList<>();
		if (parent.kind() != LinkTarget.Kind.FILE || typing.typed().startsWith("/") || !Files.isDirectory(parent.path())) {
			return proposals;
		}
		int start = typing.offset() - (typing.typed().length() - slash - 1);
		int end = segmentEnd(viewer.getDocument(), typing);
		for (Path file : list(parent.path(), prefix, typing.image())) {
			boolean directory = Files.isDirectory(file);
			String name = file.getFileName().toString() + (directory ? "/" : "");
			Image icon = PlatformUI.getWorkbench().getSharedImages()
					.getImage(directory ? ISharedImages.IMG_OBJ_FOLDER : ISharedImages.IMG_OBJ_FILE);
			proposals.add(new LinkProposal(viewer, start, end - start, encode(name, typing.angled()), name, icon, directory));
		}
		return proposals;
	}

	/**
	 * @param folder 폴더
	 * @param prefix 이름 앞부분 (소문자)
	 * @param image  이미지 파일만 찾으면 true
	 * @return 제안할 순서로 늘어놓은 파일과 하위 폴더. 숨김 파일은 점으로 시작해 찾을 때만 넣는다
	 */
	private static List<Path> list(Path folder, String prefix, boolean image) {
		List<Path> found = new ArrayList<>();
		try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
			for (Path file : files) {
				String name = file.getFileName().toString();
				boolean wanted = name.toLowerCase(Locale.ROOT).startsWith(prefix) && (prefix.startsWith(".") || !name.startsWith("."));
				if (wanted && (!image || IMAGE_FILE.matcher(name).matches() || Files.isDirectory(file))) {
					found.add(file);
				}
				if (found.size() >= MAX_FILES) {
					break;
				}
			}
		} catch (IOException e) {
			if (_log.isDebugEnabled()) {
				_log.debug("Failed to list folder {}", folder, e);
			}
		}
		Comparator<Path> byKind = Comparator
				.comparingInt(file -> Files.isDirectory(file) ? 0 : EditorInputs.isMarkdown(file) ? 1 : 2);
		found.sort(byKind.thenComparing(file -> file.getFileName().toString(), String.CASE_INSENSITIVE_ORDER));
		return found;
	}

	/**
	 * 링크된 문서(주소가 {@code #} 으로 시작하면 이 문서)의 헤딩을 제안한다. 이름이나 헤딩 글에 쓴 글자가 들어 있으면 보여 준다.
	 *
	 * @param viewer 텍스트 뷰어
	 * @param typing 쓰고 있는 주소
	 * @param hash   주소 안의 {@code #} 위치
	 * @return 제안 목록
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private List<ICompletionProposal> headings(ITextViewer viewer, Typing typing, int hash) throws BadLocationException {
		List<ICompletionProposal> proposals = new ArrayList<>();
		LinkTarget target = LinkTarget.of(EditorInputs.folder(_editor.getEditorInput()), typing.typed());
		HeadingAnchors anchors = null;
		if (target.kind() == LinkTarget.Kind.ANCHOR) {
			anchors = new HeadingAnchors(viewer.getDocument().get());
		} else if (target.kind() == LinkTarget.Kind.FILE && EditorInputs.isMarkdown(target.path())) {
			anchors = LinkChecker.anchors(target.path());
		}
		if (anchors == null) {
			return proposals;
		}
		String wanted = target.fragment().toLowerCase(Locale.ROOT);
		int start = typing.offset() - (typing.typed().length() - hash - 1);
		int end = segmentEnd(viewer.getDocument(), typing);
		for (HeadingAnchors.Anchor anchor : anchors.anchors()) {
			if (!anchor.name().isEmpty()
					&& (anchor.name().contains(wanted) || anchor.text().toLowerCase(Locale.ROOT).contains(wanted))) {
				proposals.add(new LinkProposal(viewer, start, end - start, anchor.name(), anchor.text(), null, false));
			}
		}
		return proposals;
	}

	/**
	 * 이미 쓴 주소를 고치는 중이면 커서 뒤에 남은 이름까지 함께 바꾸도록, 이름이 끝나는 곳을 찾는다.
	 *
	 * @param document 문서
	 * @param typing   쓰고 있는 주소
	 * @return 바꿀 범위의 끝 위치
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	private static int segmentEnd(IDocument document, Typing typing) throws BadLocationException {
		IRegion line = document.getLineInformationOfOffset(typing.offset());
		int limit = line.getOffset() + line.getLength();
		String stops = typing.angled() ? "/#?>" : "/#?()<> \t\"";
		int end = typing.offset();
		while (end < limit && stops.indexOf(document.getChar(end)) < 0) {
			end++;
		}
		return end;
	}

	/**
	 * 파일 이름을 링크 주소에 쓸 수 있게 바꾼다. 한글은 읽기 쉽도록 그대로 둔다.
	 *
	 * @param name   파일 이름
	 * @param angled 꺾쇠 안에 쓰면 true
	 * @return 주소에 넣을 이름
	 */
	private static String encode(String name, boolean angled) {
		String encoded = name.replace("%", "%25").replace("#", "%23").replace("?", "%3F").replace("<", "%3C")
				.replace(">", "%3E");
		return angled ? encoded : encoded.replace(" ", "%20").replace("(", "%28").replace(")", "%29");
	}

	/**
	 * @return 입력하면 제안 목록을 띄우는 글자
	 */
	@Override
	public char[] getCompletionProposalAutoActivationCharacters() {
		return new char[] { '(', '/', '#' };
	}

	/**
	 * @return null (쓰지 않는다)
	 */
	@Override
	public IContextInformation[] computeContextInformation(ITextViewer viewer, int offset) {
		return null;
	}

	/**
	 * @return null (쓰지 않는다)
	 */
	@Override
	public char[] getContextInformationAutoActivationCharacters() {
		return null;
	}

	/**
	 * @return null (따로 알릴 오류가 없다)
	 */
	@Override
	public String getErrorMessage() {
		return null;
	}

	/**
	 * @return null (쓰지 않는다)
	 */
	@Override
	public IContextInformationValidator getContextInformationValidator() {
		return null;
	}
}

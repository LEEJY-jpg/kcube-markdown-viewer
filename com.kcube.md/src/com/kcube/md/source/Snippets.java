package com.kcube.md.source;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.TextUtilities;
import org.eclipse.jface.text.contentassist.ICompletionProposal;
import org.eclipse.jface.text.contentassist.IContextInformation;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.graphics.Point;

/**
 * 줄 처음에서 Ctrl+Space 를 누르면 제안하는 Markdown 조각 (표, 코드 블록, 다이어그램, 알림 상자 등).
 */
public final class Snippets {

	/** 커서 앞이 들여쓰기와 낱말뿐인 줄. 그룹 1 은 들여쓰기, 2 는 쓴 낱말 */
	private static final Pattern LINE_START = Pattern.compile("([ \\t]*)(\\p{L}*)");

	/** 조각 안에서 넣은 뒤 골라 둘 글자의 앞뒤 표시 */
	private static final char MARK = '‸';

	/**
	 * 조각 하나.
	 *
	 * @param name 이름. 쓴 낱말이 이름 안에 있으면 제안한다
	 * @param body 넣을 글자. 줄바꿈은 {@code \n}, 골라 둘 글자는 {@value #MARK} 두 개 사이에 둔다
	 */
	private record Snippet(String name, String body) {
	}

	/** 제안하는 순서대로의 조각 목록 */
	private static final List<Snippet> ALL = List.of(
			new Snippet("Table", "| ‸Column‸ | Column |\n|---|---|\n|   |   |\n"),
			new Snippet("Code block", "```‸java‸\n\n```\n"),
			new Snippet("Mermaid flowchart", "```mermaid\nflowchart LR\n  A[‸Start‸] --> B[End]\n```\n"),
			new Snippet("Mermaid sequence diagram", "```mermaid\nsequenceDiagram\n  A->>B: ‸Request‸\n  B-->>A: Response\n```\n"),
			new Snippet("Note alert", "> [!NOTE]\n> ‸Text‸\n"),
			new Snippet("Tip alert", "> [!TIP]\n> ‸Text‸\n"),
			new Snippet("Important alert", "> [!IMPORTANT]\n> ‸Text‸\n"),
			new Snippet("Warning alert", "> [!WARNING]\n> ‸Text‸\n"),
			new Snippet("Caution alert", "> [!CAUTION]\n> ‸Text‸\n"),
			new Snippet("Task list", "- [ ] ‸Task‸\n"),
			new Snippet("Details (collapsible)", "<details>\n<summary>‸Summary‸</summary>\n\n\n</details>\n"),
			new Snippet("Math block", "$$\n‸E = mc^2‸\n$$\n"),
			new Snippet("Front matter", "---\ntitle: ‸Title‸\n---\n"));

	private Snippets() {
	}

	/**
	 * @param document 문서
	 * @param offset   커서 위치
	 * @return 제안 목록. 줄 처음이 아니거나 맞는 조각이 없으면 빈 목록
	 * @throws BadLocationException 위치가 문서를 벗어난 경우
	 */
	public static List<ICompletionProposal> proposals(IDocument document, int offset) throws BadLocationException {
		int line = document.getLineOfOffset(offset);
		IRegion region = document.getLineInformation(line);
		Matcher m = LINE_START.matcher(document.get(region.getOffset(), offset - region.getOffset()));
		List<ICompletionProposal> proposals = new ArrayList<>();
		// 줄 뒤에 글자가 있으면 조각이 그 앞에 끼어든다
		if (!m.matches() || !document.get(offset, region.getOffset() + region.getLength() - offset).isBlank()) {
			return proposals;
		}
		String typed = m.group(2).toLowerCase(Locale.ROOT);
		for (Snippet snippet : ALL) {
			// front matter 는 문서 첫 줄에만 쓸 수 있다
			if (snippet.name().toLowerCase(Locale.ROOT).contains(typed)
					&& (!"Front matter".equals(snippet.name()) || line == 0 && m.group(1).isEmpty())) {
				proposals.add(proposal(document, snippet, offset - typed.length(), typed.length(), m.group(1)));
			}
		}
		return proposals;
	}

	/**
	 * @param document 문서
	 * @param snippet  조각
	 * @param offset   바꿀 범위의 시작
	 * @param length   바꿀 길이 (쓴 낱말)
	 * @param indent   줄의 들여쓰기. 조각의 다음 줄에도 넣는다
	 * @return 조각을 넣고 표시한 글자를 골라 두는 제안
	 */
	private static ICompletionProposal proposal(IDocument document, Snippet snippet, int offset, int length, String indent) {
		String newLine = TextUtilities.getDefaultLineDelimiter(document);
		// 마지막 줄바꿈은 빼서 커서가 있는 줄의 줄바꿈을 그대로 쓴다
		String body = snippet.body().substring(0, snippet.body().length() - 1).replace("\n", newLine + indent);
		int from = body.indexOf(MARK);
		int to = body.lastIndexOf(MARK) - 1;
		String text = body.replace(String.valueOf(MARK), "");
		return new ICompletionProposal() {
			@Override
			public void apply(IDocument target) {
				try {
					target.replace(offset, length, text);
				} catch (BadLocationException e) {
					// 그사이 문서가 바뀌었으면 넣지 않는다
				}
			}

			@Override
			public Point getSelection(IDocument target) {
				return new Point(offset + from, to - from);
			}

			@Override
			public String getDisplayString() {
				return snippet.name();
			}

			@Override
			public Image getImage() {
				return null;
			}

			@Override
			public String getAdditionalProposalInfo() {
				return null;
			}

			@Override
			public IContextInformation getContextInformation() {
				return null;
			}
		};
	}
}

package com.kcube.md.source;

import java.util.Arrays;

import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.text.IAutoEditStrategy;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.contentassist.ContentAssistant;
import org.eclipse.jface.text.contentassist.IContentAssistant;
import org.eclipse.jface.text.hyperlink.IHyperlinkDetector;
import org.eclipse.jface.text.presentation.IPresentationReconciler;
import org.eclipse.jface.text.presentation.PresentationReconciler;
import org.eclipse.jface.text.rules.DefaultDamagerRepairer;
import org.eclipse.jface.text.rules.IToken;
import org.eclipse.jface.text.rules.ITokenScanner;
import org.eclipse.jface.text.rules.RuleBasedScanner;
import org.eclipse.jface.text.source.ISourceViewer;
import org.eclipse.ui.editors.text.TextSourceViewerConfiguration;
import org.eclipse.ui.texteditor.ITextEditor;

import com.kcube.md.edit.ListContinuation;
import com.kcube.md.link.LinkCompletion;
import com.kcube.md.link.MarkdownLinkDetector;

/**
 * Source 탭 텍스트 뷰어 설정. 기본 텍스트 에디터 설정(맞춤법 검사, 하이퍼링크 등)은 그대로 두고 Markdown 문법 색과
 * 링크 열기·자동 완성을 더한다.
 */
public class MarkdownSourceViewerConfiguration extends TextSourceViewerConfiguration {

	/** 자동 완성 목록을 저절로 띄우기까지의 지연(ms) */
	private static final int ASSIST_DELAY_MS = 200;

	/** 문법 색 토큰 */
	private final MarkdownColors _colors;

	/** 이 설정을 쓰는 텍스트 에디터 */
	private final ITextEditor _editor;

	/**
	 * @param store  에디터 설정 저장소
	 * @param colors 문법 색 토큰
	 * @param editor 이 설정을 쓰는 텍스트 에디터
	 */
	public MarkdownSourceViewerConfiguration(IPreferenceStore store, MarkdownColors colors, ITextEditor editor) {
		super(store);
		_colors = colors;
		_editor = editor;
	}

	/**
	 * @param sourceViewer 소스 뷰어
	 * @return 기본 감지기(웹 주소 등)에 Markdown 링크 감지기를 더한 목록. 하이퍼링크를 꺼 두었으면 null
	 */
	@Override
	public IHyperlinkDetector[] getHyperlinkDetectors(ISourceViewer sourceViewer) {
		IHyperlinkDetector[] base = super.getHyperlinkDetectors(sourceViewer);
		if (base == null) {
			return null;
		}
		IHyperlinkDetector[] all = Arrays.copyOf(base, base.length + 1);
		all[base.length] = new MarkdownLinkDetector(_editor);
		return all;
	}

	/**
	 * @param sourceViewer 소스 뷰어
	 * @return 링크 주소를 제안하는 자동 완성
	 */
	@Override
	public IContentAssistant getContentAssistant(ISourceViewer sourceViewer) {
		ContentAssistant assistant = new ContentAssistant();
		assistant.setDocumentPartitioning(MarkdownPartitions.PARTITIONING);
		assistant.setContentAssistProcessor(new LinkCompletion(_editor), IDocument.DEFAULT_CONTENT_TYPE);
		assistant.enableAutoActivation(true);
		assistant.setAutoActivationDelay(ASSIST_DELAY_MS);
		return assistant;
	}

	/**
	 * @param sourceViewer 소스 뷰어
	 * @param contentType  파티션 종류
	 * @return 본문이면 목록을 잇는 입력 도우미, 그 밖이면 기본 도우미
	 */
	@Override
	public IAutoEditStrategy[] getAutoEditStrategies(ISourceViewer sourceViewer, String contentType) {
		return IDocument.DEFAULT_CONTENT_TYPE.equals(contentType) ? new IAutoEditStrategy[] { new ListContinuation() }
				: super.getAutoEditStrategies(sourceViewer, contentType);
	}

	/**
	 * @param sourceViewer 소스 뷰어
	 * @return 이 플러그인 전용 파티셔닝 이름
	 */
	@Override
	public String getConfiguredDocumentPartitioning(ISourceViewer sourceViewer) {
		return MarkdownPartitions.PARTITIONING;
	}

	/**
	 * @param sourceViewer 소스 뷰어
	 * @return 본문·펜스 코드·HTML 주석·front matter 파티션 종류
	 */
	@Override
	public String[] getConfiguredContentTypes(ISourceViewer sourceViewer) {
		return new String[] { IDocument.DEFAULT_CONTENT_TYPE, MarkdownPartitions.CODE, MarkdownPartitions.COMMENT,
				MarkdownPartitions.FRONT_MATTER };
	}

	/**
	 * 파티션마다 색을 칠하는 리컨사일러를 만든다. 펜스 코드·주석·front matter 는 파티션 전체를 한 색으로 칠한다.
	 *
	 * @param sourceViewer 소스 뷰어
	 * @return 프레젠테이션 리컨사일러
	 */
	@Override
	public IPresentationReconciler getPresentationReconciler(ISourceViewer sourceViewer) {
		PresentationReconciler reconciler = new PresentationReconciler();
		reconciler.setDocumentPartitioning(MarkdownPartitions.PARTITIONING);
		add(reconciler, IDocument.DEFAULT_CONTENT_TYPE, new MarkdownScanner(_colors));
		add(reconciler, MarkdownPartitions.CODE, singleToken(_colors.code));
		add(reconciler, MarkdownPartitions.COMMENT, singleToken(_colors.comment));
		add(reconciler, MarkdownPartitions.FRONT_MATTER, singleToken(_colors.frontMatter));
		return reconciler;
	}

	/**
	 * @param reconciler  리컨사일러
	 * @param contentType 파티션 종류
	 * @param scanner     그 파티션의 토큰 스캐너
	 */
	private static void add(PresentationReconciler reconciler, String contentType, ITokenScanner scanner) {
		DefaultDamagerRepairer dr = new DefaultDamagerRepairer(scanner);
		reconciler.setDamager(dr, contentType);
		reconciler.setRepairer(dr, contentType);
	}

	/**
	 * @param token 칠할 토큰
	 * @return 범위 전체를 한 토큰으로 돌려주는 스캐너
	 */
	private static RuleBasedScanner singleToken(IToken token) {
		RuleBasedScanner scanner = new RuleBasedScanner();
		scanner.setDefaultReturnToken(token);
		return scanner;
	}
}

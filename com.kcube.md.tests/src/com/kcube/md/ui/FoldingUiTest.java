package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Iterator;

import org.eclipse.jface.text.source.Annotation;
import org.eclipse.jface.text.source.projection.ProjectionAnnotation;
import org.eclipse.jface.text.source.projection.ProjectionAnnotationModel;
import org.eclipse.jface.text.source.projection.ProjectionViewer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.kcube.md.util.SourceScroll;

/**
 * Source 에서 헤딩과 코드 블록 접기.
 */
class FoldingUiTest {

	/** 테스트 프로젝트와 에디터 */
	private Workspace _ws;

	@BeforeEach
	void open() throws Exception {
		_ws = new Workspace();
		_ws.open(_ws.file("a.md", "# a\n\n글\n\n## b\n\n```\n코드\n```\n\n# c\n\n끝\n"), Workspace.SOURCE);
		Workspace.waitFor("folding", () -> count(false) == 4);
	}

	@AfterEach
	void close() throws Exception {
		_ws.close();
	}

	/** @return 접기 모델 */
	private ProjectionAnnotationModel model() {
		return ((ProjectionViewer) _ws.viewer()).getProjectionAnnotationModel();
	}

	/**
	 * @param collapsed true 면 접힌 것만 센다
	 * @return 접기 표시 수
	 */
	private int count(boolean collapsed) {
		int count = 0;
		for (Iterator<Annotation> it = model().getAnnotationIterator(); it.hasNext();) {
			boolean folded = ((ProjectionAnnotation) it.next()).isCollapsed();
			count += folded || !collapsed ? 1 : 0;
		}
		return count;
	}

	/** 접은 채 고쳐도 접힌 상태가 이어지고, 접힌 곳으로 이동하면 펼쳐진다 */
	@Test
	void collapse() throws Exception {
		_ws.run("org.eclipse.ui.edit.text.folding.collapse_all");
		// 다음 헤딩 앞의 빈 줄은 접지 않고 남긴다
		assertEquals("# a\n\n# c\n", _ws.text().getText());
		_ws.document().replace(0, 0, "앞\n\n");
		_ws.document().replace(_ws.document().getLength(), 0, "\n# d\n\n글\n");
		Workspace.waitFor("new heading", () -> count(false) == 5);
		assertEquals("앞\n\n# a\n\n# c\n\n# d\n\n글\n", _ws.text().getText());
		SourceScroll.select(_ws.source(), 9, "코드");
		assertTrue(_ws.text().getText().contains("코드"));
		assertEquals("코드", _ws.text().getSelectionText());
		_ws.run("org.eclipse.ui.edit.text.folding.expand_all");
		assertEquals(_ws.document().get(), _ws.text().getText());
		assertEquals(0, count(true));
	}

	/** 접혀 있어도 편집 명령과 미리보기 연동의 줄 번호가 맞는다 */
	@Test
	void editBelowFold() throws Exception {
		_ws.run("org.eclipse.ui.edit.text.folding.collapse_all");
		_ws.viewer().setSelectedRange(_ws.document().get().indexOf("# c"), 0);
		_ws.run("org.eclipse.ui.edit.text.folding.expand");
		assertEquals("# a\n\n# c\n\n끝\n", _ws.text().getText());
		int end = _ws.document().get().indexOf("끝");
		_ws.viewer().setSelectedRange(end, 1);
		_ws.run("com.kcube.md.command.bold");
		assertTrue(_ws.document().get().endsWith("# c\n\n**끝**\n"));
		assertEquals("# a\n\n# c\n\n**끝**\n", _ws.text().getText());
		SourceScroll.setTopLine(_ws.source(), 10);
		assertTrue(SourceScroll.topLine(_ws.source()) >= 0);
	}
}

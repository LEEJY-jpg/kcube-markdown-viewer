package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.kcube.md.link.ProjectLinkCheck;

/**
 * 프로젝트 전체의 깨진 링크 검사.
 */
class LinkCheckUiTest {

	/** 테스트 프로젝트와 에디터 */
	private Workspace _ws;

	@BeforeEach
	void open() throws Exception {
		_ws = new Workspace();
	}

	@AfterEach
	void close() throws Exception {
		_ws.close();
	}

	/** @return "파일:줄:가리킨 글자" 로 적은 문제 목록 */
	private List<String> problems() {
		try {
			List<String> found = new ArrayList<>();
			for (IMarker marker : _ws.project.findMarkers(ProjectLinkCheck.MARKER_TYPE, false, IResource.DEPTH_INFINITE)) {
				IFile file = (IFile) marker.getResource();
				String text = new String(file.getContents().readAllBytes(), StandardCharsets.UTF_8).replace("\uFEFF", "");
				found.add(file.getProjectRelativePath() + ":" + marker.getAttribute(IMarker.LINE_NUMBER, 0) + ":" + text
						.substring(marker.getAttribute(IMarker.CHAR_START, 0), marker.getAttribute(IMarker.CHAR_END, 0)));
			}
			Collections.sort(found);
			return found;
		} catch (CoreException | IOException e) {
			throw new AssertionError(e);
		}
	}

	/** 폴더를 오가며 찾고, 고치면 저절로 사라진다 */
	@Test
	void project() throws Exception {
		_ws.file("node_modules/x.md", "[a](none.md)");
		_ws.file(".hidden/x.md", "[a](none.md)");
		_ws.file("out/x.md", "[a](none.md)");
		((IFolder) _ws.project.findMember("out")).setDerived(true, null);
		_ws.file("docs/b.md", "\uFEFF# 나\r\n\r\n[a](../a.md#가) [없음](../a.md#다)\r\n![i](i.png)\r\n");
		IFile a = _ws.file("a.md", "# 가\n\n[b](docs/b.md#나) `[x](none.md)`\n\n[c](c.md) [w](https://example.com)\n");
		_ws.open(a, Workspace.SOURCE);
		_ws.run("com.kcube.md.command.checkLinks");
		List<String> expected = List.of("a.md:5:c.md", "docs/b.md:3:../a.md#다", "docs/b.md:4:i.png");
		Workspace.waitFor("problems", () -> !problems().isEmpty());
		assertEquals(expected, problems());
		_ws.file("c.md", "");
		Workspace.waitFor("fixed file", () -> problems().size() == 2);
		_ws.file("docs/i.png", "");
		a.setContents(new ByteArrayInputStream("# 가\n\n# 다\n".getBytes(StandardCharsets.UTF_8)), true, false, null);
		Workspace.waitFor("fixed heading", () -> problems().isEmpty());
		assertEquals(List.of(), problems());
	}
}

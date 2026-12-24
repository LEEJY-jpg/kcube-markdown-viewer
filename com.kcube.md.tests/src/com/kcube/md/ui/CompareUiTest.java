package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IProjectDescription;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;
import org.eclipse.egit.core.op.ConnectProviderOperation;
import org.eclipse.jgit.api.Git;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * Git 커밋과의 렌더링 비교.
 */
class CompareUiTest {

	/** 저장소에 연결한 테스트 프로젝트 */
	private IProject _project;

	@AfterEach
	void close() throws Exception {
		Workspace.page().closeAllEditors(false);
		if (_project != null) {
			_project.delete(true, true, null);
		}
	}

	/**
	 * @param git  저장소
	 * @param file 파일
	 * @param text 새 내용
	 */
	private static void commit(Git git, IFile file, String text) throws Exception {
		ByteArrayInputStream in = new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
		if (file.exists()) {
			file.setContents(in, true, false, null);
		} else {
			file.create(in, true, null);
		}
		git.add().addFilepattern(".").call();
		git.commit().setMessage("commit").setSign(false).setAuthor("tester", "tester@example.com")
				.setCommitter("tester", "tester@example.com").call();
	}

	/** 최근 커밋과 비교해 바뀐 블록·항목·행을 표시하고, 다른 커밋을 고를 수 있다 */
	@Test
	void compare() throws Exception {
		Path repository = Files.createTempDirectory("kc-git").toRealPath();
		try (Git git = Git.init().setDirectory(repository.toFile()).call()) {
			_project = ResourcesPlugin.getWorkspace().getRoot().getProject("git-test");
			IProjectDescription description = ResourcesPlugin.getWorkspace().newProjectDescription("git-test");
			description.setLocation(IPath.fromOSString(repository.resolve("git-test").toString()));
			_project.create(description, null);
			_project.open(null);
			new ConnectProviderOperation(_project, git.getRepository().getDirectory()).execute(null);
			IFile file = _project.getFile("a.md");
			commit(git, file, "# 처음\n");
			Thread.sleep(1100);
			commit(git, file, "# 제목\n\n같은 문단\n\n바뀔 문단 입니다\n\n1. 하나\n2. 둘\n\n| a | b |\n|---|---|\n| 1 | 2 |\n\n지울 것\n");
			file.setContents(new ByteArrayInputStream(
					"# 제목\n\n같은 문단\n\n바뀐 문단 입니다\n\n1. 하나\n2. 새것\n3. 둘\n\n| a | b |\n|---|---|\n| 1 | 3 |\n"
							.getBytes(StandardCharsets.UTF_8)), true, false, null);

			Workspace workspace = new Workspace();
			workspace.open(file, Workspace.SOURCE);
			workspace.run("com.kcube.md.command.compareRendered");
			Composite root = Workspace.page().getWorkbenchWindow().getShell();
			Workspace.waitFor("history", () -> Workspace.find(root, Combo.class).stream()
					.anyMatch(c -> c.getItemCount() == 2 && c.getItem(0).contains("tester")));
			Browser browser = Workspace.find(root, Browser.class).stream().filter(Browser::isVisible)
					.findFirst().orElseThrow();
			Workspace.waitFor("diff", () -> Boolean.TRUE.equals(browser.evaluate("return !!document.querySelector('.kc-diff');")));
			assertEquals("같은 문단|false", browser.evaluate(
					"var p = content.querySelectorAll('p')[0]; return p.textContent + '|' + p.classList.contains('kc-diff');"));
			assertEquals("바뀔>바뀐", browser.evaluate(
					"return content.querySelector('p del').textContent + '>' + content.querySelector('p ins').textContent;"));
			assertEquals("새것", browser.evaluate("return content.querySelector('li.kc-diff-add').textContent.trim();"));
			assertEquals("2>3", browser.evaluate(
					"return content.querySelector('tr.kc-diff-del del').textContent + '>' + content.querySelector('tr.kc-diff-add ins').textContent;"));
			assertEquals("지울 것", browser.evaluate(
					"var d = content.querySelectorAll('p.kc-diff-del'); return d[d.length - 1].textContent;"));
			assertEquals("4 changes", browser.evaluate("return document.querySelector('#kc-diff-bar span').textContent;"));
			browser.execute("goToChange(1);");
			assertEquals("1 / 4 changes", browser.evaluate("return document.querySelector('#kc-diff-bar span').textContent;"));

			Combo combo = Workspace.find(root, Combo.class).stream().filter(c -> c.getItemCount() == 2).findFirst()
					.orElseThrow();
			combo.select(1);
			combo.notifyListeners(org.eclipse.swt.SWT.Selection, new org.eclipse.swt.widgets.Event());
			Workspace.waitFor("older", () -> Boolean.TRUE.equals(browser.evaluate(
					"var d = content.querySelector('h1.kc-diff-del'); return !!d && d.textContent === '처음';")));
		}
	}
}

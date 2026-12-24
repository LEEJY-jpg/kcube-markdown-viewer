package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.ltk.core.refactoring.Change;
import org.eclipse.ltk.core.refactoring.CheckConditionsOperation;
import org.eclipse.ltk.core.refactoring.PerformRefactoringOperation;
import org.eclipse.ltk.core.refactoring.Refactoring;
import org.eclipse.ltk.core.refactoring.RefactoringCore;
import org.eclipse.ltk.core.refactoring.RefactoringDescriptor;
import org.eclipse.ltk.core.refactoring.RefactoringStatus;
import org.eclipse.ltk.core.refactoring.resource.MoveResourcesDescriptor;
import org.eclipse.ltk.core.refactoring.resource.RenameResourceDescriptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 파일 이름을 바꾸거나 옮길 때의 링크 수정.
 */
class MoveLinksUiTest {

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

	/**
	 * @param path 프로젝트 안의 경로
	 * @return 파일 내용
	 * @throws Exception 읽을 수 없는 경우
	 */
	private String read(String path) throws Exception {
		return new String(_ws.project.getFile(path).getContents().readAllBytes(), StandardCharsets.UTF_8);
	}

	/**
	 * 이클립스의 이름 변경·이동과 같은 리팩토링을 한다.
	 *
	 * @param descriptor 할 리팩토링
	 * @return 되돌리는 변경
	 * @throws Exception 할 수 없는 경우
	 */
	private static Change perform(RefactoringDescriptor descriptor) throws Exception {
		RefactoringStatus status = new RefactoringStatus();
		Refactoring refactoring = descriptor.createRefactoring(status);
		assertTrue(status.isOK(), status::toString);
		PerformRefactoringOperation operation = new PerformRefactoringOperation(refactoring,
				CheckConditionsOperation.ALL_CONDITIONS);
		ResourcesPlugin.getWorkspace().run(operation, new NullProgressMonitor());
		assertTrue(operation.getConditionStatus().isOK(), () -> operation.getConditionStatus().toString());
		return operation.getUndoChange();
	}

	/**
	 * @param resource 이름을 바꿀 자원
	 * @param name     새 이름
	 * @return 되돌리는 변경
	 * @throws Exception 할 수 없는 경우
	 */
	private static Change rename(IResource resource, String name) throws Exception {
		RenameResourceDescriptor descriptor = (RenameResourceDescriptor) RefactoringCore
				.getRefactoringContribution(RenameResourceDescriptor.ID).createDescriptor();
		descriptor.setResourcePath(resource.getFullPath());
		descriptor.setNewName(name);
		descriptor.setUpdateReferences(true);
		return perform(descriptor);
	}

	/**
	 * @param folder    옮길 곳
	 * @param resources 옮길 자원
	 * @throws Exception 할 수 없는 경우
	 */
	private static void move(IResource folder, IResource... resources) throws Exception {
		MoveResourcesDescriptor descriptor = (MoveResourcesDescriptor) RefactoringCore
				.getRefactoringContribution(MoveResourcesDescriptor.ID).createDescriptor();
		descriptor.setDestinationPath(folder.getFullPath());
		IPath[] paths = new IPath[resources.length];
		for (int i = 0; i < paths.length; i++) {
			paths[i] = resources[i].getFullPath();
		}
		descriptor.setResourcePathsToMove(paths);
		descriptor.setUpdateReferences(true);
		perform(descriptor);
	}

	/** 이름을 바꾸면 다른 문서의 링크를 고치고, 되돌리면 함께 돌아온다 */
	@Test
	void renameFile() throws Exception {
		IFile target = _ws.file("docs/old.md", "# 가\n\n[나](old.md#가) [밖](../a.md)\n");
		String text = "[1](docs/old.md) [2](./docs/old.md#가 \"제목\") <!-- [x](docs/old.md) -->\n"
				+ "[3](<docs/old.md>) [4](docs/none.md) [5](/docs/old.md) `[6](docs/old.md)`\n\n[r]: docs/%6Fld.md?x=1#y\n";
		_ws.file("a.md", text);
		Change undo = rename(target, "새 (이름).md");
		assertEquals("[1](docs/새%20%28이름%29.md) [2](./docs/새%20%28이름%29.md#가 \"제목\") <!-- [x](docs/old.md) -->\n"
				+ "[3](<docs/새 (이름).md>) [4](docs/none.md) [5](/docs/old.md) `[6](docs/old.md)`\n\n"
				+ "[r]: docs/새%20%28이름%29.md?x=1#y\n", read("a.md"));
		assertEquals("# 가\n\n[나](새%20%28이름%29.md#가) [밖](../a.md)\n", read("docs/새 (이름).md"));
		undo.initializeValidationData(new NullProgressMonitor());
		ResourcesPlugin.getWorkspace().run(m -> undo.perform(m), null);
		assertEquals(text, read("a.md"));
		assertTrue(target.exists());
	}

	/** 폴더 이름을 바꾸면 그 안을 가리키는 주소만 바뀐다 */
	@Test
	void renameFolder() throws Exception {
		_ws.file("docs/b.md", "[c](sub/c.md) [a](../a.md)");
		_ws.file("docs/sub/c.md", "[b](../b.md) [i](../../img/i.png)");
		_ws.file("img/i.png", "");
		_ws.file("a.md", "[b](docs/b.md) [d](docs/) [i](img/i.png)");
		rename(_ws.project.findMember("docs"), "문서");
		assertEquals("[b](문서/b.md) [d](문서/) [i](img/i.png)", read("a.md"));
		assertEquals("[c](sub/c.md) [a](../a.md)", read("문서/b.md"));
		assertEquals("[b](../b.md) [i](../../img/i.png)", read("문서/sub/c.md"));
	}

	/** 여러 파일을 함께 옮기면 서로의 링크는 그대로 두고 나머지를 고친다 */
	@Test
	void moveFiles() throws Exception {
		IFile a = _ws.file("a.md", "[b](b.md) [c](docs/c.md) ![i](i.png)");
		IFile b = _ws.file("b.md", "[a](./a.md) [d](d.md)");
		_ws.file("d.md", "[a](a.md) [b](b.md)");
		_ws.file("docs/c.md", "[a](../a.md)");
		_ws.file("i.png", "");
		move(_ws.project.findMember("docs"), a, b);
		assertEquals("[b](b.md) [c](c.md) ![i](../i.png)", read("docs/a.md"));
		assertEquals("[a](./a.md) [d](../d.md)", read("docs/b.md"));
		assertEquals("[a](docs/a.md) [b](docs/b.md)", read("d.md"));
		assertEquals("[a](a.md)", read("docs/c.md"));
	}

	/** 열린 에디터의 저장하지 않은 내용을 지키며 고친다 */
	@Test
	void dirtyEditor() throws Exception {
		IFile b = _ws.file("b.md", "");
		_ws.open(_ws.file("a.md", "[b](b.md)"), Workspace.SOURCE);
		_ws.document().replace(0, 0, "새 글 ");
		rename(b, "c.md");
		assertEquals("새 글 [b](c.md)", _ws.document().get());
		assertTrue(_ws.editor.isDirty());
		assertFalse(b.exists());
		assertEquals("[b](b.md)", read("a.md"));
	}
}

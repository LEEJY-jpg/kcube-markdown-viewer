package com.kcube.md.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.Arrays;

import org.eclipse.jface.bindings.Binding;
import org.eclipse.jface.bindings.keys.KeySequence;
import org.eclipse.jface.text.contentassist.ICompletionProposal;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.wizard.WizardDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.keys.IBindingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.kcube.md.link.LinkCompletion;

/**
 * Quick Outline, 새 파일 마법사, 조각 자동 완성, 번호 다시 매기기.
 */
class AuthoringUiTest {

	/** 테스트 프로젝트 */
	private Workspace _ws;

	@BeforeEach
	void create() throws Exception {
		_ws = new Workspace();
	}

	@AfterEach
	void close() throws Exception {
		_ws.close();
	}

	/** 입력한 글자로 헤딩을 거르고 Enter 로 그 줄에 간다 */
	@Test
	void quickOutline() throws Exception {
		_ws.open(_ws.file("a.md", "# 첫째\n\n## 둘째\n\n글\n\n## 셋째\n"), Workspace.SOURCE);
		Shell[] before = Display.getCurrent().getShells();
		_ws.run("com.kcube.md.command.quickOutline");
		Shell popup = Arrays.stream(Display.getCurrent().getShells()).filter(s -> !Arrays.asList(before).contains(s))
				.filter(s -> !Workspace.find(s, Table.class).isEmpty()).findFirst().orElseThrow();
		Table table = Workspace.find(popup, Table.class).get(0);
		assertEquals(3, table.getItemCount());
		Text filter = Workspace.find(popup, Text.class).get(0);
		filter.setText("셋");
		assertEquals(1, table.getItemCount());
		filter.notifyListeners(SWT.DefaultSelection, new Event());
		Workspace.pump();
		assertEquals(6, _ws.document().getLineOfOffset(_ws.viewer().getSelectedRange().x));
	}

	/** Preview 탭과 Source 탭 모두에서 Ctrl/Cmd+O 가 Quick Outline 명령으로 이어진다 */
	@Test
	void quickOutlineKey() throws Exception {
		_ws.open(_ws.file("a.md", "# 첫째\n"), Workspace.PREVIEW);
		IBindingService bindings = PlatformUI.getWorkbench().getService(IBindingService.class);
		for (int tab : new int[] { Workspace.PREVIEW, Workspace.SOURCE }) {
			_ws.show(tab);
			Binding binding = bindings.getPerfectMatch(KeySequence.getInstance("M1+O"));
			assertNotNull(binding, "tab " + tab);
			assertEquals("com.kcube.md.command.quickOutline", binding.getParameterizedCommand().getId());
		}
	}

	/** 줄 처음에서 조각을 제안하고, 넣은 뒤 바꿀 글자를 골라 둔다 */
	@Test
	void snippets() throws Exception {
		_ws.open(_ws.file("a.md", "x\n"), Workspace.SOURCE);
		_ws.setText("글\n\n  note‸\n");
		ICompletionProposal[] proposals = new LinkCompletion(_ws.source())
				.computeCompletionProposals(_ws.viewer(), _ws.viewer().getSelectedRange().x);
		assertNotNull(proposals);
		assertEquals("Note alert", proposals[0].getDisplayString());
		proposals[0].apply(_ws.document());
		Point selection = proposals[0].getSelection(_ws.document());
		assertEquals("글\n\n  > [!NOTE]\n  > Text\n", _ws.document().get());
		assertEquals("Text", _ws.document().get(selection.x, selection.y));
	}

	/** 마법사가 제목을 넣은 md 파일을 만들고 연다 */
	@Test
	void newFile() throws Exception {
		var descriptor = PlatformUI.getWorkbench().getNewWizardRegistry().findWizard("com.kcube.md.newFile");
		assertNotNull(descriptor);
		var wizard = (com.kcube.md.wizard.NewMarkdownFileWizard) descriptor.createWizard();
		wizard.init(PlatformUI.getWorkbench(), new StructuredSelection(_ws.project));
		WizardDialog dialog = new WizardDialog(PlatformUI.getWorkbench().getWorkbenchWindows()[0].getShell(), wizard);
		dialog.setBlockOnOpen(false);
		dialog.open();
		Text name = Workspace.find(dialog.getShell(), Text.class).stream().filter(t -> t.getText().isEmpty())
				.reduce((a, b) -> b).orElseThrow();
		name.setText("회의록");
		assertEquals(true, wizard.performFinish());
		dialog.close();
		Workspace.pump();
		var file = _ws.project.getFile("회의록.md");
		assertEquals("# 회의록\n\n", new String(file.getContents().readAllBytes(), file.getCharset()));
		assertEquals("회의록.md", Workspace.page().getActiveEditor().getTitle());
	}

	/** 명령이 커서가 있는 목록의 번호를 다시 매긴다 */
	@Test
	void renumber() throws Exception {
		_ws.open(_ws.file("a.md", "x\n"), Workspace.SOURCE);
		_ws.setText("1. a\n1. ‸b\n1. c\n");
		_ws.run("com.kcube.md.command.renumberList");
		assertEquals("1. a\n2. b\n3. c\n", _ws.document().get());
	}
}

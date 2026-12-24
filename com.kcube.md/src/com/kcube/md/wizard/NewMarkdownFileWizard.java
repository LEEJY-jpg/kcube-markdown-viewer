package com.kcube.md.wizard;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.Charset;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.dialogs.WizardNewFileCreationPage;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.wizards.newresource.BasicNewResourceWizard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.editor.MarkdownMultiPageEditor;

/**
 * File &gt; New &gt; Markdown File. 파일 이름을 제목으로 넣은 파일을 만들고 Source 에서 연다.
 */
public class NewMarkdownFileWizard extends BasicNewResourceWizard {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(NewMarkdownFileWizard.class);

	/** 폴더와 파일 이름을 정하는 화면 */
	private WizardNewFileCreationPage _page;

	@Override
	public void init(IWorkbench workbench, IStructuredSelection selection) {
		super.init(workbench, selection);
		setWindowTitle("New Markdown File");
	}

	@Override
	public void addPages() {
		_page = new WizardNewFileCreationPage("file", getSelection()) {
			@Override
			protected InputStream getInitialContents() {
				String name = getFileName().replaceFirst("\\.[^.]*$", "");
				return new ByteArrayInputStream(("# " + name + "\n\n").getBytes(charset()));
			}
		};
		_page.setTitle("Markdown File");
		_page.setDescription("Create a new Markdown file.");
		_page.setFileExtension("md");
		addPage(_page);
	}

	/**
	 * @return 워크스페이스의 문자 인코딩
	 */
	private static Charset charset() {
		try {
			return Charset.forName(ResourcesPlugin.getWorkspace().getRoot().getDefaultCharset());
		} catch (CoreException | IllegalArgumentException e) {
			return Charset.defaultCharset();
		}
	}

	@Override
	public boolean performFinish() {
		IFile file = _page.createNewFile();
		if (file == null) {
			return false;
		}
		selectAndReveal(file);
		try {
			IEditorPart editor = IDE.openEditor(getWorkbench().getActiveWorkbenchWindow().getActivePage(), file, true);
			if (editor instanceof MarkdownMultiPageEditor markdown) {
				markdown.editSource(2, "");
			}
		} catch (PartInitException e) {
			if (_log.isErrorEnabled()) {
				_log.error("Failed to open {}", file, e);
			}
		}
		return true;
	}
}

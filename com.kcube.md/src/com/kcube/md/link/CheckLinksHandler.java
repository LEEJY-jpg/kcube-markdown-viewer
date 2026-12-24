package com.kcube.md.link;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.Adapters;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.action.IStatusLineManager;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorSite;
import org.eclipse.ui.IPageLayout;
import org.eclipse.ui.IViewSite;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPartSite;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.ide.ResourceUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.link.ProjectLinkCheck.Result;

/**
 * 고른 프로젝트·폴더·파일, 또는 편집 중인 문서의 프로젝트에서 깨진 링크를 찾아 Problems 뷰에 보여 주는 명령.
 */
public class CheckLinksHandler extends AbstractHandler {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(CheckLinksHandler.class);

	/**
	 * @param event 명령 실행 이벤트
	 * @return 항상 null
	 */
	@Override
	public Object execute(ExecutionEvent event) {
		IWorkbenchWindow window = HandlerUtil.getActiveWorkbenchWindow(event);
		Set<IResource> scopes = scopes(event);
		if (window == null || scopes.isEmpty()) {
			return null;
		}
		Job job = Job.create("Checking Markdown links", monitor -> {
			try {
				Result result = ProjectLinkCheck.check(scopes, monitor);
				if (result.broken() > 0) {
					ProjectLinkCheck.watch(scopes);
				}
				window.getWorkbench().getDisplay().asyncExec(() -> show(window, result));
				return Status.OK_STATUS;
			} catch (OperationCanceledException e) {
				return Status.CANCEL_STATUS;
			} catch (CoreException e) {
				return new Status(IStatus.ERROR, "com.kcube.md", "Failed to check Markdown links", e);
			}
		});
		job.setUser(true);
		job.schedule();
		return null;
	}

	/**
	 * @param event 명령 실행 이벤트
	 * @return 우클릭한 자원. 메뉴 막대에서 실행했으면 편집 중인 문서의 프로젝트, 그것도 없으면 고른 자원
	 */
	private static Set<IResource> scopes(ExecutionEvent event) {
		Set<IResource> scopes = resources(HandlerUtil.getActiveMenuSelection(event));
		if (scopes.isEmpty()) {
			IEditorPart editor = HandlerUtil.getActiveEditor(event);
			IFile file = editor == null ? null : ResourceUtil.getFile(editor.getEditorInput());
			scopes = file != null ? Set.of(file.getProject()) : resources(HandlerUtil.getCurrentSelection(event));
		}
		return scopes;
	}

	/**
	 * @param selection 선택 (null 허용)
	 * @return 선택에 든 자원
	 */
	private static Set<IResource> resources(ISelection selection) {
		Set<IResource> resources = new LinkedHashSet<>();
		List<?> items = selection instanceof IStructuredSelection structured ? structured.toList() : List.of();
		for (Object item : items) {
			IResource resource = Adapters.adapt(item, IResource.class);
			if (resource != null) {
				resources.add(resource);
			}
		}
		return resources;
	}

	/**
	 * 결과를 상태 줄에 알리고, 깨진 링크가 있으면 Problems 뷰를 연다.
	 *
	 * @param window 명령을 실행한 창
	 * @param result 확인 결과
	 */
	private static void show(IWorkbenchWindow window, Result result) {
		IWorkbenchPage page = window.getShell() == null || window.getShell().isDisposed() ? null : window.getActivePage();
		if (page == null) {
			return;
		}
		if (result.broken() > 0) {
			try {
				page.showView(IPageLayout.ID_PROBLEM_VIEW, null, IWorkbenchPage.VIEW_VISIBLE);
			} catch (PartInitException e) {
				if (_log.isWarnEnabled()) {
					_log.warn("Failed to open the Problems view", e);
				}
			}
		}
		IWorkbenchPartSite site = page.getActivePart() == null ? null : page.getActivePart().getSite();
		IStatusLineManager status = site instanceof IEditorSite editor ? editor.getActionBars().getStatusLineManager()
				: site instanceof IViewSite view ? view.getActionBars().getStatusLineManager() : null;
		if (status != null) {
			status.setMessage((result.broken() == 0 ? "No" : result.broken()) + " broken links in " + result.files()
					+ " Markdown files.");
		}
	}
}

package com.kcube.md.link;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IMarker;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceChangeEvent;
import org.eclipse.core.resources.IResourceChangeListener;
import org.eclipse.core.resources.IResourceDelta;
import org.eclipse.core.resources.IWorkspace;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.OperationCanceledException;
import org.eclipse.core.runtime.SubMonitor;
import org.eclipse.core.runtime.jobs.Job;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.link.LinkChecker.Broken;
import com.kcube.md.util.EditorInputs;

/**
 * 프로젝트나 폴더의 모든 Markdown 파일에서 깨진 링크를 찾아 Problems 뷰에 넣는다.
 * <p>
 * 문제가 남아 있는 동안에는 파일이 바뀔 때마다 다시 확인해, 고친 링크가 목록에 남지 않게 한다. 모두 고치거나 사용자가 목록에서
 * 지우면 멈춘다.
 */
public final class ProjectLinkCheck {

	/** 문제 마커 종류 (plugin.xml 에 정의) */
	public static final String MARKER_TYPE = "com.kcube.md.brokenLinkProblem";

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(ProjectLinkCheck.class);

	/** 파일이 바뀐 뒤 다시 확인하기까지의 지연(ms) */
	private static final int DELAY_MS = 500;

	/** 확인하지 않는 폴더. 점으로 시작하는 폴더와 이클립스가 산출물로 표시한 폴더도 뺀다 */
	private static final String SKIPPED_FOLDER = "node_modules";

	/** 문제가 남아 있어 지켜보는 범위 */
	private static final Set<IResource> WATCHED = ConcurrentHashMap.newKeySet();

	/** 지켜보는 범위를 다시 확인하는 작업 */
	private static final Job RECHECK = Job.createSystem("Check Markdown links", ProjectLinkCheck::recheck);

	/** 파일이 생기거나 없어지거나 Markdown 내용이 바뀌면 다시 확인을 예약하는 리스너 */
	private static final IResourceChangeListener LISTENER = event -> {
		try {
			boolean[] changed = { false };
			event.getDelta().accept(delta -> {
				changed[0] |= isRelevant(delta);
				return !changed[0];
			});
			if (changed[0]) {
				RECHECK.schedule(DELAY_MS);
			}
		} catch (CoreException e) {
			if (_log.isDebugEnabled()) {
				_log.debug("Failed to read resource changes", e);
			}
		}
	};

	/**
	 * 확인 결과.
	 *
	 * @param files  확인한 Markdown 파일 수
	 * @param broken 깨진 링크 수
	 */
	public record Result(int files, int broken) {
	}

	private ProjectLinkCheck() {
	}

	/**
	 * 범위 안의 Markdown 파일을 확인하고 문제 마커를 새 결과로 바꾼다. 파일을 읽으므로 UI 스레드가 아닌 곳에서 부른다.
	 *
	 * @param scopes  확인할 프로젝트·폴더·파일
	 * @param monitor 진행 상황
	 * @return 확인 결과
	 * @throws CoreException              파일 목록이나 마커를 다룰 수 없는 경우
	 * @throws OperationCanceledException 취소한 경우. 마커는 그대로 둔다
	 */
	public static Result check(Collection<? extends IResource> scopes, IProgressMonitor monitor) throws CoreException {
		Set<IFile> files = new LinkedHashSet<>();
		for (IResource scope : scopes) {
			collect(scope, files);
		}
		SubMonitor progress = SubMonitor.convert(monitor, "Checking Markdown links", files.size());
		Map<IFile, List<Map<String, Object>>> found = new LinkedHashMap<>();
		int broken = 0;
		for (IFile file : files) {
			progress.checkCanceled();
			progress.subTask(file.getFullPath().toString());
			List<Map<String, Object>> problems = problems(file);
			broken += problems.size();
			found.put(file, problems);
			progress.worked(1);
		}
		IWorkspace workspace = ResourcesPlugin.getWorkspace();
		workspace.run(m -> write(scopes, found), null, IWorkspace.AVOID_UPDATE, null);
		return new Result(files.size(), broken);
	}

	/**
	 * 문제가 모두 없어질 때까지 파일이 바뀔 때마다 다시 확인한다.
	 *
	 * @param scopes 지켜볼 범위
	 */
	public static void watch(Collection<? extends IResource> scopes) {
		WATCHED.addAll(scopes);
		// 같은 리스너를 여러 번 더해도 한 번만 등록된다
		ResourcesPlugin.getWorkspace().addResourceChangeListener(LISTENER, IResourceChangeEvent.POST_CHANGE);
	}

	/**
	 * @param delta 바뀐 자원
	 * @return 링크가 깨지거나 고쳐졌을 수 있는 변경이면 true. 마커만 바뀐 것은 아니다
	 */
	private static boolean isRelevant(IResourceDelta delta) {
		if (delta.getResource().getType() != IResource.FILE || delta.getResource().isDerived(IResource.CHECK_ANCESTORS)) {
			return false;
		}
		return delta.getKind() != IResourceDelta.CHANGED
				|| (delta.getFlags() & (IResourceDelta.CONTENT | IResourceDelta.REPLACED)) != 0
						&& EditorInputs.isMarkdown(delta.getResource().getName());
	}

	/**
	 * 문제가 남아 있는 범위를 다시 확인하고, 없으면 지켜보기를 끝낸다.
	 *
	 * @param monitor 진행 상황
	 * @throws CoreException 파일 목록이나 마커를 다룰 수 없는 경우
	 */
	private static void recheck(IProgressMonitor monitor) throws CoreException {
		for (IResource scope : List.copyOf(WATCHED)) {
			if (!scope.isAccessible() || scope.findMarkers(MARKER_TYPE, false, IResource.DEPTH_INFINITE).length == 0
					|| check(List.of(scope), monitor).broken() == 0) {
				WATCHED.remove(scope);
			}
		}
		if (WATCHED.isEmpty()) {
			ResourcesPlugin.getWorkspace().removeResourceChangeListener(LISTENER);
		}
	}

	/**
	 * 범위 안의 Markdown 파일을 찾는다. 산출물이나 숨김 폴더는 뺀다.
	 *
	 * @param scope 찾을 범위
	 * @param files 찾은 Markdown 파일을 넣을 목록
	 * @throws CoreException 목록을 읽을 수 없는 경우
	 */
	public static void collect(IResource scope, Set<IFile> files) throws CoreException {
		if (!scope.isAccessible()) {
			return;
		}
		IPath root = scope.getFullPath();
		scope.accept(proxy -> {
			if (proxy.getType() == IResource.FILE) {
				if (EditorInputs.isMarkdown(proxy.getName())) {
					files.add((IFile) proxy.requestResource());
				}
				return false;
			}
			boolean skipped = proxy.isDerived() || proxy.getName().startsWith(".") || proxy.getName().equals(SKIPPED_FOLDER);
			return !skipped || proxy.requestFullPath().equals(root);
		}, IResource.NONE);
	}

	/**
	 * @param file Markdown 파일
	 * @return 깨진 링크마다의 마커 속성. 읽을 수 없는 파일이면 빈 목록
	 */
	private static List<Map<String, Object>> problems(IFile file) {
		List<Map<String, Object>> problems = new ArrayList<>();
		IPath location = file.getLocation();
		if (location == null) {
			return problems;
		}
		String text;
		try (InputStream in = file.getContents(true)) {
			text = LinkChecker.stripBom(new String(in.readAllBytes(), file.getCharset()));
		} catch (CoreException | IOException e) {
			if (_log.isWarnEnabled()) {
				_log.warn("Failed to read {}", file.getFullPath(), e);
			}
			return problems;
		}
		int line = 1;
		int from = 0;
		for (Broken broken : LinkChecker.broken(text, location.toFile().toPath().getParent())) {
			int start = broken.link().targetOffset();
			for (; from < start; from++) {
				char c = text.charAt(from);
				if (c == '\n' || c == '\r' && text.charAt(from + 1) != '\n') {
					line++;
				}
			}
			problems.add(Map.of(IMarker.MESSAGE, broken.reason(), IMarker.SEVERITY, IMarker.SEVERITY_WARNING,
					IMarker.LINE_NUMBER, line, IMarker.CHAR_START, start, IMarker.CHAR_END,
					start + broken.link().targetLength()));
		}
		return problems;
	}

	/**
	 * @param scopes 확인한 범위
	 * @param found  파일마다의 마커 속성
	 * @throws CoreException 마커를 쓸 수 없는 경우
	 */
	private static void write(Collection<? extends IResource> scopes, Map<IFile, List<Map<String, Object>>> found)
			throws CoreException {
		for (IResource scope : scopes) {
			if (scope.isAccessible()) {
				scope.deleteMarkers(MARKER_TYPE, false, IResource.DEPTH_INFINITE);
			}
		}
		for (Map.Entry<IFile, List<Map<String, Object>>> entry : found.entrySet()) {
			for (Map<String, Object> problem : entry.getValue()) {
				if (entry.getKey().isAccessible()) {
					entry.getKey().createMarker(MARKER_TYPE, problem);
				}
			}
		}
	}
}

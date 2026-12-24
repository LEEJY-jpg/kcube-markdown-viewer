package com.kcube.md.refactor;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

import org.eclipse.core.filebuffers.FileBuffers;
import org.eclipse.core.filebuffers.ITextFileBuffer;
import org.eclipse.core.filebuffers.LocationKind;
import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.SubMonitor;
import org.eclipse.ltk.core.refactoring.Change;
import org.eclipse.ltk.core.refactoring.CompositeChange;
import org.eclipse.ltk.core.refactoring.RefactoringStatus;
import org.eclipse.ltk.core.refactoring.TextChange;
import org.eclipse.ltk.core.refactoring.TextFileChange;
import org.eclipse.ltk.core.refactoring.participants.CheckConditionsContext;
import org.eclipse.ltk.core.refactoring.participants.ValidateEditChecker;
import org.eclipse.text.edits.MalformedTreeException;
import org.eclipse.text.edits.MultiTextEdit;
import org.eclipse.text.edits.ReplaceEdit;
import org.eclipse.text.edits.TextEdit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.link.LinkChecker;
import com.kcube.md.link.MovedLinks;
import com.kcube.md.link.MovedLinks.Edit;
import com.kcube.md.link.ProjectLinkCheck;

/**
 * 이름 변경과 이동에서 함께 쓰는 링크 수정. 열린 프로젝트의 모든 Markdown 파일을 살펴 고칠 주소를 모은다.
 */
final class LinkUpdate {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(LinkUpdate.class);

	/** 옮기는 파일과 새 주소 계산 */
	private final MovedLinks _links = new MovedLinks();

	/** 옮기는 파일이 든 프로젝트 */
	private final Set<IProject> _projects = new LinkedHashSet<>();

	/** 파일마다의 고칠 주소 */
	private final Map<IFile, List<Edit>> _edits = new LinkedHashMap<>();

	/**
	 * @param element   옮길 파일이나 폴더
	 * @param container 새로 들어갈 폴더 (null 이면 지금 폴더)
	 * @param name      새 이름
	 * @return 링크를 고칠 수 있으면 true. 파일 시스템의 위치가 바뀌지 않으면(연결된 자원 등) false
	 */
	boolean add(Object element, IContainer container, String name) {
		if (!(element instanceof IResource resource) || resource.isLinked()) {
			return false;
		}
		Path from = path(resource);
		Path folder = path(container == null ? resource.getParent() : container);
		if (from == null || folder == null) {
			return false;
		}
		_links.add(from, folder.resolve(name));
		_projects.add(resource.getProject());
		return true;
	}

	/**
	 * 고칠 주소를 모두 찾아 둔다.
	 *
	 * @param monitor 진행 상황
	 * @param context 고칠 파일을 알릴 곳 (읽기 전용 파일의 확인)
	 * @return 문제가 없으면 빈 상태
	 */
	RefactoringStatus check(IProgressMonitor monitor, CheckConditionsContext context) {
		RefactoringStatus status = new RefactoringStatus();
		_edits.clear();
		ValidateEditChecker checker = context.getChecker(ValidateEditChecker.class);
		try {
			Set<IFile> files = files();
			SubMonitor progress = SubMonitor.convert(monitor, "Updating Markdown links", files.size());
			for (IFile file : files) {
				progress.checkCanceled();
				List<Edit> edits = _links.edits(text(file), path(file));
				if (!edits.isEmpty()) {
					_edits.put(file, edits);
					if (checker != null) {
						checker.addFile(file);
					}
				}
				progress.worked(1);
			}
		} catch (CoreException | IOException e) {
			if (_log.isWarnEnabled()) {
				_log.warn("Failed to read Markdown files", e);
			}
			// 링크를 못 고쳐도 이름은 바꿀 수 있게 경고로만 알린다
			_edits.clear();
			status.addWarning("Markdown links will not be updated: " + e.getMessage());
		}
		return status;
	}

	/**
	 * 파일을 옮기기 전에 할 변경을 만든다.
	 *
	 * @param existing 같은 파일을 고치는 다른 변경을 찾는 함수
	 * @return 링크 변경. 고칠 것이 없으면 null
	 */
	Change change(Function<IFile, TextChange> existing) {
		CompositeChange result = new CompositeChange("Update Markdown links");
		_edits.forEach((file, edits) -> {
			TextChange other = existing.apply(file);
			if (other != null && other.getEdit() != null) {
				merge(other.getEdit(), edits);
				return;
			}
			TextFileChange change = new TextFileChange(file.getName(), file);
			change.setTextType("md");
			change.setEdit(new MultiTextEdit());
			merge(change.getEdit(), edits);
			result.add(change);
		});
		return result.getChildren().length == 0 ? null : result;
	}

	/**
	 * @param root  고칠 내용을 모으는 곳
	 * @param edits 고칠 주소 목록
	 */
	private static void merge(TextEdit root, List<Edit> edits) {
		for (Edit edit : edits) {
			try {
				root.addChild(new ReplaceEdit(edit.offset(), edit.length(), edit.text()));
			} catch (MalformedTreeException e) {
				// 다른 변경이 이미 같은 자리를 고친다
				if (_log.isDebugEnabled()) {
					_log.debug("Skipped overlapping link edit at {}", edit.offset(), e);
				}
			}
		}
	}

	/**
	 * @return 열린 프로젝트의 Markdown 파일. 여러 프로젝트에 겹쳐 보이는 파일은 하나만 넣고, 옮기는 파일의 프로젝트를 앞세운다
	 * @throws CoreException 목록을 읽을 수 없는 경우
	 */
	private Set<IFile> files() throws CoreException {
		Set<IProject> projects = new LinkedHashSet<>(_projects);
		projects.addAll(List.of(ResourcesPlugin.getWorkspace().getRoot().getProjects()));
		Set<IFile> all = new LinkedHashSet<>();
		for (IProject project : projects) {
			ProjectLinkCheck.collect(project, all);
		}
		Set<Path> seen = new HashSet<>();
		List<IFile> unique = new ArrayList<>(all);
		unique.removeIf(file -> path(file) == null || !file.exists() || !seen.add(path(file)));
		return new LinkedHashSet<>(unique);
	}

	/**
	 * @param file Markdown 파일
	 * @return 지금 내용. 에디터에 열려 있으면 저장하지 않은 내용
	 * @throws CoreException 파일을 열 수 없는 경우
	 * @throws IOException   파일을 읽을 수 없는 경우
	 */
	private static String text(IFile file) throws CoreException, IOException {
		ITextFileBuffer buffer = FileBuffers.getTextFileBufferManager().getTextFileBuffer(file.getFullPath(),
				LocationKind.IFILE);
		if (buffer != null) {
			return buffer.getDocument().get();
		}
		try (InputStream in = file.getContents(true)) {
			return LinkChecker.stripBom(new String(in.readAllBytes(), file.getCharset()));
		}
	}

	/**
	 * @param resource 자원
	 * @return 파일 시스템의 위치. 로컬 파일이 아니면 null
	 */
	private static Path path(IResource resource) {
		return resource.getLocation() == null ? null : resource.getLocation().toFile().toPath().normalize();
	}
}

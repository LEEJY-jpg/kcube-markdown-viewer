package com.kcube.md.compare;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Comparator;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.team.core.RepositoryProvider;
import org.eclipse.team.core.history.IFileHistory;
import org.eclipse.team.core.history.IFileHistoryProvider;
import org.eclipse.team.core.history.IFileRevision;

import com.kcube.md.link.LinkChecker;

/**
 * 파일의 커밋 이력. 이클립스의 Team API 를 거치므로 EGit 에 직접 의존하지 않는다.
 */
final class GitHistory {

	private GitHistory() {
	}

	/**
	 * @param file    파일
	 * @param monitor 진행 상황
	 * @return 새것부터의 이력. 프로젝트를 저장소와 공유하지 않았거나 커밋한 적이 없으면 빈 배열
	 */
	static IFileRevision[] revisions(IFile file, IProgressMonitor monitor) {
		RepositoryProvider provider = RepositoryProvider.getProvider(file.getProject());
		IFileHistoryProvider histories = provider == null ? null : provider.getFileHistoryProvider();
		IFileHistory history = histories == null ? null
				: histories.getFileHistoryFor(file, IFileHistoryProvider.NONE, monitor);
		if (history == null) {
			return new IFileRevision[0];
		}
		IFileRevision[] revisions = history.getFileRevisions().clone();
		// 같은 시각의 커밋은 저장소가 준 순서를 지킨다
		Arrays.sort(revisions, Comparator.comparingLong(IFileRevision::getTimestamp).reversed());
		return revisions;
	}

	/**
	 * @param revision 커밋 시점의 파일
	 * @param charset  문자 인코딩
	 * @param monitor  진행 상황
	 * @return 내용
	 * @throws CoreException 읽을 수 없는 경우
	 * @throws IOException   읽을 수 없는 경우
	 */
	static String text(IFileRevision revision, String charset, IProgressMonitor monitor)
			throws CoreException, IOException {
		try (InputStream in = revision.getStorage(monitor).getContents()) {
			return LinkChecker.stripBom(new String(in.readAllBytes(), charset));
		}
	}
}

package com.kcube.md.refactor;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.ltk.core.refactoring.Change;
import org.eclipse.ltk.core.refactoring.RefactoringStatus;
import org.eclipse.ltk.core.refactoring.participants.CheckConditionsContext;
import org.eclipse.ltk.core.refactoring.participants.ISharableParticipant;
import org.eclipse.ltk.core.refactoring.participants.RefactoringArguments;
import org.eclipse.ltk.core.refactoring.participants.RenameArguments;
import org.eclipse.ltk.core.refactoring.participants.RenameParticipant;

/**
 * 파일이나 폴더의 이름을 바꿀 때 그것을 가리키는 Markdown 링크도 고친다.
 */
public class RenameLinksParticipant extends RenameParticipant implements ISharableParticipant {

	/** 링크 수정. 한 번에 여러 파일을 바꿀 때 같은 문서를 두 번 고치지 않도록 하나로 모은다 */
	private final LinkUpdate _update = new LinkUpdate();

	/**
	 * @param element 이름을 바꿀 파일이나 폴더
	 * @return 링크를 고칠 수 있으면 true
	 */
	@Override
	protected boolean initialize(Object element) {
		return add(element, getArguments());
	}

	/**
	 * @param element   함께 이름을 바꿀 파일이나 폴더
	 * @param arguments 새 이름
	 */
	@Override
	public void addElement(Object element, RefactoringArguments arguments) {
		add(element, (RenameArguments) arguments);
	}

	/**
	 * @param element   이름을 바꿀 파일이나 폴더
	 * @param arguments 새 이름
	 * @return 링크를 고칠 수 있으면 true
	 */
	private boolean add(Object element, RenameArguments arguments) {
		return arguments.getUpdateReferences() && _update.add(element, null, arguments.getNewName());
	}

	/**
	 * @return 리팩토링 화면에 표시할 이름
	 */
	@Override
	public String getName() {
		return "Update Markdown links";
	}

	/**
	 * @param monitor 진행 상황
	 * @param context 고칠 파일을 알릴 곳
	 * @return 확인 결과
	 */
	@Override
	public RefactoringStatus checkConditions(IProgressMonitor monitor, CheckConditionsContext context) {
		return _update.check(monitor, context);
	}

	/**
	 * 주소는 파일을 옮기기 전의 위치로 찾아 두었으므로 먼저 고친다.
	 *
	 * @param monitor 진행 상황
	 * @return 링크 변경. 고칠 것이 없으면 null
	 */
	@Override
	public Change createPreChange(IProgressMonitor monitor) {
		return _update.change(this::getTextChange);
	}

	/**
	 * @param monitor 진행 상황
	 * @return 항상 null ({@link #createPreChange} 에서 모두 한다)
	 */
	@Override
	public Change createChange(IProgressMonitor monitor) {
		return null;
	}
}

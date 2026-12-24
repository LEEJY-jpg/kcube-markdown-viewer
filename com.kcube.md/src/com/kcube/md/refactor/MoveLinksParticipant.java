package com.kcube.md.refactor;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.ltk.core.refactoring.Change;
import org.eclipse.ltk.core.refactoring.RefactoringStatus;
import org.eclipse.ltk.core.refactoring.participants.CheckConditionsContext;
import org.eclipse.ltk.core.refactoring.participants.ISharableParticipant;
import org.eclipse.ltk.core.refactoring.participants.MoveArguments;
import org.eclipse.ltk.core.refactoring.participants.MoveParticipant;
import org.eclipse.ltk.core.refactoring.participants.RefactoringArguments;

/**
 * 파일이나 폴더를 옮길 때 그것을 가리키는 링크와, 옮긴 문서 안의 상대 주소를 고친다.
 */
public class MoveLinksParticipant extends MoveParticipant implements ISharableParticipant {

	/** 링크 수정. 한 번에 여러 파일을 옮길 때 같은 문서를 두 번 고치지 않도록 하나로 모은다 */
	private final LinkUpdate _update = new LinkUpdate();

	/**
	 * @param element 옮길 파일이나 폴더
	 * @return 링크를 고칠 수 있으면 true
	 */
	@Override
	protected boolean initialize(Object element) {
		return add(element, getArguments());
	}

	/**
	 * @param element   함께 옮길 파일이나 폴더
	 * @param arguments 옮길 곳
	 */
	@Override
	public void addElement(Object element, RefactoringArguments arguments) {
		add(element, (MoveArguments) arguments);
	}

	/**
	 * @param element   옮길 파일이나 폴더
	 * @param arguments 옮길 곳
	 * @return 링크를 고칠 수 있으면 true
	 */
	private boolean add(Object element, MoveArguments arguments) {
		return arguments.getUpdateReferences() && arguments.getDestination() instanceof IContainer container
				&& element instanceof IResource resource && _update.add(resource, container, resource.getName());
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

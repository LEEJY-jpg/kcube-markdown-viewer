package com.kcube.md.compare;

import org.eclipse.core.resources.IFile;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IPersistableElement;

/**
 * 렌더링 비교 편집기의 입력. 파일마다 편집기 하나가 열리며, 다음에 켤 때 되살리지 않는다.
 *
 * @param file 비교할 파일
 */
public record RenderedCompareInput(IFile file) implements IEditorInput {

	@Override
	public boolean exists() {
		return file.exists();
	}

	@Override
	public ImageDescriptor getImageDescriptor() {
		return null;
	}

	@Override
	public String getName() {
		return file.getName() + " (compare)";
	}

	@Override
	public IPersistableElement getPersistable() {
		return null;
	}

	@Override
	public String getToolTipText() {
		return file.getFullPath().toString();
	}

	@Override
	public <T> T getAdapter(Class<T> adapter) {
		return null;
	}
}

package com.kcube.md.prefs;

import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.ComboFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.StringFieldEditor;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.preferences.ScopedPreferenceStore;

/**
 * Window > Preferences 의 설정 화면.
 */
public class SettingsPage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {

	/**
	 * 항목을 한 줄에 하나씩 놓는 화면을 만든다.
	 */
	public SettingsPage() {
		super(GRID);
	}

	/**
	 * @param workbench 워크벤치
	 */
	@Override
	public void init(IWorkbench workbench) {
		setPreferenceStore(new ScopedPreferenceStore(InstanceScope.INSTANCE, Settings.NODE));
		setDescription("Settings for Markdown files.");
	}

	/**
	 * 설정 항목을 만든다.
	 */
	@Override
	protected void createFieldEditors() {
		Composite parent = getFieldEditorParent();
		addField(new ComboFieldEditor(Settings.FIRST_TAB, "&Tab shown when a file is opened:",
				new String[][] { { "Source", "source" }, { "Preview", "preview" }, { "Split", "split" } }, parent));
		StringFieldEditor folder = new StringFieldEditor(Settings.IMAGE_FOLDER, "Folder for pasted &images:", parent) {
			@Override
			protected boolean doCheckState() {
				return Settings.isRelativeFolder(getStringValue());
			}
		};
		folder.setEmptyStringAllowed(false);
		folder.setErrorMessage("Enter a folder relative to the document, such as images or ../assets.");
		folder.getTextControl(parent).setToolTipText("Relative to the folder of the document. Use . for the same folder.");
		addField(folder);
		addField(new BooleanFieldEditor(Settings.DOUBLE_CLICK, "&Double-click in the Preview opens the Source", parent));
		addField(new BooleanFieldEditor(Settings.FOLDING, "Enable &folding (for files opened from now on)", parent));
		addField(new BooleanFieldEditor(Settings.TOC_ON_SAVE, "&Update the table of contents on save", parent));
	}
}

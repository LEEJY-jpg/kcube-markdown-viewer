package com.kcube.md.prefs;

import java.util.Locale;

import org.eclipse.core.runtime.preferences.AbstractPreferenceInitializer;
import org.eclipse.core.runtime.preferences.DefaultScope;
import org.eclipse.core.runtime.preferences.IEclipsePreferences;

/**
 * 설정 화면의 기본값.
 */
public class SettingsDefaults extends AbstractPreferenceInitializer {

	/**
	 * 기본값을 넣는다. 이클립스가 이 플러그인의 기본값을 처음 읽을 때 부른다.
	 */
	@Override
	public void initializeDefaultPreferences() {
		IEclipsePreferences node = DefaultScope.INSTANCE.getNode(Settings.NODE);
		node.put(Settings.FIRST_TAB, Settings.Tab.PREVIEW.name().toLowerCase(Locale.ROOT));
		node.putBoolean(Settings.FOLDING, true);
		node.putBoolean(Settings.DOUBLE_CLICK, true);
		node.put(Settings.IMAGE_FOLDER, Settings.DEFAULT_IMAGE_FOLDER);
		node.putBoolean(Settings.TOC_ON_SAVE, false);
	}
}

package com.kcube.md.preview;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.IEclipsePreferences.IPreferenceChangeListener;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.osgi.service.prefs.BackingStoreException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Preview 배율과 목차 사이드바의 열림 상태를 워크스페이스 설정에 보관한다. 모든 Preview 가 같은 값을 쓰고 Eclipse 를 다시 켜도 유지된다.
 */
final class PreviewZoom {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(PreviewZoom.class);

	/** 설정 노드 이름 (번들 ID) */
	private static final String NODE = "com.kcube.md";

	/** 배율 설정 키 */
	private static final String KEY = "preview.zoom";

	/** 목차 사이드바 설정 키 */
	private static final String TOC_KEY = "preview.tocSidebar";

	/** 기본 배율(%) */
	private static final int DEFAULT_PERCENT = 100;

	private PreviewZoom() {
	}

	/**
	 * @return 저장된 배율(%)
	 */
	static int get() {
		return node().getInt(KEY, DEFAULT_PERCENT);
	}

	/**
	 * 배율을 바꾼다. 값이 달라지면 등록된 리스너가 호출된다. 파일에는 {@link #save()} 때 쓴다.
	 *
	 * @param percent 배율(%)
	 */
	static void set(int percent) {
		node().putInt(KEY, percent);
	}

	/**
	 * @return 목차 사이드바를 열어 두면 true
	 */
	static boolean toc() {
		return node().getBoolean(TOC_KEY, false);
	}

	/**
	 * @param open 목차 사이드바를 열어 두면 true
	 */
	static void setToc(boolean open) {
		node().putBoolean(TOC_KEY, open);
	}

	/**
	 * 바뀐 배율을 파일에 쓴다. 바뀐 것이 없으면 아무 일도 하지 않는다.
	 */
	static void save() {
		try {
			node().flush();
		} catch (BackingStoreException e) {
			if (_log.isWarnEnabled()) {
				_log.warn("Failed to save preview zoom", e);
			}
		}
	}

	/**
	 * @param listener 설정 변경 리스너
	 */
	static void addListener(IPreferenceChangeListener listener) {
		node().addPreferenceChangeListener(listener);
	}

	/**
	 * @param listener 설정 변경 리스너
	 */
	static void removeListener(IPreferenceChangeListener listener) {
		node().removePreferenceChangeListener(listener);
	}

	/**
	 * @return 워크스페이스 범위의 설정 노드
	 */
	private static IEclipsePreferences node() {
		return InstanceScope.INSTANCE.getNode(NODE);
	}
}

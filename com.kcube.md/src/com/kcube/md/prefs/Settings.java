package com.kcube.md.prefs;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import org.eclipse.core.runtime.Platform;

/**
 * 설정 화면에서 바꾸는 값. 값은 워크스페이스에 저장되고, 쓰는 곳에서 필요할 때마다 읽는다.
 */
public final class Settings {

	/** 설정 노드 이름 (번들 ID) */
	static final String NODE = "com.kcube.md";

	/** 설정 화면의 ID (plugin.xml) */
	public static final String PAGE_ID = "com.kcube.md.preferences";

	/** 파일을 열 때 먼저 보일 탭의 설정 키 */
	static final String FIRST_TAB = "editor.firstTab";

	/** 접기 설정 키 */
	static final String FOLDING = "editor.folding";

	/** 더블클릭으로 Source 를 여는 설정 키 */
	static final String DOUBLE_CLICK = "preview.doubleClick";

	/** 이미지 폴더 설정 키 */
	static final String IMAGE_FOLDER = "image.folder";

	/** 저장할 때 목차를 새로 고치는 설정 키 */
	static final String TOC_ON_SAVE = "toc.updateOnSave";

	/** 기본 이미지 폴더 */
	static final String DEFAULT_IMAGE_FOLDER = "images";

	/**
	 * 파일을 열 때 먼저 보일 탭. 이름을 소문자로 바꾼 것이 저장하는 값이다.
	 */
	public enum Tab {
		/** 텍스트 에디터 */
		SOURCE,
		/** 미리보기 (기본값) */
		PREVIEW,
		/** 나란히 보기 */
		SPLIT
	}

	private Settings() {
	}

	/** @return 파일을 열 때 먼저 보일 탭 */
	public static Tab firstTab() {
		String value = text(FIRST_TAB, "");
		for (Tab tab : Tab.values()) {
			if (tab.name().equalsIgnoreCase(value)) {
				return tab;
			}
		}
		return Tab.PREVIEW;
	}

	/** @return 새로 여는 Source 에서 접기를 쓰면 true */
	public static boolean folding() {
		return flag(FOLDING, true);
	}

	/** @return Preview 를 더블클릭해 Source 를 열면 true */
	public static boolean doubleClick() {
		return flag(DOUBLE_CLICK, true);
	}

	/** @return 저장할 때 목차를 새로 고치면 true */
	public static boolean tocOnSave() {
		return flag(TOC_ON_SAVE, false);
	}

	/** @return 붙여 넣은 이미지를 저장할 폴더. md 파일이 있는 폴더 기준의 상대 경로 */
	public static String imageFolder() {
		String folder = text(IMAGE_FOLDER, DEFAULT_IMAGE_FOLDER).trim();
		return isRelativeFolder(folder) ? folder : DEFAULT_IMAGE_FOLDER;
	}

	/**
	 * @param folder 폴더
	 * @return 상대 경로로 쓸 수 있으면 true
	 */
	static boolean isRelativeFolder(String folder) {
		// 다른 운영체제에서 가져온 설정도 있으므로 드라이브와 역슬래시는 어디서나 막는다
		if (folder.isBlank() || folder.startsWith("/") || folder.indexOf('\\') >= 0 || folder.indexOf(':') >= 0) {
			return false;
		}
		try {
			return !Path.of(folder.trim()).isAbsolute();
		} catch (InvalidPathException e) {
			return false;
		}
	}

	/**
	 * @param key      설정 키
	 * @param fallback 값이 없을 때 쓸 값
	 * @return 설정값
	 */
	private static String text(String key, String fallback) {
		return Platform.getPreferencesService().getString(NODE, key, fallback, null);
	}

	/**
	 * @param key      설정 키
	 * @param fallback 값이 없을 때 쓸 값
	 * @return 설정값
	 */
	private static boolean flag(String key, boolean fallback) {
		return Platform.getPreferencesService().getBoolean(NODE, key, fallback, null);
	}
}

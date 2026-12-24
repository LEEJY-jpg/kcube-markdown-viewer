package com.kcube.md.link;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 파일이나 폴더를 옮기거나 이름을 바꿀 때, 문서의 링크가 계속 같은 파일을 가리키도록 새 주소를 구한다.
 */
public final class MovedLinks {

	/** 옮기는 파일·폴더의 지금 위치 → 새 위치 */
	private final Map<Path, Path> _moves = new LinkedHashMap<>();

	/**
	 * 바꿀 주소 하나.
	 *
	 * @param offset 주소의 문서 안 위치
	 * @param length 지금 주소의 길이
	 * @param text   새 주소
	 */
	public record Edit(int offset, int length, String text) {
	}

	/**
	 * @param from 옮길 파일이나 폴더의 지금 위치
	 * @param to   새 위치
	 */
	public void add(Path from, Path to) {
		_moves.put(from.normalize(), to.normalize());
	}

	/**
	 * 문서에서 바꿔야 하는 주소를 찾는다. 이미 깨진 링크와, 옮겨도 그대로 맞는 링크는 건드리지 않는다.
	 *
	 * @param text Markdown 원문
	 * @param file 문서의 지금 위치
	 * @return 문서 순서의 바꿀 주소 목록
	 */
	public List<Edit> edits(String text, Path file) {
		List<Edit> edits = new ArrayList<>();
		Path folder = file.normalize().getParent();
		Path newFolder = moved(file.normalize()).getParent();
		for (MarkdownLink link : LinkScanner.scan(text)) {
			LinkTarget target = LinkTarget.of(folder, link.target());
			// '/' 로 시작하는 주소는 저장소나 사이트의 맨 위, file: 은 절대 주소라서 상대 경로로 바꾸지 않는다
			if (target.kind() != LinkTarget.Kind.FILE || target.url().startsWith("/")
					|| target.url().regionMatches(true, 0, "file:", 0, 5)) {
				continue;
			}
			Path moved = moved(target.path());
			if (moved.equals(target.path()) && newFolder.equals(folder) || moved.equals(resolve(newFolder, link.target()))
					|| !Files.exists(target.path())) {
				continue;
			}
			String raw = text.substring(link.targetOffset(), link.targetOffset() + link.targetLength());
			boolean angled = link.targetOffset() > 0 && text.charAt(link.targetOffset() - 1) == '<';
			String address = address(newFolder, moved, raw, angled);
			if (address != null) {
				edits.add(new Edit(link.targetOffset(), link.targetLength(), address));
			}
		}
		return edits;
	}

	/**
	 * @param path 파일이나 폴더의 지금 위치
	 * @return 옮긴 뒤의 위치. 옮기지 않으면 그대로
	 */
	private Path moved(Path path) {
		Path best = null;
		for (Path from : _moves.keySet()) {
			if (path.startsWith(from) && (best == null || from.getNameCount() > best.getNameCount())) {
				best = from;
			}
		}
		// 빈 경로를 이으면 끝에 구분자가 붙을 수 있어 같은 경로는 따로 다룬다
		return best == null ? path : best.equals(path) ? _moves.get(best) : _moves.get(best).resolve(best.relativize(path));
	}

	/**
	 * @param folder 문서의 폴더
	 * @param url    링크 주소
	 * @return 가리키는 파일. 알 수 없으면 null
	 */
	private static Path resolve(Path folder, String url) {
		return LinkTarget.of(folder, url).path();
	}

	/**
	 * @param folder 문서의 새 폴더
	 * @param target 링크된 파일의 새 위치
	 * @param raw    지금 주소의 원문
	 * @param angled 꺾쇠 안의 주소면 true
	 * @return 새 상대 주소. {@code ./} 시작, 끝의 {@code /}, {@code #} 과 {@code ?} 뒤는 지금 주소를 따른다. 다른 드라이브라
	 *         상대 주소로 쓸 수 없으면 null
	 */
	private static String address(Path folder, Path target, String raw, boolean angled) {
		String relative;
		try {
			relative = folder.relativize(target).toString().replace(folder.getFileSystem().getSeparator(), "/");
		} catch (IllegalArgumentException e) {
			return null;
		}
		int end = 0;
		while (end < raw.length() && raw.charAt(end) != '#' && raw.charAt(end) != '?') {
			end++;
		}
		String path = relative.isEmpty() ? "." : LinkTarget.encode(relative, angled);
		if (raw.startsWith("./") && !path.startsWith(".")) {
			path = "./" + path;
		}
		if (end > 0 && raw.charAt(end - 1) == '/') {
			path += "/";
		}
		return path + raw.substring(end);
	}
}

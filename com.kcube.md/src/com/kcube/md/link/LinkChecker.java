package com.kcube.md.link;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.kcube.md.util.EditorInputs;

/**
 * 링크가 가리키는 파일과 헤딩이 실제로 있는지 확인한다. 웹 주소는 확인하지 않는다 (네트워크를 쓰지 않는다).
 * <p>
 * 파일을 읽으므로 UI 스레드가 아닌 곳에서 부른다.
 */
public final class LinkChecker {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(LinkChecker.class);

	/** 헤딩을 확인하려고 읽는 파일의 최대 크기 */
	private static final long MAX_FILE_SIZE = 5_000_000;

	/** 기억해 두는 문서 수. 넘으면 모두 버리고 다시 채운다 */
	private static final int CACHE_LIMIT = 50;

	/** 링크된 문서의 헤딩 (파일이 바뀌면 다시 읽는다) */
	private static final Map<Path, Cached> CACHE = new ConcurrentHashMap<>();

	/**
	 * 읽어 둔 문서의 헤딩.
	 *
	 * @param modified 읽었을 때의 수정 시각(ms)
	 * @param size     읽었을 때의 크기
	 * @param anchors  헤딩
	 */
	private record Cached(long modified, long size, HeadingAnchors anchors) {
	}

	/**
	 * 깨진 링크 하나.
	 *
	 * @param link   링크
	 * @param reason 깨진 이유
	 */
	record Broken(MarkdownLink link, String reason) {
	}

	private LinkChecker() {
	}

	/**
	 * 문서에서 깨진 링크를 찾는다.
	 *
	 * @param text   Markdown 원문
	 * @param folder 문서의 폴더 (모르면 null)
	 * @return 문서 순서의 깨진 링크 목록
	 */
	static List<Broken> broken(String text, Path folder) {
		List<Broken> broken = new ArrayList<>();
		HeadingAnchors own = null;
		for (MarkdownLink link : LinkScanner.scan(text)) {
			LinkTarget target = LinkTarget.of(folder, link.target());
			if (own == null && target.kind() == LinkTarget.Kind.ANCHOR) {
				own = new HeadingAnchors(text);
			}
			String reason = problem(target, own);
			if (reason != null) {
				broken.add(new Broken(link, reason));
			}
		}
		return broken;
	}

	/**
	 * 링크가 깨졌는지 확인한다.
	 *
	 * @param target 링크 대상
	 * @param own    링크를 적은 문서의 헤딩 (null 이면 같은 문서 안의 링크는 확인하지 않는다)
	 * @return 깨진 이유. 멀쩡하거나 확인할 수 없는 링크면 null
	 */
	public static String problem(LinkTarget target, HeadingAnchors own) {
		if (target.kind() == LinkTarget.Kind.ANCHOR) {
			return own == null || own.mayContain(target.fragment()) ? null : headingNotFound(target.fragment(), null);
		}
		// '/' 로 시작하는 주소는 저장소나 사이트의 맨 위를 뜻하는 경우가 많아 로컬 파일로 단정할 수 없다
		if (target.kind() != LinkTarget.Kind.FILE || target.url().startsWith("/")) {
			return null;
		}
		Path path = target.path();
		if (!Files.exists(path)) {
			return "File not found: " + path;
		}
		if (target.fragment().isEmpty() || !EditorInputs.isMarkdown(path)) {
			return null;
		}
		HeadingAnchors anchors = anchors(path);
		return anchors == null || anchors.mayContain(target.fragment()) ? null
				: headingNotFound(target.fragment(), path);
	}

	/**
	 * @param fragment 찾지 못한 이름
	 * @param path     찾아본 파일 (같은 문서면 null)
	 * @return 안내 문구
	 */
	private static String headingNotFound(String fragment, Path path) {
		return "Heading not found: #" + fragment + (path == null ? "" : " in " + path.getFileName());
	}

	/**
	 * 문서의 헤딩을 읽는다.
	 *
	 * @param path Markdown 파일
	 * @return 헤딩. 읽을 수 없거나 너무 크면 null
	 */
	static HeadingAnchors anchors(Path path) {
		try {
			BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class);
			if (!attributes.isRegularFile() || attributes.size() > MAX_FILE_SIZE) {
				return null;
			}
			long modified = attributes.lastModifiedTime().toMillis();
			Cached cached = CACHE.get(path);
			if (cached == null || cached.modified() != modified || cached.size() != attributes.size()) {
				// 잘못된 바이트가 있어도 읽히도록 직접 디코딩한다
				String text = stripBom(new String(Files.readAllBytes(path), StandardCharsets.UTF_8));
				cached = new Cached(modified, attributes.size(), new HeadingAnchors(text));
				if (CACHE.size() >= CACHE_LIMIT) {
					CACHE.clear();
				}
				CACHE.put(path, cached);
			}
			return cached.anchors();
		} catch (IOException e) {
			if (_log.isDebugEnabled()) {
				_log.debug("Failed to read linked file {}", path, e);
			}
			return null;
		}
	}

	/**
	 * @param text 파일에서 읽은 글
	 * @return 맨 앞의 BOM 을 뺀 글. 에디터의 문서에도 BOM 은 들어가지 않는다
	 */
	public static String stripBom(String text) {
		return text.startsWith("\uFEFF") ? text.substring(1) : text;
	}
}

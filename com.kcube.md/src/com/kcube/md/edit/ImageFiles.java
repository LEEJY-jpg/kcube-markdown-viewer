package com.kcube.md.edit;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;

import com.kcube.md.link.LinkTarget;

/**
 * 붙여 넣거나 끌어다 놓은 이미지를 문서 옆의 폴더에 저장하고, 문서에 넣을 이미지 문법을 만든다.
 */
final class ImageFiles {

	/** 이미지를 저장하는 폴더 이름 (md 파일이 있는 폴더 기준) */
	static final String FOLDER = "images";

	/** Preview 가 보여 줄 수 있는 이미지 파일 */
	private static final Pattern IMAGE = Pattern.compile("(?i).+\\.(?:png|jpe?g|gif|svg|webp|bmp|ico|avif)");

	/** 화면을 갈무리한 이미지의 파일 이름 */
	private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("'image-'yyyyMMdd-HHmmss", Locale.ROOT);

	private ImageFiles() {
	}

	/**
	 * @param file 파일
	 * @return 이미지 파일이면 true
	 */
	static boolean isImage(Path file) {
		return file.getFileName() != null && IMAGE.matcher(file.getFileName().toString()).matches() && Files.isRegularFile(file);
	}

	/**
	 * 이미지 파일을 가리키는 문법을 만든다. 문서와 다른 프로젝트에 있는 파일은 이미지 폴더로 복사한다.
	 *
	 * @param folder md 파일이 있는 폴더
	 * @param file   이미지 파일
	 * @return 이미지 문법
	 * @throws IOException   복사할 수 없는 경우
	 * @throws CoreException 워크스페이스에 반영할 수 없는 경우
	 */
	static String link(Path folder, Path file) throws IOException, CoreException {
		Path base = folder.toAbsolutePath().normalize();
		Path source = file.toAbsolutePath().normalize();
		Path target = source.startsWith(project(base)) ? source : save(base, source.getFileName().toString(), Files.readAllBytes(source));
		String name = source.getFileName().toString();
		String alt = name.substring(0, name.lastIndexOf('.')).replaceAll("[\\\\\\[\\]|`*_<]", "\\\\$0");
		return markdown(base, target, alt);
	}

	/**
	 * 클립보드의 이미지를 저장하고 그 파일을 가리키는 문법을 만든다.
	 *
	 * @param folder md 파일이 있는 폴더
	 * @param png    PNG 파일 내용
	 * @return 이미지 문법
	 * @throws IOException   저장할 수 없는 경우
	 * @throws CoreException 워크스페이스에 반영할 수 없는 경우
	 */
	static String link(Path folder, byte[] png) throws IOException, CoreException {
		Path base = folder.toAbsolutePath().normalize();
		return markdown(base, save(base, LocalDateTime.now().format(NAME) + ".png", png), "");
	}

	/**
	 * @param base   md 파일이 있는 폴더
	 * @param target 이미지 파일
	 * @param alt    대체 글
	 * @return 상대 경로로 쓴 이미지 문법
	 */
	private static String markdown(Path base, Path target, String alt) {
		StringBuilder url = new StringBuilder();
		for (Path name : base.relativize(target)) {
			url.append(url.isEmpty() ? "" : "/").append(LinkTarget.encode(name.toString(), false));
		}
		return "![" + alt + "](" + url + ")";
	}

	/**
	 * @param folder md 파일이 있는 폴더
	 * @return 복사하지 않고 상대 경로로 가리킬 수 있는 범위. 워크스페이스의 프로젝트이고, 프로젝트가 없으면 이 폴더
	 */
	private static Path project(Path folder) {
		for (IContainer container : root().findContainersForLocationURI(folder.toUri())) {
			if (container.getProject() != null && container.getProject().getLocation() != null) {
				return container.getProject().getLocation().toPath().normalize();
			}
		}
		return folder;
	}

	/**
	 * 이미지 폴더에 파일을 저장한다. 이름이 같고 내용이 다른 파일이 있으면 뒤에 번호를 붙이고, 내용까지 같으면 있던 파일을 쓴다.
	 *
	 * @param base    md 파일이 있는 폴더
	 * @param name    파일 이름
	 * @param content 파일 내용
	 * @return 저장한 파일
	 * @throws IOException   저장할 수 없는 경우
	 * @throws CoreException 워크스페이스에 반영할 수 없는 경우
	 */
	private static Path save(Path base, String name, byte[] content) throws IOException, CoreException {
		Path folder = Files.createDirectories(base.resolve(FOLDER));
		int dot = name.lastIndexOf('.');
		for (int i = 0;; i++) {
			Path file = folder.resolve(i == 0 ? name : name.substring(0, dot) + "-" + i + name.substring(dot));
			try {
				Files.copy(new ByteArrayInputStream(content), file);
				refresh(file);
				return file;
			} catch (FileAlreadyExistsException e) {
				if (Files.isRegularFile(file) && Files.size(file) == content.length
						&& Arrays.equals(Files.readAllBytes(file), content)) {
					return file;
				}
			}
		}
	}

	/**
	 * 새 파일이 Project Explorer 에 바로 보이게 한다.
	 *
	 * @param file 새 파일
	 * @throws CoreException 워크스페이스에 반영할 수 없는 경우
	 */
	private static void refresh(Path file) throws CoreException {
		for (IFile resource : root().findFilesForLocationURI(file.toUri())) {
			resource.refreshLocal(IResource.DEPTH_ZERO, null);
		}
	}

	/** @return 워크스페이스 루트 */
	private static IWorkspaceRoot root() {
		return ResourcesPlugin.getWorkspace().getRoot();
	}
}

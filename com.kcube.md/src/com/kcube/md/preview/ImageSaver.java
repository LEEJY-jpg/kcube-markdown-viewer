package com.kcube.md.preview;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.Locale;
import java.util.function.BiFunction;
import java.util.regex.Pattern;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Shell;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Preview 의 크게 보기 화면에서 다이어그램(SVG·PNG)이나 그림을 파일로 저장한다.
 */
final class ImageSaver {

	/** 로거 */
	private static final Logger _log = LoggerFactory.getLogger(ImageSaver.class);

	/** 복사해 저장할 수 있는 그림 파일 */
	private static final Pattern IMAGE_FILE = Pattern.compile("(?i).*\\.(png|jpe?g|gif|svg|webp|bmp|ico)");

	/** 저장할 파일을 묻는 방법 (테스트에서 바꾼다). 취소하면 null */
	static BiFunction<Shell, String, String> _chooser = ImageSaver::choose;

	private ImageSaver() {
	}

	/**
	 * @param shell 대화상자의 부모
	 * @param kind  {@code svg}(data 는 SVG 글), {@code png}(data URI), {@code file}(그림 주소)
	 * @param data  저장할 내용
	 */
	static void save(Shell shell, String kind, String data) {
		try {
			Path source = "file".equals(kind) && data.startsWith("file:") ? source(data) : null;
			String name = source != null ? source.getFileName().toString()
					: "svg".equals(kind) ? "diagram.svg" : "png".equals(kind) ? "diagram.png" : "image.png";
			byte[] bytes = source != null ? null : bytes(kind, data);
			if (source == null && bytes == null) {
				return;
			}
			String target = _chooser.apply(shell, name);
			if (target != null) {
				Files.write(Path.of(target), bytes != null ? bytes : Files.readAllBytes(source));
			}
		} catch (IOException | IllegalArgumentException e) {
			if (_log.isWarnEnabled()) {
				_log.warn("Failed to save the image", e);
			}
			MessageDialog.openError(shell, "Save Image", "Failed to save the image: " + e.getMessage());
		}
	}

	/**
	 * @param url 그림의 file: 주소
	 * @return 그림 파일. 그림이 아니거나 파일이 없으면 예외
	 * @throws IOException 저장할 수 있는 그림 파일이 아닌 경우
	 */
	private static Path source(String url) throws IOException {
		Path path = Paths.get(URI.create(url.replaceFirst("[?#].*$", "")));
		if (!IMAGE_FILE.matcher(path.getFileName().toString()).matches() || !Files.isRegularFile(path)) {
			throw new IOException("Not an image file: " + path);
		}
		return path;
	}

	/**
	 * @param kind 종류
	 * @param data SVG 글이나 data URI
	 * @return 파일 내용. 저장할 수 없는 주소면 null
	 */
	private static byte[] bytes(String kind, String data) {
		if ("svg".equals(kind)) {
			return data.getBytes(StandardCharsets.UTF_8);
		}
		int comma = data.indexOf(',');
		if (!data.startsWith("data:image/") || comma < 0 || !data.substring(0, comma).endsWith(";base64")) {
			return null;
		}
		return Base64.getMimeDecoder().decode(data.substring(comma + 1));
	}

	/**
	 * @param shell 대화상자의 부모
	 * @param name  제안할 파일 이름
	 * @return 고른 파일. 취소하면 null
	 */
	private static String choose(Shell shell, String name) {
		FileDialog dialog = new FileDialog(shell, SWT.SAVE);
		dialog.setText("Save Image");
		dialog.setFileName(name);
		int dot = name.lastIndexOf('.');
		if (dot > 0) {
			dialog.setFilterExtensions(new String[] { "*" + name.substring(dot).toLowerCase(Locale.ROOT), "*.*" });
		}
		dialog.setOverwrite(true);
		return dialog.open();
	}
}

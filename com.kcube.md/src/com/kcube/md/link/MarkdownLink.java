package com.kcube.md.link;

/**
 * 원문에서 찾은 링크 하나.
 *
 * @param offset       링크 전체({@code [글](주소)})의 문서 안 위치
 * @param length       링크 전체의 길이
 * @param targetOffset 주소의 문서 안 위치
 * @param targetLength 주소의 원문 길이
 * @param target       주소 (이스케이프를 푼 값)
 * @param image        이미지면 true
 */
public record MarkdownLink(int offset, int length, int targetOffset, int targetLength, String target, boolean image) {

	/**
	 * @param position 문서 안 위치
	 * @return 링크 안의 위치면 true
	 */
	boolean contains(int position) {
		return position >= offset && position < offset + length;
	}

	/**
	 * @param position 문서 안 위치
	 * @return 주소 안의 위치면 true
	 */
	boolean targetContains(int position) {
		return position >= targetOffset && position < targetOffset + targetLength;
	}
}

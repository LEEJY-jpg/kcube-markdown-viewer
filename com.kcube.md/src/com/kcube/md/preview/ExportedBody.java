package com.kcube.md.preview;

import java.util.List;

/**
 * JS 뷰어(export.js)가 만든 내보내기용 본문.
 *
 * @param token        이미지 자리 표시 이름의 앞부분. 본문의 <code>src="token-번호"</code> 를 이미지 내용으로 바꾼다
 * @param html         본문 HTML
 * @param title        첫 번째 h1 의 텍스트 (없으면 빈 문자열)
 * @param imageUrls    번호 순서의 이미지 file: 주소
 * @param imageSources 번호 순서의 원래 src 값 (이미지를 읽을 수 없을 때 되돌린다)
 */
public record ExportedBody(String token, String html, String title, List<String> imageUrls, List<String> imageSources) {
}

package com.kcube.md.link;

/**
 * 링크 조각({@code #제목})이 가리키는 자리를 스스로 보여 줄 수 있는 에디터.
 */
public interface AnchorRevealer {

	/**
	 * 지금 보이는 탭에서 해당 자리로 이동한다. 찾지 못하면 아무 일도 하지 않는다.
	 *
	 * @param fragment {@code #} 을 뺀 조각 (디코딩한 값)
	 */
	void revealAnchor(String fragment);
}

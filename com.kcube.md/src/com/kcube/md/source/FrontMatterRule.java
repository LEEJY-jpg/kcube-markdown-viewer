package com.kcube.md.source;

import java.util.Iterator;

import org.eclipse.jface.text.rules.ICharacterScanner;
import org.eclipse.jface.text.rules.IPredicateRule;
import org.eclipse.jface.text.rules.IToken;
import org.eclipse.jface.text.rules.ITokenScanner;
import org.eclipse.jface.text.rules.Token;

import com.kcube.md.util.FrontMatter;

/**
 * 문서 맨 앞의 front matter 를 하나의 파티션으로 잡는다. 앞부분만 보고는 front matter 인지 알 수 없으므로 파티션 중간부터 이어서
 * 검사하지(resume) 않는다. 그때 스캐너는 파티션 처음으로 돌아가 다시 검사한다.
 */
class FrontMatterRule implements IPredicateRule {

	/** 성공 시 돌려줄 토큰 (파티션 종류) */
	private final IToken _token;

	/**
	 * @param token 성공 시 돌려줄 토큰
	 */
	FrontMatterRule(IToken token) {
		_token = token;
	}

	/**
	 * @return 성공 시 돌려줄 토큰
	 */
	@Override
	public IToken getSuccessToken() {
		return _token;
	}

	/**
	 * @param scanner 스캐너
	 * @return front matter 면 성공 토큰, 아니면 {@link Token#UNDEFINED}
	 */
	@Override
	public IToken evaluate(ICharacterScanner scanner) {
		return evaluate(scanner, false);
	}

	/**
	 * @param scanner 스캐너
	 * @param resume  파티션 중간부터 이어서 검사하면 true
	 * @return front matter 면 성공 토큰, 아니면 {@link Token#UNDEFINED}
	 */
	@Override
	public IToken evaluate(ICharacterScanner scanner, boolean resume) {
		if (resume || !(scanner instanceof ITokenScanner tokens) || tokens.getTokenOffset() != 0) {
			return Token.UNDEFINED;
		}
		Lines lines = new Lines(scanner);
		if (FrontMatter.count(lines) > 0) {
			return _token;
		}
		ScannerUtil.unread(scanner, lines._read);
		return Token.UNDEFINED;
	}

	/** 스캐너에서 한 줄씩 읽는다 */
	private static final class Lines implements Iterator<String> {

		/** 스캐너 */
		private final ICharacterScanner _scanner;

		/** 지금까지 읽은 글자 수 */
		private int _read;

		/**
		 * @param scanner 줄 맨 앞에 있는 스캐너
		 */
		private Lines(ICharacterScanner scanner) {
			_scanner = scanner;
		}

		/**
		 * @return 읽을 글자가 남았으면 true
		 */
		@Override
		public boolean hasNext() {
			int c = _scanner.read();
			_scanner.unread();
			return c != ICharacterScanner.EOF;
		}

		/**
		 * @return 다음 줄 (줄바꿈 문자 제외)
		 */
		@Override
		public String next() {
			StringBuilder line = new StringBuilder();
			int c;
			while ((c = _scanner.read()) != ICharacterScanner.EOF && c != '\n' && c != '\r') {
				line.append((char) c);
			}
			_scanner.unread();
			_read += line.length() + ScannerUtil.readLine(_scanner);
			return line.toString();
		}
	}
}

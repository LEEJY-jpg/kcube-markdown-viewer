package com.kcube.md.source;

import java.util.Iterator;

import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IRegion;
import org.eclipse.jface.text.ITypedRegion;
import org.eclipse.jface.text.Region;
import org.eclipse.jface.text.rules.FastPartitioner;

import com.kcube.md.util.FrontMatter;

/**
 * front matter 를 닫는 줄을 입력하면 문서 처음부터 다시 나누는 파티셔너. {@link FastPartitioner} 는 고친 줄부터만 다시 검사하므로
 * 그 줄보다 앞에서 시작하는 파티션이 새로 생기는 것을 알지 못한다.
 */
class MarkdownPartitioner extends FastPartitioner {

	/**
	 * 파티셔너를 만든다.
	 */
	MarkdownPartitioner() {
		super(MarkdownPartitions.createScanner(), MarkdownPartitions.CONTENT_TYPES);
	}

	/**
	 * @param e 문서 변경 내용
	 * @return 파티션이 바뀐 범위. 바뀌지 않았으면 null
	 */
	@Override
	public IRegion documentChanged2(DocumentEvent e) {
		IRegion changed = super.documentChanged2(e);
		IDocument document = e.getDocument();
		if (getActiveRewriteSession() != null || isFrontMatterUpToDate(document)) {
			return changed;
		}
		flushRewriteSession(); // 파티션을 모두 버린다. 다음에 파티션을 물을 때 처음부터 다시 나눈다
		return new Region(0, document.getLength());
	}

	/**
	 * @param document 문서
	 * @return 문서 맨 앞의 파티션이 지금 내용의 front matter 와 맞으면 true
	 */
	private boolean isFrontMatterUpToDate(IDocument document) {
		Lines lines = new Lines(document.get());
		int length = FrontMatter.count(lines) > 0 ? lines._offset : 0;
		ITypedRegion first = getPartition(0);
		return length == (MarkdownPartitions.FRONT_MATTER.equals(first.getType()) ? first.getLength() : 0);
	}

	/**
	 * 글을 첫 줄부터 한 줄씩 읽는다. CRLF 사이를 고치면 문서의 줄 정보(ILineTracker)가 실제 내용과 어긋날 수 있어 쓰지 않는다.
	 */
	private static final class Lines implements Iterator<String> {

		/** 글 */
		private final String _text;

		/** 다음에 읽을 위치 */
		private int _offset;

		/**
		 * @param text 글
		 */
		private Lines(String text) {
			_text = text;
		}

		/**
		 * @return 읽을 글자가 남았으면 true
		 */
		@Override
		public boolean hasNext() {
			return _offset < _text.length();
		}

		/**
		 * @return 다음 줄 (줄바꿈 문자 제외)
		 */
		@Override
		public String next() {
			int start = _offset;
			int end = start;
			while (end < _text.length() && _text.charAt(end) != '\n' && _text.charAt(end) != '\r') {
				end++;
			}
			_offset = Math.min(end + (_text.startsWith("\r\n", end) ? 2 : 1), _text.length());
			return _text.substring(start, end);
		}
	}
}

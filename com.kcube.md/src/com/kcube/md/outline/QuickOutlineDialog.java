package com.kcube.md.outline;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import org.eclipse.jface.dialogs.PopupDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.KeyListener;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;

/**
 * 헤딩 이름을 입력해 바로 이동하는 팝업. 위아래 화살표로 고르고 Enter 나 클릭으로 이동하며, Esc 로 닫는다.
 */
public final class QuickOutlineDialog extends PopupDialog {

	/** 팝업 크기 */
	private static final Point SIZE = new Point(480, 360);

	/** 문서 순서의 헤딩 */
	private final List<MarkdownHeading> _headings = new ArrayList<>();

	/** 처음에 골라 둘 줄. 이 줄이 속한 헤딩을 고른다 */
	private final int _line;

	/** 고른 헤딩을 받는 처리 */
	private final Consumer<MarkdownHeading> _onPick;

	/** 거르는 글자를 입력하는 칸 */
	private Text _filter;

	/** 걸러진 헤딩 목록 */
	private Table _table;

	/**
	 * @param parent 부모 셸
	 * @param roots  최상위 헤딩 목록
	 * @param line   지금 보고 있는 줄 (0 부터)
	 * @param onPick 고른 헤딩을 받는 처리
	 */
	public QuickOutlineDialog(Shell parent, List<MarkdownHeading> roots, int line, Consumer<MarkdownHeading> onPick) {
		super(parent, SWT.RESIZE, true, false, false, false, false, null, null);
		flatten(roots);
		_line = line;
		_onPick = onPick;
	}

	/**
	 * @param headings 헤딩 트리
	 */
	private void flatten(List<MarkdownHeading> headings) {
		for (MarkdownHeading heading : headings) {
			_headings.add(heading);
			flatten(heading.getChildren());
		}
	}

	@Override
	protected Control createDialogArea(Composite parent) {
		Composite area = (Composite) super.createDialogArea(parent);
		area.setLayout(new GridLayout());
		_filter = new Text(area, SWT.BORDER | SWT.SINGLE);
		_filter.setMessage("Type a heading name");
		_filter.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		_table = new Table(area, SWT.SINGLE | SWT.V_SCROLL | SWT.FULL_SELECTION | SWT.BORDER);
		_table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		_filter.addModifyListener(event -> fill(_filter.getText()));
		_filter.addKeyListener(KeyListener.keyPressedAdapter(event -> {
			if (event.keyCode == SWT.ARROW_DOWN || event.keyCode == SWT.ARROW_UP) {
				int step = event.keyCode == SWT.ARROW_DOWN ? 1 : -1;
				int next = _table.getSelectionIndex() + step;
				if (next >= 0 && next < _table.getItemCount()) {
					_table.setSelection(next);
				}
				event.doit = false;
			}
		}));
		_filter.addSelectionListener(SelectionListener.widgetDefaultSelectedAdapter(event -> pick()));
		_table.addSelectionListener(SelectionListener.widgetDefaultSelectedAdapter(event -> pick()));
		_table.addMouseListener(org.eclipse.swt.events.MouseListener.mouseUpAdapter(event -> {
			if (_table.getItem(new Point(event.x, event.y)) != null) {
				pick();
			}
		}));
		fill("");
		selectCurrent();
		return area;
	}

	/**
	 * @param typed 거르는 글자. 헤딩 글에 들어 있으면 보여 준다 (대소문자 무시)
	 */
	private void fill(String typed) {
		String wanted = typed.strip().toLowerCase(Locale.ROOT);
		_table.removeAll();
		for (MarkdownHeading heading : _headings) {
			if (heading.getText().toLowerCase(Locale.ROOT).contains(wanted)) {
				TableItem item = new TableItem(_table, SWT.NONE);
				item.setText("    ".repeat(heading.getLevel() - 1) + heading.getText());
				item.setData(heading);
			}
		}
		if (_table.getItemCount() > 0) {
			_table.setSelection(0);
		}
	}

	/** 보고 있는 줄이 속한 헤딩을 고른다. */
	private void selectCurrent() {
		for (int i = _headings.size() - 1; i >= 0; i--) {
			if (_headings.get(i).getLine() <= _line) {
				_table.setSelection(i);
				_table.showSelection();
				return;
			}
		}
	}

	/** 고른 헤딩으로 이동하고 닫는다. */
	private void pick() {
		int index = _table.getSelectionIndex();
		if (index >= 0) {
			MarkdownHeading heading = (MarkdownHeading) _table.getItem(index).getData();
			close();
			_onPick.accept(heading);
		}
	}

	@Override
	protected Control getFocusControl() {
		return _filter;
	}

	@Override
	protected Point getDefaultSize() {
		return SIZE;
	}

	/**
	 * @param size 팝업 크기
	 * @return 부모 창의 위쪽 가운데
	 */
	@Override
	protected Point getDefaultLocation(Point size) {
		Rectangle bounds = getParentShell().getBounds();
		return new Point(bounds.x + (bounds.width - size.x) / 2, bounds.y + bounds.height / 5);
	}
}

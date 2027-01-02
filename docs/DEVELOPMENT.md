# KCube Markdown Viewer — Requirements and Development Rules

[English](DEVELOPMENT.md) | [한국어](DEVELOPMENT_ko.md)

> Markdown viewer/editor plug-in for Eclipse
> Written: 2026-10-08 · Status: draft

---

## 1. Project overview

| Item | Description |
|---|---|
| Purpose | Edit Markdown files in Eclipse and preview the rendered result |
| Form | Eclipse plug-in (PDE, Plug-in Project) |
| Target files | `*.md`, `*.markdown` |
| Base asset | Reuses the existing **JavaScript-based Markdown viewer** |

## 2. Naming rules

| Category | Value |
|---|---|
| Project/repository name | `kcube-markdown-viewer` |
| Prefix | `kcube` (required) |
| Bundle ID (Bundle-SymbolicName) | `com.kcube.md` |
| Display name (Bundle-Name) | `KCube Markdown Viewer` |
| Root package | `com.kcube.md` |
| Editor ID | `com.kcube.md.editor` |
| Preview view ID | `com.kcube.md.preview` |
| Marketplace name | `KCube Markdown Viewer for Eclipse` |

- Bundle IDs and package names are **lower case, without hyphens**, in reverse-domain form.
- Do not put `Eclipse` at the beginning of the name (Eclipse Foundation trademark guidelines) → use the `... for Eclipse` form.
- When functionality is split, distinguish by suffix: `com.kcube.md.core`, `com.kcube.md.ui`.

## 3. Functional requirements

### 3.1 Multi-page editor (main feature)
- Works as the default editor when a `.md` file is opened (`default="true"`).
- **Source tab**: embeds the standard Eclipse `TextEditor` (`MarkdownTextEditor`, a subclass with a hidden side pane on the right).
  - Supports save, save as, undo/redo, find, and the dirty (*) indicator.
- **Preview tab**: loads the JS viewer into an SWT `Browser`.
  - Renders the latest content when switching to the Preview tab.
  - While the Preview tab is shown it listens to the document and re-renders after a 300 ms debounce, so a file reloaded from disk (such as after `git pull`) shows up without switching tabs.
  - F5 (`ActionFactory.REFRESH`, connected in `MarkdownEditorContributor` on every tab) calls `refreshFromDisk()`, which also re-renders the preview shown on the Preview or Split tab: a background job runs `refreshLocal` on the workspace file and Eclipse reloads the document; a file outside the workspace is reverted to disk if it changed. Unsaved edits are never overwritten. On any reload Eclipse restores only the cursor and scrolls to it, so `MarkdownTextEditor` puts the line that was at the top back (`IElementStateListener`). The viewer also passes F5 through `kcRefresh()`, for browsers that do not hand the key to Eclipse.
  - When a file is opened for the first time, the Preview tab is shown first, unless the preferences (3.20) say otherwise (the tab order stays Source, Preview, Split).
- **Split tab**: Source on the left, live preview on the right (half and half, adjustable by dragging the divider).
  - It creates no new control: it shares the Source tab's editor control. The tab item's data is the text editor, so editing key bindings and global actions behave exactly as in the Source tab.
  - The right-hand browser is created the first time the Split tab opens, and it tracks the document and scrolling only while the Split tab is active (`LivePreview`, the same 300 ms debounce and scroll sync as the 3.2 view).
- When switching tabs, global actions such as Undo/Copy/Find are connected to / disconnected from the active tab.

### 3.2 Markdown Preview view (supplementary feature)
- A separate view (`ViewPart`) placed next to the editor for **live preview**.
- Tracks the active editor (`IPartListener2`); only `.md` files are targeted.
- Detects document changes (`IDocumentListener`) and refreshes with a **300 ms debounce**.
- F5 reloads the file of the tracked editor from disk and re-renders, the same as in the editor (`DiskRefresh`, shared with 3.1). It also works when a plain Eclipse text editor is tracked.
- While the view is hidden behind another view, rendering and scroll sync are paused (`partHidden` → `LivePreview.setPaused(true)`). When it becomes visible again (`partVisible`), only the rendering or scroll sync skipped in the meantime is applied, in one pass; if nothing was skipped, the scroll position stays as it is.

### 3.3 Rendering approach
- Java does not convert Markdown itself; it **passes only the text to the JS viewer**.
- Calls `browser.execute("renderMarkdown(...)")`.
- Does not call it before the page has finished loading (`ProgressListener.completed`).
- The JS side replaces only the body and **keeps the scroll position**.
- A re-render **replaces only the top-level blocks that changed** (`patchContent()` in `viewer.js`).
  - The new HTML is parsed into a `<template>`, each top-level node's shape (`outerHTML`) is compared with the previous render, the unchanged nodes at the start and the end stay in the body, and only the changed nodes in the middle are removed and inserted. Editing a large document no longer lays out the whole page again, and images, mermaid diagrams, folded code, and `details` states stay as they are. Images that failed to load are tried again on every render (`retryFailedImages`).
  - When lines are added or removed above, the blocks below differ only in their line numbers, so the comparison rewrites `data-line` / `data-task-line` as offsets from the block's first line (`describeBlock`), and nodes that stay only get their line numbers corrected (`keepBlock`). **A new attribute that holds a source line number must be added to `LINE_ATTRIBUTES`.**
  - Post-processing that must not run twice (linking addresses inside code, fixing image paths) runs only on the inserted nodes (`prepareBlocks`). Work that is safe to repeat over the whole body (math, mermaid, table of contents, search, link checks) still covers everything.
  - Everything is drawn again when the folder URI changed, after the comparison view (`renderDiff`), or when other code is found to have added or removed top-level nodes of the body. **Code that changes the children of `#content` directly must say so with `contentBlocks = null`.**
- Syntax highlighting results are cached by language + source (`highlightCached`), so unchanged code blocks are not highlighted again. Only the results used by the latest render are kept, so editing a large code block does not pile up old results.
- Syntax: markdown-it defaults (CommonMark + tables, strikethrough, autolinks via `linkify`) plus GitHub extensions in the `js/gfm.js` plugin (written in-house, no external plugins).
  - Autolinks: only addresses with a protocol such as `http://` and mail addresses become links (the markdown-it 15 default). `www.example.com` and `README.md` stay as text. A Korean particle right after a mail address is left out of the link (`viewer.js`).
  - Task lists: `- [ ]` / `- [x]` → read-only checkboxes (`li.task-list-item`, `contains-task-list` on the list).
  - Alerts: a block quote whose first line is `[!NOTE]`/`[!TIP]`/`[!IMPORTANT]`/`[!WARNING]`/`[!CAUTION]` loses that line and becomes `blockquote.markdown-alert-*` with a title.
  - Footnotes: `[^name]` references and `[^name]: text` definitions (continuing on lines indented by 4). Definitions move to a `section.footnotes` at the end, numbered in reference order; unreferenced definitions are dropped. `#fn-N` / `#fnref-N` links jump back and forth.
- Math: the `js/math.js` plugin turns GitHub math syntax into KaTeX placeholders (`.kc-math`, TeX source in `data-tex`), and `renderMath()` fills them with KaTeX.
  - Inline `$…$` (no space after the opening `$` or before the closing `$`, no digit right after the closing `$`, so `$5 and $10` is not math), `` $`…`$ ``, and `$$…$$` inside a paragraph.
  - Blocks: `$$` … `$$` (including one-line `$$x$$`; no closing line means no math) and ```` ```math ```` code blocks.
  - `katex/katex.min.js`, `katex.min.css` and the woff2 fonts (about 590 KB) are loaded only when math first appears. After that, math is filled synchronously so heights are final before the scroll position is restored. Errors are shown in red for that formula only (`throwOnError: false`).
  - The font-forcing rule in `applyFont` excludes `.katex`, and search (`search.js`) skips math.
- Front matter: the `js/frontmatter.js` plugin shows the YAML between `---` and `---` (or `...`) at the very top of the file as a table (`table.kc-front-matter`).
  - It counts as front matter only if the first line that is not blank or a comment has the form `name: value`; otherwise the opening `---` stays a thematic break. Java's `util/FrontMatter` must use the same condition, because the Outline, table formatting, editing shortcuts, link checks, and Source colors all skip those lines.
  - It is not a full YAML parser: quotes and comments are removed, simple lists are joined with commas, and `|` / `>` text is supported. Nested values are shown as written, and if the block cannot be split into properties the original text is shown.
  - Line numbers (`data-line`) are not shifted. HTML export uses `title` from the front matter as the page title, before the first `h1`.
- Raw HTML: `js/html.js` picks the allowed tags and attributes and **writes them again from scratch**. The original text is never passed through, so scripts, event attributes, `class`, and `javascript:` addresses cannot reach the page.
  - Comments are hidden, and tags that are not allowed (`<script>`, `<iframe>`, `<video>`, ...) are shown as text. `style` accepts only properties such as colors, alignment, and sizes, and never `url()`. Of a `picture`, only its `img` is kept.
  - Java has the same list in `util/HtmlTags`, used to drop tags from the Outline and heading names. A test checks that the two lists match.
  - Going to a heading or a search match inside a closed `details` opens it, and rendering again keeps what the user opened or closed.
- List bullets: `MarkDownViewer.css` sets every `li` to `decimal`, which numbered `ul` items too; `viewer.css` fixes it with `ul > li { list-style-type: inherit }`.

### 3.4 Preview search
- Ctrl/Cmd+F opens a search bar at the top right of the Preview (**case-insensitive**, Korean supported).
- Enter / F3 moves to the next match, Shift+Enter to the previous one (wraps around); Esc or the ✕ button closes the bar and removes the highlights. A `n/m` counter is displayed. Only the first 1,000 matches are highlighted; when there are more, the counter reads `n/1000+`, so that search and re-rendering stay fast on large documents.
- Implemented in JS (`web/js/search.js`): matches in text nodes are wrapped in `<mark class="kc-hit">`, and the current match gets `kc-hit-active`.
- Not searched: the code block header (language label, copy button) and collapsed (hidden) code.
- While Hangul/IME composition is in progress the search is not run; it runs when composition ends.
- If the preview is re-rendered while the search bar is open (the user edits the source), the search is re-applied and the current match number is kept, without scrolling the page (`reapplySearch()`).
- When the Preview tab is active, the Eclipse **Find** global action is connected to opening this search bar (`MarkdownEditorContributor`, `MarkdownMultiPageEditor.openPreviewSearch()`). Special regular-expression characters in the query are treated as plain text.

### 3.5 Preview font
- The Preview uses the same font as the Source tab, i.e. the Eclipse text font (`JFaceResources.TEXT_FONT`).
- Java passes the font name and size (converted from pt to CSS px using the display DPI) with `applyFont(family, sizePx)` before each rendering. The viewer replaces its font style only when it differs, because replacing it restyles the whole document.
- Headings are sized relative to the body (h1 1.6em, h2 1.4em, h3 1.25em, h4 1.1em); code blocks and inline code use the body size.
- When the text font is changed in Preferences, the Preview is updated immediately.

### 3.6 Preview links
- Clicks on links in the Preview are handled in `viewer.js` (`onLinkClick`), never by browser navigation.
- `http(s)://` URLs inside code blocks (indented ones included) and inline code are turned into links after rendering by `linkCodeUrls()`. Clicking a link in inline code does not trigger copy.
- `#anchor` links scroll within the document: an element with that `id`, otherwise a heading whose GitHub-style slug matches (duplicates get `-1`, `-2`, ...).
- Other links are resolved against the md file's folder and passed to Java through the `kcOpenLink(url)` `BrowserFunction` (`PreviewLinks`); `LinkOpener` then opens them:
  - `http(s)`/`mailto` → system browser / mail client.
  - `file:` → Eclipse editor (workspace `IFile` when the file is in the workspace, otherwise the file store). `#L10` / `#L10-L20` / `#10` selects that line in text editors, and `other.md#heading` goes to that heading (3.15).
  - A missing file shows an information dialog.

### 3.7 Preview theme
- The Preview picks a light or dark theme from the Source tab (text editor) background: luminance below 128 means dark.
  - Background: `AbstractTextEditor.Color.Background` in the `EditorsUI` preference store (the value Eclipse's dark theme changes), or `SWT.COLOR_LIST_BACKGROUND` when "system default" is selected.
  - Preference changes (including theme switches) are applied immediately.
- In dark mode `applyTheme(true, background)` adds the `kc-dark` class to `<html>` and matches the page background to the editor. Styles are the `html.kc-dark` rules in `viewer.css` (code highlight colors included).
- mermaid chooses its `dark`/`default` theme from the page background, so diagrams are re-rendered when the theme changes.

### 3.8 Outline (table of contents)
- The editor provides `MarkdownOutlinePage` through the `IContentOutlinePage` adapter, so the Outline view shows the heading tree.
- Headings are found in Java by `HeadingParser` (ATX `#`, Setext `===`/`---`, skipping front matter, fenced code, math, and HTML blocks) and refreshed 500 ms after the document changes.
- Selecting a heading selects its line in the Source tab, or scrolls the Preview tab to it.
  - In the Preview, block elements carry their source line (`data-line`, 0-based, see 3.9) and `scrollToLine(line)` scrolls there.
  - `HeadingParser` line numbers must use the same basis as markdown-it token `map[0]`.

### 3.9 Scroll synchronization (Source ↔ Preview)
- A markdown-it core rule tags block elements (headings, paragraphs, lists/items, blockquotes, tables/rows, hr) with `data-line` = token `map[0]`; `fence`/`code_block` and the raw-HTML paragraph add it to their outer tag directly.
- `scrollToLine(line)` and `getTopLine()` map between source lines and the page's scroll position by interpolating between consecutive `data-line` blocks (fractional lines allowed), so they are inverses of each other.
- The block position list both functions use (`lineAnchors()`) is cached so it is not measured again on every scroll. It is measured again when the document height, the body height, or the window width changes, and every place that changes the body's content or shape (rendering, filling mermaid and math, zoom, opening the table of contents, fonts, folding code, toggling `details`, image loads) calls `invalidateLineAnchors()`. **New code that moves body blocks must call it too.** On old engines whose `getBoundingClientRect()` returns values divided by the zoom, nothing is cached while the zoom is not 100%.
- Switching editor tabs carries the position: Source → Preview scrolls to the Source's top visible line, Preview → Source puts the Preview's top line at the top of the Source (`MarkdownMultiPageEditor.pageChange`, `SourceScroll`).
- The Split and Source tabs are the same editor, so the position stays; Preview ↔ Split works like Preview ↔ Source.
- The *Markdown Preview* view and the Split tab preview follow the tracked editor's Source scrolling (`IViewportListener`, 30 ms coalescing) and re-sync after each re-render. Preview scrolling does not move the Source.
- Images and mermaid diagrams that finish loading after the scroll can still shift the position slightly.
- Double-clicking the Preview calls `kcEditSource(line, word)` and opens that line in the Source. In multi-line paragraphs and code blocks the line breaks inside the block are counted to find the exact line, and the word is selected when it appears only once in the line. Links, buttons, checkboxes, and `summary` are excluded. The Preview tab switches to the Source tab; the Split tab and the view go to the editor they follow.

### 3.10 Source syntax colors
- `MarkdownTextEditor` uses `MarkdownSourceViewerConfiguration`, which keeps the default text editor configuration (`TextSourceViewerConfiguration`: spell checking, hyperlinks, etc.) and only adds syntax colors (`source/` package).
- Multi-line syntax is split by a dedicated partitioning (`__kcube_markdown_partitioning`): fenced code blocks (<code>```</code>/<code>~~~</code>, up to the end of the document when there is no closing line), HTML comments, and front matter. The partitioner is attached to the document once, in `doSetInput`.
  - Eclipse's `FastPartitioner` rescans only from the edited line, so it cannot notice that typing the closing `---` turns the lines above into front matter. `MarkdownPartitioner` compares the result after each edit and splits the whole document again only when they differ.
- The body partition is colored by `MarkdownScanner`; rule order is priority.
  - Line start: ATX headings (whole line), thematic breaks and setext underlines, block quotes (whole line), list markers (marker only).
  - Inline (must close on the same line; ignored when the opening marker is followed by, or the closing marker preceded by, a space): backslash escapes, `code`, links/images/references, `<http…>`, `**bold**`/`__bold__`, `~~strike~~`, `*italic*`. `_italic_` is not matched because it misfires on snake_case.
- Colors come in a light and a dark set chosen by the editor background (same rule as 3.7, `EditorTheme`). When the background preference changes, the same tokens get new colors and the text is repainted (`handlePreferenceStoreChanged`).

### 3.11 Items to consider later
- [x] Math (KaTeX) — done (3.3)
- [x] GFM extensions (task lists, alerts, footnotes) — done (3.3)
- [x] Markdown syntax highlighting in the Source tab — done (3.10)
- [x] Table of contents (Outline view) — done (3.8)
- [x] Side-by-side Source | Preview tab — done (3.1 Split tab)
- [x] Scroll synchronization between editor and preview — done (3.9)
- [x] Code highlighting (highlight.js) — done
- [x] Search in the Preview — done (3.4)
- [x] Dark theme — done (3.7, based on the Eclipse editor background)
- [x] Open files in Eclipse when a preview link is clicked — done (3.6)

### 3.12 Preview zoom
- Ctrl/Cmd with `+` / `-` or the wheel changes the zoom by 10% (50% to 300%), and Ctrl/Cmd+0 resets it to 100%. The Source font is not changed.
- `js/zoom.js` sets CSS `zoom` on `#content` and keeps the source line at the top of the page in place. Older engines return `getBoundingClientRect()` divided by the zoom, which `viewportTop()` corrects.
- Images and mermaid diagrams shrunk to fit the page are capped at `100%` and would not grow, so the CSS variable `--kc-zoom` raises that cap by the zoom level. They scroll horizontally once wider than the page.
- JS reports the level to Java with `kcZoomChanged(percent)`; `PreviewZoom` stores it in the workspace preferences (`com.kcube.md/preview.zoom`) and every open preview follows.
- On the Split tab the Eclipse font zoom shortcuts run first, so `PreviewZoomHandler` takes over those commands while the preview has focus (`activeFocusControlId` condition in `plugin.xml`).

### 3.13 Export to HTML
- Command `com.kcube.md.command.exportHtml` (File menu, toolbar, Source context menu, Markdown Preview view toolbar). It is shown only while a Markdown editor is active.
- Writes a single HTML file, including unsaved edits. `exportHtml(token, markdown, baseUri)` in `js/export.js` renders separately and never touches the page on screen, so the result is always the same light-theme output regardless of the active tab, theme, zoom, or search.
- JS hands the body to Java with `kcExported(token, html, title, imageUrls, imageSources, error)`. `HtmlExporter` adds the CSS (including `css/export.css`), local images as data URIs, and the KaTeX CSS and fonts when there is math. Images that cannot be read get their original `src` back, and `http(s)` images keep their URL.
- The exported file has no scripts. Copy buttons and click handlers are removed, and headings get GitHub-style `id`s so links within the document work.
- The body uses the operating system's default font, because the reader may not have the Eclipse font.
- The mermaid configuration is global, so every diagram goes through the `drawMermaid()` queue one at a time to keep the export from mixing with a dark Preview.
- There is no separate PDF output: print the exported file from a browser (`@media print` in `export.css`). Bootstrap's print rules remove background colors and append the URL after every link, so they are left out of the export.

### 3.14 Table formatting (Source)
- Command `com.kcube.md.command.formatTable` (Ctrl/Cmd+Shift+F, Markdown menu, toolbar, Source context menu). It is enabled only while the editor on the Source or Split tab has the focus.
- Aligns the table at the cursor, or every table the selection touches. It never runs on save, to keep Git diffs clean, and a single undo restores the original.
- `TableFormatter` changes only spaces and the number of `-` in the delimiter row. It finds tables and splits cells with the same rules as markdown-it, so the Preview stays the same. For example, `|` inside inline code still splits a cell, and only `\|` is a literal.
- `BlockScanner` peels off quotes and lists one level at a time to find tables inside them, and skips fenced code, math, and HTML blocks. Ambiguous tables that could turn into another block when edited (such as one starting with `- a | b` and no leading `|`) and tables inside footnotes are left alone.
- `TextWidth` counts Korean, Chinese, and emoji as two columns and combining characters as zero. The table looks straight on screen only with a font whose Korean characters are exactly two columns wide (such as D2Coding).
- `TableCells` moves between cells with Tab / Shift+Tab and inserts or deletes rows and columns, aligning the table each time. Tab is handled by a `VerifyKeyListener`; Shift+Tab reaches Eclipse first as the shift-left command, so it is intercepted in the viewer's `doOperation(SHIFT_LEFT)`. Before the first `|`, or with several lines selected, the keys indent as usual.
- Editing shortcuts are bound to `com.kcube.md.sourceScope`, a child of the standard text editor scope, so they do not clash with other editors.

### 3.15 Links between documents
- One rule set for the Preview and the Source, in the `link/` package. `LinkTarget` resolves an address against the md file's folder, `HeadingAnchors` builds GitHub-style heading names (plus HTML `id`/`name`), and `LinkChecker` decides whether the target exists.
- Preview: `kcOpenLink(url)` opens the target and `AnchorRevealer` (implemented by the editor) scrolls to the heading, also in an editor that is already open. When diagrams or images above the heading finish loading later, the page is aligned again until the user scrolls.
- Broken links: after rendering, the Preview passes its links to Java with `kcCheckLinks(baseUri, hrefs)`; a background job checks them and calls `showBrokenLinks(baseUri, hrefs, reasons)`, which adds the `kc-broken` class and a tooltip. Exported files do not carry these marks.
- In the Source, `BrokenLinkMarker` adds `com.kcube.md.brokenLink` warning annotations 700 ms after an edit. Both are checked again when the editor gets the focus, so creating the missing file clears the mark.
- Not judged: web addresses and `/...` paths, because the root folder differs by site.
- Source editing: `MarkdownLinkDetector` (Ctrl/Cmd+click) and `LinkCompletion` (Ctrl+Space, or typing `(`, `/`, `#` inside a link). Completed paths are percent-encoded when needed; hidden files are not listed, and image links list only folders and images.
- `LinkScanner` finds links with the same rules as markdown-it for ordinary documents. Known differences: doubly nested parentheses in an address and inline code spanning several lines.
- The project-wide check (`com.kcube.md.command.checkLinks`) runs in `ProjectLinkCheck` as a background job. It reads the saved files and creates `com.kcube.md.brokenLinkProblem` markers. Derived folders, folders starting with a dot, and `node_modules` are skipped.
  - File changes are watched and checked again only while problems remain, so fixed links leave the list. Nothing is checked until the user runs the command, and the markers do not survive a restart.
- Rename and move: LTK participants in `com.kcube.md.refactor` look through the Markdown files of all open projects and update the links. The edits appear in the refactoring preview and are undone together with it.
  - `MovedLinks` works out the new addresses. Links that are already broken, links that stay correct, addresses starting with `/` or `file:`, and addresses in HTML tags are left alone. One participant collects every moved file (`ISharableParticipant`), so a document is not edited twice when several files move together.
  - Offsets refer to the content before the move, so the edits run first, in `createPreChange`. For a document open in an editor they apply to the unsaved content, and saving is left to the user.

### 3.16 Editing shortcuts (Source)
- Commands `com.kcube.md.command.bold` (Ctrl/Cmd+B), `.italic` (Ctrl/Cmd+I) and `.link` (Ctrl/Cmd+Alt+K), also in the Markdown menu. Ctrl/Cmd+B hides *Build All* while a Markdown Source has the focus. Ctrl/Cmd+K is left alone because it is Eclipse's *Find Next* and has no other default key.
- `EmphasisHandler` works on the selection, or on the word at the cursor. Emphasis cannot cross paragraphs or table cells, so each line (each cell in a table) is wrapped separately, without the list, quote, and heading markers. If every part already has the emphasis it is removed; otherwise it is added to the parts that lack it.
- With the cursor at the end of the emphasized text, the command moves the cursor past the closing mark, so typing can go on.
- `InlineText` pairs `*` and `_` with the CommonMark rules and never splits inline code, math, or a link address. When CommonMark does not recognize the result (for example `**예(보기)**는`, where a letter follows the closing mark after punctuation), the status line says so.
- `LinkHandler` puts the cursor in the address, or in the text when a web address was selected. Inside an existing link it selects the address.
- `ListContinuation` is the auto-edit strategy for Enter. It continues bullets, numbers, check boxes, and quotes; on an empty item it removes the marker, or goes back to the outer list. Following numbers are not renumbered, to keep Git diffs small, and a list that uses `1.` for every item keeps doing so. It does nothing in code, math, and HTML blocks.

### 3.17 Paste and drop (Source)
- The text viewer of `MarkdownTextEditor` offers each paste to `SmartPaste` first and falls back to the normal paste. Nothing is converted inside code blocks or rules, or in block selection mode.
- Image files come first, then text, then image data. Programs such as Excel put both text and a picture on the clipboard, so a picture is ignored when there is text.
- Images are saved in an `images` folder next to the md file (`ImageFiles`); the folder can be changed in the preferences. Screenshots are named `image-date-time.png`. A number is added when the name is taken, unless the content is the same, in which case the existing file is used. Files in the same project are not copied but linked with a relative path. Undo reverts the document only; the saved file stays.
- Pasting a single web address over selected text makes a link with the same rules as `LinkHandler`. If the selection is an address or already a link, it is simply replaced.
- Tab-separated text with at least two rows and two columns, and the same number of cells in every row, becomes a table (`PastedTable`). The first row is the header. If the first cell of every row is empty, it is treated as tab-indented text. Line breaks inside a cell become `<br>` and `|` becomes `\|`. Blank lines separate it from the text around it, and inside a list or quote it stays inside. Nothing is converted inside an existing table.
- A drop is handled only when every file is an image; other files open in an editor as Eclipse does. It wraps the Eclipse drop handling, so it does not work when text drag and drop is turned off in the preferences.

### 3.18 Table of contents (Source)
- Command `com.kcube.md.command.toc` writes a linked list of headings between `<!-- toc -->` and `<!-- tocstop -->` (the same markers as markdown-toc, so lists made by other tools are refreshed too). On save, an existing list is refreshed only when the preference (3.20) is on.
- `TableOfContents` includes only the headings below it, and leaves out the document title (a single leading H1) and headings inside quotes and lists. Link names come from `HeadingAnchors`, the same as the broken link check. It goes on the next blank line, so the paragraph or code block at the cursor is not split.
- Without an end marker, the list of `#` links that follows is treated as the table of contents.

### 3.19 Folding (Source)
- The viewer of `MarkdownTextEditor` is a `ProjectionViewer`. Commands and shortcuts are Eclipse's own `org.eclipse.ui.edit.text.folding.*`.
- `Folds` finds the ranges: a heading runs up to the next heading of the same or a higher level, and a block is any multi-line block that `BlockScanner` skips as a whole. Trailing blank lines stay visible, and headings inside quotes and lists are left out.
- `FoldingUpdater` looks again when typing pauses. A marker that still starts on the same line is resized rather than replaced, so it stays collapsed. The collapsed state is not stored; reopening a file shows everything expanded.
- With folded text, widget lines differ from document lines. Code that uses widget positions must convert them with `ITextViewerExtension5`.

### 3.20 Preferences
- Package `prefs`: `SettingsPage` is the page and `SettingsDefaults` holds the defaults. Other code reads values through `Settings` when it needs them. The node is `com.kcube.md`, the same as for the Preview zoom.
- The first tab and folding apply to editors opened afterwards; the rest applies at once.
- The image folder must be relative to the document. If imported preferences contain an unusable value, `images` is used.
- *Preferences...* in the context menu of the Source shows this page too.

### 3.21 Copy as rich text
- Command `com.kcube.md.command.copyRichText` (Markdown menu, toolbar, Source context menu, Markdown Preview view toolbar). It puts both HTML and the Markdown source (plain text) on the clipboard.
- When the Source is visible (Source or Split tab) and text is selected, the whole lines touched by the selection are copied; otherwise the whole document. The lines are rendered on their own, so reference links and footnotes defined outside them are not resolved.
- Rendering shares the HTML export path (the `richCopy` argument of `exportHtml`). Mail programs and Word drop `<style>` and classes, so `js/richcopy.js` writes the formatting into each tag's `style`.
- SVG cannot be pasted, so mermaid diagrams become PNG. A canvas cannot take `foreignObject`, so they are drawn again with `htmlLabels: false`. A diagram that cannot be drawn is left as source code.
- Math becomes TeX source, checkboxes become ☑/☐ characters, and links other than `http(s)` and `mailto` keep only their text. Local images are data URIs (the target program has to support them).

### 3.22 Quick Outline
- Command `com.kcube.md.command.quickOutline` (Ctrl/Cmd+O, Markdown menu). The key binding is in the window context so that it also works on the Preview tab; the handler is active only while a Markdown editor is.
- The headings of `HeadingParser` are shown in the `QuickOutlineDialog` popup. The heading of the current line is selected first, and picking one behaves like the Outline view.

### 3.23 New file and snippets
- `wizard/NewMarkdownFileWizard`: File > New > *Markdown File*. It writes the file name as a `#` title and opens the Source tab.
- `source/Snippets`: Ctrl+Space at the start of a line (only indentation and a word before the cursor) proposes snippets. The link completion (`LinkCompletion`) hands over when the cursor is not in a link. Front matter is proposed on the first line only.

### 3.24 Renumbering lists
- Command `com.kcube.md.command.renumberList` (Markdown menu). It renumbers the lists touched by the cursor or selection, nested lists included, counting from the number of the first item. A list written as all `1.` is counted up too.
- When the width of a number changes (`9.` → `10.`), the indentation of the lines belonging to that item changes with it (`ListNumbering`).

### 3.25 Renaming headings
- Command `com.kcube.md.command.renameHeading` (Markdown menu, Alt+Shift+R in Source). The raw text of the heading at the cursor is edited in an input dialog.
- `link/HeadingRename` compares the `HeadingAnchors` before and after to map old names to new ones (including `-1`, `-2` suffixes of duplicate headings that shift), and rewrites only the fragment of links pointing to them.
- Links in other documents are searched in all open projects and updated after a confirmation. Documents with unsaved changes are left unsaved. Undo reverts the current document only.
- Raw HTML `<a href="#...">` links and multi-line Setext headings are not updated.

### 3.26 Enlarging diagrams and images
- `web/js/lightbox.js`: hovering over a diagram, or an image of at least 80×40px, shows a ⤢ button. A button is used so that it does not clash with double-click (open in Source). Wheel to zoom, drag to move, Esc to close.
- Diagrams are redrawn with the light theme and SVG text (`plain`) and saved as SVG or PNG. Images are saved by copying the source file (web images have no save button).
- JS calls `kcSaveImage(kind, data)`; `preview/ImageSaver` asks for the target and writes it.

### 3.27 Table of contents sidebar in the Preview
- `web/js/toc.js`: the ☰ button at the top right opens and closes it; the button is hidden when there are no headings. Clicking an entry goes to the heading, and the current heading is highlighted while scrolling.
- The open state is saved in the workspace through `kcTocChanged(open)` and shared by all previews (`PreviewZoom`).

### 3.28 Reverse scrolling (Preview → Source)
- In the Split tab and the Markdown Preview view, scrolling the preview scrolls the Source to the same line (`LivePreview.followPreview`).
- Feedback loops are prevented: JS does not report scrolls to positions set by script, Java accepts reports only while the preview has focus or the mouse, and the Source position reached by following is not sent back to the preview.

### 3.29 Rendered Git compare
- *Compare with Git (Rendered)* opens a read-only editor (`compare/RenderedCompareEditor`) comparing the chosen commit with the current content, unsaved changes included. The current content is re-read when the editor gets focus again.
- The history is read through the Team API (`IFileHistoryProvider`), so there is no direct dependency on EGit. Commits are listed newest first, and the newest one is compared initially.
- `web/js/compare.js`: renders both sources and matches them block by block with a longest common subsequence. Lists, tables, and quotes are compared item by item and row by row; similar blocks get their differing words marked.
- Limits: images of the old document show the current files. If only something other than text changes (such as an image path), just the block is marked. Code blocks are marked per block and word, not per line.

## 4. Architecture

### 4.1 Layout

For update-site distribution, the project is organized as a **Maven Tycho multi-module** build. The module layout follows the same **flat layout directly under the root** as `kcube-maven-goals-plugin`. (See chapter 8 for details.)

```
kcube-markdown-viewer/
├── pom.xml                                 # parent POM (Tycho settings, p2 repository, module list)
├── .gitignore
├── com.kcube.md/                           # plug-in (the actual code)
│   ├── META-INF/MANIFEST.MF
│   ├── plugin.xml
│   ├── build.properties                    # must include web/ and icons/
│   ├── pom.xml                             # eclipse-plugin
│   ├── icons/md.png
│   ├── web/                                # existing JS viewer (works offline)
│   │   ├── viewer.html
│   │   ├── css/                            # bootstrap, highlight theme, MarkDownViewer.css, viewer.css, export.css (exported files only)
│   │   ├── js/                             # markdown-it, highlight.js, html.js, frontmatter.js, gfm.js, math.js, viewer.js, search.js, zoom.js, export.js, richcopy.js, lightbox.js, toc.js, compare.js
│   │   └── katex/                          # KaTeX 0.19.8 (min js/css, woff2 fonts)
│   └── src/com/kcube/md/
│       ├── editor/
│       │   ├── MarkdownMultiPageEditor.java    # Source/Preview/Split tab editor
│       │   ├── MarkdownTextEditor.java         # text editor shared by Source and Split (side pane)
│       │   └── MarkdownEditorContributor.java  # connects global actions
│       ├── views/
│       │   └── MarkdownPreviewView.java        # live preview view
│       ├── compare/                            # Rendered comparison with a Git commit
│       ├── outline/
│       │   ├── HeadingParser.java              # parses the heading tree
│       │   └── MarkdownOutlinePage.java        # Outline view page
│       ├── source/
│       │   ├── MarkdownSourceViewerConfiguration.java  # Source syntax color configuration
│       │   ├── MarkdownPartitions.java         # fenced code / comment / front matter partitioning
│       │   ├── MarkdownPartitioner.java        # splits again when front matter appears or ends
│       │   ├── MarkdownScanner.java            # body syntax token scanner
│       │   ├── MarkdownColors.java             # light/dark color tokens
│       │   ├── Folds.java, FoldingUpdater.java # find foldable ranges, keep fold markers current
│       │   └── *Rule.java, ScannerUtil.java    # front matter, fence, line-start, link, inline, escape rules
│       ├── preview/
│       │   ├── MarkdownBrowser.java            # wrapper that loads the JS viewer and calls rendering
│       │   ├── PreviewLinks.java               # opens and checks links clicked or shown in the Preview
│       │   └── LivePreview.java                # live refresh following an editor (view and Split)
│       ├── link/
│       │   ├── LinkTarget.java, LinkOpener.java    # resolves and opens an address
│       │   ├── LinkScanner.java, MarkdownLink.java # finds links in the Source
│       │   ├── HeadingAnchors.java             # GitHub-style heading names
│       │   ├── LinkChecker.java, BrokenLinkMarker.java # missing files and headings
│       │   ├── ProjectLinkCheck.java, CheckLinksHandler.java # project-wide check
│       │   ├── MovedLinks.java                 # new addresses for moved files
│       │   ├── TableOfContents.java            # building the table of contents
│       │   ├── LinkCompletion.java, LinkProposal.java  # path and heading completion
│       │   ├── MarkdownLinkDetector.java       # Ctrl/Cmd+click
│       │   └── AnchorRevealer.java             # implemented by editors that can go to a heading
│       ├── refactor/
│       │   ├── LinkUpdate.java                 # rename and move participants
│       │   └── RenameLinksParticipant.java, MoveLinksParticipant.java
│       ├── edit/
│       │   ├── FormatTableHandler.java         # Format Table command
│       │   ├── TableFormatter.java             # finds tables and aligns the columns
│       │   ├── TableCells.java, TableHandler.java # moving between cells, inserting and deleting rows and columns
│       │   ├── TextWidth.java                  # character width (Korean = 2)
│       │   ├── EmphasisHandler.java, LinkHandler.java, TocHandler.java  # Bold, Italic, Insert Link, table of contents commands
│       │   ├── InlineEdits.java, InlineText.java   # emphasis and link rules within a line
│       │   ├── ListContinuation.java           # Enter in lists and quotes
│       │   ├── SourceLines.java                # editable text of a line (no markers or code)
│       │   ├── SourceEdits.java                # shared by editing commands (single undo, status line)
│       │   ├── SmartPaste.java, ImageFiles.java    # paste and drop, saving images
│       │   └── PastedTable.java                # spreadsheet cells to a table
│       ├── prefs/
│       │   └── Settings.java, SettingsDefaults.java, SettingsPage.java # values, defaults, preference page
│       ├── export/
│       │   ├── ExportHtmlHandler.java          # Export to HTML command (target and result dialogs)
│       │   ├── CopyRichTextHandler.java        # Copy as Rich Text command
│       │   └── HtmlExporter.java               # adds CSS, images, and fonts and writes the HTML file; HTML for copying
│       └── util/
│           ├── BlockScanner.java               # quotes, lists, and code blocks (tables, headings, links)
│           ├── FrontMatter.java                # finds the front matter
│           ├── HtmlTags.java                   # raw HTML that the Preview treats as tags
│           ├── JsUtils.java                    # Java string → JS literal conversion
│           ├── EditorInputs.java               # md detection, image base path
│           ├── SourceScroll.java               # Source top line read/write (scroll sync)
│           └── EditorTheme.java                # editor background / dark detection (Preview theme and syntax colors)
├── com.kcube.md.tests/                     # tests (not part of the Feature, see chapter 7)
│   ├── src/com/kcube/md/**/*Test.java      # tests that need no display
│   ├── src/com/kcube/md/ui/*UiTest.java    # tests that start a workbench (-Pui-tests)
│   └── web/*.test.js                       # JS viewer tests (Node)
├── com.kcube.md.feature/                   # installation unit (Feature)
│   ├── feature.xml
│   ├── build.properties
│   └── pom.xml                             # eclipse-feature
└── com.kcube.md.update-site/               # update site (p2 repository)
    ├── category.xml
    └── pom.xml                             # eclipse-repository
```

### 4.2 Required bundles
- `org.eclipse.ui`
- `org.eclipse.ui.editors`
- `org.eclipse.ui.views` (Outline page)
- `org.eclipse.jface.text`
- `org.eclipse.core.runtime`
- `org.eclipse.core.resources`, `org.eclipse.core.filesystem` (opening linked files)
- `org.eclipse.ltk.core.refactoring` (optional: link updates on rename and move), `org.eclipse.core.filebuffers` (content of open documents)
- `org.slf4j.api`

### 4.3 plugin.xml extension points
- `org.eclipse.ui.editors` — registers the multi-page editor (`extensions="md,markdown"`)
- `org.eclipse.ui.views` — registers the Markdown category and the Preview view
- `org.eclipse.ui.commands`, `org.eclipse.ui.menus`, `org.eclipse.ui.handlers` — commands with their menu and toolbar entries. Source editing commands add shortcuts with `org.eclipse.ui.contexts` and `org.eclipse.ui.bindings`; they share the visibility condition `com.kcube.md.editorActive` from `org.eclipse.core.expressions.definitions`
- `org.eclipse.ui.editors.annotationTypes` and the marker extension points — broken link markers
- `org.eclipse.ltk.core.refactoring.renameParticipants`, `moveParticipants` — link updates on rename and move
- `org.eclipse.ui.preferencePages`, `org.eclipse.ui.keywords`, `org.eclipse.core.runtime.preferences` — preference page and defaults

### 4.4 Java ↔ JS integration rules
- JS entry points (called from Java with `browser.execute`): `renderMarkdown(markdown, baseUri)`, `applyFont(family, sizePx)`, `applyTheme(dark, background)`, `openSearch()`, `scrollToLine(line)`, `setZoom(percent)`, `stepZoom(direction, source)`, `exportHtml(token, markdown, baseUri, richCopy)`, `scrollToAnchor(fragment)`, `showBrokenLinks(baseUri, hrefs, reasons)`; `getTopLine()` is read with `browser.evaluate`
- Loading the viewer page: `FrameworkUtil.getBundle(...).getEntry("web/viewer.html")` → `FileLocator.toFileURL()` → `browser.setUrl()`. The `web/` resources are extracted only once per session; later browsers reuse the extracted address (`MarkdownBrowser._viewerUrl`)
- Always use `JsUtils.toJsString()` to pass strings
  - Escape `"`, `\`, `\n`, `\r`, ` `, ` `
  - Replace `<` with `<` (prevents `</script>` injection)

### 4.5 Third-party library versions

The files are bundled in `web/`. Latest versions and security advisories were checked on npm on 2027-01-02.

| Library | Used | Latest | File in the npm package → `web/` |
|---|---|---|---|
| markdown-it | 15.3.0 | 15.3.0 | `markdown-it`: `dist/browser/markdown-it.umd.min.js` → `js/markdown-it.min.js` |
| highlight.js | 11.13.0 | 11.13.0 | `@highlightjs/cdn-assets`: `highlight.min.js` → `js/`, `styles/default.min.css` → `css/` |
| Mermaid | 13.0.0 | 13.0.0 | `mermaid`: `dist/mermaid.min.js` → `js/` |
| KaTeX | 0.19.8 | 0.19.8 | `katex`: `dist/katex.min.js`, `dist/katex.min.css`, `dist/fonts/*.woff2` → `katex/` |
| Bootstrap (CSS only) | 3.2.0 | 5.3.9 (3.4.1 for 3.x) | `bootstrap`: `dist/css/bootstrap.css` → `css/` |

The build tool Tycho is at 4.0.13 (latest 5.0.4, not tried). It is not part of the distributed plugin.

**Why Bootstrap stays at 3.2.0**
- 5.3.9 removes the bar and indentation of plain block quotes, makes h5 and h6 as large as or larger than h4, and changes spacing, links, and code blocks. Its `scroll-behavior: smooth` on `:root` also breaks the scroll synchronization and search tests.
- 3.4.1 looks the same except for the link color, but its print rules start with `@media print {\n  *,`, which `HtmlExporter` does not remove, so that code has to change with it.
- The security advisories for 3.2.0 appear to concern Bootstrap's JavaScript; only the CSS is used here.

**Upgrading a library**
1. Replace the files in the table above. The path and name of the markdown-it distribution file changed after 13.0.1.
2. Update the version in `web/THIRD_PARTY_NOTICES.txt`, `README.md`, `README_ko.md`, and this table.
3. Run `node --test com.kcube.md.tests/web/html.test.js` and `mvn verify -Pui-tests`, and check the page in the light and dark themes.
4. Mermaid may change its default font. Text is cut off when the measured and drawn sizes differ, so keep the diagram font in `viewer.js` the same as Mermaid's default.

## 5. Technical constraints and notes

| Item | Description |
|---|---|
| Java version | Java 17 |
| Browser engine | On Windows the browser is created with `SWT.EDGE` (WebView2). If that fails, a Korean/English IE-mode notice (how to install WebView2 to switch to Edge) is shown instead of the viewer. Edge can deadlock when work runs directly inside a callback, so defer it with `asyncExec` |
| JS compatibility | Verified against Edge/WebKit, not legacy IE mode |
| External resources | **No CDN** — to support internal/offline networks, all libraries are included locally |
| Image paths | Relative to the md file → the base path must be passed to JS for correction |
| Scrolling | Do not reload with `setText()` (it resets scrolling); replace only the body with JS |

## 6. Coding rules

### 6.1 General
- If the project already has a framework, **follow that framework's way of doing things**.
- Java 17 syntax is allowed (pattern-matching `instanceof`, arrow-form switch, text blocks, etc.).

### 6.2 Comments
- Write **Javadoc for every Java method** (including `@param` and `@return`).
- Also comment **fields/variables** whose meaning is not obvious.
- Write **JSDoc for every JavaScript function**.

```java
/**
 * Passes the document being edited to the JS viewer for rendering.
 */
private void refreshPreview() { ... }
```

```javascript
/**
 * Rendering entry point called from Java (Eclipse).
 * @param {string} markdown Original Markdown text
 */
function renderMarkdown(markdown) { ... }
```

### 6.3 Logging
- Logger variable name: `_log` (SLF4J)
- **Always wrap log calls in a level check**
- Write log messages in **English**
- Use `{}` placeholders for parameters

```java
/** Logger */
private static final Logger _log = LoggerFactory.getLogger(MarkdownMultiPageEditor.class);

if (_log.isDebugEnabled()) {
    _log.debug("Tracking markdown editor: {}", name);
}

if (_log.isErrorEnabled()) {
    _log.error("Failed to load viewer page", e);
}
```

## 7. Development environment

- Eclipse IDE for RCP and RCP Developers
- New project: File > New > Plug-in Project
- Run/debug: Run As > Eclipse Application (runtime workbench)
- Release build: Maven 3.9+ / JDK 17, `mvn clean verify` (see chapter 8)
- Tests
  - `mvn clean verify` also runs the tests that need no display (same as CI).
  - `mvn clean verify -Pui-tests` adds the `*UiTest` classes, which start a workbench and need a display.
  - `node --test com.kcube.md.tests/web/*.test.js` checks the JS viewer without a browser (Node 20 or later, nothing to install).

## 8. Distribution — update-site installation structure

### 8.1 Goals
- Users install by adding the update-site URL in **Help > Install New Software...**.
- New versions are picked up through **Help > Check for Updates**.
- In internal (offline) networks, a zipped update site can be installed with **Archive...**.

### 8.2 Units

| Unit | ID | Role |
|---|---|---|
| Plugin (Bundle) | `com.kcube.md` | Actual code, plugin.xml, web resources |
| Feature | `com.kcube.md.feature` | Installation/update unit. Groups plug-ins and carries license/description |
| Update Site | `com.kcube.md.update-site` | Generates the p2 repository (`content.jar`, `artifacts.jar`, `plugins/`, `features/`) |

- The installation unit visible to users is the **Feature**; plug-ins are not exposed directly.
- If functionality grows and bundles are split (`com.kcube.md.core`, `com.kcube.md.ui`), just add them to the Feature.

### 8.3 Build tools
- Uses **Maven + Eclipse Tycho 4.x** (CI/command-line builds, reproducible p2 repository generation).
- Build command: `mvn clean verify`
- Outputs:
  - `com.kcube.md.update-site/target/repository/` → update-site folder (for uploading to a web server)
  - `com.kcube.md.update-site/target/com.kcube.md.update-site-<version>.zip` → for offline installation

### 8.4 Main configuration files

**pom.xml (parent)** — key parts (same approach as `kcube-maven-goals-plugin`)
```xml
<groupId>com.kcube</groupId>
<artifactId>kcube-markdown-viewer-parent</artifactId>
<version>1.0.0-SNAPSHOT</version>
<packaging>pom</packaging>

<properties>
  <tycho.version>4.0.13</tycho.version>
  <eclipse.release>2024-12</eclipse.release>
  <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
</properties>

<modules>
  <module>com.kcube.md</module>
  <module>com.kcube.md.tests</module>
  <module>com.kcube.md.feature</module>
  <module>com.kcube.md.update-site</module>
</modules>

<repositories>
  <repository>
    <id>eclipse-release</id>
    <layout>p2</layout>
    <url>https://download.eclipse.org/releases/${eclipse.release}</url>
  </repository>
</repositories>

<build>
  <plugins>
    <plugin>  <!-- tycho-maven-plugin, extensions=true -->
    <plugin>  <!-- target-platform-configuration: win32 / macosx (aarch64, x86_64) / linux environments -->
  </plugins>
</build>
```
- The p2 repository is **declared directly in the parent POM**, without a separate target-platform module or `.mvn/extensions.xml`.
- The compiler level is set by `Bundle-RequiredExecutionEnvironment: JavaSE-17` (MANIFEST) and `.settings/org.eclipse.jdt.core.prefs`.
- `IURIEditorInput` is marked as non-API in `org.eclipse.ui.ide`, so the plug-in's `.settings/org.eclipse.jdt.core.prefs` sets `forbiddenReference=warning`.

**MANIFEST.MF (com.kcube.md)**
```
Manifest-Version: 1.0
Bundle-ManifestVersion: 2
Bundle-SymbolicName: com.kcube.md;singleton:=true
Bundle-Name: KCube Markdown Viewer
Bundle-Vendor: KCube
Bundle-Version: 1.0.0.qualifier
Bundle-RequiredExecutionEnvironment: JavaSE-17
Automatic-Module-Name: com.kcube.md
Require-Bundle: org.eclipse.ui.ide,
 org.eclipse.ui,
 org.eclipse.ui.editors,
 org.eclipse.ui.views,
 org.eclipse.ui.workbench.texteditor,
 org.eclipse.jface.text,
 org.eclipse.core.runtime,
 org.eclipse.core.resources,
 org.eclipse.core.filesystem
Import-Package: org.slf4j;version="[1.7.0,3.0.0)"
Bundle-ActivationPolicy: lazy
```
- `singleton:=true` is required because `plugin.xml` uses extension points.
- SLF4J is referenced through **`Import-Package`**, not `Require-Bundle` (1.x/2.x compatible).

**build.properties (com.kcube.md)**
```
source.. = src/
output.. = bin/
bin.includes = META-INF/,\
               .,\
               plugin.xml,\
               icons/,\
               web/
```
- If `web/` or `icons/` is missing, the Preview is blank in the installed plug-in, so they must be included.

**feature.xml**
```xml
<?xml version="1.0" encoding="UTF-8"?>
<feature id="com.kcube.md.feature"
         label="KCube Markdown Viewer"
         version="1.0.0.qualifier"
         provider-name="KCube">
   <description>Markdown editor and preview for Eclipse.</description>
   <copyright>Copyright (c) KCube.</copyright>
   <license url="https://www.apache.org/licenses/LICENSE-2.0">License text</license>

   <plugin id="com.kcube.md" version="0.0.0" unpack="false"/>
</feature>
```
- `unpack="false"`: installs the jar as-is. `FileLocator.toFileURL()` extracts the web resources into a cache folder at runtime, so it works in jar form.
- Default Eclipse bundles (UI, editors, SLF4J) are **not included** in the Feature; they are declared only as dependencies.

**category.xml (com.kcube.md.update-site)**
```xml
<?xml version="1.0" encoding="UTF-8"?>
<site>
   <feature id="com.kcube.md.feature" version="0.0.0">
      <category name="kcube"/>
   </feature>
   <category-def name="kcube" label="KCube Tools">
      <description>KCube Eclipse plug-ins</description>
   </category-def>
</site>
```
- Without a category, the item does not appear in the install dialog when "Group items by category" is checked, so one must be defined.
- Other KCube plug-ins (for example a link view) can be grouped in the same `KCube Tools` category and distributed from **a single update site**.

**com.kcube.md.update-site/pom.xml**
```xml
<artifactId>com.kcube.md.update-site</artifactId>
<packaging>eclipse-repository</packaging>
```
- Packaging per module: bundle → `eclipse-plugin`, feature → `eclipse-feature`, site → `eclipse-repository`.

### 8.5 Versioning rules

| Location | Format | Example |
|---|---|---|
| MANIFEST.MF / feature.xml | `major.minor.micro.qualifier` | `1.0.0.qualifier` |
| pom.xml | `major.minor.micro-SNAPSHOT` | `1.0.0-SNAPSHOT` |
| Build result | qualifier replaced by build time | `1.0.0.202610081530` |

- The versions (major.minor.micro) in all three places must **always match** (a mismatch fails the Tycho build).
- Bulk change: `mvn org.eclipse.tycho:tycho-versions-plugin:set-version -DnewVersion=1.1.0-SNAPSHOT`
- The qualifier increases with every build, so even the same version is **recognized as an update by Check for Updates**.
- Bump rules: bug fix → micro, new feature → minor, breaking change → major.

### 8.6 Distribution and hosting
- Upload the contents of `target/repository/` as-is to a **static web server** (internal web server, Nginx, Apache, GitHub Pages, etc.).
- Example update-site URL: `https://<server>/eclipse/kcube/`
- To keep per-version history, a version folder plus a **Composite Repository** is recommended.
  ```
  /eclipse/kcube/
  ├── compositeContent.xml
  ├── compositeArtifacts.xml
  ├── 1.0.0/
  └── 1.1.0/
  ```
- HTTPS is recommended (recent Eclipse versions warn about HTTP).

### 8.7 Signing (optional)
- Unsigned content triggers an **"Unsigned content" warning** during installation, but installation still works.
- Unsigned is acceptable for internal distribution; for external (marketplace) distribution, signing the jars with a code-signing certificate is recommended.
  - Tycho: use `tycho-gpg-plugin` (PGP signing) or `maven-jarsigner-plugin`.

### 8.8 Installation verification checklist
- [ ] Installs successfully from the update-site URL into a clean Eclipse (2024-12 or later)
- [ ] Offline installation from the zip file (Archive) succeeds
- [ ] After installation, `.md` files open with KCube Markdown Viewer
- [ ] Web resources load correctly on the Preview tab (not blank)
- [ ] Window > Show View > Markdown > Markdown Preview is displayed
- [ ] After bumping the version and redeploying, Check for Updates detects the update
- [ ] Browser (Edge/WebKit) works on both Windows and macOS

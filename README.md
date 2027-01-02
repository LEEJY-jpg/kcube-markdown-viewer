# KCube Markdown Viewer

[English](README.md) | [한국어](README_ko.md)

An Eclipse plug-in that lets you edit Markdown (`.md`, `.markdown`) files and preview them right away, using **Source / Preview** tabs.

## Features

- **Source / Preview / Split tabs**: Edit in the standard Eclipse text editor on the Source tab, see the rendered result on the Preview tab, or both side by side on the Split tab. The Preview tab is shown first when a file is opened for the first time.
- **Syntax colors in the Source tab**: Headings, lists, quotes, code, links, and emphasis are colored, with a separate set for dark themes.
- **Folding**: Collapse the text under a heading, multi-line code blocks, comments, and front matter from the left ruler of the Source. Markdown > *Folding* collapses or expands everything.
- **Scroll sync**: Switching tabs keeps your place, and the Split tab and the Markdown Preview view follow the Source as you scroll.
- **Refresh**: When the file changes on disk (for example after `git pull`) and Eclipse notices it, the open Preview updates by itself. Press F5 in the editor (any tab) or the Markdown Preview view to check the disk right away; unsaved edits are kept.
- **Double-click to edit**: Double-click text in the Preview to open that line in the Source with the word selected.
- **Live Markdown Preview view**: Window > Show View > Other… > Markdown > *Markdown Preview* shows your edits in a side view as you type.
- **Outline**: The Outline view lists the headings; click one to jump there in the Source or Preview.
- **Quick Outline**: Press Ctrl/Cmd+O, type part of a heading, and press Enter to jump there.
- **Enlarge diagrams and images**: Hover over a diagram or image in the Preview and click ⤢. Zoom with the wheel, drag to move, and save a diagram as SVG or PNG.
- **Table of contents sidebar**: Click ☰ at the top right of the Preview to list the headings; the current one is highlighted. In the Split tab, scrolling the Preview scrolls the Source too.
- **Rendered Git compare**: Markdown > *Compare with Git (Rendered)* (also in the context menu) shows what changed since a commit on the rendered document, including unsaved changes. Changed blocks, list items, table rows, and words are highlighted, and another commit can be chosen. Requires a project shared with Git (EGit).
- **Preview search**: Press Ctrl/Cmd+F to open the search bar. The search is case-insensitive and supports Korean; use Enter / Shift+Enter to move between matches.
- **Preview zoom**: Ctrl/Cmd with `+` / `-` or the mouse wheel zooms the Preview from 50% to 300%, including images, math, and diagrams; Ctrl/Cmd+0 resets it. The zoom level is remembered and shared by all previews.
- **Same font and theme as Source**: The Preview uses the Eclipse text font and switches to a dark theme when the editor background is dark.
- **Links**: Web links (including `http(s)://` URLs inside code) open in the system browser; links to other files open them in Eclipse and jump to the heading (`other.md#heading`) or line (`#L10`). Links to missing files or headings are underlined in red in the Preview and marked with a warning in the Source.
- **Link editing**: Ctrl/Cmd+click a link in the Source to follow it. Ctrl+Space inside `(...)` completes file names, folders, and headings.
- **GitHub extensions**: Tables, strikethrough, task lists, alerts (`> [!NOTE]`), and footnotes.
- **Code highlighting**: Syntax highlighting for code blocks, a copy button, and collapse/expand. Clicking inline code copies it. ```` ```mermaid ```` blocks are drawn as diagrams.
- **Math**: `$...$`, `$$...$$` and ```` ```math ```` blocks are rendered with KaTeX.
- **Front matter**: YAML properties between `---` lines at the top of a file are shown as a table, not as a heading.
- **HTML tags**: Safe tags used on GitHub, such as `<details>`, `<img width>`, `<sub>`, `<kbd>`, and `<p align>`, are rendered, and comments are hidden. Scripts never run.
- **Images**: Images with paths relative to the md file are displayed.
- **Paste images and URLs**: Paste a screenshot or an image file into the Source, or drop one there, to save it in an `images` folder next to the document and insert `![](images/...)`. Pasting a web address over selected text makes a link.
- **Paste spreadsheet cells**: Cells copied from Excel or Google Sheets become an aligned Markdown table when pasted into the Source.
- **Editing shortcuts**: In the Source, Ctrl/Cmd+B and Ctrl/Cmd+I toggle bold and italic on the selection or the word at the cursor, and Ctrl/Cmd+Alt+K makes a link. Enter continues a list, task list, or quote with the next marker or number; Enter on an empty item ends the list.
- **New file and snippets**: File > New > *Markdown File* creates a file with a title. Ctrl+Space at the start of a line inserts a table, code block, Mermaid diagram, alert, task list, and more.
- **Renumber lists**: Markdown > *Renumber List* renumbers the ordered list at the cursor, including nested lists.
- **Rename headings**: Markdown > *Rename Heading...* (Alt+Shift+R) renames the heading and updates the `#anchor` links to it, in this and other documents.
- **Table formatting**: Press Ctrl/Cmd+Shift+F in the Source (or Markdown > *Format Table*) to align the columns of the table at the cursor, counting Korean and other wide characters as two columns. Select several tables to align them all. Nothing is reformatted automatically on save.
- **Table editing**: Tab / Shift+Tab moves to the next or previous cell, and Tab in the last cell adds a row. Insert and delete rows and columns from the Markdown menu.
- **Table of contents**: Markdown > *Insert/Update Table of Contents* inserts a linked list of the headings below the cursor. Run it again after changing headings to refresh it.
- **Project link check**: Markdown > *Check Links in Project* finds broken links in every Markdown file of the project and lists them in the Problems view. Right-click a project, folder, or file and choose *Check Markdown Links* to check only that.
- **Links follow renames**: Renaming or moving a file or folder in the Project Explorer updates the Markdown links that point to it, and the relative paths inside moved documents. Addresses in HTML tags (such as `<img src>`) are not updated.
- **Preferences**: Window > Preferences > *KCube Markdown Viewer* sets the tab shown first, the folder for pasted images, double-click to edit, folding, and updating the table of contents on save (off by default).
- **Copy as Rich Text**: Markdown > *Copy as Rich Text* (also on the toolbar and in the Source context menu) copies the rendered document so you can paste it into mail, wiki pages, or Word with headings, tables, code colors, images, and diagrams. Select text in the Source to copy only those lines. Math is pasted as TeX source.
- **Export to HTML**: File > *Export to HTML...* (or the toolbar button) writes a single HTML file with the images, diagrams, and math included. Send it to people without Eclipse, or open it in a browser and print it to PDF.
- **Fully offline**: markdown-it, highlight.js, Mermaid, KaTeX, and CSS are bundled in the plug-in. No CDN is used.

## Requirements

- Eclipse 4.33 (2024-09) or later
- Java 17 or later (build and runtime)
- Windows: [Microsoft Edge WebView2 Runtime](https://developer.microsoft.com/microsoft-edge/webview2/) for the Preview

## Installation

Copy a single jar into the Eclipse `dropins` folder and restart with `-clean`. See the *End-user installation guide* in [INSTALL.md](docs/INSTALL.md) for the full procedure and troubleshooting.

## Build

JDK 17 and Maven are required. The build uses Maven Tycho.

```bash
./build.sh             # builds the plug-in jar and the update-site zip into dist/
./build.sh --install   # builds, then installs into the Eclipse dropins folder
```

See [DEVELOPMENT.md](docs/DEVELOPMENT.md) for the project structure and design.

```
com.kcube.md              Plug-in (editor, view, web/ viewer)
com.kcube.md.tests        Tests (not distributed)
com.kcube.md.feature      Eclipse feature
com.kcube.md.update-site  p2 update site
```

## Third-party components

| Component | License |
|---|---|
| [markdown-it](https://github.com/markdown-it/markdown-it) 15.3.0 | MIT |
| [highlight.js](https://highlightjs.org/) 11.13.0 | BSD-3-Clause |
| [Bootstrap](https://getbootstrap.com/) 3.2.0 CSS | MIT |
| [Mermaid](https://mermaid.js.org/) 13.0.0 | MIT |
| [KaTeX](https://katex.org/) 0.19.8 | MIT |

See [THIRD_PARTY_NOTICES.txt](com.kcube.md/web/THIRD_PARTY_NOTICES.txt) for details.

## License

[Apache License 2.0](LICENSE)

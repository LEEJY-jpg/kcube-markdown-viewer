# Eclipse Marketplace Listing

Content to enter at <https://marketplace.eclipse.org> (Add Content > Solution).

## Fields

| Field | Value |
|---|---|
| Title | KCube Markdown Viewer |
| Categories | Editors, Documentation (or Tools if unavailable) |
| Tags | markdown, md, preview, editor, viewer |
| Update URL | `https://leejy-jpg.github.io/kcube-markdown-viewer/` |
| Installable Unit | `com.kcube.md.feature.feature.group` |
| License | Apache-2.0 |
| Status | Production/Stable |
| Source / Repository URL | <https://github.com/LEEJY-jpg/kcube-markdown-viewer> |
| Bug tracker | <https://github.com/LEEJY-jpg/kcube-markdown-viewer/issues> |
| Support / Website | <https://github.com/LEEJY-jpg/kcube-markdown-viewer> |
| Eclipse versions | 2024-09 (4.33) or later |
| Java | 17+ |
| Operating systems | macOS, Windows, Linux |
| Dependency | None beyond the Eclipse platform (the Eclipse text editor and UI bundles are included in every Eclipse package) |

## Short description

Edit Markdown files in Eclipse with Source / Preview / Split tabs, syntax colors, a live preview view, math and diagrams, and in-page search. Works fully offline.

## Full description

KCube Markdown Viewer lets you edit Markdown (`.md`, `.markdown`) files in Eclipse and see the rendered result right away. A **Source** tab gives you the standard Eclipse text editor, and a **Preview** tab shows the rendered page.

**Features**
- Source / Preview / Split tabs; the Preview tab is shown first when a file is opened for the first time, and the Split tab shows the editor and a live preview side by side
- Syntax colors in the Source tab (light and dark sets)
- Fold headings, code blocks, comments, and front matter in the Source
- Scroll position carried between tabs; the Split tab and the Markdown Preview view follow the Source as you scroll
- Double-click text in the Preview to edit that line in the Source
- Live **Markdown Preview** view that updates as you type
- Outline view with the heading tree
- Preview search (Ctrl/Cmd+F): case-insensitive, works with Korean, Enter / Shift+Enter to move between matches
- Preview zoom (Ctrl/Cmd with +, -, 0 or the mouse wheel), 50% to 300%
- The Preview uses the same font as the Source editor and follows a dark editor background
- Links open in the system browser or, for local files, in Eclipse, at the linked heading or line (`other.md#heading`, `#L10`)
- Links to missing files or headings are marked in the Preview and the Source; Ctrl/Cmd+click and completion (Ctrl+Space) for links in the Source
- GitHub extensions: tables, strikethrough, task lists, alerts, footnotes
- YAML front matter shown as a table
- Safe HTML tags (`<details>`, `<img width>`, `<sub>`, `<kbd>`, ...) are rendered; comments are hidden and scripts never run
- Code block syntax highlighting, a copy button, and collapse/expand; click inline code to copy it; Mermaid diagrams
- Math with KaTeX (`$...$`, `$$...$$`, ```` ```math ````)
- Images with paths relative to the md file are displayed
- Paste or drop images into the Source: they are saved next to the document and linked; paste a URL over selected text to make a link
- Paste cells from Excel or Google Sheets as a Markdown table
- Move between table cells with Tab, and insert or delete rows and columns
- Insert a table of contents and update it later
- Find broken links in all Markdown files of a project and list them in the Problems view
- Markdown links are updated when you rename or move files and folders
- Preferences for the first tab, the image folder, folding, and updating the table of contents on save
- Editing shortcuts in the Source: bold (Ctrl/Cmd+B), italic (Ctrl/Cmd+I), link (Ctrl/Cmd+Alt+K), and Enter to continue lists
- Align table columns with a shortcut (Ctrl/Cmd+Shift+F), including tables with Korean or other wide characters
- Copy as rich text to paste into mail, wiki pages, or Word, with diagrams as images
- Quick Outline (Ctrl/Cmd+O) to jump to a heading by name
- New Markdown File wizard, snippet completion (Ctrl+Space), and renumbering of ordered lists
- Rename a heading and update the anchor links that point to it
- Enlarge diagrams and images in the Preview, and save diagrams as SVG or PNG
- Table of contents sidebar in the Preview, and two-way scroll sync in the Split tab
- Compare with a Git commit on the rendered page, with changed blocks and words highlighted (requires EGit)
- Export to a single HTML file with images, diagrams, and math included, ready to share or print to PDF
- Fully offline: markdown-it, highlight.js, Mermaid, KaTeX, and CSS are bundled, so no CDN or network access is needed

**Requirements:** Eclipse 2024-09 (4.33) or later and Java 17+.

**Usage:** Open any `.md` file; the plug-in is registered as the default editor for `*.md` and `*.markdown`. If another editor opens instead, right-click the file > Open With > KCube Markdown Viewer, or set it as the default in Preferences > General > Editors > File Associations. The live preview view is under Window > Show View > Other... > Markdown > Markdown Preview.

Open source under the Apache License 2.0.

## Screenshots

- Use screenshots that show only this repository's own files (for example, this project's README); do not include internal or private project names or file paths.
- Prefer a wide window showing the whole Eclipse workbench: the Source and Preview tabs, and the Preview with the search bar open and highlighted matches.
- A second image of the Markdown Preview view next to the editor is useful.

## Checklist before submitting

- [x] Release workflow green and the update site is reachable
- [x] Install from the update site verified in Eclipse
- [ ] Install verified in a clean Eclipse (no other KCube plug-ins, no local `dropins` jar)
- [x] GitHub Issues enabled
- [ ] Screenshots prepared (no private project names)
- [ ] Logo/icon prepared (optional)

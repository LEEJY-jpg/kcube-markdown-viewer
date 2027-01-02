# KCube Markdown Viewer — 요건 및 개발 규칙

[English](DEVELOPMENT.md) | **한국어**

> 이클립스용 Markdown 뷰어/에디터 플러그인
> 작성일: 2026-10-08 · 상태: 초안

---

## 1. 프로젝트 개요

| 항목 | 내용 |
|---|---|
| 목적 | 이클립스에서 Markdown 파일을 편집하고 렌더링 결과를 미리보기 |
| 형태 | Eclipse 플러그인 (PDE, Plug-in Project) |
| 대상 파일 | `*.md`, `*.markdown` |
| 기반 자산 | 기존에 보유한 **JavaScript 기반 Markdown 뷰어**를 재사용 |

## 2. 명명 규칙

| 구분 | 값 |
|---|---|
| 프로젝트/저장소명 | `kcube-markdown-viewer` |
| 접두어 | `kcube` (필수) |
| 번들 ID (Bundle-SymbolicName) | `com.kcube.md` |
| 표시 이름 (Bundle-Name) | `KCube Markdown Viewer` |
| 루트 패키지 | `com.kcube.md` |
| 에디터 ID | `com.kcube.md.editor` |
| 미리보기 뷰 ID | `com.kcube.md.preview` |
| 마켓플레이스 표기 | `KCube Markdown Viewer for Eclipse` |

- 번들 ID·패키지명은 **소문자, 하이픈 없이**, 역도메인 형식 사용
- 이름 앞에 `Eclipse`를 붙이지 않음 (Eclipse 재단 상표 가이드) → `... for Eclipse` 형태 사용
- 기능 분리 시 접미어로 구분: `com.kcube.md.core`, `com.kcube.md.ui`

## 3. 기능 요건

### 3.1 멀티탭 에디터 (주 기능)
- `.md` 파일을 열면 기본 에디터로 동작 (`default="true"`)
- **Source 탭**: 이클립스 기본 `TextEditor` 내장 (`MarkdownTextEditor`, 오른쪽에 숨긴 옆 패널을 둔 하위 클래스)
  - 저장, 다른 이름으로 저장, Undo/Redo, 찾기, dirty(*) 표시 지원
- **Preview 탭**: SWT `Browser`에 JS 뷰어 로드
  - Preview 탭으로 전환될 때 최신 내용으로 렌더링
  - Preview 탭이 보이는 동안 문서 변경을 지켜보다가 300ms 디바운스로 다시 렌더링한다. `git pull` 등으로 디스크에서 다시 읽은 내용이 탭을 바꾸지 않아도 보인다.
  - F5 (`ActionFactory.REFRESH`, `MarkdownEditorContributor` 가 모든 탭에서 연결) 는 `refreshFromDisk()` 를 부르고, Preview·Split 탭에 보이는 미리보기를 다시 렌더링한다. 작업 공간의 파일은 백그라운드 작업에서 `refreshLocal` 로 확인해 이클립스가 문서를 다시 읽게 하고, 작업 공간 밖의 파일은 바뀌었으면 디스크 내용으로 되돌린다. 저장하지 않은 변경은 덮어쓰지 않는다. 파일을 다시 읽으면 이클립스는 커서만 되돌리고 그쪽으로 스크롤하므로, `MarkdownTextEditor` 가 보던 줄을 다시 맨 위로 올린다 (`IElementStateListener`). 브라우저가 키를 이클립스로 넘기지 않는 경우를 위해 뷰어도 `kcRefresh()` 로 F5 를 전달한다.
  - 파일을 처음 열면 Preview 탭을 먼저 표시. 설정(3.20)으로 바꿀 수 있다 (탭 순서는 Source, Preview, Split 으로 유지)
- **Split 탭**: 왼쪽 Source, 오른쪽 실시간 미리보기 (반반, 경계선 드래그로 조절)
  - 새 컨트롤을 만들지 않고 Source 탭의 에디터 컨트롤을 공유한다. 탭 항목 데이터에 텍스트 에디터를 넣어 Split 탭에서도 편집 단축키·전역 액션이 Source 탭과 똑같이 동작한다.
  - 오른쪽 브라우저는 처음 Split 탭을 열 때 만들고, Split 탭에 있는 동안만 문서·스크롤을 추적한다 (`LivePreview`, 3.2 뷰와 같은 300ms 디바운스·스크롤 동기화).
- 탭 전환 시 Undo/Copy/Find 등 전역 액션이 활성 탭에 맞게 연결/해제될 것

### 3.2 Markdown Preview 뷰 (보조 기능)
- 별도 뷰(`ViewPart`)로 에디터 옆에 띄워 **실시간 미리보기**
- 활성 에디터 추적 (`IPartListener2`), `.md` 파일만 대상
- 문서 변경 감지 (`IDocumentListener`) 후 **300ms 디바운스**로 갱신
- F5 를 누르면 에디터에서처럼 추적 중인 에디터의 파일을 디스크에서 다시 읽고 다시 렌더링한다 (`DiskRefresh`, 3.1 과 공용). 이클립스 기본 텍스트 에디터를 추적 중일 때도 동작한다.
- 뷰가 다른 뷰에 가려져 보이지 않는 동안에는 렌더링과 스크롤 동기화를 멈춘다 (`partHidden` → `LivePreview.setPaused(true)`). 다시 보이면(`partVisible`) 그사이 건너뛴 렌더링이나 스크롤 동기화만 한 번에 반영하고, 건너뛴 것이 없으면 스크롤 위치를 그대로 둔다.

### 3.3 렌더링 방식
- Java에서 Markdown을 직접 변환하지 않고 **JS 뷰어에 텍스트만 전달**
- `browser.execute("renderMarkdown(...)")` 호출
- 페이지 로딩 완료(`ProgressListener.completed`) 전에는 호출하지 않음
- JS 쪽은 본문만 교체하고 **스크롤 위치 유지**
- 다시 렌더링할 때는 **바뀐 최상위 블록만 바꾼다** (`viewer.js` 의 `patchContent()`).
  - 새 HTML 을 `<template>` 으로 읽어 최상위 노드마다 모양(`outerHTML`)을 지난 렌더링과 견주고, 앞뒤에서 그대로인 노드는 본문에 두고 가운데의 바뀐 노드만 넣고 뺀다. 큰 문서를 고칠 때 전체 레이아웃을 다시 하지 않고, 그림·mermaid 다이어그램·접은 코드·`details` 상태가 그대로 남는다. 불러오지 못한 그림은 렌더링할 때마다 다시 불러 본다(`retryFailedImages`).
  - 위쪽에 줄이 늘거나 줄면 아래 블록은 줄 번호만 달라지므로, 견줄 때는 `data-line`·`data-task-line` 을 블록 첫 줄과의 차이로 바꿔서 보고(`describeBlock`), 그대로 두는 노드는 줄 번호만 고친다(`keepBlock`). **원본 줄 번호를 담는 속성을 새로 만들면 `LINE_ATTRIBUTES` 에 넣어야 한다.**
  - 렌더링 뒤에 손보는 일(코드 안 주소 링크, 그림 경로 보정)은 새로 넣는 노드에만 한다(`prepareBlocks`). 본문 전체를 대상으로 다시 돌려도 되는 일(수식, mermaid, 목차, 검색, 링크 확인)은 그대로 전체에 한다.
  - 폴더 URI 가 바뀌었거나, 비교 화면(`renderDiff`) 다음이거나, 다른 코드가 본문의 최상위 노드를 넣고 뺀 것을 알아채면 전체를 새로 그린다. **`#content` 의 자식을 직접 바꾸는 코드는 `contentBlocks = null` 로 알려야 한다.**
- 문법 강조 결과는 언어 + 코드 원문을 키로 보관해(`highlightCached`) 바뀌지 않은 코드 블록을 다시 강조하지 않는다. 직전 렌더링에 쓴 결과만 남기므로 큰 코드 블록을 고쳐도 옛 결과가 쌓이지 않는다.
- 문법: markdown-it 기본(CommonMark + 표, 취소선, 자동 링크 `linkify`)에 GitHub 확장을 `js/gfm.js` 플러그인으로 더한다 (외부 플러그인 없이 직접 구현).
  - 자동 링크: `http://` 처럼 프로토콜이 있는 주소와 메일 주소만 링크로 만든다 (markdown-it 15 의 기본값). `www.example.com` 이나 `README.md` 는 글자로 둔다. 메일 주소 뒤에 붙은 조사는 링크에서 뺀다 (`viewer.js`).
  - 작업 목록: `- [ ]` / `- [x]` → 읽기 전용 체크박스 (`li.task-list-item`, 목록에 `contains-task-list`).
  - 알림 상자: 인용 첫 줄이 `[!NOTE]`/`[!TIP]`/`[!IMPORTANT]`/`[!WARNING]`/`[!CAUTION]` 이면 그 줄을 지우고 제목을 넣은 `blockquote.markdown-alert-*`.
  - 각주: `[^이름]` 참조와 `[^이름]: 내용` 정의 (4칸 들여쓴 다음 줄까지). 정의는 문서 끝 `section.footnotes` 로 옮겨 참조 순서로 번호를 매기고, 참조되지 않은 정의는 버린다. `#fn-N` / `#fnref-N` 링크로 오간다.
- 수식: `js/math.js` 플러그인이 GitHub 문법을 KaTeX 자리 표시 요소(`.kc-math`, TeX 원문은 `data-tex`)로 바꾸고, `renderMath()` 가 KaTeX 로 채운다.
  - 인라인 `$…$` (여는 `$` 뒤·닫는 `$` 앞 공백 금지, 닫는 `$` 뒤 숫자 금지 → `$5 and $10` 은 수식 아님), `` $`…`$ ``, 문단 안 `$$…$$`.
  - 블록 `$$` … `$$` (한 줄 `$$x$$` 포함, 닫는 줄이 없으면 수식 아님)와 ```` ```math ```` 코드 블록.
  - `katex/katex.min.js`·`katex.min.css`·woff2 글꼴(약 590KB)은 수식이 처음 나올 때만 불러온다. 불러온 뒤에는 동기로 채워 스크롤 복원 전에 높이가 확정된다. 오류는 KaTeX 가 그 수식만 빨갛게 표시한다(`throwOnError: false`).
  - `applyFont` 의 글꼴 강제 규칙은 `.katex` 안을 제외하고, 검색(`search.js`)도 수식 안은 건너뛴다.
- front matter: `js/frontmatter.js` 플러그인이 파일 맨 앞의 `---` 와 `---`(또는 `...`) 사이 YAML 을 표(`table.kc-front-matter`)로 보여 준다.
  - 빈 줄과 주석을 뺀 첫 줄이 `이름: 값` 꼴일 때만 front matter 로 보고, 아니면 여는 `---` 는 그대로 구분선이다. Outline, 표 정렬, 편집 단축키, 링크 확인, Source 색이 모두 이 줄들을 건너뛰므로 Java 의 `util/FrontMatter` 와 조건이 같아야 한다.
  - YAML 전체를 해석하지는 않는다. 따옴표와 주석을 빼고, 간단한 목록은 쉼표로 잇고, `|` / `>` 글을 지원한다. 중첩된 값은 쓴 그대로, 항목으로 나눌 수 없으면 원문 그대로 보여 준다.
  - 줄 번호(`data-line`)는 밀리지 않는다. HTML 내보내기는 front matter 의 `title` 을 첫 `h1` 보다 먼저 페이지 제목으로 쓴다.
- 원시 HTML: `js/html.js` 가 허용한 태그와 속성만 골라 **처음부터 다시 쓴다**. 원문을 그대로 통과시키지 않으므로 스크립트, 이벤트 속성, `class`, `javascript:` 주소가 결과에 들어갈 수 없다.
  - 주석은 숨기고, 허용하지 않은 태그(`<script>`, `<iframe>`, `<video>` 등)는 글자 그대로 보여 준다. `style` 은 색·정렬·크기 같은 항목만 받고 `url()` 은 받지 않는다. `picture` 는 안의 `img` 만 남긴다.
  - 허용 목록은 Java 의 `util/HtmlTags` 에도 있다. Outline 과 헤딩 이름이 태그를 걷어 내는 기준이며, 두 목록이 같은지 테스트가 확인한다.
  - 접힌 `details` 안의 헤딩이나 검색 결과로 이동하면 펼치고, 다시 렌더링해도 사용자가 펼치거나 접은 상태를 지킨다.
- 목록 글머리: `MarkDownViewer.css` 가 모든 `li` 를 `decimal` 로 만들어 `ul` 에도 번호가 붙던 것을 `viewer.css` 에서 `ul > li { list-style-type: inherit }` 로 바로잡았다.

### 3.4 Preview 검색
- Ctrl/Cmd+F 로 Preview 우측 상단에 검색바를 연다 (**대소문자 구분 없음**, 한글 지원).
- Enter / F3 은 다음, Shift+Enter 는 이전 일치로 이동(끝에서 순환), Esc 또는 ✕ 버튼은 검색바를 닫고 강조를 제거한다. `n/m` 카운터를 표시한다. 강조는 앞에서부터 1,000곳까지이며, 더 있으면 `n/1000+` 로 표시한다 (큰 문서에서 검색·재렌더링이 느려지지 않게).
- JS(`web/js/search.js`)로 구현: 텍스트 노드의 일치 부분을 `<mark class="kc-hit">`로 감싸고, 현재 항목은 `kc-hit-active` 로 구분한다.
- 검색 제외: 코드 블록 헤더(언어 라벨, 복사 버튼), 접힌(숨겨진) 코드
- 한글(IME) 조합 중에는 검색하지 않고, 조합이 끝나면 검색한다.
- 검색바가 열린 상태에서 재렌더링되면(소스 편집 시) 검색을 다시 적용하고 현재 항목 순번을 유지하며, 화면은 스크롤하지 않는다 (`reapplySearch()`).
- Preview 탭이 활성일 때 Eclipse **Find** 전역 액션이 이 검색바 열기로 연결된다 (`MarkdownEditorContributor`, `MarkdownMultiPageEditor.openPreviewSearch()`). 검색어의 정규식 특수문자는 일반 문자로 처리한다.

### 3.5 Preview 글꼴
- Preview 는 Source 탭과 같은 글꼴, 즉 Eclipse 텍스트 글꼴(`JFaceResources.TEXT_FONT`)을 사용한다.
- Java 가 렌더링 전마다 `applyFont(family, sizePx)` 로 글꼴 이름과 크기(화면 DPI 로 pt → CSS px 환산)를 전달한다. 다시 넣으면 문서 전체의 스타일을 다시 계산하므로, 뷰어는 내용이 달라진 때만 글꼴 스타일을 바꾼다.
- 제목은 본문 기준 상대 크기(h1 1.6em, h2 1.4em, h3 1.25em, h4 1.1em), 코드 블록·인라인 코드는 본문과 같은 크기를 쓴다.
- Preferences 에서 텍스트 글꼴을 바꾸면 Preview 에도 즉시 반영된다.

### 3.6 Preview 링크
- Preview 의 링크 클릭은 브라우저 이동이 아니라 `viewer.js` 의 `onLinkClick` 에서 처리한다.
- 코드 블록(들여쓰기 포함)과 인라인 코드 안의 `http(s)://` 주소도 `linkCodeUrls()` 가 렌더링 뒤에 링크로 바꾼다. 인라인 코드의 링크를 클릭하면 복사는 하지 않는다.
- `#앵커` 링크는 문서 안에서 스크롤한다. 해당 `id` 요소가 없으면 GitHub 방식 slug 가 같은 헤딩을 찾는다 (중복은 `-1`, `-2` ...).
- 그 밖의 링크는 md 파일 폴더 기준 절대 URL 로 바꿔 `BrowserFunction` `kcOpenLink(url)` (`PreviewLinks`) 로 Java 에 넘기고, `LinkOpener` 가 연다.
  - `http(s)`/`mailto` → 시스템 브라우저/메일 프로그램.
  - `file:` → Eclipse 에디터 (워크스페이스 안이면 `IFile`, 밖이면 파일 스토어). `#L10` / `#L10-L20` / `#10` 은 텍스트 에디터에서 해당 줄을 선택하고, `other.md#헤딩` 은 그 헤딩으로 이동한다 (3.15).
  - 파일이 없으면 안내 대화상자를 띄운다.

### 3.7 Preview 테마
- Source 탭(텍스트 에디터) 배경색을 따라 밝은/어두운 테마를 자동으로 고른다. 배경 밝기가 128 미만이면 다크 테마.
  - 배경색: `EditorsUI` 설정의 `AbstractTextEditor.Color.Background` (Eclipse 다크 테마가 바꾸는 값). "시스템 기본색" 이면 `SWT.COLOR_LIST_BACKGROUND`.
  - 설정이 바뀌면 (테마 전환 포함) 즉시 다시 적용한다.
- 다크 테마는 `applyTheme(true, 배경색)` 이 `<html>` 에 `kc-dark` 클래스를 붙이고, 본문 배경을 에디터 배경색에 맞춘다. 스타일은 `viewer.css` 의 `html.kc-dark` 규칙 (코드 하이라이트 색 포함).
- mermaid 는 본문 배경 밝기로 `dark`/`default` 테마를 고르므로 테마가 바뀌면 다시 렌더링한다.

### 3.8 Outline (목차)
- 에디터가 `IContentOutlinePage` 어댑터로 `MarkdownOutlinePage` 를 제공해 Outline 뷰에 헤딩 트리를 보여 준다.
- 헤딩은 Java `HeadingParser` 가 찾는다 (ATX `#`, Setext `===`/`---`, front matter 와 펜스 코드·수식·HTML 블록 안은 제외). 문서가 바뀌면 500ms 뒤 갱신한다.
- 헤딩을 고르면 Source 탭에서는 그 줄을 선택하고, Preview 탭에서는 그 헤딩으로 스크롤한다.
  - Preview 는 블록 요소에 붙은 원본 줄 번호(`data-line`, 0 부터, 3.9 참고)를 보고 `scrollToLine(line)` 이 그 줄로 스크롤한다.
  - `HeadingParser` 의 줄 번호는 markdown-it 토큰 `map[0]` 과 같은 기준이어야 한다.

### 3.9 스크롤 동기화 (Source ↔ Preview)
- markdown-it core 규칙이 블록 요소(헤딩, 문단, 목록/항목, 인용, 표/행, 구분선)에 `data-line` = 토큰 `map[0]` 을 붙인다. `fence`/`code_block` 과 원시 HTML 문단은 바깥 태그에 직접 넣는다.
- `scrollToLine(line)` 과 `getTopLine()` 은 이웃한 `data-line` 블록 사이를 보간해 원본 줄과 스크롤 위치를 서로 바꾼다 (소수 줄 허용, 서로 역함수).
- 두 함수가 쓰는 블록 위치 목록(`lineAnchors()`)은 스크롤할 때마다 다시 재지 않도록 보관한다. 문서 높이·본문 높이·창 폭이 달라지면 다시 재고, 본문의 내용이나 모양을 바꾸는 곳(렌더링, mermaid·수식 채우기, 배율, 목차 여닫기, 글꼴, 코드 접기, `details` 여닫기, 그림 로드)은 `invalidateLineAnchors()` 를 부른다. **본문 블록의 위치를 바꾸는 코드를 새로 넣으면 이 함수도 불러야 한다.** `getBoundingClientRect()` 가 배율로 나눈 값을 주는 옛 엔진에서 배율이 100% 가 아니면 보관하지 않는다.
- 에디터 탭을 바꾸면 위치를 이어 준다. Source → Preview 는 Source 맨 위 줄로 스크롤하고, Preview → Source 는 Preview 맨 위 줄을 Source 맨 위로 올린다 (`MarkdownMultiPageEditor.pageChange`, `SourceScroll`).
- Split 탭과 Source 탭은 같은 에디터라 위치가 그대로이고, Preview ↔ Split 전환은 Preview ↔ Source 와 같다.
- *Markdown Preview* 뷰와 Split 탭 미리보기는 추적 중인 에디터의 Source 스크롤을 따라간다 (`IViewportListener`, 30ms 로 묶음). 다시 렌더링한 뒤에도 맞춘다. Preview 를 스크롤해도 Source 는 움직이지 않는다.
- 스크롤 뒤에 로딩이 끝나는 이미지·mermaid 다이어그램 때문에 위치가 조금 밀릴 수 있다.
- Preview 본문을 더블클릭하면 `kcEditSource(line, word)` 로 Source 의 그 줄을 연다. 여러 줄로 쓴 문단과 코드 블록은 블록 안의 줄바꿈을 세어 정확한 줄을 찾고, 낱말이 줄에 한 번만 있으면 낱말을 고른다. 링크·버튼·체크박스·`summary` 는 제외한다. Preview 탭은 Source 탭으로 바뀌고, Split 탭과 뷰는 추적 중인 에디터로 간다.

### 3.10 Source 문법 색
- `MarkdownTextEditor` 가 기본 텍스트 에디터 설정(`TextSourceViewerConfiguration`: 맞춤법 검사, 하이퍼링크 등)에 문법 색만 더한 `MarkdownSourceViewerConfiguration` 을 쓴다 (`source/` 패키지).
- 여러 줄 문법은 전용 파티셔닝(`__kcube_markdown_partitioning`)으로 나눈다: 펜스 코드 블록(<code>```</code>/<code>~~~</code>, 닫는 줄이 없으면 문서 끝까지), HTML 주석, front matter. 파티셔너는 `doSetInput` 에서 문서에 한 번만 붙인다.
  - Eclipse 의 `FastPartitioner` 는 고친 줄부터만 다시 검사하므로, 닫는 `---` 를 입력해 위쪽 줄이 front matter 가 된 것을 알지 못한다. `MarkdownPartitioner` 가 고칠 때마다 결과를 비교해 다를 때만 문서 전체를 다시 나눈다.
- 본문 파티션은 `MarkdownScanner` 가 칠한다. 규칙 순서가 우선순위다.
  - 줄머리: ATX 헤딩(줄 전체), 구분선·Setext 밑줄, 인용(줄 전체), 목록 기호(기호만).
  - 인라인 (같은 줄 안에서 닫혀야 함, 여는 기호 뒤·닫는 기호 앞이 공백이면 무시): 역슬래시 이스케이프, `코드`, 링크·이미지·참조, `<http…>`, `**굵게**`/`__굵게__`, `~~취소선~~`, `*기울임*`. `_기울임_` 은 snake_case 오인 때문에 잡지 않는다.
- 색은 에디터 배경(3.7 과 같은 기준, `EditorTheme`)에 따라 밝은/어두운 두 벌 중 고른다. 배경 설정이 바뀌면 같은 토큰의 색만 바꾸고 다시 칠한다 (`handlePreferenceStoreChanged`).

### 3.11 향후 검토 항목
- [x] Source | Preview 좌우 분할 탭 — 완료 (3.1 Split 탭)
- [x] 수식 (KaTeX) — 완료 (3.3)
- [x] GFM 확장 (작업 목록, 알림 상자, 각주) — 완료 (3.3)
- [x] Source 탭 Markdown 문법 하이라이팅 — 완료 (3.10)
- [x] 목차 (Outline 뷰 연동) — 완료 (3.8)
- [x] 에디터 ↔ 미리보기 스크롤 동기화 — 완료 (3.9)
- [x] 코드 하이라이팅 (highlight.js) — 완료
- [x] Preview 검색 — 완료 (3.4)
- [x] 다크 테마 — 완료 (3.7, Eclipse 에디터 배경색 기준)
- [x] 미리보기 링크 클릭 시 이클립스에서 파일 열기 — 완료 (3.6)

### 3.12 Preview 확대/축소
- Ctrl/Cmd 와 `+` / `-` 또는 휠로 10% 씩(50~300%) 바꾸고 Ctrl/Cmd+0 으로 100% 로 되돌린다. Source 글꼴은 바뀌지 않는다.
- `js/zoom.js` 가 `#content` 에 CSS `zoom` 을 걸고, 화면 맨 위에 보이던 원본 줄을 유지한다. 옛 엔진은 `getBoundingClientRect()` 를 배율로 나눈 값으로 주므로 `viewportTop()` 으로 보정한다.
- 본문 폭에 맞춰 줄어든 이미지와 mermaid 다이어그램은 `100%` 로 묶여 커지지 않으므로, CSS 변수 `--kc-zoom` 으로 폭 제한을 배율만큼 늘린다. 본문보다 넓어지면 가로로 스크롤한다.
- 배율은 JS 가 `kcZoomChanged(percent)` 로 Java 에 넘기면 `PreviewZoom` 이 워크스페이스 설정(`com.kcube.md/preview.zoom`)에 저장하고, 열려 있는 모든 Preview 가 따라 바뀐다.
- Split 탭에서는 Eclipse 의 글꼴 확대 단축키가 먼저 동작하므로, 미리보기에 포커스가 있으면 `PreviewZoomHandler` 가 그 명령을 대신 받는다 (`plugin.xml` 의 `activeFocusControlId` 조건).

### 3.13 HTML 내보내기
- 명령 `com.kcube.md.command.exportHtml` (File 메뉴, 툴바, Source 우클릭, Markdown Preview 뷰 툴바). Markdown 에디터가 활성일 때만 보인다.
- 저장하지 않은 편집 내용까지 포함해 HTML 파일 하나를 만든다. 화면의 본문은 건드리지 않고 `js/export.js` 의 `exportHtml(token, markdown, baseUri)` 이 따로 렌더링하므로, 활성 탭·테마·배율·검색과 관계없이 항상 밝은 테마의 같은 결과가 나온다.
- JS 는 본문을 `kcExported(token, html, title, imageUrls, imageSources, error)` 로 Java 에 넘기고, `HtmlExporter` 가 CSS(`css/export.css` 포함)와 로컬 이미지(data URI), 수식이 있으면 KaTeX CSS·글꼴을 넣어 저장한다. 읽을 수 없는 이미지는 원래 `src` 로 되돌리고, `http(s)` 이미지는 주소를 그대로 둔다.
- 내보낸 파일에는 스크립트가 없다. 복사 버튼과 클릭 이벤트는 걷어 내고, 헤딩에는 GitHub 방식 `id` 를 붙여 문서 안 링크가 동작한다.
- 받는 사람에게 Eclipse 글꼴이 없을 수 있으므로 본문은 운영체제 기본 글꼴을 쓴다.
- mermaid 는 설정이 전역이라, 다크 테마 Preview 와 섞이지 않도록 모든 그리기를 `drawMermaid()` 대기열로 하나씩 처리한다.
- PDF 는 따로 만들지 않는다. 내보낸 파일을 브라우저에서 인쇄하면 된다 (`export.css` 의 `@media print`). 부트스트랩의 인쇄 규칙은 배경색을 지우고 링크마다 주소를 덧붙이므로 내보낼 때 뺀다.

### 3.14 표 정렬 (Source)
- 명령 `com.kcube.md.command.formatTable` (Ctrl/Cmd+Shift+F, Markdown 메뉴, 툴바, Source 우클릭). Source·Split 탭의 에디터에 포커스가 있을 때만 켜진다.
- 커서가 있는 표, 선택 영역이 있으면 걸친 표를 모두 맞춘다. Git 비교가 지저분해지지 않도록 저장할 때 자동으로 하지는 않는다. 실행 취소 한 번으로 되돌아간다.
- `TableFormatter` 는 공백과 구분 줄의 `-` 개수만 바꾼다. 표를 찾고 칸을 나누는 규칙이 markdown-it 과 같아서 Preview 결과는 그대로다. 예를 들어 인라인 코드 안의 `|` 도 칸을 나누고 `\|` 만 글자로 본다.
- `BlockScanner` 가 인용·목록을 한 겹씩 벗겨 그 안의 표도 찾고, 펜스 코드·수식·HTML 블록 안은 건너뛴다. 고치면 다른 블록으로 바뀔 수 있는 애매한 표(예: `|` 없이 `- a | b` 로 시작)와 각주 안의 표는 건드리지 않는다.
- `TextWidth` 는 한글·한자·이모지를 2칸, 결합 문자를 0칸으로 센다. 화면에서 반듯하게 보이려면 한글 폭이 정확히 2칸인 글꼴(D2Coding 등)이 필요하다.
- `TableCells` 는 표 안의 Tab / Shift+Tab 으로 칸을 옮기고 행과 열을 넣고 뺀다. 그때마다 그 표의 열 너비도 맞춘다. Tab 은 `VerifyKeyListener` 로, Shift+Tab 은 이클립스가 내어쓰기 명령으로 먼저 받으므로 뷰어의 `doOperation(SHIFT_LEFT)` 에서 가로챈다. 첫 `|` 앞이나 여러 줄 선택에서는 원래 들여쓰기를 한다.
- 편집 단축키는 `com.kcube.md.sourceScope` (기본 텍스트 에디터 범위의 하위) 에 묶어 다른 에디터의 단축키와 겹치지 않는다.

### 3.15 문서 간 링크
- Preview 와 Source 가 `link/` 패키지의 같은 규칙을 쓴다. `LinkTarget` 이 md 파일 폴더 기준으로 주소를 풀고, `HeadingAnchors` 가 GitHub 방식 헤딩 이름(HTML `id`/`name` 포함)을 만들며, `LinkChecker` 가 대상이 있는지 판단한다.
- Preview: `kcOpenLink(url)` 이 대상을 열고, 에디터가 구현한 `AnchorRevealer` 가 헤딩으로 스크롤한다. 이미 열린 에디터도 같다. 헤딩 위쪽의 다이어그램·이미지가 늦게 그려지면 사용자가 스크롤하기 전까지 위치를 다시 맞춘다.
- 깨진 링크: 렌더링 뒤 Preview 가 `kcCheckLinks(baseUri, hrefs)` 로 링크를 넘기면 백그라운드 작업이 확인해 `showBrokenLinks(baseUri, hrefs, reasons)` 를 부른다. 이 함수가 `kc-broken` 클래스와 툴팁을 붙인다. 내보낸 파일에는 이 표시가 없다.
- Source 는 `BrokenLinkMarker` 가 편집 700ms 뒤에 `com.kcube.md.brokenLink` 경고를 붙인다. 둘 다 에디터가 포커스를 얻을 때 다시 확인하므로, 없던 파일을 만들고 돌아오면 표시가 사라진다.
- 웹 주소와 `/...` 로 시작하는 경로는 판단하지 않는다. 기준 폴더가 사이트마다 다르기 때문이다.
- Source 편집: `MarkdownLinkDetector`(Ctrl/Cmd+클릭)와 `LinkCompletion`(Ctrl+Space, 또는 링크 안에서 `(`, `/`, `#` 입력). 완성한 경로는 필요하면 퍼센트 인코딩하고, 숨김 파일은 보이지 않으며, 이미지 링크에는 폴더와 이미지만 나온다.
- `LinkScanner` 는 보통 문서에서 markdown-it 과 같은 링크를 찾는다. 알려진 차이는 주소 안의 이중 괄호와 여러 줄에 걸친 인라인 코드다.
- 프로젝트 전체 검사(`com.kcube.md.command.checkLinks`)는 `ProjectLinkCheck` 가 백그라운드 작업으로 한다. 저장된 파일을 읽어 `com.kcube.md.brokenLinkProblem` 마커를 만든다. 산출물(derived) 폴더, 점으로 시작하는 폴더, `node_modules` 는 뺀다.
  - 문제가 남아 있는 동안만 파일 변경을 지켜보다가 다시 확인하므로 고친 링크는 목록에서 사라진다. 사용자가 실행하기 전에는 아무것도 검사하지 않고, 마커는 이클립스를 다시 켜면 없어진다.
- 이름 변경·이동: `com.kcube.md.refactor` 의 LTK 참여자가 열린 프로젝트의 Markdown 파일을 살펴 링크를 고친다. 리팩토링 화면의 미리보기에 나오고, 실행 취소하면 함께 돌아온다.
  - `MovedLinks` 가 새 주소를 구한다. 이미 깨진 링크, 옮겨도 맞는 링크, `/` 나 `file:` 로 시작하는 주소, HTML 태그의 주소는 건드리지 않는다. 여러 파일을 함께 옮길 때 같은 문서를 두 번 고치지 않도록 참여자 하나가 모두 모은다(`ISharableParticipant`).
  - 주소의 위치는 옮기기 전 내용으로 찾으므로 `createPreChange` 에서 먼저 고친다. 에디터에 열려 있으면 저장하지 않은 내용을 기준으로 하고 저장은 사용자에게 맡긴다.

### 3.16 편집 단축키 (Source)
- 명령 `com.kcube.md.command.bold` (Ctrl/Cmd+B), `.italic` (Ctrl/Cmd+I), `.link` (Ctrl/Cmd+Alt+K). Markdown 메뉴에도 있다. Markdown Source 에 포커스가 있는 동안 Ctrl/Cmd+B 는 *Build All* 을 가린다. Ctrl/Cmd+K 는 Eclipse 의 *Find Next* 이고 다른 기본 단축키가 없으므로 쓰지 않는다.
- `EmphasisHandler` 는 선택 영역이나 커서가 닿은 낱말을 바꾼다. 강조는 문단이나 표의 칸을 넘지 못하므로 줄마다(표는 칸마다) 목록·인용·헤딩 표시를 빼고 따로 감싼다. 모두 이미 강조면 빼고, 아니면 강조가 아닌 곳에만 넣는다.
- 커서가 강조한 글자 끝에 있으면 닫는 표시 밖으로 커서를 옮겨 이어서 입력할 수 있게 한다.
- `InlineText` 는 CommonMark 규칙으로 `*` 와 `_` 를 짝짓고, 인라인 코드·수식·링크 주소는 가르지 않는다. CommonMark 가 강조로 보지 않는 결과(예: `**예(보기)**는` 처럼 문장부호 뒤의 닫는 표시에 글자가 바로 붙는 경우)면 상태 줄로 알린다.
- `LinkHandler` 는 주소 자리에, 웹 주소를 골랐으면 글자 자리에 커서를 둔다. 이미 링크 안이면 주소를 고른다.
- `ListContinuation` 은 Enter 를 처리하는 자동 편집 전략이다. 글머리·번호·체크박스·인용을 잇고, 빈 항목에서는 표시를 지우거나 바깥 목록으로 나간다. Git 비교가 커지지 않도록 뒤 번호는 다시 매기지 않고, 모든 항목을 `1.` 로 쓰는 목록은 그대로 잇는다. 코드·수식·HTML 블록에서는 동작하지 않는다.

### 3.17 붙여넣기와 끌어다 놓기 (Source)
- `MarkdownTextEditor` 의 텍스트 뷰어가 붙여넣기를 `SmartPaste` 에 먼저 넘긴다. 바꿀 것이 없으면 보통의 붙여넣기를 한다. 코드 블록·구분선 안과 블록 선택 모드에서는 바꾸지 않는다.
- 순서는 이미지 파일, 글, 이미지다. 엑셀처럼 글과 그림을 함께 넣는 프로그램이 많으므로 글이 있으면 그림은 쓰지 않는다.
- 이미지는 md 파일 옆 `images` 폴더(설정으로 바꿀 수 있다)에 저장한다 (`ImageFiles`). 갈무리한 화면은 `image-날짜-시각.png` 이고, 이름이 겹치면 번호를 붙이되 내용까지 같으면 있던 파일을 쓴다. 같은 프로젝트 안의 파일은 복사하지 않고 상대 경로로 가리킨다. 실행 취소는 문서만 되돌리고 저장한 파일은 남긴다.
- 고른 글자에 웹 주소 하나를 붙여 넣으면 `LinkHandler` 와 같은 규칙으로 링크를 만든다. 고른 글자가 주소이거나 이미 링크면 그냥 바꿔 넣는다.
- 탭으로 나눈 글이 두 줄·두 칸 이상이고 줄마다 칸 수가 같으면 표로 바꾼다 (`PastedTable`). 첫 줄이 머리글이다. 첫 칸이 모두 비었으면 탭으로 들여쓴 글로 본다. 칸 안의 줄바꿈은 `<br>`, `|` 는 `\|` 로 쓴다. 앞뒤 글과 빈 줄로 나누고, 목록·인용 안에서는 그 안에 넣는다. 이미 있는 표 안에서는 바꾸지 않는다.
- 끌어다 놓기는 모두 이미지 파일일 때만 받고, 다른 파일은 이클립스가 하던 대로 에디터에서 연다. 이클립스의 놓기 처리를 감싸는 방식이라, 텍스트 끌어다 놓기 설정이 꺼져 있으면 동작하지 않는다.

### 3.18 목차 (Source)
- 명령 `com.kcube.md.command.toc` 이 `<!-- toc -->` 와 `<!-- tocstop -->` 사이에 헤딩 링크 목록을 넣는다 (markdown-toc 과 같은 표시라 다른 도구로 만든 목차도 새로 고친다). 저장할 때는 설정(3.20)을 켰을 때만, 이미 있는 목차를 새로 고친다.
- `TableOfContents` 는 목차 아래의 헤딩만 넣고, 문서 제목(하나뿐인 첫 H1)과 인용·목록 안의 헤딩은 뺀다. 링크 이름은 `HeadingAnchors` 를 써서 깨진 링크 확인과 같다. 커서가 있는 문단이나 코드 블록을 가르지 않도록 그 뒤의 빈 줄에 넣는다.
- 끝 표시가 없으면 이어지는 `#` 링크 목록까지를 목차로 보고 바꾼다.

### 3.19 접기 (Source)
- `MarkdownTextEditor` 의 뷰어는 `ProjectionViewer` 다. 명령과 단축키는 이클립스의 `org.eclipse.ui.edit.text.folding.*` 를 그대로 쓴다.
- `Folds` 가 범위를 찾는다: 헤딩은 같거나 높은 수준의 다음 헤딩 앞까지, 블록은 `BlockScanner` 가 통째로 넘기는 여러 줄 블록. 끝의 빈 줄은 접지 않고, 인용·목록 안의 헤딩은 뺀다.
- `FoldingUpdater` 는 입력이 멈추면 다시 찾는다. 같은 줄에서 시작하는 표시는 지우지 않고 길이만 바꿔 접힌 상태를 지킨다. 접힌 상태는 저장하지 않으므로 파일을 다시 열면 모두 펼쳐진다.
- 접히면 화면의 줄과 문서의 줄이 다르다. 위젯 위치를 쓰는 코드는 `ITextViewerExtension5` 로 바꿔서 쓴다.

### 3.20 설정
- `prefs` 패키지. `SettingsPage` 가 화면, `SettingsDefaults` 가 기본값이고, 쓰는 곳은 `Settings` 로 그때그때 읽는다. 노드는 Preview 배율과 같은 `com.kcube.md` 다.
- 먼저 보일 탭과 접기는 다음에 여는 에디터부터, 나머지는 바로 적용된다.
- 이미지 폴더는 문서 기준의 상대 경로만 받는다. 가져온 설정에 쓸 수 없는 값이 있으면 `images` 를 쓴다.
- Source 의 오른쪽 클릭 메뉴 *Preferences...* 에도 이 화면이 나온다.

### 3.21 서식 있는 복사
- 명령 `com.kcube.md.command.copyRichText` (Markdown 메뉴, 툴바, Source 우클릭, Markdown Preview 뷰 툴바). 클립보드에 HTML 과 Markdown 원문(일반 글자)을 함께 넣는다.
- Source 가 보이는 탭(Source, Split)에서 글자를 골랐으면 그 글자가 걸친 줄 전체를, 아니면 문서 전체를 복사한다. 고른 줄만 따로 렌더링하므로 범위 밖에 정의한 참조 링크·각주는 풀리지 않는다.
- 렌더링은 HTML 내보내기와 같은 경로(`exportHtml` 의 `richCopy` 인자)를 쓴다. 메일·워드는 `<style>` 과 클래스를 버리므로 `js/richcopy.js` 가 서식을 태그의 `style` 에 넣는다.
- mermaid 는 SVG 를 붙여 넣을 수 없어 PNG 로 바꾼다. `foreignObject` 가 있으면 canvas 로 옮길 수 없으므로 `htmlLabels: false` 로 다시 그린다. 그릴 수 없으면 원문을 코드로 남긴다.
- 수식은 TeX 원문, 체크박스는 ☑/☐ 글자로 바꾸고, `http(s)`·`mailto` 가 아닌 링크는 글자만 남긴다. 로컬 이미지는 data URI 다 (붙여 넣는 프로그램이 지원해야 보인다).

### 3.22 Quick Outline
- 명령 `com.kcube.md.command.quickOutline` (Ctrl/Cmd+O, Markdown 메뉴). Preview 탭에서도 쓰도록 단축키는 창 범위에 두고, 핸들러는 Markdown 에디터가 활성일 때만 켠다.
- `HeadingParser` 의 헤딩을 `QuickOutlineDialog` 팝업에 보여 준다. 보고 있는 줄이 속한 헤딩을 먼저 고르고, 이동은 Outline 과 같다.

### 3.23 새 파일과 조각
- `wizard/NewMarkdownFileWizard`: File > New > *Markdown File*. 파일 이름을 `#` 제목으로 넣고 Source 탭에서 연다.
- `source/Snippets`: 줄 처음(들여쓰기와 낱말만 있는 자리)에서 Ctrl+Space 를 누르면 조각을 제안한다. 링크 자동 완성(`LinkCompletion`)이 링크 자리가 아닐 때 넘긴다. front matter 는 첫 줄에서만 제안한다.

### 3.24 번호 다시 매기기
- 명령 `com.kcube.md.command.renumberList` (Markdown 메뉴). 커서나 선택이 걸친 목록을 하위 목록까지, 첫 항목의 번호부터 차례로 매긴다. 모두 `1.` 로 쓴 목록도 차례대로 바꾼다.
- 번호의 자릿수가 바뀌면 (`9.` → `10.`) 그 항목에 딸린 줄의 들여쓰기를 같이 바꾼다 (`ListNumbering`).

### 3.25 헤딩 이름 바꾸기
- 명령 `com.kcube.md.command.renameHeading` (Markdown 메뉴, Source 에서 Alt+Shift+R). 커서가 있는 헤딩의 원문을 입력 창에서 바꾼다.
- `link/HeadingRename` 이 바꾸기 전후의 `HeadingAnchors` 를 비교해 옛 이름 → 새 이름을 만들고 (같은 이름의 `-1`, `-2` 번호가 당겨지는 것도 포함), 그 이름을 가리키는 링크의 조각만 고친다.
- 다른 문서의 링크는 열린 프로젝트 전체에서 찾고, 있으면 확인을 거쳐 고친다. 저장하지 않은 변경이 있는 문서는 저장하지 않고 남긴다. 실행 취소는 지금 문서만 되돌린다.
- 원시 HTML 의 `<a href="#...">` 와 여러 줄로 쓴 Setext 헤딩은 고치지 않는다.

### 3.26 다이어그램·그림 크게 보기
- `web/js/lightbox.js`: 다이어그램이나 80×40px 이상의 그림에 마우스를 올리면 ⤢ 버튼이 보인다. 더블클릭(Source 열기)과 겹치지 않도록 버튼으로 연다. 휠 확대, 끌어서 이동, Esc 로 닫기.
- 다이어그램은 밝은 테마의 SVG 글자(`plain`)로 다시 그려 SVG·PNG 로 저장한다. 그림은 원본 파일을 복사해 저장한다 (웹 그림은 저장 버튼이 없다).
- JS 는 `kcSaveImage(kind, data)` 를 부르고 `preview/ImageSaver` 가 저장 위치를 물어 쓴다.

### 3.27 Preview 목차 사이드바
- `web/js/toc.js`: 오른쪽 위 ☰ 버튼으로 여닫는다. 헤딩이 없으면 버튼을 감춘다. 누르면 그 헤딩으로 가고, 스크롤에 따라 보고 있는 헤딩을 표시한다.
- 열림 상태는 `kcTocChanged(open)` 으로 워크스페이스에 저장해 모든 Preview 가 같이 쓴다 (`PreviewZoom`).

### 3.28 역방향 스크롤 (Preview → Source)
- Split 탭과 Markdown Preview 뷰에서 미리보기를 스크롤하면 Source 가 같은 줄로 따라온다 (`LivePreview.followPreview`).
- 되돌림을 막는다: JS 는 스크립트가 맞춘 위치로의 스크롤을 알리지 않고, Java 는 포커스나 마우스가 미리보기에 있을 때만 받으며, 따라 옮긴 Source 위치는 미리보기로 다시 보내지 않는다.

### 3.29 Git 렌더링 비교
- *Compare with Git (Rendered)* 는 읽기 전용 편집기(`compare/RenderedCompareEditor`)를 연다. 고른 커밋의 내용과 지금 내용(저장하지 않은 변경 포함)을 비교하며, 편집기에 다시 포커스를 주면 지금 내용을 새로 읽는다.
- 이력은 Team API(`IFileHistoryProvider`)로 읽으므로 EGit 에 직접 의존하지 않는다. 커밋 시각의 역순으로 나열하고 처음에는 가장 최근 것과 비교한다.
- `web/js/compare.js`: 두 원문을 각각 렌더링해 블록 단위 최장 공통 부분열로 맞춘다. 목록·표·인용은 항목과 행까지 내려가고, 비슷한 블록끼리는 달라진 낱말을 표시한다.
- 한계: 옛 문서의 그림은 지금 파일로 보인다. 그림 주소처럼 글자가 아닌 것만 바뀌면 블록만 표시된다. 코드 블록은 줄이 아니라 블록과 낱말 단위로 표시한다.

## 4. 아키텍처

### 4.1 구성

업데이트 사이트 배포를 위해 **Maven Tycho 멀티 모듈** 구조로 구성한다. 모듈 배치는 `kcube-maven-goals-plugin` 과 동일한 **루트 직하 평면 구조**를 따른다. (상세는 8장 참고)

```
kcube-markdown-viewer/
├── pom.xml                                 # 부모 POM (Tycho 설정, p2 저장소, 모듈 목록)
├── .gitignore
├── com.kcube.md/                           # 플러그인 (실제 코드)
│   ├── META-INF/MANIFEST.MF
│   ├── plugin.xml
│   ├── build.properties                    # web/, icons/ 포함 필수
│   ├── pom.xml                             # eclipse-plugin
│   ├── icons/md.png
│   ├── web/                                # 기존 JS 뷰어 (오프라인 동작)
│   │   ├── viewer.html
│   │   ├── css/                            # bootstrap, highlight 테마, MarkDownViewer.css, viewer.css, export.css(내보낸 파일 전용)
│   │   ├── js/                             # markdown-it, highlight.js, html.js, frontmatter.js, gfm.js, math.js, viewer.js, search.js, zoom.js, export.js, richcopy.js, lightbox.js, toc.js, compare.js
│   │   └── katex/                          # KaTeX 0.19.8 (min js/css, woff2 글꼴)
│   └── src/com/kcube/md/
│       ├── editor/
│       │   ├── MarkdownMultiPageEditor.java    # Source/Preview/Split 탭 에디터
│       │   ├── MarkdownTextEditor.java         # Source·Split 공용 텍스트 에디터 (옆 패널)
│       │   └── MarkdownEditorContributor.java  # 전역 액션 연결
│       ├── views/
│       │   └── MarkdownPreviewView.java        # 실시간 미리보기 뷰
│       ├── compare/                            # Git 커밋과의 렌더링 비교
│       ├── outline/
│       │   ├── HeadingParser.java              # 헤딩 트리 해석
│       │   └── MarkdownOutlinePage.java        # Outline 뷰 페이지
│       ├── source/
│       │   ├── MarkdownSourceViewerConfiguration.java  # Source 문법 색 설정
│       │   ├── MarkdownPartitions.java         # 펜스 코드·주석·front matter 파티셔닝
│       │   ├── MarkdownPartitioner.java        # front matter 가 생기거나 없어지면 다시 나눔
│       │   ├── MarkdownScanner.java            # 본문 문법 토큰 스캐너
│       │   ├── MarkdownColors.java             # 밝은/어두운 색 토큰
│       │   ├── Folds.java, FoldingUpdater.java # 접을 범위 찾기, 접기 표시 갱신
│       │   └── *Rule.java, ScannerUtil.java    # front matter·펜스·줄머리·링크·인라인·이스케이프 규칙
│       ├── preview/
│       │   ├── MarkdownBrowser.java            # JS 뷰어 로드 + 렌더링 호출 래퍼
│       │   ├── PreviewLinks.java               # Preview 링크 열기·확인
│       │   └── LivePreview.java                # 에디터 추적 실시간 갱신 (뷰·Split 공용)
│       ├── link/
│       │   ├── LinkTarget.java, LinkOpener.java    # 주소 해석, 열기
│       │   ├── LinkScanner.java, MarkdownLink.java # Source 에서 링크 찾기
│       │   ├── HeadingAnchors.java             # GitHub 방식 헤딩 이름
│       │   ├── LinkChecker.java, BrokenLinkMarker.java # 없는 파일·헤딩 표시
│       │   ├── ProjectLinkCheck.java, CheckLinksHandler.java # 프로젝트 전체 검사
│       │   ├── MovedLinks.java                 # 파일을 옮길 때의 새 주소
│       │   ├── TableOfContents.java            # 목차 만들기
│       │   ├── LinkCompletion.java, LinkProposal.java  # 경로·헤딩 자동 완성
│       │   ├── MarkdownLinkDetector.java       # Ctrl/Cmd+클릭
│       │   └── AnchorRevealer.java             # 헤딩으로 이동할 수 있는 에디터가 구현
│       ├── refactor/
│       │   ├── LinkUpdate.java                 # 이름 변경·이동 참여자
│       │   └── RenameLinksParticipant.java, MoveLinksParticipant.java
│       ├── edit/
│       │   ├── FormatTableHandler.java         # 표 정렬 명령
│       │   ├── TableFormatter.java             # 표 찾기, 열 너비 맞추기
│       │   ├── TableCells.java, TableHandler.java # 표에서 칸 이동, 행·열 넣고 빼기
│       │   ├── TextWidth.java                  # 글자 폭 (한글 2칸)
│       │   ├── EmphasisHandler.java, LinkHandler.java, TocHandler.java  # 굵게·기울임·링크·목차 명령
│       │   ├── InlineEdits.java, InlineText.java   # 한 줄 안의 강조·링크 규칙
│       │   ├── ListContinuation.java           # 목록·인용에서 Enter
│       │   ├── SourceLines.java                # 줄에서 편집할 본문 (표시·코드 제외)
│       │   ├── SourceEdits.java                # 편집 명령 공용 (한 번에 되돌리기, 상태 줄)
│       │   ├── SmartPaste.java, ImageFiles.java    # 붙여넣기·끌어다 놓기, 이미지 저장
│       │   └── PastedTable.java                # 스프레드시트 셀을 표로
│       ├── prefs/
│       │   └── Settings.java, SettingsDefaults.java, SettingsPage.java # 설정값, 기본값, 설정 화면
│       ├── export/
│       │   ├── ExportHtmlHandler.java          # HTML 내보내기 명령 (저장 위치·결과 대화상자)
│       │   ├── CopyRichTextHandler.java        # 서식 있는 복사 명령
│       │   └── HtmlExporter.java               # 본문에 CSS·이미지·글꼴을 넣어 HTML 파일로 저장, 복사용 HTML
│       └── util/
│           ├── BlockScanner.java               # 인용·목록·코드 블록 해석 (표·헤딩·링크 공용)
│           ├── FrontMatter.java                # front matter 찾기
│           ├── HtmlTags.java                   # Preview 가 태그로 처리하는 원시 HTML
│           ├── JsUtils.java                    # Java 문자열 → JS 리터럴 변환
│           ├── EditorInputs.java               # md 판별, 이미지 기준 경로
│           ├── SourceScroll.java               # Source 맨 위 줄 읽기/쓰기 (스크롤 동기화)
│           └── EditorTheme.java                # 에디터 배경색·다크 여부 (Preview 테마·문법 색 공용)
├── com.kcube.md.tests/                     # 테스트 (Feature 에 넣지 않음, 7장 참고)
│   ├── src/com/kcube/md/**/*Test.java      # 화면 없이 도는 테스트
│   ├── src/com/kcube/md/ui/*UiTest.java    # 워크벤치를 띄우는 테스트 (-Pui-tests)
│   └── web/*.test.js                       # JS 뷰어 테스트 (Node)
├── com.kcube.md.feature/                   # 설치 단위 (Feature)
│   ├── feature.xml
│   ├── build.properties
│   └── pom.xml                             # eclipse-feature
└── com.kcube.md.update-site/               # 업데이트 사이트 (p2 Repository)
    ├── category.xml
    └── pom.xml                             # eclipse-repository
```

### 4.2 의존 번들
- `org.eclipse.ui`
- `org.eclipse.ui.editors`
- `org.eclipse.ui.views` (Outline 페이지)
- `org.eclipse.jface.text`
- `org.eclipse.core.runtime`
- `org.eclipse.core.resources`, `org.eclipse.core.filesystem` (링크 파일 열기)
- `org.eclipse.ltk.core.refactoring` (선택: 이름 변경·이동 때 링크 수정), `org.eclipse.core.filebuffers` (열린 문서의 내용), `org.eclipse.team.core` (선택: 렌더링 비교의 커밋 이력)
- `org.slf4j.api`

### 4.3 plugin.xml 확장점
- `org.eclipse.ui.editors` — 멀티탭 에디터 등록 (`extensions="md,markdown"`)
- `org.eclipse.ui.views` — Markdown 카테고리 및 Preview 뷰 등록
- `org.eclipse.ui.commands`, `org.eclipse.ui.menus`, `org.eclipse.ui.handlers` — 명령과 메뉴·툴바. Source 편집 명령은 `org.eclipse.ui.contexts`, `org.eclipse.ui.bindings` 로 단축키를 더한다. 표시 조건은 `org.eclipse.core.expressions.definitions` 의 `com.kcube.md.editorActive` 를 함께 쓴다
- `org.eclipse.ui.editors.annotationTypes` 와 마커 확장점 — 깨진 링크 표시
- `org.eclipse.ltk.core.refactoring.renameParticipants`, `moveParticipants` — 이름 변경·이동 때 링크 수정
- `org.eclipse.ui.preferencePages`, `org.eclipse.ui.keywords`, `org.eclipse.core.runtime.preferences` — 설정 화면과 기본값

### 4.4 Java ↔ JS 연동 규칙
- JS 진입점 (Java 에서 `browser.execute` 로 호출): `renderMarkdown(markdown, baseUri)`, `applyFont(family, sizePx)`, `applyTheme(dark, background)`, `openSearch()`, `scrollToLine(line)`, `setZoom(percent)`, `stepZoom(direction, source)`, `exportHtml(token, markdown, baseUri, richCopy)`, `scrollToAnchor(fragment)`, `showBrokenLinks(baseUri, hrefs, reasons)`. `getTopLine()` 은 `browser.evaluate` 로 읽는다
- 뷰어 페이지 로드: `FrameworkUtil.getBundle(...).getEntry("web/viewer.html")` → `FileLocator.toFileURL()` → `browser.setUrl()`. `web/` 리소스를 푸는 일은 세션에서 처음 한 번만 하고, 그 뒤의 브라우저는 풀어 둔 주소를 쓴다 (`MarkdownBrowser._viewerUrl`)
- 문자열 전달은 반드시 `JsUtils.toJsString()` 사용
  - `"`, `\`, `\n`, `\r`, `\u2028`, `\u2029` 이스케이프
  - `<` → `\u003c` 치환 (`</script>` 주입 방지)

### 4.5 외부 라이브러리 버전

`web/` 에 파일째 넣어 배포한다. 최신 버전과 보안 권고는 2027-01-02 에 npm 에서 확인했다.

| 라이브러리 | 사용 버전 | 최신 버전 | npm 패키지의 파일 → `web/` |
|---|---|---|---|
| markdown-it | 15.3.0 | 15.3.0 | `markdown-it`: `dist/browser/markdown-it.umd.min.js` → `js/markdown-it.min.js` |
| highlight.js | 11.13.0 | 11.13.0 | `@highlightjs/cdn-assets`: `highlight.min.js` → `js/`, `styles/default.min.css` → `css/` |
| Mermaid | 13.0.0 | 13.0.0 | `mermaid`: `dist/mermaid.min.js` → `js/` |
| KaTeX | 0.19.8 | 0.19.8 | `katex`: `dist/katex.min.js`, `dist/katex.min.css`, `dist/fonts/*.woff2` → `katex/` |
| Bootstrap (CSS 만) | 3.2.0 | 5.3.9 (3.x 는 3.4.1) | `bootstrap`: `dist/css/bootstrap.css` → `css/` |

빌드 도구 Tycho 는 4.0.13 이다 (최신 5.0.4, 시험하지 않음). 배포하는 플러그인에는 들어가지 않는다.

**Bootstrap 을 3.2.0 에 두는 이유**
- 5.3.9 는 일반 인용문의 막대와 들여쓰기가 없어지고, h5·h6 이 h4 보다 크거나 같아지며, 여백·링크·코드 블록 모양도 달라진다. `:root` 의 `scroll-behavior: smooth` 때문에 스크롤 동기화와 검색 테스트도 실패한다.
- 3.4.1 은 링크 색 말고는 화면이 같다. 다만 인쇄 규칙이 `@media print {\n  *,` 로 시작해 `HtmlExporter` 가 지우지 못하므로 함께 고쳐야 한다.
- 3.2.0 에 걸린 보안 권고는 Bootstrap 의 JavaScript 쪽 문제로 보이며, 여기서는 CSS 만 쓴다.

**라이브러리를 올릴 때**
1. 위 표의 파일을 바꾼다. markdown-it 은 13.0.1 에서 올리면서 배포 파일의 경로와 이름이 바뀌었다.
2. `web/THIRD_PARTY_NOTICES.txt`, `README.md`, `README_ko.md`, 이 표의 버전을 고친다.
3. `node --test com.kcube.md.tests/web/html.test.js` 와 `mvn verify -Pui-tests` 를 돌리고, 밝은 테마와 어두운 테마에서 화면을 확인한다.
4. Mermaid 는 기본 글꼴이 바뀔 수 있다. 잰 크기와 그린 크기가 다르면 글자가 잘리므로 `viewer.js` 의 그림 글꼴을 Mermaid 의 기본 글꼴과 맞춘다.

## 5. 기술 제약 및 주의사항

| 항목 | 내용 |
|---|---|
| Java 버전 | Java 17 |
| 브라우저 엔진 | Windows는 `SWT.EDGE`(WebView2)로 생성한다. 만들지 못하면 IE 모드 안내(Edge 전환을 위한 WebView2 설치 방법, 한글·영문)를 뷰어 대신 표시한다. Edge는 콜백 안에서 다른 작업을 바로 하면 교착될 수 있어 `asyncExec`로 미룬다 |
| JS 호환성 | 구형 IE 모드가 아닌 Edge/WebKit 기준으로 동작 확인 |
| 외부 리소스 | **CDN 사용 금지** — 사내망/오프라인 대비, 모든 라이브러리 로컬 포함 |
| 이미지 경로 | md 파일 기준 상대 경로 → JS에 base 경로 전달하여 보정 필요 |
| 스크롤 | `setText()` 재로딩 방식 금지 (스크롤 초기화됨), JS로 본문만 교체 |

## 6. 코딩 규칙

### 6.1 공통
- 프로젝트에 기존 프레임워크가 있으면 **그 프레임워크 방식을 따른다**
- 코드는 Java 17 기준 문법 사용 가능 (패턴 매칭 `instanceof`, switch 화살표, 텍스트 블록 등)

### 6.2 주석
- **Java의 모든 메소드에 Javadoc 주석** 작성 (`@param`, `@return` 포함)
- 의미가 분명하지 않은 **필드/변수에도 주석** 작성
- **JavaScript의 모든 함수에도 JSDoc 주석** 작성

```java
/**
 * 편집 중인 문서를 JS 뷰어로 전달해 렌더링한다.
 */
private void refreshPreview() { ... }
```

```javascript
/**
 * Java(Eclipse)에서 호출하는 렌더링 진입점.
 * @param {string} markdown 원본 Markdown 텍스트
 */
function renderMarkdown(markdown) { ... }
```

### 6.3 로그
- 로거 변수명: `_log` (SLF4J)
- 로그 호출은 **항상 레벨 체크로 감싼다**
- 로그 메시지는 **영어**로 작성
- 파라미터는 `{}` 플레이스홀더 사용

```java
/** 로거 */
private static final Logger _log = LoggerFactory.getLogger(MarkdownMultiPageEditor.class);

if (_log.isDebugEnabled()) {
    _log.debug("Tracking markdown editor: {}", name);
}

if (_log.isErrorEnabled()) {
    _log.error("Failed to load viewer page", e);
}
```

## 7. 개발 환경

- Eclipse IDE for RCP and RCP Developers
- 새 프로젝트: File > New > Plug-in Project
- 실행/디버그: Run As > Eclipse Application (런타임 워크벤치)
- 배포 빌드: Maven 3.9+ / JDK 17, `mvn clean verify` (8장 참고)
- 테스트
  - `mvn clean verify` 는 화면이 필요 없는 테스트까지 돌린다 (CI 와 같다).
  - `mvn clean verify -Pui-tests` 는 워크벤치를 띄우는 `*UiTest` 도 돌린다. 화면이 있는 환경이 필요하다.
  - `node --test com.kcube.md.tests/web/*.test.js` 는 JS 뷰어를 브라우저 없이 확인한다 (Node 20 이상, 추가 설치 없음).

## 8. 배포 — 업데이트 사이트 설치 구조

### 8.1 목표
- 사용자는 **Help > Install New Software...** 에서 업데이트 사이트 URL을 추가해 설치
- 신규 버전 배포 시 **Help > Check for Updates** 로 자동 업데이트
- 사내망(오프라인) 환경에서는 압축된 업데이트 사이트(zip)를 **Archive...** 로 설치 가능

### 8.2 구성 단위

| 단위 | ID | 역할 |
|---|---|---|
| Plugin (Bundle) | `com.kcube.md` | 실제 코드, plugin.xml, web 리소스 |
| Feature | `com.kcube.md.feature` | 설치·업데이트 단위. 플러그인 묶음 + 라이선스/설명 |
| Update Site | `com.kcube.md.update-site` | p2 Repository 생성 (`content.jar`, `artifacts.jar`, `plugins/`, `features/`) |

- 사용자에게 보이는 설치 단위는 **Feature**이며, 플러그인을 직접 노출하지 않는다.
- 기능이 늘어 번들을 분리하면(`com.kcube.md.core`, `com.kcube.md.ui`) Feature에 추가만 하면 된다.

### 8.3 빌드 도구
- **Maven + Eclipse Tycho 4.x** 사용 (CI/명령행 빌드, 재현 가능한 p2 저장소 생성)
- 빌드 명령: `mvn clean verify`
- 결과물:
  - `com.kcube.md.update-site/target/repository/` → 업데이트 사이트 폴더 (웹서버 업로드용)
  - `com.kcube.md.update-site/target/com.kcube.md.update-site-<버전>.zip` → 오프라인 설치용

### 8.4 주요 설정 파일

**pom.xml (부모)** — 핵심 부분 (`kcube-maven-goals-plugin` 과 동일 방식)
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
    <plugin>  <!-- target-platform-configuration: win32 / macosx(aarch64, x86_64) / linux 환경 -->
  </plugins>
</build>
```
- 별도 타깃 플랫폼 모듈·`.mvn/extensions.xml` 없이 **p2 저장소를 부모 POM에 직접 선언**한다.
- 컴파일 레벨은 `Bundle-RequiredExecutionEnvironment: JavaSE-17`(MANIFEST)과 `.settings/org.eclipse.jdt.core.prefs`로 지정한다.
- `IURIEditorInput` 이 `org.eclipse.ui.ide` 에서 비공개 API로 표시되므로, 플러그인 `.settings/org.eclipse.jdt.core.prefs` 에 `forbiddenReference=warning` 을 둔다.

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
- `plugin.xml`에 확장점을 쓰므로 `singleton:=true` 필수
- SLF4J는 `Require-Bundle`이 아닌 **`Import-Package`** 로 참조 (1.x/2.x 호환)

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
- `web/`, `icons/` 누락 시 설치본에서 Preview가 빈 화면이 되므로 반드시 포함

**feature.xml**
```xml
<?xml version="1.0" encoding="UTF-8"?>
<feature id="com.kcube.md.feature"
         label="KCube Markdown Viewer"
         version="1.0.0.qualifier"
         provider-name="KCube">
   <description>Markdown editor and preview for Eclipse.</description>
   <copyright>Copyright (c) KCube.</copyright>
   <license url="">License text</license>

   <plugin id="com.kcube.md" version="0.0.0" unpack="false"/>
</feature>
```
- `unpack="false"`: jar 그대로 설치. web 리소스는 `FileLocator.toFileURL()`이 실행 시 캐시 폴더로 풀어 주므로 jar 형태로도 동작
- 이클립스 기본 번들(UI, 에디터, SLF4J)은 Feature에 **포함하지 않고** 의존성으로만 선언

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
- 카테고리가 없으면 설치 화면에서 "Group items by category" 체크 시 목록에 안 보이므로 반드시 정의
- 향후 다른 KCube 플러그인(예: 링크뷰)도 같은 `KCube Tools` 카테고리로 묶어 **하나의 업데이트 사이트**에서 배포 가능

**com.kcube.md.update-site/pom.xml**
```xml
<artifactId>com.kcube.md.update-site</artifactId>
<packaging>eclipse-repository</packaging>
```
- 각 모듈 packaging: bundle → `eclipse-plugin`, feature → `eclipse-feature`, site → `eclipse-repository`

### 8.5 버전 규칙

| 위치 | 형식 | 예 |
|---|---|---|
| MANIFEST.MF / feature.xml | `major.minor.micro.qualifier` | `1.0.0.qualifier` |
| pom.xml | `major.minor.micro-SNAPSHOT` | `1.0.0-SNAPSHOT` |
| 빌드 결과 | qualifier → 빌드 시각 치환 | `1.0.0.202610081530` |

- 세 위치의 버전(major.minor.micro)은 **항상 일치**시킨다 (불일치 시 Tycho 빌드 실패)
- 일괄 변경: `mvn org.eclipse.tycho:tycho-versions-plugin:set-version -DnewVersion=1.1.0-SNAPSHOT`
- qualifier가 매 빌드마다 증가하므로 같은 버전이라도 **Check for Updates로 갱신 인식**
- 버전 증가 기준: 버그 수정 → micro, 기능 추가 → minor, 호환성 깨짐 → major

### 8.6 배포·호스팅
- `target/repository/` 내용을 **정적 웹서버**(사내 웹서버, Nginx, Apache, GitHub Pages 등)에 그대로 업로드
- 업데이트 사이트 URL 예: `https://<서버>/eclipse/kcube/`
- 버전별 이력을 남기려면 버전 폴더 + **Composite Repository** 구성 권장
  ```
  /eclipse/kcube/
  ├── compositeContent.xml
  ├── compositeArtifacts.xml
  ├── 1.0.0/
  └── 1.1.0/
  ```
- HTTPS 사용 권장 (HTTP는 최신 이클립스에서 경고 표시)

### 8.7 서명 (선택)
- 미서명 시 설치 중 **"Unsigned content" 경고**가 뜨지만 설치는 가능
- 사내 배포는 미서명 허용, 외부(마켓플레이스) 배포 시 코드 서명 인증서로 jar 서명 권장
  - Tycho: `tycho-gpg-plugin`(PGP 서명) 또는 `maven-jarsigner-plugin` 사용

### 8.8 설치 검증 체크리스트
- [ ] 깨끗한 Eclipse(2024-12 이상)에 업데이트 사이트 URL로 설치 성공
- [ ] zip 파일(Archive)로 오프라인 설치 성공
- [ ] 설치 후 `.md` 파일이 KCube Markdown Viewer로 열림
- [ ] Preview 탭에서 web 리소스 정상 로드 (빈 화면 아님)
- [ ] Window > Show View > Markdown > Markdown Preview 표시
- [ ] 버전 올려 재배포 후 Check for Updates로 업데이트 감지
- [ ] Windows / macOS 양쪽에서 Browser(Edge/WebKit) 동작 확인

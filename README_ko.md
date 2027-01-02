# KCube Markdown Viewer

[English](README.md) | **한국어**

Eclipse에서 Markdown(`.md`, `.markdown`) 파일을 **Source / Preview** 탭으로 편집하고 바로 미리 볼 수 있는 플러그인입니다.

## 주요 기능

- **Source / Preview / Split 탭**: Source 탭에서 Eclipse 텍스트 에디터로 편집하고, Preview 탭에서 렌더링된 결과를 보며, Split 탭에서는 둘을 나란히 봅니다. 파일을 처음 열면 Preview 탭이 먼저 표시됩니다.
- **Source 탭 문법 색**: 헤딩, 목록, 인용, 코드, 링크, 강조에 색을 입히며 다크 테마용 색을 따로 씁니다.
- **접기**: Source 의 왼쪽 눈금자에서 헤딩 아래 본문과 여러 줄 코드 블록·주석·front matter 를 접고 펼칩니다. Markdown > *Folding* 으로 모두 접거나 펼칠 수 있습니다.
- **스크롤 동기화**: 탭을 바꿔도 보던 위치가 이어지고, Split 탭과 Markdown Preview 뷰는 Source 스크롤을 따라갑니다.
- **새로 고침**: `git pull` 등으로 디스크의 파일이 바뀐 것을 Eclipse 가 알아채면 열려 있는 Preview 도 자동으로 갱신됩니다. 에디터(모든 탭)나 Markdown Preview 뷰에서 F5 를 누르면 디스크를 바로 확인하며, 저장하지 않은 편집 내용은 유지됩니다.
- **더블클릭으로 고치기**: Preview 에서 고칠 곳을 더블클릭하면 Source 의 그 줄이 열리고 낱말이 선택됩니다.
- **실시간 Markdown Preview 뷰**: Window > Show View > Other… > Markdown > *Markdown Preview* 에서 편집 내용을 입력 즉시 옆 뷰로 확인할 수 있습니다.
- **Outline**: Outline 뷰에 헤딩 목차가 나오고, 누르면 Source 나 Preview 에서 그 위치로 이동합니다.
- **Quick Outline**: Ctrl/Cmd+O 를 누르고 헤딩 이름 일부를 입력한 뒤 Enter 로 바로 이동합니다.
- **다이어그램·그림 크게 보기**: Preview 에서 마우스를 올려 ⤢ 를 누릅니다. 휠로 확대하고 끌어서 옮기며, 다이어그램은 SVG·PNG 로 저장합니다.
- **목차 사이드바**: Preview 오른쪽 위의 ☰ 를 누르면 헤딩 목록이 열리고 보고 있는 헤딩을 표시합니다. Split 탭에서는 Preview 를 스크롤해도 Source 가 따라옵니다.
- **Git 렌더링 비교**: Markdown > *Compare with Git (Rendered)* (우클릭 메뉴에도 있음)를 누르면 커밋 이후 바뀐 곳을 렌더링한 문서에서 보여 줍니다. 저장하지 않은 변경도 포함하며, 바뀐 블록·목록 항목·표의 행·낱말을 표시하고 비교할 커밋을 고를 수 있습니다. 프로젝트가 Git(EGit)에 연결되어 있어야 합니다.
- **Preview 검색**: Ctrl/Cmd+F 로 검색바를 열어 대소문자 구분 없이 검색합니다. 한글을 지원하며 Enter / Shift+Enter 로 이동합니다.
- **Preview 확대/축소**: Ctrl/Cmd 와 `+` / `-` 또는 마우스 휠로 이미지·수식·다이어그램까지 50~300% 로 확대/축소하고, Ctrl/Cmd+0 으로 되돌립니다. 배율은 저장되며 모든 Preview 에 함께 적용됩니다.
- **Source와 같은 글꼴·테마**: Eclipse 텍스트 글꼴을 Preview에 그대로 적용하고, 에디터 배경이 어두우면 다크 테마로 바뀝니다.
- **링크**: 웹 링크(코드 블록 안의 `http(s)://` 주소 포함)는 시스템 브라우저로, 다른 파일 링크는 Eclipse 에디터로 열어 헤딩(`other.md#헤딩`)이나 줄(`#L10`)로 이동합니다. 없는 파일이나 헤딩을 가리키는 링크는 Preview 에서 빨간 밑줄로, Source 에서 경고로 표시합니다.
- **링크 편집**: Source 에서 Ctrl/Cmd+클릭으로 링크를 따라가고, `(...)` 안에서 Ctrl+Space 로 파일·폴더·헤딩 이름을 자동 완성합니다.
- **GitHub 확장 문법**: 표, 취소선, 작업 목록, 알림 상자(`> [!NOTE]`), 각주.
- **코드 하이라이트**: 코드 블록 구문 강조, 복사 버튼, 접기/펼치기를 제공합니다. 인라인 코드를 클릭하면 복사됩니다. ```` ```mermaid ```` 블록은 다이어그램으로 그립니다.
- **수식**: `$...$`, `$$...$$`, ```` ```math ```` 블록을 KaTeX 로 그립니다.
- **front matter**: 파일 맨 앞의 `---` 사이에 적은 YAML 항목(title, date, tags 등)을 제목이 아니라 표로 보여 줍니다.
- **HTML 태그**: `<details>`, `<img width>`, `<sub>`, `<kbd>`, `<p align>` 처럼 GitHub 에서 쓰는 안전한 태그를 그대로 표시하고 주석은 숨깁니다. 스크립트는 실행되지 않습니다.
- **이미지 지원**: md 파일 기준 상대 경로 이미지를 표시합니다.
- **이미지·주소 붙여넣기**: 갈무리한 화면이나 이미지 파일을 Source 에 붙여 넣거나 끌어다 놓으면 문서 옆 `images` 폴더에 저장하고 `![](images/...)` 를 넣습니다. 글자를 고르고 웹 주소를 붙여 넣으면 링크가 됩니다.
- **엑셀 셀 붙여넣기**: 엑셀이나 Google Sheets 에서 복사한 셀을 Source 에 붙여 넣으면 열을 맞춘 Markdown 표가 됩니다.
- **편집 단축키**: Source 에서 Ctrl/Cmd+B 와 Ctrl/Cmd+I 로 선택한 글자나 커서가 있는 낱말을 굵게·기울임으로 바꾸거나 되돌리고, Ctrl/Cmd+Alt+K 로 링크를 만듭니다. 목록·작업 목록·인용에서 Enter 를 누르면 다음 기호나 번호가 이어지고, 빈 항목에서 누르면 목록이 끝납니다.
- **새 파일과 조각**: File > New > *Markdown File* 로 제목이 든 파일을 만듭니다. 줄 처음에서 Ctrl+Space 를 누르면 표, 코드 블록, Mermaid 다이어그램, 알림 상자, 작업 목록 등을 넣습니다.
- **번호 다시 매기기**: Markdown > *Renumber List* 가 커서가 있는 번호 목록(하위 목록 포함)의 번호를 차례대로 맞춥니다.
- **헤딩 이름 바꾸기**: Markdown > *Rename Heading...* (Alt+Shift+R) 로 바꾸면 이 문서와 다른 문서의 `#앵커` 링크도 함께 고칩니다.
- **표 정렬**: Source 에서 Ctrl/Cmd+Shift+F (또는 Markdown > *Format Table*)를 누르면 커서가 있는 표의 열 너비를 맞춥니다. 한글은 2칸으로 계산합니다. 여러 표를 선택하면 한 번에 맞추며, 저장할 때 자동으로 바꾸지는 않습니다.
- **표 편집**: 표 안에서 Tab / Shift+Tab 을 누르면 다음/이전 칸으로 이동하고, 마지막 칸에서 Tab 을 누르면 행이 추가됩니다. 행과 열은 Markdown 메뉴에서 넣고 지웁니다.
- **목차**: Markdown > *Insert/Update Table of Contents* 가 커서 아래에 있는 헤딩의 링크 목록을 넣습니다. 헤딩을 바꾼 뒤 다시 실행하면 새로 고칩니다.
- **프로젝트 링크 검사**: Markdown > *Check Links in Project* 가 프로젝트의 모든 Markdown 파일에서 깨진 링크를 찾아 Problems 뷰에 보여 줍니다. 프로젝트·폴더·파일을 우클릭해 *Check Markdown Links* 로 그 범위만 검사할 수도 있습니다.
- **링크 자동 수정**: Project Explorer 에서 파일이나 폴더의 이름을 바꾸거나 옮기면 그것을 가리키는 Markdown 링크와 옮긴 문서 안의 상대 경로를 함께 고칩니다. HTML 태그(`<img src>` 등)에 적은 주소는 고치지 않습니다.
- **설정**: Window > Preferences > *KCube Markdown Viewer* 에서 파일을 열 때 먼저 보일 탭, 이미지를 저장할 폴더, 더블클릭으로 Source 열기, 접기, 저장할 때 목차 새로 고침(기본은 끔)을 정합니다.
- **서식 있는 복사**: Markdown > *Copy as Rich Text* (툴바와 Source 우클릭에도 있음)로 렌더링한 문서를 복사해 메일·위키·워드에 붙여 넣습니다. 헤딩, 표, 코드 색, 이미지, 다이어그램이 유지됩니다. Source 에서 글자를 고르면 그 줄들만 복사합니다. 수식은 TeX 원문으로 붙습니다.
- **HTML 내보내기**: File > *Export to HTML...* (또는 툴바 버튼)로 이미지·다이어그램·수식까지 담은 HTML 파일 하나를 만듭니다. Eclipse 가 없는 사람에게 보내거나, 브라우저에서 열어 PDF 로 인쇄할 수 있습니다.
- **완전 오프라인**: markdown-it, highlight.js, Mermaid, KaTeX, CSS를 모두 플러그인에 포함하며 CDN을 사용하지 않습니다.

## 요구 사항

- Eclipse 4.33(2024-09) 이상
- Java 17 이상 (빌드 및 실행)
- Windows: Preview 용 [Microsoft Edge WebView2 Runtime](https://developer.microsoft.com/microsoft-edge/webview2/)

## 설치

jar 한 개를 Eclipse `dropins` 폴더에 복사하고 `-clean` 으로 재시작하면 됩니다. 자세한 절차와 문제 해결은 [INSTALL_ko.md](docs/INSTALL_ko.md) 의 *일반 사용자 설치 가이드*를 참고하세요.

## 빌드

JDK 17 과 Maven 이 필요합니다. Maven Tycho 로 빌드합니다.

```bash
./build.sh             # dist/ 에 플러그인 jar 와 update-site zip 생성
./build.sh --install   # 빌드 후 Eclipse dropins 에 설치
```

프로젝트 구조와 설계는 [DEVELOPMENT_ko.md](docs/DEVELOPMENT_ko.md) 를 참고하세요.

```
com.kcube.md              플러그인 (에디터, 뷰, web/ 뷰어)
com.kcube.md.tests        테스트 (배포하지 않음)
com.kcube.md.feature      Eclipse feature
com.kcube.md.update-site  p2 업데이트 사이트
```

## 서드파티 구성요소

| 구성요소 | 라이선스 |
|---|---|
| [markdown-it](https://github.com/markdown-it/markdown-it) 15.3.0 | MIT |
| [highlight.js](https://highlightjs.org/) 11.13.0 | BSD-3-Clause |
| [Bootstrap](https://getbootstrap.com/) 3.2.0 CSS | MIT |
| [Mermaid](https://mermaid.js.org/) 13.0.0 | MIT |
| [KaTeX](https://katex.org/) 0.19.8 | MIT |

자세한 내용은 [THIRD_PARTY_NOTICES.txt](com.kcube.md/web/THIRD_PARTY_NOTICES.txt) 를 참고하세요.

## 라이선스

[Apache License 2.0](LICENSE)

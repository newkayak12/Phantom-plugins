# Support for Atlassian

`dev.phantom.atlassian` · [English](./README.md)

Atlassian Cloud 사이트 하나의 Jira 이슈와 Confluence 페이지를 Atlassian 도구 창에서 다루고, Phantom AI Integration이 있으면
에이전트의 도구로도 제공합니다.

Atlassian, Jira, Confluence는 Atlassian의 상표입니다. 이 플러그인은 Atlassian과 제휴·후원·보증 관계가 없으며, 사용자의
사이트 REST API를 사용자 계정으로 호출합니다.

- **설정:** Settings | Tools | Atlassian에 사이트(`acme` 또는 `acme.atlassian.net`), 계정 이메일, API 토큰(id.atlassian.com |
  보안 | API 토큰)을 넣습니다. 토큰은 설정 파일이 아니라 IDE의 암호 저장소에 보관합니다. 연결 테스트는 사이트에 계정을
  물어 확인합니다.
- **Jira 탭:** 프로젝트 드롭다운(빠른 검색)과 빠른 필터(나에게 할당됨, 미해결, 14일 내 업데이트, 전체)가 아래 JQL을
  채우고, JQL은 직접 입력할 수도 있습니다. 찾은 이슈 목록과 그 아래에 고른 이슈의 설명과 상태 이력이 나오고, 전이...는
  지금 워크플로가 허용하는 전이를 보여주고 고른 것을 적용합니다. 이슈를 여러 개 고르면 모두에
  열린 전이만 보여주고 각각 옮깁니다. Enter나 더블클릭으로 이슈를 에디터 탭에 사이트처럼
  엽니다: 필드, 값이 있는 나머지 필드를 모은 세부 정보(스토리 포인트, 스프린트, 상위 항목, 컴포넌트 등), Jira가 렌더링한 설명, 그 아래 댓글, 상태 이력, 위쪽에 전이..., 댓글..., 새로 고침, 브라우저에서 열기.
  프로젝트, 필터, JQL은 다음 실행에도 유지됩니다.
- **Confluence 탭:** 위쪽 드롭다운에서 스페이스를 고르면(빠른 검색이 되고 다음 실행에도 유지) 그 아래에 사이드바와 같은
  콘텐츠 트리(페이지, 폴더, 화이트보드, 데이터베이스)가 나옵니다. Enter나 더블클릭으로 페이지는 에디터 탭에 렌더링해 열고,
  나머지 유형은 브라우저로 엽니다. 페이지 탭은(Confluence export view라 표, 패널, 코드 블록이 사이트와 같게 보이고, 이미지는 내 계정으로 받아 넣으며, 다른 페이지
  링크는 탭으로, 그 밖의 링크는 브라우저로 엽니다). 탭의 브라우저는 탭이 처음 보일 때만 시작하고, JCEF가 없으면 텍스트로
  보여줍니다. 검색어나 CQL(`space = DEV AND title ~ "plan"`)로 찾으면 트리 대신 결과가 나오고(검색어는 고른 스페이스 안에서),
  빈 검색은 트리로 돌아갑니다. 새 페이지...
  (스페이스 키, 선택적 상위 페이지 id, 제목, 본문), 수정...(제목과 본문), 삭제(먼저 묻고 스페이스의 휴지통으로 보냄)가
  있습니다. 본문은 저장 형식(Confluence의 XHTML)으로 편집합니다. 그대로 다시 저장되는 형식이기 때문이며, 서식 편집기는
  없습니다.
- **에이전트 (Phantom AI Integration 사용 시, 기본 꺼짐):** "에이전트가 Jira 이슈와 Confluence 페이지를 읽도록 허용"을 켜면
  Claude Code와 Codex가 `jira_search`, `jira_get_issue`(상태 이력과 가능한 전이 포함), `confluence_search`,
  `confluence_get_page`를 씁니다. "에이전트가 ... 변경을 요청하도록 허용"을 켜면 `jira_transition`,
  `confluence_create_page`, `confluence_update_page`, `confluence_delete_page`가 더해지며, 호출마다 무엇을 바꾸는지
  대화 상자로 보여 주고 확인하지 않으면 아무것도 하지 않습니다. 꺼진 도구는 에이전트에게 보이지 않습니다.

## 사용 전에 읽어 주세요

- **에이전트가 읽은 내용은 그 AI 제공자에게 갑니다.** 도구가 돌려준 이슈 본문, 상태 이력, 페이지 내용은 에이전트의
  대화에 들어가고, Claude Code는 이를 Anthropic에, Codex는 OpenAI에 보냅니다.
- **사용자의 사이트만, 요청할 때만 호출합니다.** 요청은 `https://<site>.atlassian.net`으로만 가며, Atlassian Cloud 호스트가
  아닌 사이트는 토큰을 쓰기 전에 거절합니다. 시작할 때나 주기적으로는 아무것도 요청하지 않습니다. Jira 목록은 탭이 처음
  보일 때, Enter, 새로 고침에서, Confluence는 Enter에서, 에이전트는 도구 호출로만 요청합니다.
- **API 토큰은 사용자 권한 그대로입니다.** 계정이 보고 바꿀 수 있는 것은 플러그인도, 허용한 뒤에는 에이전트도 요청할 수
  있습니다. 에이전트의 변경은 항상 IDE에서 확인합니다.

제한: Atlassian Cloud만 지원합니다(Data Center·Server, OAuth 없음). 사이트는 하나입니다. 이슈 목록은 최대 50개, 페이지
검색은 25개를 보여 줍니다. 댓글, 첨부, 보드, 이슈 생성은 없습니다.

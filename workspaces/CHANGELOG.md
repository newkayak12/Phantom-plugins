# Phantom Workspaces 변경 이력

## 미배포

## 0.7.13 (2026-12-04)

- Projects and Files 제목 줄의 New Worktree가 현재 프로젝트가 아니라 선택한 줄(저장소나 worktree)의 저장소에 worktree를 만든다. 아무것도 선택하지 않았으면 현재 프로젝트의 저장소를 쓴다.

## 0.7.12 (2026-12-04)

- Projects and Files가 Project 뷰와 같은 플랫폼 트리가 되었다. 저장소 아래에 worktree가 자식으로 붙어 화살표로 접히고, Recent Projects처럼 프로젝트 아바타(`.idea/icon.svg`나 색 글자)와 worktree의 브랜치 아이콘, 회색 브랜치·경로가 보인다. (#269)
- Projects and Files는 한 번 클릭하면 고르기만 하고, 두 번 클릭이나 Enter로 열거나 전환한다. 트리에서 글자를 치면 speed search로 이름을 찾고, 비어 있으면 Open Project… 링크가 나온다. 열린 프로젝트의 ×는 줄 오른쪽 끝에 나온다. (#269)
- Projects and Files 도구 창 제목에 Refresh, Git의 New Worktree, Collapse All 버튼이 생겼다. (#269)

## 0.7.11 (2026-12-03)

- Projects and Files 목록이 다시 읽힐 때(다른 창, IDE가 앞으로 올 때) 고른 줄이 현재 프로젝트로 튀지 않고 그대로 남는다. (#264)
- Projects and Files 목록에서 글자를 치면 검색 칸으로 들어가 바로 걸러지고, Shift+F10·메뉴 키로 줄의 메뉴를 연다. (#264)
- Projects and Files 줄의 메뉴가 액션 그룹(`PhantomWorkspaces.ProjectsListPopup`)이 되어 다른 플러그인이 항목을 더할 수 있고 단축키가 보인다. Delete 키는 확인을 거쳐 worktree를 지운다. (#265)
- Projects and Files에서 열린 프로젝트의 × 버튼은 마우스가 올라간 줄과 선택한 줄에만 보이고, 마우스가 올라간 줄은 강조된다. (#265)
- Projects and Files 메뉴를 열 때 EDT에서 폴더가 있는지 디스크를 읽지 않는다. 목록을 읽을 때 백그라운드에서 함께 확인한 값을 쓴다. (#265)
- IDE가 앞으로 올 때 Projects and Files는 목록의 저장소 `.git`이나 폴더가 바뀐 경우에만 다시 읽는다. (#265)
- Projects and Files의 긴 경로는 가운데를 줄여(…) 앞부분과 폴더 이름이 보이고, 브랜치·경로는 회색 보조 글자로 일정한 간격을 두고 표시된다. (#265)
- Select In(⌥F1)에 Projects and Files가 생겨, 현재 프로젝트의 줄을 골라 보여 준다. (#265)

## 0.7.10 (2026-12-02)

- 한국어 IDE에서 플러그인 설명이 한국어로 나온다. (#225)
- 플러그인 아이콘(라이트·다크)이 생겼다. (#224)
## 0.7.9 (2026-12-01)

- Projects and Files에서 프로젝트로 열린 worktree도 Delete Worktree…와 Rename Worktree…를 쓸 수 있다. 프로젝트를 먼저 닫고 지운 뒤(이름 변경은 옮긴 뒤 다시 탭으로 연다) 처리한다. git은 진행 표시와 함께 백그라운드에서 돌고, 실패는 오류 창 대신 알림 풍선으로 알린다. Phantom AI Integration의 worktree 트리도 같은 동작을 쓴다. (#218)
- Projects and Files 목록은 IDE 창이 다시 앞으로 올 때 새로 읽어, 밖에서 만들거나 지운 worktree가 바로 보인다. (#218)

## 0.7.8 (2026-11-27)

- Projects and Files에서 연결된 worktree를 오른쪽 클릭해 Rename…으로 이름을 바꾸면 폴더 이름도 같이 바뀐다(`git worktree move`). 최근 프로젝트는 새 경로를 따라가고, 프로젝트로 열린 worktree는 먼저 닫으라는 메시지와 함께 거절한다. (#179)

## 0.7.7 (2026-11-27)

- 저장소 하위 폴더에서 연 프로젝트도 그 저장소의 체크아웃으로 묶인다. 홈 폴더의 저장소는 그 아래 프로젝트를 차지하지 않는다. (#174)
- 워크트리 삭제·정리에서 git이 멈추면 1분 뒤 오류로 끝나고, git이 없거나 실행되지 않으면 오류 창으로 알린다. 터미널과 같은 PATH에서 git을 찾는다. (#174)
- Next/Previous Project Window는 프로젝트 탭이 둘 이상일 때만 켜진다. (#174)
- 창을 활성화할 때 그 프로젝트의 체크아웃만 읽고, 여러 창의 Projects and Files 목록이 한 번 읽은 결과를 함께 쓴다. (#174)

## 0.7.6 (2026-11-26)

- Projects and Files 제목 옆에 열린 프로젝트 수가 나온다. (#156)
- IDE 밖에서 지워진 폴더와 워크트리는 Projects and Files에 나오지 않고, 도구 창을 열 때마다 목록을 다시 읽는다. (#156)
- 프로젝트를 바꿀 때 도구 창 배치(위치, 크기, 열린 창)를 앞의 프로젝트에 맞추던 동작을 기본으로 끈다. Settings | Advanced Settings \| Phantom Workspaces에서 다시 켤 수 있다. (#156)

## 0.7.5 (2026-11-26)

- 이미 지워진 폴더를 삭제하려 하면 아무 일도 일어나지 않던 문제를 고쳤다. 그런 폴더는 "Remove from List"로 목록에서 빠지고, 워크트리였다면 git 워크트리 목록에서도 정리된다. (#155)

## 0.7.4 (2026-11-26)

- Projects and Files에서 열려 있지 않은 폴더를 지울 수 있다. 우클릭해 워크트리는 git worktree remove로 지우고(변경이 있으면 git이 거부하고 브랜치는 남는다), 다른 폴더는 휴지통으로 옮긴다. (#152)

## 0.7.3 (2026-11-26)

- Projects and Files 도구 창 아이콘을 Project 도구 창의 폴더 아이콘과 헷갈리지 않게 브랜치 아이콘으로 바꿨다. (#151)

## 0.7.2 (2026-11-26)

- 위쪽 프로젝트 탭 줄을 다시 숨긴다. 열린 프로젝트는 Projects and Files에서 본다. (#150)
- Projects and Files가 Project 보기 안의 한 보기가 아니라 왼쪽의 별도 도구 창이 된다. 프로젝트 창을 열면 한 번 펼쳐진다. Open, New, Clone 버튼은 Home의 편집기 탭에만 있다. (#150)

## 0.7.1 (2026-11-26)

- 위쪽 프로젝트 탭 줄이 돌아왔다. 0.7.0에서 Projects and Files 목록으로 대신하며 없앴던 것이다. (#149)
- 프로젝트 창도 왼쪽에 Projects and Files 목록을 보여 준다. Home에서만 기본이던 보기가 모든 프로젝트 창의 기본이 되고, 다른 보기를 기억한 프로젝트도 처음 열 때 이 목록으로 연다. (#149)

## 0.7.0 (2026-11-26)

- 위쪽 프로젝트 탭 줄 대신 Project 도구 창의 Projects and Files 보기가 열린 프로젝트와 최근 프로젝트를 저장소별로 보여 준다. worktree는 기본 체크아웃 아래에 들여쓰기로 붙고, 열지 않은 worktree도 `.git/worktrees`에서 읽어 나온다. 눌러서 전환하거나 탭으로 열고, ×로 닫고, 이름·경로·브랜치로 찾는다. (#147)
- 열린 프로젝트가 없으면 모달 환영 창 대신 Home이 프로젝트 창으로 열린다(타 IDE의 non-modal welcome screen). Home에서 연 프로젝트는 그 창을 이어받고, 마지막 프로젝트를 닫으면 그 자리에 Home이 돌아온다. Phantom Workspaces를 끄거나 지우면 예전 환영 창이 돌아온다. (#147)
- 같은 git 저장소의 기본 체크아웃과 worktree 탭이 나란히 놓이고, 둘 이상 열려 있으면 브랜치 이름을 제목으로 쓴다. 기본 체크아웃에는 집 아이콘이 붙는다. (#132)
- 프로젝트 탭 설정을 끄면 IDE 전체의 AWT 계층 이벤트 리스너도 해제한다. 꺼 둔 동안 창의 컴포넌트가 바뀔 때마다 계층 이벤트가 만들어지지 않는다. (#115)

## 0.6.3 (2026-11-20)

- 플러그인 jar에 `LICENSE`, `NOTICE`와 서드파티 라이선스 고지를 넣었다. (#45)

# Support for Datadog 변경 이력

## 미배포

## 0.1.1 (2026-12-10)

- 새 플러그인. Settings | Tools | Datadog에서 사이트, API 키, 애플리케이션 키를 넣고 연결을 확인한다. Datadog 도구 창에서 대시보드를 제목으로 찾아 에디터 탭에 그려 보고(시계열, 값, 상위 목록, 노트, 그룹; 나머지는 Datadog에서 열기 링크), 로그와 APM 스팬을 기간을 정해 검색한다. (#350)
- Settings | Tools | Datadog에서 API 키와 애플리케이션 키 대신 개인 액세스 토큰으로 인증할 수 있다. 토큰 모드에서는 모든 요청에 `Authorization: Bearer` 헤더만 보내고, 연결 확인은 대시보드 하나를 불러와 검사한다. (#374)

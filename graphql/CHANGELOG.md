# Support for GraphQL 변경 이력

## 미배포

- 한국어 IDE에서 플러그인 화면 문구(도구 창, 액션, 알림, 검사 메시지)가 한국어로 나온다. (#296)

## 0.2.1 (2026-12-02)

- 한국어 IDE에서 플러그인 설명이 한국어로 나온다. (#225)
- 플러그인 아이콘(라이트·다크)이 생겼다. (#224)
## 0.2.0 (2026-11-29)

- 편집기 메뉴의 Run GraphQL Query로 선택한 텍스트나 파일 전체를 직접 입력한 엔드포인트에 보내고 응답을 편집기 탭에 연다. 이 동작을 실행할 때만 네트워크를 쓴다. (#207)

## 0.1.0 (2026-11-27)

- 첫 배포. `.graphql`, `.graphqls`, `.gql` 파일의 하이라이팅, 타입과 프래그먼트로 이동, 사용처 찾기, 이름 바꾸기를 지원한다. (#195)
- 스키마 필드와 Spring GraphQL 핸들러(`@QueryMapping`, `@MutationMapping`, `@SubscriptionMapping`, `@SchemaMapping`, `@BatchMapping`)를 거터 아이콘으로 오가고, 핸들러 없는 `Query`·`Mutation`·`Subscription` 필드를 경고한다. (#195)

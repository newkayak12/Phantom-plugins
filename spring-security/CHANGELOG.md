# Support for Spring Security 변경 이력

## 미배포

## 0.2.2 (2026-12-04)

- 한국어 IDE에서 플러그인 화면 문구(도구 창, 액션, 알림, 검사 메시지)가 한국어로 나온다. (#296)

## 0.2.1 (2026-12-02)

- 한국어 IDE에서 플러그인 설명이 한국어로 나온다. (#225)
- 플러그인 아이콘(라이트·다크)이 생겼다. (#224)
## 0.2.0 (2026-11-29)

- 컨트롤러 메서드 거터에 그 요청을 받는 필터 체인과 적용되는 `authorizeHttpRequests` 규칙을 보여 준다. (#213)
- Spring Security 도구 창이 프로젝트의 필터 체인을 Spring Security가 시도하는 순서대로 보여 준다. (#213)
- `@PreAuthorize`·`@PostAuthorize`·`@PreFilter`·`@PostFilter` 식에서 Spring Security에 없는 함수를 경고하고, `#이름`에서 메서드 매개변수로 이동한다. (#213)

## 0.1.1 (2026-11-28)

- 표시 이름을 바꿨다: Phantom for Spring Security → Support for Spring Security. 플러그인 id와 기능은 그대로다. (#202)

## 0.1.0 (2026-11-27)

- 첫 버전: `SecurityFilterChain` 빈 거터에 체인 순서, `securityMatcher`, `authorizeHttpRequests` 규칙을 보여 주고, `anyRequest()` 뒤의 `requestMatchers`와 모든 요청을 받는 체인 뒤에 놓인 체인을 오류로 알린다. (#192)

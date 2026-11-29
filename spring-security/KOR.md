# Support for Spring Security
`dev.phantom.spring.security` · [English](./README.md)

애플리케이션을 실행하지 않고 Java 소스에서 Spring Security 필터 체인을 읽습니다.

- **필터 체인 거터:** `SecurityFilterChain`을 반환하는 `@Bean` 메서드마다 자물쇠 아이콘이 붙습니다. 툴팁에는 프로젝트의 체인 가운데 몇 번째인지(`@Order` 순, 순서가 없는 체인은 마지막), `securityMatcher` 경로 또는 "모든 요청", `authorizeHttpRequests` 규칙이 순서대로 나옵니다. 예: `POST /admin/** → hasRole("ADMIN")`.
- **`anyRequest()` 뒤의 요청 매처:** `anyRequest()` 뒤에 쓴 `requestMatchers(...)`를 오류로 표시합니다. Spring Security는 시작할 때 이 설정을 거부합니다.
- **가려진 필터 체인:** `securityMatcher`가 없는 체인보다 뒤 순서인 체인을 오류로 표시합니다. 매처가 없는 체인은 모든 요청을 처리하므로 Spring Security가 시작할 때 뒤의 체인을 거부합니다. 순서 값이 같은 체인은 빈 등록 순서에 따라 달라지므로 알리지 않습니다.
- **엔드포인트 규칙:** Spring MVC 매핑 메서드(`@GetMapping`, `@RequestMapping` 등, 클래스의 `@RequestMapping` 접두사 포함)마다 자물쇠 아이콘이 붙고, 툴팁에 그 요청을 받는 필터 체인과 처음 맞는 `authorizeHttpRequests` 규칙이 나옵니다. 예: `GET /api/users/{id}: filter chain 'api' (1), rule /api/users/{id} → authenticated()`. 패턴은 `PathPattern` 규칙을 따르고, HTTP 메서드가 있는 규칙은 메서드가 없는 `@RequestMapping`에 적용하지 않습니다.
- **Spring Security 도구 창:** 프로젝트의 필터 체인을 Spring Security가 시도하는 순서대로 `@Order`, `securityMatcher`와 함께 보여 줍니다. 툴팁에 규칙이 나오고, 두 번 클릭하면 빈 메서드로 갑니다. Spring Security가 있는 프로젝트에서만 나타납니다.
- **메서드 보안 식:** `@PreAuthorize`, `@PostAuthorize`, `@PreFilter`, `@PostFilter`에서 Spring Security 식 루트에 없는 함수 호출(`hasRoles(...)` 등)을 경고하고, `#이름`에서 메서드 매개변수로 이동하며 이름을 바꾸면 함께 바뀝니다. 빈 호출(`@bean.check()`)은 검사하지 않습니다.

체인은 빈 메서드 안의 `securityMatcher(...)`와 `authorizeHttpRequests`에 넘긴 람다에서 읽습니다. 다른 메서드에서 만든 빌더와 Kotlin DSL은 아직 읽지 않습니다.

`requestMatchers` 경로와 `@PreAuthorize` 식 자동완성, 메서드에 없는 `#이름` 인수 검사는 [Support for Spring](../spring/KOR.md)에 있습니다.

프로젝트가 `spring-security-web`이나 `spring-boot-starter-security`를 쓰면 Phantom이 이 플러그인을 추천합니다. Spring Security가 없는 모듈에서는 아무 일도 하지 않습니다. 네트워크 요청과 시작 작업이 없습니다.

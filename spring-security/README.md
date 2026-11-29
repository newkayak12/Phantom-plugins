# Support for Spring Security
`dev.phantom.spring.security` · [한국어](./KOR.md)

Spring Security filter chains in Java, read from the source without running the application.

- **Filter chain gutter:** each `@Bean` method returning `SecurityFilterChain` gets a lock icon. Its tooltip shows the chain's place among the project's chains (by `@Order`, unordered chains last), its `securityMatcher` paths or "every request", and the `authorizeHttpRequests` rules in order, such as `POST /admin/** → hasRole("ADMIN")`.
- **Request matcher after `anyRequest()`:** an error on `requestMatchers(...)` written after `anyRequest()`. Spring Security rejects this at startup.
- **Shadowed filter chain:** an error on a chain ordered after a chain without `securityMatcher`. That chain handles every request, and Spring Security rejects the later ones at startup. Chains with the same order are not reported, because their order depends on bean registration.
- **Endpoint rules:** each Spring MVC mapping method (`@GetMapping`, `@RequestMapping` and the others, with the class's `@RequestMapping` prefix) gets a lock icon whose tooltip names the filter chain that takes its requests and the first `authorizeHttpRequests` rule that matches, such as `GET /api/users/{id}: filter chain 'api' (1), rule /api/users/{id} → authenticated()`. Patterns follow `PathPattern`; rules with an HTTP method are not applied to a `@RequestMapping` without one.
- **Spring Security tool window:** lists the project's filter chains in the order Spring Security tries them, with their `@Order` and `securityMatcher`. The tooltip shows the rules; double-click opens the bean method. The window appears only in projects with Spring Security.
- **Method security expressions:** in `@PreAuthorize`, `@PostAuthorize`, `@PreFilter` and `@PostFilter`, a warning on calls to functions Spring Security's expression root does not have (such as `hasRoles(...)`), and `#name` navigates to the method parameter and is renamed with it. Bean calls (`@bean.check()`) are not checked.

The chains are read from `securityMatcher(...)` and the lambda passed to `authorizeHttpRequests` inside the bean method. Builders assembled in other methods and the Kotlin DSL are not read yet.

Completion of paths in `requestMatchers` and of `@PreAuthorize` expressions, and the check for `#name` arguments the method does not have, are in [Support for Spring](../spring/README.md).

Phantom suggests this plugin when a project depends on `spring-security-web` or `spring-boot-starter-security`. In modules without Spring Security it does nothing. It makes no network requests and registers no startup work.

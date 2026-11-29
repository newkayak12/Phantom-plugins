# Support for Spring Cloud
`dev.phantom.spring.cloud` · [한국어](./KOR.md)

Spring Cloud support that works offline, in projects that use it.

- **Feign client ↔ controller:** a gutter icon on a `@FeignClient` interface method goes to the controller method of the
  same project that serves its request; one on the controller method goes back to the Feign client methods calling it.
  The request is the HTTP method (`@GetMapping`, `@PostMapping`, ..., `@RequestMapping(method = ...)`) and the path:
  the client's `path` attribute and the method mapping, against the controller's `@RequestMapping` and method mapping.
  Path variables match by position (`{id}` and `{userId:\d+}`), constants are evaluated, and mappings declared on
  an interface the controller implements count.
- **Gateway routes:** in `application*.yml`, the `predicates` and `filters` of `spring.cloud.gateway.routes` (and
  `spring.cloud.gateway.server.webflux.routes`) complete factory names, as shortcuts (`StripPrefix=1`) or `name:`
  entries, and an unknown name is an error: Gateway fails to start with it. Known names are the built-in factories and
  every `RoutePredicateFactory` and `GatewayFilterFactory` class of the project and its libraries, without the class
  suffix. The Web MVC gateway is not checked.

Feign navigation is Java only for now. The client's `name` and `url` are not compared, so two services with the same path in one project
 both match. `spring.cloud.*` configuration keys come from the metadata in the Spring Cloud jars, which
[Support for Spring Boot](../spring-boot/README.md) reads. No running service registry is contacted.

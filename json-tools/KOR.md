# Phantom JSON Tools

`dev.phantom.json-tools` · [English](./README.md)

Java·Kotlin 백엔드를 위한 JSON 도구. 오프라인으로 동작하고, 시작 시 아무것도 실행하지 않으며 어디로도 보내지 않는다.

## JSON에서 DTO 만들기

- 소스 패키지에서 **New | DTO from JSON**: 클래스 이름, Java record 또는 Kotlin data class, JSON 예시를 받아 그
  패키지에 새 파일을 만든다.
- `.java`·`.kt` 파일의 에디터 메뉴에서 **Paste JSON as Class**: 클립보드의 JSON으로 시작해 생성한 타입을 캐럿 위치에
  넣는다. Java는 정규화된 이름을 import로 줄이고, Kotlin 파일은 Phantom이 Kotlin 플러그인을 번들하지 않아 정규화된
  이름 그대로 둔다.

생성 규칙:

- 중첩 객체는 중첩 record(Java) 또는 같은 파일의 data class(Kotlin)가 되고, 배열은 `List`가 된다.
- 객체 배열은 합쳐서 본다: 일부 원소에 없거나 하나라도 `null`인 키는 nullable(`int` 대신 `Integer`, `Int?`)이 된다.
  항상 `null`인 값은 `Object` / `Any?`가 된다.
- 정수는 `int`, 범위를 넘으면 `long`, 소수나 지수가 있으면 `double`이 된다.
- camelCase 식별자가 아닌 키(`user_id`, `VIP`, `class`, `1st`)는 키에서 만든 필드 이름과 Jackson
  `@JsonProperty("key")`를 받는다.

## Jackson 검사

**Jackson property name conflicts**(Java)는 한 클래스 안에서 다음을 알린다.

- `@JsonProperty` 이름(값이 비면 필드 이름)이 같은 필드·record 컴포넌트 둘. Jackson은 실행 시
  "Conflicting property name definitions"로 거부한다.
- `@JsonIgnore`도 붙은 필드의 `@JsonProperty`. ignore가 이긴다.

다루지 않는 것: getter·setter, `@JsonAlias`, mix-in, Kotlin 클래스.

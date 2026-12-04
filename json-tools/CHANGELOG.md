# Phantom JSON Tools 변경 이력

## 미배포

## 0.1.2 (2026-12-04)

- 한국어 IDE에서 플러그인 화면 문구(도구 창, 액션, 알림, 검사 메시지)가 한국어로 나온다. (#296)

## 0.1.1 (2026-12-02)

- 한국어 IDE에서 플러그인 설명이 한국어로 나온다. (#225)
- 플러그인 아이콘(라이트·다크)이 생겼다. (#224)
## 0.1.0 (2026-12-01)

- **New | DTO from JSON**과 에디터의 **Paste JSON as Class**: JSON 예시로 Java record나 Kotlin data class를 만든다. 중첩 타입, `List`, `null`·누락 키의 nullable, camelCase가 아닌 키의 `@JsonProperty`를 처리한다. (#220)
- Jackson 검사: 한 클래스에서 `@JsonProperty` 이름이 겹치는 필드와 `@JsonIgnore`도 붙은 필드의 `@JsonProperty`를 알린다. (#220)

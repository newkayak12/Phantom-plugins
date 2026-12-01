# Phantom JSON Tools

`dev.phantom.json-tools` · [한국어](./KOR.md)

JSON helpers for Java and Kotlin backends. Works offline; nothing runs at startup and nothing is sent anywhere.

## DTO from JSON

- **New | DTO from JSON** on a source package asks for a class name, Java record or Kotlin data class, and a JSON sample,
  and writes a new file in that package.
- **Paste JSON as Class** in the editor menu of a `.java` or `.kt` file starts from JSON on the clipboard and inserts the
  types at the caret. Java shortens the qualified names to imports; Kotlin files keep them qualified because Phantom does
  not bundle the Kotlin plugin.

What the generator does:

- Nested objects become nested records (Java) or further data classes in the same file (Kotlin); arrays become `List`.
- An array of objects is merged: a key missing from some elements, or `null` in any, becomes nullable (`Integer` instead
  of `int`, `Int?`). A value that is only ever `null` becomes `Object` / `Any?`.
- Whole numbers become `int`, or `long` when they do not fit; numbers with a fraction or exponent become `double`.
- A key that is not a camelCase identifier (`user_id`, `VIP`, `class`, `1st`) gets a field name derived from it and
  Jackson's `@JsonProperty("key")`.

## Jackson inspection

**Jackson property name conflicts** (Java) reports, within one class:

- two fields or record components with the same `@JsonProperty` name (an empty value counts as the field name), which
  Jackson rejects at runtime with "Conflicting property name definitions";
- `@JsonProperty` on a field that `@JsonIgnore` also marks, where the ignore wins.

Not covered: getters and setters, `@JsonAlias`, mix-ins and Kotlin classes.

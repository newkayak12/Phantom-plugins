# Phantom String Helpers

`dev.phantom.string-helpers` · [한국어](./KOR.md)

Checks for strings that are code in disguise. Works offline; nothing runs at startup. The cron checks work only in Java
projects that have Spring scheduling or Quartz on the classpath.

## Cron expressions

String literals that Spring or Quartz parse as cron expressions are checked the way that library parses them:

- Spring: `@Scheduled(cron = ...)`, `CronExpression.parse(...)`, `new CronTrigger(...)`. Six fields (second minute
  hour day-of-month month day-of-week) or a macro (`@daily`, `@hourly` ...); day-of-week 0-7, 0 and 7 are Sunday.
- Quartz: `CronScheduleBuilder.cronSchedule(...)`, `new CronExpression(...)`,
  `CronTriggerFactoryBean.setCronExpression(...)`. Six fields and an optional year; day-of-week 1-7 from Sunday; `?`
  in exactly one of day-of-month and day-of-week.

An error (**Invalid cron expression** inspection) names the field and value: a wrong field count, a value out of range,
a range that ends before it starts (Spring), a step of zero, malformed `L`, `W` or `#`. Placeholders (`${...}`) and
the disabled marker `-` are skipped. With Phantom for Spring enabled, a wrong field count or unknown macro on
`@Scheduled` is left to its own check so it is not reported twice.

A clock icon in the gutter of a valid expression lists the next five runs when hovered, in the `zone` of
`@Scheduled` if given as a literal, otherwise the IDE's time zone. Runs are local times; a daylight-saving change is not
accounted for.

Java only; constants and concatenated strings are not followed.

## Regular expressions

Alt+Enter on the regex argument of `Pattern.compile`, `Pattern.matches`, `String.matches`, `replaceAll`,
`replaceFirst` or `split` offers **Test regular expression**. It opens a popup where you type sample text and see, as
you type, whether the whole text matches and up to 20 parts `find()` returns, or the syntax error and its index. The
expression runs with `java.util.regex` and no flags; a run that backtracks for more than 500 ms is stopped.

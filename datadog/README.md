# Support for Datadog

`dev.phantom.datadog` · [한국어](./KOR.md)

Dashboards, logs and APM spans of a Datadog organization in the Datadog tool window.

Datadog is a trademark of Datadog, Inc. This plugin is not affiliated with, sponsored or endorsed by Datadog: it calls
the public REST API of your own organization with your own keys.

- **Setup:** Settings | Tools | Datadog takes the site (datadoghq.com, us3, us5, datadoghq.eu, ap1 or ddog-gov.com),
  and either an API key with an application key or a personal access token (Authentication). Keys and token are kept in
  the IDE's password store, never in a settings file. Use an application key scoped to read-only access (reading
  dashboards, logs and APM is enough). An access token (Personal Settings | Access Tokens) is sent alone as
  `Authorization: Bearer` and needs the scopes `dashboards_read`, `timeseries_query`, `logs_read_data` and `apm_read`.
  Test Connection checks the API key (`/api/v1/validate`), or a token by listing one dashboard.
- **Time range:** one picker above the tabs (past 15 minutes, 1 hour, 4 hours, 1 day, 7 days), kept between runs.
- **Dashboards:** the organization's dashboards, loaded when the tab is first shown or on Refresh, filtered by title as
  you type. A double click or Enter opens the dashboard in an editor tab with its own time range and Refresh:
  timeseries are drawn as line charts, query values as numbers, toplists as bars, notes as text and groups as sections.
  Other widget types show a card that opens the dashboard on the Datadog site. Template variables take their default
  values (`*` when they have none). Widgets load four at a time; one that fails shows its error and the others still
  draw. The tab uses JCEF; without it the dashboard shows as text.
- **Logs:** a Datadog log query (`service:web status:error`) and Search list the newest 100 events: time, status,
  service, message. A double click shows the whole event.
- **APM:** a span query (`service:web env:prod`) lists the newest 100 spans: time, service, resource, duration, status.
  A double click shows the whole span and opens its trace in the browser.

## Network

The plugin calls only `https://api.<site>`, and only when you open the Dashboards tab, open a dashboard, press Refresh
or Search, or test the connection. Nothing runs at startup and nothing polls. Links (Open in Datadog, Open Trace) open
the Datadog site in your browser.

# Support for Atlassian

`dev.phantom.atlassian` · [한국어](./KOR.md)

Jira issues and Confluence pages of one Atlassian Cloud site, in the Atlassian tool window and, with Phantom AI
Integration, as tools for the agents.

Atlassian, Jira and Confluence are trademarks of Atlassian. This plugin is not affiliated with, sponsored or endorsed
by Atlassian: it calls the REST API of your own site with your own account.

- **Setup:** Settings | Tools | Atlassian takes the site (`acme` or `acme.atlassian.net`), your account e-mail and an
  API token (id.atlassian.com | Security | API tokens). The token is kept in the IDE's password store, never in a
  settings file. Test Connection asks the site who you are.
- **Jira tab:** a project dropdown (speed search) and a quick filter (assigned to me, open, updated in 14 days, all) write
  the JQL below them, which can still be typed. The issues found, and the selected one below with its description and
  status history; Transition... lists what the issue's workflow allows now and applies the one you pick. With several
  issues selected it lists the transitions open to all of them and moves each. Enter or a
  double click opens the issue in an editor tab as on the site: fields, a Details section with every other field that has a value (story points, sprint, parent, components...), the
  description as Jira renders it, the comments
  below it, the status history, with Transition..., Edit Description, Comment, Refresh and Open in Browser above. Edit Description and Comment
  turn the tab into a rich-text editor (toolbar for bold, headings, lists, quotes, code, links, tables; Save or Cancel);
  mentions, images and other parts it cannot edit show as chips and are saved back unchanged. The project, filter
  and JQL are kept between runs.
- **Confluence tab:** pick a space in the dropdown on top (it has speed search and is kept between runs); below it is
  that space's content tree as its sidebar shows it: pages, folders, whiteboards, databases. Enter or a double click
  opens a page rendered in an editor tab, and the other types in the browser. A page tab shows (Confluence's export view, so tables, panels and code blocks look as on the site; images are fetched
  with your account and inlined; links to other pages open them in a tab, other links in the browser). The browser in
  the tab starts only when the tab is first shown; without JCEF the page shows as text. Search by words or by CQL
  (`space = DEV AND title ~ "plan"`) replaces the tree with the hits, words within the chosen space; an empty search
  brings the tree back.
  New... (space key, optional parent page id, title; the new page opens in editing mode), Edit and Delete, which asks
  first and moves the page to the space's trash. Edit (in the panel or on top of the page tab) turns the tab into a
  rich-text editor with a formatting toolbar and an editable title; Save writes it back, unless the page changed on the
  site in the meantime. Macros, images and links to pages show as chips and are saved back unchanged; the content of
  panels, expands and layouts is edited in place.
- **Agents (with Phantom AI Integration, off by default):** "Let agents read Jira issues and Confluence pages" gives
  Claude Code and Codex `jira_search`, `jira_get_issue` (with status history and available transitions),
  `confluence_search` and `confluence_get_page`. "Let agents ask to change..." adds `jira_transition`,
  `confluence_create_page`, `confluence_update_page` and `confluence_delete_page`; each call shows a dialog naming the
  change and does nothing unless you confirm. Agents are not shown tools that are turned off.

## Read before using

- **What agents read goes to their AI provider.** Issue text, status history and page content returned by the tools
  enter the agent's conversation, which Claude Code sends to Anthropic and Codex to OpenAI.
- **Only your site is called, and only when you ask.** Requests go to `https://<site>.atlassian.net` and nowhere else;
  a site that is not an Atlassian Cloud host is refused before the token is used. Nothing is requested at startup or on
  a timer: the Jira list loads when its tab is first shown, on Enter and on Refresh, Confluence on Enter, and agents
  only through a tool call.
- **The API token has your permissions.** Whatever your account may see or change, the plugin and, once allowed, the
  agents may ask for. Changes by agents are always confirmed in the IDE.

Limits: Atlassian Cloud only (no Data Center or Server, no OAuth); one site; an issue list shows at most 50 issues, a
page search 25 pages; no comments, attachments, boards or issue creation.

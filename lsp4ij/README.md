# Phantom Language Server Client
`dev.phantom.lsp4ij` · [한국어](./KOR.md)

A client for language servers (LSP) and debug adapters (DAP): code completion, navigation, diagnostics, formatting,
hover and the rest from any language server, and debugging through any debug adapter. Language-specific plugins
(Swift, for one) build on it; servers can also be added by hand in Settings | Languages & Frameworks | Language Servers.

Based on [LSP4IJ](https://github.com/redhat-developer/lsp4ij) 0.31.0 by Red Hat, Inc., under the Eclipse Public
License 2.0 ([LICENSE](./LICENSE)), under Phantom's own id. `com.redhat.devtools.lsp4ij` stays as an alias, so plugins
written for LSP4IJ keep working. Changes from upstream are in this repository's Git history and marked `phantom-idea:`.

Not in this build: notebook cells (Phantom has no Notebook Files plugin).

Network: none on its own. A language server or debug adapter runs only when one is configured for the open files; a
server template's installer downloads its server only when the user installs it.

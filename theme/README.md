# Phantom Theme

`dev.phantom.theme` · [한국어](./KOR.md)

Phantom Dark and Phantom Light, the default look of Phantom: charcoal panels on a near-black frame with the app icon's amber for selections, tabs, the caret and focus, and a warmer editor palette. Both build on the platform's Islands themes. Colors only; nothing runs.

More themes, each with its own editor color scheme:

- Phantom Midnight: deep blue-black with cool cyan accents (dark).
- Phantom Dusk: warm dark with purple keywords and orange accents (dark).
- Phantom Paper: warm off-white with low-glare colors (light).
- Phantom High Contrast Dark: black with bright colors; code text meets at least 7:1 contrast (WCAG AAA) (dark).

`tools/generate-themes.py` does not produce these four; edit their files directly.

Phantom bundles this plugin. Until 0.1.0 Phantom built it from its own repository (`plugins/phantom-theme`).

Regenerate the theme files from the Islands themes of a Phantom checkout with `python3 -I theme/tools/generate-themes.py [<Phantom checkout>]` (default `../Phantom-IDEA`). The overrides are in `tools/generate-themes.py` and `tools/PhantomDarkScheme.overrides.xml`.

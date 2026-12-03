# Phantom Minimap

`dev.phantom.minimap` · [한국어](./KOR.md)

A scaled-down picture of the whole file beside each editor, one pixel per column and up to two per line, in the colors
of the editor's color scheme. A translucent band shows the visible area; click or drag on the minimap to scroll there.
Marks the editor's scrollbar shows (errors, warnings, search results and others) appear as ticks along its outer edge.

Folded regions and soft wraps are drawn as the editor shows them. The picture is drawn in the background, debounced,
and after an edit that keeps the line count only the changed lines are redrawn; an editor that is not showing does no
work until it shows again.

Settings | Editor | Phantom Minimap: turn it off, set its width, put it on the left, and hide it for files with more
lines than a limit (20,000 by default).

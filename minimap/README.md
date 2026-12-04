# Phantom Minimap

`dev.phantom.minimap` · [한국어](./KOR.md)

A scaled-down picture of the whole file beside each editor, one pixel per column and up to two per line, in the colors
of the editor's color scheme. A translucent band shows the visible area; click or drag on the minimap to scroll there.
Marks the editor's scrollbar shows (errors, warnings, search results and others) appear as ticks along its outer edge.

Folded regions and soft wraps are drawn as the editor shows them. The picture is drawn in the background, debounced,
and after an edit that keeps the line count only the changed lines are redrawn; an editor that is not showing does no
work until it shows again.

Settings | Editor | Phantom Minimap: turn it off, set its width, put it on the left, and hide it for files with more
lines than a limit (20,000 by default) or while the editor is narrower than a width. Further settings, applied to open
editors at once:

- Scale: pixels per line and per column (1 to 3 each); tall files still drop to fewer pixels per line.
- Style: Code draws each character in its color, Blocks draws each word as one bar.
- Visible area: the box color and opacity, and whether it shows always or only while the mouse is over the minimap.
- Marks: errors, warnings, search results, VCS changes (a bar at the inner edge, from the file's change tracker) and
  bookmarks, each on or off.
- Mouse: a click centers the clicked line, or scrolls in proportion to where the minimap was clicked; dragging can be
  turned off.
- Files: extensions the minimap is never shown for.

View | Active Editor | Toggle Minimap (also in the editor's context bar menu, and assignable in the keymap) turns the
minimap off or on for the file type of the current editor. The choice is remembered and listed under the settings'
hidden file types.

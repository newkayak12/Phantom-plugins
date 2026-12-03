# Phantom Bookmarks

`dev.phantom.bookmarks` · [한국어](./KOR.md)

Adds to the IDE's own bookmarks (**Bookmarks** tool window, F11) without replacing them. Bookmarks, lists and notes stay
where the IDE stores them; this plugin keeps no data of its own. Works offline; nothing runs at startup. The actions are
at the end of **Edit | Bookmarks** and have no shortcut by default; assign one under **Settings | Keymap**.

## Notes

A bookmark's note is its description in the Bookmarks tool window, so it moves with the bookmark when lines are edited
and is saved with the project. **Edit Bookmark Note...** (also in the gutter's context menu) adds or changes the note of
the line bookmark at the caret, bookmarking the line first if needed. Notes show in grey after the end of the line in
every open editor.

## Search

**Search Bookmarks...** opens a popup over the bookmarks of all lists. Typing filters by note, file and line, the text
of the bookmarked line and the list name, with the IDE's speed search matching (letters in order, word and camel-case
starts). Enter goes to the bookmark.

## Next and previous

**Next/Previous Bookmark in File** and **Next/Previous Bookmark in Project** go through the line bookmarks of all lists
ordered by file path and line, wrapping around at the end. The IDE's own Next/Previous Bookmark follow the order of one
list instead.

## Stale bookmarks

The IDE moves line bookmarks with edits and tries to find a line again after an external change. **Clean Up Stale
Bookmarks...** lists the bookmarks it could not keep: the file was deleted, the line no longer exists, or the IDE marked
the bookmark invalid. One confirmation removes them all.

## Export and import

**Export Bookmark List...** saves one list with its notes to a JSON file. Paths inside the project are written as
`$PROJECT_DIR$`, so the file can be imported into another checkout. **Import Bookmark List...** adds the bookmarks of
such a file to the list of the same name, creating it if needed; bookmarks already in the list are skipped.

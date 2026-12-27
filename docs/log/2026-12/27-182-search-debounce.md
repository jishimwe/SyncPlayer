**2026-12-27 — search waits for typing to pause, and reads `%` and `_` as text.** The library tabs now search
200ms after the last keystroke instead of on each one; opening a tab, clearing the box and changing the sort stay
instant. A query with `%`, `_` or `\` matches those characters only, for songs, albums and artists, Android Auto
included (#182, the search item; the rest of the issue is open). The new database tests run on CI's emulator only.

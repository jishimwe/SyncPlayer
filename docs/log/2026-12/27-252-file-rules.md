**2026-12-27 — The file rules look at what changed (#252).** A file that declares a table now counts as a
schema change only when a table, view, type converter, or the SQL or an enum beside it differs, so #228's diff is tier 1.
A change to a library, a build file or setting, the manifest or `di/` now waits for the emulator tests.
Any change to `model/Song.kt` is asked about: it decides what a rescan writes and re-links.

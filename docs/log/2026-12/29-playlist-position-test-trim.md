**2026-12-29 — A song added to a playlist goes last, and 37 idle unit tests are gone.** Found while asking whether the
suite had grown too large.

A new song took the playlist's visible song count as its position, so after a removal it could land in the middle. It
now goes one past the highest saved position. Songs already misplaced stay where they are until they are moved.
`PlaylistRepositoryImpl` had no unit tests, and now has eight.

The suite itself is sound: the unit tests caught 12 of 15 random bugs planted in the code. The 37 tests that went never
ran, could not fail usefully, repeated others, or tested `ConflictResolver.mergeHistoryEvent`, which nothing called. JUnit 4 is
no longer on the unit test classpath, so a test that would never run does not compile. Still to do: two player sheet
restore tests check a copy of the saver, and no test covers what a fling does to the sheet.

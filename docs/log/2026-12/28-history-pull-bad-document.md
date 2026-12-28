**2026-12-28 — One bad history document no longer fails the sync.** Found while reviewing the logging plan (#206).

Songs, playlists and aliases already skipped a document that would not deserialise. Listening history did not, so one
malformed entry failed every sync at that step. It now reads through the same `documentsOf` as the others. A skipped
entry is probably not fetched again once a later sync succeeds, and release builds do not yet log the skip.

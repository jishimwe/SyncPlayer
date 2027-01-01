**2027-01-01 — Room's schema is exported, and history and playlists have indices (#176).** Schema v21 adds
`listening_history(songId)` and `playlist_songs(playlistId, position)`. The migration changes no row.

`app/schemas/` now holds the schema of every version from 20 on, written by the Room Gradle plugin. Commit the new file
with each version bump: the build writes it, so no test notices that it was left out. `ExportedSchemaTest` does fail
when an older file is missing or a migration is not registered. `Migration20To21Test` is the first test that starts from
such a file. Older steps are only validated together, by opening a v10, v13 and v14 library.

On a desktop copy of the tablet's library, recently played songs go from 1.75 to 0.88 ms, and from 64 to 16 ms with
50,000 plays added. An index on `playedAt` gained nothing, so there is none.

Nothing is pruned: play counts are computed from the plays, and a deleted playlist's members may be their only copy.
`(songId, playedAt)` is not unique, because a play may be stored once per account and a re-link could then fail a scan.

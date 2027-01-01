**2027-01-01 — Room's schema is exported, and history and playlists have indices (#176).** Schema v21 adds
`listening_history(songId)` and `playlist_songs(playlistId, position)`. The migration changes no row.

`app/schemas/` now holds the schema of every version from 20 on, written by the Room Gradle plugin. Commit the new file
with each version bump. `Migration20To21Test` is the first test that starts from one. `ExportedSchemaTest` fails when a
version has no file or no registered migration.

On a desktop copy of the tablet's library, recently played songs go from 1.75 to 0.88 ms, and from 64 to 16 ms with
50,000 plays added. An index on `playedAt` gained nothing, so there is none.

Nothing is pruned: play counts are computed from the plays, and a deleted playlist's members may be their only copy.
`(songId, playedAt)` is not unique, because a play may be stored once per account and a re-link could then fail a scan.

---
type: reference
tags:
  - type/reference
---

# Firestore schema

Firestore has no schema of its own: this is what the app writes, taken from the code and checked
against live documents on 2026-12-15. Source of truth in code: `FirestoreModels.kt` (read side),
`SongSyncPayload.kt` and `SyncRepositoryImpl.kt` (write side). Security rules: `firestore.rules`.

Everything lives under `users/{uid}/`. All timestamps are epoch milliseconds (`int64`).
Fields the app has not written are **absent**, not zero; the reader defaults them to 0 or null.

## `users/{uid}/songs/{fingerprint}`

Document id is the song fingerprint (`SongFingerprint.compute(title, artist, album, duration)`, a
16-hex-char string). A document holds three independent groups, each on its own clock, and a
push writes **only the groups that are dirty** (#150), so a given document usually has just one
or two of them.

| Group | Fields | Clock |
|-------|--------|-------|
| metadata | `playCount` int, `rating` int, `lastPlayed` int64, `lastModified` int64 | `lastModified` |
| hidden | `hiddenAt` int64, `hiddenModifiedAt` int64 | `hiddenModifiedAt` |
| override | `overrideTitle`, `overrideArtist`, `overrideAlbumArtist`, `overrideAlbum` (string or null), `overrideModifiedAt` int64 | `overrideModifiedAt` |

Writes use `SetOptions.merge()`. A cleared override is four explicit nulls at the clear's clock.

Live sample: `{ lastModified, lastPlayed, playCount: 1, rating: 0 }`, which is the metadata group alone.

## `users/{uid}/playlists/{remoteId}`

Document id is an auto-generated id, kept on the device as `PlaylistEntity.remoteId`. Written
whole (`set` without merge).

| Field | Type | Notes |
|-------|------|-------|
| `name` | string | |
| `createdAt` | int64 | |
| `lastModified` | int64 | conflict clock |
| `deletedAt` | int64 | always written: 0 for live, a timestamp for a tombstone |
| `songs` | array of map | `{ fingerprint: string, position: int }` |

`position` is the index in the list. Playlists last written before `f3bd3f7` can still repeat a position
for a track that appears twice (SY-7).

## `users/{uid}/artistAliases/{sha1Hex(variant)}`

| Field | Type |
|-------|------|
| `variant` | string (also hashed into the id) |
| `canonical` | string |
| `lastModified` | int64 |
| `deletedAt` | int64 |

## `users/{uid}/history/{fingerprint}-{playedAt}`

One document per play. Fields: `fingerprint` string, `playedAt` int64. Since `4f5acdd` the id is
derived from the play, so a repeated push overwrites instead of adding. Documents written before
that fix have auto-generated ids, so the same play can exist under two ids in the cloud. The
pull applies them once locally, but the old duplicates are still stored.

`FirestoreHistoryEvent`'s KDoc still says `{autoId}`; that is stale.

## Reads

`pullAllSongMetadata` and `pullAllPlaylists` read the whole collection (audit SY-4). History is
filtered by `playedAt`.

## Changing and publishing the rules

Edit `firestore.rules` in the repository only, never in the Firebase console. Publishing replaces the live
rules completely, so a change made in the console is lost. Merging publishes nothing: you do, with one command.

1. Change `firestore.rules` on a branch, and add a file to `docs/gates/` that says the change is not published yet.
2. Push the branch and check that the rules tests pass. They are in `FirestoreRulesEmulatorTest`, part of
   `instrumented.yml`. That workflow starts with a PR only if the PR also touches a file the workflow covers,
   such as the test itself. `firestore.rules` is not one of them. If it did not start, start it by hand:

   ```powershell
   gh workflow run instrumented.yml --ref <branch>
   ```

3. Merge the PR.
4. Get the merged file. Use PowerShell in the main repository folder, not in a worktree, where
   `git switch main` fails:

   ```powershell
   git switch main
   git pull
   git diff origin/main -- firestore.rules firebase.json
   ```

   **Stop if a line reports an error, or if the last one prints anything**: the folder does not hold the merged
   rules, and publishing would send the wrong ones. PowerShell goes on after an error, so read all the output.
5. Only then publish. Only the maintainer runs this, never an agent. The command sends the file that is in the
   folder:

   ```powershell
   firebase.cmd deploy --only firestore:rules --project <project-id>
   ```

   Check the project id before you press Enter: the command changes whichever project you name.
6. Compare the console, **Databases & Storage > Firestore > Rules**, with `firestore.rules` on `main` **on
   GitHub**, not with the file in your folder. New requests can take up to a minute to follow the new rules, and
   listeners that are already open up to 10 minutes.
7. Delete the file in `docs/gates/`.

**Once per PC**: install the tool with `npm.cmd install -g firebase-tools` (it needs Node.js 22 or later), then
sign in with `firebase.cmd login`, using the Google account that owns the project. Keep the `.cmd`: without it,
Windows PowerShell 5.1 refuses both commands, because it blocks scripts by default.

**The project id** is in the Firebase console under **Settings > General**, and `firebase.cmd projects:list` shows it
too. Give it on the command line. Do not commit it, and do not add a `.firebaserc`.

Official guides: [publishing rules](https://firebase.google.com/docs/rules/manage-deploy),
[Firestore rules](https://firebase.google.com/docs/firestore/security/get-started) and
[the Firebase tool](https://firebase.google.com/docs/cli).

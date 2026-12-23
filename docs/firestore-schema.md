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

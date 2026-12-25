---
type: design
feature: sync
phase: 6
status: complete
tags:
  - type/design
  - status/complete
  - feature/sync
---

# Sync — Design

## Overview

Phase 6 adds cross-device metadata sync to SyncPlayer. Users sign in with Google via Firebase Auth and their play counts, ratings, last-played timestamps, playlists, and listening history are synced to Firestore. Songs themselves are not transferred — only metadata. Sync is triggered automatically on each app resume (if signed in) and manually from the Settings screen. Conflict resolution rules keep data consistent without user intervention.

---

## What was built

### Data layer
- `data/sync/AuthRepository.kt` — interface exposing `authState: StateFlow<AuthState>` and `signInWithToken`/`signOut` suspend functions.
- `data/sync/AuthRepositoryImpl.kt` — Firebase Auth implementation; wraps `FirebaseAuth.AuthStateListener` in a `StateFlow` scoped to the application lifecycle.
- `data/sync/SyncRepository.kt` — interface for all Firestore I/O: push/pull song metadata, playlists, and history events.
- `data/sync/SyncRepositoryImpl.kt` — Firestore implementation; uses set-with-merge for song metadata upserts and one history document per play, named `{fingerprint}-{playedAt}`, so a repeated push overwrites it.
- `data/sync/SyncOrchestrator.kt` — singleton that drives the full sync cycle; emits `SyncStatus` (Idle / Syncing / Success / Error) as a `StateFlow`; stores the last sync time in the `app_state` DataStore to enable incremental pushes.
- `data/sync/ConflictResolver.kt` — pure object with three functions covering song metadata merge, playlist last-write-wins, and history append-only union.
- `data/sync/SongFingerprint.kt` — pure object computing an 8-byte SHA-256 hex fingerprint from normalised `title|artist|album|durationBucket`.
- `data/sync/FirestoreModels.kt` — `FirestoreSongMetadata`, `FirestorePlaylist`, `FirestorePlaylistSong`, `FirestoreHistoryEvent`; all have no-arg constructors for Firestore deserialization.

### Database
- `data/local/SyncPlayerDatabase.kt` — bumped to version 5; added `MIGRATION_4_5` that adds `lastModified INTEGER NOT NULL DEFAULT 0` to `songs` and `playlists`, and `remoteId TEXT` to `playlists`. Switched from `fallbackToDestructiveMigration` to explicit migrations.
- `model/Song.kt` — added `lastModified: Long = 0`.
- `data/local/PlaylistEntity` — added `remoteId: String?` and `lastModified: Long = 0`.
- `data/local/SongDao.kt` — added `applySyncDelta` to update play count, rating, last-played, and last-modified without touching unrelated fields.
- `data/local/ListeningHistoryDao.kt` — added `getHistorySince(since: Long)` for incremental history push.
- `data/local/PlaylistDao.kt` — added `getAllPlaylistsList`, `getSongsForPlaylistList`, `replacePlaylistSongs`, `clearPlaylistSongs` for sync operations.

### DI
- `di/SyncModule.kt` — provides `FirebaseAuth`, `FirebaseFirestore` (with persistent cache enabled), `ApplicationScope` (`SupervisorJob + Dispatchers.IO`), and binds both repository interfaces to their implementations.
- `di/DatabaseModule.kt` — updated to supply `MIGRATION_4_5` and all new DAOs.

### UI
- `ui/settings/SettingsUiState.kt` — `data class` combining `AuthState`, `SyncStatus`, and nullable `lastSyncTime`.
- `ui/settings/SettingsEvent.kt` — sealed interface with `SignInWithToken`, `SignInError`, `SignOut`, `SyncNow`.
- `ui/settings/SettingsViewModel.kt` — combines `authRepository.authState` and `syncOrchestrator.syncStatus` into a single `StateFlow<SettingsUiState>` using `WhileSubscribed(5_000)`.
- `ui/settings/SettingsScreen.kt` — owns the `CredentialManager` / `GetGoogleIdOption` / `GoogleIdTokenCredential` flow; dispatches the resulting ID token (or error) to the ViewModel as an event.
- `ui/settings/SettingsScreenContent.kt` — stateless composable showing sign-in / sign-out button, account info, sync status card, last sync timestamp, and "Sync Now" button.
- `MainActivity.kt` — calls `SyncScheduler.syncNow(force = false)` from `onResume`.

### Tests
- `data/sync/SongFingerprintTest.kt` — 10 unit tests covering determinism, 16-char hex output, case and whitespace normalisation, 2-second duration bucketing, and uniqueness per field.
- `data/sync/ConflictResolverTest.kt` — 14 unit tests across three `@Nested` classes covering all resolution rules and edge cases.
- `data/sync/FakeAuthRepository.kt` — in-memory `AuthRepository` fake with observable call counts and a `MutableStateFlow` for auth state.
- `ui/settings/SettingsViewModelTest.kt` — 10 unit tests covering all `SettingsEvent` types and all `SyncStatus` transitions; uses `FakeAuthRepository` + mockk for `SyncOrchestrator`.

---

## Design decisions

- **Song fingerprint instead of file path** — file paths and MediaStore IDs differ across devices for the same physical track. SHA-256 of normalised `title|artist|album|durationBucket` is device-agnostic and computable offline.

- **Duration bucketed to 2-second windows** — minor encoding-length differences between rips of the same track (e.g. 3:22.1 vs 3:22.4) are absorbed by `(durationMs / 2000) * 2`. This avoids false mismatches at the cost of theoretically merging tracks that differ by less than 2 seconds; in practice such tracks also share title/artist/album and are the same song.

- **Conflict resolution rules chosen per field semantics**
  - `playCount`: max-wins — play count can only grow; taking the higher value from either side is always correct.
  - `rating`: last-write-wins by `lastModified` — a user actively sets a rating; the most recent intent should win.
  - `lastPlayed`: max-wins — the most recent play is ground truth regardless of which device recorded it.
  - Playlists: last-write-wins by `lastModified` — playlist shape is user-intent; the most recent edit wins. Remote wins on tie to trust the server clock.
  - Listening history: append-only union, deduplicated by `(fingerprint, playedAt)` — history is immutable log data; merging preserves all events without double-counting.

- **`SyncOrchestrator` is a concrete singleton, not an interface** — it was not extracted to an interface because only `SettingsViewModel` and `MainActivity` consume it. Tests mock it with mockk rather than a fake to avoid needing to subclass through an Android `Context` constructor.

- **Google Sign-In via Credential Manager, not `GoogleSignInClient`** — `GoogleSignInClient` is deprecated. Credential Manager (`androidx.credentials`) is the current recommendation for Min SDK 34 and integrates with passkeys in future.

- **Context-dependent sign-in code lives in the composable, not the ViewModel** — `CredentialManager`, `ActivityResultLauncher`, and `GetGoogleIdOption` all need Android `Context` or `Activity`. The composable does the work and passes only the resulting ID token (or error string) to the ViewModel as a sealed event. This keeps the ViewModel fully unit-testable.

- **Last sync time stored in the `app_state` DataStore** — two small values, the time and the flag of the one-time comparison below, need no Room table. They are written together, and only after a successful sync.

- **Firestore offline persistence** — enabled by default on Android via `FirebaseFirestore.getInstance()`. No explicit configuration needed; documents written while offline are queued and flushed automatically on reconnect.

- **Incremental push via the last sync time** — only rows changed since then are pushed, so write costs follow activity rather than library size.

- **The stored time is when the sync started, less 10 seconds (#233)** — a change made while a sync runs is missing from its push, so it must count as newer for the next one. The 10 seconds cover writers that read the clock before they commit. Some rows are looked at twice, which is harmless.

- **One full comparison per device (#233)** — changes missed before that fix are older than the stored time. The first successful sync after it therefore looks at every row, once. If it fails, the next sync does it again.

- **The push skips what the pull showed the cloud already holds (#233)** — a group of a song document (plays and rating, hidden, tag edits) or an artist merge with the same clock and values, and a playlist whose cloud copy is as new or newer. Sending those again could overwrite an edit another device has just made, or shorten a playlist to the songs this device has.

- **Files with the same tags stay out of the full comparison (#233)** — they share one song document, and a play moves the same clock as a rating, so an old zero cannot be told from a cleared rating. For them, only changes since the last sync are sent, taken from the last changed file, with the highest play count of all of them. A rating missed long ago on such a file is sent only when that file changes again.

- **Listening history pull without conflict resolver** — `SyncPullApplier` inserts remote history events directly via `listeningHistoryDao.insertListeningHistory`, skipping plays already stored. `ConflictResolver.mergeHistoryEvent` was built but is not called in the current push/pull path; it is available for a batch-reconcile use case in a future phase.

---

## Known gaps

- **Changes to a file that is missing during a sync** — a push reads only the files present, so an unsent play or rating of a missing file, for example on a removed card, is not sent when the file returns, until it changes again.
- **No per-song merge for playlists** — when remote wins, the full song list is replaced. Songs present locally but not on the remote snapshot (e.g. due to the song not existing on the remote device) are dropped from the playlist.

---

**Plan doc**: [[sync-plan]] · See also: [[fix-firestore-sync-plan]]

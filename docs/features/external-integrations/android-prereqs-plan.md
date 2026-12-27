---
type: plan
feature: external-integrations
status: planned
tags:
  - type/plan
  - status/planned
  - feature/external-integrations
---

# Android Sync Prerequisites — Plan

## Context

Parent plan: [[sync-providers-plan]]. Sibling plans: [[ytm-sync-plan]], [[musicbee-plugin-plan]].

> **YouTube Music changed on 2026-09-26.** It is no longer an extension that increments `playCount`. One Android device pulls it into a separate `ytmPlayCount` field ([[ytm-sync-plan]]), so it depends on **Tier 2 only**. Tier 3 must keep excluding YouTube-sourced history rows (`ytmPlayId IS NOT NULL`) from its play deltas.

The parent plan and both provider plans make assumptions about the Android side of the sync layer that aren't true in the current codebase. Before either external provider (YouTube Music, MusicBee plugin) can write compatible data into Firestore, Android's schema, settings UI, and push/pull behaviour need three concrete changes:

1. **Schema hygiene** — the `SongFingerprint` Kdoc misrepresents the algorithm (audit A3), `FirestorePlaylist.deletedAt` is inconsistently treated (audit H3), and no conformance fixture exists for cross-port ports to gate against (audit M1).
2. **`providers/` subcollection** — no per-provider connection-state document exists, and the Settings screen has no UI for showing one. Both provider plans depend on this as a visible surface.
3. **Multi-source-safe `playCount` pushes** — Android today writes the absolute `playCount` value via `set(merge)`. If either external provider writes concurrently, writes clobber each other. The current `ConflictResolver.resolveSongMetadata` uses `maxOf` on `playCount` which hides the problem for single-writer scenarios but breaks once observing sources multiply.

These are staged as three tiers. Tiers 1 and 2 are additive and low-risk; Tier 3 rewrites the push path and updates the conflict resolver. `playsAtLastSync` — parent plan audit H7 — is **not** in scope here; it's only needed for counter-syncing sources like MusicBee and is deferred to the MusicBee plan's prep work.

### Observing vs counter-syncing sources — conceptual framing

The parent plan audit A1 prescribes a "delta merge" where every source tracks `playsAtLastSync[fp]` and computes deltas. That framing over-generalises. There are two distinct source kinds:

| Kind                | Example                   | How it knows about plays                                                               |
|---------------------|---------------------------|----------------------------------------------------------------------------------------|
| **Observing**       | SyncPlayer                | Sees each play as it happens; has a durable queue of play events                       |
| **Counter-syncing** | MusicBee plugin           | Only sees a pre-existing counter value; can't retroactively enumerate historical plays |

Observing sources don't need `playsAtLastSync`. They can push `FieldValue.increment(1)` per observed play (or batch as `increment(N)` for N plays of the same song since last sync). Counter-syncing sources need `playsAtLastSync` because they can only reason about the delta between the counter's current value and its value at last sync.

This plan covers only the observing path. Android is an observing source; YouTube Music is neither kind (see the note above). MusicBee will be addressed in [[musicbee-plugin-plan]].

---

## Goals

- `users/{uid}/providers/{providerId}` subcollection exists, is written on every successful Android sync, and renders in the Android Settings screen.
- `playCount` mutations are safe under concurrent multi-source writes — Android's push uses `FieldValue.increment` instead of absolute values.
- Fingerprint conformance fixture is emitted from a Kotlin test task and lives in `shared/fingerprint-vectors.json`, ready for the C# (MusicBee) port to consume.
- `ConflictResolver` and `SyncOrchestrator` behaviours are documented and tested end-to-end with the new push semantics.

## Non-goals

- Implementing either external provider (YouTube Music, MusicBee plugin). Each has its own plan.
- Introducing the `playsAtLastSync` Room table. Deferred to MusicBee plan.
- Changing the `FirestoreSongMetadata` wire shape — only the write path changes. Field names and types stay identical.
- Firebase project changes, new OAuth client IDs, or new auth flows.
- UI work beyond a provider status card in Settings.

---

## Current State Audit

File references against `app/src/main/java/com/jpishimwe/syncplayer/`:

| Component                               | Path                                      | Issue                                                                                                               |
|-----------------------------------------|-------------------------------------------|---------------------------------------------------------------------------------------------------------------------|
| `SongFingerprint` Kdoc                  | `data/sync/SongFingerprint.kt:6-11`       | Says "±2 seconds"; actual is "same aligned 2-second bucket"                                                         |
| `FirestorePlaylist.deletedAt`           | `data/sync/FirestoreModels.kt:31`         | Nullable `Long?`; readers mix `== null \|\| == 0L` with `> 0`                                                       |
| Fingerprint conformance fixture         | —                                         | Does not exist                                                                                                      |
| `providers/` subcollection              | —                                         | No model, no repository method, no orchestrator write                                                               |
| `ProviderStatusCard` composable         | —                                         | Does not exist                                                                                                      |
| `ConflictResolver.resolveSongMetadata`  | `data/sync/ConflictResolver.kt:29`        | `maxOf` on `playCount` — masks multi-source races                                                                   |
| `SyncRepositoryImpl.pushSongMetadata`   | `data/sync/SyncRepositoryImpl.kt:19-41`   | Writes absolute `playCount` via `set(merge)`                                                                        |
| `SyncRepositoryImpl.pushHistoryEvents`  | `data/sync/SyncRepositoryImpl.kt:124-143` | Uses auto-ID doc IDs — re-push after partial failure creates duplicates (parent plan audit M3 on the MusicBee side) |
| `SyncOrchestrator.push`                 | `data/sync/SyncOrchestrator.kt:85-133`    | Pushes songs and history as separate steps with no per-song grouping                                                |
| `SyncOrchestrator.sync` lastSync timing | `data/sync/SyncOrchestrator.kt:74-77`     | `now` is captured after both push and pull → events arriving mid-sync can be stranded                               |

---

## Tier 1 — Schema + fingerprint hygiene

Three independent micro-changes. No behavioural change in production; unblocks cross-port work.

### 1a — Correct the `SongFingerprint` Kdoc

`data/sync/SongFingerprint.kt`, lines 5-11. Replace "±2 seconds" language with:

> Duration is bucketed into aligned 2-second windows: `(durationMs / 2000) * 2`. Two songs match only when both durations fall in the same aligned bucket. 181.9s and 180.0s match (bucket 180); 181.9s and 182.0s do not (buckets 180 and 182).

No code change.

### 1b — Normalise `FirestorePlaylist.deletedAt`

`FirestorePlaylist.deletedAt` stays `Long? = null` in the Kotlin model for deserialisation safety (Firestore docs written before this plan may have missing or null values; forcing non-null crashes on read). Instead:

- **Write invariant**: `SyncRepositoryImpl.pushPlaylist` always writes a non-null `Long` value (already true in practice — `PlaylistEntity.deletedAt` is non-nullable `Long` with default `0`).
- **Read normalisation**: introduce a single extension
  ```kotlin
  val FirestorePlaylist.isDeleted: Boolean get() = (deletedAt ?: 0L) > 0L
  ```
  and use it everywhere in `SyncOrchestrator.pull`. Replace the current inline `remote.deletedAt == null || remote.deletedAt == 0L` and `remote.deletedAt ?: 0` expressions.
- Document the invariant in `FirestoreModels.kt` on the `deletedAt` field.

External providers (YTM, MusicBee) that write to `playlists/{remoteId}` must also write non-null `deletedAt`. Document in the parent plan.

### 1c — Fingerprint conformance fixture

Add a Gradle task (`:app:exportFingerprintVectors`) that runs a single Kotlin test and emits `shared/fingerprint-vectors.json` at the repo root. Schema:

```json
[
  { "title": "Björk", "artist": "Björk", "album": "Debut", "durationMs": 180000, "fingerprint": "…" },
  { "title": "İstanbul", "artist": "a", "album": "b", "durationMs": 200000, "fingerprint": "…" },
  { "title": "Straße", "artist": "a", "album": "b", "durationMs": 200000, "fingerprint": "…" },
  { "title": " trim me ", "artist": "A", "album": "  ", "durationMs": 181999, "fingerprint": "…" },
  { "title": "x", "artist": "y", "album": "z", "durationMs": 1999, "fingerprint": "…" },
  { "title": "x", "artist": "y", "album": "z", "durationMs": 2000, "fingerprint": "…" }
]
```

Vectors must cover: Turkish dotted-I folding, German ß, whitespace-only album, leading/trailing-whitespace title, the bucket-0 boundary (1999 ms vs 2000 ms), and a common ASCII case.

The fixture is **authoritative** — ports (JS, C#) match the fixture, not each other's `toLower` behaviour. Document in parent plan.

CI wiring (GitHub Actions) can come later as part of the monorepo cross-port workflow. Tier 1 lands the fixture file and the Gradle task that produces it.

---

## Tier 2 — `providers/` subcollection + Settings UI

Pure addition. No migration, no existing behaviour changes.

### 2a — Firestore model

New file `data/sync/FirestoreModels.kt` entry:

```kotlin
data class FirestoreProviderStatus(
    val connectedAt: Long = 0,
    val lastSyncTime: Long = 0,
    val deviceName: String = "",
)
```

Provider IDs: `"android"`, `"ytm"`, `"musicbee"`. String constants, not an enum — external providers should be able to register new IDs without recompiling Android.

### 2b — Repository methods

Add to `SyncRepository`:

```kotlin
suspend fun writeProviderStatus(userId: String, providerId: String, status: FirestoreProviderStatus)
suspend fun pullAllProviders(userId: String): Map<String, FirestoreProviderStatus>
```

Implementation in `SyncRepositoryImpl` follows the pattern of `pushSongMetadata` / `pullAllSongMetadata`.

### 2c — `SyncOrchestrator` writes `providers/android`

In `SyncOrchestrator.sync`, after `pull(userId)` succeeds, before setting `SyncStatus.Success`:

```kotlin
val providerStatus = FirestoreProviderStatus(
    connectedAt = prefs.getLong(KEY_FIRST_CONNECTED_AT, syncStartTime)
        .also { prefs.edit().putLong(KEY_FIRST_CONNECTED_AT, it).apply() },
    lastSyncTime = syncStartTime,
    deviceName = Build.MODEL,  // e.g., "Pixel 8"
)
syncRepository.writeProviderStatus(userId, "android", providerStatus)
```

`connectedAt` latches on the first successful sync and is preserved across subsequent syncs (read-modify-write via SharedPreferences). `deviceName` helps disambiguate multi-device setups.

### 2d — `SettingsViewModel` exposes provider statuses

Add to `SettingsUiState`:

```kotlin
val providerStatuses: Map<String, FirestoreProviderStatus> = emptyMap(),
```

`SettingsViewModel` collects from a new repository flow (or pulls on-demand inside the existing sync flow — cheaper since it's the same Firestore round trip).

### 2e — `ProviderStatusCard` composable

New file `ui/settings/ProviderStatusCard.kt`. Signature:

```kotlin
@Composable
fun ProviderStatusCard(
    providerId: String,        // "android" | "ytm" | "musicbee"
    status: FirestoreProviderStatus?,  // null = not connected
    onAction: (ProviderAction) -> Unit,
)

sealed interface ProviderAction {
    data class Connect(val providerId: String) : ProviderAction
    data class Disconnect(val providerId: String) : ProviderAction
    data class SyncNow(val providerId: String) : ProviderAction
}
```

Per-provider display in `SettingsScreenContent`:
- **android**: status icon, "Last sync: 3 min ago", device name. No actions (this is the device you're holding).
- **ytm**: "Not connected" when status is null; otherwise connection state + last pull time. Action: Connect / Disconnect in the app, plus the Takeout import entry; both are wired in [[ytm-sync-plan]] Phase 1.
- **musicbee**: same status shape; no in-app Connect, link to the MusicBee plugin download / setup docs.

Layout: stack the three cards in a new "Connected sources" section below the existing sync status card in Settings.

### 2f — Tests

- **Unit**: `SyncOrchestratorTest` — new test: successful sync writes `providers/android` with `lastSyncTime = syncStartTime`. Fake repository records the write.
- **Unit**: `SettingsViewModelTest` — new test: provider statuses from repository flow propagate into `SettingsUiState`.
- **UI**: `SettingsScreenContentTest` — new tests: card renders connected/not-connected states; renders relative time correctly.

---

## Tier 3 — Atomic-increment push path

The largest of the three tiers. Three file rewrites, one conflict-rule change, no Room migration.

### 3a — New Firestore commit shape

Replace `SyncRepositoryImpl.pushSongMetadata` and `pushHistoryEvents` with a single `pushSongUpdate` that emits one batch per song:

```kotlin
interface SyncRepository {
    suspend fun pushSongUpdate(
        userId: String,
        fingerprint: String,
        playCountDelta: Int,           // 0 if rating-only or metadata-only change
        rating: Int,
        lastPlayed: Long,
        lastModified: Long,
        historyTimestamps: List<Long>, // playedAt values for this sync window
    )
    // pushSongMetadata and pushHistoryEvents removed
}
```

Implementation:

```kotlin
override suspend fun pushSongUpdate(
    userId: String,
    fingerprint: String,
    playCountDelta: Int,
    rating: Int,
    lastPlayed: Long,
    lastModified: Long,
    historyTimestamps: List<Long>,
) {
    val batch = db.batch()
    val songRef = db.collection("users").document(userId)
        .collection("songs").document(fingerprint)

    val updates = mutableMapOf<String, Any>(
        "rating" to rating,
        "lastPlayed" to lastPlayed,
        "lastModified" to lastModified,
    )
    if (playCountDelta > 0) {
        updates["playCount"] = FieldValue.increment(playCountDelta.toLong())
    }
    batch.set(songRef, updates, SetOptions.merge())

    for (playedAt in historyTimestamps) {
        val docId = deterministicHistoryId(fingerprint, playedAt)
        val historyRef = db.collection("users").document(userId)
            .collection("history").document(docId)
        batch.set(historyRef, FirestoreHistoryEvent(fingerprint, playedAt), SetOptions.merge())
    }
    batch.commit().await()
}

private fun deterministicHistoryId(fingerprint: String, playedAt: Long): String {
    val hash = MessageDigest.getInstance("SHA-256")
        .digest("$fingerprint|$playedAt".toByteArray(Charsets.UTF_8))
    return hash.take(12).joinToString("") { "%02x".format(it) }
}
```

**Deterministic history doc IDs** (12 bytes = 24 hex chars of SHA-256 over `fingerprint|playedAt`) mean that a retry after a partial-failure sees the same doc IDs and `set(merge)` is idempotent. The `FieldValue.increment` call is **not** idempotent — see Known Limitations below.

**Batch size cap**: Firestore limits a commit to 500 writes. A single song with > 499 unsynced plays is implausible. If `historyTimestamps.size > 400`, chunk: emit one song-update commit with all playCount/rating/metadata writes + the first 400 history docs, then additional commits with only history writes (400 per batch).

### 3b — `SyncOrchestrator.push` — group-by-fingerprint

Capture `syncStartTime` at the top of `sync()` and use it to bound the history query:

```kotlin
suspend fun sync() {
    val userId = authRepository.currentUserId ?: return
    val lastSync = lastSyncTime
    val syncStartTime = System.currentTimeMillis()
    _syncStatus.value = SyncStatus.Syncing

    try {
        push(userId, lastSync, syncStartTime)
        pull(userId)
        // NEW: write providers/android (Tier 2)
        writeProviderStatus(userId, syncStartTime)
        prefs.edit().putLong(KEY_LAST_SYNC_TIME, syncStartTime).apply()
        _syncStatus.value = SyncStatus.Success(syncedAt = syncStartTime)
    } catch (e: Exception) {
        _syncStatus.value = SyncStatus.Error(e.message ?: "Sync failed")
    }
}
```

`push` becomes:

```kotlin
private suspend fun push(userId: String, lastSync: Long, syncStartTime: Long) {
    val allSongs = songDao.getAllSongsList()
    val songByFp: Map<String, Song> = allSongs.associateBy { s ->
        SongFingerprint.compute(s.title, s.artist, s.album, s.duration)
    }
    val fpBySongId: Map<Long, String> = songByFp.entries.associate { (fp, s) -> s.id to fp }

    val newHistory = listeningHistoryDao.getHistorySince(lastSync)
        .filter { it.playedAt <= syncStartTime }
    val playsByFp: Map<String, List<Long>> = newHistory
        .mapNotNull { e -> fpBySongId[e.songId]?.let { fp -> fp to e.playedAt } }
        .groupBy({ it.first }, { it.second })

    val changedFps = allSongs
        .filter { it.lastModified > lastSync || (lastSync == 0L && it.lastModified == 0L) }
        .mapNotNull { fpBySongId[it.id] }
        .toSet()
    val fpsToPush = changedFps + playsByFp.keys

    for (fp in fpsToPush) {
        val song = songByFp[fp] ?: continue
        val plays = playsByFp[fp].orEmpty()
        syncRepository.pushSongUpdate(
            userId, fp,
            playCountDelta = plays.size,
            rating = song.rating,
            lastPlayed = song.lastPlayed,
            lastModified = song.lastModified,
            historyTimestamps = plays,
        )
    }

    // playlists — unchanged
    val allPlaylists = playlistDao.getAllPlaylistsList()
    val playlistsToSync = allPlaylists.filter {
        it.lastModified > lastSync || (lastSync == 0L && it.lastModified == 0L)
    }
    for (playlist in playlistsToSync) {
        val songs = playlistDao.getSongsForPlaylistList(playlist.id)
        val remoteId = syncRepository.pushPlaylist(userId, playlist, songs)
        if (playlist.remoteId == null) {
            playlistDao.updatePlaylist(playlist.copy(remoteId = remoteId))
        }
    }
}
```

Two invariants the `syncStartTime` bound buys us:

1. Events arriving mid-sync (`playedAt > syncStartTime`) defer cleanly to the next sync.
2. Events pushed this cycle (`playedAt ≤ syncStartTime`) are never re-fetched because next sync's `lastSync` is `syncStartTime`.

`SyncOrchestrator.push` and `SyncOrchestrator.pull` both consume `syncStartTime`; `pull` doesn't use it today but will once it's wired through.

### 3c — `ConflictResolver.resolveSongMetadata` — remote authoritative for playCount

```kotlin
fun resolveSongMetadata(local: Song, remote: FirestoreSongMetadata): SongMetadataDelta? {
    val resolvedPlayCount = remote.playCount   // was: maxOf(local.playCount, remote.playCount)
    val resolvedRating =
        if (local.lastModified < remote.lastModified) remote.rating else local.rating
    val resolvedLastPlayed = maxOf(local.lastPlayed, remote.lastPlayed)
    val resolvedLastModified = maxOf(local.lastModified, remote.lastModified)

    val unchanged = resolvedPlayCount == local.playCount &&
        resolvedRating == local.rating &&
        resolvedLastPlayed == local.lastPlayed
    return if (unchanged) null else SongMetadataDelta(
        resolvedPlayCount, resolvedRating, resolvedLastPlayed, resolvedLastModified,
    )
}
```

Safe because (a) our own push runs before pull in the same `sync()`, so remote ≥ local for our contribution, and (b) any other source's pushes have already run through their own atomic increments, so remote is the sum of every source's contributions.

Rating, `lastPlayed`, and `lastModified` rules are unchanged.

### 3d — Dead code removal

- `SyncRepository.pushSongMetadata` — remove from interface and impl.
- `SyncRepository.pushHistoryEvents` — remove from interface and impl. History is written as part of `pushSongUpdate`.
- `FakeSyncRepository` in `app/src/test/` — match the new interface; add a `lastPushedSongUpdates: List<PushedSongUpdate>` capture for tests.

---

## Tasks

### T1 — Tier 1 micro-changes

- T1a — `SongFingerprint.kt`: rewrite Kdoc.
- T1b — `FirestoreModels.kt`: add `isDeleted` extension; update all read sites in `SyncOrchestrator.pull`.
- T1c — new Gradle task `:app:exportFingerprintVectors` + JUnit test that emits `shared/fingerprint-vectors.json` with ≥10 vectors including the four edge cases above.

### T2 — `providers/` subcollection (data layer)

- T2a — `FirestoreProviderStatus` data class in `FirestoreModels.kt`.
- T2b — `SyncRepository.writeProviderStatus` + `pullAllProviders` — interface + impl.
- T2c — `SyncOrchestrator.sync` writes `providers/android` after successful pull; latches `connectedAt` in SharedPreferences.
- T2d — `SyncRepository` unit tests against a mock Firestore.
- T2e — `SyncOrchestratorTest` update: verify `writeProviderStatus` called on success, not called on failure.

### T3 — Settings UI provider rows

- T3a — `SettingsUiState.providerStatuses` field.
- T3b — `SettingsViewModel` collects provider statuses.
- T3c — `ProviderStatusCard` composable with connect / disconnect / sync-now actions (ytm and musicbee actions are `Connect`/`Disconnect` stubs wired to no-op in this tier; real wiring lives in each provider plan).
- T3d — `SettingsScreenContent` renders three cards in a "Connected sources" section.
- T3e — `SettingsScreenContentTest` covers all card states.

### T4 — Atomic-increment push path

- T4a — `SyncRepository.pushSongUpdate` — interface.
- T4b — `SyncRepositoryImpl.pushSongUpdate` — batch commit with `FieldValue.increment` + deterministic history doc IDs.
- T4c — `SyncOrchestrator.push` rewritten to group history by fingerprint and call `pushSongUpdate`.
- T4d — `syncStartTime` threaded through `sync()` → `push()`; saved as new `lastSyncTime` on success.
- T4e — `ConflictResolver.resolveSongMetadata` — remove `maxOf` on playCount.
- T4f — Remove dead methods (`pushSongMetadata`, `pushHistoryEvents`) from interface + impl + `FakeSyncRepository`.

### T5 — Test rewrites

- T5a — `ConflictResolverTest` — remove "max-wins playCount" cases; add "remote authoritative" cases.
- T5b — `SyncOrchestratorTest` — rewrite push-detection tests to assert `pushSongUpdate` calls with correct `playCountDelta` and `historyTimestamps`. Add:
  - "rating-only change pushes with `playCountDelta = 0`"
  - "new plays for song with no metadata change still pushes"
  - "mid-sync history event defers to next sync"
  - "first sync with no Firestore doc writes `increment(historyCount)`"
- T5c — `FakeSyncRepository` gains `pushedSongUpdates: List<PushedSongUpdate>` capture.

### T6 — Plan doc updates

- T6a — `sync-providers-plan.md`: resolve open questions 1 (clamp negative deltas — MusicBee only), 2 (storage shape — Android uses `history` table; MusicBee uses its own). Close audits A1, A3, H1, H3, H7 as "resolved for observing sources; counter-syncing deferred." Add "observing vs counter-syncing" framing.
- ~~T6b — update the YTM extension plan~~ — dropped: [[ytm-sync-plan]] does not increment `playCount`.
- T6c — Add this plan's exit criteria to the parent plan's "Phase 8 prerequisites" checklist.

---

## Testing

### Tier 1

- **Unit**: `SongFingerprintTest` — existing tests continue to pass (no behaviour change).
- **Unit**: new `SongFingerprintFixtureTest` that reads `shared/fingerprint-vectors.json` and asserts every vector matches. Runs in `./gradlew test`.
- **Unit**: `SyncOrchestratorTest` — existing playlist-deletion tests continue to pass against the `isDeleted` helper.

### Tier 2

- **Unit**: `SyncRepositoryTest` — `writeProviderStatus` writes expected path and payload; `pullAllProviders` deserialises correctly.
- **Unit**: `SyncOrchestratorTest` — provider status written on success; not written on failure; `connectedAt` latches across syncs.
- **Unit**: `SettingsViewModelTest` — provider statuses propagate into `SettingsUiState`.
- **UI**: `SettingsScreenContentTest` — card renders in each state (connected, disconnected, recent sync, stale sync).

### Tier 3

- **Unit**: `ConflictResolverTest` — rewrite `playCount` cases; add cases covering rating LWW tie-breaking unchanged.
- **Unit**: `SyncRepositoryTest` — `pushSongUpdate` with `playCountDelta = 0` omits the `playCount` field from the write; with `playCountDelta > 0` includes the `FieldValue.increment`; history doc IDs are deterministic (same input → same ID).
- **Unit**: `SyncOrchestratorTest` — the four new cases in T5b.
- **Integration** (optional, deferred): Firestore emulator test that `pushSongUpdate` from two simulated sources concurrently yields the correct summed `playCount`. Nice-to-have; not a release gate.

---

## Sequencing

Land as three independent PRs, in order:

1. **Tier 1** — one PR. Documentation + fixture + helper extension. Review cost: 20 minutes.
2. **Tier 2** — one PR. Additive data model + repository method + Settings UI. Review cost: half a day.
3. **Tier 3** — one PR. Rewrites the push path + conflict resolver + test suite. Review cost: one day. Largest risk; land after a real manual sync test against a live Firebase project.

Between each PR, run a manual sync on two paired Android devices to ensure no regression in existing Android↔Android sync.

---

## Known Limitations (documented, accepted)

1. **Partial-failure `playCount` inflation.** If a Firestore commit succeeds server-side but the client loses the response (network drop at the exact moment), the retry on the next sync will re-send the same atomic increment and inflate `playCount` by the retried delta. Probability is low (the window is milliseconds); reconciliation cost is high (requires a full history-count audit). Accepted.
2. **First-sync pre-history plays undercount.** Users who had the app installed before Phase 5 (metadata tracking) may have local `playCount` values derived from a now-lost source. On first sync under the new model, we push `increment(count of history events since lastSync == 0)`, which matches local `playCount` if and only if every play counted is also in `listening_history`. In practice this holds for all post-Phase-5 plays; any earlier plays silently undercount. Not worth a migration.
3. **`lastPlayed` is LWW-in-Firestore + max-wins-on-pull.** Briefly between two concurrent syncs, Firestore's `lastPlayed` may reflect the wrong value; the next pull's `maxOf` restores correctness on both devices. No data loss; brief server-side staleness only.
4. **History events during sync defer to next sync.** Resolved via `syncStartTime` bound, but users may observe one-cycle-delayed history on a device that triggered sync immediately after a play.

---

## Open Questions

1. **Android-as-provider in Settings UI** — should the `providers/android` card be visible on the same device that wrote it? Showing "Last sync: just now" next to a button you can't press is arguably noise. Options: (a) render it with a muted "this device" label, (b) hide it on the writing device and show only remote Android devices, (c) show all Android devices in a sub-list. Lean toward (a).

2. **`deviceName` source** — `Build.MODEL` gives "Pixel 8", but two Pixel 8s will collide. Options: (a) accept collision; (b) generate a random suffix once and store in SharedPreferences; (c) let the user set a custom label in Settings. Lean toward (a) for now and (c) later if users request.

3. **Should `ProviderStatusCard` surface the YTM/MusicBee "unresolved fingerprints" metric?** The provider plans both track this extension-locally. Propagating it requires a schema extension on `FirestoreProviderStatus`. Defer to each provider's plan; not a Tier 2 concern.

4. **Firestore emulator for integration tests** — Tier 3's concurrent-increment test is most valuable with a real emulator. CI doesn't run Docker today. Add a manual `./gradlew :app:firebaseEmulatorTest` target for local runs; punt CI wiring.

---

## References

- Parent plan: [[sync-providers-plan]]
- Sibling plans: [[ytm-sync-plan]], [[musicbee-plugin-plan]]
- Source under audit: `app/src/main/java/com/jpishimwe/syncplayer/data/sync/`
  - `SongFingerprint.kt` (1a)
  - `FirestoreModels.kt` (1b, 2a)
  - `ConflictResolver.kt` (3c)
  - `SyncOrchestrator.kt` (3b)
  - `SyncRepository.kt` / `SyncRepositoryImpl.kt` (2b, 3a)
- Firestore REST `fieldTransforms.increment`: https://firebase.google.com/docs/firestore/reference/rest/v1/projects.databases.documents/commit
- Firestore SDK `FieldValue.increment`: https://firebase.google.com/docs/reference/kotlin/com/google/firebase/firestore/FieldValue#increment(long)
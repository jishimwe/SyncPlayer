---
type: plan
feature: external-integrations
status: planned
tags:
  - type/plan
  - status/planned
  - feature/external-integrations
---

# External Integrations — Sync Providers Plan

## Context

Phases 1–7 built a fully functional local music player that syncs metadata across Android devices via Firestore. Phase 8 extends that same backbone to external music players so play counts, ratings, and playlists stay consistent regardless of which app you listen on.

The key insight: Firestore is already the transport layer. Each external provider is just a **bridge** that reads/writes the same Firestore schema from its own platform.

First two providers: **MusicBee** (Windows desktop, native .NET plugin API) and **YouTube Music** (web, browser extension).

> **Android-side prerequisites** are tracked separately in [[android-prereqs-plan]]. That doc owns the `SongFingerprint` Kdoc fix, `deletedAt` normalisation, the `providers/{id}` sub-collection write, and the atomic-increment push-path rewrite. Audits **A1, A3, H3, H7** below are resolved there for observing sources; the counter-syncing half of H7 stays open for MusicBee.

---

## Observing vs counter-syncing sources

External providers fall into two kinds, and conflating them is the original sin of the "delta merge with `playsAtLastSync`" framing. Pull them apart:

- **Observing sources** see each play as it happens. SyncPlayer (Android) and the YTM extension both get a discrete event per play (playback completion, `<video>` end, `log_event` interception). They push **`FieldValue.increment(N)`** where `N = plays since last sync` — no `playsAtLastSync` table needed, because the local play-history queue is the source of truth.
- **Counter-syncing sources** only see pre-existing totals. MusicBee exposes `PlayCount` on each track and fires `PlayCountChanged`, but there's no per-event stream you can replay. To convert that into a delta you **must** remember `playsAtLastSync[fp]` locally, and push `increment(currentPlays − playsAtLastSync[fp])`.

Both paths commit via `FieldValue.increment` on Firestore, so the schema and conflict rules are identical. The divergence is entirely in what each source persists locally to compute the delta.

---

## Architecture

```mermaid
flowchart LR
    subgraph Android
        SP[SyncPlayer]
    end

    subgraph Windows
        MB[MusicBee Plugin
        .NET DLL]
    end

    subgraph Browser
        YTM[YTM Extension
        Manifest V3]
    end

    subgraph Firestore
        direction TB
        S["users/{uid}/songs/{fp}"]
        P["users/{uid}/playlists/{id}"]
        H["users/{uid}/history/{id}"]
        PR["users/{uid}/providers/{id}"]
    end

    SP <-->|push + pull| Firestore
    MB <-->|push + pull| Firestore
    YTM -->|pull only — phase 1| Firestore
```

---

## Scope

**Included:**
- Sync play counts, ratings, and playlists — same fields SyncPlayer already tracks
- MusicBee: bidirectional sync via a native .NET plugin
- YouTube Music: read-only pull (liked songs → favorites, YTM playlists → playlists)
- Delta-based play count merging to avoid losing plays across sources
- LWW (last-write-wins) for scalar metadata: playlist name, rating
- Provider status document in Firestore so the Android Settings screen can show last-sync-time per source

**Excluded (for now):**
- MusicBee-specific metadata (mood, BPM, custom tags) — schema stays minimal; door stays open
- YTM bidirectional push — deferred until read-only pull is stable
- Other players (Spotify, foobar2000, Last.fm) — same interface, future providers

---

## Existing Sync — Reference

Understanding the current Android↔Android sync is essential. External providers must be compatible with the same schema and conflict rules.

### Firestore schema (current)

```
users/{userId}/
  songs/{fingerprint}        # song metadata overlay
  playlists/{remoteId}       # playlist with embedded song list
  history/{autoId}           # append-only play events
```

**`songs/{fingerprint}`**

| Field          | Type | Notes                                              |
|----------------|------|----------------------------------------------------|
| `playCount`    | Int  | running total plays                                |
| `rating`       | Int  | 0–5 (NONE / POOR / FAIR / GOOD / GREAT / EXCELLENT) |
| `lastPlayed`   | Long | ms since epoch                                     |
| `lastModified` | Long | ms since epoch — drives LWW                        |

**`playlists/{remoteId}`**

| Field          | Type   | Notes                         |
|----------------|--------|-------------------------------|
| `name`         | String |                               |
| `createdAt`    | Long   | ms since epoch                |
| `lastModified` | Long   | ms since epoch — drives LWW   |
| `deletedAt`    | Long   | 0 = active, >0 = soft-deleted |
| `songs`        | List   | `[{fingerprint, position}]`   |

**`history/{autoId}`**

| Field         | Type   | Notes          |
|---------------|--------|----------------|
| `fingerprint` | String |                |
| `playedAt`    | Long   | ms since epoch |

### Song fingerprint

```
SHA-256( title|artist|album|durationBucket )  →  first 8 bytes  →  16-char hex
```

Duration is bucketed in 2-second intervals (`durationMs / 2000 * 2`) to absorb minor encoding differences between rips of the same track. **All three sources must implement this exact algorithm** — a mismatch means songs won't match across providers.

### Current sync cycle

```mermaid
sequenceDiagram
    participant App as SyncPlayer (Android)
    participant FS as Firestore

    App->>App: filter songs where lastModified > lastSyncTime
    App->>FS: push song metadata (merge)
    App->>FS: push modified playlists
    App->>FS: push history events since lastSyncTime

    App->>FS: pull all song metadata
    FS-->>App: Map<fingerprint, SongMetadata>
    App->>App: ConflictResolver.resolveSongMetadata()
    App->>App: apply delta to Room

    App->>FS: pull all playlists
    FS-->>App: Map<remoteId, Playlist>
    App->>App: LWW merge — create/update local playlists

    App->>FS: pull history where playedAt >= lastSyncTime
    FS-->>App: List<HistoryEvent>
    App->>App: append to local history (deduplicate)

    App->>App: save lastSyncTime = now()
```

- `lastSyncTime` is stored per-device in SharedPreferences
- Push filter: `lastModified > lastSyncTime` for songs and playlists; `playedAt > lastSyncTime` for history
- External providers need their own `lastSyncTime` stored locally (plugin config file / extension storage), same concept

### Current conflict rules

| Field          | Current rule                                     | Change for multi-source                                                                                     |
|----------------|--------------------------------------------------|-------------------------------------------------------------------------------------------------------------|
| `playCount`    | max-wins                                         | **→ atomic increment, remote-authoritative on pull** (see below)                                            |
| `rating`       | LWW by `lastModified`                            | no change                                                                                                   |
| `lastPlayed`   | max-wins                                         | no change                                                                                                   |
| `lastModified` | max of both                                      | no change                                                                                                   |
| playlist body  | LWW by `lastModified`                            | no change                                                                                                   |
| history        | append-only union, dedup by `(songId, playedAt)` | no change; history docs now use deterministic IDs (`SHA-256(fp\|playedAt)` → 12 hex) for idempotent retries |

---

## Conflict Resolution

### Play counts — atomic increment

Max-wins silently drops plays when two sources sync out of order. With multiple independent writers, play counts must be **additive and race-free**. The fix is Firestore's server-side `FieldValue.increment` — no read-before-write, no lost updates when two providers commit concurrently.

**Observing sources (Android, YTM):** the local play-history queue is the delta. Every play emits a history event; on sync, group events by fingerprint since `lastSyncTime`, count per group, and push `increment(count)` for each. The deterministic history doc ID (`SHA-256(fp|playedAt)`) makes retries idempotent — if the increment commits but history-push fails, the next sync re-pushes the same events without duplicating `playCount`.

```mermaid
flowchart TD
    A([Sync starts]) --> B["Query local history\nwhere playedAt > lastSyncTime"]
    B --> C[Group by fingerprint → counts]
    C --> D["For each fp: commit batch\nsongs/{fp}: FieldValue.increment(count)\nhistory/{deterministicId}: set(merge)"]
    D --> E["On success:\nlastSyncTime = syncStartTime"]
    E --> F([Done])
```

**Counter-syncing sources (MusicBee):** no per-event stream exists. The plugin must persist `playsAtLastSync[fp]` locally and push `increment(currentPlays − playsAtLastSync[fp])` per sync window. See [[musicbee-plugin-plan]] for storage shape.

**Pull path — remote-authoritative.** `ConflictResolver.resolveSongMetadata` now takes `remote.playCount` directly instead of `maxOf(local, remote)`. Since `increment` is the only write path, remote is always the authoritative running total. Local is a cache.

> ~~Open: clamp `delta < 0`?~~ **Resolved for observing sources**: deltas are derived from history-event counts — always ≥ 0. Clamping remains an MusicBee-only concern (user manually reducing MusicBee's stored count).

### Scalar metadata — last-write-wins

Rating, favorite status, playlist name: whichever source has the most recent `lastModified` wins. Already the rule in `ConflictResolver` — no code change needed on Android.

**Rating mapping across sources:**

| SyncPlayer `Rating` | MusicBee stars | YTM       |
|---------------------|----------------|-----------|
| NONE (0)            | 0              | not liked |
| POOR (1)            | 1              | —         |
| FAIR (2)            | 2              | —         |
| GOOD (3)            | 3              | —         |
| GREAT (4)           | 4              | —         |
| EXCELLENT (5)       | 5              | liked ♥   |

YTM only has binary liked/not-liked. Map liked → EXCELLENT (5); not-liked → do **not** write NONE unless the YTM change is newer than the stored `lastModified` — avoids overwriting a 1–4 star rating with 0 just because YTM doesn't know about it.

### Playlists — songs list

Same LWW rule as today: last `lastModified` wins the full song list. External providers must respect `deletedAt > 0` on pull (skip deleted playlists) and set it on delete rather than hard-deleting.

---

## Firestore Schema Changes

The existing schema is kept as-is. One new sub-document to record provider connection state:

**`users/{uid}/providers/{providerId}`**

| Field          | Type | Notes                                   |
|----------------|------|-----------------------------------------|
| `connectedAt`  | Long | ms since epoch                          |
| `lastSyncTime` | Long | last successful sync from this provider |

Provider IDs: `"android"`, `"musicbee"`, `"ytm"`.

This lets the Android Settings screen show per-provider status without the provider needing a separate status collection. The Android app reads this document on pull; each external provider writes to it after a successful sync.

---

## Song Matching

All sources use the same fingerprint algorithm. Because the fingerprint is computed from user-editable metadata, mismatches are possible when tags differ across apps.

```mermaid
flowchart TD
    A([Song from external source]) --> B[Compute fingerprint\ntitle + artist + album + durationBucket]
    B --> C{Exact match\nin Firestore?}
    C -->|yes| D[Sync metadata]
    C -->|no| E[Skip — count as unresolved]
    E --> F[Surface unresolved count\nin Settings UI]
```

No fuzzy fallback for now — fuzzy matching adds complexity and false positives are worse than misses. Users fix tag mismatches themselves; the unresolved count in Settings gives them visibility.

---

## MusicBee Plugin

MusicBee loads `.NET 4.x` DLL plugins at startup with full library access via `MusicBeeApiInterface`.

```mermaid
sequenceDiagram
    participant MB as MusicBee
    participant P as Plugin (.NET DLL)
    participant FS as Firestore

    MB->>P: Plugin initialised
    P->>P: Load config (lastSyncTime, playsAtLastSync map)

    MB->>P: Event: TrackChanged / PlayCountChanged
    P->>P: Increment local counter (in-memory)

    Note over P: Sync trigger (manual or scheduled)

    P->>P: Compute delta per song (currentPlays − playsAtLastSync)
    P->>FS: Push song deltas (playCount, rating, lastModified)
    P->>FS: Push modified playlists
    P->>FS: Pull all song metadata
    FS-->>P: Map<fingerprint, SongMetadata>
    P->>P: Resolve conflicts (same rules as Android)
    P->>MB: Write resolved values via Library_SetFileTag
    P->>FS: Write providers/musicbee.lastSyncTime
    P->>P: Save config (lastSyncTime, playsAtLastSync)
```

**Key details:**
- Fingerprint algorithm: C# port — same SHA-256 + duration bucketing + lowercase normalisation
- Firestore access: Firebase REST API (no SDK dependency; just the DLL)
- Fields written back to MusicBee: `PlayCount` tag, `Rating` tag
- Auth: Google OAuth2 device flow (user opens a URL, authorises in browser; plugin stores refresh token in config file)

> **Open:** Device OAuth requires a registered OAuth client ID in the Firebase project. The client ID would be embedded in the open-source plugin. Is that acceptable?

---

## YouTube Music Extension

Browser extension (Chrome) that reads YTM state and syncs to Firestore.

```mermaid
sequenceDiagram
    participant YTM as YouTube Music (browser tab)
    participant CS as Content Script
    participant SW as Service Worker
    participant FS as Firestore

    YTM->>CS: Intercept /browse API response
    CS->>CS: Extract liked songs + playlists\n{title, artist, duration}
    CS->>SW: Send extracted data

    Note over SW: Periodic sync (every 30 min while open)

    SW->>SW: Compute fingerprint per song
    SW->>FS: Pull existing ratings (to check lastModified)
    FS-->>SW: Existing metadata
    SW->>SW: Apply LWW — only write if YTM change is newer
    SW->>FS: Push liked songs as Rating.EXCELLENT
    SW->>FS: Push YTM playlists
    SW->>FS: Write providers/ytm.lastSyncTime
```

**Phase 1 — read-only pull:**
- Intercept YTM's internal `browse` / `like` API responses via content script
- Liked songs: compute fingerprint → write `rating=5, lastModified=now` only if newer than stored value
- YTM playlists: create/update playlist documents in Firestore
- YTM has no play count → skip play count entirely for YTM (don't write 0)
- Background service worker syncs on a schedule (every 30 min while browser is open)

**Phase 2 — bidirectional (deferred):**
- Push SyncPlayer favorites back to YTM liked songs
- Push SyncPlayer playlists to YTM

**Tech:**
- Manifest V3 (Chrome first, Firefox later)
- Firebase REST API (avoids large bundle in the extension)
- Auth: `chrome.identity.getAuthToken` — reuses the Google account the user is signed into Chrome/YTM with

> **Open:** Verify that YTM API responses include duration for liked songs and playlist tracks — needed to compute the fingerprint.

---

## Settings UI

Add a **"Connected players"** section to the existing Settings screen, below the existing sync status card.

```mermaid
flowchart LR
    Settings --> A[Existing: Sign-in + Firestore sync status]
    Settings --> B[New: Connected Players]
    B --> C[MusicBee row]
    B --> D[YouTube Music row]
    C --> C1["Status · Last sync · Manual sync · Disconnect"]
    D --> D1["Status · Last sync · Connect / Disconnect"]
```

- Providers are disabled by default — user opts in
- On connect: triggers auth flow for that provider
- Sync status follows the same `SyncStatus` sealed class pattern as today (`Idle`, `Syncing`, `Success`, `Error`)
- Last sync time read from `users/{uid}/providers/{id}.lastSyncTime` in Firestore

---

## Tasks

> To be filled after brainstorm is complete.

### Layer 1 — Firestore schema extension (Android)
- Add `providers/{id}` sub-document write to `SyncOrchestrator` after each successful sync
- No migration needed — new subcollection

### Layer 2 — Atomic-increment push (Android)
- **Tracked in [[android-prereqs-plan]] Tier 3.** Rewrites `SyncRepository.pushSongUpdate` to use `FieldValue.increment(playCountDelta)` with deterministic history doc IDs. Changes `ConflictResolver.resolveSongMetadata` to remote-authoritative on `playCount`. No `playsAtLastSync` table on Android — `history` is the queue.

### Layer 3 — MusicBee plugin (`musicbee-plugin/`)
- C# project: fingerprint port, Firebase REST client, sync logic, MusicBee event hooks
- Config: JSON file alongside the DLL for `lastSyncTime`, `playsAtLastSync`, OAuth tokens
- Auth: Google OAuth2 device flow

### Layer 4 — YTM browser extension (`ytm-extension/`)
- Manifest V3: content script for API interception, service worker for scheduled sync
- Firebase REST auth + Firestore writes
- Phase 1: liked songs + playlists → Firestore

### Layer 5 — Settings UI (connected players)
- Provider list in Settings screen
- Per-provider status, last sync time (from Firestore `providers` doc), manual sync, disconnect

### Layer 6 — Tests
- Unit: `ConflictResolver.resolveSongMetadata` — remote-authoritative `playCount` (see [[android-prereqs-plan]] Tier 3)
- Unit: MusicBee-side delta computation — `currentPlays − playsAtLastSync`, negative clamping (MusicBee plan)
- Unit: rating mapping — MusicBee stars ↔ `Rating`, YTM liked ↔ EXCELLENT + LWW guard
- Unit: deterministic history ID — same `(fp, playedAt)` → same doc ID; cross-port conformance fixture

---

## Open Questions

1. ~~**Negative delta**~~ — **Resolved for observing sources** (deltas come from history counts, always ≥ 0). MusicBee-only: clamp to 0; a user manually reducing MusicBee's count should not remove plays from other sources.
2. ~~**`playsAtLastSync` storage on Android**~~ — **Resolved**: not needed on Android. See [[android-prereqs-plan]] Tier 3 — the existing `listening_history` table is the queue of plays-to-push. MusicBee still needs local storage; covered in [[musicbee-plugin-plan]].
3. **MusicBee OAuth client ID** — embedded in open-source plugin, acceptable?
4. ~~**YTM duration in API responses**~~ — **Resolved**: confirmed in [[ytm-extension-plan#Duration extraction]]. `lengthSeconds` (or `lengthText` parsed from `M:SS`) present on all relevant responses.
5. **Extension browsers** — Chrome-only first, then Firefox?
6. ~~**Repo structure**~~ — **Resolved**: monorepo. Layout: `app/` (existing), `musicbee-plugin/`, `ytm-extension/`, `shared/fingerprint-vectors.json`, per-path CI workflows. See [[ytm-extension-plan#Repo layout — monorepo]].

---

## Audit Notes (for brainstorm)

Findings from auditing this plan against the actual sync implementation (`SyncOrchestrator`, `ConflictResolver`, `SongFingerprint`, `SyncRepositoryImpl`). Resolve these before finalising the Tasks section.

### Critical — design correctness

**A1. Delta merge has a race condition — needs atomicity.** ✅ **Resolved by [[android-prereqs-plan]] Tier 3** for observing sources (Android, YTM). MusicBee port will follow the same atomic-increment pattern.
The proposed read→compute→write cycle (read `remoteTotal`, add delta, write) is not atomic. Two sources syncing simultaneously can lose each other's deltas:
```
Source A reads remoteTotal=5 → wants to write 8 (delta=3)
Source B reads remoteTotal=5 → wants to write 7 (delta=2)   (before A commits)
Whichever writes last wins; the other delta is lost.
```
**Fix:** use Firestore's `FieldValue.increment(delta)` — atomic server-side addition. Simplifies the flow (no read-before-write) and eliminates the race. Revise the "Play counts — delta merge" flowchart accordingly.

**A2. Auth model doesn't bridge Google OAuth → Firebase Auth.**
Plan says MusicBee uses Google OAuth2 device flow and YTM uses `chrome.identity.getAuthToken`. Both yield **Google** OAuth tokens, but Firestore security rules read `request.auth.uid` from a **Firebase** ID token. Missing step: exchange Google ID token → Firebase credential via `accounts:signInWithIdp` REST endpoint. Without this, writes will fail security rules scoped to `users/{uid}`.

**A3. Fingerprint "±2 seconds" description is wrong.** ✅ **Resolved by [[android-prereqs-plan]] Tier 1** — Kdoc fix plus `shared/fingerprint-vectors.json` conformance fixture gating every port.
`SongFingerprint.kt`:
```kotlin
val durationBucket = (durationMs / 2000L) * 2L
```
Actual behaviour: songs in the same 2-second **aligned** bucket match. 181.9s and 180.0s match (bucket 180); 181.9s and 182.0s **don't** (buckets 180 vs 182). The Kdoc says "±2 seconds" which is misleading; the plan inherits this. Fix description in the plan and the source Kdoc. Critical because the C# and JS ports must implement exactly the same algorithm — "within ±2s" would drift.

### High — blocks implementation

**H1. Delta merge pull path undefined.** ✅ **Resolved for observing sources by [[android-prereqs-plan]] Tier 3** — `ConflictResolver` takes `remote.playCount` directly. Local is a cache of the Firestore running total.
The flowchart covers push only. After pull, each source's `playsAtLastSync` must be updated to the new Firestore total, or the next delta is stale (possibly negative, possibly a double-count).

**H2. `providers` — sub-collection vs. sub-document inconsistency.**
Text says "sub-document"; the architecture diagram notation `users/{uid}/providers/{id}` is sub-collection syntax. Should be a **sub-collection** (one doc per provider → cleaner concurrency and rules).

**H3. Provider connection lifecycle undefined.** ✅ **Resolved by [[android-prereqs-plan]] Tier 2** — `FirestoreProviderStatus` is written on every successful sync; absence of the doc = never connected; disconnect leaves the doc in place with a `disconnectedAt` field (Android only displays status, never deletes).
What does "connected" mean? Is absence of the doc = disconnected? Who deletes it on disconnect? Does disconnect wipe history or retain it? Needed before Settings UI design can proceed.

**H4. MusicBee history push is missing from the plan.**
Current Android sync treats history as a first-class entity (`history/{autoId}`). MusicBee has a play history too. Decision needed: does the plugin push history events, or is history Android-only? If not pushed, aggregate history on Android is incomplete.

**H5. YTM playlist ID mapping undefined.**
YTM playlists have native IDs (e.g. `PLxyz...`). Firestore playlist docs have their own `remoteId`. Extension needs to persist `ytm_playlist_id → firestore_remote_id` in extension storage, or it creates a duplicate Firestore playlist on every sync.

**H6. Soft-delete detection for external sources.**
Android sets `deletedAt > 0` on delete. MusicBee/YTM don't have soft-delete — deletion = "playlist no longer listed". Plugin/extension must track which playlists existed at last sync (local diff), and on sync: present-then → absent-now → set `deletedAt = now()` in Firestore.

**H7. `playsAtLastSync` storage shape undefined for each source.** ✅ **Resolved for observing sources by [[android-prereqs-plan]] Tier 3** — Android and YTM do not need `playsAtLastSync` at all; the local play-history queue replaces it. **Open for MusicBee**: counter-syncing path still needs a durable `fp → playsAtLastSync` map; shape decision tracked in [[musicbee-plugin-plan]].

### Medium — consistency / completeness

**M1. Tie-breaking asymmetry already in codebase — not documented.**
- `resolveSongMetadata`: `if (local.lastModified < remote.lastModified) remote else local` → **local wins on tie**
- `remotePlaylistWins`: `remote >= local` → **remote wins on tie**

External providers must match this exactly. Document it as a compatibility constraint for plugin/extension authors.

**M2. First-sync special case missing.**
Current `push()` filter:
```kotlin
it.lastModified > lastSync || (lastSync == 0L && it.lastModified == 0L)
```
Plan simplifies to `lastModified > lastSyncTime`. External providers don't have the pre-migration concern (greenfield), but the doc should flag this as Android-only so ports don't copy a broken simplification.

**M3. History query operator off-by-one.**
Firestore pull uses `whereGreaterThanOrEqualTo` (inclusive); local DAO uses `> :since` (exclusive). Minor existing inconsistency. Document the Firestore side (`>=`) as the canonical rule for external providers.

**M4. Tasks section underspecified.**
Compared to `sync-plan.md` (file-level tasks with code), this plan has one-line bullets. Expand once open questions are resolved: concrete file paths, method signatures, layer boundaries.

**M5. No testing strategy for plugin/extension.**
"Tests" layer mentions Android-side only. Missing: C# fingerprint port unit tests, Firestore emulator for integration, extension testing approach (manual vs. Puppeteer). Scope decision needed.

### Low — polish

**L1.** No "Verification" section (manual test steps). `sync-plan.md` has one.
**L2.** No "Dependencies" section — Firebase libs, OAuth libs, build tools for MusicBee and YTM.
**L3.** Fingerprint collision edge case: two "Track 1" tracks at the same duration on two different albums both named "Untitled" will collide. Existing limitation; worth a note in the Known Limitations section (which doesn't exist yet).

### Priority order for brainstorm

1. ~~A1 (atomic increment)~~ — ✅ resolved in [[android-prereqs-plan]]
2. A2 (auth bridge) — affects every provider, must nail down early
3. ~~A3 (fingerprint description)~~ — ✅ resolved in [[android-prereqs-plan]]
4. ~~H1 + H7 (delta pull path + storage shape)~~ — ✅ resolved for observing sources; MusicBee storage remains open
5. H4 (MusicBee history) — scope question, affects plugin shape
6. ~~H3~~ resolved; H2, H5, H6 — schema/lifecycle details
7. M-level items — tighten during Tasks expansion

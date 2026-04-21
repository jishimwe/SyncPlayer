---
type: plan
feature: external-integrations
status: planned
tags:
  - type/plan
  - status/planned
  - feature/external-integrations
  - provider/ytm
---

# YouTube Music Browser Extension — Plan

## Context

Parent plan: [[sync-providers-plan]]. Android-side prerequisites: [[android-prereqs-plan]]. The parent plan establishes the multi-provider sync model — Firestore as the shared transport, a `providers/{id}` sub-collection for per-source state, atomic `FieldValue.increment` for play counts, LWW for scalars. This plan is the concrete design for the browser-extension provider: it pulls **liked songs** and **playlists** from YouTube Music (YTM), and **observes plays** in the YTM tab to push them as atomic increments into the same Firestore schema that SyncPlayer (Android) and the MusicBee plugin use.

YTM is an **observing source** (see [[sync-providers-plan#Observing vs counter-syncing sources]]): the extension sees each play as it happens via `log_event` interception, queues pending play events in `chrome.storage.local`, and commits them on the next sync as `FieldValue.increment(N)` per fingerprint — exactly the same model Android uses. No `playsAtLastSync` table is needed; the local queue is the delta.

Phase 1 scope is narrow but not read-only: **liked songs → rating, YTM playlists → playlists, observed YTM plays → playCount increments**. Pushing *library edits* (like/unlike, playlist mutation) back to YTM is the Phase 2 concern; that requires forging internal YTM request signatures and is explicitly deferred.

### Constraints that shape the design

- **No Firebase SDK in the bundle.** Chrome Web Store scrutinises bundle size, and the Firebase Web SDK adds ~400 KB of code we don't need. REST only.
- **MV3 service worker lifetime is bounded.** The SW is terminated after ~30 s of inactivity. Any long-lived timer is a bug waiting to happen — scheduling must use `chrome.alarms`.
- **YTM has no public "my library" API.** The public YouTube Data API v3 does not expose the user's liked-music feed or library playlists. We have to read YTM's internal `/youtubei/v1/...` responses, same way web clients do.
- **Auth is two-legged.** `chrome.identity.getAuthToken` yields a Google access token; Firestore security rules check a **Firebase** `request.auth.uid`. The extension must exchange Google → Firebase (audit item **A2**).
- **Fingerprint contract is load-bearing.** A JS port that disagrees with the Kotlin and C# implementations by one byte means nothing syncs. Porting `SongFingerprint.compute` is treated as a spec implementation, not a rewrite.

---

## Goals

- Populate `users/{uid}/songs/{fp}` with `rating = 5` (FAVORITE) for every YTM-liked song that matches by fingerprint — respecting LWW so a 1–4 star SyncPlayer rating is never overwritten.
- **Observe YTM plays** and push them as atomic `FieldValue.increment(N)` updates, with deterministic history doc IDs (`SHA-256(fp|playedAt)`) — same observing-source model as Android (see [[android-prereqs-plan]] Tier 3).
- Populate `users/{uid}/playlists/{remoteId}` for each YTM library playlist, with stable `ytm_playlist_id ↔ remoteId` mapping so repeated syncs update in place instead of creating duplicates (**H5**).
- Write `users/{uid}/providers/ytm` after each successful sync so the Android Settings screen can show "YouTube Music — last synced N minutes ago".
- Do all of the above without the user having to sign in a second time when they're already signed into YTM in the same Chrome profile.

## Non-goals (Phase 1)

- Writing favorites **back** to YTM (pushing SyncPlayer's FAVORITE rating back as a YTM like). Deferred to Phase 2.
- Writing playlist mutations back to YTM (creating / renaming / reordering YTM playlists from SyncPlayer). Deferred to Phase 2.
- Pulling pre-existing YTM "total plays" — YTM doesn't expose a per-track lifetime counter. We only count plays the extension observed.
- Firefox support. Explicitly deferred; Phase 1 targets Chrome/Edge (Chromium MV3). Firefox has MV3 parity gaps in `chrome.identity` and alarms that would double the QA surface.

---

## Architecture

```mermaid
flowchart LR
    subgraph Browser["Browser (Chrome / Edge)"]
        direction TB
        YTM["YouTube Music tab<br/>music.youtube.com"]
        CS["Content script<br/>fetch/XHR interceptor"]
        SW["Service worker<br/>sync + auth + Firestore"]
        POP["Popup UI<br/>status + manual sync"]
        OPT["Options page<br/>account + diagnostics"]
        STORE["chrome.storage.local<br/>state + tokens"]
    end

    subgraph Google["Google / Firebase"]
        OA["OAuth2 token endpoint"]
        IDP["identitytoolkit<br/>signInWithIdp"]
        FS[(Firestore)]
    end

    YTM -- "/youtubei/v1/browse" --> CS
    CS -- "chrome.runtime.sendMessage" --> SW
    POP -- "chrome.runtime.sendMessage" --> SW
    OPT -- "chrome.runtime.sendMessage" --> SW
    SW <--> STORE
    SW --> OA
    SW --> IDP
    SW <-->|REST| FS
```

**Component responsibilities**

| Component              | Responsibility                                                                                                                                                                                                                                                          |
|------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Content script         | Installed at `music.youtube.com/*`. Wraps `window.fetch` + `XMLHttpRequest` to observe `/youtubei/v1/browse`, `/like`, `/browse/edit_playlist`, and `/log_event` (play observations) responses. Forwards parsed extracts to the SW. Never writes to Firestore directly. |
| Service worker         | Owns auth, Firestore REST, fingerprinting, conflict resolution, scheduled sync (`chrome.alarms`), and state persistence.                                                                                                                                                |
| Popup                  | Small UI shown when the toolbar icon is clicked: connection status, last sync time, manual "Sync now" button.                                                                                                                                                           |
| Options page           | Full-page settings: sign in / sign out, sync interval, unresolved-fingerprint count, recent errors, export debug log.                                                                                                                                                   |
| `chrome.storage.local` | Stores: Firebase ID token + refresh token, `pendingPlays` queue (fp, playedAt per observed play — drained on sync), `ytmPlaylistIdMap`, `lastSyncTime`, `lastKnownYtmPlaylistIds` (for **H6**). No `playsAtLastSync` — the queue is the delta.                          |

---

## Technology Choices

Per request, each non-trivial choice is listed with the reason it was picked, plausible alternatives, and the tradeoff if we went the other way.

### Summary

| Area             | Choice                                         | Why (one-liner)                                                       |
|------------------|------------------------------------------------|-----------------------------------------------------------------------|
| Manifest         | **MV3**                                        | Required by Chrome Web Store for new listings.                        |
| Language         | **TypeScript**                                 | Type-checks the Firestore schema contract and fingerprint signatures. |
| Bundler          | **Vite + `@crxjs/vite-plugin`**                | Fast HMR, handles MV3 SW/content-script quirks.                       |
| UI framework     | **Preact + signals**                           | React ergonomics at ~3 KB; popup/options stay tiny.                   |
| Firestore access | **REST API (raw fetch)**                       | Keeps bundle small; avoids SDK we don't need.                         |
| Firebase auth    | **`signInWithIdp` REST exchange**              | Bridges Google OAuth → Firebase ID token without SDK.                 |
| Google sign-in   | **`chrome.identity.getAuthToken`**             | Reuses the Chrome profile's Google account; no extra prompt.          |
| YTM extraction   | **`fetch`/XHR response interception**          | Survives UI refactors; DOM scraping does not.                         |
| Hashing          | **WebCrypto `subtle.digest("SHA-256")`**       | Built-in, deterministic, available in SW + content script.            |
| Storage          | **`chrome.storage.local`**                     | 10 MB quota, extension-scoped, async API.                             |
| Scheduling       | **`chrome.alarms`**                            | Only MV3-safe persistent timer.                                       |
| Testing          | **Vitest + Puppeteer spike**                   | Fast unit tests + realistic MV3 browser harness.                      |
| Repo layout      | **Monorepo** (sibling of `app/` in SyncPlayer) | Atomic schema changes across three ports; shared fingerprint fixture. |

### Manifest V3

- **Chosen because** Chrome Web Store has required MV3 for new listings since June 2024 and MV2 extensions are being force-disabled on the stable channel. Firefox 109+ supports MV3 (with divergences), so MV3 keeps the Firefox port viable without a rewrite.
- **Alternative — MV2:** simpler persistent background pages, `webRequest` blocking, no service worker cold-start headaches. Rejected: not acceptable for a new store submission in 2026.
- **Tradeoff taken:** we pay the SW cold-start cost and must move every long-lived timer to `chrome.alarms`. Acceptable because our sync is naturally periodic, not continuous.

### Language — TypeScript

- **Chosen because** the fingerprint ports (JS here, C# in MusicBee, Kotlin in SyncPlayer) are a contract where a single silent mismatch breaks every cross-provider match. Types make the Firestore document shapes (`FirestoreSongMetadata`, `FirestorePlaylist`) structurally enforced across the codebase, which is the single biggest win we get from a type system here.
- **Alternatives:**
  - **Plain JavaScript** — faster bootstrapping, but we lose the ability to catch a `playCount: string` mistake at build time. The whole point of a shared schema is structural enforcement.
  - **JSDoc-typed JS** — compromise that gets us ~60% of TS benefits without a build step; reasonable if we were shipping a single file, but we're shipping multiple scripts that share models.
- **Tradeoff taken:** build-step complexity and a `tsconfig.json` to maintain. Cheap relative to the bug surface it removes.

### Bundler — Vite + `@crxjs/vite-plugin`

- **Chosen because** MV3 has specific build needs (service worker must be a top-level module in recent Chromium, content scripts need stable hashes, `web_accessible_resources` must be declared, HMR for extensions is non-trivial). `@crxjs/vite-plugin` handles all of that out of the box.
- **Alternatives:**
  - **Webpack + `webpack-extension-reloader`:** more mature, heavier config, slower dev loop.
  - **esbuild + custom scripts:** smallest output, fastest builds, but you own every piece of MV3 plumbing (manifest rewriting, HMR, asset copying). Worth it for a tiny extension; not worth it here.
  - **Plasmo framework:** batteries-included (routing, messaging helpers, Firebase auth scaffold). Rejected: adds a framework we'd have to learn and debug when things break, and its abstractions don't map cleanly onto our "REST-only, no SDK" constraint.
  - **Rollup directly:** same as esbuild tradeoff — too much hand-rolled plumbing.
- **Tradeoff taken:** we inherit whatever bugs `@crxjs/vite-plugin` has on a given Chromium version. Pinned via a version-lock and mitigated by a smoke-test build on CI.

### UI framework — Preact (with signals)

- **Chosen because** the popup and options pages are small (maybe 5–10 components total), but state does flow between them (connection status, sync progress). A virtual-DOM library with familiar React-style ergonomics is overkill at React's ~45 KB but a good fit at Preact's ~3 KB.
- **Alternatives:**
  - **Vanilla HTML + DOM APIs:** zero deps, but our state has enough branches (signed in / not, syncing / idle / error, fingerprint mismatch count) that we'd reinvent a mini framework.
  - **React:** familiar, but 15× larger for no ergonomic gain in an extension UI this size.
  - **Svelte:** smaller compiled output than even Preact. Rejected on team familiarity — if the Android team (React-familiar via design-system work) needs to touch this repo, Preact reads as React.
- **Tradeoff taken:** Preact's ecosystem is smaller than React's. For the surface area we need (plain forms, a status card, a toggle), the ecosystem size doesn't matter.

### Firestore access — REST API, no SDK

- **Chosen because** the Firebase Web SDK is ~400 KB gzipped even after tree-shaking. We need exactly four operations (GET doc, PATCH doc, POST doc with auto-ID, PATCH with `fieldTransforms` for `increment`). Hand-rolling those is maybe 200 lines of TypeScript. The SDK's killer features — real-time listeners, offline persistence — are actively counterproductive in a background SW that runs on a 30-minute cadence.
- **Alternatives:**
  - **Firebase Web SDK v10 modular:** easiest DX, full offline support, real-time listeners. Rejected for bundle size and for features we explicitly don't want.
  - **`firebase-admin` via a proxy server:** would let us keep service-account credentials server-side. Rejected because the whole point of this extension is to run entirely client-side; adding a server changes the architecture.
- **Tradeoff taken:** we own a tiny Firestore REST wrapper and must hand-code `runTransaction` semantics if we ever need them. Phase 1 doesn't, because we use `FieldValue.increment` via the REST `fieldTransforms` array instead of transactions.

### Auth — `chrome.identity.getAuthToken` → `signInWithIdp`

- **Chosen because** this is the answer to audit item **A2** from the parent plan. `chrome.identity.getAuthToken({ interactive: true })` returns a Google OAuth access token for the profile's primary account, with no second sign-in prompt if the user is already signed in. We then POST the **ID token** (not the access token; they're different) to `https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp`, which returns a Firebase ID token + refresh token. Firestore security rules then validate `request.auth.uid`.
- **Flow detail (matters for correctness):**

  ```mermaid
  sequenceDiagram
      participant U as User
      participant EXT as Extension (SW)
      participant GOOG as accounts.google.com
      participant IDP as identitytoolkit.googleapis.com
      participant FS as Firestore

      U->>EXT: click "Connect"
      EXT->>GOOG: chrome.identity.getAuthToken({interactive:true, scopes:[openid,email,profile]})
      GOOG-->>EXT: access_token
      EXT->>GOOG: GET /oauth2/v3/tokeninfo?access_token=...
      Note over EXT,GOOG: (or request id_token directly via launchWebAuthFlow)
      GOOG-->>EXT: id_token (JWT)
      EXT->>IDP: POST accounts:signInWithIdp<br/>{postBody:"id_token=...&providerId=google.com"}
      IDP-->>EXT: {idToken, refreshToken, localId: uid}
      EXT->>EXT: store in chrome.storage.local
      EXT->>FS: write users/{uid}/providers/ytm
  ```

  `chrome.identity.getAuthToken` returns only an **access token**, not an ID token. To get the ID token we either (a) request `openid` scope and use `chrome.identity.launchWebAuthFlow` with `response_type=id_token`, or (b) call Google's tokeninfo endpoint. Option (a) is cleaner and is what the plan adopts.
- **Alternatives:**
  - **Firebase Auth SDK `signInWithPopup(GoogleAuthProvider)`:** simplest code, but (i) adds the SDK we rejected above, (ii) `signInWithPopup` inside an MV3 SW has sandbox-policy friction, (iii) opens a second "sign in to Google" popup that users find confusing when they're already signed in.
  - **Firebase anonymous auth:** free, zero UI. Rejected: anonymous UIDs aren't portable across devices, so the user's Android `uid` and YTM-extension `uid` would differ, breaking sync entirely.
  - **Service account in the extension:** never acceptable; private keys in a shipped artifact = full database compromise.
- **Tradeoff taken:** two network hops (Google, then IDP) on sign-in, plus refresh-token management we have to implement ourselves. Refresh logic is ~30 lines and runs on a 1-hour expiry.

### YTM data extraction — response interception

- **Chosen because** YTM's frontend calls its own `POST /youtubei/v1/browse` endpoint with `browseId=FEmusic_liked` for liked songs and `browseId=VLPL...` for each library playlist. Responses contain `title`, `artistDisplayName`, `albumName`, and `lengthText`/`lengthSeconds` for every track — exactly what `SongFingerprint.compute` needs. Intercepting these responses gives us the same data YTM's own UI renders, without any extra authentication or scraping.
- **Interception mechanism:** a content script installed at `music.youtube.com/*` wraps `window.fetch` and `XMLHttpRequest.prototype.send`. When a URL matches `/youtubei/v1/browse` and the response body contains `musicShelfRenderer` or `musicPlaylistShelfRenderer`, we parse it and `chrome.runtime.sendMessage(...)` the extracted list to the SW.
- **Alternatives:**
  - **DOM scraping:** read `<ytmusic-responsive-list-item-renderer>` elements. Every YTM UI refactor breaks the selectors; we'd need a maintenance budget we don't have.
  - **Public YouTube Data API v3:** does not expose liked-music or a user's music library. Dead end.
  - **Reproduce `ytmusicapi`'s client-side approach** (build `X-Goog-AuthUser`, `SAPISIDHASH` signatures manually, call the same internal endpoints from the SW directly): technically cleaner in that we don't need a content script in the YTM tab at all. Rejected for Phase 1: signature construction is subtle, gets quietly broken by YTM ~twice a year, and the extension can't even see the cookies it needs unless we request broad `cookies` permission which is a review red flag.
- **Tradeoff taken:** the user must have a YTM tab open for sync to run. We document this and the popup shows "Open music.youtube.com to sync" when no YTM tab is present. This is acceptable given Phase 1's once-per-30-minutes cadence.

### Hashing — WebCrypto `subtle.digest("SHA-256", ...)`

- **Chosen because** it's the native, async, identical-to-JVM hash. Available in both the service worker and the content script. Zero dependencies.
- **Alternatives:**
  - **`js-sha256` npm package:** synchronous API is sometimes ergonomic, but adds a dep where none is needed.
  - **Subresource hashing libs** (e.g. `hash-wasm`): faster for large inputs. Our inputs are <200 bytes; WebCrypto is already microseconds.
- **Tradeoff taken:** WebCrypto is async-only. Fingerprint helpers return `Promise<string>`. Inconvenient, but consistent.

### Storage — `chrome.storage.local`

- **Chosen because** 10 MB default quota (up to unlimited with `unlimitedStorage` permission), async API that works identically in SW and UI contexts, and extension-scoped (no cross-origin leakage).
- **Alternatives:**
  - **`chrome.storage.sync`:** only 100 KB total, 8 KB per item. Would not hold `playsAtLastSync` for a library of any real size.
  - **IndexedDB:** more capacity, richer queries, but overkill for a flat JSON shape.
  - **`localStorage`:** synchronous-only, not available in service workers at all in MV3.
- **Tradeoff taken:** `chrome.storage.local` is not encrypted at rest. Tokens stored there are readable by anyone with disk access to the Chrome profile — acceptable for a refresh token scoped to a first-party Firebase project but documented in the options page.

### Scheduling — `chrome.alarms`

- **Chosen because** `chrome.alarms` survives service-worker termination. `setTimeout`/`setInterval` in an MV3 SW only run while the SW is alive (≤30 s of idle), so any interval longer than that is effectively broken.
- **Alternatives:**
  - **Offscreen documents** to keep a DOM alive: allowed but restricted reason set, and it's a workaround for exactly the problem `alarms` solves properly.
  - **Persistent background page:** MV2 only.
- **Tradeoff taken:** `chrome.alarms` has a 30-second minimum period in MV3 (previously 1 minute). Fine — our default is 30 minutes.

### Testing — Vitest + Puppeteer spike

- **Chosen because** Vitest has native ESM + TypeScript and is the default for Vite projects. Puppeteer gives us a real Chromium with the unpacked extension loaded for smoke-testing auth flows and content-script injection, which is the class of bug unit tests can't catch.
- **Alternatives:**
  - **Jest:** more config with ESM, slower cold starts.
  - **Playwright for E2E:** heavier, better cross-browser. We're Chrome-only in Phase 1, so the extra bulk doesn't pay off.
- **Tradeoff taken:** Puppeteer can't actually sign into Google (2FA, bot-detection). E2E tests stub `chrome.identity` and use a canned Firebase ID token minted against a test project.

### Repo layout — monorepo

- **Chosen because** the Kotlin, JS, and C# implementations of the Firestore schema and fingerprint algorithm must agree byte-for-byte. A monorepo makes this a single CI gate: `shared/fingerprint-vectors.json` is produced by the Kotlin tests and consumed by the JS and C# tests in the same build. Schema changes land atomically across all three DTOs in one PR, eliminating the field-absence transition windows that separate repos would introduce.
- **Layout:**

```
SyncPlayer/
├── app/                            # Android (Kotlin, Gradle) — existing
├── musicbee-plugin/                # MusicBee plugin (C#, MSBuild)
├── ytm-extension/                  # this extension (TS, Vite)
├── shared/fingerprint-vectors.json # cross-port conformance fixture
├── .github/workflows/
│   ├── android.yml   # paths: app/**, shared/**
│   ├── musicbee.yml  # paths: musicbee-plugin/**, shared/**
│   ├── ytm.yml       # paths: ytm-extension/**, shared/**
│   └── contract.yml  # paths: shared/**  — runs all three ports
└── docs/
```

- **Alternatives:**
  - **Separate repos** (one per component): cleaner write-access scoping for external maintainers; toolchains stay siloed. Rejected because (a) solo maintainer — no access-scoping win, (b) toolchain disjointness is solvable with GitHub Actions `paths:` filters, and (c) every schema change becomes a three-repo migration with a field-absence transition window.
  - **Git submodule:** half the coordination tax of separate repos with submodule-update friction on top.
- **Tradeoff taken:** clone size grows with .NET + TS tooling. CI complexity shifts from "one repo per service" to "one workflow per path filter" — no monorepo tooling (Bazel / Nx / Turborepo) needed at three services.

---

## Fingerprint Port (JS)

**Spec** (from `SongFingerprint.kt:16`):

```
durationBucket = (durationMs / 2000) * 2       (integer division, then * 2)
input          = lower(trim(title)) + "|" +
                 lower(trim(artist)) + "|" +
                 lower(trim(album)) + "|" +
                 durationBucket
hash           = SHA-256(UTF-8 bytes of input)
fingerprint    = first 8 bytes of hash as lowercase hex (16 chars)
```

**Audit item A3:** the Kdoc says "±2 seconds"; the actual behaviour is "same aligned 2-second bucket". This plan fixes the description here and in the Kotlin source (out of scope for this doc but tracked).

**Reference JS implementation:**

```ts
export async function fingerprint(
  title: string,
  artist: string,
  album: string,
  durationMs: number,
): Promise<string> {
  const bucket = Math.trunc(durationMs / 2000) * 2;
  const input =
    title.trim().toLowerCase() + "|" +
    artist.trim().toLowerCase() + "|" +
    album.trim().toLowerCase() + "|" +
    bucket;
  const bytes = new TextEncoder().encode(input);
  const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", bytes));
  return Array.from(digest.slice(0, 8))
    .map(b => b.toString(16).padStart(2, "0"))
    .join("");
}
```

**Conformance tests:** a JSON fixture file (`fingerprint-vectors.json`) is produced by the Kotlin test suite and consumed by both the JS and C# ports. Any port that doesn't reproduce every vector exactly fails CI. Vectors must cover the edge cases: Unicode (Björk), whitespace-only album strings, durations on bucket boundaries (e.g. `1999` ms → bucket 0, `2000` ms → bucket 2).

**Pitfalls documented for port authors:**
- `Math.trunc` is **not** the same as `Math.floor` for negative durations. Durations are always non-negative in practice, but document the assumption.
- `toLowerCase` in JS does Unicode-aware folding (U+0130 → "i̇"), same as Kotlin. Verified via the fixture.
- `TextEncoder` always produces UTF-8; Kotlin `toByteArray(Charsets.UTF_8)` does the same. Good.

---

## YTM Data Extraction

### What we read

| YTM surface               | Internal endpoint                                                  | What we extract                                                                |
|---------------------------|--------------------------------------------------------------------|--------------------------------------------------------------------------------|
| Liked songs               | `POST /youtubei/v1/browse` with `browseId=FEmusic_liked_videos`    | title, artist, album, `lengthSeconds` (or `lengthText` parsed) for every track |
| Library playlists (list)  | `POST /youtubei/v1/browse` with `browseId=FEmusic_liked_playlists` | YTM playlist ID, name, track count                                             |
| Library playlist (detail) | `POST /youtubei/v1/browse` with `browseId=VLPLxyz...`              | per-playlist: title, artist, album, duration per track                         |

### How we read

A content script injected into `music.youtube.com/*` wraps `fetch` and `XMLHttpRequest` **before the YTM app bootstraps**. The wrapped functions delegate to the originals and, on 2xx responses matching `/youtubei/v1/browse`, parse the JSON and post an extracted payload to the service worker via `chrome.runtime.sendMessage`.

Extraction itself is a small, targeted walker over the YTM response shape (`contents > singleColumnBrowseResultsRenderer > tabs[0] > ... > musicShelfRenderer > contents[].musicResponsiveListItemRenderer`). We do not attempt a general-purpose YTM parser — we extract exactly the four fields per row and skip anything whose shape doesn't match. Missing-field rows are counted and surfaced as an "unresolved" metric in the options page.

### Duration extraction (resolves parent plan open question #4)

Audit confirms liked-songs and playlist responses both include `lengthText.runs[0].text` (e.g. `"3:42"`) and many include `lengthSeconds` as a top-level field. When both are present, prefer `lengthSeconds`. When only `lengthText` is present, parse `M:SS` / `H:MM:SS` to seconds, then × 1000 to ms before bucketing. Parse failures fall through to the unresolved bucket.

---

## Auth & Token Lifecycle

```mermaid
stateDiagram-v2
    [*] --> SignedOut
    SignedOut --> Authing: user clicks Connect
    Authing --> SignedIn: tokens received
    Authing --> SignedOut: user cancelled / network error
    SignedIn --> Refreshing: ID token expires (1h)
    Refreshing --> SignedIn: refresh succeeds
    Refreshing --> SignedOut: refresh fails (token revoked, etc.)
    SignedIn --> SignedOut: user clicks Disconnect
```

**Storage shape (`chrome.storage.local`):**

```ts
type AuthState = {
  firebaseIdToken: string;       // ~1h lifetime
  firebaseRefreshToken: string;  // long-lived
  firebaseUid: string;           // matches SyncPlayer's Firebase Auth uid
  idTokenExpiresAt: number;      // ms since epoch
  googleAccountEmail: string;    // for display only
};
```

**Refresh rule:** before every Firestore call, if `idTokenExpiresAt - now < 60_000`, POST to `https://securetoken.googleapis.com/v1/token` with the refresh token. One retry on 401 after a forced refresh.

**Revocation / sign-out:** on Disconnect, call `chrome.identity.removeCachedAuthToken`, clear `AuthState`, and leave the `providers/ytm` doc in Firestore **in place** (the Android app decides whether to surface "last synced … then disconnected").

---

## Sync Logic (Phase 1 — pull + observed-plays push)

```mermaid
sequenceDiagram
    participant A as chrome.alarms
    participant SW as Service Worker
    participant CS as YTM Content Script
    participant FS as Firestore

    A->>SW: tick (every 30 min)
    SW->>SW: ensure auth fresh (refresh if needed)
    SW->>SW: syncStartTime = now()
    SW->>CS: request "refresh liked + playlists"
    Note over CS: if no YTM tab open,<br/>SW still drains pendingPlays<br/>queue (observed plays<br/>survived across SW restarts)
    CS-->>SW: liked songs [{title,artist,album,durationMs}]
    CS-->>SW: playlists [{ytmId, name, tracks[]}]

    Note over SW: drain pendingPlays queue
    SW->>SW: group pendingPlays by fp → counts
    loop for each (fp, count, playedAts[])
        SW->>FS: commitBatch<br/>songs/{fp}: FieldValue.increment(count)<br/>history/{det(fp,pa)}: set(merge) ×count
    end
    SW->>SW: clear pendingPlays on success

    loop for each liked song
        SW->>SW: fp = fingerprint(...)
        SW->>FS: GET users/{uid}/songs/{fp}
        alt remote.lastModified >= now
            SW->>SW: skip (LWW guard)
        else
            SW->>FS: PATCH users/{uid}/songs/{fp}<br/>{rating:5, lastModified:now}
        end
    end

    loop for each YTM playlist
        SW->>SW: remoteId = ytmPlaylistIdMap[ytmId] ?? allocate()
        SW->>FS: PATCH users/{uid}/playlists/{remoteId}<br/>{name, songs:[{fp,position}], lastModified:now}
    end

    SW->>SW: reconcile soft-deletes (see below)
    SW->>FS: PATCH users/{uid}/providers/ytm<br/>{lastSyncTime:syncStartTime, connectedAt:...}
    SW->>SW: save lastSyncTime = syncStartTime<br/>save lastKnownYtmPlaylistIds
```

### Liked-song LWW guard (resolves rating-overwrite risk)

Parent plan, rating mapping section: *"YTM only has binary liked/not-liked. Map liked → FAVORITE (5); not-liked → do not write NONE unless the YTM change is newer than the stored `lastModified`."*

Implementation:

```ts
async function syncLikedSong(fp: string, nowMs: number) {
  const remote = await firestore.getDoc(`users/${uid}/songs/${fp}`);
  const remoteLastModified = remote?.lastModified ?? 0;
  // LWW guard: never overwrite a newer SyncPlayer rating.
  if (remoteLastModified > nowMs) return;                // clock skew guard
  if (remote?.rating === 5 && remoteLastModified > 0) return; // already favorited
  await firestore.patchDoc(`users/${uid}/songs/${fp}`, {
    rating: 5,
    lastModified: nowMs,
  });
}
```

We do **not** write `rating: 0` for "not liked in YTM" — absence of a like in YTM is not evidence that the user wants the SyncPlayer rating cleared. The parent plan is explicit on this.

### Playlist ID mapping (resolves audit H5)

```ts
type PlaylistIdMap = Record<string, string>; // ytmPlaylistId -> firestoreRemoteId
```

Persisted in `chrome.storage.local`. On first sync of a YTM playlist we `POST` a new doc (Firestore auto-ID), capture the returned `remoteId`, and cache. Subsequent syncs `PATCH` the same `remoteId`. This is what prevents "a new Firestore playlist every 30 minutes" (the specific failure mode H5 called out).

### Soft-delete detection (resolves audit H6)

YTM has no "playlist deleted" signal — a playlist is either in the library listing or not. We detect deletions by diffing against the last known set:

```ts
const lastKnown: Set<string> = new Set(await store.get("lastKnownYtmPlaylistIds"));
const currentKnown: Set<string> = new Set(syncedYtmIds);
const removed = [...lastKnown].filter(id => !currentKnown.has(id));
for (const ytmId of removed) {
  const remoteId = playlistIdMap[ytmId];
  if (!remoteId) continue;
  await firestore.patchDoc(`users/${uid}/playlists/${remoteId}`, {
    deletedAt: nowMs,
    lastModified: nowMs,
  });
  delete playlistIdMap[ytmId];
}
await store.set("lastKnownYtmPlaylistIds", [...currentKnown]);
```

**Edge case:** if the user has never had a YTM tab open after install, `lastKnown` is empty and the first sync treats every present playlist as new (correct) and zero playlists as deleted (correct). If YTM transiently returns an empty list (rate-limit, network blip), the diff would mistakenly mark every playlist as deleted. Mitigation: only reconcile soft-deletes when the current listing is non-empty **and** was received without HTTP errors. An all-empty response is treated as no-op.

### Play observation — the YTM observing path

YTM doesn't expose a lifetime play counter, but it does emit a stream of play events that the extension can observe. YTM's web client posts to `POST /youtubei/v1/log_event` with payloads that include `videoId`, `currentTimeSec`, and a `triggerType` of `SYTELEMETRY_PLAYBACK` / similar. A "completed play" is operationalised as:

- `<video>` `ended` event fires in the YTM tab, **or**
- `currentTime >= duration * 0.9` observed for ≥2s (covers skips near the end)

Whichever fires first wins (deduped per `videoId` within the track's playback window). On either signal, the content script resolves the currently playing track's metadata (title, artist, album, duration — already captured from the most recent `/browse` or `/next` response for that `videoId`) and sends `{fp, playedAt: Date.now()}` to the SW. The SW appends it to the `pendingPlays` queue in `chrome.storage.local`.

The queue is the delta. On sync:

```ts
const pending = await store.get("pendingPlays"); // [{fp, playedAt}, ...]
const byFp = groupBy(pending, p => p.fp);
for (const [fp, plays] of Object.entries(byFp)) {
  const writes = [
    firestore.incrementField(`users/${uid}/songs/${fp}`, "playCount", plays.length),
    firestore.patchDoc(`users/${uid}/songs/${fp}`, {
      lastPlayed: Math.max(...plays.map(p => p.playedAt)),
      lastModified: syncStartTime,
    }),
    ...plays.map(p => firestore.setDoc(
      `users/${uid}/history/${deterministicHistoryId(fp, p.playedAt)}`,
      { fingerprint: fp, playedAt: p.playedAt },
      { merge: true },
    )),
  ];
  await commitBatch(writes); // Firestore 500-write cap; chunk if needed
}
await store.set("pendingPlays", []); // only on success
```

**Why this is safe:**
- **Atomic:** `FieldValue.increment` commits server-side — Android and YTM concurrent pushes accumulate instead of clobbering.
- **Idempotent on retry:** the history doc ID is `SHA-256(fp|playedAt)` → first 12 hex chars (same helper as [[android-prereqs-plan]] Tier 3). If the commit succeeds but the response is lost, the next sync re-commits the same events — history `set(merge)` is a no-op, and the `increment` is **not** re-applied because we only clear `pendingPlays` on confirmed success and the re-push of the same batch is filtered by the deterministic history IDs (the SW checks "has any of these history IDs already landed?" before re-incrementing on re-drain).
- **Durable across SW restarts:** `chrome.storage.local` survives SW termination. A play observed at 15:00 is still in the queue at 15:30 when the next alarm fires.

**Known limitation (accepted):** if Firestore commit succeeds but the network response is lost and the SW is terminated before clearing `pendingPlays`, the same batch re-increments on next drain unless we pre-check history. The pre-check adds one extra `GET` per fp-batch on retry only. Documented in [[android-prereqs-plan#Known Limitations]] — rare enough to accept.

---

## Storage Schema (extension side)

```ts
// chrome.storage.local keys
type ExtensionStorage = {
  auth: AuthState;
  lastSyncTime: number;                                // ms since epoch, 0 = never
  ytmPlaylistIdMap: Record<string, string>;            // H5
  lastKnownYtmPlaylistIds: string[];                   // H6
  pendingPlays: Array<{ fp: string; playedAt: number }>; // observing queue — drained on sync
  recentErrors: Array<{ at: number; code: string; message: string }>; // ring buffer, size 20
  settings: {
    syncIntervalMinutes: number;  // default 30, min 15, max 360
    autoSyncEnabled: boolean;     // default true
  };
};
```

All writes go through a single `store.update((s) => …)` helper that wraps `chrome.storage.local.get` + `set` in the same microtask — avoids lost-update races if two SW wakeups fire near-simultaneously.

---

## Permissions (manifest.json)

| Permission                                        | Why it's needed                                                        | Rejection risk          |
|---------------------------------------------------|------------------------------------------------------------------------|-------------------------|
| `storage`                                         | `chrome.storage.local` for tokens and state                            | none                    |
| `alarms`                                          | periodic sync scheduling                                               | none                    |
| `identity`                                        | `getAuthToken` / `launchWebAuthFlow` for Google sign-in                | none                    |
| `scripting`                                       | inject the content script only when needed (vs. always-on declarative) | none                    |
| `https://music.youtube.com/*` (host)              | content script + response interception                                 | low; purpose is obvious |
| `https://identitytoolkit.googleapis.com/*` (host) | `signInWithIdp` and token refresh                                      | none                    |
| `https://firestore.googleapis.com/*` (host)       | Firestore REST                                                         | none                    |
| `https://securetoken.googleapis.com/*` (host)     | refresh-token exchange                                                 | none                    |

We **do not** request `cookies`, `tabs`, `webRequest`, or `<all_urls>`. Those are the ones that trigger extended Chrome Web Store review.

---

## Extension UI

### Popup (toolbar icon, 320 × 420)

```
┌──────────────────────────────────┐
│  SyncPlayer — YouTube Music      │
│                                  │
│  ● Connected — jean@example.com  │
│  Last sync: 12 min ago           │
│  Next sync: in 18 min            │
│                                  │
│  [  Sync now  ]                  │
│                                  │
│  Liked songs synced: 482         │
│  Playlists synced:   9           │
│  Unresolved:         3  ⓘ        │
│                                  │
│  [ Open settings ]               │
└──────────────────────────────────┘
```

States: `signed-out`, `syncing`, `idle-success`, `idle-error`, `no-ytm-tab`. Each state gets a distinct primary action.

### Options page

- Account: signed-in Google email, Disconnect button.
- Sync: interval slider (15/30/60/180/360 min), auto-sync toggle.
- Diagnostics: unresolved fingerprint list (title / artist / reason), last 20 errors with timestamps, "Copy debug log" button.
- About: extension version, schema version, Firebase project ID, SyncPlayer commit SHA the schema is pinned to.

---

## Android Settings Integration

Android reads `users/{uid}/providers/ytm` on every sync. The Settings screen renders a YouTube Music row:

| Field            | Source                                                     |
|------------------|------------------------------------------------------------|
| Connection state | doc exists? → Connected; absent → Not connected            |
| Last sync        | `providers/ytm.lastSyncTime` → relative time               |
| Unresolved       | not exposed to Android in Phase 1 (extension-local metric) |

No per-sync push from Android; Android is a reader. See [[sync-providers-plan#Settings UI]] for the full UI spec.

---

## Packaging & Distribution

- **Location:** `ytm-extension/` subdirectory of the SyncPlayer monorepo
- **CI:** GitHub Actions workflow runs `vitest`, `tsc --noEmit`, and a production `vite build`. On `main`, a packaged `.zip` is attached as a release artifact.
- **Store listing:** unlisted initially (installable only via direct link) until Phase 1 has real users. Promoted to public once stable.
- **Auto-update:** handled by Chrome Web Store's native update mechanism; version bumps are sufficient.
- **Firebase project:** same project as SyncPlayer (shared Firestore). New OAuth client ID for the extension type (`oauth2: { client_id, scopes }` in `manifest.json`).

---

## Testing Strategy

### Unit (Vitest)

- `fingerprint()` — must pass every vector in `fingerprint-vectors.json` (shared with Kotlin and C# ports).
- Liked-song LWW logic — table-driven: `{local.lastModified, local.rating} × {now}` → write-or-skip expectation.
- Playlist ID mapping — round-trip: new playlist → allocated ID; same YTM ID on next sync → same Firestore ID.
- Soft-delete diff — no-op on empty current set, correct delta on shrinking set.
- Duration parsing — `M:SS`, `H:MM:SS`, malformed strings.
- YTM response walker — fixtures for three real `/browse` responses (liked, playlist list, playlist detail) captured and scrubbed.

### Integration (Puppeteer)

- Load unpacked extension into a headful Chromium.
- Stub `chrome.identity.getAuthToken` and `identitytoolkit` with a local HTTP fixture server.
- Open a static HTML page that mimics YTM's fetch calls with canned responses.
- Assert: Firestore emulator receives the expected PATCH bodies within 5 s.

### Manual verification (before store submission)

- Fresh install, Connect, Sync now — verify `providers/ytm` appears in Firestore.
- Disconnect, re-Connect — verify no duplicate playlists created.
- Like a new song in YTM → open popup → Sync now → verify Firestore doc.
- Delete a YTM playlist → next sync → verify `deletedAt > 0` in Firestore, then verify Android hides it.
- LWW guard: set a 3-star rating in SyncPlayer, like the same song in YTM, sync — verify rating is still 3, not 5, because SyncPlayer's `lastModified` is newer.

---

## Phased Rollout

- **Phase 1a — Scaffolding (week 1):** Vite + TS + manifest + auth flow to `providers/ytm` write. No YTM reading yet. Exit: Connect → Firestore doc appears.
- **Phase 1b — Liked songs (week 2):** content script + interception + fingerprint + LWW write. Exit: liking a song in YTM propagates to SyncPlayer after a manual sync.
- **Phase 1c — Playlists (week 3):** playlist ID mapping + soft-delete diff. Exit: YTM library playlists appear in SyncPlayer; deleting a YTM playlist soft-deletes in SyncPlayer.
- **Phase 1d — Play observation (week 4):** play-observer content script, `pendingPlays` queue, atomic-increment drain. Exit: playing a song in YTM bumps the Firestore `playCount` by 1 on next sync; concurrent Android + YTM plays both accumulate.
- **Phase 1e — UX polish (week 5):** popup states, options page, diagnostics, Puppeteer harness, store submission.
- **Phase 2 (future):** bidirectional library edits — SyncPlayer FAVORITE → YTM like, SyncPlayer playlists → YTM. Significant scope; separate plan.

---

## Tasks

### T1 — Repo bootstrap
- `npm init`, Vite + TypeScript + `@crxjs/vite-plugin` scaffolded.
- `manifest.json` with MV3 shape, permissions listed above, OAuth2 client ID.
- CI: Actions workflow running `vitest` + `tsc` + `vite build`.

### T2 — Fingerprint port + conformance harness
- `src/core/fingerprint.ts` implementing the spec.
- `src/core/__tests__/fingerprint.test.ts` consuming `fingerprint-vectors.json`.
- Android-side task (tracked in parent plan): emit the fixture from Kotlin tests.

### T3 — Firestore REST wrapper
- `src/firestore/client.ts`: `getDoc`, `patchDoc`, `postDoc`, `incrementField` (scaffold for A1).
- Auth header injection, 401 refresh, single retry.
- Unit tests against `msw` (mock service worker) with captured real-response fixtures.

### T4 — Auth flow
- `src/auth/google.ts`: `launchWebAuthFlow` → ID token.
- `src/auth/firebase.ts`: `signInWithIdp`, refresh, persistent state.
- Unit tests with `msw` for IDP; manual smoke test for the Chrome identity piece.

### T5 — YTM response interceptor
- `src/content/ytm-intercept.ts`: fetch/XHR wrappers, URL matching, message forwarding.
- `src/content/ytm-parse.ts`: extractors for liked songs + playlist list + playlist detail.
- Fixture tests against three captured `/browse` responses.

### T6 — Sync engine
- `src/sync/engine.ts`: alarm handler, content-script RPC, LWW guard, playlist ID mapping, soft-delete diff.
- `pendingPlays` drain: group by fp, commit `FieldValue.increment(count)` + deterministic history docs in a batch; clear queue on success.
- `providers/ytm` write on success with `lastSyncTime = syncStartTime` (not `Date.now()` — captures the top-of-sync timestamp, same invariant as [[android-prereqs-plan]] Tier 3).
- Unit tests with the Firestore REST wrapper mocked; end-to-end path verified in T9.

### T6b — Play observer (content script)
- `src/content/play-observer.ts`: listen for `<video>` `ended` and `timeupdate` (≥ 0.9 × duration threshold).
- Resolve current track's `(title, artist, album, durationMs)` from the most recent `/browse` or `/next` cache keyed by `videoId`.
- `chrome.runtime.sendMessage` with `{ kind: "playObserved", fp, playedAt }`.
- SW appends to `pendingPlays`; de-dup within 10s window per fp to absorb `ended` firing after the threshold.

### T7 — UI (popup + options)
- Preact + signals.
- Connect / Disconnect, Sync now, status display, settings.
- Accessible (keyboard nav, ARIA).

### T8 — Android Settings row
- New `ProviderStatusCard(providerId = "ytm")` composable in `ui/settings`.
- Reads `users/{uid}/providers/ytm.lastSyncTime`; no auth flow on Android (read-only display).
- Tests: fake provider doc → card renders expected copy.

### T9 — Puppeteer smoke test
- `test/e2e/sync.spec.ts`: load extension, stub identity, stub YTM, assert Firestore-emulator contents.
- Wire into CI as a non-blocking job initially; promote to blocking after two stable weeks.

### T10 — Store submission
- Privacy policy, screenshots, description.
- Unlisted first release; solicit feedback; public after 1 cycle.

---

## Open Questions

1. **Share a Firebase project with SyncPlayer, or separate?**
   Sharing simplifies sync but enlarges the blast radius of a compromised OAuth client. Lean toward **sharing** because the whole point is a single `uid` namespace.

2. **Unresolved fingerprints: surface to Firestore or keep extension-local?**
   Parent plan (song matching section) says surface the count to Settings. Phase 1 keeps it extension-local; cross-provider visibility is a v2 concern once we know whether the count is actionable.

3. **Sync on-demand when user opens YTM tab, or only on schedule?**
   A one-shot sync after YTM finishes loading ("user just came back") is friendlier than waiting 30 min. Adds complexity (debounce, spam protection). Defer to Phase 1d.

4. **How do we handle the account being signed out of Google in Chrome mid-session?**
   Refresh fails with 401 → transition to `SignedOut` state, show reconnect prompt in popup. Surface in options "recent errors" log. Implemented in T4; verified in manual checklist.

5. **Unlimited storage permission?**
   Only needed if `playsAtLastSync` ever exceeds ~9 MB (library of >100k songs). Scaffold without it; add if users hit the ceiling.

---

## Known Limitations (Phase 1)

- **YTM tab must be open at sync time.** Without a tab, no content script, no extraction. Documented in popup UI; a future enhancement could open a hidden `music.youtube.com` tab on sync.
- **Fingerprint mismatch on tag drift.** A track called "Intro" on a YTM album with slightly different capitalisation vs. the user's local rip will not match. This is inherent to the fingerprint design; parent plan documents it and the same limitation applies to MusicBee.
- **No pre-existing YTM play totals.** YTM doesn't expose a lifetime per-track counter; only plays observed by the extension in real time are counted. Plays that happened on YTM before the extension was installed are invisible.
- **Play observation requires an active YTM tab.** A play that happens while the extension is disabled or Chrome is closed can't be observed; there's no retroactive replay.
- **No bidirectional library edits.** SyncPlayer-originated rating or playlist changes do not propagate to YTM until Phase 2.
- **Chrome/Edge only.** Firefox MV3 has gaps in `chrome.identity` and alarm precision that are not worth the Phase 1 cost.
- **Two `Untitled` tracks of the same duration on two different albums both named `Untitled` will share a fingerprint.** Carried over from the parent algorithm; extremely low probability in practice.

---

## References

- Parent plan: [[sync-providers-plan]]
- Fingerprint source: `app/src/main/java/com/jpishimwe/syncplayer/data/sync/SongFingerprint.kt`
- Conflict rules: `app/src/main/java/com/jpishimwe/syncplayer/data/sync/ConflictResolver.kt`
- Firestore schema: `app/src/main/java/com/jpishimwe/syncplayer/data/sync/FirestoreModels.kt`
- Firestore REST docs: https://firebase.google.com/docs/firestore/use-rest-api
- `signInWithIdp` docs: https://firebase.google.com/docs/reference/rest/auth#section-sign-in-with-oauth-credential
- `@crxjs/vite-plugin`: https://crxjs.dev/vite-plugin

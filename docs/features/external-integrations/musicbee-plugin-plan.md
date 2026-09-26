---
type: plan
feature: external-integrations
status: planned
tags:
  - type/plan
  - status/planned
  - feature/external-integrations
  - provider/musicbee
---

# MusicBee Plugin — Plan

## Context

Parent plan: [[sync-providers-plan]]. This is the concrete design for the second of the two first external providers: a **bidirectional** MusicBee plugin that reads and writes the same Firestore schema SyncPlayer (Android) uses, so play counts, ratings, and playlists stay consistent whether you listen in MusicBee on the desktop or SyncPlayer on the phone.

MusicBee is fundamentally different from the YTM extension ([[ytm-extension-plan]]) in one dimension that drives almost every decision: **writes flow in both directions**. MusicBee has a rich native plugin SDK (`MusicBeeApiInterface`) that lets us both observe tag changes (play count increments, rating changes, playlist edits) and write back to the library (tags, playlists, metadata). YTM's phase 1 is read-only; MusicBee's phase 1 is full bidirectional sync. Everything downstream — event model, delta merging, conflict resolution on pull-back — is shaped by that.

### Constraints that shape the design

- **.NET Framework, not .NET 5+.** MusicBee's plugin ABI binds DLLs against `.NET Framework 4.x`. Shipping a .NET 5/6/8 DLL won't load. Target framework is fixed.
- **Single-process, single-DLL.** The plugin runs in MusicBee's process. Crashes or unhandled exceptions can take MusicBee down with them. Every boundary call is wrapped.
- **Events fire on MusicBee's UI thread.** `ReceiveNotification` must return promptly; any Firestore or disk work has to be offloaded.
- **Writes back to the library touch user-visible data.** A wrong play-count write or a wrong rating write shows up in the user's library immediately. The bar for correctness is higher than for YTM (where we only write to Firestore, not back to YTM).
- **Auth is two-legged** (same as YTM, audit item **A2**): Google OAuth → Firebase ID token exchange via `signInWithIdp`. Device flow this time, not `chrome.identity`.
- **The fingerprint C# port is a spec implementation, not a rewrite.** Byte-for-byte compatibility with the Kotlin and JS ports is enforced via a shared fixture.

---

## Goals

- Propagate **play count** deltas between MusicBee and Firestore. A play in MusicBee increments the shared total; a play in SyncPlayer is reflected back on the next pull.
- Propagate **ratings** bidirectionally via LWW on `lastModified`. 0–5 stars map 1:1 to SyncPlayer's `Rating` enum.
- Propagate **playlists** bidirectionally. A playlist created in MusicBee appears in SyncPlayer on the next sync, and vice versa. Soft-delete is respected both ways.
- Push **listening history** events (`history/{autoId}`) for every play MusicBee observes — aggregate history on Android remains complete (resolves audit item **H4**).
- Write `users/{uid}/providers/musicbee` on every successful sync so the Android Settings screen can show last-sync-time.

## Non-goals

- **MusicBee-specific custom fields** (mood, occasion, tempo, BPM, custom tags 1–16). The schema stays minimal; custom fields stay MusicBee-only for now. Door stays open via a `custom: { ... }` sub-object in a future schema bump.
- **Library scanning or file management.** We read/write existing tags; we never move, rename, or create audio files.
- **Cross-platform MusicBee.** MusicBee is Windows-only; we don't pretend otherwise.
- **Real-time sync.** Events coalesce into periodic pushes (default 5 min); we never PATCH Firestore on every single play-count increment. Too chatty, hits rate limits.

---

## Architecture

```mermaid
flowchart LR
    subgraph Windows["Windows (MusicBee process)"]
        direction TB
        MB["MusicBee.exe"]
        PL["mb_SyncPlayer.dll<br/>(this plugin)"]
        UI["Preferences<br/>UserControl"]
        CFG["config.json<br/>+ state.json<br/>(AppData plugin folder)"]
    end

    subgraph Google["Google / Firebase"]
        DVF["OAuth device<br/>authorization"]
        IDP["identitytoolkit<br/>signInWithIdp"]
        STK["securetoken<br/>refresh"]
        FS[(Firestore)]
    end

    MB -- "Init(api)" --> PL
    MB -- "ReceiveNotification(..)" --> PL
    PL -- "api.Library_*<br/>api.Playlist_*" --> MB
    PL -- "api.Setting_GetPersistentStoragePath()" --> CFG
    PL <--> CFG
    PL --> UI
    PL --> DVF
    PL --> IDP
    PL --> STK
    PL <-->|REST| FS
```

**Component responsibilities**

| Component                                        | Responsibility                                                                                                                                                                            |
|--------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `mb_SyncPlayer.dll` entry point (`Plugin` class) | Implements the MusicBee plugin contract: `Initialise`, `ReceiveNotification`, `Configure`, `Close`, `Uninstall`. Keeps everything else off the UI thread.                                 |
| Sync engine                                      | Background task orchestrating push/pull on a timer. Owns the pending-changes set, fingerprinting, conflict resolution.                                                                    |
| Firestore REST client                            | Thin `HttpClient` wrapper around the four Firestore REST verbs we need (`GET`, `PATCH`, `commit` with `fieldTransforms`, list via `runQuery`).                                            |
| Auth module                                      | Device-flow OAuth, Google ID token → Firebase ID token exchange, refresh-token lifecycle.                                                                                                 |
| Config store                                     | Two JSON files — `config.json` for user settings + OAuth tokens; `state.json` for rapidly mutating sync state (`lastSyncTime`, `playsAtLastSync`, `playlistIdMap`, `lastKnownPlaylists`). |
| Preferences UI                                   | WinForms `UserControl` returned by `Configure(IntPtr)` — sign-in, sync interval, status, diagnostics.                                                                                     |

---

## Technology Choices

Each non-trivial decision with *why chosen*, *alternatives*, and *tradeoff taken*. Same format as the YTM plan for consistency.

### Summary

| Area            | Choice                                                                      | Why (one-liner)                                                                                  |
|-----------------|-----------------------------------------------------------------------------|--------------------------------------------------------------------------------------------------|
| Runtime         | **.NET Framework 4.7.2**                                                    | MusicBee plugin ABI requires .NET Framework; 4.7.2 is the lowest supported by modern tooling.    |
| Language        | **C# 10** via `LangVersion=10`                                              | Records, pattern matching, nullable refs — substantial productivity gain with zero runtime cost. |
| Project format  | **SDK-style `.csproj`**                                                     | Clean, CLI-friendly, supports both VS and `dotnet build`.                                        |
| Plugin API      | **`MusicBeeApiInterface`**                                                  | Only way to integrate; no alternative.                                                           |
| HTTP            | **`HttpClient` singleton**                                                  | Standard; no reason to deviate.                                                                  |
| JSON            | **`Newtonsoft.Json`**                                                       | De facto standard for .NET Framework era; robust, no 4.7.2 sharp edges.                          |
| Firebase access | **REST, no SDK**                                                            | `Google.Cloud.Firestore` is admin-only; bundle hygiene favors a ~300-line wrapper.               |
| Firebase auth   | **`signInWithIdp` REST exchange**                                           | Bridges Google → Firebase (audit A2).                                                            |
| Google sign-in  | **OAuth 2.0 Device Flow**                                                   | Headless-friendly; no localhost listener needed.                                                 |
| Hashing         | **`System.Security.Cryptography.SHA256`**                                   | Built-in, deterministic, matches Kotlin/JS.                                                      |
| Config storage  | **JSON files in plugin AppData folder**                                     | Inspectable, portable, trivial to back up.                                                       |
| Scheduling      | **`System.Threading.Timer`** (+ event-driven flush on pending-change spike) | Survives app idle; plays well with async.                                                        |
| UI              | **WinForms `UserControl`**                                                  | Native MusicBee Preferences integration.                                                         |
| Testing         | **xUnit + Firestore emulator**                                              | Modern, well-integrated with `dotnet test`.                                                      |
| Packaging       | **Unsigned ZIP on GitHub Releases**                                         | Matches MusicBee community norm.                                                                 |
| Repo layout     | **Monorepo** (sibling of `app/` in SyncPlayer)                              | Atomic schema changes across three ports; shared fingerprint fixture.                            |

### Runtime — .NET Framework 4.7.2

- **Chosen because** MusicBee itself is a .NET Framework app and loads plugins via `Assembly.LoadFile` against that runtime. Attempting to ship a .NET 6/8 DLL results in `BadImageFormatException` at load. There is no opt-in for modern .NET on the plugin side.
- **Why 4.7.2 specifically:** it's the lowest version that includes `System.ValueTuple` baked in, reliable `HttpClient`, and modern TLS defaults (`TLS 1.2` without registry coaxing). Lower than 4.7.2 needs manifest hacks to get HTTPS to Google's endpoints working on older Windows 10 builds.
- **Alternatives:**
  - **.NET 6 / 8:** not supported by MusicBee plugin ABI.
  - **.NET Framework 4.8:** equally fine; 4.7.2 is the conservative choice that's guaranteed to be preinstalled on every Windows 10 1803+ machine. 4.8 gains nothing we use.
- **Tradeoff taken:** older tooling (no `System.Text.Json` enhancements, no `record struct`, no minimal APIs). We get everything we need via multi-targeting and NuGet back-fills.

### Language — C# 10

- **Chosen because** MSBuild 17+ lets us set `<LangVersion>10</LangVersion>` on a .NET Framework 4.7.2 target, and we get records, nullable reference types, and pattern-matching switch expressions. Big readability win for the sync-engine code, which is dense with state transitions.
- **Alternatives:**
  - **C# 7.3** (the "native" 4.7.2 language level): loses records and nullable refs. Readable enough; not worth the sacrifice.
  - **F#:** would compile fine against the same target, but the team is C#-fluent and MusicBee-plugin references in the ecosystem are universally C#.
- **Tradeoff taken:** a couple of C# 10 features call `Microsoft.CodeAnalysis` helper types at compile time that aren't present in 4.7.2's BCL. Mitigated with a one-line `IsExternalInit.cs` polyfill — a well-known workaround.

### Project format — SDK-style `.csproj`

- **Chosen because** SDK-style projects build identically under Visual Studio, Rider, and `dotnet build` CLI. CI is cleaner with CLI; local dev is cleaner with VS. One file shape, both workflows.
- **Alternatives:**
  - **Legacy `.csproj`** (pre-SDK): works, but every file is listed explicitly; pain.
- **Tradeoff taken:** SDK-style on .NET Framework occasionally surprises people who expect `packages.config`. We use `PackageReference` and document it.

### HTTP client — `HttpClient` singleton

- **Chosen because** it's the standard .NET HTTP type. A single shared `HttpClient` (with `SocketsHttpHandler` under 4.7.2's backing) handles connection pooling correctly; spawning one per request exhausts sockets.
- **Alternatives:**
  - **`WebClient`:** deprecated, synchronous, lacks HTTP/2.
  - **`RestSharp`:** third-party wrapper. Adds a dep for four endpoints. Rejected.
  - **`Flurl`:** ergonomic, but same reasoning as RestSharp.
- **Tradeoff taken:** we write explicit `SendAsync` calls. Verbose but predictable.

### JSON — `Newtonsoft.Json`

- **Chosen because** MusicBee plugin ecosystem runs on Newtonsoft. It's the de facto standard on .NET Framework, predictable under every edge case (DateTime parsing, number precision, enum serialization), and we already have to allow JSON.NET in our dependency hygiene review.
- **Alternatives:**
  - **`System.Text.Json`** via NuGet on 4.7.2: works, noticeably faster, but has had rough edges on 4.7.2 around `UnsafeRelaxedJsonEscaping` and `JsonSerializerOptions` reuse. Not a hot path for us; perf doesn't matter.
  - **`Utf8Json`:** abandoned.
- **Tradeoff taken:** Newtonsoft is slower than STJ by ~2×; irrelevant for our workload (a few hundred KB per sync).

### Firebase access — REST, no SDK

- **Chosen because** `Google.Cloud.Firestore` is the **admin** SDK: requires a service-account key file, not an end-user auth token. Shipping a service-account key inside a plugin = full database compromise. The user-facing options are REST (what the Web and iOS SDKs sit on top of) or writing a mini admin server we don't want to run.
- **Alternatives:**
  - **`Google.Cloud.Firestore` admin SDK:** only usable if we run a backend proxy. Rejected.
  - **`Plume.Firebase` / `FirestoreNet` unofficial libs:** sporadic maintenance, unclear long-term viability. Not worth the dependency risk.
- **Tradeoff taken:** ~300 lines of REST-wrapper + typed request/response DTOs. Symmetric with the YTM extension's wrapper; reference implementations can cross-check each other.

### Auth — Device Flow → `signInWithIdp`

- **Chosen because** MusicBee plugin runs in a desktop process without a natural HTTP listener, and we want to avoid binding a random localhost port (firewall prompts, AV flags, headless-server corner cases). **Device Flow** (OAuth 2.0 RFC 8628, Google "TV and Limited-Input Device" flow) presents a short verification URL + 9-digit code; the user opens the URL in any browser, authorizes, and the plugin polls Google for the token. No port binding, no embedded browser.
- **Flow:**

  ```mermaid
  sequenceDiagram
      participant U as User
      participant PL as Plugin
      participant G as oauth2.googleapis.com
      participant I as identitytoolkit
      participant FS as Firestore

      U->>PL: click Connect
      PL->>G: POST device/code<br/>(scope=openid+email+profile)
      G-->>PL: {verification_url, user_code, device_code, interval}
      PL->>U: show "Go to google.com/device<br/>enter code: ABCD-1234"
      U->>G: browser: enter code, authorize
      loop every `interval` seconds
          PL->>G: POST token<br/>(device_code)
          alt pending
              G-->>PL: 428 authorization_pending
          else approved
              G-->>PL: 200 {id_token, refresh_token}
          end
      end
      PL->>I: POST signInWithIdp<br/>(id_token, providerId=google.com)
      I-->>PL: {idToken, refreshToken, localId: uid}
      PL->>FS: write users/{uid}/providers/musicbee
  ```

- **Alternatives:**
  - **Localhost redirect (loopback) flow:** the OAuth "installed app" canonical flow. Requires the plugin to `HttpListener.BindTo(127.0.0.1:<port>)`. Pros: single click in the browser. Cons: firewall dialogs, AV flags, `HttpListener` requires elevated privilege on some Windows configurations, port-already-in-use handling needs retries.
  - **Embedded WebView2:** full browser in the plugin. Pros: best UX, single-window flow. Cons: requires WebView2 runtime installed on the machine (not guaranteed), adds a ~100 MB runtime dependency, and Google increasingly restricts OAuth inside embedded webviews (risk of `disallowed_useragent`).
  - **Firebase Auth SDK:** doesn't exist for .NET Framework client scenarios.
- **Tradeoff taken:** users must type a short code once. That's the whole cost. In exchange we skip three classes of issues (firewall, WebView2 dependency, embedded-WebView lockouts).
- **Client ID in an open-source plugin** (parent plan open question #3): Google's installed-app OAuth client IDs **are not secrets** — they're identifiers, paired with either PKCE (loopback flow) or device-code verification (device flow). Both protect against abuse at the protocol level, not via secret storage. Embedding the client ID is explicitly sanctioned by Google's "Installed Applications" guidance. No client secret is used in device flow.

### Hashing — `System.Security.Cryptography.SHA256`

- **Chosen because** built-in, deterministic, byte-identical to Java/Kotlin `MessageDigest.getInstance("SHA-256")` and JS `crypto.subtle.digest("SHA-256", ...)`. No deps.
- **Alternatives:** none worth listing. SHA-256 is SHA-256.

### Config / state storage — JSON files in plugin AppData

- **Chosen because** `api.Setting_GetPersistentStoragePath()` returns a plugin-scoped folder (e.g. `%AppData%\MusicBee\Plugins\SyncPlayer\`) — exactly the right place per MusicBee convention. JSON is inspectable (users debugging their own installs can open it in Notepad) and trivial to serialize/deserialize with Newtonsoft.
- **Split:** `config.json` holds slow-moving user settings + auth tokens; `state.json` holds rapidly-mutating sync state. Separation limits write amplification on the auth file (rotating on every sync would destroy `config.json`'s intuitive stability).
- **Alternatives:**
  - **SQLite** via `System.Data.SQLite`: scales to millions of rows. Overkill for a flat map of ≤100k fingerprints.
  - **Windows Registry:** hard to back up, hard to inspect, hard to move between machines. Rejected.
  - **Isolated storage:** deprecated-feeling; harder to inspect.
- **Tradeoff taken:** JSON rewrites the whole file on every save. At 100k songs × 8 bytes + overhead ≈ 4 MB, a save every 5 min is negligible SSD-wise. The escape hatch is swapping to SQLite if we ever ship to users with libraries >500k.

### Scheduling — `System.Threading.Timer` + event-driven flush

- **Chosen because** `System.Threading.Timer` is lightweight, runs on the thread pool, and does not depend on UI message pumps. We combine a periodic tick (default 5 min) with an event-driven "flush soon" trigger when pending changes cross a threshold.
- **Alternatives:**
  - **`Timers.Timer`:** raises events on either the UI thread or thread pool depending on `SynchronizingObject`. More footguns.
  - **`Task.Delay` loop:** fine for async, but cancellation and disposal around plugin unload (`Close`) is easier with `System.Threading.Timer`.
  - **Quartz.NET:** job-scheduling overkill. Rejected.
- **Tradeoff taken:** we manage timer disposal carefully in `Close`/`Uninstall`. Standard plumbing.

### UI — WinForms `UserControl` for Preferences

- **Chosen because** MusicBee's `Configure(IntPtr panelHandle)` hook expects a Win32 HWND we can parent a WinForms control under. WinForms is the path of least resistance and works without any extra runtime deps.
- **Alternatives:**
  - **WPF:** possible via `ElementHost`, but adds XAML tooling and another layer of complexity for a small preferences panel.
  - **External config EXE:** separate process launched from a plugin menu item. Jarring UX; users expect the settings in the Preferences panel.
- **Tradeoff taken:** WinForms in 2026. Designer files, docked layouts, and all. For a four-field preferences panel, it's genuinely fine.

### Testing — xUnit + Firestore emulator

- **Chosen because** xUnit is the de facto modern standard for new .NET projects; `dotnet test` integration is excellent. For integration tests, Firebase's Firestore emulator (Docker image) gives us a real Firestore implementation to exercise the REST wrapper against.
- **Alternatives:**
  - **NUnit / MSTest:** also fine; xUnit is what most new .NET codebases land on today.
  - **Mocking the REST wrapper in-process:** we do that too, for pure-logic tests. The emulator supplements for wire-level tests.
- **Tradeoff taken:** CI needs Docker (for emulator). Every GitHub Actions runner has it; not an issue.

### Packaging — unsigned ZIP on GitHub Releases

- **Chosen because** MusicBee's community convention is DLL-in-a-zip hosted on the MusicBee forums or GitHub. Users extract to `%AppData%\MusicBee\Plugins\`. No installer, no store, no code-signing requirement. Fighting that convention helps no one.
- **Alternatives:**
  - **Inno Setup / WiX installer:** polish, but unexpected. Most users already have a plugin install workflow.
  - **Code signing (Authenticode):** ~$100–$400/year EV cert. Not expected for MusicBee plugins; SmartScreen concern is minimal because users right-click → "Unblock" when installing a zip they downloaded from a GitHub release.
- **Tradeoff taken:** no auto-update. We include a "check for updates" button in the preferences UI that hits the GitHub Releases API and compares versions.

### Repo layout — monorepo

- **Chosen because** the fingerprint algorithm and Firestore schema have three implementations (Kotlin, JS, C#) that must agree byte-for-byte. Monorepo makes this a single CI gate: `shared/fingerprint-vectors.json` is produced by the Kotlin tests and consumed by the JS and C# tests in the same build. Schema changes land atomically in one PR touching all three DTOs — no coordinated three-repo migrations.
- **Layout:** `app/` (existing Android), `musicbee-plugin/` (this plugin, .NET 4.7.2), `ytm-extension/` (TS + Vite), `shared/fingerprint-vectors.json`, per-path workflows in `.github/workflows/`. Full tree in [[ytm-extension-plan#Repo layout — monorepo]].
- **Alternatives:**
  - **Separate repos** (one per component): cleaner write-access scoping for external maintainers; Gradle, MSBuild, and Vite never coexist in one clone. Rejected because (a) solo maintainer — no access-scoping win, (b) toolchain disjointness is solvable with `paths:` filters, (c) every schema change becomes a three-repo migration.
  - **Git submodule:** half the coordination tax of separate repos with submodule-update friction on top.
- **Tradeoff taken:** clone size grows with .NET + TS tooling. CI complexity shifts from "one repo per service" to "one workflow per path filter." No monorepo tooling (Bazel / Nx / Turborepo) needed at three services.

---

## Fingerprint Port (C#)

**Spec** (from `SongFingerprint.kt:16`): integer division by 2000, multiply by 2, trim + lowercase title/artist/album, `|` separators, SHA-256, first 8 bytes as lowercase hex (16 chars).

**Reference C# implementation:**

```csharp
public static class SongFingerprint
{
    public static string Compute(string title, string artist, string album, long durationMs)
    {
        var bucket = (durationMs / 2000L) * 2L;  // integer truncation, matches Kotlin (durationMs / 2000L) * 2L
        var input = $"{title.Trim().ToLowerInvariant()}|" +
                    $"{artist.Trim().ToLowerInvariant()}|" +
                    $"{album.Trim().ToLowerInvariant()}|" +
                    $"{bucket}";
        var bytes = Encoding.UTF8.GetBytes(input);
        using var sha = SHA256.Create();
        var hash = sha.ComputeHash(bytes);
        var sb = new StringBuilder(16);
        for (var i = 0; i < 8; i++) sb.Append(hash[i].ToString("x2"));
        return sb.ToString();
    }
}
```

**Conformance tests:** shared `fingerprint-vectors.json` fixture produced by the Kotlin test suite. The C# test project reads the same file and asserts every vector round-trips. Same fixture consumed by the JS port in the YTM extension.

**Pitfalls documented for C# port authors:**
- **`ToLower` vs. `ToLowerInvariant`:** Turkish and Azeri locales apply "İ/I/ı" folding in `ToLower` that breaks cross-platform parity. Kotlin's `lowercase()` with no args is locale-insensitive (Unicode default case-fold). Use `ToLowerInvariant` in C# to match — verified via fixture.
- **Integer division on negatives:** C# `long` division truncates toward zero (matches Kotlin). Durations are non-negative in practice; documented anyway.
- **`Encoding.UTF8` with no BOM:** matches Kotlin `toByteArray(Charsets.UTF_8)`. `Encoding.UTF8` in .NET produces a preamble only when explicitly requested via `GetPreamble`; `GetBytes` omits it. Verified via fixture.

---

## Auth & Token Lifecycle

**States mirror the YTM extension's state machine:** `SignedOut → Authing → SignedIn → Refreshing → SignedIn/SignedOut`. The only protocol difference is Authing uses device-code polling instead of Chrome identity.

**Storage shape (`config.json`):**

```json
{
  "auth": {
    "firebaseIdToken": "eyJ...",
    "firebaseRefreshToken": "...",
    "firebaseUid": "...",
    "idTokenExpiresAt": 1739989200000,
    "googleAccountEmail": "jean@example.com"
  },
  "settings": {
    "syncIntervalMinutes": 5,
    "autoSyncEnabled": true,
    "pushHistoryEvents": true,
    "clampNegativeDeltas": true
  }
}
```

**Refresh rule:** before every Firestore call, if `idTokenExpiresAt - now < 60s`, POST `securetoken.googleapis.com/v1/token` with the refresh token. One retry on 401 after a forced refresh.

**Revocation on Disconnect:** clear `auth` block, keep `providers/musicbee` in Firestore (Android decides how to display it). No attempt to revoke the refresh token server-side — the user can do it from their Google account page if they want.

---

## MusicBee Event Model

MusicBee invokes `ReceiveNotification(sourceFileUrl, type)` on every interesting event. The plugin cannot do real work inline (UI thread); it just records the event in a thread-safe `PendingChanges` set and returns.

| `NotificationType`                                      | Handling                                                                                |
|---------------------------------------------------------|-----------------------------------------------------------------------------------------|
| `PluginStartup`                                         | Load config, initialize timer, start sync loop.                                         |
| `TrackChanged`                                          | No action (informational).                                                              |
| `PlayCountersChanged`                                   | Add song URL to `PendingChanges.Songs`; increment local history with current timestamp. |
| `RatingChanging` / `RatingChanged`                      | Add song URL to `PendingChanges.Songs`.                                                 |
| `PlayStatePlaying`                                      | No action.                                                                              |
| `PlaylistCreated` / `PlaylistUpdated` / `PlaylistMoved` | Add playlist path to `PendingChanges.Playlists`.                                        |
| `PlaylistDeleted`                                       | Add playlist path to `PendingChanges.DeletedPlaylists`.                                 |
| `ApplicationWindowChanged`                              | No action.                                                                              |
| `ReplayGainChanged`                                     | No action (out of scope).                                                               |

Every event handler is wrapped in `try/catch` that logs to `state.json`'s `recentErrors` ring buffer and never rethrows — a plugin exception reaching MusicBee's message loop is a crash waiting to happen.

### Flush trigger

The periodic timer fires every `syncIntervalMinutes` (default 5). Additionally, if `PendingChanges` accumulates more than 200 entries, we trigger an early flush — protects against losing a large bulk edit (e.g. "mass rate album") if the user closes MusicBee before the timer fires.

---

## Sync Logic (bidirectional)

```mermaid
sequenceDiagram
    participant MB as MusicBee Library
    participant EN as Sync Engine
    participant ST as state.json
    participant FS as Firestore

    Note over EN: Timer tick OR pending-change threshold hit

    EN->>ST: load lastSyncTime, playsAtLastSync, playlistIdMap

    rect rgba(135,206,250,0.15)
        note over EN,FS: PUSH PHASE
        EN->>MB: for each pending song: read PlayCount, Rating, LastPlayed
        EN->>EN: delta = currentPlays − playsAtLastSync (clamp ≥0)
        EN->>FS: commit batch with<br/>fieldTransforms.increment(delta)<br/>+ rating, lastPlayed, lastModified
        EN->>MB: for each pending playlist: enumerate tracks
        EN->>FS: PATCH playlists/{remoteId}<br/>{name, songs[], lastModified}
        EN->>FS: for each deleted playlist:<br/>PATCH {deletedAt: now}
        EN->>FS: history batch write<br/>{fingerprint, playedAt} per event
    end

    rect rgba(144,238,144,0.15)
        note over EN,FS: PULL PHASE
        EN->>FS: GET users/{uid}/songs (all)
        FS-->>EN: Map<fingerprint, FirestoreSongMetadata>
        loop for each song
            EN->>MB: read local (PlayCount, Rating, LastPlayed, lastModified)
            EN->>EN: resolveSongMetadata() — LWW rating, max lastPlayed, max lastModified
            alt remote.playCount > local.playCount
                EN->>MB: Library_SetFileTag PlayCount = remote.playCount
            end
            alt rating changed
                EN->>MB: Library_SetFileTag Rating = remote.rating
            end
            EN->>ST: playsAtLastSync[fp] = remote.playCount    <!-- resolves H1 -->
        end
        EN->>MB: Library_CommitTagsToFile per changed song

        EN->>FS: GET users/{uid}/playlists (all)
        FS-->>EN: Map<remoteId, FirestorePlaylist>
        loop for each remote playlist
            alt deletedAt > 0
                EN->>MB: Playlist_DeletePlaylist(localPath)
            else
                alt remote.lastModified >= local.lastModified
                    EN->>MB: Playlist_SetFiles(localPath, remote.songs → file URLs)
                end
            end
        end
    end

    EN->>FS: PATCH users/{uid}/providers/musicbee<br/>{lastSyncTime: now, connectedAt, deviceName}
    EN->>ST: save lastSyncTime, playsAtLastSync, playlistIdMap, lastKnownPlaylists
```

### Play counts — atomic delta merge (resolves audit A1)

Every play-count push uses Firestore's REST `commit` with a `fieldTransforms.increment` operation, so two sources syncing concurrently cannot lose each other's deltas:

```csharp
var body = new FirestoreCommitRequest
{
    Writes = new[]
    {
        new Write
        {
            Transform = new DocumentTransform
            {
                Document = $"projects/{projectId}/databases/(default)/documents/users/{uid}/songs/{fp}",
                FieldTransforms = new[]
                {
                    new FieldTransform
                    {
                        FieldPath = "playCount",
                        Increment = new IntegerValue { IntegerValue = delta.ToString() }
                    }
                }
            }
        },
        new Write
        {
            Update = new Document
            {
                Name = $"projects/{projectId}/databases/(default)/documents/users/{uid}/songs/{fp}",
                Fields = new Dictionary<string, FirestoreValue>
                {
                    ["rating"]       = FirestoreValue.Integer(rating),
                    ["lastPlayed"]   = FirestoreValue.Integer(lastPlayedMs),
                    ["lastModified"] = FirestoreValue.Integer(lastModifiedMs),
                }
            },
            UpdateMask = new DocumentMask { FieldPaths = new[] { "rating", "lastPlayed", "lastModified" } }
        }
    }
}
```

The two writes go in the same `commit` — atomic by Firestore semantics. After a successful commit the local `playsAtLastSync[fp]` is advanced to `currentPlays`.

### Pull-side `playsAtLastSync` refresh (resolves audit H1)

After the pull phase reads the new `remote.playCount`, `playsAtLastSync[fp]` is set to the pulled value — not to the pre-pull local value. Without this, the **next** push computes `delta = currentPlays − preRemotePlays`, which double-counts everything the pull just brought in. The flowchart above marks this write explicitly.

### Negative delta (resolves parent plan open question #1)

Clamp to 0. Rationale: play counts are semantically monotonic; the one legitimate case for negative (user manually resetting a count in MusicBee) is rare, destructive on other devices, and better modeled as an explicit action than as an implicit decrement. `settings.clampNegativeDeltas` defaults to `true`; power users can flip it off.

### History (resolves audit H4)

**Push:** every `PlayCountersChanged` captures `DateTime.UtcNow.ToUnixTimeMilliseconds()` and appends to an in-memory history queue. On sync, the queue is flushed as a single Firestore batch (`batch.set(historyRef, {fingerprint, playedAt})` per event). Events survive plugin restart via a `pendingHistory` array in `state.json`.

**Pull:** no-op into MusicBee. MusicBee has no documented write API for inserting historical play events — `PlayCount` and `LastPlayed` are the closest fields, and we already update those during the song pull. Remote history events from Android are still stored in Firestore and surface in the Android history view; they just don't round-trip back into MusicBee's view. Documented as a known limitation.

---

## Rating Mapping

| SyncPlayer `Rating` | MusicBee `Rating` (half-star units: 0–10) | Firestore `rating` field |
|---------------------|-------------------------------------------|--------------------------|
| NONE                | 0                                         | 0                        |
| POOR                | 2 (1 star)                                | 1                        |
| FAIR                | 4 (2 stars)                               | 2                        |
| GOOD                | 6 (3 stars)                               | 3                        |
| GREAT               | 8 (4 stars)                               | 4                        |
| EXCELLENT           | 10 (5 stars)                              | 5                        |

**MusicBee quirk:** ratings are stored as *half-stars* in the range 0–10 via `Library_SetFileTag(url, MetaDataType.Rating, value)`. Values 1/3/5/7/9 (half-stars) are valid in MusicBee; SyncPlayer's `Rating` enum is full-stars only. On pull into MusicBee we always write even values. On push from MusicBee, half-star ratings round **down** to the nearest full star (user chose half-star precision on the desktop; we keep the cross-device view conservative rather than optimistic). Documented in the preferences UI.

LWW on `lastModified` is the sole conflict rule for ratings — unchanged from the existing Android↔Android `ConflictResolver.resolveSongMetadata` logic. Tie goes to local (matches audit M1 in the parent plan).

---

## Playlist ID Mapping (resolves audit H5)

MusicBee playlists are identified by file path (e.g. `\Imported Playlists\Chill.m3u`). Firestore playlists have auto-generated IDs (`remoteId`). We persist the mapping:

```json
{
  "playlistIdMap": {
    "\\Imported Playlists\\Chill.m3u":  "7fK2hA3x...",
    "\\Auto\\Most Recently Added.auto": "wPd9s1Zq..."
  }
}
```

**First sync of a new MusicBee playlist:** POST creates the Firestore doc, returns an auto-ID, we cache it.
**First sync of a new Firestore playlist (created in SyncPlayer, pulling down):** we create a new MusicBee playlist via `Playlist_CreatePlaylist(folder, name, files)` and record the `remoteId → returnedPath` mapping.
**Renames:** MusicBee-side rename changes the path (file-system-level operation). Detected by cross-referencing: if a path we had in `lastKnownPlaylists` disappears and a new path appears with the same track list and a `lastModified` close to the disappearance, treat as rename rather than delete+create. This heuristic is imperfect — corner case documented in Known Limitations.

---

## Soft-delete Detection (resolves audit H6)

MusicBee doesn't send a cross-session "this playlist existed last time and doesn't now" signal; we track it ourselves.

**MusicBee → Firestore (local delete):**
```csharp
var lastKnown = state.LastKnownPlaylists;
var current   = mbApi.Playlist_QueryPlaylists().Select(p => p.Path).ToHashSet();
var removed   = lastKnown.Except(current);
foreach (var path in removed)
{
    if (!playlistIdMap.TryGetValue(path, out var remoteId)) continue;
    await firestore.PatchDocAsync(
        $"users/{uid}/playlists/{remoteId}",
        new { deletedAt = nowMs, lastModified = nowMs });
    playlistIdMap.Remove(path);
}
state.LastKnownPlaylists = current.ToArray();
```

**Firestore → MusicBee (remote soft-delete):** during the pull phase, a playlist with `deletedAt > 0` whose `remoteId` appears in `playlistIdMap` triggers `Playlist_DeletePlaylist(localPath)` and the mapping entry is removed. If `Playlist_DeletePlaylist` fails (user has the playlist open? unlikely), we log and retry next sync.

**Edge case — empty query result:** if `Playlist_QueryPlaylists` returns empty (transient MusicBee state mid-rescan), the diff would wipe every Firestore playlist. Mitigation: require a **second consecutive empty query** before treating emptiness as real. Same empty-response guard used by the YTM extension.

---

## Storage Schema (plugin-side)

```json5
// config.json (slow-moving)
{
  "schemaVersion": 1,
  "auth": { /* see Auth section */ },
  "settings": {
    "syncIntervalMinutes": 5,
    "autoSyncEnabled": true,
    "pushHistoryEvents": true,
    "clampNegativeDeltas": true
  }
}

// state.json (rapidly-mutating; separate file to avoid config churn)
{
  "lastSyncTime": 1739989200000,
  "playsAtLastSync": { "a1b2c3d4e5f60718": 27, "ff00aa22bb33cc44": 3 },
  "playlistIdMap":   { "\\Imported\\Chill.m3u": "7fK2hA3x..." },
  "lastKnownPlaylists": ["\\Imported\\Chill.m3u", "\\Auto\\Recent.auto"],
  "pendingHistory": [
    { "fingerprint": "a1b2c3d4e5f60718", "playedAt": 1739989123000 }
  ],
  "recentErrors": [
    { "at": 1739989100000, "code": "firestore_429", "message": "..." }
  ]
}
```

All writes go through a single `StateStore.UpdateAsync(Func<State, State>)` that:
1. Takes a per-file lock (Windows mutex scoped to plugin instance).
2. Reads the current file.
3. Applies the mutator.
4. Writes atomically (`File.WriteAllText` to `state.json.tmp`, then `File.Replace` onto `state.json`).

Atomic-via-rename prevents torn writes if MusicBee is killed mid-save.

---

## Plugin UI

MusicBee's Preferences panel dispatches to our `Configure(IntPtr panelHandle)`. We return a WinForms `UserControl` with these sections:

```
┌─────────────────────────────────────────────────────┐
│ ● Connected — jean@example.com                      │
│ Last sync: 3 min ago     Next sync: in 2 min        │
│ [ Sync now ]   [ Disconnect ]                       │
│ ───────────────────────────────────────────────     │
│ Sync interval:  [ 5 min ▾ ]  (1 / 5 / 15 / 60)     │
│ ☑ Push listening history                            │
│ ☑ Clamp negative play-count deltas (recommended)    │
│ ───────────────────────────────────────────────     │
│ Stats                                               │
│   Songs synced:     14,208                          │
│   Playlists synced: 42                              │
│   Unresolved:       37  [ view list ]              │
│ ───────────────────────────────────────────────     │
│ Diagnostics                                         │
│   [ Copy debug log ]  [ Check for updates ]        │
│   Version: 1.0.0    Schema: v1                     │
└─────────────────────────────────────────────────────┘
```

States for the top block: `SignedOut`, `DeviceCodePending` (shows the verification URL + code prominently), `Syncing`, `IdleSuccess`, `IdleError`.

Unresolved list: scrollable dialog showing `Title — Artist (Album)` for every library track whose fingerprint didn't match any Firestore doc on last sync. Informational; helps users hunt down tag-mismatch problems.

---

## Android Settings Integration

Same pattern as the YTM row. The Android Settings screen reads `users/{uid}/providers/musicbee` and renders:

| Field        | Source                                                             |
|--------------|--------------------------------------------------------------------|
| Connection   | doc exists → Connected                                             |
| Last sync    | `lastSyncTime` → relative time                                     |
| Device label | `providers/musicbee.deviceName` — optional; defaults to "MusicBee" |

Android has no per-sync action for MusicBee (no "sync MusicBee from Android" button — that's the plugin's job). Settings is read-only for this row.

---

## Packaging & Distribution

- **Location:** `musicbee-plugin/` subdirectory of the SyncPlayer monorepo
- **Artifact:** `mb_SyncPlayer.dll` + `README.txt` + `LICENSE.txt`, zipped.
- **File prefix:** `mb_` is required — MusicBee only loads DLLs matching `mb_*.dll` from its Plugins folder.
- **CI:** GitHub Actions → `dotnet build -c Release`, `dotnet test`, zip, attach to release.
- **Install instructions (in README):** extract zip contents to `%AppData%\MusicBee\Plugins\`, restart MusicBee, open Preferences → Plugins → SyncPlayer, click Connect.
- **Updates:** the preferences panel hits GitHub Releases API, compares versions, shows a banner when a new release is available. Manual DLL replacement.

---

## Testing Strategy

### Unit (xUnit)

- **`SongFingerprint.Compute`** — must pass every vector in shared `fingerprint-vectors.json`.
- **Delta computation** — `(currentPlays, playsAtLastSync) → delta`, with negative clamp on/off branches.
- **Conflict resolution** — port of Kotlin `ConflictResolverTest.kt` test cases to C#, same expectations.
- **Rating mapping** — full-star ↔ half-star round-trips, edge cases (negative values rejected, values >10 clamped).
- **Playlist ID mapping** — first-sync allocation, subsequent-sync reuse, delete path removes mapping.
- **Soft-delete diff** — no-op on empty current set (mitigation), correct delta on shrinking set.
- **Rename heuristic** — disappear+appear with matching track list is treated as rename, not delete+create.

### Integration (Firestore emulator via Docker)

- REST wrapper exercised against a real Firestore emulator: `GET`, `PATCH`, `commit` with `fieldTransforms.increment`, `runQuery`.
- Atomic-increment race test: two concurrent client tasks push increments; final value matches sum.
- Auth simulated with a pre-minted ID token scoped to a test project (the emulator accepts stub tokens).

### Manual verification (before release)

- Fresh install → Connect (device flow) → Sync now → verify `providers/musicbee` in Firestore.
- Play a track in MusicBee → verify `playCount` increments in Firestore and `history/{autoId}` appears.
- Rate a song 4 stars in MusicBee → sync → verify `rating=4`, `lastModified` updated.
- Rate a song 5 stars in SyncPlayer → sync MusicBee → verify MusicBee now shows 5 stars.
- Create a playlist in MusicBee → sync → verify playlist in Firestore → verify SyncPlayer (Android) sees it.
- Delete that playlist in MusicBee → sync → verify `deletedAt > 0` in Firestore → verify SyncPlayer hides it.
- Delete a playlist in SyncPlayer → sync MusicBee → verify playlist gone from MusicBee.
- Disconnect → Connect again → verify no duplicate Firestore docs created.
- Concurrent play: play the same song on Android and MusicBee within 30 seconds of each other; verify final `playCount` is the sum of both increments (atomic-increment guarantee).

---

## Phased Rollout

- **Phase 1a — Scaffolding (week 1):** `.csproj`, manifest, `Plugin.Initialise` + `Close` skeleton, Preferences panel stub. Exit: DLL loads in MusicBee, preferences panel renders placeholder text.
- **Phase 1b — Auth (week 2):** device flow + `signInWithIdp` + token refresh. Exit: Connect button writes `providers/musicbee` to Firestore.
- **Phase 1c — Push (week 3):** event hooks, pending-changes set, play-count delta merge with atomic `fieldTransforms.increment`, rating push, history batch push. Exit: playing a song in MusicBee increments the Firestore `playCount`.
- **Phase 1d — Pull + bidirectional (week 4):** pull all songs, resolve conflicts, write back to MusicBee tags. Pull all playlists, reconcile, write back via `Playlist_*` API. Exit: a rating set on Android appears in MusicBee after next sync, and vice versa.
- **Phase 1e — Polish (week 5):** Preferences panel states, diagnostics, unresolved list, update check. Release `v1.0.0` on GitHub.
- **Phase 2 (future):** custom fields (mood/BPM/tempo), `lastPlayed` write-back, MusicBee-specific playlist types (smart playlists, auto-playlists) evaluated for sync-or-exclude.

---

## Tasks

### T1 — Repo bootstrap
- SDK-style `.csproj` targeting `net472`, `<LangVersion>10</LangVersion>`, `IsExternalInit.cs` polyfill.
- NuGet: `Newtonsoft.Json`, `xunit`, `xunit.runner.visualstudio`.
- GitHub Actions workflow: `dotnet build`, `dotnet test`, zip, release artifact.

### T2 — Plugin skeleton
- `Plugin` class implementing `MusicBeeApiInterface.PluginInfo` contract: `Initialise`, `ReceiveNotification`, `Configure`, `Close`, `Uninstall`.
- Every entry point wrapped in `try/catch` that never rethrows.
- `PluginStartup` bootstraps the sync engine.

### T3 — Fingerprint port + conformance
- `Core/SongFingerprint.cs` implementing the spec.
- `Core/Tests/SongFingerprintTests.cs` consuming `fingerprint-vectors.json`.

### T4 — Firestore REST client
- `Firestore/FirestoreClient.cs`: `GetDocAsync`, `PatchDocAsync`, `CommitAsync` (with `fieldTransforms` for A1), `RunQueryAsync`, `BatchCreateHistoryAsync`.
- Auth header injection, 401 refresh with single retry.
- Unit tests against `msw`-equivalent (`WireMock.Net`) + integration tests against Firestore emulator.

### T5 — Auth module
- `Auth/DeviceFlow.cs`: device-code request, user-code display, polling with backoff.
- `Auth/FirebaseAuth.cs`: `SignInWithIdp`, refresh, persistent token state.
- Unit tests (mocked HTTP); manual smoke for the device-flow UX.

### T6 — Event model + pending changes
- `Sync/PendingChanges.cs` — thread-safe set of song URLs, playlist paths, deleted playlist paths.
- `ReceiveNotification` dispatch wired up.
- In-memory history queue with `state.json` persistence.

### T7 — Sync engine
- `Sync/SyncEngine.cs`: timer + flush-on-threshold; push phase; pull phase (including `playsAtLastSync` update — H1); soft-delete reconciliation (H6); `providers/musicbee` write.
- Unit tests for each phase with mocked Firestore + mocked MusicBee API.

### T8 — Rating + playlist mapping
- `Sync/RatingMap.cs`: star ↔ `Rating` conversions.
- `Sync/PlaylistIdMap.cs`: persistent map + rename heuristic (H5).

### T9 — Preferences UI
- `UI/PreferencesView.cs` WinForms control with all states.
- Device-code prominent display during Authing.
- Diagnostics: recent errors, unresolved list, copy debug log.

### T10 — Android Settings row
- `ProviderStatusCard(providerId = "musicbee")` composable.
- Reuses the same composable as the YTM row with different strings.

### T11 — Release packaging
- GitHub Release workflow: version bump → build → zip → attach → publish.
- Preferences "check for updates" button queries Releases API.

---

## Open Questions

1. **Smart playlists and auto-playlists.** MusicBee has dynamic playlists (`.mbp` / `.auto`) whose content is computed from rules, not a static track list. Do we push them as snapshot playlists (loses the "dynamic" nature on the Android side but keeps the content consistent)? Or skip them entirely? Lean toward **snapshot on push, don't pull rules** for phase 1; revisit in phase 2 if users request.

2. **Custom fields (mood, tempo, BPM, custom tags 1–16).** Parent plan excludes these. A schema escape hatch (`custom: { ... }` sub-object in `songs/{fp}`) is cheap to add now and avoids a migration later. Defer the *use* but propose adding the *field* to the Firestore schema. Needs a brief follow-up with parent plan.

3. **`Library_CommitTagsToFile` policy.** After a pull that updates tags, should we commit immediately (writes to the audio file on disk) or rely on MusicBee's own deferred commit? Immediate is user-visible; deferred is less disk churn. Lean toward **immediate for rating, deferred for playCount** (rating is user-facing; playCount is internal).

4. **Device flow vs. loopback on modern Windows.** Windows 11 has much better firewall defaults for transient localhost listeners than Windows 10 did. Worth revisiting loopback after Phase 1 ships? Low priority.

5. **Per-device `deviceName` in `providers/musicbee`.** If a user runs MusicBee on two machines with the same Google account, do they appear as one provider or two? Current design is one (collection-level state is shared). Revisit after first multi-machine user.

6. **Plugin telemetry.** Zero telemetry in Phase 1. Future: opt-in "send error reports" that posts `recentErrors` to a Firestore `diagnostics/` collection? Explicit consent required.

---

## Known Limitations (Phase 1)

- **Pulled history doesn't round-trip to MusicBee.** Plays from other sources increment `playCount` and update `lastPlayed` on the MusicBee song tag, but the granular per-play timestamps in Firestore `history/` are not surfaced inside MusicBee (no write API for that). Android retains the full cross-source history.
- **Half-star ratings round down on push.** MusicBee users who rate at 0.5-star granularity will see their ratings appear at the lower full-star value on Android. Documented in the preferences UI.
- **Rename heuristic is imperfect.** A rapid delete + create of an identical-content playlist within one sync cycle may be misidentified as a rename (rare). Observable symptom: `deletedAt > 0` not set; new playlist entry not created. Documented.
- **Smart playlists push as snapshots.** Dynamic rules don't cross the sync boundary; Android sees the current computed track list as of the last sync.
- **No cross-library write coordination.** Two MusicBee instances signed into the same Google account sharing one library folder will race each other on pushes. Atomic increments prevent play-count loss, but simultaneous playlist edits still last-write-wins.
- **Firestore 1 MB document limit.** A playlist with thousands of tracks hits the playlist-doc size ceiling. Already a theoretical limit on Android; becomes more likely with MusicBee's larger-library user base. Phase 2 may need playlist-track sharding.
- **The fingerprint collision edge case** carries over: two distinctly-authored tracks with identical `title|artist|album|durationBucket` share a fingerprint. Inherent to the algorithm.

---

## References

- Parent plan: [[sync-providers-plan]]
- Sibling plan: [[ytm-extension-plan]]
- Fingerprint source: `app/src/main/java/com/jpishimwe/syncplayer/data/sync/SongFingerprint.kt`
- Conflict rules: `app/src/main/java/com/jpishimwe/syncplayer/data/sync/ConflictResolver.kt`
- Firestore schema: `app/src/main/java/com/jpishimwe/syncplayer/data/sync/FirestoreModels.kt`
- Firestore REST `commit` + `fieldTransforms.increment`: https://firebase.google.com/docs/firestore/reference/rest/v1/projects.databases.documents/commit
- Google OAuth Device Flow (Limited-Input Devices): https://developers.google.com/identity/protocols/oauth2/limited-input-device
- `signInWithIdp`: https://firebase.google.com/docs/reference/rest/auth#section-sign-in-with-oauth-credential
- MusicBee API reference: the canonical source is `Plugin.cs` in the MusicBee community plugin template — track the version we port against in `musicbee-plugin/README.md`.

---

## Audit Notes (for brainstorm)

Findings from auditing this plan against the parent plan, the Kotlin source (`SongFingerprint.kt`, `ConflictResolver.kt`, `FirestoreModels.kt`), Firestore REST semantics, and the .NET Framework 4.7.2 BCL. Resolve before finalising Tasks.

### Critical — correctness / factual

**C1. `SocketsHttpHandler` doesn't exist on .NET Framework.**
The HTTP section claims "A single shared `HttpClient` (with `SocketsHttpHandler` under 4.7.2's backing)". `SocketsHttpHandler` is a .NET Core 2.1+ type; on .NET Framework 4.7.2 the default inner handler is `HttpClientHandler` backed by `HttpWebRequest`. Fix the wording. No behaviour change needed — `HttpClient` singleton is still the right call — but the stated mechanism is wrong and will confuse the implementer.

**C2. `PlayCountersChanged` is too broad to use as the history trigger.**
Plan says "every `PlayCountersChanged` captures `DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()` and appends to an in-memory history queue." The notification fires on **any** change to play count, skip count, or last-played — including user tag edits, scrobble-plugin adjustments, and bulk library operations. A "Reset Play Counts" action would emit thousands of fake `history/{autoId}` events. Fix: derive history events from `TrackChanged` + a "played ≥ 50% or ≥ 4 min" gate (the standard scrobble heuristic), and keep `PlayCountersChanged` purely as a push trigger.

**C3. Plugin reacts to its own pull-back writes → self-push storm.**
`Library_SetFileTag(url, Rating, ...)` fires `RatingChanged` back to all loaded plugins, including ours. Without suppression, every pull that writes back a rating immediately re-queues that song in `PendingChanges`, which pushes the same value to Firestore on the next cycle. Idempotent but wasteful (2× Firestore writes per pulled change) and complicates debugging. Fix: maintain an `inFlightWrites: HashSet<string>` of URLs the sync engine is currently writing, consulted inside `ReceiveNotification` to drop echoes for a short window.

### High — blocks implementation

**H1. MusicBee rating scale is asserted with more confidence than it deserves.**
Rating Mapping section claims `MusicBee Rating (half-star units: 0–10)` as ground truth. The MusicBee API exposes ratings via `Library_GetFileTag(url, MetaDataType.Rating)` as a **string** ("3", "3.5") and some community plugins describe the internal storage as 0–100 (percent). Before implementing the rating writer, port-author must verify against a real MusicBee install and update the mapping table. Misrepresenting the scale corrupts ratings across the entire library — not a silent failure.

**H2. Playlist ID mapping is path-keyed and the rename heuristic is fuzzy.**
Storing `playlistIdMap` as `{ path → remoteId }` means any user-initiated directory reorganisation invalidates every entry. The rename heuristic ("disappear + appear with same track list") is O(n²) across the diff set and fails on rename-with-edit. Options:
- Use the playlist's first-track fingerprint + track count + rough name-similarity as a secondary key for identity.
- Store an inverse map `{ remoteId → path }` and, on disappear, search for a playlist whose current contents most closely match the last-known contents of `remoteId`.
- Accept the limitation and document it loudly (duplicate Firestore playlists after reorg).
Needs a decision before T8.

**H3. `deletedAt` semantics contradict the Firestore model.**
`FirestoreModels.kt:31` defines `val deletedAt: Long? = null`. The plan consistently uses `deletedAt > 0` as the "is deleted" predicate (treating 0 as active) — which only works if the field is non-nullable or we manually coerce `null → 0`. Parent plan has the same ambiguity. Pick one and thread it through both plans: either (a) change the schema to non-nullable with default 0, or (b) everywhere the plan says `deletedAt > 0` write `deletedAt != null && deletedAt > 0`. Current `SyncRepositoryImpl.pushPlaylist` passes the nullable straight through, so pulls on external providers will deserialise it as `null` for active playlists — `deletedAt > 0` in C# will `NullReferenceException` unless explicitly null-checked.

**H4. Error-handling policy is unspecified.**
The plan says "log and retry next sync" for playlist delete failures, but there's no global policy for:
- **401 after refresh** — token revoked; must transition to `SignedOut` and surface in UI.
- **403** — security rules rejected the write (e.g., `uid` mismatch). Permanent until reconnect; shouldn't retry.
- **429** — Firestore rate limit. Needs exponential backoff + jitter, not blind retry.
- **5xx** — transient; retry with backoff.
- **Network offline** — defer silently, no error surface.
Classify these explicitly and wire them into the "recent errors" ring buffer with distinct codes.

**H5. No single-sync-at-a-time enforcement.**
Timer tick + pending-change-threshold flush can overlap. If the periodic tick fires while a pending-change flush is still mid-way through a 50k-song pull, both tasks mutate `state.json`, `playsAtLastSync`, and `playlistIdMap` concurrently. The JSON-file mutex serialises the **write**, but not the **compute** — they'll step on each other's `playsAtLastSync` baselines. Fix: a `SemaphoreSlim(1,1)` guarding `RunSyncCycleAsync`; the flush trigger just sets a "sync soon" flag that the next timer tick observes.

**H6. Uninstall path is underspecified.**
`Uninstall` is the only signal MusicBee gives us before a user removes the plugin. What should happen to:
- `config.json` and `state.json` — delete? Leave for reinstall?
- The refresh token — revoke against Google (`oauth2/revoke`)? Leave dormant?
- `users/{uid}/providers/musicbee` in Firestore — set `connectedAt=0`, delete the doc, or leave it?
- `playlistIdMap` — if we leave it and the user reinstalls, mappings resume, which is usually what the user wants.
Recommended default: delete nothing locally, call `oauth2/revoke`, leave the Firestore providers doc in place. Needs explicit decision.

### Medium — consistency / completeness

**M1. Cross-port locale folding needs a contract statement.**
Kotlin `String.lowercase()`, C# `ToLowerInvariant()`, and JS `String.prototype.toLowerCase()` all implement "locale-insensitive Unicode default case fold" but diverge on edge code points (e.g., Turkish dotted-I, German ß/ẞ interactions, Georgian, Armenian). The shared `fingerprint-vectors.json` is the contract of truth, but the plan treats it as a "test" rather than "specification." Reword: **the fixture is authoritative; ports match the fixture, not each other's `toLower`**. Add at least one Turkish and one German vector to the fixture explicitly.

**M2. Schema migration path is missing.**
`config.json` writes `schemaVersion: 1`. There's no design for v1 → v2 (e.g., adding the `custom` sub-object mentioned in Open Question #2). Sketch a minimal migration pattern in T1: on load, if `schemaVersion < CurrentVersion`, apply an ordered list of mutators. Cheap now, expensive later.

**M3. History-push idempotency is only resolved by the Android reader.**
If the plugin crashes between `batch.commit()` sending and the plugin side-effect clearing `pendingHistory`, next launch re-pushes the same events, creating duplicate `history/{autoId}` docs. Android dedups by `(songId, playedAt)` on read, so the user never sees dupes — but Firestore storage grows unboundedly. Options: (a) mint a deterministic doc ID from `hash(fingerprint|playedAt)` so re-push is a no-op upsert; (b) accept duplicate growth and document it. (a) is strictly better and fits the existing `history` collection without a schema change.

**M4. First-sync rate limits not addressed.**
Initial connect on a 50k-song library pushes 50k song docs. Firestore caps a single `commit` at 500 writes / 10 MB. The plan uses `commit` with `fieldTransforms.increment` but doesn't state a chunking strategy or backoff. Specify: batches of 400 writes, 500ms minimum interval between batches, exponential backoff on 429.

**M5. SmartScreen / Mark-of-the-Web friction is understated.**
Packaging section says "SmartScreen concern is minimal because users right-click → 'Unblock'". On Windows 11 22H2+, `Unblock` on the downloaded zip does not transfer to extracted files; users have to unblock `mb_SyncPlayer.dll` individually. Update the README install steps to include an explicit "unblock the DLL" instruction with a screenshot, or ship a PowerShell one-liner (`Unblock-File`).

**M6. File-based log beyond the in-memory ring buffer is missing.**
`recentErrors` is a 20-entry ring in `state.json`. For diagnosing "it stopped working three weeks ago" reports, that's not enough. Add a rolling file log at `Plugins/SyncPlayer/logs/<date>.log` with INFO-level sync summaries and ERROR-level failures, retained for 30 days. Cheap, standard, makes support tractable.

### Low — polish

**L1.** `DateTime.UtcNow.ToUnixTimeMilliseconds()` doesn't compile — the method is on `DateTimeOffset`. Use `DateTimeOffset.UtcNow.ToUnixTimeMilliseconds()` in the code snippet under the History section.

**L2.** The "200 entries" pending-changes early-flush threshold is stated without justification. Pick a number based on expected bulk-edit size (mass-rating an album ≈ 15 songs; mass-rating a genre ≈ 500). Either drop the threshold to 50 (flush frequently, cheap) or raise it to 1000 (flush rarely, one large batch). Arbitrary 200 is the worst of both.

**L3.** "Survives app idle" wording for `System.Threading.Timer` is misleading — the plugin is unloaded when MusicBee closes, so no timer runs while MusicBee is not running. Clarify: "survives MusicBee idle within a session."

**L4.** `<LangVersion>10</LangVersion>` on 4.7.2 also needs `<Nullable>enable</Nullable>` to actually exercise nullable reference types, plus a few polyfills beyond `IsExternalInit` if we use `required` members (we don't in the plan, but list the limit explicitly).

### Priority order for brainstorm

1. **C1** — wording fix, 5 minutes.
2. **C2** — design change; touches T6 and T7 task scope.
3. **C3** — implementation detail; T6 must include the `inFlightWrites` guard.
4. **H1** — verify rating scale on a real MusicBee install before T7 lands; blocks correct rating writes.
5. **H3** — coordinate with parent plan and YTM plan for `deletedAt` semantics; small code change with cross-file implications.
6. **H4** + **H5** — specify error policy and sync-cycle serialisation; shapes T7 structure.
7. **H2**, **H6** — decide before T8 and release prep respectively.
8. **M-level** — tighten during Tasks expansion.
9. **L-level** — catch during review.

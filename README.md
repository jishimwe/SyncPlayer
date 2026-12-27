<div align="center">

<img src="docs/assets/readme-banner.svg" alt="SyncPlayer" width="100%">

<p>
<img src="https://img.shields.io/badge/Android-14%2B-FF1D58?style=flat-square&labelColor=141313" alt="Android 14+">
<img src="https://img.shields.io/badge/Kotlin-2.4.10-E5E2E1?style=flat-square&labelColor=141313" alt="Kotlin 2.4.10">
<img src="https://img.shields.io/badge/Compose-Material%203-E5E2E1?style=flat-square&labelColor=141313" alt="Jetpack Compose, Material 3">
<img src="https://img.shields.io/badge/Media3-1.11.0-E5E2E1?style=flat-square&labelColor=141313" alt="Media3 1.11.0">
<img src="https://img.shields.io/badge/release-v1.2.0--2-FF1D58?style=flat-square&labelColor=141313" alt="Release v1.2.0-2">
<img src="https://img.shields.io/badge/license-PolyForm%20Noncommercial-E5E2E1?style=flat-square&labelColor=141313" alt="License: PolyForm Noncommercial 1.0.0">
</p>

**A local audio player for Android that keeps its metadata in sync.**<br>
Play counts, ratings, playlists and listening history follow you between devices — and, from Phase 8,
between players.

<p>
<img src="docs/assets/screenshots/albums.png" alt="Albums tab: a two-column grid of album covers under large lowercase tab titles" width="30%">&nbsp;
<img src="docs/assets/screenshots/album.png" alt="Album page: full-bleed cover art over the album title, artist, year and track list" width="30%">&nbsp;
<img src="docs/assets/screenshots/now-playing.png" alt="Now Playing: large cover art, track title, a five-star rating row and transport controls" width="30%">
</p>

</div>

---

## Highlights

- **Offline-first sync.** Room is the source of truth. Firestore sync matches tracks across devices
  by a content fingerprint and resolves conflicts per field: play counts take the max, ratings and
  playlists take the last write, and history is merged as a union.
- **Full playback stack.** A Media3 `MediaLibraryService` drives background playback, lock-screen
  controls, an Android Auto browse tree and a Glance home-screen widget, and restores the queue
  after process death.
- **Release engineering.** CI produces signed releases. Two R8 gates parse the release
  `mapping.txt` to prove the Firestore models and widget callbacks survive minification. Startup
  is covered by a baseline profile and a Macrobenchmark.
- **Tested.** Over 650 unit tests (JUnit 5, Turbine, MockK) and 300 instrumented tests, including
  Room schema migration tests.

## Install

Signed APKs for Android 14+ are on the
[Releases](https://github.com/jishimwe/SyncPlayer/releases) page. SyncPlayer plays music already
on the device. Sync is optional and needs a Google account.

## Scope

SyncPlayer plays audio from on-device storage. It syncs the *listening data*, never the files, and
**it does not stream** — it replaces the local player and lives alongside YouTube Music, which keeps
its streaming and discovery role. Adding a streaming path is explicitly out of scope
([decided 2026-09-06](CLAUDE.md#scope-boundary)).

## What it does

**Library** — a `MediaStore` scan reconciled into Room, so the library survives cold starts and
flight mode, refreshed by a background job rather than on every screen entry. Six-tab pivot:
History · Faves · Songs · Albums · Artists · Playlists.
Sticky A–Z letter headers, search across songs, albums and artists, sort orders, album and
artist detail screens with parallax hero art and shared-element transitions, artist portraits
fetched from Deezer.

**Playback** — Media3 ExoPlayer behind a `MediaLibraryService`: background playback, notification
and lock-screen controls, and an Android Auto browse tree. Custom audio-focus handling with 500 ms
volume fades, pause on headphone disconnect, shuffle and repeat, a queue with drag reorder /
play-next / clear, and queue, index and position restored after process death.

**Metadata** — play count (counted once the position passes `min(150s, 70%)` of a track), 5-star
ratings, an append-only listening history, and `lastPlayed` — feeding the Top Plays, Faves and
Recent views.

**Sync** — Google sign-in through Credential Manager, Cloud Firestore as the backend. Tracks are
matched across devices by a SHA-256 fingerprint of `title + artist + album + duration`. Conflicts
resolve per entity: play count max-wins, ratings and playlists last-write-wins, history a union
merge. WorkManager carries scan-and-sync every 12 hours on a network constraint, plus a pass on
foreground throttled to 30 minutes and one after playback when there is anything pending — so sync
no longer needs the app to be open. Firestore's offline persistence covers flights and dead zones.

**Playlists** — create, rename, delete, drag to reorder, add through a song picker, soft-delete so
the removal itself syncs, plus M3U import and export through the Storage Access Framework.

**Surfaces** — a Glance home-screen widget (responsive standard and tall layouts, with transport
controls and an "up next" band) and Android Auto.

## Design language

<img src="docs/assets/readme-palette.svg" alt="SyncPlayer colour tokens: accent #FF1D58, background #141313, surface container #201F1F, glass #1C1C1E, on surface #E5E2E1, outline #919095" width="100%">

**Content-forward, chrome-minimal.** Album art and artist portraits are the heroes; the chrome steps
back. **Zune-inspired** — bold type, large imagery, confident negative space. **Glass language** —
frosted overlays at layer boundaries, drawn as static blur snapshots rather than continuous GPU
effects, because performance comes first.

- **Accent is state, never decoration.** One or two accented elements per screen, reserved for the
  playing item, the active tab and active transport controls. Playing state is coded four ways —
  weight, colour, the `GraphicEq` glyph and the words "now playing" — so it survives greyscale.
- **Type**: Nunito Sans Variable. Display 32sp/800 down to Label Small 12sp/400; the active tab is
  physically *larger* than the inactive ones, not just a different colour.
- **Rhythm**: 8dp base unit, a 16dp horizontal spine, 72dp song rows, 56dp artwork thumbnails.
- **Dark only.** The light scheme exists in the token set but is undesigned and unverified.

Full spec: [`docs/features/ui-redesign/visual-design-spec.md`](docs/features/ui-redesign/visual-design-spec.md).
Screens are refined one at a time against a drawn canvas in `.design/<screen>/`, then compared on a
real device — the workflow is in
[`docs/features/screen-refinement/screen-refinement-prompt.md`](docs/features/screen-refinement/screen-refinement-prompt.md).

## Architecture

MVVM, single Activity, unidirectional state. ViewModels own `StateFlow` state; composables receive
it. Every `FooScreen()` has a `FooScreenContent()` so it can be tested without a ViewModel.

```
Compose UI  ──events──▶  ViewModel  ──▶  Repository  ──▶  Room (source of truth)
     ▲                       │                              │
     └────── StateFlow ──────┘                        SyncOrchestrator
                                                   ┌────────┴────────┐
                                          PlaybackService        Firestore
                                        (Media3 · Auto · widget)
```

```
app/src/main/java/com/jpishimwe/syncplayer/
├── ui/          # Screens, composables, ViewModels (theme, components, shared,
│                #   home, player, albumdetail, artistdetail, playlists,
│                #   settings, navigation, widget)
├── service/     # PlaybackService, MediaBrowseTree
├── data/        # Repositories; local/ (Room), m3u/, remote/, sync/
├── model/       # Song, Album, Artist, PlaybackState
├── util/        # DurationFormatter, LetterKey
└── di/          # Hilt modules

baselineprofile/ # Macrobenchmark: profile generator + StartupBenchmark
```

Details in [`docs/architecture.md`](docs/architecture.md); the view tree is mapped in
[`docs/view-tree-audit.md`](docs/view-tree-audit.md).

## Tech stack

`gradle/libs.versions.toml` is the source of truth; this table is a convenience copy.

| Layer        | Choice                                      | Version         |
|--------------|---------------------------------------------|-----------------|
| Language     | Kotlin (bundled by AGP 9)                   | 2.4.10          |
| UI           | Jetpack Compose + Material 3                | BOM 2026.12.00  |
| Playback     | Media3 — ExoPlayer, Session, MediaLibrary   | 1.11.0          |
| DI           | Hilt                                        | 2.61            |
| Database     | Room (KSP 2.3.15)                           | 2.8.5           |
| Navigation   | Navigation Compose                          | 2.10.2          |
| Images       | Coil                                        | 3.7.0           |
| Sync         | Firebase Auth + Firestore                   | BOM 35.3.0      |
| Background   | WorkManager                                 | 2.12.0          |
| Widget       | Glance                                      | 1.1.1           |
| Startup      | Baseline Profile + Macrobenchmark           | 1.5.0           |
| Lint         | ktlint Gradle plugin                        | 15.0.1          |
| Tests        | JUnit Jupiter · Turbine · MockK             | 6.1.3 · 1.2.1 · 1.14.13 |
| Build        | AGP · Gradle · Kotlin DSL + version catalog | 9.3.2 · 9.5.0   |

**SDK**: min 34 · target 36 · compile 37.1. Compatibility notes — especially the AGP 9 cascade — are in
[`docs/dependencies.md`](docs/dependencies.md).

## Building

Commands are shown for Windows (`.\gradlew.bat`); on macOS or Linux use `./gradlew` with the same tasks.

```bash
.\gradlew.bat assembleDebug              # Debug APK
.\gradlew.bat testDebugUnitTest          # Unit tests
.\gradlew.bat ktlintCheck                # Lint
.\gradlew.bat assembleDebugAndroidTest   # Compile instrumented tests
bash scripts/device-test.sh run          # Run them on the test tablet, then restore it
.\gradlew.bat --stop                     # Kill daemons (file locks)
```

The four offline gates, run before any work counts as done:

```bash
.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

**First build** needs `app/google-services.json` from your own Firebase project (gitignored) and an
SDK path in `local.properties`. **Gotcha**: `--tests` works on
`testDebugUnitTest` but not on the combined `test` task, and a filtered run is no gate: run the whole
unit suite. And a UI or animation change is not verified by any test in the suite; icons never reach
the semantics tree, so a device check is the only real gate.

CI (GitHub Actions) runs ktlint, `assembleDebug`, the baseline-profile module, unit tests,
`lintDebug`, and two R8 gates that parse the release `mapping.txt` to prove the Firestore models and
the Glance callback constructors survived minification. `main` additionally runs the instrumented
suite on an AVD and builds a release APK.

## Status

Shipped and merged unless noted. Current version `v1.2.0-2`; over 650 unit tests and 300
instrumented tests, green on CI.

| Phase | Scope                                                       | State                            |
|-------|-------------------------------------------------------------|----------------------------------|
| 1     | Library browsing — songs, albums, artists                    | ✅ Shipped                        |
| 2     | Playback, queue, audio focus, media session                  | ✅ Shipped                        |
| 3     | Album and artist detail screens                              | ✅ Shipped                        |
| 4     | Playlists                                                    | ✅ Shipped                        |
| 5     | Play counts, star ratings, listening history                 | ✅ Shipped                        |
| 6     | Cross-device sync via Firebase                               | ✅ Shipped, hardening ongoing     |
| 7     | Polish, then the 7.5 UI redesign                             | ✅ Shipped                        |
| —     | M3U import / export                                          | ✅ Shipped                        |
| —     | Background scan + sync (WorkManager)                         | ✅ Shipped                        |
| —     | State restoration across process death                       | ✅ Shipped                        |
| —     | Glance home-screen widget                                    | ✅ Shipped                        |
| —     | Android Auto browse tree                                     | ⚠️ Shipped, unverified on a head unit |
| —     | Baseline profile, startup benchmark, CI/CD                   | ✅ Shipped                        |
| 8     | External integrations — MusicBee, YouTube Music              | 🔜 Planned                        |

**Now**: hardening cross-device sync. v1.2.0 made a fresh device pull before it pushes, applies
each pull in one transaction and removes duplicate history and playlists. The remaining edge cases
are tracked as issues. Next, Phase 8 designs a `SyncProvider` plugin interface so other players
(MusicBee, YouTube Music, later Last.fm or Jellyfin) can be added without touching the core sync
logic.

The live record is [`docs/status.md`](docs/status.md). Checks still owed are in [`docs/gates/`](docs/gates/).

## Documentation

| Doc                                                            | What it covers                                  |
|-----------------------------------------------------------------|-------------------------------------------------|
| [`docs/Home.md`](docs/Home.md)                                   | Obsidian entry point: doc index + feature tracker |
| [`docs/PLAN.md`](docs/PLAN.md)                                   | Phase-by-phase project overview                 |
| [`docs/status.md`](docs/status.md)                               | Current status in full                          |
| [`docs/process.md`](docs/process.md)                             | The implementation workflow                     |
| [`docs/architecture.md`](docs/architecture.md)                   | MVVM pattern and layering                       |
| [`docs/style-guide.md`](docs/style-guide.md)                     | Project coding conventions                      |
| [`docs/coding-guidelines.md`](docs/coding-guidelines.md)         | Official Android / Compose / Kotlin guidance    |
| [`docs/dependencies.md`](docs/dependencies.md)                   | Tech stack and compatibility notes              |
| [`docs/features/`](docs/features/)                               | Per-feature plan and design docs                |
| [`CLAUDE.md`](CLAUDE.md)                                         | Conventions and instructions for Claude Code    |

## License

[PolyForm Noncommercial 1.0.0](LICENSE.md). You may read, run, modify and share the code for any
noncommercial purpose, such as personal use, study or research. Commercial use is not permitted.

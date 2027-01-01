<div align="center">

<img src="docs/assets/readme-banner.svg" alt="SyncPlayer" width="100%">

<p>
<a href="https://github.com/jishimwe/SyncPlayer/actions/workflows/ci-main.yml"><img src="https://img.shields.io/github/actions/workflow/status/jishimwe/SyncPlayer/ci-main.yml?branch=main&style=flat-square&label=CI&labelColor=141313" alt="CI status on main"></a>
<a href="https://github.com/jishimwe/SyncPlayer/releases/latest"><img src="https://img.shields.io/github/v/release/jishimwe/SyncPlayer?style=flat-square&label=release&labelColor=141313&color=FFB2B8" alt="Latest release"></a>
<img src="https://img.shields.io/badge/Android-14%2B-E5E2E1?style=flat-square&labelColor=141313" alt="Android 14+">
<img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-E5E2E1?style=flat-square&labelColor=141313" alt="Kotlin and Jetpack Compose">
<a href="LICENSE.md"><img src="https://img.shields.io/badge/license-PolyForm%20Noncommercial-E5E2E1?style=flat-square&labelColor=141313" alt="License: PolyForm Noncommercial 1.0.0"></a>
</p>

**A local music player for Android that syncs your listening data between devices.**<br>
Play counts, ratings, playlists and history follow you. The audio files stay where they are.

<p>
<img src="docs/assets/screenshots/history.jpg" alt="History tab: a collage of recent covers over the recently played songs" width="19%">
<img src="docs/assets/screenshots/faves.jpg" alt="Faves tab: a list of favourite songs, with the playing one highlighted" width="19%">
<img src="docs/assets/screenshots/songs.jpg" alt="Songs tab: songs listed under a large letter header" width="19%">
<img src="docs/assets/screenshots/albums.jpg" alt="Albums tab: a two-column grid of album covers" width="19%">
<img src="docs/assets/screenshots/artists.jpg" alt="Artists tab: a two-column grid of artist portraits" width="19%">
</p>
<p>
<img src="docs/assets/screenshots/now-playing.jpg" alt="Now Playing: large cover art, a four-star rating, the play count and transport controls" width="19%">
<img src="docs/assets/screenshots/album.jpg" alt="Album page: full-width cover art over the title, year and track list" width="19%">
<img src="docs/assets/screenshots/artist.jpg" alt="Artist page: full-width portrait over the artist name and albums" width="19%">
<img src="docs/assets/screenshots/playlist.jpg" alt="Playlist page: a collage of covers over the playlist name and songs" width="19%">
<img src="docs/assets/screenshots/history-playing.jpg" alt="History tab with the playing song at the top of the list" width="19%">
</p>

</div>

## Highlights

- **Offline-first sync.** Room is the source of truth and Firestore carries changes between devices.
  Each kind of data has its own merge rule, and tracks are matched by tags and duration, not by file path.
- **Playback beyond the app.** One Media3 `MediaLibraryService` drives background playback, the
  notification and lock screen, a home-screen widget and an Android Auto browse tree. The queue
  survives process death.
- **Measured performance.** A baseline profile cut janky frames on the first scroll after a cold
  launch from about 7% to 3% (release build, Galaxy S22 Ultra, 1,377-track library).
- **Tested.** Over 800 unit tests and 400 instrumented tests, including Room schema migrations.
- **Automated releases.** GitHub Actions builds and signs every release, and checks that the code
  R8 must not strip is still there.

## Install

Signed APKs for Android 14 and later are on the
[Releases](https://github.com/jishimwe/SyncPlayer/releases/latest) page. SyncPlayer plays the music
already on your device. Sync is optional and needs a Google account.

## Features

- **Library**: songs, albums, artists, playlists, favourites and history, with search, sorting and
  A–Z headers. Artist portraits come from Deezer.
- **Playback**: shuffle, repeat, and a queue you can reorder, add to and clear. Playback pauses when
  headphones disconnect.
- **Listening data**: five-star ratings for one song or a whole selection, play counts and a full history.
  A play counts after 70% of the track or 150 seconds, whichever comes first.
- **Playlists**: create, reorder, and import or export as M3U.
- **Widget**: transport controls and the next track, in two layouts that follow the widget's size.

SyncPlayer does not stream, by design. It replaces the local player on the phone and leaves streaming
to the apps that already do it.

## Architecture

MVVM with a single Activity. ViewModels expose `StateFlow`, and each screen has a stateless
`Content` composable that can be tested without a ViewModel.

<img src="docs/assets/readme-architecture.svg" alt="Architecture: Compose UI exchanges events and StateFlow with the ViewModels, which use the repositories. Repositories use Room and the PlaybackService, which the widget and Android Auto also control. WorkManager starts the SyncOrchestrator, which syncs Room with Firestore." width="100%">

### How sync works

A track has a different path and ID on every device, so each one is identified by a SHA-256
fingerprint of its normalised title, artist, album and duration. Duration is rounded to two seconds,
so small differences between two encodings of a track don't matter.

| Data | When two devices disagree |
|------|---------------------------|
| Play count | Every new play is its own record, so plays from all devices add up and none is counted twice |
| Rating | The latest change wins |
| Playlist | Edits merge song by song, so a song added on one device survives an edit on another |
| Listening history | Both sides are kept, without duplicates |

Three rules keep changes from getting lost:

- **Uploads are tracked by revision, not by time.** A change made while a sync is running stays
  pending until the next one.
- **Downloads follow the server's clock**, never a device's. Progress is saved in the same database
  transaction as the data, so an interrupted sync resumes where it stopped.
- **Each device writes only its own song and artist records**, so it cannot overwrite another's.

WorkManager runs a sync every 12 hours, after playback when something changed, and when the app is
opened (at most every 30 minutes).

This is the second design. The first compared timestamps and could miss a change made during a sync;
the [redesign plan](docs/features/sync/sync-redesign-plan.md) explains what was wrong and why it was
replaced. It is on `main` and will be released after a test between two real devices. Version 1.4.1
still uses the earlier layout.

### Quality checks

- **Every code pull request** runs ktlint, the unit tests and a debug build, and compiles the
  instrumented tests. An emulator runs them when the change touches code they cover. `main` also runs
  Android lint and builds a release APK.
- **R8 checks** read the release `mapping.txt` to prove that the Firestore models and widget
  callbacks survived minification, a failure that would only appear in a release build.
- **Release tags** need a commit where both CI and the instrumented tests on an emulator passed. Only
  an explicit hotfix option skips the emulator run.
- **Visual changes** are compared with their design on a real device, because the test suite cannot
  see them.

## Tech stack

| Area | Built with |
|------|------------|
| UI | Kotlin, Jetpack Compose, Material 3, Navigation Compose, Coil, Glance |
| Playback | Media3 (ExoPlayer and MediaSession) |
| Data | Room, DataStore, WorkManager |
| Sync | Firebase Auth, Cloud Firestore, Credential Manager |
| Dependency injection | Hilt |
| Tests | JUnit Jupiter, MockK, Turbine, Compose UI tests |
| Build | Gradle Kotlin DSL, version catalog, R8, baseline profiles, GitHub Actions |

Versions are in [`gradle/libs.versions.toml`](gradle/libs.versions.toml).

## Building

You need an Android SDK and your own Firebase project, with Google sign-in and Firestore enabled.
Put its `google-services.json` in `app/`, and publish [`firestore.rules`](firestore.rules) so that each
user can only reach their own data.

```bash
./gradlew assembleDebug        # Debug APK
./gradlew testDebugUnitTest    # Unit tests
./gradlew ktlintCheck          # Lint
```

On Windows, use `.\gradlew.bat`. On macOS or Linux, run `chmod +x gradlew` first.

## Status

SyncPlayer is in active development. Everything above is in the latest release, except the new sync
design. Android Auto has not been tested in a car yet, and only the dark theme is designed.

Next is releasing the new sync, then a plugin interface for syncing listening data with other players,
starting with MusicBee and YouTube Music. [`docs/status.md`](docs/status.md) has the current state.

## Documentation

| Document | What it covers |
|----------|----------------|
| [Architecture](docs/architecture.md) | Layers, patterns and package structure |
| [Process](docs/process.md) | How a change goes from an idea to `main` |
| [Features](docs/features/) | A plan before each feature, a design record after it |
| [Style guide](docs/style-guide.md) | Code conventions |
| [CLAUDE.md](CLAUDE.md) | Project instructions for Claude Code |

## License

[PolyForm Noncommercial 1.0.0](LICENSE.md). You may read, run, modify and share the code for any
noncommercial purpose, such as personal use, study or research. Commercial use is not permitted.

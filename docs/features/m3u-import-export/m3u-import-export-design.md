---
type: design
feature: m3u-import-export
status: implemented
tags:
  - type/design
  - status/implemented
  - feature/m3u-import-export
---

# M3U Import/Export — Design

See [[m3u-import-export-plan]] for scope and motivation.

## Architecture

```
UI (Compose)
  ├── PlaylistsTabScreen     → OpenDocument launcher → ImportM3u event
  └── PlaylistDetailScreen   → CreateDocument launcher → ExportM3u event
        ↓
PlaylistViewModel → PlaylistM3uTransfer
  ├── import(uri)  → parser → resolver → repository.importM3uPlaylist
  └── export(id, uri) → repository.getSongIdsForPlaylist → resolver → parser.write
        ↓
data/m3u/
  ├── M3uEntry          # data class (path, title?, durationSecs?)
  ├── M3uParser         # pure streams in / streams out
  ├── M3uSongResolver   # MediaStore lookups + path normalization
  └── M3uSafUtils       # SAF URI → filesystem base dir (best-effort)
        ↓
PlaylistRepository (Room)
  ├── importM3uPlaylist(name, songIds) : Long   # auto-suffixes duplicate names
  └── getSongIdsForPlaylist(playlistId) : List<Long>
```

## Key components

### `M3uParser`

Pure utility (no Android deps). `parse(InputStream)` handles `#EXTM3U`, `#EXTINF:<secs>,<title>` (title optional), comment lines, blank lines, BOM, and malformed durations (falls back to null). `write(OutputStream, entries)` emits extended M3U with UTF-8.

### `M3uSongResolver`

Injected via Hilt with `ContentResolver`. Exposes:
- `resolve(entries, baseDir): Result` — MediaStore lookup per entry. Primary match: `DATA = normalizedPath`. Fallback: `DISPLAY_NAME = filename` + duration tolerance of ±2 seconds.
- `getEntriesForSongIds(songIds, baseDir): List<M3uEntry>` — queries `DATA`, `DISPLAY_NAME`, `DURATION` and relativizes paths against `baseDir` when possible.

Path handling (static companion methods, tested independently):
- `normalizePath(path, baseDir)` — strips `file://`, percent-decodes, converts backslashes, joins relative paths with baseDir, collapses `./` and `../`.
- `relativizePath(absolute, baseDir)` — returns a relative path when the file lives inside `baseDir`, else returns the absolute path unchanged.

### `M3uSafUtils.deriveBaseDirectory(uri)`

Best-effort mapping from SAF URI to filesystem path. Supports `ExternalStorageProvider` document IDs of the form `primary:Music/...` → `/storage/emulated/0/Music/...`. Returns `null` for providers where a filesystem path can't be derived; in that case the parser/resolver operate on absolute paths only.

### IO dispatcher injection

`PlaylistM3uTransfer` takes `@IoDispatcher CoroutineDispatcher` (new qualifier in `di/AppModule.kt`, bound to `Dispatchers.IO` in prod). Stream IO in `import`/`export` runs on this dispatcher so tests can substitute `UnconfinedTestDispatcher()` and make the work advance synchronously under `advanceUntilIdle()`.

## UI flow

**Import (Playlists tab):**
1. Icon button in `PlaylistsActionBar` opens `ActivityResultContracts.OpenDocument()` with MIME filter: `audio/x-mpegurl`, `audio/mpegurl`, `application/x-mpegurl`, `application/vnd.apple.mpegurl`, `text/plain`, `*/*` (falls back broadly since Android MIME detection for `.m3u` is inconsistent).
2. On URI return, fires `PlaylistEvent.ImportM3u(uri)`.
3. ViewModel parses the stream, resolves entries, creates a new playlist named from the file's display name (minus extension), and updates `m3uResult: StateFlow<M3uResult?>`.
4. UI observes `m3uResult` and shows an AlertDialog (`M3uResult.Imported` with counts and the name it was saved under, `M3uResult.NothingMatched` when no song was found and no playlist made, or `M3uResult.Failed` with message).

**Export (playlist detail):**
1. Overflow icon in the header opens a DropdownMenu → "Export as M3U".
2. `ActivityResultContracts.CreateDocument("audio/x-mpegurl")` with suggested filename `{playlist-name}.m3u8`.
3. On URI return, fires `PlaylistEvent.ExportM3u(playlistId, uri)`.
4. ViewModel writes entries and emits `M3uResult.Exported(songCount)` or `Failed`.

`PlaylistEvent.DismissM3uResult` clears the state when the dialog is dismissed.

## Design decisions realized

| Decision (from plan) | Implementation |
|---|---|
| Playlist name from file | `M3uSafUtils.displayName` queries `OpenableColumns.DISPLAY_NAME`, strips extension |
| Duplicate-name auto-suffix | `PlaylistRepositoryImpl.uniquePlaylistName` appends ` (2)`, ` (3)`, … until unique among existing playlists |
| Relative export paths | `M3uSongResolver.getEntriesForSongIds` calls `relativizePath` with `baseDir` from SAF; falls back to absolute when outside baseDir |
| `.m3u8` UTF-8 on export | `M3uParser.write` writes UTF-8; `CreateDocument` uses MIME `audio/x-mpegurl` + suggested `.m3u8` suffix |
| No file-system permissions | All IO goes through `ContentResolver.openInputStream`/`openOutputStream` on SAF URIs |

## Tests

- `M3uParserTest` (11 tests) — round-trip, BOM, malformed EXTINF, comment/blank handling, write fallback to filename when title is null.
- `M3uPathNormalizationTest` (9 tests) — absolute, relative, `./`, `../`, backslash, `file://` decoding, and `relativizePath` inside/outside/null-baseDir cases.
- `PlaylistViewModelM3uTest` (7 tests) — import happy path, unreadable stream, empty file, zero resolved entries, export happy path, empty playlist, dismiss. Uses mockk'd `ContentResolver`, `M3uSongResolver`, and `Uri` with `UnconfinedTestDispatcher()` for the IO dispatcher.
- `PlaylistViewModelTest` updated to supply the new constructor args via relaxed mocks + test dispatcher.

## Files changed

**New**
- `app/src/main/java/com/jpishimwe/syncplayer/data/m3u/M3uEntry.kt`
- `app/src/main/java/com/jpishimwe/syncplayer/data/m3u/M3uParser.kt`
- `app/src/main/java/com/jpishimwe/syncplayer/data/m3u/M3uSongResolver.kt`
- `app/src/main/java/com/jpishimwe/syncplayer/data/m3u/M3uSafUtils.kt`
- `app/src/test/java/com/jpishimwe/syncplayer/data/m3u/M3uParserTest.kt`
- `app/src/test/java/com/jpishimwe/syncplayer/data/m3u/M3uPathNormalizationTest.kt`
- `app/src/test/java/com/jpishimwe/syncplayer/ui/playlists/PlaylistViewModelM3uTest.kt`

**Modified**
- `app/src/main/java/com/jpishimwe/syncplayer/di/AppModule.kt` — `@IoDispatcher` qualifier + `Dispatchers.IO` binding
- `app/src/main/java/com/jpishimwe/syncplayer/data/PlaylistRepository.kt` / `PlaylistRepositoryImpl.kt` — new import/export helpers
- `app/src/main/java/com/jpishimwe/syncplayer/ui/playlists/PlaylistEvent.kt` — `ImportM3u`, `ExportM3u`, `DismissM3uResult`
- `app/src/main/java/com/jpishimwe/syncplayer/ui/playlists/PlaylistUiState.kt` — `M3uResult` sealed interface
- `app/src/main/java/com/jpishimwe/syncplayer/ui/playlists/PlaylistViewModel.kt` — event handling, IO dispatcher injection
- `app/src/main/java/com/jpishimwe/syncplayer/ui/home/tabs/PlaylistsTabScreen.kt` — import launcher + result dialog
- `app/src/main/java/com/jpishimwe/syncplayer/ui/playlists/PlaylistDetailScreen.kt` — export launcher + overflow menu + result dialog
- `app/src/main/java/com/jpishimwe/syncplayer/ui/components/PlaylistsActionBar.kt` — optional `onImportPlaylist` action
- `app/src/main/res/values/strings.xml` — M3U-related copy
- `app/src/test/java/com/jpishimwe/syncplayer/data/FakePlaylistRepository.kt` — fake impls + tracking fields
- `app/src/test/java/com/jpishimwe/syncplayer/ui/playlists/PlaylistViewModelTest.kt` — updated constructor call

## Known limits

- Streaming URLs (`http://`, `https://`) in an M3U are treated as paths and won't resolve against MediaStore; they simply end up in the `unresolved` list. Plan explicitly excludes streaming.
- `M3uSafUtils.deriveBaseDirectory` only handles `ExternalStorageProvider` (primary volume + common SD-card IDs). Files on other providers fall back to absolute-path mode, which still imports fine but exports absolute paths.
- DISPLAY_NAME fallback on import uses ±2-second tolerance; duplicate filenames with identical durations will pick the first MediaStore row returned.

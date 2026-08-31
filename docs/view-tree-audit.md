---
type: reference
tags:
  - type/reference
  - ui/navigation
---

# View Tree Audit

Traced from `SyncPlayerApp` → `NavGraph` → every screen and child composable.

## NavGraph — Top-Level Structure

```mermaid
graph TD
    classDef route fill:#1a1a2e,stroke:#e94560,color:#eee
    classDef overlay fill:#1a1a2e,stroke:#0f3460,color:#eee
    classDef component fill:#0f3460,stroke:#53a8b6,color:#eee

    Root["SyncPlayerApp · SyncPlayerTheme"] --> NavGraph
    NavGraph["NavGraph · BoxWithConstraints<br/><small>activity-scoped: PlayerVM, LibraryVM, PlaylistVM</small>"]

    NavGraph --> NavHost["SharedTransitionLayout<br/>NavHost"]
    NavGraph --> TopOverlay["Top overlay<br/><small>Home only · hidden when sheet expanded</small>"]:::overlay
    NavGraph --> PlayerSheet["Player sheet<br/><small>graphicsLayer translateY</small>"]:::overlay
    NavGraph --> MiniPlayerOv["MiniPlayer overlay<br/><small>BottomCenter · drag-to-expand</small>"]:::overlay
    NavGraph --> NavPicker["PlaylistPickerSheet<br/><small>for AlbumDetail + ArtistDetail</small>"]:::component

    NavHost --> Home["<b>Home</b><br/><small>home</small>"]:::route
    NavHost --> AlbumDetail["<b>AlbumDetail</b><br/><small>album_detail/id/name</small>"]:::route
    NavHost --> ArtistDetail["<b>ArtistDetail</b><br/><small>artist_detail/name</small>"]:::route
    NavHost --> PlaylistDetail["<b>PlaylistDetail</b><br/><small>playlist_detail/id/name</small>"]:::route
    NavHost --> Settings["<b>Settings</b><br/><small>settings</small>"]:::route

    TopOverlay --> SearchBar["DockedSearchBarContent"]:::component
    TopOverlay --> AppBar["TopAppBarContent"]:::component
    TopOverlay --> TabRow["CustomTabRow"]:::component

    PlayerSheet --> NowPlaying["NowPlayingScreenContent"]:::component
    MiniPlayerOv --> MiniP["MiniPlayer"]:::component
```

> [!info] Legend (all diagrams)
> - **Red border** — navigation route
> - **Blue border** — overlay layer (not a route)
> - **Purple fill** — tab screen
> - **Teal border** — leaf component
> - **Red dashed border** — identified bug (see [[#Observations]])

---

## Home — Tab Pager

```mermaid
graph TD
    classDef tab fill:#16213e,stroke:#533483,color:#eee
    classDef component fill:#0f3460,stroke:#53a8b6,color:#eee

    Home["HomeScreen"] --> Perm["PermissionHandler"]
    Perm --> Content["HomeScreenContent"]
    Content --> Picker["PlaylistPickerSheet<br/><small>own pendingSongIds</small>"]:::component
    Content --> Pager["HorizontalPager<br/><small>bidirectional sync with CustomTabRow</small>"]

    Pager --> History["<b>History</b><br/>HistoryTabScreen"]:::tab
    Pager --> Fav["<b>Favorites</b><br/>FavoriteTabScreen"]:::tab
    Pager --> Songs["<b>Songs</b><br/>SongsTabScreen"]:::tab
    Pager --> Albums["<b>Albums</b><br/>AlbumsTabScreen"]:::tab
    Pager --> Artists["<b>Artists</b><br/>ArtistsTabScreen"]:::tab
    Pager --> Playlists["<b>Playlists</b><br/>PlaylistsTabScreen"]:::tab
```

### Tab Children

```mermaid
graph LR
    classDef component fill:#0f3460,stroke:#53a8b6,color:#eee

    subgraph History
        H1["CollapsibleSection<br/>SongItem[]"]:::component
        H2["CollapsibleSection<br/>AlbumGridItem[]"]:::component
        H3["CollapsibleSection<br/>ArtistItem[]"]:::component
    end

    subgraph Favorites
        F1["SortFilterBar"]:::component
        F2["SongItem[]"]:::component
    end

    subgraph Songs
        S1["SortFilterBar"]:::component
        S2["SongItem[]"]:::component
        S3["AlphabeticalIndexSidebar"]:::component
    end

    subgraph Albums
        A1["SortFilterBar"]:::component
        A2["AlbumGridItem[]<br/><small>shared element</small>"]:::component
    end

    subgraph Artists
        Ar1["SortFilterBar"]:::component
        Ar2["ArtistItem[]<br/><small>shared element</small>"]:::component
    end

    subgraph Playlists
        P1["PlaylistsActionBar"]:::component
        P2["PlaylistItem[]<br/>PlaylistCollage"]:::component
    end
```

---

## AlbumDetail — Layered Box

```mermaid
graph TD
    classDef component fill:#0f3460,stroke:#53a8b6,color:#eee

    Screen["AlbumDetailScreen"] --> Content["AlbumDetailScreenContent<br/><small>Box · statusBarsPadding</small>"]

    Content --> L0["L0: BlurredBackground"]:::component
    Content --> L1["L1: DetailHeroImage<br/><small>parallax · shared element</small>"]:::component
    Content --> L2["L2: LazyColumn<br/><small>frosted glass panel</small>"]
    Content --> L3["L3: AlbumDetailTopBar<br/><small>back · name · artist · overflow</small>"]:::component

    L2 --> Lip1["stickyHeader: glass lip"]:::component
    L2 --> Action["stickyHeader: AlbumActionBar<br/><small>shuffle + play all</small>"]:::component
    L2 --> SongItems["SongItem[]<br/><small>PlayNext · Queue · Playlist · GoToArtist</small>"]:::component
    L2 --> Lip2["glass lip bottom"]:::component
```

---

## ArtistDetail — Layered Box with Sub-Tabs

```mermaid
graph TD
    classDef component fill:#0f3460,stroke:#53a8b6,color:#eee
    classDef bug fill:#1a1a2e,stroke:#e94560,color:#e94560,stroke-dasharray: 5 5

    Screen["ArtistDetailScreen"] --> Content["ArtistDetailScreenContent<br/><small>Box · statusBarsPadding</small>"]

    Content --> L0["L0: BlurredBackground"]:::component
    Content --> L1["L1: DetailHeroImage<br/><small>parallax · shared element</small>"]:::component
    Content --> L2["L2: LazyColumn<br/><small>panel border drawing</small>"]
    Content --> L3["L3: ArtistDetailTopBar<br/><small>back · name · counts · overflow</small>"]:::component

    L2 --> Lip["stickyHeader: glass lip +<br/>ArtistSubTabHeader<br/><small>Songs | Albums</small>"]:::component
    L2 --> SongItems["Songs sub-tab: SongItem[]<br/><small>GoToAlbum navigates (DEF-1 fixed)</small>"]:::component
    L2 --> AlbumItems["Albums sub-tab: AlbumGridItem[]<br/><small>click navigates (DEF-1 fixed)</small>"]:::component
    L2 --> Lip2["glass lip bottom"]:::component
```

---

## PlaylistDetail

```mermaid
graph TD
    classDef component fill:#0f3460,stroke:#53a8b6,color:#eee

    Screen["PlaylistDetailScreen"] --> Content["PlaylistDetailScreenContent<br/><small>Box · statusBarsPadding</small>"]

    Content --> Bg["BlurredBackground"]:::component
    Content --> Col["Column"]
    Content --> Header["Pinned header Row"]
    Content --> PickerSheet["SongPickerSheet<br/><small>modal on add tap</small>"]:::component

    Col --> Action["PlaylistActionBar<br/><small>count · duration · shuffle · play all</small>"]:::component
    Col --> List["LazyColumn reorderable<br/>ReorderableItem > SongItem"]:::component

    Header --> Back["FrostedGlassPill: back"]:::component
    Header --> Name["FrostedGlassPill: name + meta"]:::component
    Header --> Add["FrostedGlassPill: add songs"]:::component
```

---

## Settings

```mermaid
graph TD
    classDef component fill:#0f3460,stroke:#53a8b6,color:#eee
    classDef bug fill:#1a1a2e,stroke:#e94560,color:#e94560,stroke-dasharray: 5 5

    Screen["SettingsScreen"] --> Content["SettingsScreenContent<br/><small>Scaffold</small>"]

    Content --> TopBar["TopAppBar: Settings<br/><small>no back button</small>"]:::bug
    Content --> List["LazyColumn"]

    List --> Account["ListItem: account<br/><small>sign in / sign out</small>"]:::component
    List --> Divider["HorizontalDivider"]:::component
    List --> Sync["SyncStatusCard<br/><small>no idle sync button</small>"]:::bug
```

---

## NowPlaying — Player Sheet Overlay

```mermaid
graph TD
    classDef component fill:#0f3460,stroke:#53a8b6,color:#eee

    Sheet["Player sheet panel<br/><small>graphicsLayer translateY · cornerRadius</small>"]
    Sheet --> NP["NowPlayingScreenContent"]

    NP --> Bg["BlurredBackground"]:::component
    NP --> Art["AnimatedContent: album art<br/><small>horizontal slide on skip</small>"]:::component
    NP --> Meta["Song title · artist · album"]:::component
    NP --> Seek["SeekBar"]:::component
    NP --> Controls["PlayerControls<br/><small>skip · play/pause · repeat<br/>shuffle · favorite · rating</small>"]:::component
    NP --> Queue["QueueSheet<br/><small>reorderable + clear</small>"]:::component
```

## Observations

1. ~~**ArtistDetail → AlbumDetail navigation not wired.** `ArtistDetailScreen` accepts `onNavigateToAlbumDetail` but `NavGraph` does not pass it (line 204-211). The parameter defaults to `{ _, _ -> }`. Tapping an album in the ArtistDetail albums sub-tab navigates nowhere. The "Go to Album" song menu action in the songs sub-tab also calls `onAlbumClick` which maps to this same no-op.~~ **Fixed** (DEF-1, issue #24): `NavGraph` now passes a real lambda navigating to `Screen.AlbumDetail`, and the no-op default was removed so an omission is a compile error. `ArtistDetailScreenContentTest` covers both the album row and the "Go to album" menu action.

2. **Duplicate PlaylistPickerSheet instances.** Both `NavGraph` (line 360) and `HomeScreen` (line 205) maintain independent `pendingSongIds` state and render their own `PlaylistPickerSheet`. NavGraph's instance handles AlbumDetail and ArtistDetail; HomeScreen's handles tabs. This works correctly but is a subtle duplication — two independent state holders for the same UX concept.

3. **Commented-out code.** `HomeScreen` has commented-out `PullToRefreshBox` (lines 333-337, 438) and a commented-out `onNavigateToNowPlaying()` call (line 132). `ArtistDetailScreen` has a commented-out `stickyHeader("subtabs")` block (lines 315-330).

4. **Inconsistent now-playing navigation on song click.** AlbumDetail, ArtistDetail, and PlaylistDetail all call `onNavigateToNowPlaying()` after `PlayerEvent.PlaySongs`. HomeScreen does not (line 132 is commented out) — songs play in-place and the MiniPlayer shows at the bottom instead.

5. **Settings screen has no explicit back button.** `SettingsScreen` uses `Scaffold` with `TopAppBar(title = "Settings")` but no navigation icon. Users rely solely on the system back gesture.

6. **SyncStatusCard sync button only visible during active sync.** The "Sync now" `IconButton` in `SyncStatusCard` (SettingsScreenContent line 112-115) only renders when `syncStatus is SyncStatus.Syncing`. When idle or after a successful sync, there is no manual sync trigger. The retry `TextButton` only appears on error.
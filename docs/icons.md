---
type: reference
tags:
  - type/reference
---

# Icons Reference

All icons used in the project, sourced directly from the codebase. Grouped by origin.

---

## Material Icons (Compose)

### Icons.Default / Icons.Filled

`Icons.Default` is an alias for `Icons.Filled`. Both are listed here under their canonical name.

| Icon                                   | Used in                                                                                                                                                                    |
|----------------------------------------|----------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| `Icons.Default.Add`                    | `PlaylistDetailScreen`, `PlaylistsScreenContent`, `PlaylistPickerSheet`                                                                                                    |
| `Icons.Default.Album`                  | `AlbumItem` (fallback), `SongListItem` (error painter)                                                                                                                     |
| `Icons.Default.Delete`                 | `PlaylistSongItem`, `QueueSheet`, `SongListItem`                                                                                                                           |
| `Icons.Default.DragHandle`             | `PlaylistSongItem`                                                                                                                                                         |
| `Icons.Default.DragIndicator`          | `SongListItem`                                                                                                                                                             |
| `Icons.Default.ExpandMore`             | `CollapsibleSection`                                                                                                                                                       |
| `Icons.Default.Favorite`               | `NowPlayingComponents` (favorite toggle — active state)                                                                                                                    |
| `Icons.Default.FavoriteBorder`         | `NowPlayingComponents` (favorite toggle — inactive state)                                                                                                                  |
| `Icons.Default.KeyboardArrowDown`      | `PlaylistDetailScreen`, `DetailTopBar`, `NowPlayingScreenContent`, `QueueSheet`                                                                                            |
| `Icons.Default.MoreVert`               | `AlbumItem`, `ArtistItem`, `DetailTopBar`, `PlaylistsScreenContent`                                                                                                        |
| `Icons.Default.MusicNote`              | `NowPlayingWidgetPreview`, `PlaylistCollage`, `SongListItem` (error state)                                                                                                 |
| `Icons.Default.Pause`                  | `AlbumItem`, `ArtistItem`, `NowPlayingWidgetPreview`, `MiniPlayer`, `PlayerControls`                                                                                       |
| `Icons.Default.Person`                 | `CircularArtistImage` (fallback)                                                                                                                                           |
| `Icons.Default.PlayArrow`              | `PlaylistActionBar`, `AlbumActionBar`, `ArtistSubTabHeader`, `AlbumItem`, `NowPlayingWidgetPreview`, `MiniPlayer`, `CollapsibleSection`, `PlayerControls`, `SortFilterBar` |
| `Icons.Default.PlaylistAddCheckCircle` | `SongPickerSheet`                                                                                                                                                          |
| `Icons.Default.Repeat`                 | `PlayerControls` (repeat off state)                                                                                                                                        |
| `Icons.Default.RepeatOn`               | `PlayerControls` (repeat all state)                                                                                                                                        |
| `Icons.Default.RepeatOne`              | `PlayerControls` (repeat one state)                                                                                                                                        |
| `Icons.Default.Search`                 | `TopBarComponents`                                                                                                                                                         |
| `Icons.Default.Settings`               | `TopBarComponents`                                                                                                                                                         |
| `Icons.Default.Shuffle`                | `PlaylistActionBar`, `AlbumActionBar`, `ArtistSubTabHeader`, `CollapsibleSection`, `FrostedGlassPill`, `PlayerControls`, `SortFilterBar`                                   |
| `Icons.Default.ShuffleOn`              | `PlayerControls` (shuffle active state)                                                                                                                                    |
| `Icons.Default.SkipNext`               | `NowPlayingWidgetPreview`, `MiniPlayer`, `PlayerControls`                                                                                                                  |
| `Icons.Default.SkipPrevious`           | `NowPlayingWidgetPreview`, `MiniPlayer`, `PlayerControls`                                                                                                                  |
| `Icons.Default.Star`                   | `NowPlayingComponents` (rating stars), `SongListItem`                                                                                                                      |
| `Icons.Default.StarBorder`             | `NowPlayingComponents` (empty rating star)                                                                                                                                 |
| `Icons.Default.Sync`                   | `SettingsScreenContent`                                                                                                                                                    |
| `Icons.Filled.MoreVert`                | `PlaylistItem`                                                                                                                                                             |
| `Icons.Filled.Pause`                   | `PlaylistItem`                                                                                                                                                             |
| `Icons.Filled.PlayArrow`               | `PlaylistItem`                                                                                                                                                             |

### Icons.AutoMirrored.Filled

| Icon                                     | Used in                                          |
|------------------------------------------|--------------------------------------------------|
| `Icons.AutoMirrored.Filled.List`         | `PlaylistsScreenContent`                         |
| `Icons.AutoMirrored.Filled.PlaylistAdd`  | `PlaylistsActionBar`                             |
| `Icons.AutoMirrored.Filled.PlaylistPlay` | `PlaylistsTabScreen`                             |
| `Icons.AutoMirrored.Filled.QueueMusic`   | `NowPlayingScreenContent`, `PlaylistPickerSheet` |
| `Icons.AutoMirrored.Filled.Sort`         | `SortFilterBar`                                  |

### Icons.Sharp

| Icon                   | Used in            |
|------------------------|--------------------|
| `Icons.Sharp.MoreVert` | `SongOverflowMenu` |

---

## Drawable Resources

### Icon drawables (vector/bitmap used as icons)

| Resource                              | File                           | Used in                                                                                      |
|---------------------------------------|--------------------------------|----------------------------------------------------------------------------------------------|
| `R.drawable.ic_widget_play`           | `ic_widget_play.xml`           | `NowPlayingWidget` (widget play button)                                                      |
| `R.drawable.ic_widget_pause`          | `ic_widget_pause.xml`          | `NowPlayingWidget` (widget pause button)                                                     |
| `R.drawable.ic_widget_skip_next`      | `ic_widget_skip_next.xml`      | `NowPlayingWidget` (widget skip next button)                                                 |
| `R.drawable.ic_widget_skip_previous`  | `ic_widget_skip_previous.xml`  | `NowPlayingWidget` (widget skip previous button)                                             |
| `R.drawable.album_default_foreground` | `album_default_foreground.xml` | `NowPlayingWidget` (fallback album art), `NowPlayingComponents` (album art fallback painter) |
| `R.drawable.logo_v1`                  | `logo_v1.xml`                  | App logo (not referenced in Kotlin — present in res)                                         |
| `R.drawable.ic_launcher_foreground`   | `ic_launcher_foreground.xml`   | Launcher icon foreground                                                                     |

### Non-icon drawables (backgrounds, shapes, placeholder images)

| Resource                            | File                         | Used in                                                        |
|-------------------------------------|------------------------------|----------------------------------------------------------------|
| `R.drawable.widget_background`      | `widget_background.xml`      | `NowPlayingWidget` (widget root background)                    |
| `R.drawable.widget_control_bg`      | `widget_control_bg.xml`      | `NowPlayingWidget` (skip button backgrounds)                   |
| `R.drawable.widget_play_btn_bg`     | `widget_play_btn_bg.xml`     | `NowPlayingWidget` (play/pause button background)              |
| `R.drawable.widget_album_art_clip`  | `widget_album_art_clip.xml`  | `NowPlayingWidget` (album art clip shape)                      |
| `R.drawable.ic_launcher_background` | `ic_launcher_background.xml` | Launcher icon background                                       |
| `R.drawable.launcher_v1_foreground` | `launcher_v1_foreground.xml` | Launcher icon foreground (v1)                                  |
| `R.drawable.album_art`              | `album_art.png`              | `NowPlayingPreviews` (preview placeholder only)                |
| `R.drawable.artist_art`             | `artist_art.png`             | `ArtistItem`, `CircularArtistImage` (preview placeholder only) |
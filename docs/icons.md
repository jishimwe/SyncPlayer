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

| Icon                                   | Used in                                                                                            | Purpose                                          |
|----------------------------------------|----------------------------------------------------------------------------------------------------|----------------------------------------------------|
| `Icons.Default.Add`                    | `PlaylistDetailScreen`, `PlaylistPickerSheet`                                                     | Add new playlist or item                          |
| `Icons.Default.Album`                  | `ArtistCatalogRow`, `HistoryHeroGround`, `MiniPlayer`, `SongItem`                                | Album art fallback icon                          |
| `Icons.Default.ArrowBack`              | `AlbumDetailScreen`, `ArtistDetailScreen`, `PlaylistDetailScreen`                                 | Back navigation                                  |
| `Icons.Default.Delete`                 | `QueueSheetSections`, `SongItem`                                                                  | Delete song from queue or list                   |
| `Icons.Default.DragIndicator`          | `SongItem`                                                                                         | Reorder indicator for queue                      |
| `Icons.Default.FileDownload`           | `PlaylistsActionBar`                                                                               | Download action                                  |
| `Icons.Default.GraphicEq`              | `LibraryTile`, `NowPlayingGlyph`                                                                  | Mark currently playing track                     |
| `Icons.Default.KeyboardArrowDown`      | `NowPlayingScreenContent`, `QueueSheet`, `QueueSheetSections`                                    | Collapse/dismiss indicator                       |
| `Icons.Default.KeyboardArrowRight`     | `QueueSheetSections`                                                                               | Navigate or expand right                         |
| `Icons.Default.KeyboardArrowUp`        | `MiniPlayer`, `NowPlayingComponents`                                                               | Expand/raise indicator                           |
| `Icons.Default.MoreVert`               | `AlbumDetailScreen`, `ArtistDetailScreen`, `LibraryTile`, `PlaylistDetailScreen`                 | Overflow menu                                    |
| `Icons.Default.MusicNote`              | `PlaylistCollage`                                                                                  | Music placeholder in collage                     |
| `Icons.Default.Pause`                  | `LibraryTile`, `MiniPlayer`, `PlayerControls`                                                     | Pause playback                                   |
| `Icons.Default.PlayArrow`              | `AlbumDetailScreen`, `ArtistDetailScreen`, `LibraryTile`, `MiniPlayer`, `PlayerControls`, `PlaylistDetailScreen` | Play playback                    |
| `Icons.Default.PlaylistAddCheckCircle` | `SongPickerSheet`                                                                                  | Confirm addition to playlist                     |
| `Icons.Default.Repeat`                 | `PlayerControls` (repeat off state)                                                                | Repeat off                                       |
| `Icons.Default.RepeatOn`               | `PlayerControls` (repeat all state)                                                                | Repeat all tracks                                |
| `Icons.Default.RepeatOne`              | `PlayerControls` (repeat one state)                                                                | Repeat one track                                 |
| `Icons.Default.Settings`               | `LibraryStatusLine`                                                                                | Settings access                                  |
| `Icons.Default.Shuffle`                | `AlbumDetailScreen`, `ArtistDetailScreen`, `LibraryStrip`, `PlayerControls`, `PlaylistDetailScreen` | Shuffle off state                       |
| `Icons.Default.ShuffleOn`              | `PlayerControls` (shuffle active state)                                                            | Shuffle on                                       |
| `Icons.Default.SkipNext`               | `MiniPlayer`, `PlayerControls`                                                                     | Skip to next track                               |
| `Icons.Default.SkipPrevious`           | `PlayerControls`                                                                                   | Skip to previous track                           |
| `Icons.Default.Star`                   | `NowPlayingRating`, `SongItem`                                                                     | Rating star (active/filled)                      |
| `Icons.Default.StarBorder`             | `NowPlayingRating`                                                                                 | Rating star (inactive/empty)                     |
| `Icons.Default.Sync`                   | `SettingsScreenContent`                                                                            | Sync/refresh action                              |

### Icons.Filled

| Icon                                   | Used in                  | Purpose                                          |
|----------------------------------------|--------------------------|------------------------------------------------------|
| `Icons.Filled.MoreVert`                | `PlaylistItem`           | Overflow menu on playlist rows                     |
| `Icons.Filled.Pause`                   | `PlaylistItem`           | Pause action on playlist rows                      |
| `Icons.Filled.PlayArrow`               | `PlaylistItem`           | Play action on playlist rows                       |

### Icons.AutoMirrored.Filled

| Icon                                     | Used in                                                      | Purpose                                    |
|------------------------------------------|--------------------------------------------------------------|--------------------------------------------|
| `Icons.AutoMirrored.Filled.ArrowBack`    | `SettingsScreenContent`                                      | Back navigation (RTL-aware)                |
| `Icons.AutoMirrored.Filled.PlaylistAdd`  | `PlaylistsActionBar`                                         | Add to playlist (RTL-aware)                |
| `Icons.AutoMirrored.Filled.PlaylistPlay` | `PlaylistsTabScreen`                                         | Play playlist (RTL-aware)                  |
| `Icons.AutoMirrored.Filled.QueueMusic`   | `NowPlayingScreenContent`, `PlaylistPickerSheet`, `QueueSheetSections` | Queue indicator (RTL-aware) |
| `Icons.AutoMirrored.Filled.Sort`         | `LibraryStrip`                                               | Sort control (RTL-aware)                   |

### Icons.Sharp

| Icon                   | Used in            | Purpose                                    |
|------------------------|--------------------|-------------------------------------------|
| `Icons.Sharp.MoreVert` | `SongOverflowMenu` | Overflow menu (sharp style variant)        |

---

## Drawable Resources

### Icon drawables (vector/bitmap used as icons)

| Resource                              | File                           | Used in                                                                                      | Purpose                                          |
|---------------------------------------|--------------------------------|----------------------------------------------------------------------------------------------|------------------------------------------------------|
| `R.drawable.ic_widget_play`           | `ic_widget_play.xml`           | `NowPlayingWidget` (widget play button)                                                      | Play button in widget                              |
| `R.drawable.ic_widget_pause`          | `ic_widget_pause.xml`          | `NowPlayingWidget` (widget pause button)                                                     | Pause button in widget                             |
| `R.drawable.ic_widget_skip_next`      | `ic_widget_skip_next.xml`      | `NowPlayingWidget` (widget skip next button)                                                 | Skip next in widget                                |
| `R.drawable.ic_widget_skip_previous`  | `ic_widget_skip_previous.xml`  | `NowPlayingWidget` (widget skip previous button)                                             | Skip previous in widget                            |
| `R.drawable.album_default_foreground` | `album_default_foreground.xml` | `NowPlayingWidget` (fallback album art), `NowPlayingComponents` (album art fallback painter) | Album art placeholder                              |

### Non-icon drawables (backgrounds, shapes, placeholder images)

| Resource                            | File                         | Used in                                        | Purpose                                          |
|-------------------------------------|------------------------------|------------------------------------------------|------------------------------------------------------|
| `R.drawable.widget_background`      | `widget_background.xml`      | `NowPlayingWidget` (widget root background)    | Widget background shape/styling                   |
| `R.drawable.widget_control_bg`      | `widget_control_bg.xml`      | `NowPlayingWidget` (skip button backgrounds)   | Control button backgrounds                         |
| `R.drawable.widget_play_btn_bg`     | `widget_play_btn_bg.xml`     | `NowPlayingWidget` (play/pause button background) | Play/pause button background                    |
| `R.drawable.widget_album_art_clip`  | `widget_album_art_clip.xml`  | `NowPlayingWidget` (album art clip shape)      | Album art clipping shape                           |
| `R.drawable.album_art`              | `album_art.png`              | `NowPlayingPreviews` (preview placeholder only) | Preview placeholder image                          |
---
type: plan
feature: screen-refinement
status: superseded
tags:
  - type/plan
  - status/superseded
  - feature/screen-refinement
---

# Library grids -- Direction G, "name as ground"

> **SUPERSEDED, 2026-09-01.** Direction G was spiked and device-COMPAREd on real covers: type
> over cover art was unreadable on busy/bright images (risk 3 below, realized -- one sampled
> swatch under-darkens a whole cover), and the artboard's own control layout (both chips at the
> **top** corners) turned out to disagree with this doc's prose ("play bottom-left"), which is
> what actually shipped first and collided with the two-line name. **GRID-3 shipped instead as
> "square cover + caption below"**: a square, uncropped cover with overflow top-end / play
> bottom-end, and the name + subtitle in a plain caption **under** the art, on the list
> background -- never over it. Squaring the artist tile, the fixed grid geometry (12dp gutters,
> per-column 16dp margin) and unifying `LibraryTile` for both tabs are UNCHANGED from this plan;
> only the tile's anatomy (this doc's "The anatomy" and "The scrim" sections) differ from what
> shipped. No new plan doc was written for the caption version -- this note plus the code and
> `CLAUDE.md` are the record until a `library-grids-design.md` is written.
>
> **Chosen at the DECIDE gate 2026-09-01.** Resolves audit finding **GRID-3**
> (issue #29). The workflow is [[screen-refinement-prompt]] and it is not optional: this plan is
> the record, the spike goes in its own worktree, and the build is put beside the artboard at
> COMPARE before anything merges.
>
> Canvas: `.design/library-grids/` (`Main.dc.html` = Direction A, `G_Artists` / `G_Cold` =
> this direction, plus `ArtistsToday` / `AlbumsToday` / `ColdToday` baselines and directions
> A--J for the record). Published canvas artifact:
> https://claude.ai/code/artifact/6f984efd-66a3-44c5-8ef5-16a2e3bbbebc .
>
> This is the last untouched surface of the restyled library. It must read as the same app as
> [[library-restyle-design]], [[now-playing-plan]] (2A) and [[queue-redesign-plan]] (B).

## What this is

The **Artists** and **Albums** library grids (`ui/home/tabs/ArtistsTabScreen.kt`,
`AlbumsTabScreen.kt`) are a pair that has drifted. Captured on a Galaxy S22 Ultra at a forced
1080x2400 / 420dpi viewport, four things are wrong:

1. **The Artists grid is circular.** `CircularArtistImage.kt:52` clips to `CircleShape`. Most
   "artist art" in a real library is square album / promo / single art (Arcane, "TRIO snova",
   the Casseurs Flowters covers), and the circle crop mangles it -- borders, text and corners
   cut away. The standing decisions say "square is the default ... RectangleShape for artwork,
   rows, bars, tiles" with **no carve-out** ([[screen-refinement-prompt]] Standing decisions);
   the circle was a deliberate exception recorded only in `library-restyle-design.md:68` and the
   `ArtistItem` KDoc, so a reader of the governing docs calls the shipped screen a violation.
2. **The no-photo fallback is the loudest object on screen.** `CircularArtistImage.kt:53-68`
   specifies `surfaceVariant` (#46464A) with a filled `Person` glyph; the device renders a
   near-white **#EAE7EE** disc with a grey **outline** glyph -- ground and ink swapped. Cause
   not explained from source (`dynamicColor` defaults false; every dark `surfaceVariant` in
   `Color.kt` is #46464A). Same failure class as the inverted play/pause glyph that shipped
   undetected.
3. **Overlay chips overhang the circle.** `OverlayIconButton` (48dp box, 32dp `CircleShape`
   scrim) is positioned at the corners of the tile's square `Box`, so on a circular tile the
   chips float half off the curve onto the list ground.
4. **The two grids have measurably drifted.** `ArtistItem` hard-codes `width = 152.dp` inside a
   fluid `GridCells.Fixed(2)`: the left column carries the 16dp spine, the right column stops
   wherever 152dp ends -- measured **16dp left / ~49dp right**, widening with the screen, and
   the artist tile ends up 152dp against the album tile's ~184dp (a 17% scale gap). The gutter
   is 8dp on Artists, 12dp on Albums. The coverless fallback, the label second line and the
   overlay-scrim shape all differ too.

**Direction G -- "name as ground."** A grid tile is a **typographic block**: the display name set
large, wrapping to two lines so no name ever truncates, with a subtitle line, on the recessive
`surfaceContainer` ground (#201F1F). When there is cover art it fills the same tile as a
**backdrop behind that same type**, darkened by a **per-cover, contrast-targeted scrim** so the
name always clears a legibility target. No art -> the identical tile, one layer fewer. Warm and
cold are the same layout. **Both tabs adopt it** -- one tile component, artists and albums.

## Decisions taken at the DECIDE gate (2026-09-01)

Resolved with the user before this doc was written:

- **Scope: both tabs.** Artists *and* Albums render one `LibraryTile`. The album cover is dimmed
  under its title like any other. Accepted trade: album recognition-by-cover weakens; the name
  leads. `ArtistItem`, `AlbumGridItem` and `CircularArtistImage` are all retired.
- **Scrim: per-cover, contrast-targeted.** Reuse the luminance helpers already in the tree
  (`relativeLuminance` / `contrastRatio`, `MiniPlayer.kt:601`). A pure function returns the
  smallest black-veil alpha at which the name clears the target against the cover; a dark cover
  darkens ~none, a pale one darkens a lot. Not a flat constant veil, not a bottom gradient
  (that last drifts toward Direction D).
- **Per-tile controls stay.** Play bottom-left, overflow top-right, matching the album tiles
  today. Because both top corners are then controls, the **playing marker moves into the type
  block**: an equaliser glyph + the word `PLAYING` + the accent name + weight -- still the
  four codings the standing decision requires.
- **Docs are in scope.** This work reconciles the governing documents (see
  [[#Docs reconciled by this work]]).

Smaller calls, defaulted here, open to change at COMPARE:

- **Coverless tile is flat `#201F1F` with no monogram watermark.** The name is already the
  content; a watermark of the same string is the redundant second node the album-detail empty
  state deliberately dropped for TalkBack.
- **Paused keeps the accent name only**, dropping the `PLAYING` word and the equaliser glyph --
  the same Playing-vs-Paused rule `AlbumGridItem` and `PlaylistItem` already follow.
- **`OverlayIconButton` is squared** (`RectangleShape` scrim, hard-edged block) -- issue #29's
  "separate, smaller call" folded in, matching what the detail screens already did.

## The anatomy (`G_Artists` / `G_Cold` artboards)

One `LibraryTile`, square, filling its grid cell:

- **Ground.** `surfaceContainer` #201F1F always. If a cover loads, it is drawn `Crop` to fill,
  then the contrast scrim goes over the whole tile (a flat veil, not a band -- the name may sit
  anywhere on it and still win).
- **Type block, bottom-anchored.** `left/right/bottom = 12dp`. Subtitle pinned to the bottom so
  it never moves; the name sits directly above it and a two-line name grows **up** into the
  cover.
  - **Name:** ~20sp, weight 300, `onSurface`; `maxLines = 2`, ellipsis. Accent + weight 600 when
    this tile is the currently-playing item.
  - **Subtitle:** ~11sp mono 600, `onSurfaceVariant`. Artists: `"N songs · M albums"` (plurals
    resources). Albums: `"Artist · N songs"` (plurals). One line, ellipsis.
  - **Playing marker:** above the name, an equaliser glyph (`Icons.Default.GraphicEq`, accent)
    + `PLAYING` (mono, `onSurfaceVariant`). Playing state only.
- **Controls.** `OverlayIconButton` (48dp hit box, 32dp square scrim, 20dp glyph, `onSurfaceVariant`
  tint, DRIFT-4 sizing unchanged): **play** aligned bottom-start, **overflow** aligned top-end.
  8dp inset. The overflow menu items are today's per-tab sets (artist: play all / shuffle / add
  to playlist / go to artist; album: add to queue / add to playlist).
- **Selection / ripple.** Whole tile `clickable` with the default bounded ripple (as today).

Grid geometry, both tabs:

- `GridCells.Fixed(2)`, **fluid tile width** (no hard-coded dp -- this is what fixes the
  right-spine defect), **12dp** `horizontalArrangement` / `verticalArrangement`.
- The full-span `LetterHeader` owns the 16dp spine (DEBT-2, unchanged); each tile carries its
  outer 16dp margin per column, exactly as `AlbumsTabScreen` already does. `ArtistsTabScreen`
  is brought onto the same per-column pattern.
- Letter runs, sticky headers and the numeric-sort "no headers" rule are unchanged.

## The scrim

New pure helper, co-located with the luminance functions when they are lifted out of
`MiniPlayer.kt` (see [[#What changes in code]]):

```
/** Smallest alpha of a black veil over [cover] at which [ink] clears [minRatio] against the
 *  veiled cover. 0f when the bare cover already clears it; capped at [maxAlpha]. Monotonic
 *  (a black veil only darkens), so a bisection converges -- same shape as seamFillForContrast. */
fun scrimAlphaForContrast(
    cover: Color,
    ink: Color = <onSurface>,
    minRatio: Float = 4.5f,
    maxAlpha: Float = 0.82f,
): Float
```

- **Cover colour in:** `rememberCoverSwatch(coverUri)` (`NowPlayingSkin.kt:141`) -- the opaque
  dominant swatch already used by Now Playing, the mini player and the queue. `null` (no cover,
  or Palette finds nothing) -> no scrim, flat `#201F1F`.
- **While the swatch resolves:** a conservative fixed alpha (~0.55) so the name is legible on
  the first frame; it settles to the computed value when the swatch arrives.
- **Known approximation:** one sampled swatch is not the whole image, so a cover with a bright
  patch exactly under the name can still fall short. Accepted for v1 -- it is the same
  approximation the seam fill makes, and COMPARE on real covers is the check.

## The empty / just-scanned states (`G_Cold`)

G's headline property: **the cold library and the full library are the same screen.** A
freshly-scanned tab with no photos is a grid of flat `#201F1F` tiles, each carrying its name and
subtitle -- a legible A--Z index, not a wall of near-white discs. The filtered-empty message
(`"No artists match that filter"` / albums equivalent) is unchanged; the strip stays mounted.
Nothing in the tile waits on an image, so there is no fallback glyph to design.

## What changes in code

**New**

- `ui/components/LibraryTile.kt` -- the tile above, with `LibraryTileContent` for tests. Takes a
  display name, optional `coverUri`, a subtitle string, a `LibraryTilePlayback` state
  (`None` / `Playing` / `Paused`), and the click + menu callbacks. No knowledge of Artist vs
  Album.
- `scrimAlphaForContrast` + tests.

**Moved**

- `relativeLuminance` / `contrastRatio` (and, for the ride, keep `seamFillForContrast` working)
  lifted from `MiniPlayer.kt` into a shared `ui/components/ContrastUtils.kt` (or `ui/effect/`),
  `internal`, so `LibraryTile` does not depend on `MiniPlayer.kt`. Pure move, no behaviour
  change; `MiniPlayerBarTest`'s helper cases move with them. Continues the shared-primitive
  extraction backlog (`rememberCoverSwatch`, `LetterHeader`, `EmptyNameGround` before it).

**Retired**

- `ui/components/CircularArtistImage.kt` -- deleted. Its preview and the `Person`/`CircleShape`
  fallback go with it. **This closes defect 2** (the inverted near-white disc): there is no disc.
- `ui/components/ArtistItem.kt` and `AlbumGridItem` (in `AlbumItem.kt`) -- replaced by
  `LibraryTile`. `ArtistPlaybackState` / `AlbumPlaybackState` / `ArtistMenuAction` collapse into
  `LibraryTile`'s own state + a menu-action callback per tab.

**Reworked**

- `OverlayIconButton` -- scrim `CircleShape` -> `RectangleShape`. Touches every grid overlay
  control; the 48/32/20 sizing and the DRIFT-4 touch-target guarantee are unchanged.
- `ArtistsTabScreen.kt` / `AlbumsTabScreen.kt` -- render `LibraryTile`; drop the fixed-width
  tile, move Artists to the per-column 16dp margin, set both gutters to 12dp. **This fixes
  defect 4** (the right-spine miss and the scale gap) as a side effect of removing the
  hard-coded width.
- String resources: artist tile subtitle already exists as plurals; confirm the album tile
  subtitle uses plurals (it does today).

## Docs reconciled by this work

The deliverable of GRID-3 is that the shipped screen and the governing docs **agree**.

- **`screen-refinement-prompt.md` §Amendments** -- replace the parenthetical
  "(GRID-3 ... tracked separately in issue #29 ...)" with a resolution:
  > **GRID-3, RESOLVED (Direction G).** Artist and album grid tiles are "name as ground": the
  > display name is the tile, over its own contrast-targeted scrim when there is cover art, on
  > `surfaceContainer` when there is not. The circle is retired; `RectangleShape` governs grid
  > artwork with no artist carve-out. `library-grids-plan.md`.
  and add, under a new **TYPE OVER IMAGERY** note:
  > Grid tiles set the name over a **per-cover contrast-computed** scrim -- sanctioned because
  > the veil is measured to clear a legibility target, not decorative. The detail screens' rule
  > it appears to bend ("type on a soft gradient with no committed ground is what made the old
  > artist screen unreadable") still holds: a computed veil over an opaque `Crop` cover **is** a
  > committed, measured ground. `library-grids-plan.md`.
- **`CLAUDE.md`** status line -- "squared album/artist tiles (artist tiles are still circles --
  GRID-3 ...)" becomes "name-as-ground album + artist grid tiles (Direction G, GRID-3);
  `CircularArtistImage` retired".
- **`library-restyle-design.md:68`** -- the self-contradiction ("**Albums / Artists** -- square
  tiles ... The artist tile is a circle") is rewritten to name Direction G for both.
- New **`library-grids-design.md`** after the spike lands (`type: design`), via the
  `write-tests-and-doc` / `phase-complete` skills, with the device COMPARE captures.

## Deliberate divergences / risks to weigh at COMPARE

1. **Album cover recognition weakens.** Albums are found by their art today; under G the art is
   a dimmed backdrop and the name leads. The user accepted this to unify the pair. COMPARE
   question: on a wall of real covers, does the Albums tab still feel like albums?
2. **Long album names.** `"'The ReVe Festival 2022 - Feel My Rhythm'"` and similar will fill both
   lines and ellipsize. Two lines is the ceiling; check it does not collide with the subtitle at
   the smallest tile width.
3. **Scrim from one swatch.** See [[#The scrim]] -- a bright patch under the name can still
   under-darken. Real-cover COMPARE is the gate; a whole-tile average is the fallback if it
   fails.
4. **Light theme is undesigned** and out of scope here, as everywhere in this effort.

## Tests

**Unit** (floor 315, must not drop):

- `ScrimAlphaForContrastTest` -- a pure-black cover returns `0f`; pure white returns a high,
  capped alpha; monotonic in cover luminance; the returned alpha actually makes `ink` clear
  `minRatio` against `lerp(cover, Black, alpha)`; `maxAlpha` cap honoured.
- `LibraryTileContentTest` -- name wraps to two lines and ellipsizes a third; subtitle stays one
  line; coverless renders the flat ground with **no** watermark node; `Playing` exposes the
  equaliser glyph + `PLAYING` + accent name; `Paused` drops the glyph and word, keeps the accent
  name; `None` has neither.
- `ArtistsTabScreenContentTest` / `AlbumsTabScreenContentTest` -- updated for `LibraryTile`;
  letter headers, numeric-sort header suppression and filtered-empty unchanged.
- The moved `relativeLuminance` / `contrastRatio` cases follow them to `ContrastUtilsTest`.

**Instrumented** (component runs; full suite not required to be green pre-merge, per the
effort's standing practice):

- Grid COMPARE on **both** tabs, **both** states (populated, just-scanned), at the forced
  1080x2400 / 420dpi viewport.
- `OverlayIconButton` touch-target cases still pass with the squared scrim.

## Verification

All four gates offline before any commit:

```
.\gradlew.bat --offline assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

Then install the spike, screenshot Artists + Albums in the populated and just-scanned states at
the forced viewport, and put each beside its `G_*` artboard.

## Spike hygiene

- Branch + worktree `spike/library-grids-g`, one per screen as the workflow requires.
- Plan and canvas commits go on `main` directly (this doc, any `.design/library-grids/` updates),
  separate from the code commits on the spike branch.
- Never `git add -A` / bare `git commit` -- the tree carries unrelated dirty files
  (`.idea/*`, `.obsidian/*`, `settings.gradle.kts`, `docs/features/android-auto/*`, a staged
  deletion of `Untitled.base`). Commit with explicit pathspecs.
- Merge the worktree if the COMPARE holds; delete it if it does not. Discarding is a normal
  outcome.

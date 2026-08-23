---
type: plan
feature: library-restyle
status: in-progress
tags:
  - type/plan
  - status/in-progress
  - feature/library-restyle
---

# Library Restyle (Direction E) - Plan

## Context

The library screens read as unfinished. [[ui-audit]] catalogues the code-consistency side; a
follow-up visual audit measured the user-visible consequences:

| Symptom | Measured |
|---|---|
| Mini-player subtitle over a mid-tone cover | **1.73:1** — AA needs 4.5:1, and it swings with every cover scrolled past |
| Tab labels sliced mid-word at both edges | Visible in all 12 exports in `docs/figma-design/` |
| Header chrome before any content | ~180dp of a ~640dp viewport |
| `titleMedium` default weight | `Thin` — patched back to `SemiBold` at 6 call sites |
| Hard-coded `.dp` literals | 364, across 41 files |

The root cause of the *look* is that four systems compete for the same pixels: an oversized header,
a tab row that clips itself, a glass effect that never blurs its backdrop, and a type scale whose
most-used title role defaults to `Thin`.

**Direction E** is the chosen response. It keeps the Zune-inspired identity established in
[[ui-redesign-plan]] and fixes its execution, rather than replacing it with a generic Material
shell. It also surfaces the play-count and rating data the app already stores but never shows.

### Where each idea comes from

| From | Idea |
|---|---|
| **Zune/Metro** | Pivot header at *one* type size, opacity marking selection, bleed pinned to the right edge only. Square corners, no borders, one left spine everything aligns to. |
| **Type-first** | Letter headers replace the 9sp alphabet rail. Progress is an underline under the mini-player title. Playing state coded four ways (weight, colour, glyph, the word) so it survives greyscale. |
| **Metadata** | Sync state replaces the app name. Play count and rating on every row. |
| **Table** | Live filter with the count falling in place. Tabular monospace numerals so the right column aligns for free. |

### Deliberately cut

- **A heat bar next to the rating** — two graphic scales on one row is one too many; the number carries it.
- **A separate search field *and* a separate filter row** — collapsed into one strip that also holds sort and shuffle. Kept apart they would have re-added ~60dp of the exact chrome this plan removes.
- **31dp compact rows** — cannot coexist with 40dp artwork and two-line type. Deferred to a future density setting.
- **Dropping thumbnails entirely** — right for a dense table, wrong beside a Metro pivot where the square art *is* the visual rhythm.

---

## Scope

**Included:**

- Theme foundation: `Spacing` / `IconSize` / `AppShapes` tokens, `Type.kt` weight fixes, accent-colour consolidation, glass-modifier consolidation
- Global chrome: `TopAppBarContent` → sync status line, `CustomTabRow` → corrected pivot, `MiniPlayer` → flat and opaque with underline progress
- All six library tabs: Songs, Faves, History, Albums, Artists, Playlists
- The shared list/grid items: `SongItem`, `AlbumGridItem`, `ArtistItem`, `PlaylistItem`
- Replacing `SortFilterBar` with a merged filter + sort + shuffle strip
- Replacing `AlphabeticalIndexSidebar` with sticky letter headers
- Retiring the `DockedSearchBar` search mode in favour of the inline filter
- One data-layer change: seeding `SyncOrchestrator._syncStatus` from prefs (see Decision 1)

**Excluded** — *composition* is untouched, but note these screens all render `SongItem` and will
therefore inherit the new row. That is intended:

| Screen | Composition | Rows |
|---|---|---|
| Album detail | unchanged (hero, top bar, action bar stay) | **inherits new row** |
| Artist detail | unchanged | **inherits new row** |
| Playlist detail | unchanged | **inherits new row** |
| Queue sheet | unchanged | **inherits new row** |
| Now Playing | unchanged — keeps the one surviving glass modifier | n/a |

Also excluded: widget, Android Auto, and **light theme** (still undesigned; see the audit's Phase 4 —
this plan does not make it worse).

---

## Approach

### Sequencing — the question this plan has to answer first

**Neither "all screens at once" nor "one screen at a time". Three waves: foundation, then global
chrome, then screens one by one.**

The reason is structural, not preference. Classify what E touches:

**Global singletons — you have no choice about doing these all at once.** There is exactly one
`CustomTabRow`, one `TopAppBarContent` and one `MiniPlayer` instance (mounted in `NavGraph`). You
cannot fix the tab row "for the Songs tab only" — it is one component rendering all six labels.
Same for the mini player, which is visible on every screen. Same for `Type.kt`.

**Shared components — one edit changes many screens whether you plan for it or not.** `SongItem` has
**seven** production call sites: Songs, Faves, History, Album detail, Artist detail, Playlist detail
and the Queue sheet. Restyle it once and six screens improve without being "worked on".

**Per-screen — genuinely independent.** Only the tab-screen layouts and the two grid item types.

Two consequences worth stating plainly:

1. **Songs is not merely "the first screen" — it is the screen that defines the shared row.** Doing
   it first is what makes the next five nearly free. Doing Albums first would mean building
   `AlbumGridItem` against a row style that does not exist yet.
2. **The wave order minimises ugly intermediate states.** After Wave 1 the app has uniformly *new*
   chrome over uniformly *old* rows — visually coherent, shippable, reviewable. Going
   screen-by-screen from the start would instead give a new Songs tab sitting under a tab row shared
   with five old tabs, which looks broken in a way neither the old nor the new design does.

Wave 1 is also the wave that fixes both critical contrast findings, so it front-loads the
user-visible payoff.

### Decisions

Resolved before planning; recorded here because each one shapes a task below.

**1 · Sync timestamp — seed `_syncStatus` from prefs.**
`_syncStatus` resets to `Idle` on every process start while the real timestamp sits in
`SharedPreferences`. Add an `init` block: if `lastSyncTime > 0`, start at `Success(syncedAt = last)`.
`syncStatus` then becomes self-sufficient, the status line just collects it, and `SettingsViewModel`
can drop its `?: syncOrchestrator.lastSyncTime.takeIf { it > 0L }` fallback
(`SettingsViewModel.kt:36-38`).
*Semantics:* `Success` now means "the last sync succeeded at T", not "a sync just finished". Both
current consumers already render it as `"Last sync: …"`, so this matches. **Caveat to remember:** a
future consumer treating `Success` as an event — a toast or snackbar on completion — would fire
spuriously at startup. Note it at the declaration.

**2 · Rating — compact `★4`, not five stars.**
Inline after a variable-width artist name, five glyphs form texture rather than a scannable column,
and at 10.5sp they are ~40px wide and hard to count. One star plus the digit says the same thing in
a third the width. Rating `0` omits the segment entirely rather than showing `★0`.
*Implementation:* the star is an `Icons.Default.Star` placed via `InlineTextContent` in the subtitle
`AnnotatedString` — one icon per row, and it sidesteps the near-certain Nunito Sans fallback for
U+2605. Content description from the existing `R.string.cd_rating`.

**3 · Filter persists across tabs. `LibraryViewModel` unchanged.**
The single `_searchQuery` already combines into the songs, albums and artists flows. The original
worry — a filter silently following you to another tab — dissolves because E puts the field in every
strip, so the state is visible rather than hidden. It also enables filtering once and swiping across
facets. The query survives navigating to a detail screen and back, since the ViewModel is
activity-scoped.
*Addition:* when the filter is non-empty the strip shows a live count — `42 of 1,284`.

**4 · Pivot labels lowercase, wording unchanged.**
`.lowercase()` at render in `TopBarComponents.kt:191`, which is `tab.label`'s **only** consumer — the
enum data stays title-case and nothing else is affected. Keep `playlists` rather than shortening to
`lists`: it is the widest label and gives the tightest right-edge peek, but the bleed still reads,
and diverging from the word used in the nav route costs more than it buys.

**5 · `SongListItem.kt` — delete dead code, extract previews, rename.**
The file is 389 lines, already over the 300 limit before E adds a column. Three convention-following
moves: delete the `SongListItem` composable (lines 60-96, **zero callers**), move the 70-line preview
block to `SongItemPreviews.kt` (matching `AlbumDetailPreviews.kt`, `NowPlayingPreviews.kt`,
`ArtistDetailPreviews.kt`, `PlaylistDetailPreviews.kt`), and rename the file to `SongItem.kt` after
its one top-level composable. With `accentColor()` also leaving for `ui/theme/`, that is 389 → ~276
before E's ~30-line addition. Lands around 306 — on the line, not under it. If it overruns after
implementation, the fallback is pulling the `when (variant)` trailing-content block into
`SongItemTrailing.kt`.

### Component strategy

Following the rule established in [[ui-redesign-plan]] — if a Material component does <70% of what
is needed, replace it with primitives.

| Component | Verdict |
|---|---|
| Pivot header | Keep the custom `Row` + `horizontalScroll`. Fix it, don't replace it. `PrimaryScrollableTabRow` cannot do a one-directional bleed. |
| Filter + sort strip | New custom `Row`. Replaces `SortFilterBar` and the `DockedSearchBar` mode. |
| Letter headers | `LazyColumn` `stickyHeader`. Grouping logic already exists as `toSidebarKey()` in `SongsTabScreen.kt:52`. |
| Song row | Restyle `SongItem` in place — it already takes every parameter needed. |
| Mini player | Restyle in place. Delete both frosted layers. |
| Sync status line | New small composable in `ui/navigation/`. |

### Visual specification

Applies to every screen in scope.

**Shape** — square is the default. `RectangleShape` for artwork, rows, bars and the mini player. The
only survivors are the player-sheet drag radius (`PlayerSheetState`) and a 4dp option for cases that
genuinely need a soft edge. All asymmetric "dovetail" shapes in `AlbumItem` and `AlbumDetailScreen`
become square.

**No borders.** Every `gradientBorderStroke` call site in scope is deleted. Separation is carried by
ground colour and space.

**Left spine at 18dp.** Header, pivot, strip, artwork and mini-player art all align to it. Nothing in
the app currently shares a margin.

**Type**

| Role | Style | Weight | Notes |
|---|---|---|---|
| Pivot header | `displaySmall` | 200 | lowercase, one size for active *and* inactive. Weight set at the `CustomTabRow` call site, **not** in `Type.kt` — `displaySmall` has three other consumers |
| Row title | `titleMedium` | 400 | |
| Playing row title | `titleMedium` | 700 | plus accent colour |
| Row subtitle | `bodySmall` | 300 | `artist · ★4` |
| Numerals | `labelMedium`, mono | 500 | `fontFeatureSettings = "tnum"` |
| Letter header | `headlineSmall` | 200 | `onSurface` at ~24% |
| Strip labels | `labelSmall`, mono | 600 | `.13em` tracking, uppercase |

**Colour** — active pivot is accent, inactive is `onSurface` at 24% opacity. Accent appears on: the
active pivot label, the playing row's title, the equaliser glyph, the mini-player progress underline
and the active sort label. Nowhere else.

**Playing state is coded four ways** so it survives greyscale and colour blindness: weight 700,
accent colour, an equaliser glyph, and the words "now playing" appended to the subtitle.

---

## Tasks

> **Plan health — audited 2026-08-23.** Every falsifiable claim in Waves 0–5 has been checked against
> the code. Corrections are inline and dated; text marked *verified* was confirmed accurate and does
> not need re-checking. **Wave 0 is complete** (7 commits, `6b31041`…`a37d1fb`; 199 unit + 79
> instrumented tests passing).
>
> Two recurring defects were found and fixed, worth knowing before trusting any remaining detail:
> 1. **Claims derived by grepping a value rather than a role** — e.g. the old task 3 listed six
>    “`titleMedium` weight patches” found by grepping `FontWeight.SemiBold`; four styled unrelated
>    type roles. Always confirm *what* a matched line styles, not just that it matched.
> 2. **Cross-wave sequencing gaps** — a component was retired in one wave while other waves still
>    called it (`AlphabeticalIndexSidebar`, `SortFilterBar`). Before deleting anything shared, grep
>    for callers and check which wave owns each one.
>
> Line numbers drift as waves land. Grep for the symbol; treat every number here as a hint.

### Wave 0 — Foundation — **COMPLETE**

Landed 2026-08-23 in `6b31041`…`a37d1fb`. Handoff record: [[wave-0-prompt]].

No visible change except the `titleMedium` weight. Keep it that way; it makes the diff reviewable.

1. **Create `ui/theme/Dimens.kt`** with `Spacing` (4/8/12/16/24/32), `IconSize` (20/24/32/40) and
   `AppShapes` (`none = RectangleShape`, `subtle = RoundedCornerShape(4.dp)`, `pill`). Do not migrate
   call sites yet — the object landing first means every later wave can use it.
2. **Fix `Type.kt`**: `titleMedium` `Thin` → `SemiBold`; add a mono tabular numeral style.
   **Do *not* touch `labelSmall`.** An earlier draft called its override redundant. It is not:
   M3 1.4.0 defaults `labelSmall` to `Medium` (500) at `11.sp` (`TypeScaleTokens.LabelSmallWeight` /
   `LabelSmallSize`), while the override is `Normal` (400) at `12.sp`. Dropping it would restyle all
   four consumers — `AlphabeticalIndexSidebar.kt`, `PlaylistItem.kt`, `PlaylistDetailScreen.kt` and
   `DetailTopBar.kt`, two of them on excluded detail screens. It would also strip
   `fontFamily = fontFamily`, dropping those sites off Nunito Sans onto `FontFamily.SansSerif`, since
   this file applies the custom font per style via `baseline.X.copy(fontFamily = …)`.
   Verified 2026-08-23 against the resolved `material3 = "1.4.0"` sources.
   **Do *not* retarget `displaySmall`.** It has four consumers, not one — all verified 2026-08-23:
   the alphabet-scrub hint-letter overlay in `AlbumsTabScreen.kt:198`, `ArtistsTabScreen.kt:207` and
   `SongsTabScreen.kt:239` (line numbers exact), plus `CustomTabRow`. **`CustomTabRow` lives in
   `ui/navigation/TopBarComponents.kt`, not a `CustomTabRow.kt` — that file does not exist**, though
   the cited line `:208` is correct within it. Note `TopBarComponents.kt` reads `displaySmall` three
   times, not once: `:144` (`activeFontSize`), `:146` (`textHeight`) and `:208` (the active style).
   Task 9 changes all three, so retargeting the role here would hit the tab row twice over.
   The pivot's ExtraLight weight is set in `CustomTabRow`'s existing `.copy(fontWeight = …)`
   instead — a one-word change in Wave 1, with no collateral.
3. **Delete the ONE redundant weight patch** at `SongListItem.kt:217`
   (`titleMedium.copy(fontWeight = SemiBold)`), which task 2 makes a no-op.
   **The “6 downstream weight patches” in the earlier draft were wrong.** That list was built by
   grepping `FontWeight.SemiBold` rather than `titleMedium`, so four entries style unrelated type
   roles and must not be touched: `AlbumItem.kt` → `bodyMedium`, `CollapsibleSection.kt:78` →
   `titleSmall`, `ArtistItem.kt:175` → `labelMedium`, `NowPlayingComponents.kt:116` →
   `headlineSmall`. None of them reference `titleMedium` at all.
   `PlaylistItem.kt:133` does patch `titleMedium`, but to `Medium` (500), not `SemiBold` — a live
   divergence, not a redundancy. **Decision 2026-08-23: keep it.** Playlist names stay lighter than
   song titles; deleting it would shift them 500→600, a second visible change this wave does not
   sanction. Revisit in a later visible-change wave if the hierarchy is reconsidered.
   Repo-wide, only these two files patch `titleMedium`'s weight — verified 2026-08-23.
4. **Consolidate accent colour** — **REWRITTEN 2026-08-23.** The earlier draft said to "route all 17
   files through `LocalExtendedColorScheme`" as a "pure literal → token swap" with no visual change.
   **That is false.** `myAccentColor` is `0xFFFF1D58`; `LocalExtendedColorScheme.current.accentColor
   .color` resolves to `accentColorLight` (`0xFFB9003A`) or `accentColorDark` (`0xFFFFB2B8`). Neither
   matches, in any theme or contrast level, so the swap as written recolours gradient borders, buttons
   and playing-state indicators across ~15 files. `NowPlayingWidgetPreview.kt` already uses both side
   by side — `myAccentColor` at line 47, `accentColor.color` at 87/150/247.

   **Decision: introduce a same-valued token instead.** Zero visual change now; per-contrast values
   tuned in a later wave. Concretely:
   - Add `brandAccent` and `frostedGlassSurface` to `ExtendedColorScheme`, populated in **all six**
     scheme variants (light/dark × normal/medium/high contrast) with today's literals — `0xFFFF1D58`
     and `0xFF1C1C1E`. Same scaffolding-first logic as `Dimens.kt` in task 1.
   - Swap the 43 `myAccentColor` and 8 `myFrostedGlassSurface` references to the token **where the
     call site is inside composition**.
   - **`myBackgroundDark` has zero references outside `Color.kt`** — delete outright.

   **Non-composable call sites cannot use the token.** `GlassEffect.kt:20,26,45` are default parameter
   values on plain (non-`@Composable`) `Modifier` extension functions; `PlayerControls.kt:66` and
   `NowPlayingWidgetPreview.kt:47` are file-level `private val`s. A `CompositionLocal` cannot be read
   outside composition, and making those functions composable is an API change this wave does not
   sanction. Keep a plain top-level constant in `ui/theme/` for them, and initialise the token from
   that same constant so there is one source of truth. This means the literals are renamed and
   relocated, not wholly deleted — unavoidable, and it keeps the output pixel-identical.

   Also promote `accentColor(accented)` from `SongListItem.kt:54` into `ui/theme/`.

   Corrections to the earlier draft's two "exceptions":
   - **`NowPlayingWidgetPreview.kt` is NOT a Glance file** — it has zero `androidx.glance.*` imports
     and already imports and uses `LocalExtendedColorScheme`. It needs no exception; treat it like any
     other file (except its file-level `val` at line 47, per the rule above).
   - `PlayerControls.kt:51,67` importing `tertiaryContainerDark` by name is confirmed — a separate
     light-theme bug, out of scope, leave exactly as is.

   Commit this task on its own; it is the largest mechanical diff in the wave.
5. **Delete the unused `concave`** (zero callers — verified).
   **Glass consolidation cannot happen inside this plan.** The callers are:
   - `frostedGlassRendered` — 8 sites, of which `AlbumActionBar`, `AlbumDetailScreen` (×2),
     `ArtistDetailScreen` (×2), `ArtistSubTabHeader` and `PlaylistActionBar` are all on **excluded**
     detail screens. Only MiniPlayer's (Wave 1), SortFilterBar's (Wave 2) and PlaylistsActionBar's
     (Wave 3) go away here.
   - `frostedGlass` — 2 sites: `MiniPlayer.kt:110` (removed in Wave 1) and `FrostedGlassPill.kt:67`,
     which `DetailTopBar` depends on and is **excluded**.
   - `frostedGlass2` — 3 sites: `FrostedGlassPill.kt:60` and `PlayerControls.kt:104,351`, all
     **excluded**.

   So all three modifiers survive this plan. Leave them alone; the consolidation belongs to the
   detail-screens / Now Playing pass. `innerShadow` also stays — 2 live callers in `PlayerControls`.
6. **Restructure `SongListItem.kt` per Decision 5** — delete the dead composable, extract
   `SongItemPreviews.kt`, rename to `SongItem.kt`. Do this now, before Wave 2 adds to the file.
7. **Build + ktlint.**

### Wave 1 — Global chrome

Fixes both critical contrast findings. Every screen changes at once, by necessity.

8. **`MiniPlayer.kt` — flat and opaque.** Delete both frosted layers (`:98` `frostedGlassRendered`,
   `:109` `frostedGlass`) and the gradient border (`:96`). All verified 2026-08-23, including that
   the component genuinely has no existing progress indicator. Solid
   `surfaceContainerHigh`, square, full-bleed, hairline top rule. Title gets a 2dp accent underline
   scaled to `currentPosition / duration` — this is the progress indicator, replacing the bar the
   component never had. Second line becomes `1:50 / 3:34 · UP NEXT n` in mono, where
   `n = queue.size - currentQueueIndex - 1`. **This single task resolves the 1.73:1 finding.**
9. **`CustomTabRow` — the pivot, corrected.** Four edits.
   **File: `ui/navigation/TopBarComponents.kt:138`.** There is no `CustomTabRow.kt` — earlier drafts
   cited one throughout. All line numbers below are within `TopBarComponents.kt`, verified 2026-08-23.
   - Delete `animateFloatAsState` on font size (`:168`); animate **opacity** instead (100% ↔ 24%).
     Both branches then use one style — `displaySmall` with `fontWeight = FontWeight.ExtraLight`,
     replacing the current `Bold` (active, `:209`) / `headlineMedium` + `Thin` (inactive, `:213`)
     split. Both line numbers confirmed accurate.
   - **There are TWO spacers, not one** — leading at `:165` and trailing at `:222`, both
     `Spacer(Modifier.width(halfViewportDp))`. Earlier drafts named only the leading one. Removing
     one and keeping the other makes the scroll range asymmetric, so **decide both together**.
   - **`halfViewportDp` is `viewPortWidth / 4`, not half** (`:152`) — the name is wrong. Any reasoning
     about how much it displaces the row must use a quarter.
   - Change the scroll target (`:229-231`, currently `tabX + tabWidth/2 - viewPortWidth/2`) from
     centre-the-tab to **pin the active tab's left edge to the leading margin**, so the bleed is
     one-directional. **There is no 18dp margin** — the Row is `padding(horizontal = 8.dp)` (`:161`).
     Either pin to 8dp or introduce 18dp deliberately as a new value; do not treat it as existing.
   - Lowercase via `tab.label.lowercase()` at render (Decision 4).

   Removing the size animation also removes the `alignByBaseline()` + fixed-`height` baseline drift
   (`:202`, `:207`).
10. **Seed `SyncOrchestrator._syncStatus` from prefs** (Decision 1) and simplify
    `SettingsViewModel.kt:36-38`. Comment the event-semantics caveat at the declaration.
11. **`TopAppBarContent` → `LibraryStatusLine`.** Replace the 45sp `displayMedium` app name with a
    ~20dp mono line: state dot, `SYNCED 2m` / `SYNCING…` / `OFFLINE`, source name, trailing settings.
12. **Build + ktlint.** Manual check: every tab and every detail screen, over both light and dark
    album art.

### Wave 2 — Songs (defines the shared row)

13. **Restyle `SongItem`.** Square 40dp artwork; title `titleMedium`/400; subtitle `artist · ★4` per
    Decision 2; right column of play count over duration, both mono tabular. Playing row: weight 700,
    accent, equaliser glyph, `· now playing` appended. Keep the accent on the **title only** — the
    subtitle stays muted, fixing the saturated-pink-at-12sp-Light problem.
14. **New `LibraryStrip` component** — filter field, live `n of N` count when filtered, active sort
    label, shuffle. Wires to the existing `LibraryViewModel._searchQuery` (`:84`) /
    `onSearchQueryChanged` (`:232`) and `SortOrder` — all verified present 2026-08-23.
    Replaces `SortFilterBar`, **but not in this wave alone.** `SortFilterBar` has four callers:
    `SongsTabScreen:246` (here), `FavoriteTabScreen:73` (task 19), `AlbumsTabScreen:205` and
    `ArtistsTabScreen:214` (**task 24 / task 25** — added there 2026-08-23; earlier drafts never
    swapped them, leaving both components alive at the end of the plan).
15. **Retire the search mode**: remove the `DockedSearchBarContent` branch and the `searchActive`
    state from `NavGraph.kt:96,250-262`. Delete `DockedSearchBarContent`
    (`ui/navigation/TopBarComponents.kt:52`). All line numbers verified exact 2026-08-23.
16. **Sticky letter headers** in `SongsTabScreenContent`, grouping with `toSidebarKey()`.
    **That helper is not shared** — it is `private fun Char.toSidebarKey()` duplicated in three
    files: `AlbumsTabScreen:54`, `ArtistsTabScreen:55`, `SongsTabScreen:52`. Extract it to a shared
    location first, or the new component cannot call it.
    Remove `AlphabeticalIndexSidebar` from this screen; keep the file until **Wave 4** removes its
    last caller (see task 22 — resequenced 2026-08-23).
17. ~~**Bottom content padding** = `MiniPlayerPeek` so the last row clears the bar.~~
    **ALREADY DONE — no-op, verified 2026-08-23.** `bottom = MiniPlayerPeek` is already applied in
    `SongsTabScreen:166`, `FavoriteTabScreen:70`, `HistoryTabScreen:88`, `PlaylistsTabScreen:158`,
    `AlbumsTabScreen:131`, `ArtistsTabScreen:124`, `AlbumDetailScreen:195` and
    `ArtistDetailScreen:306`. Skip this task; only re-check the padding if a list's container changes.
18. **Build + ktlint + manual.**

### Wave 3 — Screens that mostly inherit

Each is small; do them in this order and stop between each.

19. **Faves** — swap `SortFilterBar` (`FavoriteTabScreen:73`) for `LibraryStrip`; the rows are
    already new. **There is no sidebar on this screen** — earlier drafts said to remove one.
    `AlphabeticalIndexSidebar` has exactly three callers and Faves is not among them (see task 22).
20. **History** — `CollapsibleSection` headers to the new type and square corners; fix the 36dp
    `IconButton`s to 48dp (`CollapsibleSection.kt:84,94,110` — all three verified exact 2026-08-23);
    remove the section gradient borders (`:56-57` brush, `:70` border).
21. **Playlists** — restyle `PlaylistItem`, square the 2×2 collage (`PlaylistItem:121`), give the
    header strip a left label instead of the current empty spacer
    (`PlaylistsActionBar:73`, `Spacer(Modifier.weight(1f))`). Both verified 2026-08-23.
    Note `PlaylistItem:133` keeps its `titleMedium` → `Medium` (500) override by decision in task 3;
    if this restyle sets the name's weight explicitly, that override becomes redundant — remove it
    then rather than leaving two competing weights.
22. **MOVED TO WAVE 4 (task 25a) — do not delete the sidebar here.** Earlier drafts deleted
    `AlphabeticalIndexSidebar.kt` in this wave. **That breaks the build.** Its three callers are
    `SongsTabScreen:199` (removed in task 16), `AlbumsTabScreen:158` and `ArtistsTabScreen:164` —
    and Albums/Artists are not touched until Wave 4. Verified 2026-08-23.
23. **Build + ktlint + manual after each.**

### Wave 4 — Grids

24. **Albums** — square corners throughout (including the asymmetric shapes at
    **`AlbumItem.kt:86-88`** — `albumArtShape` / `albumInfoShape`; earlier drafts said 81-83, which
    drifted when Wave 0 edited this file), remove the gradient border, restyle the info block to match
    the row's type, add the equaliser glyph to the playing album, widen the gutter to `Spacing.md`.
    Extract the duplicated `OverlayIconButton` (**`AlbumItem.kt:164-215`** builds the same
    `Box` + `Color.Black.copy(alpha = 0.45f)` + `CircleShape` stack twice — confirmed).
    **Also swap `SortFilterBar` (`AlbumsTabScreen:205`) for `LibraryStrip`, and remove
    `AlphabeticalIndexSidebar` (`AlbumsTabScreen:158`).** Added 2026-08-23 — earlier drafts left both
    in place here while assuming task 14 and task 22 had already handled them.
25. **Artists** — square the name pill or replace it with plain type under the circle; give the 18dp
    overflow tap target its 48dp hit area (**`ArtistItem.kt:190`**, not 191).
    **Also swap `SortFilterBar` (`ArtistsTabScreen:214`) for `LibraryStrip`, and remove
    `AlphabeticalIndexSidebar` (`ArtistsTabScreen:164`).** Added 2026-08-23, same reason as task 24.

    **25a. Delete `AlphabeticalIndexSidebar.kt`** — moved here from task 22 on 2026-08-23. Only now
    is nothing referencing it: tasks 16, 24 and 25 remove its three callers, in that order. Confirm
    with a grep before deleting. This resolves the 9sp finding (`AlphabeticalIndexSidebar.kt:110`)
    by removal rather than repair. (Kept as “25a” rather than renumbered, so the task IDs in Wave 5
    and the cross-reference in task 22 stay stable.)

26. **Build + ktlint + manual.**

### Wave 5 — Consolidation

27. **Migrate remaining `.dp` literals** in touched files to `Spacing` / `IconSize`.
28. **Re-evaluate the `FrostedActionBar` extraction.** With borders and glass gone from the library,
    the five action bars may already have collapsed into `LibraryStrip` plus the detail-screen bars.
    Decide here rather than assuming the extraction is still worth it.
29. **Audit the 12 `noRippleClickable` sites** — count verified exact 2026-08-23
    (`ArtistItem` ×3, `AlbumItem` ×3, `SongItem` ×2, `TopBarComponents`, `SongOverflowMenu`,
    `CollapsibleSection`, `ArtistSubTabHeader`); keep it only where a custom pressed state is drawn,
    and add press states where it is removed.
30. **Tests** — see Verification.
31. **Design doc** at `docs/features/library-restyle/library-restyle-design.md`.

---

## Dependencies

**None.** Every element is existing Compose and existing model fields — `Song.playCount`,
`Song.rating`, `SortOrder.BY_PLAY_COUNT`, `PlayerUiState.queue`, `SyncOrchestrator.syncStatus`. No
version-catalog change, which is a large part of why E was chosen over the alternatives.

**All of the above verified present 2026-08-23** — `Song.kt:24,25`; `LibraryViewModel.kt:41`
(`BY_PLAY_COUNT`); `PlayerUiState.kt:11,12` (`queue`, `currentQueueIndex`) and `:9,10`
(`currentPosition`, `duration`, needed by task 8's underline); `SyncOrchestrator.kt:51,52`.

---

## Verification

Per-wave, before moving on:

- `./gradlew.bat ktlintFormat` then `ktlintCheck` passes
- `./gradlew.bat assembleDebug` succeeds
- `./gradlew.bat test` passes

Existing tests to check:

- `app/src/androidTest/.../LibraryScreenTest.kt` — may assert on visible tab text; lowercasing the
  pivot labels (Decision 4) could break those assertions.
- `NowPlayingScreenContentTest` — Now Playing is out of scope, but `titleMedium`'s weight change in
  Wave 0 touches it. Verify.
- Anything asserting on `SortFilterBar` or the search bar, both of which are removed in Wave 2.

New tests:

- `LibraryStripTest` — filter text change emits to the ViewModel; the `n of N` count is correct and
  hidden when the filter is empty; the sort label reflects `SortOrder`
- `SongItemTest` — playing state renders accent title, glyph, and "now playing"; rating renders `★4`
  with the right content description; rating `0` renders no star segment
- `SyncOrchestratorTest` — `syncStatus` starts at `Success(lastSyncTime)` when prefs hold a
  timestamp, and at `Idle` when they don't
- Letter-header grouping — reuse the `toSidebarKey()` cases (diacritics → base letter, CJK → `#`)

Manual, on a real device with the real library:

- **Contrast**: mini player over a light cover, a dark cover, and no cover. This is the finding the
  plan exists to fix — verify by eye, not by unit test.
- **Pivot**: swipe all six tabs both directions; confirm no label is ever sliced on the left, and the
  active label always lands on the 18dp margin. Check `playlists` specifically — the widest label and
  the tightest peek.
- **Filter across tabs**: type on Songs, swipe to Albums, confirm the field shows the same text and
  the count updates.
- **Letter headers**: scroll the full library; confirm headers stick and diacritic cases land under
  the right letter.
- **Greyscale**: enable the system greyscale accessibility filter and confirm the playing row is
  still identifiable.
- **Cold start**: force-stop, reopen, confirm the status line shows a real "synced" time before any
  sync has run.
- **Last row** clears the mini player on every tab.

---

## Related

- [[wave-0-prompt]] — the Wave 0 session handoff, **superseded**; kept as a record, with a table of
  the three “verified facts” in it that turned out to be wrong
- [[ui-audit]] — code-consistency audit of the same surface
- [[ui-redesign-plan]] — established the Zune direction this plan corrects
- [[process]] — workflow this plan follows
- [[style-guide]] — naming and state-hoisting conventions

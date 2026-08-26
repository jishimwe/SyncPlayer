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
| Header chrome before any content | ~180dp of a ~640dp viewport — **re-measured 2026-08-26 after Waves 0–5: 188dp of app chrome, so this finding was not yet fixed.** After Wave 6: **246dp to the first song**, down from 271dp. Tasks 34/35 predicted ~223dp; the strip stops at 56dp, not 32dp, because a 48dp `IconButton` sets its height — see the Wave 6 progress block |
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
- **Three** data-layer changes: seeding `SyncOrchestrator._syncStatus` from prefs (see Decision 1);
  three `COUNT(*)` queries on `SongDao` to give the filter strip its `n of N` denominator
  (**added 2026-08-24** by Wave 2's design review — the earlier "one data-layer change" was written
  before anyone checked where `N` comes from; it is not derivable from what the screens receive.
  See task 14c); and correcting `SongDao.searchArtists` to group by `albumArtist` like
  `getAllArtists` does (**added 2026-08-25** by Wave 4's design review — the two queries select
  different populations, so filtering the Artists tab changes what an artist *is*. See task 25b)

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
   *Qualified 2026-08-24: visually true, functionally true only if task 11 keeps the search icon.
   Search's replacement (`LibraryStrip`, task 14) does not arrive until Wave 2, so dropping the icon
   in Wave 1 would leave a release with no way to find a song. See the cross-wave note at the end of
   Wave 1.*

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

**⛑ RE-EXAMINED AND CONFIRMED 2026-08-26, with the populated row finally on a screen.** This
decision was the plan's largest divergence from the *Merge or Commit* artifact, whose Direction E
mockup draws `★★★★☆` — and which cut Direction C's heat bar specifically *because* five stars were
already carrying the row's graphic load. So removing them left the row with no graphic element at
all, and that was worth re-opening once there was something to look at. It was re-opened, and the
compact form **stands**, now on measured grounds rather than the estimate above:

1. **Ratings cluster at 0, 4 and 5 in this app**, because the only threshold anything acts on is
   `getSongsByMinRating(minRating = 4)` (`SongDao:177-180`). The `Rating` enum does define
   `POOR`/`FAIR`/`GOOD` (1–3), but nothing surfaces them. So the two *visible* rated states would be
   `★★★★☆` and `★★★★★` — **one glyph out of five apart, which has to be counted**, where `★4` and
   `★5` differ by the whole character. Five stars would be *less* scannable here, not more. Neither
   this plan nor the artifact made this argument; it depends on the data model, not on taste.
2. **The width estimate above was right.** On the 360dp design target (13b's 191dp text column),
   `Casseurs Flowters` is ~100dp, so `★4 · now playing` lands at ~189dp and just fits, while five
   stars in the same row needs ~234dp and **truncates the artist by ~43dp**. Rated-and-playing is a
   real state — it is in `shots6/16_songs_tab_populated.png`.
3. **The drawn star and the rendered star are not the same object.** The artifact's mockup controls
   its own glyph weight; `Icons.Default.Star` at `RatingStarSize` (12dp) is a solid filled shape that
   already reads heavier than the 12sp Light text beside it. Five would be a block of texture, which
   is exactly what this decision predicted.

**Do not re-open this again on the grounds that the mockup drew five stars.** That is now a known,
deliberate divergence with the reasoning recorded. *(One refinement was raised and not taken: the
star's optical weight slightly exceeds the text. If it ever bothers anyone, the fix is
`RatingStarSize` or an outlined glyph — not the count.)*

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

**Left spine at ~~18dp~~ 16dp (`Spacing.lg`).** Header, pivot, strip, artwork and mini-player art all
align to it. Nothing in the app currently shares a margin.
**⚑ Contested 2026-08-24 — recommend 16dp.** 18dp is off the 4dp grid and absent from the `Spacing`
scale Wave 0 shipped (4/8/12/16/24/32, `ui/theme/Dimens.kt`), so every use of it is a literal that
Wave 5 task 27 then has to migrate to a token that does not exist. `Spacing.lg` (16dp) is on-grid, is
already a token, and matches Material's default list-item margin. Reasoning in task 9a. If 18dp wins
on looks, add `Spacing.spine = 18.dp` and reference the token everywhere — do not scatter the literal.
**⛑ DECIDED — 16dp**, and every wave since has built to it (`SongItem`, `LibraryStrip`, `PlaylistItem`,
the pivot header all use `Spacing.lg`).
**⚑ CORRECTED 2026-08-25 — the rule was still not true, and no task owned the reason.** Wave 4's
review measured the actual left edges after three waves: mini-player art **8dp**, pivot label
**16dp**, album tile **16dp**, song row and strip **24dp**. The cause is a single line nothing
accounts for — `HomeScreen:359` wraps the `HorizontalPager` in `padding(horizontal = 8.dp)`, so
everything on a tab is offset by 8dp while the pivot and mini player, which are siblings in
`NavGraph`'s overlay, are not. Building each item to `Spacing.lg` was necessary and never sufficient.
**Resolved in task 24a**, in its own commit: the pager padding goes, and the two grids take
`contentPadding` of `Spacing.lg`. The mini player stays at 8dp — it is Wave 1's, complete, and noted
for Wave 5.

**Type**

| Role | Style | Weight | Notes |
|---|---|---|---|
| Pivot header | `displaySmall` | 200 | lowercase, one size for active *and* inactive. Weight set at the `CustomTabRow` call site, **not** in `Type.kt` — `displaySmall` has three other consumers |
| Row title | `titleMedium` | 400 | |
| Playing row title | `titleMedium` | 700 | plus accent colour |
| Row subtitle | `bodySmall` | 300 | `artist · ★4` — **amended 2026-08-26 (task 33): `artist · album` when `rating == 0`, `artist · ★4` once rated.** The subtitle always carries two segments; on a freshly scanned library the original form rendered the artist alone |
| Numerals | `labelMedium`, mono | 500 | `fontFeatureSettings = "tnum"` |
| Letter header | `headlineSmall` | 200 | `onSurface` at **50%** (`Opacity.inactivePivot`) — *corrected 2026-08-24; 24% is the value the ⚑ note below rejects* |
| Section header | `headlineSmall` | 200 | *Added 2026-08-25 (task 20c) — the same role as the letter header: a sticky bar naming the group under it. History's three sections are the only users. Count alongside it in the Numerals style, not concatenated into the title.* |
| Strip labels | `labelSmall`, mono | 600 | `.13em` tracking, uppercase |

**Colour** — active pivot is accent, inactive is `onSurface` at 24% opacity. Accent appears on: the
active pivot label, the playing row's title, the equaliser glyph, the mini-player progress underline
and the active sort label. Nowhere else.
**⚑ CORRECTED 2026-08-24 — 24% fails contrast; use 50%.** `onSurfaceDark` `#E5E2E1` at 24% over
`surfaceDark` `#141313` is **1.94:1**. The pivot label (`displaySmall`, 36sp) and the letter header
(`headlineSmall`, 24sp) are both large text, so the floor is **3:1**, and today's inactive tab is
**14.4:1** at full opacity. Left as drafted, this plan repairs a 1.73:1 finding in Wave 1 and creates
a 1.94:1 one in the same wave.
**Both themes must clear 3:1, and light is the binding constraint** — an earlier 2026-08-24 revision
computed dark only and landed on 45%, which gives light just **2.84:1** and still fails.
Per-theme floors: dark α ≥ 0.376, light α ≥ 0.470. **Use α = 0.50** — dark 4.38:1, light 3.27:1,
the first round value clearing both. (0.45 → dark 3.77:1 / light 2.84:1 ✗.)
Applies here, to task 9 and to the Wave 2 letter headers. Working in task 9e.

**Playing state is coded four ways** so it survives greyscale and colour blindness: weight 700,
accent colour, an equaliser glyph, and the words "now playing" appended to the subtitle.

---

## Tasks

> **Plan health — audited 2026-08-23, Waves 1 and 2 design-reviewed 2026-08-24.** Every falsifiable claim in
> Waves 0–5 has been checked against the code, and Waves 1 and 2 were additionally reviewed for
> design soundness — a stronger bar, described at each wave. (An earlier revision of this line
> claimed Waves 1–5; that was never true.) Corrections are inline and dated; text marked *verified* was confirmed accurate and does
> not need re-checking.
> **Wave 0 is complete** (6 commits, `be06af7`…`6dfd61a`; 199 unit + 79 instrumented tests passing).
> **Wave 1 is complete** (4 commits, `7e54a0d`…`db1edff`; 227 unit + 86 instrumented tests passing).
> **Wave 2's code is complete** — tasks 13, 16a, 14 and 15 landed 2026-08-24 in `914ca04`,
> `3481291`, `fea5e08` and `dc48f14`; **task 16 landed 2026-08-25**, and task 18's automated half
> passes. **249 unit + 101 instrumented tests pass, the latter for the first time ever (2026-08-25,
> on a Galaxy Tab S11 Ultra).** Tasks 18 and 23's manual checks are done bar two, noted in task 23.
> **Wave 3 is complete** — tasks 19, 20 and 21 all landed 2026-08-25; its manual checks ran on the
> device bar two, both recorded in task 23.
> **Wave 4 is complete** (5 commits, `5c57a6c`…`0f0a6f8`; 249 unit + 102 instrumented passing),
> plus `5372bbe`, which fixed an inverted play/pause icon the wave surfaced but did not cause.
> **Wave 5 is complete bar task 31** (5 commits, `2095aa7`…`25e6988`; 255 unit + 127 instrumented,
> the latter verified on a phone 2026-08-26). The design doc (task 31) is outstanding.
> **Wave 6 is complete** (7 commits, `c9c93cd`…`abc8dd3`; 255 unit + 130 instrumented, verified on a
> phone). Tasks 39 and 40 were raised by its own verification pass and closed the same day — added 2026-08-26 after the restyle was seen running on a
> phone for the first time. It is the only wave written from a screenshot rather than from the code,
> and it exists because the design was specified for a library in use and never asked what it looks
> like on the first run.
> Waves 3–5 were specified but **not** design-reviewed. Task 19 got that treatment while being
> implemented and needed six corrections; **tasks 20 and 21 were reviewed properly on 2026-08-25,
> before implementation, and carry three ⚑ decisions.** **Wave 4 has since had it too** (2026-08-25,
> before any code) — six wrong line numbers, two instructions that would have deleted a playing
> indicator, one component the type system rejects, a whole file nothing was deleting, and a
> cross-wave instruction inherited from Wave 3 that is false on these screens. Six ⚑ points, all
> decided. See its own review block. **Wave 5 was reviewed last** (2026-08-25, after Wave 4 landed)
> and found a different failure mode: not wrong claims, but tasks that had gone **stale** while later
> waves worked underneath them — a count Wave 4 invalidated, an extraction whose premise dissolved,
> and thirteen carry-forwards filed against the wave that its five task lines never mentioned. Five
> ⚑ points, all decided.
> **Every wave in this plan has now been design-reviewed before its code.**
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
>
> **Design review — 2026-08-24.** A second pass reviewed **Wave 1 only**, asking a different question:
> not "is this claim true?" but "is this implementable and well-designed as written?" Tasks 8–12 are
> rewritten in place with the answer. Two findings escape Wave 1 and are applied to the shared
> sections above — the **24% inactive opacity** in §Visual specification fails contrast (see task 9e)
> and the **18dp left spine** is not expressible in the `Spacing` scale Wave 0 shipped (task 9a).
> **Wave 2 has since had this treatment** (2026-08-24), then **Wave 3's tasks 20/21**, **Wave 4**
> and **Wave 5** (all 2026-08-25) — each producing the same class of finding, five waves running.
> **The whole plan has now been design-reviewed before its code**, which was true of no wave when it
> was first written.
> **The pattern is strong enough to state as a rule:** every wave reviewed *before* code landed
> near-mechanically; both reviewed *during* code (tasks 16, 19) had to be rewritten mid-flight.
> **Wave 5 added a second rule.** Its tasks were not wrong when written — they went stale while later
> waves worked underneath them, and a follow-up filed as "note it for Wave 5" at the point of
> discovery is invisible to anyone reading that wave's task list. **File follow-ups in the target
> wave's task list, not only where they are found.**

### Wave 0 — Foundation — **COMPLETE**

Landed 2026-08-23 in `be06af7`…`6dfd61a` (6 commits). Handoff record: [[wave-0-prompt]].
*Hashes updated 2026-08-24: an earlier revision cited `6b31041`…`a37d1fb`, from before the two
duplicate `Untitled.base` commits were squashed. Those hashes are unreachable once the
`backup/pre-squash` branch is deleted.*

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

### Wave 1 — Global chrome — **COMPLETE**

Landed 2026-08-24 in `7e54a0d`…`db1edff` (4 commits), specified in `346ed05`. 227 unit + 86
instrumented tests pass — no regressions. Order worked was 8 → 10 → 11 → 9 → 12, as specified.
All six ⚑ DECIDED points were applied as written.

**Carried forward — resolve before or during Wave 2:**
- **Two accents are live side by side.** Wave 1's new code (mini-player underline, active pivot
  label, syncing dot) uses `LocalExtendedColorScheme.current.accentColor.color` — the M3-generated
  accent (`accentColorDark #FFB2B8` / `accentColorLight #B9003A`). The 23 sites Wave 0 migrated use
  `brandAccent` (`#FF1D58`). Repo-wide the split is 23 `brandAccent` vs 21 `accentColor.color`,
  neither wrong, but they are different colours rendering adjacent.
  **Wave 2 specs “accent” for the playing-row title, the equaliser glyph and the active sort label
  without saying which one.** Decide before task 13, or that task stalls on it.
  **⛑ DECIDED 2026-08-24 — semantic accent is `accentColor.color`.** Every accent Wave 2 introduces
  — playing-row title, equaliser glyph, active sort label — reads
  `LocalExtendedColorScheme.current.accentColor.color`, never `brandAccent`. Two reasons, in order:

  1. **`brandAccent` fails AA on the playing-row title in light theme.** (§Scope excludes light
     theme, but its rule is *“does not make it worse”* — and reason 2 decides this on dark alone,
     so the decision does not rest on an out-of-scope theme.) `#FF1D58` on
     `surfaceLight #FDF8F8` is **3.58:1**. The title is `titleMedium` at 16sp/700 — roughly 12pt bold,
     which is *not* WCAG large text, so the floor is **4.5:1**, not 3:1. `accentColor.color` gives
     **6.39:1** light and **10.87:1** dark. This is the same class of finding as the 1.73:1 mini-player
     one, and it is exactly the “saturated pink at 12sp Light” problem task 13 says it is fixing.
  2. **It is what renders adjacent.** Wave 1's underline, pivot label and syncing dot are all
     `accentColor.color`; a `brandAccent` playing row would sit directly beneath them.

  `brandAccent` is *not* being removed — it stays on the decorative chrome Wave 0 migrated it to
  (gradients, borders). Most of those sites are deleted by Waves 3–5 anyway; whatever survives is
  Wave 5 task 28's problem. Do not migrate them in Wave 2.

  Current split, re-counted 2026-08-24 (call sites, excluding `Color.kt` / `Theme.kt` definitions):
  `brandAccent` in `AlbumItem`, `AlbumDetailScreen`, `CollapsibleSection`, `FrostedGlassPill`,
  `PlaylistsActionBar`, `SortFilterBar`, `ArtistSubTabHeader`, `HistoryTabScreen`;
  `accentColor.color` in `MiniPlayer`, `TopBarComponents`, `LibraryStatusLine`, `SongItem`,
  `ArtistItem`, `PlaylistItem`, `SeekBar`, `PlayerControls`, `SongOverflowMenu`,
  `NowPlayingWidgetPreview`. Note `SongItem` already uses the right one, and `SortFilterBar` — the
  component task 14 replaces — is the only `brandAccent` site Wave 2 touches at all.
- **Two deviations accepted in task 8, both one-line changes if unwanted:** the mini-player
  play/pause button keeps its accent tint (§Visual specification's “accent nowhere else” rule says
  it should not, but task 8's own a–h breakdown never mentions the button); and the mini-player
  keeps 8dp internal horizontal padding rather than aligning its artwork to the new 16dp spine.
- **Not yet verified by eye:** light theme at the new 50% pivot opacity (3.27:1, the tighter of the
  two themes) and font scale 1.3. The tab row's fixed height is now gone entirely rather than
  clamped, so it should grow rather than clip — untested.

Fixes both critical contrast findings. Every screen changes at once, by necessity.

> **Design-reviewed 2026-08-24.** The 2026-08-23 audit asked whether Wave 1's *facts* were true.
> This pass asked whether Wave 1 is *implementable and well-designed as written*, and tasks 8–12 are
> rewritten below. Four things the earlier draft did not have:
> 1. **The contrast maths, computed rather than asserted.** Task 8's headline claim holds — see the
>    table in task 8 — but the wave's own colour rule (§Visual specification: *inactive pivot is
>    `onSurface` at 24%*) produces **1.94:1** on a `displaySmall` label, which needs 3:1. Wave 1 as
>    drafted fixes a 1.73:1 finding and introduces a 1.94:1 one.
> 2. **The mini-player second line does not fit on a phone.** `1:50 / 3:34 · UP NEXT 12` in
>    monospace needs ~185dp; the text column is 132–183dp on 360–411dp devices. Arithmetic in task 8.
> 3. **The two tab-row spacers do opposite jobs.** Under left-edge pinning the leading one becomes
>    dead scroll range and the trailing one becomes *load-bearing* — and at `viewPortWidth / 4` it is
>    roughly half the width the last tab needs. Both resolved in task 9.
> 4. **Task 11 depends on three things that do not exist** — a source concept, a connectivity
>    observer, and a relative-time formatter. The Dependencies section's "None" is wrong for this
>    task; see the correction there.
>
> **Order changed to 8 → 10 → 11 → 9 → 12.** Task 10 must precede task 11, which consumes it. Task 9
> is the most intricate and the most likely to need iteration, so it goes last, where it cannot block
> the rest of the wave. The numbering below is kept in its original order so cross-references stay
> stable; work them in the order just given.
>
> **All six ⚑ HUMAN points were decided 2026-08-24.** Each is resolved inline below and summarised
> here. The implementer applies them as written and does **not** re-open them:
>
> 1. **Inactive pivot opacity — `α = 0.50`.** Dark 4.38:1, light 3.27:1. Not 24% (fails both) and
>    not 45% (fails light at 2.84:1).
> 2. **Left spine — `Spacing.lg` (16dp).** On-grid and already tokenised; 18dp is rejected.
> 3. **Mini-player second line — `-1:44 · UP NEXT 12`**, with `maxLines = 1` + ellipsis.
> 4. **Underline anchor — full bar width**, drawn as the bar's bottom edge.
> 5. **Pivot discoverability — accept it.** Do **not** reorder `LibraryTab`: the selected tab is
>    persisted **by ordinal** (`LibraryViewModel.kt:75-79`, `LibraryTab.entries.getOrElse(savedOrdinal)`),
>    so reordering would silently move every existing user to a different tab on upgrade. Revisit on
>    device after the wave lands if it reads badly.
> 6. **Deferrals confirmed** — “source name” moves to Phase 8; `OFFLINE` is dropped from this wave.
>
> If something *else* turns out to be a taste call, stop and ask rather than picking.

8. **`MiniPlayer.kt` — flat and opaque.** Delete both frosted layers (`:98` `frostedGlassRendered`,
   `:109` `frostedGlass`) and the gradient border (`:96`). All verified 2026-08-23, including that
   the component genuinely has no existing progress indicator. Solid
   `surfaceContainerHigh`, square, full-bleed, hairline top rule. Title gets a 2dp accent underline
   scaled to `currentPosition / duration` — this is the progress indicator, replacing the bar the
   component never had. Second line becomes `1:50 / 3:34 · UP NEXT n` in mono, where
   `n = queue.size - currentQueueIndex - 1`. **This single task resolves the 1.73:1 finding.**

   **EXPANDED 2026-08-24.** The five bullets above are correct in direction and incomplete in
   specification. What follows is what an implementer actually needs.

   **8a · The 1.73:1 claim is TRUE — verified by computation, not assertion.** The finding is caused
   by the *backdrop*, not the text: `frostedGlassRendered` samples whatever album art is behind it,
   so the subtitle's contrast is a function of the scrolled cover. A solid `surfaceContainerHigh`
   makes the backdrop deterministic, and every candidate foreground clears AA on it:

   | Foreground | on `surfaceContainerHighDark` `#2B2A2A` | on `surfaceContainerHighLight` `#EBE7E7` |
   |---|---|---|
   | `accentColor` (`#FFB2B8` / `#B9003A`) | **8.4:1** | **5.5:1** |
   | `accentColor` @ 85% alpha — today's subtitle | **6.5:1** | **4.7:1** |
   | `onSurface` (`#E5E2E1` / `#1C1B1B`) | **11.1:1** | 15.9:1 |
   | `onSurfaceVariant` (`#C7C6CA` / `#46464A`) | **8.4:1** | **7.7:1** |

   So the claim holds *whatever* the implementer does with the text colours — which is exactly why
   they must be pinned rather than left to inference. **Pin them:** title `onSurface`, second line
   `onSurfaceVariant`. Not accent. §Visual specification already says accent appears on "the
   mini-player progress underline" and "nowhere else" — the current code accents both text lines
   (`MiniPlayer.kt:64-69`, plus `.copy(alpha = 0.85f)` on the subtitle), and that is what changes.
   The light column is recorded for completeness only; light theme stays out of scope, and the
   85%-alpha row at 4.7:1 is the reason to drop the alpha rather than keep it.

   **8b · The bar barely separates from the page, so the hairline is load-bearing.**
   `surfaceContainerHighDark` on `surfaceDark` is **1.30:1**. Without a rule the bar has no visible
   top edge. Use `outlineVariant` (`#46464A` dark) at 1dp, drawn with `Modifier.drawBehind` +
   `drawLine` at `y = 0` rather than a `border`, so it does not inset the content.

   **8c · "Full-bleed" cannot be done inside `MiniPlayer.kt`.** The insets that make it a floating
   pill live in **`NavGraph.kt:313-321`** — `padding(start = 8.dp, end = 8.dp, bottom =
   MiniPlayerBottomMargin + navBarBottom)`. Task 8 must edit `NavGraph.kt` too:
   - Drop the horizontal padding and the bottom margin from that `Box`.
   - Move the navigation-bar inset *inside* `MiniPlayer`, as bottom `padding` on the content Row with
     the background painted behind it. Otherwise a full-bleed bar either floats above the nav bar
     (a stripe of `surface` under it) or puts its controls under the gesture bar.
   - `MiniPlayerPeek` (`MiniPlayer.kt:47`) is `MiniPlayerHeight + MiniPlayerBottomMargin * 2` = 96dp
     and feeds **nine** list `contentPadding` sites *and* the collapsed player-sheet offset
     (`NavGraph.kt:115`). Full-bleed makes the correct value `MiniPlayerHeight` — the nav-bar inset
     is already added separately at `NavGraph.kt:115`. Change the constant; do not change the nine
     call sites. `MiniPlayerBottomMargin` then has one remaining consumer to remove and can be
     deleted. **This is the part of task 8 most likely to be missed** — the plan previously read as
     a single-file change.
   - `PillShape` (`RoundedCornerShape(16.dp)`) → `AppShapes.none`. `InfoBackgroundShape` and the
     `Layer 1` Box that uses it are deleted with the glass.

   **8d · Guard the progress fraction.** `currentPosition / duration` is a division by zero whenever
   `duration == 0L` — which is not hypothetical: `PlayerUiState()` defaults it to 0, the
   `MiniPlayerPreview` at `MiniPlayer.kt:240` constructs exactly that state, and
   `PlayerRepositoryImpl` only populates `duration` once the controller reports it. `Long / 0L`
   throws; `Float / 0f` yields `NaN`, which propagates into layout. **Reuse the pattern already in
   `SeekBar.kt:62-64`** — `duration.coerceAtLeast(1L)`, then `.coerceIn(0f, 1f)`. It is the same
   problem, already solved, in the same package.

   **8e · Guard the up-next count.** `queue.size - currentQueueIndex - 1` does not throw, but
   `currentQueueIndex` defaults to `-1` (`PlayerUiState.kt:12`) and `PlayerRepositoryImpl.kt:96`
   re-reads it as `mediaController?.currentMediaItemIndex ?: -1`, so an index of `-1` against a
   populated queue yields `queue.size` — one too many, silently. Compute
   `(queue.size - currentQueueIndex - 1).coerceAtLeast(0)` and **omit the whole segment when it is 0
   or when `currentQueueIndex < 0`**, the same way Decision 2 omits `★0`.

   **8f · The second line does not fit. This needs a shorter string.** `MonoTabularNumerals`
   (`Type.kt:139`) is `FontFamily.Monospace` at `labelMedium` — 12sp with 0.5sp tracking, so
   ~7.7dp per character on the platform mono face. Budget on a 393dp Pixel:

   | Element | dp |
   |---|---|
   | left spine | 18 |
   | artwork | 56 |
   | gap | 12 |
   | control cluster (40 + 54 + 40) | 134 |
   | end padding | 8 |
   | **text column, 393dp device** | **165** |
   | text column, 360dp device | 132 |
   | text column, 411dp device | 183 |

   `1:50 / 3:34 · UP NEXT 12` is 24 characters ≈ **185dp**. It overflows on every common phone width
   at font scale 1.0, and by 30% more at the first accessibility font step. The mono face is what
   makes this deterministic — there is no proportional slack to absorb it.

   **⚑ DECIDED 2026-08-24 — use `-1:44 · UP NEXT 12`.** Options considered, all of which fit:
   - `-1:44 · UP NEXT 12` — 18 chars ≈ 139dp. Remaining time rather than elapsed/total; the underline
     already carries the fraction, which makes the total redundant. **Recommended.**
   - `1:50 / 3:34` — 11 chars ≈ 85dp. Keeps the plan's wording, drops the queue count entirely.
   - Keep the full string and buy width: artwork 56dp → 48dp (+8dp), or drop skip-previous (+40dp —
     a composition change, though it is reachable from Now Playing and the notification anyway).

   Whatever is chosen: `maxLines = 1`, `overflow = TextOverflow.Ellipsis`, so an unforeseen width
   degrades instead of wrapping inside an 80dp bar.

   **8g · The underline needs a width anchor and a semantics node.**
   - *Anchor.* "Scaled to `currentPosition / duration`" does not say scaled *within what*. The title
     sits in a `weight(1f)` Column, so its measured text width changes with every track — anchoring
     to it would put the same 50% at a different pixel per song.
     **⚑ DECIDED 2026-08-24 — full bar width**, drawn as the bar's bottom edge: conventional,
     unambiguously progress, and a fixed learnable position. (The text column's width was the
     plan's original intent; rejected because it moves per track.)
   - *Interactivity.* It must be **non-interactive**. `NavGraph.kt:322-360` puts a `pointerInput`
     drag handler on the mini-player Box for the sheet gesture, and it consumes drags; a seekable
     underline would need gesture arbitration this wave does not sanction. Do not make it draggable,
     and do not make it look draggable — no thumb.
   - *Accessibility.* A 2dp decorative line is invisible to TalkBack. The second line's `1:50 / 3:34`
     text is the accessible equivalent and is already read; add
     `Modifier.semantics { progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f) }` on the
     bar container for parity, and give the container's `clickable` an `onClickLabel` — it has none
     today, so opening Now Playing is announced as an unlabelled click.
   - *Discoverability.* A 2dp accent rule reads as an underline before it reads as progress. It is
     legible as progress only because it *moves*, and it only moves while playing:
     `PlayerRepositoryImpl.startPositionUpdates()` polls every 500ms and **only while
     `isPlaying == true`** (`:200-201`). Paused, it is a static accent underline of arbitrary length.
     That is acceptable — and it is precisely why the second line must keep a numeric time. The text
     is the fallback that makes the line interpretable at rest.

   **8h · No test covers this component.** There is no `MiniPlayerTest`, instrumented or otherwise.
   Extract `progressFraction(position, duration)`, `upNextCount(queueSize, index)` and the
   second-line builder as `internal` pure functions and unit-test them — cheap, and it pins exactly
   the three edge cases above without an instrumented run. Added to Verification.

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

   **RESOLVED 2026-08-24 — both open questions, plus four things the draft did not raise.**

   **9a · The margin: use `Spacing.lg` (16dp), not 18dp.** ⚑ **DECIDED 2026-08-24 — 16dp.**
   §Visual specification declares an 18dp left spine that "header, pivot, strip, artwork and
   mini-player art all align to". Wave 0 then shipped `Spacing` as 4/8/12/16/24/32
   (`ui/theme/Dimens.kt`) — **the plan's own spine value is not expressible in the plan's own token
   set**, and Wave 5 task 27 exists to migrate `.dp` literals *into* those tokens. Introducing an
   18dp literal in Wave 1 creates the exact debt Wave 5 is meant to retire.
   **Recommendation: make the spine 16dp** — on the 4dp grid, already a token, and Material's default
   list-item margin, so rows and headers line up with the platform instead of sitting 2dp off it.
   Amend §Visual specification's "Left spine at 18dp" to 16dp if this is accepted.
   If the 18dp look is genuinely wanted, it must land as a named token — `val spine: Dp = 18.dp` in
   `Spacing` — and every Wave 1–5 reference must use it. Do not scatter the literal.
   *Either way, the Row's `padding(horizontal = 8.dp)` at `:161` becomes
   `padding(start = spine, end = 0.dp)`; the trailing edge is the spacer's job now, not padding's.*

   **9b · Leading spacer: delete it. Trailing spacer: keep it — and it is currently too small.**
   This is the substantive half of the question, and the two spacers answer it in opposite directions.
   - *Leading.* Its only purpose was to let the first tab reach the **centre**. Under left-edge
     pinning, tab 0 already sits at the spine when `scrollState.value == 0`, so the spacer becomes
     pure dead scroll range that the user can drag the whole row out of. **Delete it.**
   - *Trailing.* Removing it strands the last tab, exactly as suspected. The scroll range is
     `maxValue = contentWidth − viewportWidth`, and pinning the last tab needs
     `maxValue ≥ lastTabX − spine`. Substituting `contentWidth = lastTabX + lastTabWidth + trailing`
     gives the requirement **`trailing ≥ viewportWidth − lastTabWidth − spine`**. On a 393dp device
     with `playlists` at ~160dp and a 16dp spine, that is **~217dp**. `halfViewportDp` supplies
     `393 / 4 ≈ 98dp` — **less than half of what is needed**, so `playlists` would stop ~119dp short
     of the spine and sit pinned to the right edge instead. It is under-sized *today* as well; the
     centring formula merely hid it, because centring the last tab needs only
     `viewportWidth/2 − lastTabWidth/2 ≈ 117dp` and the coercion at `:231` quietly absorbed the rest.
   - **Set it to `(viewPortWidthDp − spine − lastTabWidthDp).coerceAtLeast(0.dp)`**, reading
     `lastTabWidth` from `tabBounds[LibraryTab.entries.last()]` — already recorded at `:186-190`.
     Over-provisioning to a flat `viewPortWidthDp` also works and is simpler, at the cost of letting
     the user drag `playlists` off the left edge into blank space.
   - **Rename `halfViewportDp` → `trailingSpacerDp`.** The name has been wrong since it was written,
     and it is now the only spacer left.

   **9c · The `LaunchedEffect` keys are now incomplete.** `LaunchedEffect(selectedTab, viewPortWidth)`
   (`:227`) fires on first composition, before `tabBounds` holds the last tab's width — so the
   trailing spacer is still 0, `scrollState.maxValue` is too small, the coercion at `:231` clamps the
   target, and the restored tab (`LibraryViewModel.kt:77-78`) lands wrong on cold start. Add the last
   tab's width to the key set, or key on `scrollState.maxValue`. The current code is safe only
   because the centring target for a mid-row tab happens to fit inside the under-sized range.

   **9d · Opacity-instead-of-size is right, and removing the baseline hack is safe — because of the
   size change, not despite it.** Once every label renders at one size, `alignByBaseline()` and
   `Modifier.height(textHeight)` have nothing left to correct: identical line boxes under
   `Alignment.Bottom` align by construction. (`textHeight` at `:146` is also a latent unit bug —
   `displaySmall.lineHeight.value.dp` takes an **sp** number and relabels it **dp**. Deleting it
   removes the bug rather than fixing it, which is the right outcome.)
   Two consequences the draft did not state:
   - **The Row's fixed height must go too.** `:158` is `height(activeFontSize.toDp() + 24.dp)` = 60dp.
     With every label at `displaySmall`'s 36sp/44sp line box plus 8+8 vertical padding, the content
     needs exactly 60dp at font scale 1.0 and **~73dp at scale 1.3** — it clips. Replace with
     `heightIn(min = …)` or let it wrap. The old code survived this only because inactive labels were
     smaller.
   - **⚑ DECIDED 2026-08-24 — accept it; do NOT reorder the enum.** The row gets much wider: all
     six labels at 36sp is ~800dp of content against a 393dp viewport, so two to three labels are
     visible where three to four are today. Combined with left-pinning and `SONGS` being the *third*
     entry (`Screens.kt:36-41` — HISTORY, FAVORITES, SONGS, ALBUMS, ARTISTS, PLAYLISTS), a cold start
     shows `songs albums artists…` with **no visual hint that `history` and `faves` exist to the
     left**. That is the Zune pivot behaving correctly.
     **Reordering the enum was considered and rejected**: the selected tab is persisted **by ordinal**
     (`LibraryViewModel.kt:75-79` reads `PREF_SELECTED_TAB` via `LibraryTab.entries.getOrElse(...)`),
     so changing the order would silently land every existing user on a different tab after upgrade.
     Leaving scroll at 0 on cold start was also rejected — it contradicts left-pinning and makes the
     active tab's position inconsistent between first paint and every later selection.
     Revisit on device once the wave lands if it reads badly.

   **9e · 24% inactive opacity fails contrast — and this is the wave's own regression.**
   `onSurfaceDark` `#E5E2E1` at 24% over `surfaceDark` `#141313` is **1.94:1**. A 36sp label is large
   text, so the floor is 3:1, and today's inactive tab — full-opacity `onSurface` — is **14.4:1**
   (an earlier 2026-08-24 revision said 11.1:1; that is the mini-player figure, measured against
   `surfaceContainerHigh` rather than the page `surface`). Wave 1
   as drafted would *repair* a 1.73:1 finding in the mini player and *create* a 1.94:1 one in the tab
   row, three tasks apart.
   **Light theme is the binding constraint and an earlier 2026-08-24 revision missed it**, computing
   dark only and recommending 45% — which leaves light at **2.84:1**, still failing.
   Per-theme floors for 3:1: dark α ≥ 0.376, light α ≥ 0.470.
   **⚑ DECIDED 2026-08-24 — α = 0.50**: dark **4.38:1**, light **3.27:1**, the first round value that
   clears both. For AA 4.5:1 in both themes the floor would be α ≥ 0.604.
   The Zune look survives 50%; it does not survive being illegible.
   **This applies to §Visual specification's "Colour" line and to the letter headers in Wave 2**
   (`headlineSmall` at "`onSurface` at ~24%" — same 1.94:1, same fix). Change it once, in the
   §Visual specification table, rather than per task.

   **9f · `ExtraLight` is available — verified 2026-08-24.** `Type.kt:31-38` registers
   `FontWeight.ExtraLight` against `R.font.nunito_sans` with `FontVariation.weight(200)`, so the
   call-site `.copy(fontWeight = FontWeight.ExtraLight)` resolves on the variable font and does not
   fall back to `FontFamily.SansSerif`. It overrides `displaySmall`'s `ExtraBold` default
   (`Type.kt:100-104`), which is the intent and matches Wave 0 task 2's decision not to retarget the
   role.

10. **Seed `SyncOrchestrator._syncStatus` from prefs** (Decision 1) and simplify
    `SettingsViewModel.kt:36-38`. Comment the event-semantics caveat at the declaration.

    **VERIFIED AND EXPANDED 2026-08-24.**

    **10a · Decision 1's consumer claim is correct — the repo-wide list is exactly two.**
    `syncStatus` has one production consumer, `SettingsViewModel.kt:31`, which flows into
    `SettingsUiState.syncStatus` and is rendered as text by `SyncStatusCard`
    (`SettingsScreenContent.kt:106-117`). `lastSyncTime` has one more, the fallback at `:36-38` that
    this task removes. **Nothing in the widget, Android Auto / `MediaBrowseTree`, `PlaybackService`
    or any notification path references `syncStatus`, `SyncStatus` or `lastSyncTime`** — grepped
    repo-wide 2026-08-24. `SyncOrchestrator` itself is injected in exactly two places,
    `MainActivity.kt:17` (which calls `syncIfSignedIn()`) and `SettingsViewModel.kt:23`. No consumer
    treats `Success` as an event, so the semantics change is safe to make.

    **10b · Add a signed-out guard, or the new status line lies.** `lastSyncTime` is a raw pref with
    no account key, so it survives sign-out and a seeded `Success` would render "SYNCED 4m" to a
    signed-out user — a new bug that appears only because task 11 surfaces the status where Settings
    previously kept it behind a sign-in card. Gate the status line on `AuthRepository.authState`
    (`AuthRepository.kt:16`), not on `syncStatus` alone. See task 11's state table.

    **10c · Test notes, and the tests belong in THIS wave.** The `SyncOrchestratorTest` case listed
    under Verification is currently filed with the Wave 5 test sweep; move it here — it is the only
    automated coverage Wave 1 gets.
    - The existing suite **does not break**: `SyncOrchestratorTest.kt:54` stubs
      `every { prefs.getLong(any(), any()) } returns 0L`, so the seed evaluates to `Idle` and the
      assertions at `:85` and `:337` still hold.
    - The new case must stub `getLong` **before** the orchestrator is constructed (`:63`) — an `init`
      block reads prefs at construction time, so a stub applied afterwards is too late. This is the
      one way the test can silently pass for the wrong reason.
    - `SettingsViewModelTest.kt:43` (`every { lastSyncTime } returns 0L`) becomes a vestigial stub
      once the fallback is deleted. MockK is relaxed, so it will not fail; delete it anyway, and
      update the comment at `:63`, which explains a fallback that no longer exists.

11. **`TopAppBarContent` → `LibraryStatusLine`.** Replace the 45sp `displayMedium` app name with a
    ~20dp mono line: state dot, `SYNCED 2m` / `SYNCING…` / `OFFLINE`, source name, trailing settings.

    **REWRITTEN 2026-08-24 — the draft above was one sentence, and three of its five elements do not
    exist in the app.** This was the thinnest spec in the wave. Scoped version:

    **11a · What must be cut, and why.**
    - **"source name" — CUT.** There is no source concept in the codebase: no plugin model, no
      provider, no `Source` type. The MusicBee / YouTube Music plugin architecture in `CLAUDE.md` is
      Phase 8 and unimplemented. The nearest existing data is `AuthState.SignedIn.displayName /
      email` (`AuthRepository.kt:6-13`), which names an *account*, not a source — putting a Google
      account name in library chrome is a different design decision than the plan is making.
      **Defer to Phase 8**, when a source actually exists to name.
    - **`OFFLINE` — CUT.** Connectivity is not observable today: no `ConnectivityManager`, no
      `NetworkCapabilities`, and **`ACCESS_NETWORK_STATE` is not in `AndroidManifest.xml`** (only
      `INTERNET`, at `:5`). Delivering `OFFLINE` means a new permission, a callback-to-Flow observer,
      a repository, DI wiring and its own tests — a data-layer feature, not chrome restyling, and it
      would be the second such change in a wave whose Scope allows exactly one (Decision 1).
      **Defer.** A failed sync already surfaces as `SyncStatus.Error`, which covers the case the user
      actually sees.

    **11b · The state table — all five cases, not three.** The draft named `SYNCED` / `SYNCING` /
    `OFFLINE`; the sealed interface (`SyncOrchestrator.kt:20-31`) has `Idle`, `Syncing`, `Success`
    and `Error`, and `AuthState` adds signed-out. Two of those had no visual at all.

    | Condition | Dot | Label |
    |---|---|---|
    | `AuthState.SignedOut` | `outline` | `NOT SIGNED IN` |
    | `Idle`, no `lastSyncTime` | `outline` | `NEVER SYNCED` |
    | `Idle`, with `lastSyncTime` | `onSurfaceVariant` | `SYNCED {rel}` — unreachable after task 10; keep as a floor |
    | `Syncing` | accent | `SYNCING…` |
    | `Success(t)` | `onSurfaceVariant` | `SYNCED {rel(t)}` |
    | `Error(msg)` | `error` | `SYNC FAILED` — the message stays in Settings; it does not fit here |

    The whole line taps through to Settings, which is where the message, the retry and the account
    already live. That also gives `Error` somewhere to go without widening the line.

    **11c · The relative formatter does not exist.** `formatSyncTime` (`SettingsScreenContent.kt:135`)
    is `private` and absolute — `"MMM d, h:mm a"`. `2m` needs a new `formatRelativeTime(millis)` in
    `util/`, alongside `DurationFormatter.kt`, with the `now / 5m / 2h / 3d / never` ladder.
    Unit-test it; it is pure. **It does not need to tick.** The line recomposes on every `syncStatus`
    emission and on every navigation, a stale `4m` reading `3m` costs nothing, and a 1Hz ticker in
    permanent chrome is a real battery and recomposition cost for a cosmetic gain. If it must be
    live, key it to `LifecycleResumeEffect`, not a timer.

    **11d · Where the state comes from.** `TopAppBarContent` currently takes no state
    (`TopBarComponents.kt:85-89`), and `NavGraph` has no sync-aware ViewModel — `SettingsViewModel`
    is scoped to the Settings destination, not the activity. Two options:
    - **Recommended: a new `LibraryStatusViewModel`** in `ui/navigation/`, injecting `SyncOrchestrator`
      and `AuthRepository` and exposing one `StateFlow<LibraryStatus>`; obtained in `NavGraph` via
      `hiltViewModel(LocalActivity.current as ViewModelStoreOwner)`, like the three ViewModels
      already there (`NavGraph.kt:80-98`).
    - Folding it into `LibraryViewModel` is cheaper, but that file is already **275 lines** against
      the 300 limit, and sync state has nothing to do with the library's job.

    Per §Quick Guidelines, `LibraryStatusLine` needs a `LibraryStatusLineContent(status, onClick)`
    taking plain state — that is what gets tested.

    **11e · Keep the search icon in Wave 1.** See the cross-wave note below: dropping it here leaves
    the app with no search at all until task 14 lands in Wave 2.

    **11f · Strings must move to `strings.xml`.** `TopAppBarContent` hardcodes `"SyncPlayer"`,
    `"Search"` and `"Settings"` (`:110`, `:120`, `:127`), which `CLAUDE.md` forbids. The replacement
    introduces six or seven more labels; all of them, plus content descriptions for the dot and the
    settings button, belong in `strings.xml`. `app_name` already exists (`strings.xml:2`) and is
    `"Sync Player"` — note the space, if anything still displays it.

    **11g · The chrome height change is self-correcting.** `NavGraph.kt:105-106,150` measures the
    overlay with `onGloballyPositioned` and pads content by the measured value, and the tab screens
    derive their top padding the same way. Shrinking ~180dp of header to ~20dp needs no call-site
    changes. Verified 2026-08-24.

12. **Build + ktlint.** Manual check: every tab and every detail screen, over both light and dark
    album art.

    **EXPANDED 2026-08-24.** The manual pass is the only verification tasks 8, 9 and 11 get, so it
    needs to be specific:
    - **Mini player** over a light cover, a dark cover and no cover; paused and playing; first track
      in a queue, last track in a queue (the up-next count must read 0 or be absent — never `-1` or
      `n+1`), and a queue of one.
    - **Second line at font scale 1.0 and 1.3**, on the narrowest device available. It must ellipsize,
      never wrap.
    - **Last row clears the bar** on every tab after `MiniPlayerPeek` changes (task 8c) — the nine
      call sites are unchanged, but the value is not.
    - **Pivot**: swipe all six tabs in both directions; `history` (first) and `playlists` (last and
      widest) must both reach the spine, not the screen edge. Cold-start with each tab
      last-selected, since `selectedTab` is restored (`LibraryViewModel.kt:77-78`).
    - **Pivot at font scale 1.3** — the Row height fix in 9d.
    - **Status line**: signed out; signed in and never synced; mid-sync; after a successful sync;
      after a failed sync (turn off the network). Cold-start after a sync, to confirm task 10's seed.
    - **Greyscale**: the active pivot label must still be distinguishable at the chosen inactive
      opacity — at this stage weight and size no longer differ, only opacity and colour do.

> **Cross-wave note, added 2026-08-24 — Wave 1 leaves a search gap.** The sequencing rationale claims
> Wave 1 ends "visually coherent, shippable, reviewable". Visually it does. Functionally it does not,
> if task 11 drops the search icon: the inline filter that replaces search is `LibraryStrip`, task 14,
> which is in **Wave 2**. Between the two waves the app would have no way to find a song at all.
> `DockedSearchBarContent` and the `searchActive` state are not removed until task 15, so the
> machinery still works — **keep the search icon in `LibraryStatusLine` through Wave 1 and delete it
> in task 15**, where the replacement arrives in the same wave. Task 15 already owns both removals.
>
> Nothing else in Wave 1 collides with Waves 2–5. Tasks 8 and 11 own `MiniPlayer.kt`, `NavGraph.kt`'s
> overlay and mini-player mounts, and `TopBarComponents.kt`'s top bar; Wave 2 touches `NavGraph.kt`
> and `TopBarComponents.kt` again (task 15), in different regions of both files. Task 9's
> `displaySmall` reads at `:144`, `:146` and `:208` are all consumed by task 9 itself, as Wave 0
> task 2 anticipated.

### Wave 2 — Songs (defines the shared row) — **COMPLETE**

> **Progress — 2026-08-25.** Worked in the specified order. Landed: **13** (`914ca04`),
> **16a** (`3481291`), **14** (`fea5e08`), **15** (`dc48f14`), **16** (2026-08-25).
> Unit tests went 227 → 234 (16a) → 236 (14) → 235 (15, which deletes one test with the method it
> covered) → 243 (16). `assembleDebug`, `assembleDebugAndroidTest` and `ktlintCheck` pass at every
> commit.
>
> **Nothing instrumented has run.** No device or emulator has been attached at any point —
> re-checked 2026-08-25: `adb devices` is empty and `emulator -list-avds` lists **no AVD at all**, so
> this is not a matter of starting one. The suite — 101 tests, including the 9 new in `SongItemTest`
> and 6 in `LibraryStripTest` — compiles but is **unverified**, and so is every pixel of Waves 1
> and 2. Task 16 did buy the first unit coverage of the new work: `letterRuns` is pure and now has
> `LetterRunsTest` over it. The composables still have none, and cannot.
>
> **Two of task 16's own instructions turned out to be wrong**, both the same class of error as the
> ones the design review caught — a specification that describes behaviour the platform or the data
> does not actually have. Both are written up under task 16; the short version:
> 1. **14f's overlay hides the sticky headers entirely.** Compose pins a sticky header at
>    `-beforeContentPadding`, i.e. the top of the viewport *behind* the top content padding, not
>    below it. Under an opaque overlay strip that is a header nobody ever sees. The strip is now a
>    sibling above the list. **This reverses 14f and Waves 3–4 must follow the new arrangement.**
> 2. **16c's `groupBy` reorders the list out of step with its own indices.** Letter keys are not
>    contiguous under the library's sorts, so grouping silently moves rows and the tapped index then
>    plays a different song. Replaced with a scan.
>
> **Carried forward — resolve in Waves 3–5:**
> - ~~**The empty state is now ambiguous.**~~ **FIXED in task 16.** `R.string.empty_songs_filtered`
>   ("No songs match that filter") now covers the zero-match case; `empty_songs` keeps the genuinely
>   empty library. **The other five `empty_*` strings have the same ambiguity** the moment tasks 19,
>   24 and 25 mount `LibraryStrip` on those screens — fix each as its task lands, not in a sweep.
> - **The sort comparators are case-sensitive, so a letter can head two runs.** `LibraryViewModel`
>   sorts `BY_ARTIST` and `BY_ALBUM` by raw string (`:123-124`), so every uppercase initial precedes
>   every lowercase one and "deadmau5" lands after "ZZ Top" — giving a second **D** header near the
>   bottom. `BY_TITLE` already calls `.lowercase()` (`:122`) and is unaffected. Accented initials sort
>   past `z` under all three and split the same way, which `.lowercase()` does **not** fix. Task 16's
>   scan renders this honestly rather than papering over it, but it reads as a bug in the headers.
>   **Recommended fix, deliberately not taken in a restyle wave:** sort with a locale collator
>   (`java.text.Collator.getInstance()`), which fixes case and accents together, on all three text
>   sorts. That changes visible list order on every library screen, so it wants its own commit and
>   its own manual check — Wave 5, or a bug fix ahead of it.
> - **`LibraryViewModel.kt` sits at exactly 300 lines**, the CLAUDE.md ceiling, not under it. Task 15
>   removed `onClearSearchQuery` which bought a little back, but Wave 5 adds to this file.
> - **14c's "only two implementers" was scoped too narrowly.** It audited `SongRepository`
>   implementers but not `SongDao` ones; `SyncOrchestratorTest` has its own `FakeSongDao` that the
>   interface change broke. Stubbed during task 14. **Before changing any interface in Waves 3–5,
>   grep for direct fakes of the *DAO* as well as of the repository.**
> - **No way to clear the filter in one tap.** The search bar's clear button went with it in task 15,
>   and 14e put the `n of N` count in the field's trailing slot, so the two would compete for the
>   same space. Deliberate, not an oversight — but revisit it once the count has been seen on a
>   device, since the count is only visible *while* filtering, exactly when a clear button is wanted.
>
> **Three findings the spec pass missed, caught during implementation:**
> 1. **Task 16a has seven call sites, not six** — corrected in place below.
> 2. **`SongsTabScreenContent` early-returned on `songs.isEmpty()`.** Since `songs` is the
>    *filtered* list, mounting the strip inside that branch would have let a zero-match filter hide
>    the only control able to clear it. Restructured in task 14 so the strip sits outside the
>    conditional. Task 16 must preserve that.
> 3. **`NavGraph` carried a dead `@OptIn(ExperimentalMaterial3Api)`** covering the deleted search bar.
>    ktlint cannot catch this — the import *is* referenced, by an annotation that no longer means
>    anything. Removed in task 15. **Worth a sweep in Wave 5 task 29.**

> **Design-reviewed 2026-08-24.** The 2026-08-23 audit checked whether Wave 2's *facts* were true.
> This pass asked whether Wave 2 is *implementable and well-designed as written*, the same treatment
> `346ed05` gave Wave 1. Tasks 13–18 are rewritten below. Five things the earlier draft did not have:
>
> 1. **Task 13 described the row it wanted without describing the row it has.** Artwork is **56dp**
>    (`SongItem.kt:141`), not 40dp; the row has a **fixed `height(72.dp)`** (`:100`) the draft never
>    mentions; and `accentColor(isPlaying)` (`Theme.kt:489`) returns `colorScheme.primary` when *not*
>    playing, so today's non-playing title and subtitle are already coloured. "Keep the accent on the
>    title only" is therefore a much larger change than it reads, and it applies to the star, the
>    delete icon and the drag handle (`:190,224,247`) as well as the subtitle.
> 2. **The equaliser glyph does not exist.** Zero matches for `GraphicEq`, `equaliser` or `equalizer`
>    anywhere in `app/src`. Tasks 13 *and* 24 both consume it as if it were a component. Same class of
>    finding as Wave 1's task 11. Resolved in 13f.
> 3. **`n of N` has no denominator.** `LibraryUiState.Loaded.songs` is already filtered —
>    `LibraryViewModel:103-107` swaps `getAllSongs()` for `searchSongs(query)` — so no screen ever
>    receives the unfiltered total. Resolved in 14c, and it costs the plan a second data-layer change.
> 4. **Task 14 silently drops Play All**, which is live on all four `SortFilterBar` callers.
>    Resolved in 14b.
> 5. **Task 15 names two files and needs three.** `LibraryStatusLine.kt` — the component Wave 1 just
>    shipped — owns the Search button (`:90-94`) and both search parameters (`:40-41`). Resolved in 15.
>
> **Order changed to 13 → 16a → 14 → 15 → 16 → 18.** Task 16a is a one-file prerequisite task 16
> cannot start without. Task 14 must precede task 15, or there is a commit in between where the
> library has no way to filter at all. Task 16 restructures `SongsTabScreenContent` most heavily and
> goes last, where it cannot block the rest — the same reasoning that moved task 9 to the end of
> Wave 1. Numbering is kept in its original order so cross-references stay stable.
>
> **All five ⚑ HUMAN points were decided 2026-08-24.** Applied as written; do **not** re-open them:
>
> 1. **Row is 64dp, artwork 40dp square.** Not 56dp (too tight against a 40dp text column), not the
>    current 72dp (leaves a smaller cover floating in 16dp of air).
> 2. **Semantic accent is `accentColor.color`**, never `brandAccent` — decided in the Wave 1
>    carry-forward above, with the contrast working. Applies to 13c, 13f and 14e.
> 3. **Play All is dropped from all four screens.** Shuffle stays.
> 4. **Playing glyph is a static `Icons.Default.GraphicEq`, overlaid on the artwork.** Not inline,
>    not animated.
> 5. **`N` comes from new DAO `COUNT(*)` queries.** Not from collecting the unfiltered lists.
>
> One point was **not** escalated because investigation dissolved it: the `isSelected` gradient border
> (`:103`). It has exactly one live caller — `QueueSheet.kt:220`, passing `isSwiping` — so it is
> swipe feedback, not selection. See 13g. If something *else* turns out to be a taste call, stop and
> ask rather than picking.

13. **DONE — `914ca04`.** **Restyle `SongItem`.** Square 40dp artwork; title `titleMedium`/400; subtitle `artist · ★4` per
    Decision 2; right column of play count over duration, both mono tabular. Playing row: weight 700,
    accent, equaliser glyph, `· now playing` appended. Keep the accent on the **title only** — the
    subtitle stays muted, fixing the saturated-pink-at-12sp-Light problem.

    **EXPANDED 2026-08-24.** The paragraph above is correct in direction and underspecified in every
    dimension that decides whether the row fits. What follows is what an implementer needs. All line
    numbers verified 2026-08-24 against `ui/components/SongItem.kt`.

    **13a · Geometry.** Row `height(64.dp)` (was `72.dp`, `:100`). Artwork `IconSize.xl` (40dp, was
    `56.dp` at `:141`), `AppShapes.none` (was `RoundedCornerShape(4.dp)`, `:89`). Row padding
    `horizontal = Spacing.lg` (16dp — the spine; was `8.dp` at `:121`) and `vertical = Spacing.md`
    (12dp; was `8.dp`). Gap artwork→text `Spacing.md` (12dp, matches today's `:157`); gap
    text→numerals `Spacing.sm` (8dp).

    **13b · The horizontal budget, computed.** This is the arithmetic that caught Wave 1's
    mini-player overflow; the row passes it, but only because the subtitle is built as a Row (13d).
    On a 360dp device:

    | Segment | Width |
    |---|---|
    | Left spine | 16dp |
    | Artwork | 40dp |
    | Gap | 12dp |
    | **Text column** | **flexible** |
    | Gap | 8dp |
    | Numeral column | 29dp typical (`3:34`), 58dp worst (`12:34:56`) |
    | Overflow menu | 48dp |
    | Right margin | 16dp |

    Text column = **191dp typical, 162dp worst**. `MonoTabularNumerals` is `labelMedium` (12sp)
    monospace, so a digit advances ≈7.2dp; 4 chars = 29dp, 8 chars = 58dp.

    **13c · Colour — pin it, do not infer it.** `accentColor(accented)` (`Theme.kt:489`) returns
    `colorScheme.primary` for the non-playing case, which is why the row currently looks tinted
    throughout. Replace all six call sites (`:166,174,190,224,247` and `SongMenuOverflow`'s argument
    at `:206,216,238`) with explicit colours:

    | Element | Not playing | Playing |
    |---|---|---|
    | Title | `onSurface` | `accentColor.color`, weight 700 |
    | Subtitle | `onSurfaceVariant` | `onSurfaceVariant` — **unchanged**, this is the fix |
    | Numerals | `onSurfaceVariant` | `onSurfaceVariant` |
    | Star, overflow, delete, drag handle | `onSurfaceVariant` | `onSurfaceVariant` |

    Only the title changes colour when playing. That is the point of the task's last sentence, and it
    is not achievable while `accentColor()` is doing the work. **Leave `accentColor()` in
    `Theme.kt`** — `AlbumItem` and `ArtistItem` still call it and Wave 4 owns them; deleting it here
    breaks the build.

    **13d · The subtitle is a `Row`, not a formatted `String`.** A single `Text` with
    `TextOverflow.Ellipsis` truncates from the right, which cuts `· now playing` off exactly the row
    where it matters: `"Nick Cave and the Bad Seeds"` alone is ~151dp of a 191dp column. Build it as
    a Row whose **artist alone** flexes:

    - `Text(song.artist)` — `Modifier.weight(1f, fill = false)`, `maxLines = 1`, ellipsis
    - if `song.rating > 0`: `" · "` + `Icon(Icons.Default.Star, 12.dp)` + `Text(song.rating.toString())`
    - if playing: `" · "` + `Text(stringResource(R.string.song_now_playing))`

    Both trailing segments are fixed-width and never truncate. **Use `Icons.Default.Star`, not the
    literal `★`** — Nunito Sans is not guaranteed to carry U+2605, and a `.notdef` box is worse than
    no rating. The plan's `★4` notation throughout means *this* construction.

    The album is **dropped** from the subtitle (today: `"${song.artist} • ${song.album}"`, `:170`).
    That is intended — the album is reachable from the overflow menu's `GoToAlbum` — but it was never
    stated, so state it.

    **13e · The numeral column.** A `Column` with `horizontalAlignment = Alignment.End`, both lines
    `MonoTabularNumerals`:

    - line 1 — `song.playCount` when `> 0`, otherwise **empty string** (not `0`, not `—`). An unplayed
      library then shows a clean column of durations rather than a column of zeros.
    - line 2 — `formatDuration(song.duration)` (`util/DurationFormatter.kt:3`, exists).

    Right alignment plus `tnum` is what makes the column align; the `Column` itself is
    `wrapContentWidth`, so it costs only what the widest line needs.

    **13f · The playing glyph — build it, it does not exist.** ⚑ DECIDED: `Icons.Default.GraphicEq`
    (present via `material-icons-extended`, `app/build.gradle.kts:86`) at `IconSize.sm` (20dp),
    tinted `accentColor.color`, centred in a `Box` over the artwork on a `Color.Black.copy(alpha =
    0.45f)` scrim. Costs no horizontal space, and it takes over from the 1.5dp accent artwork border
    at `:145`, which 13g deletes — so the leading edge keeps a playing marker rather than losing one.
    Wave 4 task 24 reuses this exact treatment on the playing album; extract it as a small private
    composable so task 24 does not rebuild it.

    **13g · Borders — both of them go.** §Visual specification deletes every `gradientBorderStroke`
    in scope. In this file that is two things, and neither is a border the user reads as a border:
    - `:145` the 1.5dp accent ring on the playing artwork → replaced by 13f's glyph.
    - `:103` the `isSelected` gradient → **replace with a background tint**,
      `surfaceVariant.copy(alpha = 0.6f)` — which is exactly what the adjacent `isDragging` state
      already does at `:93`. `isSelected` has one live caller, `QueueSheet.kt:220`, passing
      `isSwiping`; it is swipe feedback on the Queue sheet, not selection, so folding it into the
      same visual language as dragging is a simplification, not a loss.

    Drop the `gradientBorderStroke` import (`:40`). **The modifier itself survives** — 7 other call
    sites remain (`ArtistSubTabHeader`, `CircularArtistImage`, `PlaylistItem`, `SeekBar`,
    `PlaylistActionBar`, `NowPlayingWidgetPreview` ×2), most on excluded screens. Do not delete it.

    **13h · Remove the `showRating` parameter.** Rating now lives in the subtitle unconditionally, so
    the flag has nothing left to gate. Drop it from the signature (`:82`), the guard (`:179`) and its
    two callers — `FavoriteTabScreen:89` and `SongItemPreviews:60`.

    **13i · Pin what `isPlaying` means.** The two library callers disagree today:
    `SongsTabScreen:173` passes `song.id == currentSongId`, `FavoriteTabScreen:86` passes
    `song.id == currentSongId && isPlaying`. Invisible while the difference is a tint; visible once
    the row says the words "now playing". **Use `song.id == currentSongId`** — the row marks *the
    current track*, and the mini-player already carries transport state. Change `FavoriteTabScreen:86`
    to match.

    **13j · Dead code found while restructuring.** `SongItemVariant.Checkable` (`:71`) has zero
    callers and falls into the `else -> {}` TODO at `:262` — `SongPickerSheet` has its own row
    composable (`:95-110`) and never uses it. **Leave it.** Removing it is a public-API change to a
    sealed interface for no visual gain; note it for Wave 5 task 28.

    **13k · This row is inherited by four excluded screens** — `AlbumDetailScreen:228`,
    `ArtistDetailScreen:372`, `QueueSheet:216`, `PlaylistDetailScreen:224`. §Scope says that is
    intended. Check all four by eye before calling the task done; the 72→64dp change alters their
    list density too.

14. **DONE — `fea5e08`** (Songs tab only; the other three callers belong to tasks 19, 24, 25, and
    `SortFilterBar.kt` stays alive until Wave 4).
    **New `LibraryStrip` component** — filter field, live `n of N` count when filtered, active sort
    label, shuffle. Wires to the existing `LibraryViewModel._searchQuery` (`:84`) /
    `onSearchQueryChanged` (`:232`) and `SortOrder` — all verified present, re-confirmed 2026-08-24.
    Replaces `SortFilterBar`, **but not in this wave alone.** `SortFilterBar` has four callers:
    `SongsTabScreen:234` (here), `FavoriteTabScreen:73` (task 19), `AlbumsTabScreen:196` and
    `ArtistsTabScreen:205` (**task 24 / task 25**). **Re-verified after tasks 13 and 16a landed** —
    three of the four drifted (was `:246` / `:205` / `:214`); `FavoriteTabScreen:73` is unchanged.
    A fifth call site is the component's own preview at `SortFilterBar.kt:167`, which dies with it.

    **EXPANDED 2026-08-24.**

    **14a · `SortFilterBar` is not a filter bar.** Despite the name it has no text field: it is a sort
    `FilterChip` (`:98`), Shuffle (`:143`) and Play All (`:151`), over `frostedGlassRendered` (`:79`)
    inside a gradient border (`:75`, `:88` — it applies the border **twice**, to the outer `Box` and
    the inner `Row`). The glass and both borders go; the filter field is genuinely new.

    **14b · Play All is dropped from all four screens.** ⚑ DECIDED. On Songs and Faves
    `onPlayAll` is `onSongClick(list, 0)` — byte-identical to tapping the first row. On Albums and
    Artists it plays `libraryUiState.songs` from index 0, i.e. the entire library in alphabetical
    order, **ignoring the active filter**; that is closer to a bug than a feature. Shuffle stays on
    all four and is the meaningful "play everything". Buys 48dp back for the field.

    **14c · Sourcing `N`.** ⚑ DECIDED — new `COUNT(*)` queries. `Loaded.songs` is already filtered, so
    `list.size` is `n` and `N` is unavailable. Add to `SongDao`:

    ```kotlin
    @Query("SELECT COUNT(*) FROM songs") fun getSongCount(): Flow<Int>
    @Query("SELECT COUNT(DISTINCT albumId) FROM songs") fun getAlbumCount(): Flow<Int>
    @Query("SELECT COUNT(DISTINCT albumArtist) FROM songs") fun getArtistCount(): Flow<Int>
    ```

    The album/artist queries must mirror the grouping in the existing `getAllAlbums()` and
    `getAllArtists()` or the denominator will not match the list. **Confirmed 2026-08-24:** albums are
    `GROUP BY albumId` (`SongDao.kt:32`) and artists are `GROUP BY name` where `name` is
    `albumArtist AS name` (`:39,45`) — *not* `artist`, which is a different column the artist query
    also references. So `COUNT(DISTINCT albumId)` and `COUNT(DISTINCT albumArtist)` are the matching
    pair.

    Surface all three through `SongRepository`, `SongRepositoryImpl` **and `FakeSongRepository`**,
    then combine into one `totalCounts: StateFlow<LibraryCounts>` on `LibraryViewModel` with an
    initial `LibraryCounts(0, 0, 0)`.

    **Those are the only two implementers** — verified 2026-08-24. `MediaBrowseTreeTest:65` also
    holds a `SongRepository`, but as a strict `mockk { }` with per-method stubs; it needs **no** new
    stub, because `MediaBrowseTree` never reads the counts. Do not add one speculatively.

    **This is a second data-layer change.** §Scope declares only one (`SyncOrchestrator` seeding);
    it is amended above to name this one too.

    **14d · Component API.** One component, four call sites, no per-tab variants:

    ```kotlin
    @Composable
    fun LibraryStrip(
        query: String,
        onQueryChange: (String) -> Unit,
        filteredCount: Int,
        totalCount: Int,
        selectedSort: SortOrder,
        onSortClick: (SortOrder) -> Unit,
        onShuffle: () -> Unit,
        modifier: Modifier = Modifier,
        sortOptions: List<SortOrder> = SortOrder.entries.toList(),
    )
    ```

    The three sort flows (`sortOrder`, `albumSortOrder`, `artistSortOrder` —
    `LibraryViewModel:85-87`) need no special handling: each screen passes its own, exactly as it
    already passes its own to `SortFilterBar`. The filter is deliberately the opposite — one shared
    `_searchQuery`, which is what makes the "type on Songs, swipe to Albums" manual check meaningful.

    **14e · The count renders inside the field**, as trailing content, only when `query.isNotEmpty()`.
    Format `n of N`, `MonoTabularNumerals`, `onSurfaceVariant`. Putting it inside costs no horizontal
    room and gives the plan's "the count falling in place" a literal place to fall. Active sort label:
    `labelSmall` mono, uppercase, `.13em` tracking per §Visual specification, tinted
    `accentColor.color`.

    **14f · Keep the overlay + self-measuring pattern.** `SortFilterBar` is drawn *over* the
    `LazyColumn` and reports its height into `contentPadding` (`SongsTabScreen:108-112,152,243` —
    re-verified after 16a shortened the file). The comment above the call gives the reason: a
    dropdown inside the list is clipped by its bounds. Keep
    both the overlay and `onSizeChanged`. Two consequences the strip must handle that the sort bar
    never did: the field takes focus and raises the IME, and task 16's sticky letter headers will
    scroll **under** the strip — so the strip needs an opaque `surface` background, not a translucent
    one, or headers will show through it.

    **14g · `SortOrder.label` is wrong for this use, and out of scope.** The labels are hardcoded
    English in the ViewModel (`LibraryViewModel:33-42`) and read as nouns, not sorts — `BY_TITLE` is
    labelled `"Songs"`, `BY_ALBUM` is `"Albums"`. As an *active sort* label, "SONGS" is close to
    meaningless. Reusing them adds no new hardcoded string, so **use them as they are**; log this for
    Wave 5 task 28 rather than doing a drive-by rewording that changes six visible labels.

15. **DONE — `dc48f14`.** All eight table rows were found exactly as specified. Two orphans went
    with it: `R.string.cd_search` and `LibraryViewModel.onClearSearchQuery` plus its test.
    **Retire the search mode**: remove the `DockedSearchBarContent` branch and the `searchActive`
    state from `NavGraph.kt`. Delete `DockedSearchBarContent` from `ui/navigation/TopBarComponents.kt`.

    **CORRECTED 2026-08-24 — line numbers drifted and one file is missing.** Wave 1 edited `NavGraph`,
    so the draft's `:96, 250-262` and `TopBarComponents.kt:52` are stale. Current, verified:

    | File | What | Line |
    |---|---|---|
    | `NavGraph.kt` | `var searchActive by rememberSaveable` | `:95` |
    | `NavGraph.kt` | `if (searchActive)` branch + `DockedSearchBarContent` call | `:253-260` |
    | `NavGraph.kt` | the two args passed on to the status line | `:264-265` |
    | `TopBarComponents.kt` | `fun DockedSearchBarContent` | `:47` |
    | **`LibraryStatusLine.kt`** | **Search `IconButton`** | **`:90-94`** |
    | **`LibraryStatusLine.kt`** | **`searchActive` / `onSearchActiveChanged` params** | **`:40-41`** |
    | **`LibraryStatusLine.kt`** | **preview args** | **`:138-139`** |
    | **`LibraryStatusLineContentTest.kt`** | **two call sites** | **`:20,74`** |

    The last four rows are Wave 1's own component. Retiring search narrows the API Wave 1 shipped
    four commits ago; that is expected, not a mistake, but the task must name it or the wave ends
    with a component whose only remaining job is a parameter nothing sets. Also drop
    `R.string.cd_search` if nothing else references it after the edit — grep before deleting.

    **Sequencing: this task must land after task 14.** Between them there must never be a commit
    where the search bar is gone and the filter field has not arrived.

16. **DONE — 2026-08-25.** **Sticky letter headers** in `SongsTabScreenContent`, grouping with the
    shared letter helper from 16a. Remove `AlphabeticalIndexSidebar` from this screen; keep the file
    until **Wave 4** removes its last caller (task 25a) — Albums and Artists still call it, verified
    2026-08-25.

    **EXPANDED 2026-08-24. Two sub-tasks were wrong and are corrected in place — 16c and 16f.**

    **16f · ADDED 2026-08-25 — the strip had to come out of the overlay, reversing 14f.**
    14f said to keep `SortFilterBar`'s overlay-plus-`onSizeChanged` pattern, and warned only that
    the strip must be opaque "or headers will show through it". The real behaviour is worse than
    that. Compose pins a sticky header at `maxOf(-beforeContentPadding, itemOffset)` —
    `StickToTopPlacement.calculateStickingItemOffset` in
    `androidx/compose/foundation/lazy/layout/LazyLayoutStickyItems.kt`, foundation 1.10.6, and
    `beforeContentPadding` is `contentPadding.calculateTopPadding()` (`LazyList.kt:226,232`). A
    pinned header therefore sits at the **top of the viewport, behind the top content padding**, not
    below it. With an opaque strip drawn over that exact band, every header is invisible for the
    whole time it is stuck — which is all of the time that matters.

    `LibraryStrip` is now a **sibling above the `LazyColumn` in a `Column`**, with the list taking
    `weight(1f)`. The strip is opaque, so nothing about the look changes; what goes away is the
    top `contentPadding`, the `stripHeightPx`/`stripHeightDp` self-measure, the `onSizeChanged`, and
    the first frame that laid out at zero height before correcting itself.

    **14f's stated reason for the overlay does not survive contact either.** It reads "a dropdown
    inside the list is clipped by its bounds" — but the strip was never *inside* the list, it was a
    `Box` sibling drawn over it, and `DropdownMenu` renders in a `Popup`, its own window, which no
    ancestor can clip. There was nothing to preserve.

    **Waves 3 and 4 mount this same strip on Faves, Albums and Artists (tasks 19, 24, 25). Use the
    `Column` arrangement there too**, and do not reintroduce the self-measured padding.

    **16a · DONE — `3481291`.** Extracted to `util/LetterKey.kt` as `fun Char.toLetterKey()`, with
    the `#` bucket named `NON_LETTER_KEY`. `LetterKeyTest` covers it — 7 cases, the first time this
    behaviour has been tested. **Task 16 can now call it.**

    **16a · NEW PREREQUISITE — extract the letter helper first.** `private fun Char.toSidebarKey()`
    is duplicated **byte-identically** in three files: `SongsTabScreen:52`, `AlbumsTabScreen:54`,
    `ArtistsTabScreen:55` (verified 2026-08-24; each is a 7-line NFD-normalising implementation, and
    each file separately imports `java.text.Normalizer`). Task 16 cannot call a `private` helper in
    another file, so this is a hard prerequisite, not a tidy-up.

    Extract to `util/LetterKey.kt` as `fun Char.toLetterKey(): Char`, delete all three copies and
    their `Normalizer` imports, and update the **seven** call sites (`SongsTabScreen:137-139`,
    `AlbumsTabScreen:112-113`, `ArtistsTabScreen:109,169`). **Rename it** — "sidebar" names the
    component being deleted in task 25a; the concept outliving it should not carry its name.
    *(Corrected during implementation: this said "six", but the line references it lists sum to
    seven — 3 + 2 + 2. The count was wrong, not the references.)*

    Note `toLetterKey` is called as `name.first().toLetterKey()`, and `String.first()` **throws** on
    an empty string. Pre-existing on all six call sites, not introduced here — leave it, but do not
    reproduce the pattern in new code; use `firstOrNull() ?: '#'`.

    **16b · Headers are absent under numeric sorts — the rule already exists in code.** Do not invent
    one. `SongsTabScreen:133-152` builds `letterIndexMap` from a `keySelector` that is `null` for
    `BY_DURATION`, `BY_DATE_ADDED` and `BY_PLAY_COUNT`, yielding an empty map and hiding the rail.
    Letter headers reuse that verbatim: when the map is empty, emit no headers and the list is flat.
    A header reading "A" above a list sorted by play count would be a lie.

    **16c · Use `stickyHeader`, and key it.** ~~Group the already-sorted list by `keySelector`~~ —
    **CORRECTED 2026-08-25, see 16g.** Header style per §Visual specification: `headlineSmall`,
    weight 200, `onSurface` at `Opacity.inactivePivot` (**0.50** — the token Wave 1 added, *not* the
    24% the type table originally carried; see the ⚑ CORRECTED note in §Visual specification),
    left-aligned on the 16dp spine, on an opaque `surface` background so rows do not show through
    while it sticks. As implemented: `Spacing.lg` horizontal — the same spine `SongItem` uses
    (`SongItem.kt:115`) — `Spacing.sm` vertical, `FontWeight.ExtraLight` (= 200). `surface` and
    `background` are the same colour in **all six** scheme variants (`Color.kt`, verified
    2026-08-25), so the fill reads as a letter on the list ground, not as a band across it.
    `stickyHeader` needs no `@OptIn` in foundation 1.10.6 — it is stable, and the non-indexed
    overload is `@Deprecated(HIDDEN)`, so a no-arg lambda binds to the indexed one.

    **16g · ADDED 2026-08-25 — `groupBy` is the wrong tool; the keys are not contiguous.**
    16c asserted "the list is sorted by the same field the key is derived from, so groups are
    contiguous by construction". **It is sorted by that field, but not in that field's letter
    order.** `LibraryViewModel:122-124` sorts `BY_ARTIST` and `BY_ALBUM` with `sortedBy { it.artist }`
    — raw `String` order, i.e. UTF-16 code units, so all uppercase initials (65–90) precede all
    lowercase ones (97–122) while `toLetterKey` uppercases both. "deadmau5" sorts after "ZZ Top" and
    keys run A…Z, then A…Z again. Accented initials do the same under all three text sorts:
    `toLetterKey('É')` is `'E'`, but `'É'` (233) sorts past `'z'`.

    `groupBy` merges those separated stretches into one entry each, and it does so **silently**: the
    rendered order becomes key order rather than list order, so rows visibly move, and — the part
    that actually breaks — a running offset over the merged groups no longer matches the position of
    the row in `songs`. `onSongClick(songs, index)` would then play a different song from the one
    tapped. This is not an exotic edge case; one lowercase-initial or accented artist triggers it.

    **Implemented as a scan instead.** `List<T>.letterRuns(letterKey)` in `util/LetterKey.kt` walks
    the list once and records each stretch over which the key holds steady, as
    `LetterRun(letter, startIndex, size)`. Runs tile the list, so positions are exact by
    construction and the rendered order is the list's own. A letter that genuinely heads two
    stretches simply produces two headers, which is the truth about the order — see the carry-forward
    above for the collator fix that would stop it arising.

    Headers are keyed `"letter_${run.startIndex}"`, **not** on the letter: with repeated runs a
    letter key would be a duplicate, and duplicate keys in a lazy list are a crash, not a cosmetic
    problem. The header also carries its own `contentType`, or it shares the rows' `null` type and
    lands in their reuse pool.

    **`letterRuns` and the new `String.toLetterKey()` are shared, not private to this screen** — they
    live beside `Char.toLetterKey()` in `util/LetterKey.kt` because tasks 19, 24 and 25 need exactly
    this when task 25a takes the rail off Albums and Artists. `String.toLetterKey()` is also the
    empty-string-safe form the 16a note asked new call sites to use, so the three surviving
    `name.first().toLetterKey()` sites can adopt it and stop being able to throw.
    `LetterRunsTest` covers the runs — 6 cases, including the repeated-letter one.

    **16e · ADDED 2026-08-24 — preserve task 14's empty-state restructure.** `SongsTabScreenContent`
    no longer early-returns on `songs.isEmpty()`; `LibraryStrip` renders outside the conditional and
    only the list body is swapped, so a zero-match filter cannot strand the user. ~~The empty branch
    carries `padding(top = stripHeightDp)` to clear the opaque strip.~~ **Preserved, and the padding
    is now unnecessary** — under 16f the strip occupies its own row of the `Column`, so the empty
    branch just takes `weight(1f)` and centres in what is left. **Do not reinstate the early
    return**, and give the sticky headers the same treatment — they are inside the list body, which
    only renders when the list is non-empty, so they need no empty-state handling of their own.

    The empty branch also picks up the **carried-forward wording fix**: `R.string.empty_songs` when
    the library is genuinely empty, the new `R.string.empty_songs_filtered` ("No songs match that
    filter") when `query.isNotEmpty()`. This is the block that made those two states
    indistinguishable, and it was the cheapest place to separate them.

    **16d · Removing the sidebar frees the right gutter.** Delete the `AlphabeticalIndexSidebar` call
    (`SongsTabScreen:~197`), the `scrollBarWidthPx`/`scrollBarWidthDp` state (`:121,124`), the
    `end = scrollBarWidthDp` content padding (`:165`) and the hint-letter overlay
    (`hintVisible`/`hintLetter`, `:125-126`, and the `displaySmall` overlay at `:239-242`). The
    overlay exists only to preview the letter the rail is scrubbing to; with no rail there is nothing
    to preview. **This removes one of `displaySmall`'s four consumers** — see Wave 0 task 2, which
    counted them; after Wave 4 removes the other two, `CustomTabRow` is the only one left, and
    retargeting the role becomes safe. Note it for Wave 5.
    *All of the above went as written. `rememberCoroutineScope`, `letterIndexMap`/`letters` and the
    `listState` went with them — nothing scrolls the list programmatically any more, so the
    `LazyColumn` uses its own default state. **`displaySmall` is now down to three consumers.***

17. ~~**Bottom content padding** = `MiniPlayerPeek` so the last row clears the bar.~~
    **ALREADY DONE — no-op, verified 2026-08-23.** `bottom = MiniPlayerPeek` is already applied in
    `SongsTabScreen:166`, `FavoriteTabScreen:70`, `HistoryTabScreen:88`, `PlaylistsTabScreen:158`,
    `AlbumsTabScreen:131`, `ArtistsTabScreen:124`, `AlbumDetailScreen:195` and
    `ArtistDetailScreen:306`. Skip this task; only re-check the padding if a list's container changes.
    **Task 16d changes `SongsTabScreen`'s container** — re-check that one.
    *Re-checked 2026-08-25: `bottom = MiniPlayerPeek` survives 16f's `Column`, and is now the only
    entry in that list's `contentPadding`.*
18. **DONE — 2026-08-25.** Build + ktlint + manual. `assembleDebug`, `assembleDebugAndroidTest`,
    `ktlintCheck`, `testDebugUnitTest` (249, 0 failures) and **`connectedDebugAndroidTest` (101, 0
    failures)** all pass.

    **Manual checks, all performed on a Galaxy Tab S11 Ultra (Android 16) — all passed:**
    1. **A sticky header is visible while pinned.** ✓ The letter sits directly below the strip with
       rows scrolling *under* it, the opaque fill clipping them cleanly. **This is the check 16f
       exists for**: under 14f's overlay this header would have been behind the strip and invisible
       for the entire time it was stuck. Confirmed under both `BY_TITLE` and `BY_ARTIST`.
    2. **Tapping a row plays that row.** ✓ Verified deep in an `BY_ARTIST`-sorted list, well past
       several run boundaries — the tapped title is what the mini player shows. This is 16g's
       protection holding; under `groupBy` a neighbour would have played.
    3. **Zero-match filter.** ✓ Strip stays mounted, reads "No songs match that filter", count shows
       `0 of 1331`, and clearing restores the list. The `n of N` denominator from 14c is live.
    4. **Numeric sorts.** ✓ Under `Plays` the list is flat — no headers at all (16b).
    5. **The 50% `onSurface` header is legible.** ✓ In dark theme, at both 24sp (letter/section) and
       in the pivot. **Light theme not checked** — see the Verification note.
    6. Wave 1's carried-over checks: pivot renders all six labels at one size with the inactive ones
       at 50% and legible; status line reads "NOT SIGNED IN"; mini player is flat and opaque with a
       working progress underline and `UP NEXT` count. ✓
    7. Task 13's row: playing state showed **all four channels at once** — accent title, `GraphicEq`
       over the artwork, the word "now playing" in the subtitle, and the weight change. ✓ Play count
       appeared in the numerals column after playback (`1`), confirming 13e's zero-renders-empty
       rule was hiding it beforehand rather than failing.

    **⚑ Verified at 1056dp, not at ~640dp.** See the Verification note — the density-sensitive
    findings in §Context cannot reproduce on this device and are not closed by this run.

### Wave 3 — Screens that mostly inherit — **COMPLETE**

> **Progress — 2026-08-25.** All three tasks landed: **19**, then **20** (`b837fa6`) and **21**
> (`305d6da`), with a follow-up fix in `2644f25`. Unit tests 243 → 249, then flat: **tasks 20 and 21
> added no unit coverage at all**, because everything they changed lives inside `@Composable`
> functions. Faves is off `SortFilterBar`, leaving `AlbumsTabScreen:196` and `ArtistsTabScreen:205`
> as its only callers, exactly as task 22 predicts. `assembleDebug`, `assembleDebugAndroidTest`,
> `ktlintCheck` pass at every commit.
>
> **Tasks 20 and 21 were implemented from the spec below by a delegated agent, then reviewed.**
> The spec held up — all sixteen sub-tasks were implementable as written, including the three traps
> it was written to defuse (the `CollapsibleSectionHeader` naming, the two action bars one letter
> apart, and `PlaylistCollage`'s size-overriding modifier). That is the payoff for reviewing before
> implementing rather than during, as tasks 16 and 19 did.
>
> **Two defects still got through, both in task 21, and both are the same kind of gap:**
> **a rule stated globally that the task-level spec did not restate.**
> 1. **`PlaylistItem` kept the accent on its subtitle and both icons**, and used
>    `colorScheme.primary`/`secondary` — not a neutral — when inactive. §Visual specification's
>    Colour rule names five places accent may appear and says "nowhere else", and **task 13's review
>    found and fixed this exact shape in `SongItem`** (its commit is titled "accent on the title
>    alone"). 21d said what to *add* for the playing state and never said the accent goes nowhere
>    else, so task 21 produced a row that disagreed with the sibling row the wave exists to align it
>    with. Fixed in `2644f25`.
> 2. **The row subtitle read "1 Songs".** 21h asked for a string resource and got one, but a plain
>    string cannot count, while 21e's action-bar label right above it *was* a plural — so the two
>    disagreed. Now a plurals resource.
>
> **The lesson for Waves 4 and 5:** a sub-task that says "restyle X" needs to restate which global
> rules bite, because §Visual specification is far enough away that neither a reader nor an
> implementer applies it by default. **Task 24 and 25 restyle `AlbumItem`/`AlbumGridItem` and
> `ArtistItem`, which carry exactly the same accent-scope and pluralisation risks** — check both
> explicitly rather than assuming §Visual specification will be consulted.
>
> **Tasks 20 and 21 have since been design-reviewed** (2026-08-25) — see the block below. Their
> facts were re-verified first, and that pass alone found the following:
> - **Task 20's line numbers are exact, but two of its claims about them are not.** In
>   `CollapsibleSection.kt` the borderBrush is `:56-64` (the plan said `:56-57`) and `.border` is
>   `:70`. Of the three 36dp sites, `:84` and `:94` are `IconButton`s but **`:110` is a decorative
>   `Icon`** — see 20b, which is why "fix all three to 48dp" is the wrong instruction.
> - **Task 21's `PlaylistsActionBar:73` is correct, and is a trap worth naming.** There are two
>   components one letter apart: `ui/components/PlaylistsActionBar.kt` (the **Playlists tab** strip,
>   in scope, `Spacer(Modifier.weight(1f))` at `:73`) and `ui/playlists/PlaylistActionBar.kt` (the
>   **playlist detail** bar, **excluded**, its own spacer at `:64`, and it already has the left label
>   task 21 wants to add). Edit the first; leave the second alone.
> - **`PlaylistItem:133`** (the `titleMedium` → `Medium` override) is exact. **`PlaylistItem:121` is
>   not** — the collage's rounding lives in `PlaylistCollage.kt:35`. See 21a.
>
> **Task 19 needed six things its one-line spec did not have** — the same "correct instruction, not
> yet a specification" gap the plan predicted for un-reviewed waves. Written up under task 19.

> **Design-reviewed 2026-08-25 — tasks 20 and 21.** Task 19 was reviewed while being implemented,
> which is the expensive way round; this pass does 20 and 21 the way `346ed05` did Wave 1, before a
> line is written. It asks whether each task is *implementable and well-designed as written*, not
> merely whether its line numbers are right. Both are rewritten below. What it found:
>
> 1. **Two of the three components named do not exist under those names.** There is no
>    `CollapsibleSection` composable (it is `CollapsibleSectionHeader`), and the collage's rounding
>    is not in `PlaylistItem` at all (it is `PlaylistCollage.kt:35`). Third time in this plan for
>    this exact shape — after `CustomTabRow.kt` in Wave 0 and the equaliser glyph in Wave 2.
> 2. **A "fix the 36dp buttons" instruction that would damage one of the three sites.** The third is
>    a decorative chevron inside an already-clickable row; 48dp there is dead space, not access.
> 3. **Four unstated design decisions**, marked ⚑ below and all four now decided: what type a
>    section header takes (§Visual specification has no such role), what geometry a playlist row
>    takes (finding 5), what the Playlists label says, and what replaces the gradient border as the
>    playing-playlist indicator once "no borders" removes it.
> 4. **A Wave 0 decision that task 13 silently inverted.** Task 3 kept `PlaylistItem`'s weight
>    override so playlist names would be *lighter* than song titles; task 13 then made song titles
>    lighter still, so the override now does the opposite of what it was kept for. Neither task was
>    wrong when written. **Worth a sweep in Wave 5: which other Wave 0 "keep it" decisions were
>    reasoned against values that later waves changed?**
> 5. **Task 21 never mentions the geometry**, so a playlist row would stay 72dp/56dp under a Songs
>    tab that task 13 moved to 64dp/40dp.
>
> Neither task changes any shared component that another wave still uses, so there is no sequencing
> hazard of the `AlphabeticalIndexSidebar` kind. `CollapsibleSectionHeader` and `PlaylistCollage`
> each have callers only on the screen being edited.
>
> **All four ⚑ points were decided 2026-08-25.** Applied in place below; do **not** re-open them:
>
> 1. **Section headers take the Letter header role** — `headlineSmall`, 200, `onSurface` at 50%.
>    They are the same object as a Songs letter header, so they get the same style, and
>    §Visual specification gains the row (20c).
> 2. **`PlaylistItem` matches `SongItem`: 64dp row, 40dp collage** (21b).
> 3. **The playing playlist is marked by an accent name plus a static `GraphicEq` on the collage** —
>    the same treatment ⚑ DECIDED #4 gave the song row, not a squared-off border (21d).
> 4. **The Playlists bar's left label is the count**, `12 PLAYLISTS`, in the Strip labels idiom (21e).
>
> **Order: 20 → 21, and commit separately.** They share no code, so the order is only about keeping
> each diff reviewable. Task 21 is the larger of the two — it touches three files and changes row
> geometry — so it goes second, where a problem in it cannot hold up task 20.

Each is small; do them in this order and stop between each.

**Before mounting `LibraryStrip` anywhere, read tasks 16f and 16g.** Wave 2 corrected two
instructions that Waves 3 and 4 would otherwise inherit: the strip goes in a `Column` above the
list, never as an overlay with self-measured content padding; and letter grouping uses
`List<T>.letterRuns` from `util/LetterKey.kt`, never `groupBy`. Each screen that gains the strip
also needs its `empty_*` string split in two, the way task 16 split `empty_songs` — the message has
to distinguish an empty collection from a filter that matched nothing.

19. **DONE — 2026-08-25.** **Faves** — swap `SortFilterBar` (`FavoriteTabScreen:73`) for
    `LibraryStrip`; the rows are already new. **There is no sidebar on this screen** — earlier drafts
    said to remove one. `AlphabeticalIndexSidebar` has exactly three callers and Faves is not among
    them (see task 22). *Both facts held: the call was at `:73`, and there was no sidebar.*

    **EXPANDED 2026-08-25 — the swap is not a swap.** Six things the one-line spec did not say:

    **19a · The bar was a `stickyHeader`, not an overlay.** Faves put `SortFilterBar` inside
    `stickyHeader { }` as item 0 of its `LazyColumn` (`:72-81`) — a third arrangement, different from
    both the Songs overlay and the `Column` that replaced it. It happened to work, because this
    screen sets no top `contentPadding` for a pinned header to hide behind. It still moves to the
    `Column` of 16f: one arrangement across all the strip's screens, and the field no longer lives
    inside a scrolling container.

    **19b · The screen early-returned on empty before the bar was ever mounted** (`:48-56`) —
    the identical defect task 14 found on Songs, still present here because task 14 only touched
    Songs. Left alone, the first filter matching nothing would have unmounted the field that was
    holding the filter. Restructured the same way: the strip renders outside the conditional and
    only the list body swaps.

    **19c · Nothing filters this screen's list, so the filter had to be built.**
    `MetadataUiState.favorites` never passes through `LibraryViewModel`'s `searchSongs`, which is
    Songs-only. Filtering in memory is right here — the list is small and already loaded — but it
    must mean the same thing as the SQL, or a query would match different rows depending on which
    tab you typed it into. `SongDao.searchSongs` (`:207-213`) is
    `title|artist|album LIKE '%q%'`, case-insensitive. New `Song.matchesFilter(query)` in
    `util/SongFilter.kt` mirrors exactly that, with `SongFilterTest` pinning the parity — including
    that `albumArtist` is **not** matched, because the SQL does not match it either.
    **Tasks 24 and 25 need this same predicate** for Albums and Artists; use it, do not re-roll it.

    **19d · `n of N` costs nothing here — do not follow 14c.** 14c had to add `COUNT(*)` queries
    because `LibraryUiState.Loaded.songs` arrives already filtered. Faves is the opposite: the
    screen holds the unfiltered list, so `N` is `favorites.size` and `n` is the filtered size. No
    DAO, repository or ViewModel change at all.

    **19e · Faves has its own sort set**, `faveSortOptions` = title / artist / plays (`:28-29`).
    `LibraryStrip`'s `sortOptions` parameter (14d) already covers this; pass it through.

    **19f · Play All goes, per 14b** — `onPlayAll` was wired at `:78`. Shuffle stays, and shuffles
    the filtered list, not the whole of Faves.

    **19g · Fixed a live bug: the "Plays" sort did not sort by plays.** `:63` read
    `SortOrder.BY_PLAY_COUNT -> songs.sortedByDescending { it.rating }`, while
    `SortOrder.BY_PLAY_COUNT.label` is `"Plays"` (`LibraryViewModel:40`). Sorting favourites by
    rating is defensible in itself, but it is not what the control says, and **Wave 2 task 13 put the
    play count on every row** — so the numerals column now visibly fails to descend when you sort by
    Plays. Changed to `it.playCount`. Rating is still on the row as `★N`, and every favourite is
    rated ≥ 4 anyway, so rating order was distinguishing very little.

    **19h · Removed the dead `isPlaying` parameter.** `FavoriteTabScreen` took `isPlaying: Boolean`
    (`:35`) and never read it; the row's playing state comes from `currentSongId`, as the comment at
    `:87` says. `HomeScreen:418` was passing `isCurrentlyPlaying` into it. Same class as the dead
    `@OptIn` task 15 removed — invisible to ktlint, because the parameter *is* referenced, by the
    call site handing it a value nothing consumes.

    **Not fixed here — the case-sensitivity carry-forward applies to this screen too.** Faves sorts
    `sortedBy { it.title }` with no `.lowercase()`, while Songs' `BY_TITLE` has one
    (`LibraryViewModel:122`), so the two tabs order the same songs differently. It belongs with the
    collator fix, not with a restyle commit.
20. **DONE — `b837fa6`.** **History** — ~~`CollapsibleSection` headers~~ **`CollapsibleSectionHeader`** to the new type and
    square corners; fix the 36dp `IconButton`s to 48dp
    (~~`CollapsibleSection.kt:84,94,110` — all three verified exact 2026-08-23~~ — **two of those
    three, see 20b**); remove the section gradient borders (`:56-64` brush — not `:56-57` — `:70`
    border).

    **EXPANDED 2026-08-25.**

    **20a · The composable is `CollapsibleSectionHeader`; there is no `CollapsibleSection`.** The
    *file* is `CollapsibleSection.kt`, which is what the old wording was reading. Same shape as Wave
    0's "`CustomTabRow` lives in `TopBarComponents.kt`" correction: right file, wrong symbol. Three
    callers, all in `HistoryTabScreen` (`:93`, `:144`, `:216`), all inside `stickyHeader`.

    **20b · Only two of the three 36dp sites are touch targets — the third must NOT become 48dp.**
    `:84` and `:94` are real `IconButton`s (Shuffle, Play All) and are genuinely under the 48dp
    minimum; raise those. **`:110` is a plain `Icon`** — the collapse chevron, `.size(36.dp)
    .padding(8.dp)` — and it is **not clickable at all**: the whole `Row` carries
    `noRippleClickable { onToggle() }` (`:72`), so the chevron is decorative and the touch target is
    already the full-width row. Growing it to 48dp buys no accessibility and adds 12dp of dead space
    to every header. This is the plan's own "grepped a value rather than a role" defect: `36.dp`
    matches three times, two of which mean *button*. Leave the chevron's box alone.

    **20c · There is no "section header" role in §Visual specification.** "the new type" was not a
    specification; the type table has Pivot, Row title, Row subtitle, Numerals, Letter header and
    Strip labels, and none of them is this. Today it is `titleSmall` + `SemiBold` (`:78`).
    **⛑ DECIDED 2026-08-25 — it takes the Letter header role exactly**: `headlineSmall`, weight 200,
    `onSurface` at `Opacity.inactivePivot`. A History section header and a Songs letter header are
    the same object — a sticky bar naming the group beneath it — so they get one style, and the
    contrast working from task 9e carries over unchanged. **Added to §Visual specification** as its
    own row rather than left implicit here.

    **20d · The count should stop being string-concatenated into the title.** `:77` builds
    `"$title ($count)"` in Kotlin — a hardcoded format that no translator can reorder, and it puts a
    number in a text style while Wave 2 established `MonoTabularNumerals` for exactly this. Render
    the count as its own `Text` in the numerals style, on the trailing side of the title.

    **20e · Play All stays on these headers, unlike 14b.** 14b removed Play All from the four
    strip screens because it was identical to tapping the first row. **That argument does not
    transfer**: two of History's three sections are grids of albums and artists with no first row to
    tap, so `onPlayAll` there (`:157`, `:229`) is the only way to play the section. Removing it would
    delete a real action to satisfy a consistency rule that was never about grids. History therefore
    keeps Play All while Songs and Faves do not — deliberate, and worth a line in the design doc.

    **20f · `ShowMoreItem` uses the wrong accent.** `HistoryTabScreen:318` tints "Show N more →" with
    `brandAccent`. The Wave 1 carry-forward decided the semantic accent is `accentColor.color`, and
    this is a semantic accent on an interactive affordance. Switch it. (The gradient border's
    `brandAccent` at `:60-62` disappears with the border, so after this the file has none left.)
    Also note `:316` appends `" →"` outside the string resource — fold the arrow into the resource or
    drop it.

    **20g · Removing the border makes two more things dead.** `barShape` (`:65`) is used only by the
    `.border(...)` call, and the commented-out `AnimatedVisibility` block (`:116-123`) is dead code
    whose only effect today is to keep the KDoc's "[Content is shown/hidden via AnimatedVisibility]"
    claim (`:37`) looking true — the component takes no `content` parameter at all. **ktlint cannot
    see the unused `AnimatedVisibility` import (`:3`), because the KDoc link counts as a usage** —
    the same invisible-to-lint shape as task 15's dead `@OptIn`. Delete the block, fix the KDoc, and
    the import goes with them.

    **20h · Expect History to still look half-done after this task, and do not "fix" it.** The
    sections render `AlbumGridItem` and `ArtistItem`, which are Wave 4's to square (tasks 24, 25). So
    task 20 leaves new headers above rounded tiles. That is the wave order working as intended
    (§Approach 2), not an omission.
21. **DONE — `305d6da`, plus `2644f25`.** **Playlists** — restyle `PlaylistItem`, square the 2×2 collage (~~`PlaylistItem:121`~~ — **wrong
    file, see 21a**), give the header strip a left label instead of the current empty spacer
    (`PlaylistsActionBar:73`, `Spacer(Modifier.weight(1f))` — **correct, and a trap; see the Wave 3
    progress note**). Note `PlaylistItem:133` keeps its `titleMedium` → `Medium` (500) override by
    decision in task 3; if this restyle sets the name's weight explicitly, that override becomes
    redundant — remove it then rather than leaving two competing weights. **That decision has since
    been invalidated by task 13 — see 21c.**

    **EXPANDED 2026-08-25.**

    **21a · The collage's rounding is in another file.** `PlaylistItem:121` is a section comment and
    `:122` is the call; the shape is `PlaylistCollage.kt:35`,
    `modifier.size(56.dp).clip(RoundedCornerShape(4.dp))`. Square it there. `PlaylistCollage` has
    exactly one caller, so this is safe.
    **The same line is a trap for 21b:** `.size(56.dp)` is applied *after* the incoming `modifier`,
    so it **overrides whatever size the caller passes**. `PlaylistItem` passing
    `Modifier.size(40.dp)` would silently keep rendering at 56dp. Take the hardcoded size out and let
    the caller own it.

    **21b · The row is still the old geometry — 72dp tall, 56dp artwork.** Task 13 moved `SongItem`
    to **64dp / 40dp** (⚑ DECIDED #1), and §Approach 1 says Songs "defines the shared row". A
    playlist row at 72/56 sits one swipe from song rows at 64/40.
    **⛑ DECIDED 2026-08-25 — match `SongItem`: 64dp row, 40dp collage**, `Spacing.md` gap,
    `Spacing.lg` spine, the same numbers `SongItem` uses, so the two tabs read as one list style.
    Note this leaves each collage cell 20dp; if that proves illegible on a device, the fix is the
    collage's fallback, not the row height — do not reopen the geometry.

    **21c · The `Medium` (500) override is now backwards, and task 3's reasoning no longer holds.**
    Task 3 kept it so that "playlist names stay **lighter** than song titles", which was true when
    `titleMedium` resolved to `SemiBold` (600) — 500 < 600. **Task 13 then set the song row title to
    an explicit `FontWeight.Normal` (400) at the `SongItem` call site.** So today a playlist name
    (500) renders *heavier* than a song title (400): the relationship task 3 protected has inverted,
    silently, without either task being wrong at the time. Drop the override; the name takes 400,
    like every other row title.

    **21d · The gradient border is the playing indicator, and §Visual specification deletes it.**
    Unmentioned by the old task. `PlaylistItem:96-108` builds a `borderModifier` that wraps the whole
    row in a gradient when the playlist is playing, applied at `:115`. "No borders" removes it — and
    with it the only signal that a playlist is the one playing.
    **⛑ DECIDED 2026-08-25 — re-code it the way task 13 re-coded the song row**: name in
    `accentColor.color` (never `brandAccent`), plus `Icons.Default.GraphicEq` overlaid on the
    collage, static and not animated, exactly as ⚑ DECIDED #4 specified it for `SongItem`. Two of
    §Visual specification's four channels (colour, glyph), and a playing playlist row then looks like
    a playing song row, which today it does not. Reuse `SongItem`'s glyph treatment rather than
    inventing a second one.

    **21e · What does the left label say?** "A left label" was not a specification. The pivot header
    directly above already reads "playlists", so repeating the word is dead weight.
    **⛑ DECIDED 2026-08-25 — the count**, in the §Visual specification "Strip labels" idiom:
    `labelSmall` mono, weight 600, `.13em` tracking, uppercase, reading e.g. `12 PLAYLISTS`. It fills
    the spine the spacer wastes, it is the one fact the screen does not already state, and it matches
    how `LibraryStrip` labels its own controls. **Make it a plurals resource**, not a concatenation —
    21h is about not repeating that mistake.

    **21f · The action bar keeps its glass and border, and both must go.**
    `ui/components/PlaylistsActionBar.kt` still has `frostedGlassRendered` (`:64`) and a
    `brandAccent` gradient `.border` (`:60`), with `barShape = RoundedCornerShape(8.dp)` (`:53`).
    Wave 0 task 5 already lists this as the one `frostedGlassRendered` call site Wave 3 retires.
    Square, opaque, borderless — the same treatment `LibraryStrip` got in task 14a. `barShape` dies
    with the border, as in 20g.

    **21g · The bar is a `stickyHeader`, like Faves' was.** `PlaylistsTabScreenContent:160-165`.
    Move it to a `Column` above the `LazyColumn` per 16f, for the same reasons. **Check the empty
    state when you do**: `:167-190` is a `LazyColumn` `item` using `fillParentMaxHeight(0.7f)`, which
    is measured against the lazy viewport — it survives the move, but it is the kind of thing that
    silently collapses if the container changes, so look at it.

    **21h · The subtitle is hardcoded English.** `:137-139` builds
    `"${playlist.songCount} Songs • ${formatPlaylistDuration(...)}"` in Kotlin — "Songs" is not a
    resource and the format is not reorderable. It is also `labelSmall`, while §Visual specification
    puts row subtitles at `bodySmall`/300. Fix both while the row is open.
    **This is not `SongItem`'s subtitle** — do not try to share the composable; the fields differ.
22. **MOVED TO WAVE 4 (task 25a) — do not delete the sidebar here.** Earlier drafts deleted
    `AlphabeticalIndexSidebar.kt` in this wave. **That breaks the build.** Its three callers are
    `SongsTabScreen:199` (removed in task 16), `AlbumsTabScreen:158` and `ArtistsTabScreen:164` —
    and Albums/Artists are not touched until Wave 4. Verified 2026-08-23.
23. **DONE — 2026-08-25.** Build + ktlint + manual after each. All four commits pass the automated
    set; the manual pass ran on the same device as task 18.

    1. **A History section header is legible at 50% opacity.** ✓ All three sections read clearly at
       24sp/weight 200, and the count sits beside the title in the numerals style rather than
       concatenated into it (20d). No border, no rounded bar (20g).
    2. **The 20dp collage cells — NOT VERIFIED.** The library had no playlist with four distinct
       covers, so the 2×2 case never rendered. The *geometry* is confirmed: the collage is square
       and 40dp, and a single-song playlist fills it with one cover. **The legibility question 21b
       flags is still open** and needs a playlist of four or more.
    3. **Paused vs Default on a playlist row — NOT VERIFIED.** Needs a playlist to be the active
       one; checking it means playing a playlist and then pausing, which this pass did not do.
       The Default state is confirmed correct: neutral `onSurface` name, neutral icons, no accent
       anywhere — which is the half `2644f25` changed.
    4. **The two plurals agree.** ✓ With exactly one playlist holding exactly one song, the bar read
       **"1 PLAYLIST"** and the row read **"1 song • 3:17"** — both singular. This is the check the
       "1 Songs" defect was found by, now closed in both places.

    Also confirmed: the action bar is square, opaque and borderless with the count on the left
    (21e, 21f), and the row is 64dp with a square 40dp collage and a weight-400 neutral name
    (21b, 21c).

    **20h confirmed as intended, not as a defect:** History's album and artist tiles still carry
    rounded corners and gradient borders under the new headers. Those are tasks 24 and 25.

    *A temporary playlist was created and deleted to run checks 2–4; the library is back to zero
    playlists. Playing a song to test the row did increment its play count and add a history entry —
    unavoidable, and the only lasting change this pass made.*

### Wave 4 — Grids — **COMPLETE**

> **Progress — 2026-08-25.** All five commits landed in the specified order, implemented from the
> spec below by a delegated agent: **24a** (`5c57a6c`), **24** (`59f2220`), **25b** (`2426410`),
> **25** (`a53fa2d`), **25a** (`0f0a6f8`). Task 26 is a verification task and produces no commit.
> `assembleDebug`, `assembleDebugAndroidTest`, `ktlintCheck` and `testDebugUnitTest` pass at every
> commit. Unit **249 / 0**, unchanged — see finding 1. Instrumented **101 → 102 / 0**, run after
> every screen-touching commit. All touched files are under the 300-line ceiling (`AlbumItem` 284,
> `ArtistItem` 251, `AlbumsTabScreen` 273, `ArtistsTabScreen` 288).
>
> **The spec held.** All twenty-three sub-tasks were implementable as written, including the four
> the review was written to defuse: the non-gradient playing border (24e), the two overlay stacks
> that are not the same stack (24h), `NowPlayingGlyph`'s fill-the-parent scrim (24f) and the second
> undersized tap target task 25 never named (25e). **The accent-scope defect Wave 3 shipped did not
> recur** — `brandAccent` is gone from all four files and `accentColor.color` appears exactly once
> per item file, on the name alone (verified 2026-08-25). That is the payoff for restating a global
> rule at the sub-task level rather than trusting §Visual specification to be consulted, which is
> the lesson Wave 3 wrote down.
>
> **Two findings, one of them a defect in this plan:**
> 1. **Task 26 contradicted task 25b about which test count rises**, and 25b was the correct one.
>    26 said "25b adds at least one, so the number should rise" under the *unit* heading, while 25b
>    says the new test "is instrumented, so it runs with the rest of the suite". `SongDaoTest` has
>    always lived in `androidTest`. Unit stayed at 249 and instrumented rose to 102. **Corrected in
>    task 26 below.** Worth noting as a class: the review wrote each sub-task carefully and then
>    summarised them in 26 from memory rather than from the sub-tasks.
> 2. **`AlbumGridItem`'s play/pause glyph is inverted, and disagrees with its own accessibility
>    label.** See the carry-forward below. Correctly left alone as out of scope and reported instead.
>
> **~~Carried forward~~ — FIXED 2026-08-25 in `5372bbe`, and the audit it prompted found nothing
> else.** `AlbumGridItem`'s play/pause icon was backwards.** `AlbumItem.kt:145-151` maps
> `Playing → Icons.Default.PlayArrow` and `Paused → Icons.Default.Pause`, which is the wrong way
> round: a button that pauses should show a pause glyph. Worse, `playDesc` immediately below
> (`:152-157`) is **correct** — `Playing` gets `cd_pause_album` — so the icon and its own content
> description contradict each other in both states, and a screen reader announces "Pause <album>"
> over a play triangle. **Pre-existing**, not introduced here: `git log -S` puts this mapping in
> `b1fbb84`, long before the restyle. No Wave 4 sub-task touches it and the agent left it rather
> than folding a behaviour fix into a restyle commit, which is right. Confirmed on-device before the
> fix: playing showed a triangle, paused showed bars.
> **Fixed in `5372bbe`** as a two-line change to the icon mapping alone — `playDesc` was already
> correct and was deliberately left untouched, since making the two agree by changing the
> *description* would have looked like a fix and preserved the bug.
> **The four sibling play/pause controls were audited and are all correct** — `ArtistItem`,
> `PlaylistItem`, `MiniPlayer` and `PlayerControls` each map Playing to a pause glyph with the
> description agreeing. So this was a one-off, not a pattern, and no sweep is owed.
>
> **⚑ It is also not testable as this suite is currently built, which is worth knowing before
> trusting the instrumented count to protect icon choices.** `OverlayIconButton` renders its `Icon`
> with `contentDescription = null` (`OverlayIconButton.kt:55`) and puts the real description on the
> outer `Box`, so the icon *vector* never reaches the semantics tree — and the description was
> already correct in both states. An `onNodeWithContentDescription` assertion, which is what all 20
> semantic assertions in `androidTest` use, passes identically on the buggy and the fixed code.
> There is **no `captureToImage` or screenshot-test precedent anywhere in `androidTest`** (verified
> 2026-08-25), so there was nothing to reuse. No test was added, deliberately, rather than adding
> one that asserts nothing. **The general point for Wave 5:** 102 green instrumented tests say
> nothing about which glyph is drawn, and this plan is a restyle. Consider whether a screenshot
> harness is worth establishing — note it against task 30.
>
> **Not verified, and named so it is not assumed:** History's album and artist sections with live
> data — the library's listening history was empty and play counts cannot be forced cheaply — and
> the two checks task 23 already had outstanding (the 20dp collage cells with four distinct covers,
> and Paused vs Default on a playlist row). None is Wave 4's work.

> **Design-reviewed 2026-08-25 — tasks 24, 25 and 25a.** This pass did for Wave 4 what `346ed05`
> did for Wave 1 and the 2026-08-25 pass did for tasks 20/21: it asks whether each instruction is
> *implementable and well-designed as written*, before a line is written, rather than discovering it
> with the file open the way tasks 16 and 19 did. All three tasks are rewritten below. Six line
> numbers were wrong, two instructions would have deleted a signal, one names a component the type
> system will not accept, and one cross-wave instruction inherited from Wave 3 is simply false here.
>
> **What the fact-check found:**
>
> | Claim | Reality |
> |---|---|
> | `SortFilterBar` at `AlbumsTabScreen:205` / `ArtistsTabScreen:214` | **`:196`** and **`:205`**. In both files the cited line is the `.onSizeChanged` modifier, not the call |
> | `AlphabeticalIndexSidebar` at `AlbumsTabScreen:158` / `ArtistsTabScreen:164` | **`:149`** and **`:155`** |
> | 18dp overflow target at `ArtistItem.kt:190`, "not 191" | The *correction* is the wrong one — `.size(18.dp)` is at **`:191`**. And see 25e: this is the value-grep defect, because there are **two** undersized targets and the task names one |
> | `AlbumItem.kt:86-88`, `albumArtShape` / `albumInfoShape` | ✅ exact (the declarations run `:85-88`) |
> | "remove the **gradient** border" (task 24) | **There is no gradient border in this file.** `AlbumItem.kt:290-299` is a solid `BorderStroke(1.5.dp, brandAccent)`, and it is the **playing indicator** — see 24e |
> | `OverlayIconButton` duplicated at `AlbumItem.kt:164-215` — "confirmed" | Two stacks exist, at `:164-193` and `:203-230`, but they are **not identical**: the icons are 20dp and 16dp, and the menu one wraps an extra `Box` to anchor its `DropdownMenu`. A parameterless extraction does not fit either — see 24h |
> | "reuse the equaliser glyph built in task 13f" | ✅ it exists, but not where the task implies: it is `NowPlayingGlyph` in its own file `ui/components/NowPlayingGlyph.kt`, `internal`, alongside `internal val NowPlayingScrim`. Task 24 should reuse **both** |
> | 25a: sidebar's last callers are removed by 24 and 25 | ✅ exactly two remain, `AlbumsTabScreen:149` and `ArtistsTabScreen:155`, plus the file's own preview. The deletion is clean after 24 and 25, and orphans `R.string.cd_jump_to_letter` — its only consumer |
>
> **Five findings that change the work:**
>
> 1. **`SortFilterBar.kt` has no task that deletes it.** It has exactly the same two callers as the
>    sidebar plus its own preview at `:167`, so it dies in this wave too — but 25a covers only the
>    sidebar, and the component is named nowhere except task 22's note and §Open items. **Folded into
>    25a**, which now deletes both files.
> 2. **19c is wrong for Wave 4.** It says "Tasks 24 and 25 need this same predicate for Albums and
>    Artists; use it, do not re-roll it", meaning `Song.matchesFilter`. They do not. Both lists are
>    **already filtered in SQL** — `LibraryViewModel.albumsFlow` and `artistsFlow` swap
>    `getAllAlbums()`/`getAllArtists()` for `searchAlbums(query)`/`searchArtists(query)`
>    (`:133-153`, `:155-176`), exactly as `songsFlow` does. There is no in-memory filtering on these
>    screens and `matchesFilter` must not be introduced to them. 19c was written from the Faves
>    screen, where the list genuinely arrives unfiltered; it generalised without checking.
> 3. **`n of N` costs nothing here either, but for the opposite reason to 19d.** 14c already built
>    `LibraryViewModel.totalCounts: StateFlow<LibraryCounts>` with `albumCount` and `artistCount`
>    (`:201-209`), and `HomeScreenContent` already collects `searchQuery` and `totalCounts`
>    (`HomeScreen:93-94`) and hands the trio to Songs (`:368-370`) and Faves (`:420-421`). Tasks 24
>    and 25 add the same three parameters to their screens and pass `totalCounts.albumCount` /
>    `.artistCount`. **No DAO, repository or ViewModel change** — 14c did that work a wave early.
> 4. **The artist denominator does not describe the artist list.** `getAllArtists()` groups by
>    `albumArtist AS name` (`SongDao.kt:51,57`) and `getArtistCount()` is
>    `COUNT(DISTINCT albumArtist)` (`:37`) — but `searchArtists()` groups by `artist` and filters on
>    `artist` (`:230,236,237`). Typing a filter therefore changes *what an artist is*, `n` can exceed
>    `N`, and the mismatch is already a half-broken navigation. Resolved in 25b.
> 5. **`LazyGridScope.stickyHeader` exists**, so §Scope's "replacing `AlphabeticalIndexSidebar` with
>    sticky letter headers" is achievable on the grids and is not a promise the tasks quietly drop.
>    See 24k. This is the one place where checking the platform produced good news rather than a
>    correction.
>
> **Six ⚑ points were raised and all six decided 2026-08-25.** Applied in place below; do **not**
> re-open them:
>
> 1. **The artist tile becomes a circle with plain type under it** — `FrostedGlassPill` leaves the
>    tile, the play control becomes an overlay button on the circle and the overflow sits beside it
>    (25c). Task 25's "square the pill *or* plain type under the circle" was an unstated either/or,
>    and neither branch was complete: the pill is glass, which §Visual specification kills, and it
>    holds two controls, not just the name.
> 2. **Both grids get sticky letter headers** (24k, 25h), reusing `letterRuns` unchanged.
> 3. **The playing tile is marked by a 32dp corner badge**, not by `NowPlayingGlyph`'s
>    fill-the-parent scrim (24f).
> 4. **The left spine is fixed in this wave, in its own commit first** (24a).
> 5. **`searchArtists` is corrected to mirror `getAllArtists`**, in its own commit before task 25
>    (25b).
> 6. **Three adjacent fixes are folded in**: the hardcoded dropdown strings in both files, the album
>    tile menu's duplicate Play all, and a song count on the album subtitle (24j, 25i).
>
> **Wave 4 is the first wave that can be verified as it is written.** Waves 1–3 were all specified
> and landed with no device in existence; the device arrived at the end of Wave 3 and §Verification
> records the result — 101 instrumented tests passing on their first ever run, and tasks 18 and 23's
> manual checklists worked through. So Wave 4 neither inherits a backlog of unrun automation nor
> gets to defer its own: `connectedDebugAndroidTest` is a **regression baseline** now, and a failure
> in it belongs to Wave 4. Task 26 is written on that basis.
> **What Wave 4 does inherit is the ⛑ 1056dp caveat.** The device is a tablet and the plan is
> designed against ~640dp, so every proportional claim the tablet run made is still open — and Wave
> 4 is the most proportional wave in the plan. Judge 24a, 24f, 25c and 24k under
> `adb shell wm size 1080x2400` + `wm density 420`, not at 1056dp.
>
> **Order: 24a → 24 → 25b → 25 → 25a → 26**, one commit each. 24a is a geometry-only change across
> every tab and goes first, where it can be looked at on its own rather than being mistaken for part
> of a restyle. 25b is a data-layer change and goes immediately before the screen that exposes it,
> for the same reason. 25a deletes two files and can only run after both screens are off them.
>
> **Sub-task lettering is out of sequence in task 25 and that is deliberate.** `25a` was already
> taken by the sidebar deletion, which task 22 and Wave 5 cross-reference by that ID, so task 25's
> own sub-tasks start at **25b**. Do not renumber to tidy it.

24. **DONE — `59f2220`** (24a landed first as `5c57a6c`). **Albums** — square corners throughout (including the asymmetric shapes at
    **`AlbumItem.kt:86-88`** — `albumArtShape` / `albumInfoShape`; earlier drafts said 81-83, which
    drifted when Wave 0 edited this file), ~~remove the gradient border~~ **remove the playing
    border and re-code what it signalled — see 24e**, restyle the info block to match
    the row's type, add the equaliser glyph to the playing album, widen the gutter to `Spacing.md`.
    Extract the duplicated `OverlayIconButton` (~~**`AlbumItem.kt:164-215`** builds the same
    `Box` + `Color.Black.copy(alpha = 0.45f)` + `CircleShape` stack twice — confirmed~~ — **twice,
    but not identically; see 24h**).
    **The equaliser glyph is built in task 13f** (noted 2026-08-24) — reuse that composable rather
    than inventing a second one; it existed nowhere when this task was drafted. It uses the same
    `Color.Black.copy(alpha = 0.45f)` scrim this file already builds, so the two should match.
    *It landed as `NowPlayingGlyph` in its own file, with the scrim extracted as `NowPlayingScrim` —
    reuse both, and see 24f for the size problem it has on a tile.*
    **Also swap `SortFilterBar` (~~`AlbumsTabScreen:205`~~ **`:196`**) for `LibraryStrip`, and remove
    `AlphabeticalIndexSidebar` (~~`AlbumsTabScreen:158`~~ **`:149`**).** Added 2026-08-23 — earlier
    drafts left both in place here while assuming task 14 and task 22 had already handled them.

    **EXPANDED 2026-08-25.** The paragraph above is right about what to touch and silent about every
    decision that determines what the tile ends up looking like. All line numbers verified
    2026-08-25 against `ui/components/AlbumItem.kt` and `ui/home/tabs/AlbumsTabScreen.kt`.

    **24a · The spine fix — first, its own commit, and not really an Albums change.**
    ⛑ DECIDED 2026-08-25. §Visual specification's headline claim is a single left spine that
    "header, pivot, strip, artwork and mini-player art all align to it", justified by "nothing in
    the app currently shares a margin". After three waves that is still true, and the reason is one
    line nothing accounts for: `HomeScreen:359` wraps the `HorizontalPager` in
    `padding(start = 8.dp, end = 8.dp)`. Everything inside it is offset by 8dp; the pivot and the
    mini player are siblings in `NavGraph`'s overlay (`:251-255`, `:349`) and are not. Measured from
    the screen edge today:

    | Element | Inset | Built from |
    |---|---|---|
    | Mini-player art | **8dp** | `MiniPlayer:112` |
    | Pivot label | **16dp** | `TopBarComponents:65`, `Spacing.lg` |
    | Album / artist tile | **16dp** | 8dp pager + 8dp grid `contentPadding` |
    | Song row artwork, `LibraryStrip` field, History's headers, playlist rows | **24dp** | 8dp pager + `Spacing.lg` on the item |

    **Delete the pager's horizontal padding and give the two grids `start`/`end = Spacing.lg`.**
    Every list screen already relies on its item's own `Spacing.lg` and sets no horizontal
    `contentPadding` — verified across all six tab screens — so removing the 8dp is what makes the
    16dp spine real rather than something each item has to add 8dp of nothing to. The mini player
    stays at 8dp: it is Wave 1's, it is marked complete, and it is the one component whose contrast
    repair was the plan's headline. **Note it for Wave 5** rather than reopening it here.

    This touches every tab, so it goes in **its own commit before any restyle**, where a regression
    is attributable. It is also the one Wave 4 change worth looking at on the device first, because
    it moves every row in the app by 8dp and nothing else about them.

    **24b · Squaring is four shapes, not two.** The task names `albumArtShape` and `albumInfoShape`
    (`:85-88`). There are two more, and missing them leaves rounded corners on the two paths that
    matter most:
    - `:93` — `Modifier.clip(RoundedCornerShape(8.dp))` on the tile root.
    - `:124` — `OverlayClip(RoundedCornerShape(8.dp))` inside the `sharedElement` block. This is the
      clip used **during the shared-element transition into Album detail**. Left rounded, the cover
      squares off on the grid and then visibly re-rounds itself for the length of every navigation.

    All four become `AppShapes.none`. `albumInfoShape` disappears entirely with the glass — see 24g.

    **24c · The info block loses its background, not just its rounding.** `:260` wraps the name and
    artist in `FrostedGlassPill` — glass, in the library, which §Visual specification removes and
    Wave 3 task 21f already removed from the one action bar that had it. The block becomes a plain
    `Column` on the list ground, with `padding(horizontal = 0.dp, vertical = Spacing.sm)`: the tile's
    own edge is the spine, so the pill's built-in 16dp of horizontal content padding was indenting
    the name away from the artwork above it.

    **`FrostedGlassPill` itself must NOT be deleted.** This is the mirror image of the 25a hazard.
    Tasks 24 and 25 remove its last two *in-scope* callers, but it has seven more on excluded detail
    screens — `PlaylistDetailScreen:249,269,299,318` and `DetailTopBar:74,95,130`. Grep before
    assuming glass is gone.
    *Related, and the reason the "square the pill" branch of task 25 could not have worked: the
    component's `shape` parameter is typed `RoundedCornerShape` (`FrostedGlassPill.kt:46`), so
    `AppShapes.none` — a `RectangleShape` — **will not compile**. Anyone squaring a pill in place
    would have had to widen the parameter to `Shape` first. Since both in-scope callers are dropping
    the component instead, leave the signature alone.*

    **24d · Type and content of the info block.** Per §Visual specification, and matching `SongItem`:

    | Line | Style | Weight | Content |
    |---|---|---|---|
    | Name | `titleMedium` | 400 | `album.name`, 1 line, ellipsis |
    | Subtitle | `bodySmall` | 300 | `album.artist` · song count |

    Today they are `bodyMedium`/SemiBold and `bodySmall`/Light (`:265,275`) — the name is both the
    wrong role and heavier than the song titles one tab away.
    **⛑ DECIDED 2026-08-25 — the subtitle gains the song count.** `Album.songCount` already exists
    and the tile never shows it; the chosen artist tile reads `30 songs · 5 albums`, so the album
    tile reads `NMIXX · 6 songs`. **A plurals resource, not a format string** — "1 Songs" shipped
    once already in task 21h and the review that caught it is three sub-tasks up this file.

    **24e · The border is the playing indicator, and the task calls it decoration.**
    `:290-299` draws a `BorderStroke(1.5.dp, brandAccent)` over `matchParentSize()` whenever
    `isActive`. Two things about the task's wording are wrong: it is **not a gradient** (there is no
    `gradientBorderStroke` in this file at all), and it is **not decoration** — it is the only
    full-tile signal that this album is the one playing. "No borders" deletes it; something has to
    take over, exactly as 21d found for `PlaylistItem`.
    Re-coded the way task 13 and task 21d re-coded their rows: **name in the semantic accent, plus
    the badge from 24f.** Two of §Visual specification's four channels, and a playing album tile then
    looks like a playing song row and a playing playlist row, which today it does not.

    **24f · The badge — `NowPlayingGlyph` needs a parameter before it fits here.**
    ⛑ DECIDED 2026-08-25. `NowPlayingGlyph` fills its parent with a 45% black scrim and a 20dp
    `GraphicEq` (`NowPlayingGlyph.kt:33,40`). On `SongItem`'s and `PlaylistItem`'s 40dp artwork the
    scrim *is* the badge. On a ~152dp tile the same code washes the entire cover at 45% around a
    small mark — which reads as *dimmed* or *disabled*, the opposite of what the playing tile should
    say, and makes the glyph the weakest of the four channels at exactly the size where it has the
    most room to be the strongest.
    **Use a 32dp `NowPlayingScrim` circle holding the `GraphicEq`, aligned top-start on the artwork.**
    That is the chip idiom this file already builds twice for its play and menu buttons (`:174-192`,
    `:211-229`), so the tile gains no new visual vocabulary, and the cover stays bright. Top-start is
    the only free corner: play is bottom-start (`:169`) and the menu is top-end (`:200`).
    *Implementation:* give `NowPlayingGlyph` a way to render as a fixed-size chip rather than filling
    its parent — the simplest form is a `size: Dp? = null` parameter where `null` keeps today's
    `fillMaxSize()` behaviour, so the two 40dp callers are untouched and need no edit. Keep the
    `internal` visibility and the "no content description" contract; the artwork's own description
    already announces the playing state, and 25c reuses the same chip.
    **Playing only, not Paused** — the same rule `PlaylistItem` follows (`:115`, and 21d): a paused
    album keeps the accent name and drops the badge, so the two states stay distinguishable without
    a third colour.

    **24g · Accent scope — five sites, all of them wrong.** This is the defect Wave 3's task 21
    shipped, and the review block above predicted this file would have it. It has it worse:
    `AlbumGridItem` uses **`brandAccent`**, which the Wave 1 carry-forward forbids outright, in five
    places — the name (`:80`), the artist subtitle at 75% alpha (`:282`), the play icon tint
    (`:186`), the menu icon tint (`:223`) and the border (`:295`). §Visual specification names five
    places the accent may appear and says "nowhere else"; a grid tile's subtitle and its two chrome
    icons are not among them. Pin the colours the way 13c pinned `SongItem`'s:

    | Element | Not playing | Playing |
    |---|---|---|
    | Name | `onSurface` | `accentColor.color` |
    | Subtitle | `onSurfaceVariant` | `onSurfaceVariant` — **unchanged** |
    | Play / menu icon | `onSurfaceVariant` | `onSurfaceVariant` — **unchanged** |
    | Badge glyph | — | `accentColor.color`, via `NowPlayingGlyph` |

    After this the file has **no `brandAccent` reference left**, and `LocalExtendedColorScheme` is
    imported only for `accentColor`.

    **24h · `OverlayIconButton` — the two stacks are not the same stack.** The task says the file
    "builds the same `Box` + `Color.Black.copy(alpha = 0.45f)` + `CircleShape` stack twice —
    confirmed". It builds a *similar* stack twice, and a parameterless extraction fits neither:

    | | Play (`:164-193`) | Menu (`:197-230`) |
    |---|---|---|
    | Outer | `.padding(4.dp).size(48.dp).align(BottomStart)` | `.align(TopEnd).padding(4.dp)` wrapping a second `Box` that carries `.size(48.dp)` |
    | Scrim | 32dp circle | 32dp circle |
    | **Icon** | **20dp** | **16dp** |
    | Extra | — | anchors a `DropdownMenu`, which is why the outer `Box` cannot be collapsed |

    Extract `OverlayIconButton(icon, contentDescription, onClick, modifier)` with the **32dp scrim and
    a 20dp icon fixed** — the 16dp menu icon is not a considered size, it is the smaller of two
    values that were never compared, and both are the same class of control. The menu keeps its own
    outer `Box` at the call site as the `DropdownMenu` anchor; the extraction replaces only what is
    inside it. Use `NowPlayingScrim` for the fill rather than re-writing the literal — its KDoc
    already says it matches these buttons, so today the constant and its stated referent are
    maintained separately.

    **24i · The screen: strip, empty state, and the third instance of a known defect.**
    - **`AlbumsTabScreen` early-returns on `albums.isEmpty()` (`:73-82`)** — the identical defect
      task 14 fixed on Songs and 19b fixed on Faves, still here because neither task touched this
      file. Since `albums` is the *filtered* list, mounting `LibraryStrip` inside that branch would
      let a zero-match filter unmount the only control able to clear it. Restructure exactly as
      `SongsTabScreenContent` now is: `Column` at the root, strip outside the conditional, only the
      list body swapped. **Do not reinstate the early return.**
    - **`R.string.empty_albums` splits in two.** `empty_albums` keeps the genuinely empty library;
      add `empty_albums_filtered` ("No albums match that filter") for `query.isNotEmpty()`, matching
      `empty_songs` / `empty_songs_filtered` and `empty_favorites` / `empty_favorites_filtered`.
    - **`LibraryStrip` mounts as a sibling above the grid in a `Column`** (16f), never as the overlay
      `SortFilterBar` is today. Delete `barHeightPx`/`barHeightDp` and the `onSizeChanged`
      (`:86,89,205`) with it — under the `Column` there is nothing to self-measure.
    - **New parameters:** `query: String`, `onQueryChange: (String) -> Unit`, `totalCount: Int`,
      passed from `HomeScreen:382` as `searchQuery`, `onSearchQueryChanged` and
      `totalCounts.albumCount`. `filteredCount` is `albums.size`. `sortOptions` stays
      `listOf(BY_ALBUM, BY_ARTIST)`, passed through as 14d and 19e established.
    - **Play All goes, per 14b** — `onPlayAll = { onPlaySongs(libraryUiState.songs, 0) }` (`:201`) is
      the call 14b described as "closer to a bug than a feature": it plays the whole library in
      alphabetical order, ignoring the filter. Shuffle stays and shuffles `libraryUiState.songs`.
    - **Do not introduce `Song.matchesFilter` here.** See finding 2 in the review block: this list
      arrives filtered from SQL.

    **24j · The menu, and one item that does nothing new.**
    ⛑ DECIDED 2026-08-25, both parts.
    - **The three labels become string resources.** `"Play all"`, `"Add all to queue"` and
      `"Add all to playlist"` are hardcoded English in Kotlin (`:236,243,250`) — the defect 21h fixed
      in `PlaylistItem`, and CLAUDE.md's checklist forbids it outright.
    - **Drop the menu's Play all.** `AlbumsTabScreen:138-139` wires `onPlayClick` and `onPlayAll` to
      the *same lambda*, `onAlbumPlayPause(album.id)`, so the menu's first item is byte-identical to
      the play button overlaid on the artwork beside it — 14b's argument, applied to the tile menu
      rather than the bar. Remove the item and the `onPlayAll` parameter from `AlbumGridItem`.
      **This edits an excluded screen:** `ArtistDetailScreen:433` passes `onPlayAll` too. Dropping a
      parameter is a compile error there, not a silent change — expected, but name it.

    **24k · Letter headers on a grid — the platform does support this.**
    ⛑ DECIDED 2026-08-25. §Scope promises "Replacing `AlphabeticalIndexSidebar` with sticky letter
    headers"; task 16 delivered that on Songs and tasks 24/25 said only "remove". Verified against
    foundation **1.10.6** (`androidx/compose/foundation/lazy/grid/LazyGridDsl.kt:480-503` in the
    sources jar): `LazyGridScope.stickyHeader(key, contentType, content)` exists, carries **no
    experimental annotation** — so no `@OptIn`, same as the list overload in 16c — and its KDoc
    states "Sticky Headers are full span items, that is, they will occupy
    `LazyGridItemSpanScope.maxLineSpan`". There is no `span` parameter because there is nothing to
    decide.

    Build it from what task 16 already shipped, unchanged:
    - `List<T>.letterRuns(keySelector)` from `util/LetterKey.kt`, **never `groupBy`** (16g).
    - `String.toLetterKey()`, the empty-safe form. Note `AlbumsTabScreen:103-104` currently calls
      `album.artist.first().toLetterKey()`, and `String.first()` **throws** on an empty string — the
      pre-existing hazard 16a flagged. The rewrite drops it rather than carrying it over.
    - The key selector follows the active sort, as `:102-105` already does: `BY_ARTIST` keys on
      `album.artist`, everything else on `album.name`.
    - Headers keyed `"letter_${run.startIndex}"`, **not** on the letter — a letter can head two runs
      under the case-sensitive comparators, and duplicate keys in a lazy grid are a crash (16g).
    - Their own `contentType`, or they land in the tiles' reuse pool.
    - Header style is §Visual specification's Letter header row, identical to Songs':
      `headlineSmall`, weight 200, `onSurface` at `Opacity.inactivePivot`, on an opaque `surface`
      background, left-aligned on the spine.

    **16g's index hazard does not apply here** and nobody should engineer against it: the grid
    addresses albums by `album.id` (`:136`), not by list position, so a run that reorders nothing
    cannot mis-target a tap. Runs still tile the list in its own order, which is what keeps the
    headers honest.
    *Consequence worth expecting rather than fixing:* because headers are full-span, every letter
    group starts a fresh row and the last row of each group can be half-empty. That is the correct
    behaviour and it is what the layout looks like.

    **24l · Deleting the rail frees the right gutter and one more `displaySmall` consumer.**
    Delete the `AlphabeticalIndexSidebar` call (`:149-170`), `scrollBarWidthPx`/`scrollBarWidthDp`
    (`:87,90`), the `end = scrollBarWidthDp + 8.dp` content padding (`:120`), the
    `hintVisible`/`hintLetter` state (`:92-93`) and the hint overlay (`:173-193`) — the overlay
    exists only to preview the letter the rail is scrubbing to, and with no rail there is nothing to
    preview. `rememberCoroutineScope`, `gridState` and `albumLetterIndexMap`/`letters` go with them
    unless the header work still needs the state.
    **The hint overlay is one of `displaySmall`'s three remaining consumers** (`:189`); 25g removes
    the second, after which `CustomTabRow` is the only one left and retargeting the role becomes
    safe. Note for Wave 5 — this is the condition §Open items is waiting on.

    **24m · Three callers, and two of them are not this screen.** `AlbumGridItem` is called from
    `AlbumsTabScreen:134`, **`HistoryTabScreen:188`** (in scope, and the tile 20h deliberately left
    rounded under Wave 3's new headers) and **`ArtistDetailScreen:423`** (excluded, inherits — the
    same arrangement §Scope's table makes for `SongItem`, and 13k's instruction applies verbatim).
    Look at all three before calling the task done; the gutter and geometry changes alter History's
    two-up rows and Artist detail's album grid as well.

25. **DONE — `a53fa2d`** (25b landed first as `2426410`). **Artists** — ~~square the name pill or replace it with plain type under the circle~~ **see
    25c**; give the 18dp overflow tap target its 48dp hit area (~~**`ArtistItem.kt:190`**, not
    191~~ — **`:191`, and it is not the only one; see 25e**).
    **Also swap `SortFilterBar` (~~`ArtistsTabScreen:214`~~ **`:205`**) for `LibraryStrip`, and remove
    `AlphabeticalIndexSidebar` (~~`ArtistsTabScreen:164`~~ **`:155`**).** Added 2026-08-23, same
    reason as task 24.

    **EXPANDED 2026-08-25.** Sub-tasks start at **25b**; `25a` below is the sidebar deletion and
    keeps its ID — see the review block.

    **25b · `searchArtists` does not select the same population as `getAllArtists`. Fix it first,
    in its own commit.** ⛑ DECIDED 2026-08-25.

    | Query | Groups by | Filters on | Joins art on |
    |---|---|---|---|
    | `getAllArtists()` (`:49-61`) | `albumArtist AS name` | — | `songs.albumArtist` |
    | `getArtistCount()` (`:35-37`) | `COUNT(DISTINCT albumArtist)` | — | — |
    | **`searchArtists()` (`:228-241`)** | **`artist`** | **`artist`** | **`songs.artist`** |

    So the Artists tab lists album-artists until you type, and track-artists afterwards. Three
    consequences, in ascending order of how bad they are:
    1. `n of N` compares counts from two different populations — `n` can exceed `N`, and "7 of 5" in
       a brand-new strip reads as a bug in the strip.
    2. Featured and compilation artists appear *only* while a filter is active, so the tab's contents
       change identity rather than merely narrowing.
    3. Tapping one is a half-broken navigation **today**: `getSongsByArtist` matches `artist OR
       albumArtist` (`:80-83`) so the songs load, but `getArtistByName` is `WHERE albumArtist = :name`
       (`:63-76`), so the detail header resolves to `null`.

    Change `searchArtists` to mirror `getAllArtists` exactly — `SELECT albumArtist AS name`,
    `LEFT JOIN artist_images ai ON ai.artistName = songs.albumArtist`,
    `WHERE albumArtist LIKE '%' || :query || '%'`, `GROUP BY name` — and pin the parity with a
    `SongDaoTest` case, the way `SongFilterTest` pins `matchesFilter` against `searchSongs`. That
    test is instrumented, so it runs with the rest of the suite rather than merely compiling — which
    is the difference between this wave and the three before it.

    **It changes visible behaviour**, so it goes in its own commit ahead of the restyle, on the same
    reasoning the plan uses to keep the collator fix out of a restyle wave — with the difference that
    the collator can wait and this cannot, because task 25 is what puts the number on screen.

    **25c · The tile: circle, then plain type under it.** ⛑ DECIDED 2026-08-25.
    Task 25 offered "square the name pill **or** replace it with plain type under the circle" as if
    either were a complete instruction. Neither was. The pill is `FrostedGlassPill` (`:141`) — glass,
    which §Visual specification removes from the library — and it is not a name label: it holds the
    **play/pause control** (`:153-166`) and the **overflow menu** (`:184-213`) as well. "Square the
    pill" would have kept the glass and squared it; "plain type under the circle" would have deleted
    the home of two controls without saying where they go.

    It also does not fit. At the default `imageSize = 152.dp` the pill is 144dp wide, of which
    `FrostedGlassPill`'s own content padding takes 32dp, leaving 112dp; in the playing state the
    icon, overflow and two spacers take 48dp of that, so the name gets **~64dp** — about ten
    characters of `labelMedium`/SemiBold. "The Beatles" already ellipsises on the Artists tab today.

    The tile becomes:

    ```
    ╭───────────╮
    │    ███    │   CircularArtistImage, unchanged shape
    │   █████   │
    │  ███████  │   ● overlay play/pause, bottom-start
    │ ●▶█████   │   (24h's OverlayIconButton, same 32dp chip)
    ╰───────────╯
    The Beatles       titleMedium / 400
    30 songs · 5 albums   bodySmall / 300, plurals
    ```

    - `FrostedGlassPill` leaves this file. **Do not delete the component** — see 24c.
    - The play/pause control becomes an `OverlayIconButton` on the circle, bottom-start, reusing 24h's
      extraction. That is what buys it a 48dp target for free (25e).
    - The overflow moves beside it — bottom-end on the circle, so both controls are chips on the
      portrait and the type below stays uninterrupted.
    - Name and subtitle are plain `Text` under the circle, left-aligned on the tile's own edge, using
      the same two roles as the album tile in 24d. `Artist.songCount` and `Artist.albumCount` both
      already exist. **Two plurals resources**, not a concatenation.
    - **The circle stays a circle.** §Visual specification's "square is the default" governs artwork,
      rows, bars and the mini player; a portrait of a person is the one place the Zune vocabulary this
      plan is preserving deliberately used a round mark, and squaring it would make artists and albums
      indistinguishable at a glance. State it here so a later sweep does not "fix" it.

    **25d · The pill's departure removes the tile's second playing signal too, in another file.**
    `CircularArtistImage:50-56` draws `gradientBorderStroke(CircleShape, 1.5.dp).shadow(4.dp)` when
    `isPlaying`, and `ArtistItem:116` passes `isActive` into it. That ring is a border and an
    elevation, both of which §Visual specification removes, and it is **the last in-scope
    `gradientBorderStroke` call site** — every other survivor listed in 13g is on an excluded detail
    screen, the player, or the widget preview (verified 2026-08-25).
    Delete the ring, the shadow and the `isPlaying` parameter. What replaces it is 24f's badge,
    top-start on the circle — so this tile ends up coded exactly like the album tile: **accent name +
    badge for Playing, accent name alone for Paused, neither for Default/Playable.**
    `CircularArtistImage` has exactly one production caller, so this is contained; its own preview
    (`:102-108`) passes `isPlaying = true` and needs updating with it.

    **25e · Two undersized tap targets, and the task names one.** This is the plan's own
    "grepped a value rather than a role" defect in mirror image — the grep found `18.dp` and stopped:
    - **Overflow** — `Icon(...).size(18.dp).noRippleClickable { }` at `:191-192`. Named by the task.
    - **Play/pause** — `Icon(...).size(20.dp).noRippleClickable { }` at `:164-165`. **Not named**, and
      it is the *more* used of the two.

    Both are icons carrying their own click, so both are exactly as large as their glyph. 25c fixes
    them by construction rather than by padding: each becomes an `OverlayIconButton`, whose 48dp
    outer `Box` is the target and whose 20dp icon is the mark. Nothing needs a bare `.size(48.dp)`
    bolted on.

    **25f · Accent scope.** Better than `AlbumGridItem` and still wrong. This file correctly uses
    `accentColor.color` and not `brandAccent` (`:92,99`), but applies it via `iconTint` to **both**
    the play/pause icon (`:161`) and the overflow icon (`:188`) as well as the name. §Visual
    specification allows the accent on a playing row's title and nowhere else. Pin it as 24g does:
    name takes `accentColor.color` when active and `onSurface` otherwise; **both icons take
    `onSurfaceVariant` in every state** — note that the inactive branch is currently `onSurface`
    (`:94`), which is also not the neutral `SongItem` and `PlaylistItem` settled on. After this,
    `iconTint` is a constant and should stop being a `val` computed from state.

    **25g · The screen.** Identical in shape to 24i; the differences are worth stating rather than
    leaving to inference:
    - **Early return on `artists.isEmpty()` (`:73-82`)** — restructure as 24i does. Fourth instance.
    - **`R.string.empty_artists` splits in two**, gaining `empty_artists_filtered`.
    - **`LibraryStrip` as a `Column` sibling** (16f); delete `barHeightPx`/`barHeightDp` and the
      `onSizeChanged` (`:86-87,214`).
    - **New parameters** `query`, `onQueryChange`, `totalCount`, wired at `HomeScreen:399` from
      `searchQuery`, `onSearchQueryChanged`, `totalCounts.artistCount`. `filteredCount` is
      `artists.size`.
    - **`sortOptions` is `listOf(BY_ARTIST, BY_PLAY_COUNT)`** (`:207`) — note this screen is the only
      grid with a **numeric** sort, which 25h turns on.
    - **Play All goes** (`:210`), Shuffle stays.
    - Delete the rail (`:155-179`), the hint state and overlay (`:92-93,182-201`) and
      `scrollBarWidthPx`/`scrollBarWidthDp` (`:89-90`). **The overlay at `:198` is `displaySmall`'s
      last consumer outside `CustomTabRow`** — after this task, Wave 5 can retarget the role.

    **25h · Letter headers, and the sort that must not have them.** As 24k, keyed on `artist.name`
    via `String.toLetterKey()`. **Under `BY_PLAY_COUNT`, emit no headers at all** — 16b's rule, and
    `SongsTabScreen.rememberLetterRuns` already encodes it as a `null` key selector for the numeric
    sorts. Note the rail this replaces got this **wrong**: `:97-103` builds its letters from
    `name.first()` regardless of `sortOrder`, so today the Artists tab shows an A–Z rail over a list
    ordered by play count. Removing the rail fixes that by accident; the headers must not
    reintroduce it.
    As on Albums, the 16g index hazard does not apply — the grid addresses artists by `artist.name`
    (`:120`), not position.

    **25i · The menu's four labels are hardcoded English** (`:199-202`, in a `listOf(action to
    "label")`). ⛑ DECIDED 2026-08-25 — resource them, as 24j does. The `listOf` pairing has to become
    a `when` or carry string ids, since `stringResource` is `@Composable` and cannot be called while
    building a plain list outside composition.

    **25j · Two callers, one of them History's.** `ArtistItem` is called from `ArtistsTabScreen:132`
    and **`HistoryTabScreen:261`**, both at the default `imageSize`. 25c changes the tile's height —
    type moves from *over* the circle to *under* it — so History's horizontally scrolling artist row
    grows. In scope, expected, and the completion of what 20h deliberately deferred; look at it.

    **25a. DONE — `0f0a6f8`. Delete `AlphabeticalIndexSidebar.kt` — and `SortFilterBar.kt` with it** — moved here from
    task 22 on 2026-08-23. Only now is nothing referencing it: tasks 16, 24 and 25 remove its three
    callers, in that order. Confirm
    with a grep before deleting. This resolves the 9sp finding (`AlphabeticalIndexSidebar.kt:110`)
    by removal rather than repair. (Kept as “25a” rather than renumbered, so the task IDs in Wave 5
    and the cross-reference in task 22 stay stable.)

    **EXPANDED 2026-08-25 — the wave's one irreversible step, and it was covering half the ground.**

    **Verified 2026-08-25, before trusting the deletion.** `AlphabeticalIndexSidebar` has exactly two
    production callers left — `AlbumsTabScreen:149` and `ArtistsTabScreen:155` — plus its own preview
    at `:126`. Task 16 removed the third. So the claim holds, and the ordering constraint is real:
    **this task cannot run until 24 and 25 have both landed.**

    **`SortFilterBar.kt` dies in this wave too, and no task said so.** It has the *same* two callers
    (`AlbumsTabScreen:196`, `ArtistsTabScreen:205`) plus its own preview at `:167`. The component is
    named in task 22's note and in §Open items, but 25a covered only the sidebar, so the wave would
    have ended with a dead 180-line file that `ktlintCheck` and the compiler are both happy about.
    **Delete both files here.** `SortFilterBar` also carries the library's last
    `frostedGlassRendered` call (`:79`), so its deletion is what finally makes "no glass in the
    library" true — `FrostedGlassPill` survives only on excluded detail screens (24c).

    **Grep for orphaned resources after both files go.** `R.string.cd_jump_to_letter` is used by the
    sidebar and **nothing else** (verified 2026-08-25) — drop it, the way task 15 dropped
    `R.string.cd_search`. Check `SortFilterBar`'s strings the same way rather than assuming.

    **Nothing else imports either file** — both are `ui/components/`, and their only non-caller
    references are the two screens' `import` lines, which 24 and 25 remove as part of their own work.

26. **DONE — 2026-08-25, no commit (verification task).** ~~**Build + ktlint + manual.**~~ **Build + ktlint + unit + instrumented + manual.**

    **REWRITTEN 2026-08-25**, after the device arrived and §Verification's blocked state was
    resolved. Wave 4 is the first wave that can be verified *as it is written* rather than
    retrospectively, so this task is a real gate rather than a deferred checklist. Two things it
    inherits rather than starts: the **two checks task 23 could not complete**, and the
    **⚑ 1056dp caveat**, which the tablet run left open for every proportional claim in the plan.

    **Automated, at every commit:**
    `.\gradlew.bat --offline assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest`.
    Unit tests are at **249 / 0 failures** and must not drop.
    ~~25b adds at least one, so the number should *rise*.~~ **WRONG, corrected 2026-08-25 — 25b's
    test is instrumented.** `SongDaoTest` lives in `androidTest` and always has, which 25b's own
    text says and this summary contradicted. The unit count stays at **249**; the *instrumented*
    count is the one that rises, 101 → **102**.

    **Instrumented — now a regression baseline, not an unknown.**
    `.\gradlew.bat --offline connectedDebugAndroidTest`. The suite is **101 passing / 0 failures**
    as of Wave 3's run, so unlike every prior wave a failure here is Wave 4's own and should be
    treated as one. Tasks 24 and 25 restructure two screens that `LibraryScreenTest` drives through
    `HomeScreenContent` (`tabSwitching_showsAlbums` among them); re-run after each commit rather
    than once at the end, or a failure will be expensive to attribute.

    **The device is a 1056dp-wide tablet and the plan is designed against ~640dp** — the ⚑ in
    §Verification. Logic verifies fine at that width; proportions do not, and Wave 4 is the most
    proportional wave in the plan: 24a's spine, 24f's badge on a full-size tile, 25c's type under
    the circle and 24k's half-empty group rows are all judgements about a phone. **Force a phone
    viewport before judging any of them** — `adb shell wm size 1080x2400` + `wm density 420`, reset
    with `wm size reset` + `wm density reset`. This is also the run that can finally close §Context's
    density-sensitive findings, which task 18 explicitly could not.

    **What to look at, in priority order:**
    1. **24a's spine, on every tab.** It moves every row in the app by 8dp and is the one change
       that can be judged entirely on its own. Pivot, song row, tile and strip should share one left
       edge. Do this at 640dp — at 1056dp an 8dp error is invisible.
    2. **A playing album tile and a playing artist tile.** The badge should read as a marker on
       bright artwork, not as a dimmed tile — that is the whole reason 24f rejected the fill-scrim,
       and it is the judgement most likely to be wrong. Check Paused too: accent name, no badge.
    3. **Letter headers on a two-column grid.** Full-span, pinned and visible below the strip, each
       group starting a fresh row. Then switch Artists to Plays: **no headers at all** (25h).
    4. **Filter the Artists tab after 25b** — the count is sane, and an entry that appears while
       filtering still resolves to a detail screen with a header. The fix is invisible unless you
       go looking for what it removed.
    5. **The two grids filtered to zero matches**: the strip stays mounted, the wording distinguishes
       an empty library from an unmatched filter, and clearing restores the list.
    6. **History's album and artist sections** — 20h deliberately left them rounded and bordered
       under Wave 3's new headers, and this is the wave that finishes them — and **Artist detail's
       album grid** (`ArtistDetailScreen:423`), which inherits 24 without being worked on.
    7. **The two checks task 23 could not run**, both of which need library state Wave 4 does not
       otherwise create: the **20dp collage cells** with a playlist of four or more distinct covers,
       and **Paused vs Default on a playlist row**. Neither is Wave 4's work, but both are cheap
       while a device is in hand and 21b's legibility question is still open.
    8. **Light theme**, unchecked in every run so far because the device is in night mode. §Scope
       excludes it, so this is confirming Wave 4 does not make it *worse* — particularly 24g's and
       25f's neutral tints, which are the kind of change that reads fine dark and inverts badly.
       the 20dp collage cells, and Wave 1's every-tab-both-themes sweep.

### Wave 5 — Consolidation — **TASKS 32, 30, 27, 28, 29 COMPLETE; TASK 31 OUTSTANDING**

> **Progress — 2026-08-25.** Five commits, in the reviewed order, implemented from the spec below by
> a delegated agent: **32** (`2095aa7`), **30** (`c146baf`), **27** (`27e5e0d`), **28** (`1a9e692`),
> **29** (`25e6988`). **Task 31, the design doc, is deliberately not done here** — it is being
> written separately, since it has to carry the reasoning behind twenty ⚑ decisions across five
> waves, much of which lives in the review passes rather than in the code.
>
> **Unit 249 → 255** (+6, all from `SortComparatorsTest`, task 32). **Instrumented 102 → 127** (+25,
> all from `AlbumGridItemTest` 11 and `ArtistItemTest` 14, task 30). Both counts held flat through
> tasks 27 and 28, which is what the spec predicted and what confirms the migration changed no
> behaviour.
>
> **The spec held, including its highest-risk instruction.** 27b warned that `Spacing` and
> `IconSize` collide at 24 and 32 and that the migration therefore had to be done by reading rather
> than by replacing. Audited afterwards: **every collision case is correctly role-assigned** —
> `Spacing.xl` appears once, on a `.padding()`; every `IconSize.md` and `IconSize.lg` is on a
> `.size()` of an icon. The two things the spec told the wave *not* to do were also left alone —
> `SongItemVariant.Checkable` and `FrostedGlassPill`'s preview `brandAccent` are untouched — and no
> `FrostedActionBar` was built.
>
> **Task 27, measured.** ~79 literals found against the spec's 77 (recount drift, not a scope
> disagreement). **~49 migrated** to `Spacing`/`IconSize`; **9 became named private vals** for
> component geometry with no matching token (`DefaultArtistImageSize`, `MiniPlayerArtSize`,
> `PlayPauseButtonSize`, `EmptyStateIconSize`, and others), which is 27c's convention working; the
> rest were correctly left as literals. **Three files needed no change at all** — `SongItem.kt`,
> `PlaylistItem.kt` and `OverlayIconButton.kt` were already fully tokenised, which is what Waves 2
> and 4 building to the tokens was supposed to achieve.
>
> **Three genuinely ambiguous cases**, decided and commented in code rather than guessed silently:
> a 42dp→8dp `RoundedCornerShape` radius on the mini player's play/pause background (a *shape*
> argument — neither spacing nor icon size, left a literal); the syncing-dot diameter in
> `LibraryStatusLine` (component geometry that happens to equal `Spacing.sm`); and a preview-only
> `navigationBarInset` in `MiniPlayerPreviews` simulating an OS inset rather than app spacing. The
> last two went to tokens on a value match. **A stricter reading of 27c would make both named vals**,
> since 27c's rule is that geometry belongs to the component; worth revisiting if either is ever
> changed for a reason unrelated to spacing.
>
> **One finding materially larger than the spec.** 29c cited a single dead `@OptIn` in `NavGraph`,
> from task 15. That one was already gone — but testing each annotation by removing it and
> compiling (the only reliable method, since nothing in the toolchain flags this) found
> **`@OptIn(ExperimentalSharedTransitionApi::class)` dead in six in-scope files** (`HomeScreen` ×2,
> `AlbumsTabScreen`, `ArtistsTabScreen`, `NavGraph`, `AlbumItem`, `ArtistItem`) and
> **`ExperimentalMaterial3Api` dead in two more** (`HomeScreen`'s `HomeScreenContent`,
> `LibraryStrip`). The shared-transition API has **graduated to stable** in this project's Compose
> BOM (2026.01.01). All nine in-scope instances removed. Verified afterwards that this removed dead
> annotations and not real usage: `sharedElement` and `SharedTransitionScope` are still called in
> `AlbumItem.kt` with the annotation gone and the build green. `Type.kt`'s `ExperimentalTextApi` was
> confirmed the opposite way — removing it breaks the build — and stays.
> **The same dead annotations exist on the excluded detail screens** (`AlbumDetailScreen`,
> `ArtistDetailScreen`, `QueueSheet`), confirmed and then reverted as out of scope. **Hand this to
> 28d's follow-up.**
>
> **⚑ Outstanding, and not to be recorded as done:**
> 1. **Task 29's instrumented run.** The device physically disconnected during task 29 — Windows
>    reports the USB ADB interface as `CM_PROB_PHANTOM`, which is a cable or hardware fault, not an
>    adb daemon problem — and has not returned (re-checked: `adb devices` is empty). Build, ktlint
>    and 255 unit tests pass for `25e6988`; **the instrumented suite has not run against that commit
>    specifically.** Run it when a device is back.
> 2. **Every visual check this wave called for is outstanding.** Task 32 changes list order on every
>    library screen; 27d retargets `displaySmall` with *no visual change intended*, which is exactly
>    how a type regression ships; 27e moves the mini player 8dp; 28c relabels six sort chips. None
>    has been seen. The automated suite cannot see any of them — see 30b, which is the whole point.

> **Design-reviewed 2026-08-25 — the last wave, and the first one reviewed with the whole plan
> behind it.** Same question as every review before it: is each instruction implementable and
> well-designed *as written*? Tasks 27–31 are rewritten below and one new task is added. Wave 5 was
> the only wave whose facts had been checked but whose design had not, and the check found a
> different failure mode from the earlier waves: not wrong claims about components, but **tasks that
> had quietly gone stale while other waves worked underneath them**.
>
> **What the fact-check found:**
>
> | Claim | Reality |
> |---|---|
> | Task 29: "the **12** `noRippleClickable` sites — count verified exact 2026-08-23", `ArtistItem ×3, AlbumItem ×3, SongItem ×2, …` | **9 sites, and every entry in the breakdown is wrong.** `SongItem ×2`; ×1 each in `ArtistSubTabHeader`, `AlbumItem`, `ArtistItem`, `CollapsibleSection`, **`OverlayIconButton`**, `SongOverflowMenu`, `TopBarComponents`. The count was exact when written and Wave 4 invalidated it — see 29a |
> | Task 28: "the five action bars" | One **deleted** (`SortFilterBar`, task 25a), one **de-glassed and kept** (`PlaylistsActionBar`, task 21f), and **three untouched on excluded screens** — see 28a |
> | Task 28: the `FrostedActionBar` extraction | `FrostedActionBar` **does not exist**. It is a proposal at `docs/ui-audit.md:207`, never built. The task is right to call itself a re-evaluation; it reads as though the component were real |
> | Task 27: "touched files" | **52 files, 201 literals** — including `PlayerControls` (27), `NowPlayingWidgetPreview` (24), `ArtistDetailScreen` (14) and `AlbumDetailScreen` (10), every one of them **excluded by §Scope** and touched only incidentally. In-scope is **24 files, 77 literals** — see 27a |
> | "`displaySmall` is down to three consumers" (task 16d) | **One**: `TopBarComponents.kt:101`. Tasks 24l and 25g removed the other two. The condition the plan has been waiting on is met — see 27d |
> | "`LibraryViewModel.kt` sits at exactly 300 lines" (Wave 2 carry-forward) | **296.** Four lines of slack. Task 32 adds to it, so it is worth re-checking, but it is not at the ceiling |
> | The collator fix is "three text sorts" (Wave 2 carry-forward) | **Eleven text comparators across three files** — and favourites are sorted **twice**. See task 32 |
>
> **Three findings that change the work:**
>
> 1. **Task 27 cannot be executed as written, for two independent reasons.** `Spacing`
>    (4/8/12/16/24/32) and `IconSize` (20/24/32/40) **collide at 24 and 32**, so no value-driven
>    migration can tell `Spacing.xl` from `IconSize.md` — this plan's own recurring defect, in its
>    purest form, sitting inside the task that exists to tidy up. And **32 of the 77 in-scope
>    literals have no token at all**. Resolved in 27b and 27c.
> 2. **Task 28's extraction would cement exactly what this plan removed.** The three surviving bars
>    are all on excluded screens and all still carry glass and a gradient border, so the surface they
>    share *is* the two effects Waves 0–4 spent five waves deleting. The audit's proposal predates the
>    design direction it would now be built against. ⛑ DECLINED — see 28b.
> 3. **Favourites are sorted twice, by two rules that disagree.** `MetadataViewModel:55-60` sorts
>    `favorites`, then `FavoriteTabScreen:61-63` sorts the result again — and the two differ, because
>    the ViewModel lowercases the title (`:55`) and the screen does not (`:63`). The screen sorts
>    last, so it wins, which is precisely the "Faves orders the same songs differently from Songs"
>    symptom the Wave 2 carry-forward describes. **The carry-forward named the symptom and missed the
>    cause**, because it looked at the comparators and not at how many of them run. See task 32.
>
> **The structural finding, and the reason this wave needed a review more than its task lines
> suggest.** Wave 5's five one-line tasks are a small fraction of Wave 5's actual work.
> **Thirteen carry-forwards are filed against it from other waves; the task lines mention three.**
> The rest — the collator fix, the `displaySmall` retarget, the dead-`@OptIn` sweep, the mini
> player's spine, the "which Wave 0 keep-it decisions went stale" sweep, the surviving `brandAccent`
> sites, the screenshot-harness question — exist only as sentences ending "note it for Wave 5",
> scattered across 2,400 lines and discoverable only by grepping. That worked while waves were
> landing and someone was reading the whole document; it does not survive a handoff. **Every one of
> them is now named in a task below.** If a future wave files something against a later wave, file it
> in that wave's task list, not only at the point of discovery.
>
> **Five ⚑ points were raised and all five decided 2026-08-25.** Applied in place; do **not**
> re-open them:
>
> 1. **Task 27 migrates by role, in-scope files only** (27a–27c). 48dp touch targets stay literals;
>    no `TouchTarget` token.
> 2. **Task 28 is DECLINED**, with a written verdict and a handoff rather than code (28b).
> 3. **The collator fix lands, and takes the double-sort with it** — new task 32, first in the wave.
> 4. **Task 30 writes the two missing grid-tile test classes** and **proposes** the screenshot harness
>    rather than building it, so the plan ends dependency-free (30a, 30b).
> 5. **Three of the four small carry-forwards are done**: `displaySmall` retarget (27d), the mini
>    player's spine (27e), the `SortOrder` label rewording (28c). **The dead-code pair is
>    deliberately NOT done** — `SongItemVariant.Checkable` and `FrostedGlassPill`'s preview
>    `brandAccent` stay, on 13j's original reasoning. See 29c.
>
> **Order: 32 → 30 → 27 → 28 → 29 → 31.** Two departures from the numbering, both deliberate:
> **32 goes first** because it is the only behaviour change in the wave and wants to be attributable
> on its own, the same reasoning that put 24a and 25b ahead of their screens. **30 goes before 27**
> because the tile tests it writes are the regression net for the migration 27 performs — writing
> them afterwards protects nothing. **31 is last** because it documents what the others did.

32. **NEW 2026-08-25 — Sort with a locale collator, and sort favourites once.**
    Promoted from the Wave 2 carry-forward, which recommended it and deferred it three times
    ("Wave 5, or a bug fix ahead of it"). Wave 5 is the last wave, so deferring again means it leaves
    the plan with no owner. ⛑ DECIDED — it lands here.

    **32a · The bug.** All the text sorts compare raw `String`s, i.e. UTF-16 code units, so every
    uppercase initial precedes every lowercase one: `"deadmau5"` sorts after `"ZZ Top"`. Accented
    initials sort past `z` under all of them. Since task 16g, the letter headers render this
    honestly, which means **a letter can head two runs** — a second **D** near the bottom of the
    list. It reads as a bug in the headers and is a bug in the comparators.

    **32b · It is eleven comparators, not three.** The carry-forward counted `LibraryViewModel`'s
    song sorts only. Verified 2026-08-25:

    | File | Text comparators |
    |---|---|
    | `LibraryViewModel` | `:122` title (**has** `.lowercase()`), `:123` artist, `:124` album, `:148` album name, `:149` album artist, `:171` artist name |
    | `MetadataViewModel` | `:55` title (**has** `.lowercase()`), `:56` artist, `:57` album |
    | `FavoriteTabScreen` | `:61` artist, `:63` title (**no** `.lowercase()`) |

    The numeric sorts (`duration`, `dateAdded`, `playCount`, `songCount`) are unaffected and must be
    left alone.

    **32c · Favourites are sorted twice, and the two rules disagree.** `MetadataViewModel` sorts
    `favorites` (`:55-60`); `FavoriteTabScreen` then sorts what it receives (`:61-63`). The screen
    runs last and wins, so `MetadataViewModel`'s sort is dead work for this screen — and because the
    screen's title branch lacks the `.lowercase()` the ViewModel's has, the Faves tab orders titles
    differently from the Songs tab. **Delete the screen's re-sort** and let `MetadataViewModel` own
    it, so favourites are sorted once by the same rule as everything else. Check whether anything
    else consumes `MetadataUiState.favorites` before assuming the ViewModel's sort is only for this
    screen.

    **32d · Extract the comparator; do not inline `Collator` eleven times.** A new
    `util/SortComparators.kt` holding a shared, locale-aware `Comparator<String>` built on
    `java.text.Collator.getInstance()`. `Collator` instances are **not thread-safe** — do not hoist a
    single mutable instance into a shared `val` that concurrent flows touch; either construct per
    call site or wrap it so each use gets its own. Set the strength explicitly rather than relying on
    the default, and say in a comment which one and why: `SECONDARY` treats case as insignificant
    while keeping accents distinct, which is the behaviour this task wants.

    **32e · This is the shape the plan has learned to prefer.** A pure comparator in `util/` is
    unit-testable without a device, exactly as `letterRuns` and `matchesFilter` are — and those are
    the only two pieces of Waves 2–3 that had real coverage before a device existed. **Unit tests
    are part of this commit, not task 30's:** case-insensitivity (`deadmau5` before `ZZ Top`),
    accents (`É` sorting with `E`, not past `z`), a stable result for equal keys, and the empty
    string. This is the one Wave 5 task that raises the unit count.

    **32f · It changes visible list order on every library screen.** Its own commit, and it needs a
    look on the device — sort Songs by Artist and confirm a lowercase-initial artist now falls in its
    letter's run rather than in a second one at the bottom.

27. **Migrate remaining `.dp` literals** in touched files to `Spacing` / `IconSize`.

    **EXPANDED 2026-08-25 — as written this task is not executable, and its scope is four times what
    it should be.**

    **27a · Scope: the 24 in-scope files, not the 52 touched ones.** ⛑ DECIDED. "Touched files"
    resolves to every file the restyle edited since `be06af7` — 52 files holding **201** literals —
    and that set includes `PlayerControls.kt` (27 literals), `NowPlayingWidgetPreview.kt` (24),
    `ArtistDetailScreen.kt` (14) and `AlbumDetailScreen.kt` (10). All four are **excluded by §Scope**
    and were touched incidentally, by a token import or a shared-component signature. Migrating 75
    literals across the player and the widget is scope creep wearing consolidation's clothes.
    **In scope: `ui/home/tabs/*`, `ui/navigation/*`, and the library components in `ui/components/`
    that Waves 2–4 restyled — 24 files, 77 literals.**
    **`ui/theme/Dimens.kt`'s own 11 literals are the token definitions.** They are not call sites. Do
    not migrate them, and do not let a mechanical pass try.

    **27b · Migrate by role, never by value — the two scales collide.** ⛑ DECIDED.
    `Spacing` is 4/8/12/16/24/32 and `IconSize` is 20/24/32/40. **They overlap at 24 and 32**, so
    `24.dp` is `Spacing.xl` when it is a gap and `IconSize.md` when it is an icon, and no
    search-and-replace can tell which. This is the plan's own documented defect — "claims derived by
    grepping a value rather than a role", which has now bitten in Wave 0's task 3, Wave 3's task 20b
    and Wave 4's task 25e. **Read what each literal styles before replacing it.** A `24.dp` migrated
    to the wrong token is invisible in review, compiles, and passes all 102 tests.

    **27c · What has no token — and the second convention this task never mentions.**
    Of the 77 in-scope literals, **32 have no token and must not be forced into one**:

    | Literal | Count | Treatment |
    |---|---|---|
    | `0.dp` | 8 | **Leave.** There is no `Spacing.none` and adding one is worse than the literal |
    | `48.dp` | 6 | **Leave.** This is the accessibility touch-target minimum, not spacing — putting it in a *spacing* scale is a category error, and task 20b's chevron finding was exactly this confusion. ⛑ DECIDED: no `TouchTarget` token either; leave the literal and comment it where it is not obvious |
    | `1.dp`, `2.dp`, `1.5.dp` | 3 | **Leave.** Border and divider widths |
    | `64`, `56`, `152`, `96`, `80`, `54`, `36`, `18` | 15 | **Name them** — see below |

    **The convention already exists and Waves 2–4 used it throughout**: a named private `val` per
    component — `SongItemHeight = 64.dp` (`SongItem.kt:47`), `PlaylistItemHeight = 64.dp`
    (`PlaylistItem.kt:52`), `MiniPlayerHeight`, `MiniPlayerPeek`, `RatingStarSize`,
    `ProgressUnderlineHeight`, `HairlineWidth`. Component *geometry* — a row height, an artwork size,
    an artist portrait diameter — is not spacing and does not belong in a shared scale; it belongs to
    the component, named, at the top of its file. Task 27 says only "to `Spacing` / `IconSize`",
    which is half the answer and the half that does not fit the 15 hardest cases.

    That leaves roughly **45 of 77** genuinely migrating to a token. Expect that number, not 201, and
    do not treat a low count as the task failing.

    **27d · Retarget `displaySmall` — the condition is finally met.** ⛑ DECIDED.
    Wave 0 task 2 kept `displaySmall`'s definition alone because it had four consumers; task 16d took
    it to three, and tasks 24l and 25g removed the last two. **Verified 2026-08-25: exactly one
    consumer remains, `TopBarComponents.kt:101`**, and it immediately overrides the role with
    `.copy(fontWeight = FontWeight.W200)`. Fold the weight into the role in `Type.kt` and drop the
    call-site override, so the type scale stops defining a role that its only caller corrects.
    **No visual change is intended** — which is exactly why it needs an eye on the pivot afterwards,
    since "no change intended" is how a type regression ships.

    **27e · Put the mini player on the spine.** ⛑ DECIDED. Task 24a fixed the spine everywhere
    except here and said so, deliberately: the mini player is Wave 1's, marked complete, and its
    contrast repair was the plan's headline, so Wave 4 declined to reopen it on its own initiative
    and filed the call here. It is now **the only element in the app still off the shared margin** —
    8dp at `MiniPlayer.kt:112` while the pivot, rows, strip and tiles all sit at 16dp. Move it to
    `Spacing.lg`. This is what makes §Visual specification's one-spine claim literally true for the
    first time.
    **Look at it on the device.** The mini player is the most-seen chrome in the app and this shifts
    its artwork and both text lines by 8dp.

28. **Re-evaluate the `FrostedActionBar` extraction.** With borders and glass gone from the library,
    the five action bars may already have collapsed into `LibraryStrip` plus the detail-screen bars.
    Decide here rather than assuming the extraction is still worth it.

    **⛑ DECIDED 2026-08-25 — DECLINED. This task produces a written verdict and a handoff, not code**
    (beyond 28c). The task asked for a decision; this is the decision.

    **28a · What actually became of the audit's five bars.** `docs/ui-audit.md:190-207` listed five
    near-identical implementations. Verified 2026-08-25:

    | Bar | Scope | State |
    |---|---|---|
    | `SortFilterBar.kt` | library | **Deleted** — task 25a |
    | `PlaylistsActionBar.kt` | library (Playlists tab) | **Kept, de-glassed and squared** — task 21f. The only in-scope survivor |
    | `AlbumActionBar.kt` | Album detail — **excluded** | Untouched. Glass + border, 98 lines |
    | `PlaylistActionBar.kt` | Playlist detail — **excluded** | Untouched. Glass + border, 99 lines |
    | `ArtistSubTabHeader.kt` | Artist detail — **excluded** | Untouched. Glass + border, 120 lines |

    So the task's premise is half right. The library side *did* collapse into `LibraryStrip`. What it
    did not anticipate is that **100% of the remaining duplication is on screens §Scope excludes** —
    including the `AlbumActionBar`/`PlaylistActionBar` pair the audit called "90% duplicated".

    **28b · Why the extraction is declined rather than deferred.** Two reasons, and the second is the
    real one:
    1. **It is entirely out of scope.** Every remaining caller is on an excluded detail screen.
       Extracting now means pulling three excluded screens into a plan that is ending.
    2. **The surface they share is glass and a gradient border** — the two effects Waves 0–4 exist to
       remove. A component named `FrostedActionBar`, built around `frostedGlassRendered` and
       `gradientBorderStroke`, would take the design direction this plan replaced and make it a
       shared, reusable, harder-to-remove abstraction. The audit's proposal is from before Direction
       E was chosen; it optimises for the duplication without noticing the duplicated thing is on its
       way out. **Extracting a component is a bet that its shape is stable, and this shape is not.**

    The right sequence is the reverse of the audit's: **decide the detail screens' visual direction
    first, then extract whatever they turn out to share.** Doing it in that order also means the
    extraction is against three de-glassed bars, which is a much smaller and more obvious component
    than one that has to carry a glass flag.

    **28c · What task 28 does still do: the `SortOrder` labels.** ⛑ DECIDED, filed here by 14g.
    The labels are hardcoded English in the ViewModel (`LibraryViewModel:36-41`) and read as nouns,
    not sorts: `BY_TITLE` is `"Songs"` and `BY_ALBUM` is `"Albums"`, so `LibraryStrip`'s active-sort
    chip can read **"SORT: SONGS"**, which is close to meaningless. 14g used them as-is rather than
    doing a drive-by rewording mid-wave, and filed it here. Reword `BY_TITLE → "Title"` and
    `BY_ALBUM → "Album"`; `"Artist"`, `"Duration"`, `"Date"` and `"Plays"` already read correctly.
    **Six visible labels change**, on every sort control in the app, so look at it.
    *While the file is open:* these are hardcoded strings on a user-visible enum, which CLAUDE.md
    forbids. Moving them to resources is a larger change than a rewording — the enum would need
    string ids rather than `String`s, and `stringResource` is `@Composable`. **Note it; do not do it
    here.** Hand it to the same follow-up as 28b.

    **28d · What this task hands off.** Record for whoever takes the detail screens: three action
    bars totalling ~317 lines, ~90% duplicated between two of them, all still on glass and gradient
    borders, plus `FrostedGlassPill`'s seven remaining callers on the same screens. That is a
    coherent piece of work and it is the natural successor to this plan.

29. **Audit the ~~12~~ 9 `noRippleClickable` sites** — ~~count verified exact 2026-08-23~~
    (~~`ArtistItem` ×3, `AlbumItem` ×3, `SongItem` ×2, `TopBarComponents`, `SongOverflowMenu`,
    `CollapsibleSection`, `ArtistSubTabHeader`~~); keep it only where a custom pressed state is
    drawn, and add press states where it is removed.

    **EXPANDED 2026-08-25.**

    **29a · The count was exact when written and Wave 4 invalidated it.** Re-verified 2026-08-25 —
    **9 call sites**, and not one line of the old breakdown is still right:

    | File | Sites | Line |
    |---|---|---|
    | `SongItem.kt` | 2 | `:115` row, `:170` delete |
    | `AlbumItem.kt` | **1** (was 3) | `:92` tile |
    | `ArtistItem.kt` | **1** (was 3) | `:109` tile |
    | `OverlayIconButton.kt` | **1 — new** | `:42` |
    | `CollapsibleSection.kt` | 1 | `:60` |
    | `SongOverflowMenu.kt` | 1 | `:37` |
    | `TopBarComponents.kt` | 1 | `:95` |
    | `ArtistSubTabHeader.kt` | 1 | `:91` |

    **`OverlayIconButton` is why**, and it changes the shape of the audit: Wave 4 replaced both grid
    tiles' overlay play and menu controls with the shared `OverlayIconButton` (task 24h), so four
    former call sites became one. **Deciding the press state there decides it for every overlay
    button on both grids at once** — do that one first, and the rest are genuinely independent.

    **29b · The rule, restated so it is applied by role.** Keep `noRippleClickable` **only** where the
    component draws its own pressed state. Where it does not, either restore the ripple or add a
    visible press state. Two the audit should expect to argue about:
    - `TopBarComponents:95` — the pivot label. It codes selection by colour and opacity, not by
      press; a ripple on a `displaySmall` label at the screen edge is likely wrong. Probably keeps it.
    - `CollapsibleSection:60` — the whole header row is the target (task 20b), so a ripple would
      cover the full width including the count and both buttons. Consider a background tint instead.

    **29c · Two sweeps are filed against this task and neither is in its title.**
    1. **Dead `@OptIn` annotations.** *Corrected 2026-08-25 after implementation: this is **nine**
       in-scope instances, not the one named below, and the biggest is
       `ExperimentalSharedTransitionApi`, which has graduated to stable in Compose BOM 2026.01.01.
       See the progress block.* Task 15 found `NavGraph` carrying an
       `@OptIn(ExperimentalMaterial3Api::class)` for a deleted search bar. **ktlint cannot see it** —
       the import *is* referenced, by an annotation that no longer means anything, which is the same
       invisible-to-lint shape as 20g's unused `AnimatedVisibility`. Sweep every `@OptIn` in the
       touched files and confirm each still covers something.
    2. **Wave 0 "keep it" decisions that later waves invalidated.** Wave 3's review found task 3 kept
       `PlaylistItem`'s weight override so playlist names would stay *lighter* than song titles — and
       task 13 then made song titles lighter still, inverting the relationship silently, with neither
       task wrong when written (21c). **That is a class, not an incident.** Re-read Wave 0's tasks 2
       and 3 and ask of each "keep it" whether the value it was reasoned against still holds.
    **Deliberately NOT in this task**, and both were reconsidered on 2026-08-25:
    `SongItemVariant.Checkable` (13j) and `FrostedGlassPill`'s preview `brandAccent` references stay
    as they are. 13j's reasoning holds — removing `Checkable` is a public-API change to a sealed
    interface for no visual gain — and the preview's four `brandAccent` uses ship to nobody.

30. ~~**Tests** — see Verification.~~ **Tests — the two grid tiles have none, and the suite cannot
    see a glyph.**

    **EXPANDED 2026-08-25. "See Verification" was not a specification** — that section is largely a
    *record* of tests already written across Waves 0–4, not a statement of what Wave 5 owes.

    **30a · Write `AlbumGridItemTest` and `ArtistItemTest`.** ⛑ DECIDED.
    **Wave 4 added zero UI tests.** `SongItemTest` (9) and `LibraryStripTest` (6) cover Wave 2's two
    components; `AlbumGridItem` and `ArtistItem` — restyled top to bottom in Wave 4 — have **no
    coverage of any kind**, and the inverted play/pause icon fixed in `5372bbe` survived in exactly
    that gap. Write them in `SongItemTest`'s shape, instrumented, covering: the three/four playback
    states render the right name colour and the badge only while Playing; the count subtitle uses its
    plurals resource and reads correctly at 1; the overlay controls carry their content descriptions;
    the tile click and the menu actions fire.
    **Be honest about the ceiling** — see 30b. These tests can assert text, semantics and structure.
    They cannot assert which glyph was drawn.

    **30b · The screenshot harness is PROPOSED, not built.** ⛑ DECIDED — write the case up, hand it
    on, and let this plan end dependency-free.
    **The gap is real and this session demonstrated it twice.** `OverlayIconButton:55` renders its
    `Icon` with `contentDescription = null` and puts the description on the outer `Box`, so the icon
    *vector* never reaches the semantics tree. All 20 semantic assertions in `androidTest` go through
    `onNodeWithContentDescription`, which passed identically on the inverted and the corrected icon.
    There is **no `captureToImage` or screenshot test anywhere in the repo** (verified 2026-08-25).
    **So 102 green instrumented tests say nothing about which glyph is drawn, in a plan whose entire
    subject is which glyph is drawn** — nor about colour, spacing or shape.
    **Why it is not built here:** establishing golden-image testing is a testing-infrastructure
    project, not consolidation of a restyle, and it costs a version-catalog change — §Dependencies
    calls "no version-catalog change" a large part of why Direction E was chosen over the
    alternatives, and it would be an odd thing for the final task to spend.
    **What to record for the follow-up**, so it does not start from zero: Roborazzi **1.70.0 and
    1.71.0** and Robolectric are already in the Gradle cache on this machine, so the work is feasible
    offline. *That is where the verification stops* — the artifacts being cached is **not** evidence
    they resolve against AGP 9.0.1 and Kotlin 2.2.10, and nobody has tried. Say so in the proposal.

    **30c · The collator's unit tests belong to task 32, not here.** See 32e. They are the only unit
    tests Wave 5 adds, and they go in that commit so the fix and its proof land together.

31. **Design doc** at `docs/features/library-restyle/library-restyle-design.md`.

    **EXPANDED 2026-08-25 — and it goes last, after every other task.**
    "Design doc" with no outline gets written from memory, and this plan's whole history is a record
    of memory being wrong. Write it from the plan and the commits. Per CLAUDE.md it takes
    `type: design`, `status: complete` frontmatter.

    **What it must contain, at minimum:**
    - **What shipped, per screen**, against what §Visual specification asked for — including the
      places they differ and why.
    - **The decisions and their reasoning**, which is the part that does not survive in code: the
      five ⚑ points of Wave 2, four of Wave 3, six of Wave 4, five of Wave 5. A reader wondering why
      the row is 64dp, why the accent is on the title alone, or why artists kept a circle while
      albums went square should find the answer here rather than in a 2,400-line plan.
    - **Task 28's verdict**, in full. A declined extraction with its reasoning is more useful to the
      next person than a done one, because the question will be asked again.
    - **The known limitations**, stated plainly: no light theme (§Scope), no visual regression
      coverage (30b), the ⛑ 1056dp caveat on every proportional claim, and the two checks task 23
      never completed.
    - **What this plan hands to Phase 8 and to a detail-screen pass** (28d).

    **Then update `CLAUDE.md`'s Current Status**, which still reads "Waves 0 and 1 complete, Wave 2
    in progress" and has been wrong since 2026-08-24.

### Wave 6 — What the empty library looks like — **COMPLETE**

> **Tasks 39 and 40 landed 2026-08-26** — `5ebc04a` and `abc8dd3`. Unit **255 / 0** unchanged;
> instrumented **129 → 130 / 0**, the one case 40d added.
>
> **The spine claim is now true for every tab.** Task 39's fix was verified by measurement rather
> than by eye, which was the whole point of the task: all six tabs pin at **51px ÷ 3.2 = 16.0dp**,
> by tap and again by pager swipe. Before the fix five of the six sat at 32.0dp. The false comment
> was deleted rather than softened, and `spinePx` went with it.
>
> **A third spec error, mine, caught at the compiler.** Task 39a gave the fix literally as
> `targetScroll = bounds.x.roundToInt()`. **That does not compile:** `TabBounds.x` (`Screens.kt:45`)
> is already `Int`, and `roundToInt()` exists only on `Float`/`Double`. The correct line is
> `targetScroll = bounds.x`, which is what the derivation actually calls for — the spurious
> `roundToInt` was carried over from the code being replaced without checking the type. Harmless
> because the compiler catches it; recorded because it is the third Wave 6 claim written from
> reading rather than from verifying, after 34's strip height and 36's `positionInParent()`.
>
> **Task 40's reasoning for `ArtistDetailScreen` is better than the spec's and supersedes it.**
> 40b guessed "an artist detail screen's song list spans albums too". On the device that turned out
> not to be the reason it should keep the fallback: the Songs sub-tab is grouped by album, so the
> same album text does repeat for runs of 5–8 tracks, which looks like Album detail's defect. It
> stays on because **the field it would fall back to is `artist`, which on that screen is the page's
> own header and identical on all 28 rows** — suppressing would make every row read the same string,
> while the album at least varies as you scroll. **Do not "fix" this in a later sweep on the
> symmetry argument.** `PlaylistDetailScreen` keeps it for the reason the spec did guess: rows there
> genuinely span albums, and the album is the only thing distinguishing them.
>
> **Device left dirty, deliberately and otherwise:** the populated state from task 38 remains (one
> song rated 4★, some play counts), plus a **`Wave6Test` playlist of 4 songs** created to exercise
> Playlist detail, and the **Albums tab filter left set to "Casseurs"**. Clear the filter before
> judging any screen on the next run. Device guards were restored.

> **Progress — 2026-08-26.** Five commits, in the specified order, implemented from the spec below by
> a delegated agent: **33** (`c9c93cd`), **34** (`3201fd2`), **35** (`57122b3`), **36** (`e7a9d33`),
> **37** (`0486ecc`). Unit **255 / 0**, unchanged. Instrumented **127 → 129 / 0** — exactly the two
> cases 33e added, nothing else moved. Task 38 ran on the phone.
>
> **All three implementation traps the review named were handled** — the subtitle is one `Text`
> carrying the single weight (33b), `BasicTextField` draws placeholder and count by hand with the
> test tag preserved (34a/b/d), and the pivot's item padding moved to `Arrangement.spacedBy` (36b).
> The two deliberately-declined items were left alone: 13e still blanks a zero play count, and
> Decision 2's compact `★4` stands.
>
> **What task 38 confirmed:**
> - **The row subtitle carries the album** on a fresh library — the finding the wave exists for.
> - **All three spine defects are fixed.** Pivot label, filter placeholder and status dot each
>   measure **16.0dp**, joining the row artwork, tiles and mini player that already did.
> - **The populated row is right.** `Casseurs Flowters · ★4` with a play count above the duration,
>   and a playing row showing all four channels at once. **This is the first time anyone on this
>   project has seen the state the design was drawn against** — screenshot
>   `shots6/16_songs_tab_populated.png`.
> - **The mini player's play button is square**, with its progress underline intact.
>
> **Two of this wave's own spec claims were wrong, and both are the same mistake: a contributor was
> measured and assumed to be the only one.** Recorded here rather than quietly corrected, because
> the class matters more than the instances.
>
> 1. **34's "64dp → ~32dp" was wrong; the strip is 56dp.** `BasicTextField` did shrink the *field*,
>    but the Row's height is `max(field, IconButton)` and the **shuffle `IconButton` beside it is an
>    unmodified 48dp** (`LibraryStrip:138`), which the spec never looked at. Chrome landed at
>    **246dp**, not the ~223dp predicted — still a real 25dp improvement on the 271dp measured
>    2026-08-26, but the estimate was over-promised.
>    **⛑ DECIDED 2026-08-26 — accept 56dp.** The 48dp is the accessibility touch-target minimum that
>    tasks 20b, 25e and 27c all defended; trading it for ~16dp of chrome is the wrong way round.
>    Relocating shuffle out of the strip would reclaim the height but moves a control 14b
>    deliberately kept when Play All was dropped. **§Context's chrome finding is amended to 246dp.**
> 2. **36's verification claim was wrong, and it was wrong because it restated code rather than
>    testing it.** `TopBarComponents:89-91` comments that `positionInParent()` "already includes the
>    Row's own start padding (the spine)". **It does not.** Measured on the device: every tab except
>    the first pins at **32.0dp, exactly double the spine**, because
>    `targetScroll = bounds.x - spinePx` subtracts a spine-width that `bounds.x` never contained. The
>    first tab appears correct only because its target goes negative and clamps to 0.
>    The arithmetic predicts 32dp, the device measured 32dp, and it is visible in
>    `shots6/16_songs_tab_populated.png` — the filter text sits at 16dp while the active tab sits at
>    32dp. **Pre-existing since Wave 1 task 9**; task 36 propagated the comment instead of checking
>    it, which is this plan's most-documented defect class committed by its own review. Fixed in
>    **task 39**.
>
> **33f resolved: the album fallback is wrong on detail screens.** On an 11-track album every row
> read the identical, identically-truncated `Casseurs Flowters · Orelsan Et Gringe Sont Les Casseurs
> Fl…`, under a header already naming both. Not a filter artifact — inherent to the screen.
> **⛑ DECIDED 2026-08-26 — suppress it there.** Task **40**.
>
> **Not verified:** greyscale and light theme (out of §Scope, no attempt made); pinning on the Faves
> and Playlists tabs specifically, though the cause is tab-independent so it certainly reproduces.
> **The device was left with a song rated 4★, a few nonzero play counts and the filter set to
> "Casseurs"** — deliberate, to produce the populated state, and worth knowing before the next run.

> **Written and design-reviewed 2026-08-26 — and unlike every wave before it, from a screenshot
> rather than from a description.** Waves 0–5 were specified against the code and reviewed against
> the code. This one starts from the app running on a phone, which is why it finds a different class
> of problem: not an instruction that cannot be implemented, but **a design that was specified for a
> library in use and never asked what it looks like on the first run.**
>
> **The evidence.** Samsung Galaxy S22 Ultra (SM-S908B), Android 16, density override 512 →
> **450dp × 965dp viewport** — a phone, and the first time in this plan anything has been measured
> at phone width. Library: ~1,300 songs, freshly scanned. Screenshot `10_songs_tab.png`.
>
> **Finding 1 — Direction E's defining feature renders as nothing.**
>
> | | |
> |---|---|
> | E as drawn (see the *Merge or Commit* artifact) | `Know About Me` / `NMIXX · ★★★★☆` / `247` `3:12` |
> | On the device | `01h47 - Change De Pote` / `Casseurs Flowters` / `3:10` |
>
> No rating, no play count — **not on one row, on every row in the library.** Both are working
> exactly as specified: Decision 2 says rating `0` omits the segment entirely, 13e says `playCount`
> `0` renders an empty string so an unplayed library shows "a clean column of durations rather than
> a column of zeros". Both rules are right about a row and wrong about a library, because a freshly
> scanned library has `playCount = 0` and `rating = 0` on **every** song.
> So the metadata layer — Direction C's whole contribution, "the differentiator, finally visible" —
> is invisible until the user has played and rated enough to populate it.
> **And task 13d removed the album from the subtitle**, on the reasoning that it is "reachable from
> the overflow menu's `GoToAlbum`". The net effect is that a fresh library's row now carries **less
> than the old design did**: the pre-restyle row read `Fe3O4: FORWARD • NMIXX`, and today's reads
> `Casseurs Flowters`. Resolved in task 33.
>
> **Finding 2 — the chrome went the wrong way.** The *Merge or Commit* artifact's stated claim for E
> was "**100dp of chrome before content, down from ~180**", and §Context opens by complaining about
> "~180dp of a ~640dp viewport". Measured on the device: the first song's artwork begins at
> **271dp**, of which ~36dp is the system status bar.
>
> | Element | Height | Driven by |
> |---|---|---|
> | Sync status line | **64dp** | a 48dp `IconButton` + `Spacing.sm` padding (`LibraryStatusLine:62,87`) |
> | Pivot header | **60dp** | `displaySmall` at 36sp + `Spacing.sm` vertical — a real design choice |
> | Filter strip | **64dp** | **M3 `TextField`'s 56dp minimum height** + `Spacing.xs` (`LibraryStrip:87,90`) |
> | *App chrome* | ***188dp*** | |
> | Letter header | 48dp | arguably content, not chrome |
>
> **Two of the three are Material framework minimums nobody chose**, and together they are 128dp of
> the 188. Neither the plan nor the mockup ever asked for a 56dp text field or a 48dp-tall status
> row. Resolved in tasks 34 and 35, which take chrome to ~140dp without touching a single design
> decision.
>
> **Finding 3 — the 16dp spine is broken in three places, and one of them is arithmetic.**
> Measured at 3.2px/dp: row artwork, grid tiles and the mini player (artwork *and* text) all land on
> **16.0dp exactly** — tasks 24a and 27e are confirmed. But:
>
> | Element | Measured | Cause |
> |---|---|---|
> | Pivot label | **26dp** | `Row` is correctly at `Spacing.lg`, but each tab `Text` adds `padding(horizontal = Spacing.sm)` (`TopBarComponents:95`) |
> | Filter search icon | **32dp** | the icon is in `TextField`'s `leadingIcon` slot, which carries Material's own ~16dp on top of the Row's 16dp |
> | Sync status line | **~8dp** | `Row(Modifier.padding(Spacing.sm))` (`LibraryStatusLine:62`) — 8dp, never 16 |
>
> **The pivot's is worse than a padding error.** The scroll-pinning at `:114-121` computes
> `targetScroll = bounds.x - spinePx` with `spinePx = Spacing.lg`, and `bounds.x` is the *Text's*
> `positionInParent()`, which includes both the Row's 16dp and the item's 8dp. So the maths is 8dp
> out on every pinning pass, not just on the first tab. Fixing the padding fixes the pinning for
> free — see 36a.
>
> **Four ⚑ points were raised and all four decided 2026-08-26.** Do not re-open them:
> 1. **The subtitle is adaptive** — album when unrated, rating when rated (33).
> 2. **Cut the two Material minimums, keep the pivot at 36sp** (34, 35). The oversized single-size
>    pivot is Direction A's contribution and E's most identifiable element, and shrinking it would
>    undo task 27d four commits after it landed.
> 3. **The search magnifier is dropped, not relocated** (34c) — E's mockup has none.
> 4. **The mini player's play button is squared** (37).
>
> **What this wave does NOT do, deliberately.** It does not revisit **13e** (`playCount 0` renders
> blank). Task 33 gives the row substance through the subtitle, which was the actual complaint; a
> column of `0`s is what 13e rejected and no new evidence contradicts it. It also does not touch
> **Decision 2's `★4` vs the mockup's `★★★★☆`** — ⚑ raised and **declined for now**: the adaptive
> subtitle means the rating segment is no longer competing with an empty row for attention, so the
> five-star question should be re-asked *after* task 33 is on a screen, not before.
>
> **Order: 33 → 34 → 35 → 36 → 37 → 38**, one file and one commit each. Task 33 first because it is
> the finding that prompted the wave and the only one a user would notice unprompted; the chrome and
> spine tasks are independent of it and of each other.

33. **The row subtitle carries the album when there is no rating.**
    ⛑ DECIDED 2026-08-26. `SongSubtitle` (`SongItem.kt`) renders `song.artist` alone whenever
    `rating == 0`, which on a fresh library is every row. Make the subtitle always carry two
    segments: **`artist · album` when unrated, `artist · ★4` once rated.**

    **33a · Why this shape and not "always show the album".** The album is the one field that always
    exists and is never empty, so it fills the slot the rating will occupy later — a fresh library
    reads like the old app did, a used library reads like the mockup. Showing *both* album and rating
    would put three variable segments on a 191dp text column (13b's budget), and 13b's worst case is
    already close.

    **33b · The width trap — do not add the album as a third weighted child.**
    13d built the subtitle as a `Row` specifically so the **fixed-width trailing segments** (the star
    and digit, and `· now playing`) survive while only the artist flexes. Adding the album as a second
    weighted child breaks that: two children with `weight(1f, fill = false)` each cap at half the
    remaining space, so a short artist wastes its half instead of giving it to the album.
    **Build the leading segment as one `Text`** — `artist` or `artist · album` — carrying the single
    `weight(1f, fill = false)`, and leave the trailing segments exactly as 13d has them. One flexible
    unit, ellipsised from the right, with the fixed segments protected. That also keeps the
    now-playing case correct, since an unrated song *can* be the current track:
    `artist · album · now playing`.

    **33c · Use a two-argument string resource, not Kotlin concatenation.** `"%1$s · %2$s"` as e.g.
    `song_subtitle_artist_album`, so the order is translatable. `R.string.song_separator` already
    exists for the trailing joins and stays as it is. This is 21h's lesson: a format built in Kotlin
    is not reorderable, and this one joins two pieces of user data.

    **33d · The right-hand numerals column stays as it is.** `playCount == 0` still renders an empty
    first line (13e). That was a considered decision and the complaint it appeared to support was
    really about the subtitle; a column of zeros is worse. **Do not change 13e** — but note that with
    33 landed, the row's blank numeral line is the only remaining trace of the empty-library problem,
    which is the right size for it.

    **33e · `SongItemTest` covers this and must gain a case.** The suite has 9 tests including
    "rating `0` renders no star segment". Add: **an unrated song renders the album**, and **a rated
    song renders the rating and not the album**. This is the wave's only unit-testable-ish surface and
    it is instrumented, so it runs.

    **33f · Seven call sites inherit this**, per §Approach — Songs, Faves, History, Album detail,
    Artist detail, Playlist detail, Queue sheet. **Album detail is the one to look at**: every row
    there has the same album, so the subtitle becomes `artist · <the album you are already in>`,
    repeated down the screen. ⚑ **If that reads badly on the device, the fix is a parameter on
    `SongItem` suppressing the album for that screen — not abandoning 33.** Decide it with the
    screen in front of you, not now.

34. **Filter strip: `BasicTextField`, and drop the magnifier.**
    ⛑ DECIDED 2026-08-26. The strip is **64dp** for one line of type because M3 `TextField` has a
    56dp minimum height. `BasicTextField` with a custom decoration box takes it to **~32dp** — the
    single largest chrome saving available, and it changes no design decision, because 56dp was never
    a decision.

    **34a · The `n of N` count has to move.** It currently lives in the `TextField`'s `trailingIcon`
    slot (`LibraryStrip:102-115`), which does not exist on `BasicTextField`. Re-place it inside the
    decoration box, still only when `query.isNotEmpty()`, still `MonoTabularNumerals` /
    `onSurfaceVariant` per 14e.

    **34b · The placeholder has to be drawn by hand.** `BasicTextField` does not render one. The
    decoration box shows `R.string.library_strip_filter_placeholder` when `query.isEmpty()`.

    **34c · The magnifier is deleted, not moved.** ⛑ DECIDED. E's mockup has no search icon — its
    strip reads `filter 1,284…` — and the placeholder already says "Filter", so the icon restates the
    field's own label. Deleting it also **dissolves the 32dp spine defect** rather than repairing it,
    which is the same move task 25a made with the alphabet rail. The placeholder text then starts on
    the 16dp spine.

    **34d · `LibraryStripTest`'s 6 tests must keep passing** and two of them couple to this layout:
    `onNodeWithTag(LIBRARY_STRIP_FILTER_FIELD_TEST_TAG).performTextInput(...)` (`:53`) and
    `onNodeWithText("12 of 100")` (`:63,69`). **Keep the test tag on the `BasicTextField`** and keep
    the count a plain `Text`, and both survive. Check rather than assume — this is the only automated
    coverage the strip has.

    **34e · Keep the strip opaque and keep the `Column` arrangement.** 16f is unaffected by this
    change and must not be disturbed: the strip stays a sibling above the list, never an overlay.

35. **Status line: 64dp → 48dp, and onto the spine.**
    ⛑ DECIDED 2026-08-26. Two defects in one file, so one commit.
    - **Height.** `LibraryStatusLine:62` is `Row(Modifier.padding(Spacing.sm))` wrapping a 48dp
      `IconButton` (`:87`), so the row is 64dp to display ~14sp of text. Drop the *vertical* padding
      and let the row's height be the touch target's 48dp.
    - **Spine.** The same line sets 8dp horizontal, so the status dot sits at ~8dp while everything
      else sits at 16dp. Use `padding(horizontal = Spacing.lg, vertical = 0.dp)`.
    - **Do not shrink the `IconButton`.** Its 48dp is the accessibility touch-target minimum that
      tasks 20b and 25e both defended, and 27c deliberately left 48dp literals alone for this reason.
      The saving comes from the padding, not the target.

36. **Pivot: put the label on the spine, which also fixes the scroll maths.**

    **36a · The two are the same bug.** `TopBarComponents:64` sets the `Row` to
    `padding(start = Spacing.lg)` — correct — and then `:95` gives every tab `Text` a
    `padding(horizontal = Spacing.sm)`, so the first label's glyphs start at **24dp**. The same 8dp
    then corrupts the pinning at `:114-121`: `targetScroll = bounds.x - spinePx` uses
    `spinePx = Spacing.lg`, while `bounds.x` is the `Text`'s `positionInParent()` and therefore
    includes *both* paddings. Every pinning pass lands 8dp off, not only the first.

    **36b · Remove the item padding; put the gap in the arrangement.** Drop
    `padding(horizontal = Spacing.sm)` from the label and give the `Row` an
    `Arrangement.spacedBy(...)` for the inter-tab gap, so the gap between labels is stated once and
    the first label's position is the spine exactly. **Keep the vertical padding** — it is what gives
    the 36sp label its breathing room and it is not part of this defect.
    After this, `bounds.x` for the first tab equals the spine and `targetScroll` is 0, which is the
    behaviour the comment at `:109-113` describes and the code has never actually produced.

    **36c · The tap target shrinks to the glyphs.** Acceptable: the label is 36sp tall, so the
    vertical target is far above 48dp, and horizontally a whole word is a large target. Note it for
    Wave 5 task 29's rule rather than adding padding back.

37. **Square the mini player's play/pause button.** ⛑ DECIDED 2026-08-26. It carries an 8dp
    `RoundedCornerShape` background — the literal task 27 flagged as genuinely ambiguous and left
    alone. §Visual specification's first rule names the mini player explicitly in the square-by-default
    list and admits only the player-sheet drag radius and a 4dp option as survivors. It is the last
    rounded element in the library chrome, so it reads as an oversight rather than an accent.
    Use `AppShapes.none`.

38. **Build + ktlint + unit + instrumented + look.**
    Baselines: **unit 255 / 0**, **instrumented 127 / 0**. Task 33e raises the instrumented count.
    Run `connectedDebugAndroidTest` after each commit, not once at the end.

    **On the device — this wave is entirely visual and all of it is measurable:**
    1. **A fresh-library row shows `artist · album`.** The whole point of the wave.
    2. **Re-measure the spine at 3.2px/dp.** Pivot label, filter placeholder and status dot should
       now all read 16.0dp, joining the row artwork, tiles and mini player that already do.
    3. **Re-measure chrome to the first song.** Expect ~223dp total (~188 → ~140 app chrome, plus the
       36dp system bar and the 48dp letter header), down from the measured 271dp.
    4. **Swipe between tabs** and confirm the active label pins flush to the spine — 36a changes the
       scroll target, so this is the check that it changed it correctly.
    5. **Album detail**, per 33f: is a repeated album name in every subtitle acceptable or noise?
    6. **Rate a song 4 stars and play one**, then look at both rows. This is the first time in the
       plan anyone will have seen the populated state the whole design was drawn against — and it is
       the state in which to re-ask Decision 2's `★4` vs `★★★★☆`.

    **Two device notes, both learned the expensive way on 2026-08-26.** A paired Bose headset
    auto-issues AVRCP pause within ~0.5s of every play command — `svc bluetooth disable` first. And
    the screen-off timeout kills `connectedDebugAndroidTest` mid-suite with 56 spurious
    `No compose hierarchies found` failures — set `svc power stayon true` and raise
    `screen_off_timeout`, then restore both.

39. **Fix the pivot pinning arithmetic, and delete the comment that caused it.**
    ⛑ DECIDED 2026-08-26. `TopBarComponents:114-129` computes
    `targetScroll = (bounds.x - spinePx).roundToInt()` where `spinePx = Spacing.lg`. `bounds.x` is
    the label's `positionInParent()`, which is measured **inside** the Row's content box and
    therefore does **not** include the Row's `padding(start = Spacing.lg)`. Subtracting the spine is
    subtracting it twice.

    **39a · The fix is one line.** `targetScroll = bounds.x.roundToInt()`. Derivation, so nobody has
    to re-derive it: content begins at `paddingStart`; a tab's on-screen x is
    `paddingStart + bounds.x − scroll`; pinning it to the spine means
    `paddingStart + bounds.x − scroll = paddingStart`, so `scroll = bounds.x`. The first tab then
    targets 0 honestly rather than by clamping a negative.

    **39b · Delete the comment at `:89-91`, do not amend it.** It asserts the opposite of the truth
    and it is what task 36 trusted. A comment that has been wrong since Wave 1 and has now caused one
    defect should not survive in a softened form. Replace it with the derivation in 39a if anything.

    **39c · Verify by measurement, not by eye.** Tap and swipe to each of the six tabs and measure
    the active label's left edge; every one must read 16.0dp. Before the fix, five of six read
    32.0dp. `spinePx` and the `density` capture become unused — remove them if so, and let ktlint
    confirm.

40. **Suppress the album fallback on detail screens.**
    ⛑ DECIDED 2026-08-26, resolving 33f. Task 33's fallback is right where the empty-library problem
    lives — the library tabs — and wrong where the screen has already named the album.

    **40a · A parameter on `SongItem`, defaulting to on.** e.g. `showAlbumFallback: Boolean = true`,
    consumed only by 33's `leadingText` branch. Defaulting to `true` means the four library call
    sites need no edit and the change is legible as "detail screens opt out".

    **40b · Which callers pass `false`.** **`AlbumDetailScreen` certainly** — every row shares the
    screen's own album. **Check `PlaylistDetailScreen` and `ArtistDetailScreen` on the device before
    deciding**: a playlist spans albums, so the fallback is probably useful there, and an artist
    detail screen's song list spans albums too. Do not switch them off on symmetry; look first.
    The Queue sheet spans everything — leave it on.

    **40c · What the suppressed row shows.** Just `artist`, as before Wave 6 — which is correct here,
    because the album is on the screen and the artist is the only varying field. Do **not** substitute
    the track number: that is a second fallback rule for one screen, and 33's whole point was that the
    subtitle should carry one predictable thing.

    **40d · `SongItemTest` gains a case** — with `showAlbumFallback = false` and `rating == 0`, the
    subtitle renders the artist alone. That pins the parameter rather than the caller.

---

## Dependencies

**None.** Every element is existing Compose and existing model fields — `Song.playCount`,
`Song.rating`, `SortOrder.BY_PLAY_COUNT`, `PlayerUiState.queue`, `SyncOrchestrator.syncStatus`. No
version-catalog change, which is a large part of why E was chosen over the alternatives.

**All of the above verified present 2026-08-23** — `Song.kt:24,25`; `LibraryViewModel.kt:41`
(`BY_PLAY_COUNT`); `PlayerUiState.kt:11,12` (`queue`, `currentQueueIndex`) and `:9,10`
(`currentPosition`, `duration`, needed by task 8's underline); `SyncOrchestrator.kt:51,52`.

**CORRECTED 2026-08-24 — "None" was true of libraries, not of application data.** No version-catalog
change is still accurate. But **task 11 as originally drafted named three things the app does not
have**:

| Element | Status | Resolution |
|---|---|---|
| Sync **source name** | No source/plugin/provider type exists anywhere. Nearest is `AuthState.SignedIn.displayName`, which is an account. | **Cut from task 11**; defer to Phase 8, which builds the plugin architecture. |
| `OFFLINE` state | No `ConnectivityManager`, no `NetworkCapabilities`, and `ACCESS_NETWORK_STATE` is not in `AndroidManifest.xml`. | **Cut from task 11**; needs a permission, an observer, DI and tests — a data-layer feature. `SyncStatus.Error` covers the visible case. |
| Relative `2m` timestamp | `formatSyncTime` (`SettingsScreenContent.kt:135`) is private and absolute (`"MMM d, h:mm a"`). | **Build it** — a new pure `formatRelativeTime` in `util/`. Small, testable, in scope. |

Task 11 also adds one new `ViewModel` (11d). All three verified 2026-08-24.

**CORRECTED AGAIN 2026-08-24 — “Waves 2–5 remain dependency-free” was also written before anyone
checked.** No version-catalog change is *still* accurate, and that remains the headline. But Wave 2's
design review found the same class of gap as task 11, one wave later:

| Element | Status | Resolution |
|---|---|---|
| Equaliser glyph (tasks 13, 24) | **Does not exist.** Zero matches for `GraphicEq` / `equali[sz]er` in `app/src`. `material-icons-extended` *is* already a dependency (`app/build.gradle.kts:86`), so the icon is available — the *component* is not. | **Build it** in task 13f as a private composable; task 24 reuses it. |
| Unfiltered total `N` (task 14) | **Not derivable.** `LibraryUiState.Loaded.songs` is already filtered (`LibraryViewModel:103-107`). | **Build it** — three `COUNT(*)` queries, task 14c. Second data-layer change; §Scope amended. |
| Shared letter-key helper (task 16) | Exists three times, all `private`, none callable across files. | **Extract it** — task 16a, a hard prerequisite. |

**Wave 4's review (2026-08-25) found the same shape a third time**, and in the opposite direction
from the two above — not a missing component, but two *existing* ones the plan had already built and
then forgot it had:

| Element | Status | Resolution |
|---|---|---|
| In-memory filter for Albums/Artists (19c) | **Not needed.** 19c told tasks 24/25 to reuse `Song.matchesFilter`. Both lists arrive **already filtered from SQL** via `searchAlbums`/`searchArtists`. 19c generalised from Faves, where the list genuinely arrives unfiltered. | **Do not build it.** See Wave 4's review block, finding 2. |
| Unfiltered `N` for Albums/Artists | **Already built.** 14c's `LibraryViewModel.totalCounts` carries `albumCount` and `artistCount`, and `HomeScreenContent` already collects it. | **Wire it** — no DAO, repository or ViewModel change. |
| `searchArtists` grouping | **Inconsistent with `getAllArtists`** — groups by `artist`, not `albumArtist`, so filtering changes what an artist *is* and `n` can exceed `N`. | **Fix the query** — task 25b, its own commit, with a `SongDaoTest` pinning the parity. |

**Wave 5 has since had it too** (2026-08-25). By then the plan had built everything it needed, so
this pass found no missing component — but it found the same shape once more, inside the tasks meant
to tidy up: task 27 cannot be executed as written, because `Spacing` and `IconSize` **collide at 24
and 32** and 32 of its 77 literals have no token at all. **Every wave has now been reviewed.**

---

## Verification

> **⛑ RESOLVED 2026-08-25 — a device was attached and everything ran.** Unit: **249 passing, 0
> failures.** Instrumented: **101 passing, 0 failures, 0 skipped — the first time they have ever
> executed.** `assembleDebug`, `assembleDebugAndroidTest` and `ktlintCheck` pass. The manual checks
> in tasks 18 and 23 were worked through on the device; results are recorded against each task.
> **Updated after Wave 5 (2026-08-25): unit 255, instrumented 127** — `SortComparatorsTest` (+6,
> task 32) and the two grid-tile classes (+25, task 30). **Task 29's commit `25e6988` has not had an
> instrumented run**, because the device disconnected during that task; see the Wave 5 progress
> block.
> **After Wave 4 (2026-08-25): unit 249, instrumented 102** — task 25b's `searchArtists`
> parity case is the added one, and it is the first test in this plan written to pin a *data*
> claim rather than a UI one. Wave 4 ran the instrumented suite after every screen-touching commit
> rather than once at the end, which is the shape later waves should keep now that a baseline
> exists to regress against.
>
> **Nothing failed.** Every instrumented test written blind across Waves 1–3 passed on first run,
> including the 9 in `SongItemTest` and the 6 in `LibraryStripTest` that were the wave's largest
> stated risk.
>
> **Device: Samsung SM-X930 (Galaxy Tab S11 Ultra), Android 16, 1848×2960 @ 280dpi.**
> **⚑ That is a 1056 × 1691 dp viewport — the plan is designed against "~640dp" (§Context).**
> Everything *logical* is verified by this run: pinning, grouping, indices, filtering, empty states,
> plurals, counts. Everything *proportional* is not. The findings §Context measures — 180dp of
> chrome in a 640dp viewport, tab labels sliced mid-word at both edges — cannot reproduce at 1056dp,
> where all six pivot labels fit with room to spare. **Re-check density-sensitive claims on a phone
> before treating them as closed.** A `wm size`/`wm density` override would do it without other
> hardware.
>
> **Light theme was not checked** — the device is in night mode and §Scope excludes light theme. Its
> "does not make it worse" rule remains unverified by observation.
>
> Task 16 narrows the coverage gap by pushing logic out of the composable: `letterRuns` is a pure
> function in `util/` and `LetterRunsTest` covers it, including the repeated-letter case that 16g
> was written for. **Prefer that shape for the rest of the plan** — a pure function is testable
> without a device at all, which is what made Waves 2 and 3 reviewable while no device existed.

Per-wave, before moving on:

- `./gradlew.bat ktlintFormat` then `ktlintCheck` passes
- `./gradlew.bat assembleDebug` succeeds
- `./gradlew.bat test` passes

Existing tests to check:

- ~~`app/src/androidTest/.../LibraryScreenTest.kt` — may assert on visible tab text; lowercasing the
  pivot labels (Decision 4) could break those assertions.~~
  **FALSE — checked 2026-08-24. Wave 1 cannot break it.** `LibraryScreenTest` drives
  `HomeScreenContent`, which does **not** contain `CustomTabRow` — the pivot is mounted by `NavGraph`
  (`:263`), which no instrumented test exercises. The suite's only text assertions are on song, album
  and error strings (`:66,110,154,197,235,236`); no test in `app/src/androidTest` asserts on any of
  the six tab labels. Lowercasing is safe.
- ~~`NowPlayingScreenContentTest` — Now Playing is out of scope, but `titleMedium`'s weight change in
  Wave 0 touches it. Verify.~~ **Done in Wave 0, and Wave 1 does not touch it** — it asserts on
  `"Bohemian Rhapsody"`, `"Queen"` and the absence of `"Now Playing"` (`:38,39,55`), none of which
  Wave 1 changes. Confirmed 2026-08-24.
- **Wave 1 breaks no existing test at all** — checked across all 8 instrumented classes and the unit
  suite. The two that come closest are `SyncOrchestratorTest` and `SettingsViewModelTest`, and both
  survive task 10 for the reasons in 10c. The flip side: **Wave 1 has almost no automated coverage.**
  Neither `MiniPlayer` nor `CustomTabRow` has a test of any kind, which is why tasks 8h and 12 exist.
- Anything asserting on `SortFilterBar` or the search bar, both of which are removed in Wave 2.

New tests:

- `LibraryStripTest` — **WRITTEN, UNRUN** (`fea5e08`, 6 tests) — filter text change emits to the
  ViewModel; the `n of N` count is correct and hidden when the filter is empty; the sort label
  reflects `SortOrder`; sort selection and shuffle fire their callbacks
- `SongItemTest` — **WRITTEN, UNRUN** (`914ca04`, 9 tests) — playing state renders accent title,
  glyph, and "now playing"; rating renders `★4`
  with the right content description; rating `0` renders no star segment.
  **Added 2026-08-24:** `playCount = 0` renders an empty first numeral line, not `0` (13e); a long
  artist ellipsises while the rating and "now playing" segments survive intact (13d — this is the
  finding the Row construction exists to prevent, so it needs the test)
- `SyncOrchestratorTest` — `syncStatus` starts at `Success(lastSyncTime)` when prefs hold a
  timestamp, and at `Idle` when they don't. **Belongs in Wave 1 with task 10, not here** — moved
  2026-08-24. Stub `prefs.getLong` *before* constructing the orchestrator; see 10c.
- **Wave 1, added 2026-08-24** — `MiniPlayerTest` (unit, on `internal` helpers per 8h):
  `progressFraction` returns `0f` at `duration = 0` and never `NaN`; clamps above 1; `upNextCount`
  returns `0` for `currentQueueIndex = -1` and for the last track; the second line omits the up-next
  segment at 0
- **Wave 1, added 2026-08-24** — `formatRelativeTimeTest` (11c): the `now / m / h / d / never` ladder
  and the boundary at each step
- **Wave 1, added 2026-08-24** — `LibraryStatusLineContentTest`: each of the six rows in 11b's state
  table renders its label, and the line is clickable
- `LetterKeyTest` — **DONE and passing** (`3481291`, 7 tests; unit, so it actually runs).
  The extracted helper from 16a, renamed from `toSidebarKey`: diacritics → base
  letter (à→A, é→E, ñ→N, ü→U), CJK / Arabic / digits / symbols → `#`, already-uppercase passes
  through. Three copies collapse into one, so this is the first time the behaviour is tested at all.
  **Task 16 added 2 more** for the `String` overload, including the empty string that the `Char`
  form's callers can still throw on.
- `SongFilterTest` — **DONE and passing** (task 19, 6 tests; unit). `Song.matchesFilter` matches on
  title, artist and album, on interior substrings, ignoring case; a blank query matches everything;
  and it does **not** match `albumArtist` or the year. The point of the last one is parity with
  `SongDao.searchSongs` — if the in-memory predicate drifts from the SQL, the same filter text
  quietly selects different rows on Faves than on Songs, which no test on either screen would catch.
- `LetterRunsTest` — **DONE and passing** (task 16, 6 tests; unit). Runs tile the list with no gap
  or overlap; a change of letter starts a new run; **a letter occurring twice yields two runs and is
  not merged** — the 16g case, and the one that would silently play the wrong song if it regressed;
  non-letter names bucket together; an empty list yields no runs.
- **Wave 2, added 2026-08-24** — letter headers are **absent** under `BY_DURATION`,
  `BY_DATE_ADDED` and `BY_PLAY_COUNT` (16b), and present under the three alphabetical sorts.
  **Still outstanding** — this one needs a composable test, so it is instrumented and unrun. The
  `keySelector == null` half of the rule is visible to a unit test through `letterRuns` returning
  an empty list, but the mapping from `SortOrder` to selector lives in the composable.
- **Wave 2, added 2026-08-24 — DONE and passing** (`fea5e08`, 2 tests).
  `LibraryViewModel.totalCounts` emits the unfiltered counts while
  `uiState` holds a filtered list, i.e. `n` and `N` diverge when a query is set (14c). This is the
  behaviour the whole DAO change exists for; assert it with `FakeSongRepository`.

Manual, on a real device with the real library:

- **Contrast**: mini player over a light cover, a dark cover, and no cover. This is the finding the
  plan exists to fix — verify by eye, not by unit test.
- **Pivot**: swipe all six tabs both directions; confirm no label is ever sliced on the left, and the
  active label always lands on the spine (16dp or 18dp per task 9a). Check `playlists` specifically —
  the widest label, the tightest peek, and the one the trailing spacer has to reach (task 9b).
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

- [[wave-4-prompt]] — the Wave 4 session handoff, **active**. Its first instruction is *do not
  implement*: Wave 4 has never been design-reviewed, and the review comes first
- [[wave-0-prompt]] — the Wave 0 session handoff, **superseded**; kept as a record, with a table of
  the three “verified facts” in it that turned out to be wrong
- [[ui-audit]] — code-consistency audit of the same surface
- [[ui-redesign-plan]] — established the Zune direction this plan corrects
- [[process]] — workflow this plan follows
- [[style-guide]] — naming and state-hoisting conventions

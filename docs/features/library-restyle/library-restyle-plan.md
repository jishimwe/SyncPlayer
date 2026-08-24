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
**⚑ Contested 2026-08-24 — recommend 16dp.** 18dp is off the 4dp grid and absent from the `Spacing`
scale Wave 0 shipped (4/8/12/16/24/32, `ui/theme/Dimens.kt`), so every use of it is a literal that
Wave 5 task 27 then has to migrate to a token that does not exist. `Spacing.lg` (16dp) is on-grid, is
already a token, and matches Material's default list-item margin. Reasoning in task 9a. If 18dp wins
on looks, add `Spacing.spine = 18.dp` and reference the token everywhere — do not scatter the literal.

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

> **Plan health — audited 2026-08-23, Wave 1 reviewed 2026-08-24.** Every falsifiable claim in
> Waves 0–5 has been checked against the code, and Waves 1–5 were additionally reviewed for design
> soundness. Corrections are inline and dated; text marked *verified* was confirmed accurate and does
> not need re-checking.
> **Wave 0 is complete** (6 commits, `be06af7`…`6dfd61a`; 199 unit + 79 instrumented tests passing).
> **Wave 1 is complete** (4 commits, `7e54a0d`…`db1edff`; 227 unit + 86 instrumented tests passing).
> Waves 2–5 are specified but not started.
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
> Waves 2–5 have **not** had this treatment; only their facts have been checked. Expect the same
> class of gap in them — a correct instruction that is not yet a specification.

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

**CORRECTED 2026-08-24 — "None" was true of libraries, not of application data.** No version-catalog
change is still accurate. But **task 11 as originally drafted named three things the app does not
have**:

| Element | Status | Resolution |
|---|---|---|
| Sync **source name** | No source/plugin/provider type exists anywhere. Nearest is `AuthState.SignedIn.displayName`, which is an account. | **Cut from task 11**; defer to Phase 8, which builds the plugin architecture. |
| `OFFLINE` state | No `ConnectivityManager`, no `NetworkCapabilities`, and `ACCESS_NETWORK_STATE` is not in `AndroidManifest.xml`. | **Cut from task 11**; needs a permission, an observer, DI and tests — a data-layer feature. `SyncStatus.Error` covers the visible case. |
| Relative `2m` timestamp | `formatSyncTime` (`SettingsScreenContent.kt:135`) is private and absolute (`"MMM d, h:mm a"`). | **Build it** — a new pure `formatRelativeTime` in `util/`. Small, testable, in scope. |

Task 11 also adds one new `ViewModel` (11d). Everything in Waves 2–5 remains dependency-free as
stated. All three verified 2026-08-24.

---

## Verification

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

- `LibraryStripTest` — filter text change emits to the ViewModel; the `n of N` count is correct and
  hidden when the filter is empty; the sort label reflects `SortOrder`
- `SongItemTest` — playing state renders accent title, glyph, and "now playing"; rating renders `★4`
  with the right content description; rating `0` renders no star segment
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
- Letter-header grouping — reuse the `toSidebarKey()` cases (diacritics → base letter, CJK → `#`)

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

- [[wave-0-prompt]] — the Wave 0 session handoff, **superseded**; kept as a record, with a table of
  the three “verified facts” in it that turned out to be wrong
- [[ui-audit]] — code-consistency audit of the same surface
- [[ui-redesign-plan]] — established the Zune direction this plan corrects
- [[process]] — workflow this plan follows
- [[style-guide]] — naming and state-hoisting conventions

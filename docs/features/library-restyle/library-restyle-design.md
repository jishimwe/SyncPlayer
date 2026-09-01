---
type: design
feature: library-restyle
status: complete
tags:
  - type/design
  - status/complete
  - feature/library-restyle
---

# Library Restyle (Direction E) — Design

What shipped, why it looks the way it does, and what it does not do. The specification and its
working history are in [[library-restyle-plan]]; this page is the part that does not survive in the
code — the reasoning behind the decisions, and the things a reader will otherwise re-litigate.

**Landed** 2026-08-23 → 2026-08-26, seven waves, **37 code commits** (`be06af7`…`abc8dd3`).
**255 unit tests, 130 instrumented, all passing**, verified on a Galaxy S22 Ultra.

---

## What this was

The library screens read as unfinished. [[ui-audit]] catalogued the code-consistency side; a visual
audit measured the user-visible consequences — a mini-player subtitle at **1.73:1** contrast, tab
labels sliced mid-word, `titleMedium` defaulting to `Thin`, 364 hard-coded `.dp` literals.

Three artifacts framed the response: the interface audit, **Library, Four Ways** (Directions A–D),
and **Merge or Commit** (Directions E and F). **Direction E was chosen and built** — the merge of
all four: Metro's pivot header, type's discipline, the metadata's substance, the table's numerals.
Its companion, Direction F, was a more radical single-idea design; the artifact recommended building
E and prototyping F on a branch. **F was never spiked** — see §What this hands off.

---

## What shipped

### Global chrome

| | Before | After |
|---|---|---|
| Top bar | `SyncPlayer` app name + search icon | Sync status line — a state dot, `NOT SIGNED IN` / `SYNCED 2M`, and settings |
| Pivot | Tabs clipped at both edges, size-animated selection | One type size for all six labels, lowercase, opacity marking selection, bleed pinned to the right edge only |
| Mini player | Two frosted layers, gradient border, 1.73:1 subtitle | Flat, opaque, square, with progress as an underline under the title and an `UP NEXT n` count |
| Search | A `DockedSearchBar` mode that replaced the whole top bar | Deleted. An inline filter strip on every list screen |

### The shared row

`SongItem` defines it and **seven screens render it** — Songs, Faves, History, Album detail, Artist
detail, Playlist detail, and the Queue sheet.

- **64dp row, 40dp square artwork**, on a 16dp left spine.
- **Title** `titleMedium`/400; **subtitle** `bodySmall`/300; **numerals** mono tabular, right-aligned,
  play count over duration.
- **Subtitle is adaptive**: `artist · album` when unrated, `artist · ★4` once rated. Detail screens
  that already name the album opt out via `showAlbumFallback = false`.
- **Playing state is coded four ways** so it survives greyscale and colour blindness: weight 700,
  the semantic accent, a `GraphicEq` glyph over the artwork, and the words `now playing`.

### Per screen

- **Songs** — filter strip, sticky letter headers, no alphabet rail.
- **Faves** — the same strip; its in-memory filter mirrors the SQL exactly, with a test pinning the
  parity. Its "Plays" sort now actually sorts by plays.
- **History** — section headers take the letter-header role; counts render in the numerals style
  rather than concatenated into the title. Keeps Play All, which the strip screens dropped.
- **Albums / Artists** — unified `LibraryTile` (GRID-3): square, uncropped cover, caption below
  with the name + subtitle -- never text over the art; 12dp grid geometry on a 16dp outer spine,
  fixing the right-spine alignment defect. `CircularArtistImage` and `ArtistItem` are retired.
- **Playlists** — row matched to `SongItem`'s geometry, a square collage, a count label on the bar.

### Retired

`AlphabeticalIndexSidebar`, `SortFilterBar`, `DockedSearchBarContent`, every `gradientBorderStroke`
call site in the library, and the library's last `frostedGlassRendered`. `FrostedGlassPill` was left
in place here — it had seven callers on the excluded detail screens. **Update (2026-08-31):** the
detail-screen spikes (Album, Artist, Playlist, Now Playing) removed all seven, exactly the outcome
this note anticipated. `FrostedGlassPill` had zero callers and was deleted with the rest of the
dead effect code in DEBT-1 (issue #35), along with `BlurredBackground`, `CollapsibleSection`,
`GlassEffect` and the pre-restyle `NowPlayingWidgetPreview` (which took `gradientBorderStroke` with
it).

---

## Why it looks like this

The decisions that shaped it, and that a reader will otherwise ask about.

### The pivot is one size, and large

Selection is marked by **opacity, not size**. The old row animated the active tab's scale, which is
what sliced labels at both edges — a growing label pushes its neighbours out of the viewport. One
fixed size makes the row measurable, so the bleed can be pinned to one edge deliberately.

Inactive labels sit at **50% opacity**, not the 24% originally specified. 24% of `onSurfaceDark`
over `surfaceDark` is **1.94:1** — the plan would have repaired a 1.73:1 finding and created a
1.94:1 one in the same wave. Both themes must clear 3:1 and **light is the binding constraint**:
α = 0.50 gives dark 4.38:1 and light 3.27:1, the first round value clearing both. Measured on the
device afterwards at **3.26:1**.

### The accent appears in five places and nowhere else

The active pivot label, the playing row's title, the equaliser glyph, the mini-player progress
underline, and the active sort label. **Not** on subtitles, not on chrome icons, not as a border.

This rule was broken twice during the build and caught both times. It is the single most re-broken
rule in the plan, because it lives in a global section that a task-level instruction does not
restate. The semantic accent is `LocalExtendedColorScheme.current.accentColor.color` — never
`brandAccent`, which is decorative chrome.

### Square is the default

`RectangleShape` for artwork, rows, bars, tiles and the mini player. The survivors are the
player-sheet drag radius and a 4dp option for cases that need a soft edge. Borders are gone
entirely; separation is carried by ground colour and space.

Where a border was doing real work — marking the playing album, the playing playlist — it was
**re-coded, not just deleted**. That distinction cost two design reviews to notice.

### The rating is `★4`, not `★★★★☆`

**This is the largest deliberate divergence from the Direction E mockup, which draws five stars.**
Re-examined on a device on 2026-08-26 and confirmed:

- **Ratings cluster at 0, 4 and 5**, because the only threshold anything acts on is the favourites
  query at `minRating = 4`. The `Rating` enum defines 1–3; nothing surfaces them. Five stars would
  render the two visible rated states one glyph apart, requiring a count, where a digit differs
  wholly. Five stars would be *less* scannable here.
- On the 360dp design target a rated-and-playing row fits at ~189dp compact and needs ~234dp with
  five stars, truncating the artist.
- The drawn star is not the rendered star: Material's filled glyph at 12dp already reads heavier
  than the text beside it.

Do not re-open this on the grounds that the mockup drew five.

### The left spine is 16dp, and making it true took two goes

18dp was specified. 16dp shipped: 18 is off the 4dp grid and absent from the `Spacing` scale, so
every use would have been a literal awaiting migration to a token that did not exist.

Building every component to `Spacing.lg` turned out to be **necessary and not sufficient**. A
`padding(horizontal = 8.dp)` on the pager meant everything on a tab was offset by 8dp while the
pivot and mini player were not — four different left edges after three waves. Removing it fixed
three of five elements; the pivot and the status line each needed their own fix, and the pivot's was
arithmetic rather than padding: the scroll-pinning subtracted a spine-width that its input never
contained, so five of six tabs pinned at exactly double the spine. All six now measure **16.0dp**.

### Play All was dropped from the strip screens but kept on History

On Songs and Faves it was byte-identical to tapping the first row. On Albums and Artists it played
the entire library in alphabetical order **ignoring the active filter** — closer to a bug than a
feature. Shuffle stays everywhere and is the meaningful "play everything."

History keeps it: two of its three sections are grids with no first row to tap, so Play All is the
only way to play them. A consistency rule that was never about grids should not delete a real action.

### Letter grouping is a scan, not a `groupBy`

The library's sort comparators are not in letter order, so `groupBy` merges separated stretches into
one entry and **silently reorders rows** — after which a tapped index plays a different song.
`List<T>.letterRuns` walks the list once and records each stretch where the key holds steady, so
positions are exact by construction. A letter that genuinely heads two stretches produces two
headers, which is the truth about the order.

Wave 5 then fixed the underlying cause with a locale collator, so the two-run case should no longer
arise — but the scan is still the correct tool and the collator is not a reason to revert it.

---

## Task 28: the `FrostedActionBar` extraction, declined

[[ui-audit]] identified five near-identical action bars and proposed extracting `FrostedActionBar`.
**Declined**, and the reasoning matters more than the verdict because the question will be asked again.

By the time the extraction came due, of the five: `SortFilterBar` was deleted, `PlaylistsActionBar`
was de-glassed and kept, and **the three survivors are all on screens §Scope excludes** —
`AlbumActionBar`, `PlaylistActionBar`, `ArtistSubTabHeader`, ~317 lines, ~90% duplicated between two
of them.

Two reasons:

1. **All remaining duplication is out of scope.** Extracting means pulling three excluded screens
   into a plan that was ending.
2. **The surface they share is glass and a gradient border** — the two effects this plan spent seven
   waves removing. A component named `FrostedActionBar`, built around `frostedGlassRendered` and
   `gradientBorderStroke`, would take the design direction that was replaced and make it a shared,
   reusable, harder-to-remove abstraction. **Extracting a component is a bet that its shape is
   stable, and this shape is on its way out.**

The right sequence is the reverse of the audit's: decide the detail screens' visual direction first,
then extract whatever they turn out to share.

---

## Known limitations

Stated plainly, because each one is a thing someone will otherwise discover the hard way.

**No light theme.** §Scope excluded it as undesigned. Wave 6 spot-checked that the restyle does not
make it *worse* and measured the letter-header contrast at 3.26:1, but no light-theme design work
was done.

**No visual regression coverage, and the suite cannot see a restyle.** 130 instrumented tests say
nothing about which glyph is drawn, what colour it is, or where it sits. `OverlayIconButton` renders
its `Icon` with `contentDescription = null`, so the icon vector never reaches the semantics tree, and
every semantic assertion in the suite goes through `onNodeWithContentDescription`. **An inverted
play/pause icon shipped and survived undetected in exactly that gap** — the icon contradicted its own
accessibility label in both states, and no test could see it. Roborazzi 1.71 and Robolectric are
already in the Gradle cache; establishing a harness was proposed and deliberately not built, to keep
the plan's zero-dependency property. See §What this hands off.

**Proportions were verified on one 450dp phone.** The plan is designed against ~640dp. Waves 1–5
were verified only at 1056dp on a tablet, where an 8dp spine error is invisible — which is how the
spine defects survived five waves. Nothing has been checked on a small phone.

**Two checks were never completed.** The 20dp playlist collage cells with four distinct covers, and
Paused vs Default on a playlist row.

**Detail screens were not restyled.** They inherit the new row and nothing else, so they still carry
glass, gradient borders and rounded corners under a squared, flat library. This is intended, not an
omission.

---

## What this hands off

**To a detail-screen pass** — the natural successor, and the largest piece:
- Three action bars, ~317 lines, ~90% duplicated between two of them, all still on glass and gradient
  borders. Decide the direction, *then* consider the extraction (§Task 28).
- `FrostedGlassPill`'s seven remaining callers, on the same screens. *(Done: the detail spikes
  removed all seven; the component is now dead code — see §Retired.)*
- Dead `@OptIn(ExperimentalSharedTransitionApi::class)` annotations on `AlbumDetailScreen`,
  `ArtistDetailScreen` and `QueueSheet` — the API graduated to stable in this Compose BOM. Nine
  in-scope instances were removed; these were confirmed dead and left as out of scope.
- Whether `showAlbumFallback` should be off on `PlaylistDetailScreen` too. It is currently on, and
  the reasoning for `ArtistDetailScreen` keeping it is specific: the field it would fall back to is
  the artist, which is that page's own header and identical on every row, so suppressing would make
  every row read one string. **Do not "fix" that on symmetry.**

**To a testing pass** — the screenshot harness (§Known limitations). The cached versions are noted;
that they resolve against AGP 9.0.1 and Kotlin 2.2.10 has *not* been verified.

**To Phase 8** — the sync **source name**. The Direction E mockup's status line reads
`SYNCED 2M · MUSICBEE`; the app ships `SYNCED 2M`, because no source/plugin/provider type exists.
Phase 8 builds the plugin architecture; the status line has a slot waiting for it.

**Direction F, unspiked.** The *Merge or Commit* artifact recommended building E *and* prototyping
F's spine on a branch — "F is the better design, and I'd rather build it… if the scrub feels good
and you don't miss the artwork, throw E away." Only half of that happened. F is a different app: no
tab strip, no thumbnails in Songs, a single 2dp left rule carrying facet ticks, letter markers, the
now-playing dot and the player, ten rows under 30dp of chrome. **Everything this plan built survives
underneath it** — the tokens, `letterRuns`, `matchesFilter`, the collator, the row — because F
changes the chrome and the navigation, not the data layer.

**Deferred, minor:** `SortOrder`'s labels are hardcoded English on the enum (moving them to
resources needs string ids, since `stringResource` is `@Composable`); `SongItemVariant.Checkable` is
dead but removing it is a public-API change to a sealed interface; the mini player's artwork sits at
8dp rather than the 16dp spine.

---

## What the process taught, which transfers

Recorded because it is the most reusable thing here and cost the most to learn.

**Every wave reviewed *before* implementation landed near-mechanically. Both waves reviewed *during*
implementation had to be rewritten mid-flight.** The reviews consistently found the same four
defects: symbols cited by their file name rather than their real name (four times), instructions
derived by grepping a *value* rather than a *role* (four times), components that did not exist, and
tasks that deleted a signal while calling it decoration.

Two findings worth carrying forward specifically:

**A claim restated is not a claim verified.** The pivot pinning bug existed because a code comment
asserted something false and every subsequent reader — including a review whose entire purpose is
catching this — repeated it instead of testing it. Wave 6's own spec made the same mistake three
times: a strip height attributed to one of two contributors, a `positionInParent()` behaviour taken
from a comment, and a `roundToInt()` on a value that was already `Int`.

**A design specified for the steady state can be invisible in the initial state.** Direction E's
whole differentiator is play counts and ratings. On a freshly scanned library every song has zero of
both, and each rule was individually correct — omit a zero rating, blank a zero play count — so the
entire metadata layer rendered as nothing and the app looked generic. Five waves of review never
caught it, because every review asked "is this implementable?" and none asked "what does this look
like on day one?" It took running the app to see.

---
type: plan
feature: screen-refinement
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/screen-refinement
---

# Now Playing — the skip transition as a deck (Direction D)

> **Shipped 2026-09-10** on `main`, fast-forwarded from `spike/now-playing-deck`: `7c86350` the
> rebuild, `a262c69` the recomposition fix, `430e2b3` the frame-drought fix. What the device pass
> changed about the plan is in §What actually shipped, at the end.
>
> **Decided 2026-09-09** from the motion bench at
> <https://claude.ai/code/artifact/1fd56b59-72a0-4ad7-bfec-57e100509406>, which carried the
> current behaviour beside four candidate directions, replayable by button and by drag at 0.15×.
> Issue [#108](https://github.com/jishimwe/SyncPlayer/issues/108) (ANM-02); follow-up to #47,
> which fixed only the *direction* of this transition, not how it reads. The screen itself is
> [[now-playing-plan]] (Direction 2A, shipped 2026-08-30); the workflow is
> [[screen-refinement-prompt]].
>
> **The canvas step was adapted, not skipped.** A `.dc.html` artboard cannot show motion, and
> motion is the entire defect. The bench is the same idea in the medium the problem lives in:
> look before you build, and let a human choose from something they can actually see move.

## Context

Skipping a track on Now Playing lurches. Six mechanisms were named in the issue; reading the code
against them puts four of them in scope, corrects two, and turns up a seventh that is worse than
any of them.

| # | Claim | Verdict |
|---|-------|---------|
| 1 | The whole song block slides, not just the cover | **Confirmed.** The `AnimatedContent` slot (`NowPlayingScreenContent.kt:197-243`) wraps the cover, `SeekBar`, `NowPlayingTrackInfo` **and** `NowPlayingRatingRow`. The seam is the screen's one structural line; sliding it makes the screen read as lurching sideways. |
| 2 | Missing `SizeTransform` → vertical jump on 1- vs 2-line titles | **Corrected — this cannot happen.** The title is `maxLines = 1, softWrap = false` and bleeds off the right edge by design (`NowPlayingComponents.kt:75-83`); artist and meta are single-line; the cover is `aspectRatio(1f)`; the rating row is a fixed 48 + 2 + 14 = 64dp. The slot height is identical for every song, so the default size transform never animates. |
| 3 | Swipe-skip double-transforms the incoming cover, then snaps | **Confirmed.** Both slots read the same `artOffset` (`:200-222`). The new cover is born translated, rotated, scaled and faded by the finger's leftover offset, rides the 300ms slide that way, and jumps straight when `artOffset.snapTo(Offset.Zero)` lands (`NowPlayingGestures.kt:114-118`). |
| 4 | `togetherWith` overlaps two full-bleed covers with a lopsided crossfade | **Confirmed.** Enter fades 300ms `EasingEmphasizedDecelerate`, exit fades 200ms `EasingStandardAccelerate` (`MotionTokens.kt:110-122`). |
| 5 | Keyed on the whole `Song`, not its id | **Confirmed.** `targetState = uiState.currentSong` with no `contentKey` (`:190`). |
| 6 | Runs inside `verticalScroll` | **Overstated.** True, but with a constant slot height there is no size animation for the scroll offset to fight. One extra layout pass, not jank. Not restructuring the screen for it. |

### The mechanism the audit missed

**Every track change fires the transition twice, and on skip-back the second one goes the wrong
way.**

`PlayerRepositoryImpl.onMediaItemTransition` (`:93-128`) publishes a placeholder `Song` rebuilt
from the `MediaItem`, then replaces it with the live Room row a moment later "so that playCount
and rating are always up to date". Two `Song` instances, one id. With no `contentKey`,
`AnimatedContent` starts a slide, interrupts it mid-flight, and starts a second one.

On **skip back** it compounds: `prevQueueIndex` (`:113-115`) has already been written by the
first pass, so the second transition computes `slideDirection = +1` and enters from the opposite
edge to the first. That is the lurch. It is also why *rating a star* slides the whole block —
`songRepository.setRating` writes `song.rating` on the row the player is holding.

## Scope

**In scope**

- Replace the song-change transition on Now Playing with the deck (below).
- Take `SeekBar` and `NowPlayingRatingRow` out of the animated slot; they update in place.
- Key the transition on `currentSong.id`, so the placeholder→Room swap, a rating tap and a
  background metadata refresh cannot retrigger it.
- Expose the *play-order* neighbours from `PlayerRepository` — required by the deck, see
  §"Scope this adds, and why".
- Remove the 3D drag transform (tilt / scale / alpha falloff) that the deck replaces.

**Out of scope**

- The `Rating` / `FAVORITE` data-model collision (the one open defect in [[status]]).
- Now Playing's missing landscape layout.
- Any other screen. `SeekBar` and `NowPlayingTrackInfo` are not shared with the seven-screen
  `SongItem` row; nothing outside `ui/player/` changes except the repository addition.
- Light theme, undesigned here as everywhere in this effort.

## The direction — the deck

**The queue is a stack of cards.** Going forward *deals* the next cover onto the pile; going back
*peels* the top one off to reveal what was underneath.

```
  DEAL          drag ←  /  next          PEEL          drag →  /  previous

  ┌────────────┳──────┐                  ┌──────┳────────────┐
  │  current   ┃ NEXT │ ←──              │ PREV ┃  current   │ ──→
  └────────────┻──────┘                  └──────┻────────────┘
   stays put,    follows the finger        already there,   follows the
   drifts 6%     1:1, lands on top         does not move    finger off
```

### Why this beats a slide, specifically

Defects 3 and 4 are both consequences of *two covers being on screen at once, both
semi-transparent, both moving*. The deck removes the premise rather than tuning it:

- On a deal, the outgoing cover does not move and does not fade. It is covered.
- On a peel, the incoming cover does not move and does not fade. It was already there.

So **there is no crossfade anywhere in this transition**, and no element is ever driven by two
motion systems at once. The swipe is continuous by construction, not by a carefully tuned
handoff: the moving card is the same object before and after release, and it continues from
wherever the finger left it.

### Three decisions, settled on the bench

1. **The leading edge is 3dp of `skin.panel`** — the screen's own ground, the same value that
   sits below the seam. Without an edge, two covers sliding over each other read as a cut, and
   the failure case is not exotic: consecutive tracks from one album *share a cover*, so skipping
   inside an album would look like nothing moved. A ground hairline follows the standing rule
   literally ("No borders — separation is carried by ground colour and space"); a scrim rule
   would be a border drawn on the cover, and a soft shadow would be the only elevation left on a
   screen whose whole direction is flat and hard-edged.
2. **Forward and back are different motions.** Deal forward, peel back. They look different
   because they *are* different, back literally undoes forward, and the asymmetry is what teaches
   the metaphor. The cost is two code paths and one thing to judge on device — the 6% drift on
   the held card during a leftward drag.
3. **The title block is not a card.** It takes a 24dp directional shift plus a fade on the card's
   own timing. The bench had it stacking on its own opaque ground; that was wrong for the real
   screen, because `rememberNowPlayingSkin` returns **one** skin whose fills cross-fade over
   600ms (`NowPlayingSkin.kt:122-136`), so a per-layer ground needs a second non-animated skin per
   song — and a rectangle of a different panel colour sliding through a 96dp band contradicts 2A's
   "below it, ONE flat opaque panel". The shift keeps the 36sp hero title's change legible
   without making it a second card.

### Amendment to a standing decision

2A says, in its own words: *"full-bleed, square, hard-edged. No rounded clip, no card."* The deck
does not reintroduce a card component. **At rest there is still exactly one square, edge to edge,
with no radius, no border and no elevation.** The card-ness exists for ~300ms and only as z-order
plus one 3dp edge of ground. This is recorded here the same way the five-star rating was — a
scoped exception with its reasoning, so the next reader can tell a sanctioned use from a
regression. It belongs in §Amendments of [[screen-refinement-prompt]] once this lands.

### What is deleted

The 3D tilt goes with the slide it belonged to. `MAX_TILT_DEG`, `MAX_TRANSLATION_FRACTION`,
`DRAG_SCALE_FALLOFF`, `DRAG_ALPHA_FALLOFF` and the `cameraDistance` / `rotationX` / `rotationY`
block (`NowPlayingScreenContent.kt:54-58, 200-222`) all disappear: a card slides flat, it does not
rotate in 3D under the finger. `MotionTokens.SwipeExitFling` becomes unused and is removed, as #65
did for eight other dead tokens.

## Scope this adds, and why

**The deck needs the real play-order neighbours, and the app does not currently have them.**

`syncQueueState` (`PlayerRepositoryImpl.kt:597-616`) builds the queue from
`controller.getMediaItemAt(0 until mediaItemCount)` — **timeline order** — and sets
`currentQueueIndex = controller.currentMediaItemIndex`, an index into that same timeline. Media3
shuffle reorders auto-advance without reordering the timeline. So **with shuffle on,
`queue[currentQueueIndex + 1]` is not the next track that will play.**

Today that is invisible. Under the deck it is not: a leftward drag stages `queue[idx + 1]` as the
card following the finger, then the skip fires and a *different* song arrives — the cover changes
mid-deal. The fix is to read `Player.nextMediaItemIndex` / `previousMediaItemIndex`, which respect
shuffle order, and carry them in `PlayerUiState`.

This also fixes a pre-existing defect for free: `NowPlayingUpNextStrip` names
`queue.getOrNull(currentIndex + 1)` (`NowPlayingComponents.kt:232-235`), so **the up-next strip
names the wrong track whenever shuffle is on**. It is not in issue #108, it was not part of the
requested change, and it is being fixed only because the deck cannot be correct without the same
data. Flagging it rather than absorbing it silently.

## Approach

### Why `AnimatedContent` goes

`AnimatedContent` can *almost* express both halves — a hold-exit plus `targetContentZIndex` would
give a deal and a peel. What it cannot do is the part that makes the gesture continuous: during a
drag, the incoming card has to be on screen and tracking the finger **before** the state change
happens, and the next song does not exist in `uiState` until `SkipToNext` has fired. Threading the
drag's leftover offset into `slideInHorizontally`'s initial-offset lambda would reintroduce exactly
the handoff being removed. The stage is hand-rolled instead, off one `Animatable<Float>`.

### New file: `ui/player/NowPlayingCardStack.kt`

`NowPlayingScreenContent.kt` is at 289 of its 300-line budget; the stage cannot live there, and
the file shrinks as the `AnimatedContent` block leaves.

```kotlin
@Composable
fun NowPlayingCardStack(
    current: Song?,
    next: Song?,          // the real play-order next, shuffle included
    previous: Song?,
    move: DeckMove,       // DEAL | PEEL | NONE, derived from the queue-index delta
    progressFraction: Float,
    skin: NowPlayingSkin,
    modifier: Modifier = Modifier,
)
```

It owns: the outgoing `Song` held for the transition's duration, the `Animatable<Float>` card
offset, and a `LaunchedEffect(current?.id)` that runs the deal or the peel. Two children in a
`Box`, whose draw order flips with the phase:

| Phase | Bottom, static | Top, moving | Hairline on |
|-------|----------------|-------------|-------------|
| Deal | outgoing at 0 (recedes 3%) | incoming, +width → 0 | incoming |
| Peel | incoming at 0 (rises from 97%) | outgoing, 0 → +width | outgoing |
| Drag left | current at `dx × 0.06` | next, at `width + dx` | next |
| Drag right | previous at 0 | current, at `dx` | current |

The **depth cue** — the beneath card at 97% — ships on and is the first knob to try turning off at
COMPARE. It sells the z-order, and it is also the one thing that weakens the "only one plane
moves" claim.

### The transition is driven by state, never by the button

This is load-bearing and easy to get wrong. `PlayerEvent.SkipToPrevious` **does not always change
track**: past `RESTART_TRACK_THRESHOLD_MS` (3s) it seeks to 0 instead (`PlayerViewModel.kt:83-91`).
A press-driven animation would peel a card on a press that only restarts the song. Queue-sheet taps
also jump by more than ±1, and a Bluetooth or notification skip changes the track with no UI
gesture at all. So the stage keys on `current.id` changing, exactly as today, and takes its
direction from the queue-index delta.

That delta needs the wrap-around fix. Today `slideDirection = if (currentQueueIndex >=
prevQueueIndex) 1 else -1`, so under repeat-all the last→first wrap reads as *backward*. Harmless
when both directions look alike; under the deck it peels when it should deal. A pure function
carries the rule and is the one genuinely unit-testable piece of this change:

```kotlin
internal enum class DeckMove { DEAL, PEEL, NONE }

internal fun deckMove(fromIndex: Int, toIndex: Int, queueSize: Int): DeckMove
```

### Gesture changes

`Modifier.swipeToSkip` keeps its shape but drops to `Animatable<Float>` and reports the live
offset so the stage can stage a neighbour and track the finger. Below threshold it returns to rest
on `SnapBackSpring` (retyped `AnimationSpec<Float>` — `NowPlayingGestures` is its only caller).
Past threshold it continues into the deal or the peel from its current position; there is no
second animation to hand off to and nothing to snap.

`isFullyExpanded` still gates the gesture, unchanged.

### Motion tokens

| Token | Value | Role |
|-------|-------|------|
| `DeckDeal` | `tween(300, EasingStandardDecelerate)` | the card arrives and settles |
| `DeckPeel` | `tween(280, EasingStandardAccelerate)` | the card is thrown off |
| `DeckTextOut` | `tween(150, EasingStandardAccelerate)` | title block leaves |
| `DeckTextIn` | `tween(250, delay 60, EasingStandardDecelerate)` | title block arrives from 24dp |

`EasingEmphasizedDecelerate` is deliberately not reused: the issue is right that it feels heavy on
a full-bleed move, and the deck's card is heavier again.

## Tasks

Incremental, building after each layer per [[process]].

1. **Data** — add `nextMediaItemIndex` / `previousMediaItemIndex` reads to `PlayerRepositoryImpl`,
   surface them on `PlayerUiState`, point `NowPlayingUpNextStrip` at the new value. Build; unit
   tests for the shuffle case.
2. **Motion** — add the four deck tokens, retype `SnapBackSpring` to `Float`, delete
   `SwipeExitFling` and its `MotionTokensTest` line, delete `songSlideEnter` / `songSlideExit`.
3. **Pure logic** — `DeckMove` + `deckMove()`, with unit tests covering forward, backward, a
   queue-sheet jump, both repeat-all wraps, and same-index.
4. **Stage** — `NowPlayingCardStack.kt`. Cover only; text still static. Build and look.
5. **Text** — the 24dp shift + fade, on the card's timing.
6. **Wire** — `NowPlayingScreenContent` loses the `AnimatedContent`; `SeekBar` and
   `NowPlayingRatingRow` become static siblings. File should drop well under 300 lines.
7. **Gesture** — `swipeToSkip` to `Float` + offset reporting; delete the 3D transform block and
   its four constants.
8. **Tests** — update `NowPlayingScreenContentTest` (22 cases) for the new tree; add a case that
   a rating change does not remove and re-add the cover node.

## Verification

The four offline gates, all of which must pass before any commit:

```
.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

Floors: **384 unit** (CLAUDE.md) and **130 instrumented**; neither may drop. Tasks 1 and 3 should
raise the unit count.

**Then COMPARE, on the device, which is the step that matters and is not optional.** No test in
this suite can see any of this — icons and motion never reach the semantics tree, the blind spot
the library restyle documented and the reason the workflow exists. Specifically:

- [ ] Skip forward and back on the buttons: the seam, the rating row and the transport do not move
- [ ] Drag left and right: one continuous motion, no snap, no distorted frame
- [ ] **Skip inside one album**, where both covers are identical — the hairline is the only thing
      that says a card moved
- [ ] Repeat-all wrap, last → first: deals, does not peel
- [ ] Skip-previous at >3s into a track: restarts, and **nothing peels**
- [ ] Shuffle on: the card that follows the finger is the card that arrives
- [ ] Rate a star: nothing moves
- [ ] Day-one ground (no cover) — `SteppedWashGround` is identical for every track, so a deal
      between two covers-less songs shows only the hairline. Check it reads.
- [ ] Depth cue on vs off
## What actually shipped

Three commits, and the last two were found only by putting it on a device. The plan above is left
as written so the reasoning is legible; this section is what changed.

### The direction survived, unmodified

Deal forward, peel back; 3dp ground hairline; the title block shifting rather than becoming a
second card. All three bench decisions shipped exactly as decided, and the deck's central claim
holds in the built screen: **no crossfade anywhere in the transition**, one opaque plane moving at
a time.

### Two defects the plan did not anticipate

1. **The deck cut to the new cover before it dealt it.** The transition ran from
   `LaunchedEffect(current?.id)`, whose body is dispatched on the main thread. Measured across 8
   skips, it started **90–290ms after** the composition that introduced the new song — and for
   that whole window the new cover was already composed in the top plane at `translationX = 0`,
   drawn at rest. Then the deck snapped it out to the edge and dealt it back in. A cut, then the
   same cover animating in, which is exactly what "it snaps, or it's animated twice" describes.
   The move is now staged **during the composition that introduces the song**, the same reasoning
   `NowPlayingScreenContent` already used for `move`. That meant dropping `Animatable` for plain
   snapshot floats, because `snapTo` suspends.

2. **The transition was starved of frames.** Of a 300ms deal, **130–290ms passed with no frames
   drawn at all** — the card appeared once at x=1080 and next at x=30, so 97% of the travel was
   never rendered and only the last two frames were ever seen. `DECK_MAX_FRAME_STEP_MS` (33ms, two
   frames at 60Hz) now caps how much of its own timeline a transition may cross in one drawn
   frame: below the cap it is exactly the tween it replaced, above it the card steps instead of
   teleporting. **This is a workaround, not a fix** — see §What this split out.

Also fixed on the way: the geometry moved off the recomposition path into `graphicsLayer` lambdas
(reading `drag.value` in composition scope was invalidating both cards, and their
`SubcomposeAsyncImage`es, every frame), and the two planes became one keyed loop so a card
changing plane is relocated rather than disposed — the old code re-requested the uncovered cover
on the last frame of every peel.

### Hypotheses measured and disproved

Recorded so they are not re-tried. Each was plausible from the source and wrong on the device.

- **The nine-colour skin crossfade.** `rememberNowPlayingSkin` animates nine colours and reads them
  in `NowPlayingScreenContent`'s scope, so the whole screen looked certain to be recomposing for
  the 600ms crossfade. Bypassing it entirely left the count of slow UI-thread frames unchanged, 61
  against 60 — it had only been diluting the percentage with extra good frames.
- **`settleAfterCommit` double-animating a committed swipe.** Never fired once. Every measured
  swipe logged `phase=DEAL` or `phase=PEEL` at the 180ms check.
- **The leading-edge flicker.** Real, but 3dp for one frame. Not the snap.
- Also ruled out with measurements: VRR/frame-rate throttling, main-thread blocking work (the
  thread is *asleep* during the stalls, longest slice 36.8ms), ExoPlayer decode bursts, the Palette
  swatch decode, and GC.

### A methodological correction

The first device pass was judged on a **debug** build. The same gesture script measures 26.6%
janky frames on debug against 7.6% on release — roughly 3×. Compose subcomposition is far slower
in debug, and this screen holds two `SubcomposeAsyncImage`es. **Motion is judged on a release
build here, or not at all.**

Note also what gfxinfo could not see: the numbers moved 7.7% → 6.6% across the fix, flat within
noise, because gfxinfo counts the frames the app *drew* and this defect lived entirely in the
frames it did not.

### What this split out

**[#125](https://github.com/jishimwe/SyncPlayer/issues/125) — a track change costs this app ~460ms
of frames**, in 2–3 stalls, playing or paused, with the main thread asleep rather than busy. Not
the deck's, not fixed here, and the reason `DECK_MAX_FRAME_STEP_MS` exists. Its acceptance
criteria include re-checking whether that clamp is still needed once the root cause is found.

### Verification as landed

- All four gates pass offline. **395 unit tests, 0 failures**, up 11 from the 384 floor — all in
  `deckMove`, covering both repeat-all wraps, the shuffle cases, queue-sheet jumps and the
  ambiguous two-track queue.
- Instrumented: **259 `@Test` by source count**, **not device-run**. Outstanding gate, as it was
  for 2A itself.
- Device-verified on a Galaxy S22 Ultra / Android 16 at 1080×2400 / 420dpi, release build: one
  transition per track change where there used to be two; correct deal/peel direction including on
  skip-back; the seam, rating row and transport holding still; a rating tap filling three stars
  with nothing moving; the up-next strip naming the true shuffle-order next; and a deal between two
  tracks from one album, where the covers are identical and the hairline is the only thing that
  says a card moved.

### Still open

- **Instrumented suite device-run**, inherited from 2A.
- The three tuning values were never A/B'd on device: `DECK_RESIST` (0.06), `DECK_DEPTH` (0.03) and
  `DECK_PEEL_MS` (250) against `DECK_DEAL_MS` (300). They ship as chosen.
- Light theme, undesigned here as everywhere in this effort.

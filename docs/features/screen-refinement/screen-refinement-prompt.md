---
type: reference
feature: screen-refinement
status: active
tags:
  - type/reference
  - status/active
  - feature/screen-refinement
---

# Screen refinement — session handoff prompt

> Paste the block in §The prompt into a fresh session. Everything below it is context for whoever is
> holding the session, not for the model.
>
> **This page carries almost no facts about the code.** [[wave-0-prompt]] embedded five "verified
> facts" and three were wrong by the time it was used. What this page carries is the workflow, the
> standing decisions, and the environment — the things a code-reading session cannot derive.

## The prompt

```
Refine the SyncPlayer app screen by screen, prototyping each in an artifact
before spiking it in code.

Read first, in this order:

  1. docs/features/library-restyle/library-restyle-design.md — what shipped
     across the library, why it looks that way, its known limitations, and
     what it explicitly hands off. Its §What this hands off names the work
     you are starting.
  2. CLAUDE.md — conventions, build commands, commit format.
  3. The plan at docs/features/library-restyle/library-restyle-plan.md only
     when you need the reasoning behind a specific decision. It is 3,000
     lines; do not read it front to back.

DO NOT START WRITING SCREEN CODE UNTIL A DESIGN HAS BEEN SEEN AND CHOSEN.

That is the whole point of this workflow, and it is the lesson the previous
plan paid for. The library restyle was specified in prose, reviewed five
times against the code, and implemented correctly — and when it was finally
run, it "looked like nothing", because its differentiating feature renders
as empty on a freshly scanned library and no review had ever asked what day
one looks like. Correct-against-the-spec is not the same as good, and only
looking at it tells you which you have.

## The loop, per screen

  1. CAPTURE. Screenshot the screen as it is now, on the device, at phone
     size. Capture BOTH a populated and an empty state — the previous plan's
     worst defect was invisible in one and obvious in the other.
  2. PROTOTYPE. Build a design canvas artifact: the current screenshot beside
     two or three refined directions, drawn at true phone proportions
     (360x760dp). Use the `design` skill — it produces a multi-artboard
     canvas the human can pan, zoom and edit directly. One artboard per
     screen state.
  3. DECIDE. Put the directions to me and let me choose. Mark genuine design
     decisions and ASK rather than deciding alone. Record what was chosen and
     why, in a plan doc under docs/features/screen-refinement/.
  4. SPIKE. Implement in its own git worktree, one per screen. Build, install,
     and screenshot the result.
  5. COMPARE. Put the spike's screenshot beside its artboard. This step is
     not optional and it is where the value is: a drawn mockup is not a
     rendered app. The previous plan drew five rating stars that, rendered as
     a Material filled glyph, were heavier and wider than the drawing implied.
  6. LAND OR DISCARD. Open a PR if it holds up (docs/process.md, stage 6);
     delete the worktree if it does not. Discarding is a normal, cheap outcome — that is why spikes are not
     on main.

## Order

Start with the three detail screens, which the design doc names as the
natural successor and the largest coherent piece: they inherited the restyled
row and nothing else, so they still carry glass, gradient borders and rounded
corners underneath a squared, flat library.

  1. Album detail
  2. Artist detail
  3. Playlist detail
  4. The Queue sheet

Then Now Playing, then Settings (never touched by any restyle), then a second
pass over the library tabs.

Doing the three detail screens together is also what finally answers a
question the previous plan deliberately declined: they share three
near-identical action bars, and an extraction was refused specifically
because the surface they shared was glass and gradient borders — the two
things being removed. Decide their visual direction first, then decide
whether anything is worth extracting. That order is the point.

## Standing decisions — these are settled, do not re-open them

  - Semantic accent is LocalExtendedColorScheme.current.accentColor.color,
    NEVER brandAccent. It may appear on the active pivot label, the playing
    row's title, the equaliser glyph, the mini-player progress underline and
    the active sort label. Nowhere else. This is the most re-broken rule in
    the project; it was violated twice and caught twice. Several shipped
    screens have since added or dropped accent uses on purpose -- see
    §Amendments for each one and the principle they share.
  - Square is the default. RectangleShape for artwork, rows, bars, tiles and
    the mini player. No borders — separation is carried by ground colour and
    space. If a border is doing real work (marking the playing item), re-code
    the signal; do not just delete it.
  - The left spine is 16dp and everything aligns to it. It took three
    separate fixes to make that true; do not reintroduce a component that
    sits at 8dp or 24dp.
  - The shared row is SongItem: 64dp with 40dp artwork, and SEVEN screens
    render it. Changing it changes all seven. Three of them are the detail
    screens you are about to refine.
  - The rating is a star plus a digit, not five stars. Settled 2026-08-26 on
    measured evidence; the reasoning is in the design doc. Do not re-open it
    because the old mockup drew five. Now Playing is a scoped exception -- see
    §Amendments.
  - User-visible counts are plurals resources, never format strings.
  - Playing state is coded four ways — weight, colour, glyph, and the words —
    so it survives greyscale.

## Amendments — exceptions folded back from the per-screen plans

  Each rule above has picked up shipped exceptions that lived only in a
  per-screen plan. They are collected here so the next spike can tell a
  sanctioned use from a regression without reading five plans. Format is
  screen — what it does — plan that argued it.

  ACCENT. The enumeration at the top ("pivot label, playing row title,
  equaliser glyph, mini-player underline, sort label, nowhere else") is
  really enforcing one principle: accent marks exactly one thing in a set —
  the live choice in a control group, or the currently-playing item — and it
  never decorates. Uses shipped since, all consistent with that principle:

  - Detail seam + the filled play/shuffle block — album, artist AND playlist
    detail. The seam is the structural line the primary action straddles; the
    block is that screen's single action. album-detail-plan.md,
    playlist-detail-plan.md.
  - Empty-playlist action block — playlist detail, empty state. Same
    primary-action role. playlist-detail-plan.md.
  - Facet labels (Albums / Songs) — artist detail. A pivot, identical in kind
    to the sort label already listed. artist-detail-plan.md.
  - Active title on album / artist / playlist tiles — the library grids. The
    "currently-playing item" marker, same as the playing row's title.
    album-detail-plan.md, artist-detail-plan.md.
  - Syncing status dot — the library sync line. A status colour, not a
    control. library-restyle/library-restyle-design.md.

  ACCENT, DELIBERATELY REMOVED. Three player surfaces drop an accent the list
  sanctions, to keep colour off the "now playing" chrome entirely:

  - Mini-player progress underline — replaced by the cover's Palette swatch.
    mini-player-plan.md (Direction DF1), divergence 3. This overrides the
    standing list, which names that underline explicitly.
  - Now Playing — accent appears nowhere on the screen. now-playing-plan.md
    (Direction 2A).
  - Queue now-playing row title — onSurface, not accent; playing state still
    carried four other ways on the row. queue-redesign-plan.md (Direction B),
    via SongItem.playingTitleUsesAccent = false.

  FIVE STARS. Now Playing ships five tappable rating cells, not the star +
  digit the rule mandates: there the rating is an input on a full screen, not
  a readout in a 64dp row. Scoped to Now Playing only. now-playing-plan.md,
  divergence 1 (decided 2026-08-30).

  NO CARD, AS A REST-STATE RULE. Now Playing's song change is a deck: forward
  deals the next cover in over the held one, back peels the held one off to
  uncover the previous (#108). 2A says "full-bleed, square, hard-edged. No
  rounded clip, no card", and that still holds where it is checkable -- AT REST
  there is exactly one square, edge to edge, no radius, no border, no
  elevation. The card-ness exists for ~300ms and only as z-order plus one 3dp
  edge of skin.panel -- ground colour, not a border, which is the rule the
  standing list actually encodes. A soft shadow was considered and rejected
  precisely because it would have been the one elevation left on the screen.
  now-playing-skip-transition-plan.md (decided 2026-09-09).

  MOTION IS JUDGED ON A RELEASE BUILD. Less a design decision than a trap that
  cost a whole review cycle: the same gesture script measures 26.6% janky
  frames on debug and 7.6% on release. Compose subcomposition is far slower in
  debug, and Now Playing holds two SubcomposeAsyncImages. Never put a debug
  build in front of a human and ask whether an animation reads well. Build with
    .\gradlew.bat --offline assembleRelease -x lintVitalAnalyzeRelease
      -x lintVitalRelease -x lintVitalReportRelease
  (lintVital cannot resolve offline; release falls back to debug signing.)
  Note too what gfxinfo cannot see: it counts frames the app DREW, so a defect
  that lives in the frames it did not draw moves those numbers not at all.

  GRID-3, RESOLVED. Artist and album grid tiles are one `LibraryTile`: a square, uncropped
  cover with overflow top-end / play bottom-end, and the name + subtitle in a caption **below**
  the art on the list background -- never over it. `RectangleShape` governs grid artwork with no
  artist carve-out; the circle is retired. Direction G ("name as ground", type over a
  contrast-computed scrim) was spiked first and dropped at COMPARE: unreadable on busy/bright
  covers. library-grids-plan.md (superseded), library-grids-design.md.

## Method rules, earned the hard way

  - REVIEW BEFORE IMPLEMENTING, NEVER DURING. Every wave of the previous plan
    reviewed before code landed near-mechanically. Both waves reviewed during
    implementation had to be rewritten mid-flight.
  - A CLAIM RESTATED IS NOT A CLAIM VERIFIED. A false code comment survived
    from the first wave to the last because every reader repeated it instead
    of testing it, and it caused a real defect. If you assert a measured or
    typed fact, run something first.
  - MEASURE, DO NOT EYEBALL. Spine and spacing claims are checked with pixel
    analysis at the device's px/dp ratio, not by looking. Five of six tabs sat
    at exactly double the spine for weeks because nobody measured.
  - DESIGN FOR THE INITIAL STATE. Empty library, no ratings, no play counts,
    no playlists, no history. Every prototype must show its empty state.
  - IF A SPEC IS WRONG, STOP AND REPORT IT. Do not work around it. Every
    delegated agent on the previous plan found something the spec got wrong,
    and reporting it was worth more than the workaround.

## Environment

  CLAUDE.md and docs/process.md hold the build, gate and device rules. If this
  page ever disagrees with them, they win.

  - Windows. Use .\gradlew.bat in PowerShell. Run every `bash scripts/...`
    command in the Bash tool (Git Bash): in PowerShell on this PC, `bash` is
    WSL, and git fails there in a worktree.
  - Verify with `bash scripts/gates.sh` (or /gates) on committed code. All four
    gates must pass before a PR is opened.
  - The test count may not drop. gates.sh prints it, with the change since the
    last green run; `bash scripts/facts.sh` counts the tests in source.
  - adb is NOT on PATH: $env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe
  - Device work happens on the TABLET, through
      bash scripts/device-test.sh run <label> -- <command>
    It backs the app up, takes the network down, keeps the screen on, and puts
    the data, screen size, density, text size and rotation back afterwards. With
    no command it runs the instrumented suite. Never call connectedAndroidTest
    or connectedDebugAndroidTest directly: they uninstall the app.
  - The phone, a Galaxy S22 Ultra, is my daily driver. It only gets release
    builds, and the script refuses to start while it is plugged in.
  - The tablet is far wider than a phone, and the design is for a phone. Before
    judging proportions, force a phone viewport inside the job with
    `adb shell wm size 1080x2400` + `wm density 420` (411 x 914 dp).
  - MEASURE WITH THE DEVICE'S OWN RATIO. Run `adb shell wm density` first; px/dp
    is density / 160. The check that a ratio is right is that real tokens land
    exactly: the widget cover is 86.00dp (`StandardArtSize`) and the block
    40.00dp (`blockSize`). THIS PAGE GAVE THE PHONE AS 3.2 px/dp UNTIL
    2026-09-21 AND IT WAS WRONG (it is 3.5: 560dpi, 411 x 882 dp). At 3.2 every
    measurement read ~9.4% too large, and COMPARE pass 5 "found" two defects
    that were pure artefacts of it.
  - Three traps, all of which have cost real time:
      * A locked device gives black screenshots (FLAG_SECURE) and fails half the
        instrumented suite. Check `dumpsys window` for mDreamingLockscreen
        before blaming the code. Ask me to unlock it -- do not attempt to get
        past it.
      * A paired Bose headset auto-pauses playback over AVRCP within ~0.5s of
        every play command. `svc bluetooth disable` first, and turn it back on
        yourself: device-test.sh does not restore Bluetooth.
      * A screen that times out mid-suite causes ~56 spurious "No compose
        hierarchies found" failures. device-test.sh keeps it on; suspect this
        first if you see them.
  - The device may carry leftover test state: ratings, play counts, test
    playlists, a filter left set. Clear filters before judging any screen -- a
    filter left on makes every row repeat for the wrong reason.

## Git

  - The working tree may hold changes that are not yours. Look at `git status`
    first, and never commit a file you did not change.
  - Therefore never run bare `git commit`, `git commit -a`, or `git add -A`.
    Always commit with an explicit pathspec:
      git commit -m "<message>" -- <path> <path>
    New files need `git add <path>` first.
  - Spikes live in their own git worktree, one per screen, so two directions
    can be built and screenshotted side by side. Only one device, so installs
    must be serialised. An accepted spike lands through a PR; delete the
    worktree of one that is not.
  - Nothing is pushed to main directly. Plan and design docs go through a branch
    and a PR like everything else, in commits separate from code.
  - Message style: conventional-commit subject, then prose paragraphs on WHY,
    wrapped ~72 chars, ASCII -- rather than em dashes. State build/lint/test
    results. End with the attribution lines your session gives you.
```

## Why the prompt is shaped this way

The library restyle succeeded at everything it could measure and failed at the thing it could not.
Seven waves, 37 commits, 255 unit and 130 instrumented tests, five design reviews that caught
genuine defects before they were built — and the first time it ran on a phone, the honest reaction
was that it looked like nothing.

Nothing was implemented wrong. The metadata layer that was Direction E's entire differentiator
renders as empty on a freshly scanned library, because each individual omission rule was correct and
nobody asked what all of them together look like on day one. Chrome measured 188dp against a target
of 100dp. Five of six tabs sat at double the intended spine. All three were invisible to a review
that read code, and obvious within seconds of looking at a screenshot.

**So this workflow inverts the order.** Look first, draw second, build third, and compare the build
against the drawing. The artifact is not decoration — it is the step that makes a design reviewable
by a human before it costs a wave.

## Open items this effort inherits

- **Direction F was never spiked, and is not being spiked.** Decided 2026-08-26. The *Merge or
  Commit* artifact recommended it and the recommendation stands unexercised; it is recorded in the
  design doc as a road not taken, not as pending work.
- **No visual regression coverage exists**, and the suite cannot see a restyle — icons never reach
  the semantics tree. An inverted play/pause glyph shipped and survived undetected. Roborazzi 1.71
  and Robolectric are already in the Gradle cache; nobody has confirmed they resolve against
  AGP 9.0.1. If this effort finds itself repeatedly re-checking the same screens by hand, that is
  the signal to build the harness.
- **Light theme is undesigned** and out of scope everywhere so far. If any screen here is refined
  properly in light theme, say so explicitly rather than letting it look accidentally finished.
- **The sync source name** (`SYNCED 2M · MUSICBEE` in the mockup) is waiting on Phase 8's plugin
  architecture. The status line has a slot for it.

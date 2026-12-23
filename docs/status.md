---
type: overview
tags:
  - type/overview
---

# SyncPlayer — Current Status

The full working record. `CLAUDE.md` carries only the snapshot; everything below is the detail
behind it — what shipped, what is still open, and why decisions went the way they did.

**2026-12-16 — first sync fixes merged and released; first two-device run.** Merged
`fix/sync-atomic-pull` (`8662290`): pull before push so a fresh device cannot zero the cloud's
counts (SY-1), one history document per play with a local cleanup on every pull (SY-2), and a
pull applied in one transaction (SY-3). Released as **v1.2.0-1** (signed; the release key's SHA-1
and SHA-256 had to be added to Firebase before Google sign-in worked, and `GOOGLE_SERVICES_JSON`
was refreshed). The tablet then showed two defects of the old build: every playlist twice under
one `remoteId` (two racing syncs each inserted a row) and history at 6,424 rows for 970 distinct
plays. History cleaned itself on the first pull. Playlists did not, so **schema v13**
(`d2a56ad`, `Migration12To13`) keeps the newest row per `remoteId` (ties to the lowest id; a newest
tombstone wins), deletes the losers' members and adds a unique index. Verified on the tablet's
real data (10 rows to 5), then released as **v1.2.0-2**. Unit **665** at `d2a56ad`; the new
`Migration12To13Test` is instrumented and compiled but not device-run. Phone and tablet synced
together afterwards with no playlist issues. Device roles from now on: the phone runs release
builds only, the tablet takes debug. The live Firestore rules are scoped to `users/{uid}/**` and
now live in `firestore.rules`; the collections are documented in [[firestore-schema]]. Still open:
SY-4 to SY-8 and the rating clock (SY-6), see [[audit-2026-10-07]].

**2026-11-14 — list rows merged to `main` and pushed** (`219dca6`, then `972d979`). The
instrumented suite was device-run on merged `main` for the first time since the rewrite: **307/308**,
the one failure a test defect — `SongItemTest` spelled `song_separator` with plain spaces, but it is
NBSP·NBSP; a second assertion in the same class passed vacuously for the same reason. Fixed in
`972d979` (`SongItemTest` 11/11 on the phone, so 308/308). CI Main green on `972d979`
(run 43581123989). Phone data backed up and restored (`SyncPlayer-backups\2026-11-14-pre-list-row`).
`refactor/list-row` and the `spike/list-row-step2` worktree deleted. **No release from `main` until
#165 lands** (C9, [[list-row-merge-plan]] Q5) — overtaken: v1.2.0-1 and v1.2.0-2 shipped in
December with #165 still open. Next: #165 ([[widget-open-app-plan]]).

**2026-10-14 — list-row merge pass (local, unpushed).** `refactor/list-row` carries select mode
and the shared row frame, plus a queue-sheet Back fix (`77bf3ba`), the select bar at the board's
72dp (`37f9955`) and the under-cap splits (`e69fdbf`); `origin/main` merged in. Device-checked on
the phone; the instrumented suite is still unrun. See [[list-row-plan]] and [[list-row-merge-plan]].
Next: merge to `main`, then #165 ([[widget-open-app-plan]]). Filed #171.

**Last updated**: 2026-09-27 — a **plan-then-implement merge pass**, pushed `c68741b..6f935fb`.
Three plans committed first (`ada1c6b`), each with every open question put to the human one at a
time, then implemented by agents in worktrees and merged `--no-ff`: **#131** (`0180ed1`) moves play
counting into `service/PlayCountTracker.kt`; **#97** (`03f2ba5`, closed) is re-decided as a naming
defect — Faves *is* a rating threshold — and renames the fifth star `EXCELLENT`; **#93**
(`8419c39`) is rebuilt on `main` as `feat/93-library-hygiene-v2`, one `MIGRATION_11_12` → **schema
v12**, closing **#146–#153**. `88df8b0` fixes `MiniPlayerBarTest`'s class rule, which had kept #122's
fix from ever running. The #93 branch's **instrumented suite was device-run** (271/272) and its
**upgrade install verified on the daily-driver phone's real data** — neither had ever run. Unit
tests **510 → 586**. `6f935fb` (another session) corrected the release blocker to GitHub billing.
Details: Now, Open gates, Tests and Fixed below. Previous: 2026-09-23 — a **branch and worktree merge pass**, pushed as `2f8ae7e`. Three
branches landed `--no-ff`: `integration/audit-refactors` (`fec8d94` — itself four worktree branches
plus a search fix: the consolidated widget transport row, the permission prompt moved to
`ui/permission/` (#161's structural half), the detail-seam scaffold and one display-locale rule,
and **#158's `album_summaries`/`artist_summaries` views — schema v11** — with the fix for
`MIGRATION_10_11` crashing every existing install and a guest-artist album search restore); **#137**,
the bounded cover swatch decode (`32bb7be`, issue closed); and **#122**, disabling system animations
for `MiniPlayerBarTest` (`06f3108` — **#122 stays open** until a CI emulator run shows the flake
gone). Then `origin/main`'s Dependabot androidx bump (#139: Room 2.8.5, Navigation 2.10.1,
benchmark 1.5.0) was merged in and the four gates re-run green on top of it. Dependabot's
**#140** (Compose BOM 2026.08.00 → 2026.09.00) landed on `origin/main` as `10bf2db` straight
after; the tab-row spike was rebased onto it before push. Unit tests
**507 → 510** (`SyncPlayerDatabaseMigrationSqlTest`). Six merged worktrees and ten merged local
branches deleted; remote `master` and two merged remote branches deleted. **Two branches held
deliberately**: `spike/tab-row-continuous-motion` (since merged, same day — see Open gates) and
`feat/93-library-hygiene`, which **now collides with #158 on schema v11** — see Open
gates. Previous: 2026-09-17 — the widget's **round 2**, the doc pass recording it, and the merge.
`fix/widget-transports-and-resume` went to `origin`, CI passed, and it landed on `main` as `de14885`
(`--no-ff`, eight commits kept). **No release was cut** — deliberately: the bump to **v1.1.0-1**
waits on the device COMPARE. Three device passes since the audit landed code this file did not carry until
now — **W3 and W4 fixed** (`952248a`; the 2026-09-15 entry below lists them as "left open,
deliberately", and they are not); **the widget going stale**, which was two different bugs wearing
one symptom, ordering (`b5e0466`) and then latency (W12, `9758d85`); and the **round-2 canvas
built** (decided in `e403eb3`, built in `f6c5330`) — direction **F2**: an up-next band, a
cover-sampled ground, and a 4x2 cover grown to full height, which is also W11's fix. Unit tests
**493 → 502**, all four gates green at `cff16ab`. **What is not done is the device COMPARE** — F2's
empty state and TALL are drawn, built and unseen, and the A9 jank re-measurement is now owed twice
over. Full write-up in [[widget-plan]] — "COMPARE, pass 3", "Round 2 canvas" and "W12". Previous: 2026-09-15 — a **full device
audit of the Now Playing widget**, prompted by "the transports are buggy" and "resuming without
opening the app launches a default song". Both
were real and worse than reported: the widget was **crashing the app** on pause
(`ForegroundServiceDidNotStartInTimeException`), and the crash left the process marked bad so every
later tap silently failed — that is the "does nothing". Six of ten findings fixed and verified on
device; **W3** (a long artist erases the title) and **W4** (`TALL` never renders) left open as
design decisions — **both fixed the next day**, see above. Unit tests **433 → 493** as that commit
recorded it, but the pre-audit figure was really **460**, so its delta is **+33**. Full write-up in
[[widget-plan]], "Full audit, pass 2".
Previous: 2026-09-14 — the **Now Playing widget** refinement (Direction E, "the stack",
phases 1–2): spiked in a worktree, merged as `5679742`, then put through its first device COMPARE,
whose fixes landed as `fe685e2`. The widget was the last surface still wearing the pre-restyle look.
COMPARE **overturned the plan's Decision 2** (the filled accent play block) and so also closes
**WID-01's** standing design question — see the widget section below. Two of the plan's premises
turned out to be wrong in the same pass, both assumed from source rather than measured on screen:
the launcher rounds every widget's corners whatever `widget_background.xml` declares, and the play
block was exactly the 44.0dp square it specified. Also corrected here: this file's unit-test count,
stale at 433 against **460** actually running. Previous: 2026-09-13 — a branch-cleanup pass found three tested, complete fixes sitting
unmerged in worktrees since 2026-09-11/12 (an earlier, untracked session had done the work but
never merged it, and nothing here recorded it): **G4/#134** (leaked `PlayerRepository`), **A10/#128**
(queue rebuild on every track change), and **S1/#127's** minified-build CI gate. All three
re-verified against current `main` before merging (clean merges, gates pass) — see the defects
list and A9/A10 entries below. **A9/#128** (widget art decode) was also fixed 2026-09-13, in-session
rather than recovered from a worktree; a duplicate, independent A9 implementation was found in a
fourth worktree and its unit tests ported onto the in-session fix rather than used as-is. 13
other branches/worktrees that were already fully merged into `main`, plus two more that were
superseded, were deleted in the same pass. **Lesson for future sessions**: check
`git branch --no-merged main` and `git worktree list` before assuming the docs are the full
picture of what work exists — they had drifted badly behind actual unmerged work. Previous:
2026-09-11 — B6 (#94, PR #132): background sync via WorkManager, carrying the library scan too;
closed **A11** and **S9** and half of **S3**. S1's R8 keep rules (#127) landed ahead of it in
`531a651`. Spawned #133 (widget), #134 (G4), #135 (line cap). Previous: 2026-09-07 — PARAMS
(#77): `HomeScreenContent` 31 params → 6 via `HomeUiState` + `HomeEvent`; `HomeScreen.kt` 372 →
237 lines; the thin per-tab `*TabScreen` forwarders deleted — `HomeScreenPager` unwraps state into
the pure `*TabScreenContent` composables directly (Playlists excepted, it owns a VM). Previous:
2026-09-06 — daily-driver A1 (#84): `:baselineprofile` module + shipped profile; first performance
harness

---

## Now

- **Phase**: Post-Phase 7. Phases 1–7, the UI redesign, Android Auto, the widget and CI/CD are all
  complete. Phase 8 (external integrations) is still the next *feature* phase.
- **Focus**: **Screen refinement** — the successor the library restyle handed off. Prototype each
  screen in a design canvas, decide, spike it in a worktree, then COMPARE the build against the
  drawing. The workflow is in [[screen-refinement-prompt]] and **it is not optional**.
- **Next screen**: **parked, deliberately.** Settings was next in the queue and is now **#155** —
  it is not a restyle problem. `SettingsScreenContent.kt` is 251 lines rendering **two rows**
  (account, and a sync row shown only when signed in), so a signed-out user sees one row; all 15
  `settings_*` strings are account or sync. It is also the last stock-Material screen in the app.
  What the screen should *hold* is an open design question, and #155 frames it as that. `5e0399d`
  touched `SettingsScreenContent` but that was audit repair (NAV-01, SET-01, string extraction),
  not a refinement: no canvas, no direction, no plan doc, no COMPARE.
- **Focus since 2026-09-20**: **component-by-component**, chosen over continuing screen-by-screen
  now that nine of ten screens have shipped a direction. See the component audit below.
- **Last landed on `main`**: pushed 2026-09-27 (`c68741b..6f935fb`) — #131, #97, the
  `MiniPlayerBarTest` fix and #93, over the three plans in `ada1c6b` ([[play-count-in-service-plan]],
  [[faves-threshold-plan]], [[library-hygiene-blockers-plan]]). Four gates green **locally**, 586
  unit tests; schema **v12**. Before it, `2f8ae7e`, 2026-09-23 — the audit-refactors
  integration branch (#158's views, schema v11), #137 and #122, then Dependabot's #139 (four gates
  green, 510 tests, pushed). Before it, `12afba1` hardening the Firestore keep-rule gate (#127), and
  `355c848` dropping the unused `AppShapes.pill` token.
- **The release is still not cut, and the reason has changed.** The device COMPARE that used to
  gate it is **closed** (pass 6, accepted 2026-09-21). What blocks it now is entirely
  infrastructural — and **this entry had the wrong cause until 2026-09-26.** It said `APP_ID` and
  `APP_PRIVATE_KEY` did not exist. They do: `gh secret list` shows both created 2026-09-21
  ~12:52, and `bump.yml` was dispatched 27s later (run 35602276126). That run, and **every Actions
  job since** (CI, CI Main, Dependabot branches), failed in 2–5s without starting: *"recent account
  payments have failed or your spending limit needs to be increased"*. So **no CI has run since
  2026-09-21**, the App's installation is unproven, and every "four gates green" since the last
  green CI Main (2026-09-18) is a local run. CI Main on 2026-09-20 also failed its `release-apk` and
  `instrumented-tests` jobs, for a reason not yet checked. Fix billing (an account action), then
  re-run `bump.yml`. Meanwhile
  **`v1.1.0-1` is still the Latest release** and is the build where every widget transport is dead
  under R8; W13's fix (`356af5b`) has been on `main` since 2026-09-17, unshipped. Anyone installing
  from the releases page gets the broken widget. (Version note: `v1.0.0-2` and `v1.0.0-3` are real tags with no
  releases behind them.)
- Before that: the **Now Playing widget** (Direction E, phases 1–2, 2026-09-14) —
  the stacked layout, the de-branding, the TALL breakpoint and the narrowed resize range, plus the
  updater's narrowed `catch`. Phases 3 (the rating slot) and 4 (the empty-state Play) are not in
  it, blocked on #97 and C14 respectively — **phase 4 has been built since `de14885`**, C14 having
  turned out to be W2. Before that: **background sync** (#94, PR #132,
  2026-09-11) — a `SyncWorker` on a 12h periodic
  job carrying both the MediaStore rescan and the metadata sync, plus a throttled one-shot on resume
  and an expedited one-shot when playback stops. Every sync trigger now routes through WorkManager,
  so none can be cancelled by the Activity going away. **S1's R8 keep rules (#127) landed first**, in
  `531a651` — background sync would otherwise have run a destructive playlist pull unattended in a
  release build. Before that: the album disc separator (#123, 2026-09-10), run through the full
  canvas → decide → spike → COMPARE loop, closing the design question B3 deferred.

---

## Screen refinement — what has shipped

| Screen | Direction | Plan | Landed on `main` | Commits |
|--------|-----------|------|------------------|---------|
| Album detail | I+H | [[album-detail-plan]] | merged | `f336879`…`6285d02` |
| Artist detail | I+H | [[artist-detail-plan]] | merged | (same range) |
| Playlist detail | 2 — "Living Collage" | [[playlist-detail-plan]] | 2026-08-28 | 13 code commits `04709f4`…`e14617c` |
| History tab | "Synthesis" — event-flip hero + counted switch | [[history-tab-plan]] | 2026-08-29 | `9074c71` rebuild, `61626b4` fixes |
| Now Playing | 2A — "cover as ground" | [[now-playing-plan]] | 2026-08-30 | 3 code commits `4703459`…`33905f3` |
| Mini player | DF1 — "the line between now and next" | [[mini-player-plan]] | 2026-08-30 | 4 code commits `4f1d25f`…`40dadfd`, docs `1638349` |
| Queue sheet | B — "opaque sectioned sheet" | [[queue-redesign-plan]] | 2026-08-31 | `16137a6` plan+canvas, `d0563e4` rebuild, `e71b435` COMPARE fix |
| Library grids | GRID-3 — one `LibraryTile` | [[library-grids-design]] | 2026-09-01 | 3 commits, then `449dcfb` design doc, `bbcde28` shared element, `001f498` uncropped fix |
| Now Playing widget | E — "the stack" | [[widget-plan]] | 2026-09-14 | `5679742` merge, `fe685e2` COMPARE fixes |
| Settings | — | — | **not started, now #155** | — |

Every spike branch and worktree listed above is gone: `spike/album-detail-*`,
`spike/artist-detail-ih`, `spike/playlist-detail-collage`, `spike/now-playing-2a`,
`spike/mini-player-df1`, `spike/queue-redesign-b`. The widget's worktree and branch
(`worktree-agent-a23d98cc92718422f`) were removed 2026-09-14 after the merge; on Windows
`git worktree remove` failed with "Filename too long" on the Gradle build output and the directory
had to be cleared with the `robocopy /MIR` empty-dir trick before the registration would prune.

---

## Component audit (2026-09-20)

With nine of ten screens shipped, the effort moved from screen-by-screen to component-by-component.
The first pass was **static** on purpose: no screenshot harness exists, so "looks right" has to mean
checkable against the standing decisions or it means re-driving the phone for every component.

**Rules that hold clean across the whole `ui/` tree** — no work outstanding:

| Rule | Result |
|------|--------|
| No borders | **0 hits** for `.border(` / `BorderStroke` |
| Never `brandAccent` | Clean — only comments and its definition in `Color.kt` |
| Accent on sanctioned uses only | All 15 `accentColor` call sites map to the amendment list |
| No hardcoded user-visible strings | Clean in `Text(` |
| No hardcoded colours | Clean — the five `Color(0x…)` hits are all inside `@Preview` bodies |
| 48dp touch targets | `TouchTarget` used across 8 components; tiles route via `OverlayIconButton`, `PlaylistItem` via stock `IconButton` |

That is better discipline than expected: the violations are concentrated, not spread.

**What the audit found:**

1. **The two picker sheets never got the restyle.** `ui/playlists/SongPickerSheet.kt` and
   `ui/components/PlaylistPickerSheet.kt` are still stock `ListItem` + stock `Button`, and
   `SongPickerSheet.kt:133` clips a 40dp album-art thumbnail to `AppShapes.subtle` — **the only
   rounded artwork left in the app**, against a standing rule of `RectangleShape` for artwork. Its
   own comment concedes the 40dp is an "off-scale one-off … no matching Spacing token", while
   `SongItem` renders the same 40dp artwork on seven screens via `IconSize.xl`, square. These are
   the add-to-playlist flows: user-facing, and the last stock surfaces besides Settings. **They
   need the full refinement loop**, canvas and COMPARE included — they are visible surfaces, not
   internal helpers.
2. **`AppShapes.pill` was dead** — zero call sites. Deleted in `355c848`. `AppShapes.subtle` is
   left in place deliberately: its one call site is finding 1, and squaring it is a visual change
   that belongs to that sheet's refinement, not to a hygiene commit.
3. **Five more files over the 300-line cap** with no recorded decision — appended to **#135**
   (DEBT-3), which makes that issue seven files. Only **one** needs code moved:
   `QueueSheet.kt` (374) has a real second seam, its chrome (`QueueGrabber`, `QueueHeader`,
   `queueHeaderSummary`, `ClearQueueConfirmDialog`) against `QueueSheetContent`'s partition-and-lay-out
   job. The reason #37's original split never worked is that `QueueSheetSections.kt` is itself 324
   lines and cannot absorb more — this needs a *third* file. The other four (`PlayerControls` 333,
   `NavGraph` 331, `PlaylistDetailScreen` 321, `MiniPlayerSections` 315) want a recorded exception:
   each has private helpers or local state meaningless apart from the thing they serve, and
   splitting them means inventing collaborators for a line count, which is the outcome CLAUDE.md's
   own exception clause exists to prevent.
4. **`HomeScreen.kt:210`** — a lone stock `Button` on the error Retry, one of the last rounded
   controls.
5. **Doc gap, not code**: the History tab's accent seam follows the sanctioned principle, but
   [[screen-refinement-prompt]]'s amendment list names only album / artist / playlist detail.

### List rows — step 1, shared frame (2026-09-23, `refactor/list-row`)

The component pass's first target: the six list/queue rows. Inventory — `SongItem` (Songs,
Favorites, History, Playlist detail, the queue), `AlbumTrackRow`, `ArtistCatalogRow`,
`PlaylistItem`, the queue's private `QueueHistoryRow`, and the two stock picker rows — showed two
geometries (64/40/12 against the detail spikes' 60/44/14), four different playing-row codings,
three mono styles for one duration figure, and the queue rows painting from `MaterialTheme` on a
skin-coloured sheet. The proposal runs in four steps: (1) a shared frame with no visual change,
(2) a canvas deciding geometry and one playing coding, (3) the queue rows on the skin, (4) the
picker sheets (audit finding 1).

**Step 1 landed on the branch**, four gates green, 510 → **514** unit (`SongMenuTest`):

- **`SongMenu`** — an action is offered exactly when its callback is non-null. Replaces six
  hand-written `listOf(...)` + `when { else -> {} }` pairs; `SongsTabScreen`'s `SongRow` wrapper,
  which only held that wiring, is gone. Menu order unchanged.
- **`ListRow` + `ListRowDefaults`** — the frame (height, spine, vertical padding, background,
  ripple, leading slot) and both geometry families, named apart until step 2 picks one;
  `listRowTitleColor`/`listRowTitleWeight` for the playing title. All five custom rows sit on it.
  Deliberately **no trailing slot**: the rows genuinely differ there.
- **Two visible fixes** riding along: the History songs facet gated its playing mark on
  `isPlaying` as well as the current id, so it vanished on pause — now matches `SongItem`'s
  contract; `PlaylistItem`'s name and subtitle clipped hard (`maxLines = 1`, no ellipsis).
- **Held for step 2**, because each is a visible change: merging the duration styles
  (`MonoTabularNumerals` carries labelMedium's 0.5sp tracking; the two detail-row styles do not),
  and the queue's `RowColors`.
- **Unverified suspicion for step 2**: the 64dp rows measure their 48dp trailing targets into 40dp
  of height (the vertical padding caps it), so the ⋮ glyph may draw ~16dp rather than 24dp.
  Read from source — **measure before believing it**.

Installed on the device 2026-09-23 (debug); no COMPARE pass recorded.

### List rows — step 2, merged to `main` (2026-11-14, `219dca6`)

> **Merged 2026-11-14** (`--no-ff`, `219dca6`; test fix `972d979`; CI Main green). Instrumented
> suite device-run on merged `main`: 307/308, then 308/308 after the `SongItemTest` separator fix.
> Device rows from the 2026-10-14 pass: see [[list-row-plan]] §Merge pass. The over-the-cap item
> below is closed (`e69fdbf`). The notes below are as of the 2026-10-11 spike.

One row geometry (60 / 44 / 14), one figure per list (`RowFigure`: duration, plays or year), a
trimmed song menu (Play now gone, album before artist, a per-list Remove), the row states, and
**select mode** everywhere there is a song list — including the queue. Four commits,
`6612a05`..`aacd474`, fast-forwarded onto the branch from `spike/list-row-step2`. Four gates
green, **646 unit**. Plan and measurements: [[list-row-plan]] §Spike and COMPARE results.

- **COMPARE** on the S22 Ultra at 3.5 px/dp: row 60dp, art 44dp, gap 14dp, figure column 44dp,
  ⋮ glyph a 24dp icon (the ~16dp suspicion from step 1 was the padding, now gone), select bar
  inside the mini player's footprint. **Against the plan's numbers, not the boards** — the boards
  are not in the repo as files.
- **Never device-run**: Remove and "Remove from playlist", the `4×` figure with real plays, the
  artist-detail year figure, History in select mode, queue Remove / Add to playlist,
  `SongItemTest` (compiles only). Remove edits synced playlists, so it was left alone on purpose.
- **Open**: the Home select-mode header sits a little low on entry (the overlay's top inset is
  held through its fade); ~~`PlaylistDetailScreen` is 325 lines, `QueueSheet` 427 and
  `QueueSheetSections` 353 — over the cap, unsplit~~ (split, `e69fdbf`). Step 3 (queue rows on the skin) still owns the
  queue's checkbox and ticked ground, which use theme colours.
- **Deviations**: selection is a saveable Compose holder, not a ViewModel field; batch Play next
  on the library lists chains `playNext` (no new repository method); queue Remove has no per-item
  Undo. Details in the plan.

### Now Playing — 2A "cover as ground"

The cover becomes the ground of the screen. The heart was removed here (see the `Rating.FAVORITE`
defect below, which the spike deliberately left untouched — fixed since, see
[[faves-threshold-design]]).

**The song change is a deck, shipped 2026-09-10 (#108, Direction D).** Forward deals the next cover
in over the held one; back peels the held one off to uncover the previous. Only the cover and the
title block move — the seam, the rating row and the transport are fixed structure, and sliding the
seam along with the song was most of why the old transition read as the whole screen lurching.
There is **no crossfade anywhere** in the transition and no element is ever driven by two
animations at once, which is what removed the audit's mechanisms 3 and 4 rather than tuning them.

Three commits: `7c86350` the rebuild, `a262c69` the recomposition fix, `430e2b3` the frame-drought
fix. The last two existed only because it was put on a device, and the second review cycle was
spent on a defect that the source could not show:

- The transition ran from `LaunchedEffect(current?.id)`, dispatched **90–290ms** after the
  composition that introduced the song. For that window the new cover sat composed at
  `translationX = 0` — drawn at rest — and was then snapped out to the edge and dealt back in. A
  cut, then the same cover animating in. The move is staged **during composition** now.
- Of a 300ms deal, **130–290ms had no frames drawn at all**: 97% of the travel never rendered.
  `DECK_MAX_FRAME_STEP_MS` caps how much of its own timeline a transition crosses per drawn frame,
  so a dropped frame steps the card instead of teleporting it.

It also fixed a defect nobody had filed: `syncQueueState` builds the queue in **timeline** order
while Media3 shuffle reorders only auto-advance, so `queue[index + 1]` was not the next track and
the up-next strip — on Now Playing *and* the mini player — named the wrong song whenever shuffle
was on. `PlayerUiState` now carries `nextQueueIndex` / `previousQueueIndex` from
`Player.getNextMediaItemIndex`. Verified on device both ways round.

Gone with the slide: the 3D drag tilt and its four constants, `MotionTokens.SwipeExitFling`, and
`songSlideEnter` / `songSlideExit`. Detail and the disproved hypotheses in
[[now-playing-skip-transition-plan]].

### Mini player — DF1 "the line between now and next"

F's now/next two-band strip carrying D's full-bleed cover; the seek bar is the swatch-filled 3dp
rule *between* the two bands. Full-bleed 80dp cover, 48dp NOW band / 3dp swatch seam / 29dp NEXT
band that opens the queue. No skip-previous. Missing art falls back to the disc.

It moves the mini-player progress indicator **off** the semantic accent and onto the cover's
Palette swatch — a deliberate override of the standing decision that sanctions accent there, taken
to match 2A.

### Queue sheet — B "opaque sectioned sheet"

The translucent `frostedGlassSurface` sheet — the last frosted surface in the app — became an
opaque cover-sampled panel with HISTORY / now-playing / UP-NEXT bands. `syncQueueState()` already
carried played items, so the split is pure UI.

- `QUEUE` / `N UP NEXT · M MIN` header with a `CLEAR` text action.
- Collapsed `HISTORY` band that expands; reorderable `UP NEXT`.
- Accent-free now-playing row on `skin.cell` with a 3dp swatch seek-rule.
- Adds `SongItem.playingTitleUsesAccent` (default `true`; the queue passes `false` to keep accent
  off the player, matching 2A and DF1).
- `QueueSheet.kt` split into `QueueSheet` / `QueueSheetSections` / `QueueSheetHelpers`.

### History tab — "Synthesis"

The same I+H fixed-hero / travelling-seam structure as the detail screens, carried to a library
tab. Shipped 2026-08-29; `HistoryTabScreenContent` and its test were added 2026-08-31 under
DRIFT-5.

### Library grids — GRID-3, one `LibraryTile`

Unified for artists **and** albums: a square, uncropped cover with overflow top-end and play
bottom-end, and the name + subtitle in a caption **below** the art, on the list background.

- **Direction G ("name as ground") was spiked first and dropped at device COMPARE** — type over a
  per-cover contrast-computed scrim proved unreadable over busy or bright covers. Its own artboard
  put both controls at the top corners while the shipped prose put play at the bottom, which is
  what actually collided with the two-line name. Its plan is `superseded`.
- `scrimAlphaForContrast` was removed with it. Kept in `ContrastUtils.kt`: `relativeLuminance`,
  `contrastRatio`, `seamFillForContrast` — still used by the mini-player seam.
- Fluid `GridCells.Fixed(2)` geometry (12dp gutters, per-column 16dp outer margin) fixes the
  right-spine defect.
- `OverlayIconButton` squared **and** its scrim darkened with a white glyph. It was
  `onSurfaceVariant` grey on a 0.45 veil, which read as a rendering artifact on real covers.
- `CircularArtistImage`, `ArtistItem` and `AlbumGridItem` retired.
- A first Gemini-agent pass was reset for not compiling and for rewriting `MiniPlayer.kt` and
  `HistoryTabScreen.kt` well beyond scope; the work was then reworked again after device COMPARE
  rejected Direction G.
- GRID-3 (issue #29) **closed 2026-09-02**: `library-grids-design.md` written (`449dcfb`,
  `status: implemented`) and the grid→detail shared-element transition restored (`bbcde28`) —
  `LibraryTile` gained optional `sharedElementKey` / `sharedTransitionScope` /
  `animatedVisibilityScope` params that `ArtistsTabScreen` and `AlbumsTabScreen` thread through.

### Album disc separator — C, "a band of raised ground" (#123)

`#96` fixed the ordering of a multi-disc album and left its presentation alone, so a correct `09`
followed by `01` read as a numbering bug. Album detail now breaks its tracklist on disc.

- **Direction C over A and B.** A was the library's `LetterHeader` reused literally — what the
  issue itself proposed — and drawn out it puts a 24sp sans word beside the 24sp mono numeral
  column. B put the disc numeral in the 44dp gutter, where a bright `2` reads as track 2. C's
  accepted cost is a **third ground** on a screen composed of two grounds meeting at one seam.
- **Every disc run gets a header, disc 1 included**, so something is pinned while you scroll disc 1
  and the band does not appear from nowhere at the first boundary.
- **The scan is local to `albumdetail`** rather than a generalised `letterRuns` — no other screen
  shows a track numeral, and the four library surfaces riding on letter runs stay clear. The cost
  is that the scan exists twice.
- **`discRuns()` returns an empty list for a single disc**, which selects the pre-existing flat
  branch. "Single-disc albums are unchanged" is therefore structural, and was confirmed by
  measurement: **zero band pixels**, one continuous panel run.
- Measured on device: band **36.0dp** against 36 drawn; label left edge **16.5dp**, the same edge
  as the meta line above it. Note this pass was at **density 600 (384 x 823dp, 3.75px/dp)**, not
  the 450 x 965dp @ 3.2 the earlier album measurements used — the display zoom changed since, so
  the two tables are not directly comparable.
- **What the build exposed that no drawing did**: an album tagged disc 3 and disc 4 with no disc 1
  or 2 — a two-track fragment of a box set. It renders `DISC 3` / `14 Black or White` / `DISC 4`
  and is left alone: renumbering would lie about the tags. Details in
  [[album-disc-separator-design]].

---

### Now Playing widget — E "the stack" (2026-09-14), then F2 "up next" (2026-09-16)

The last surface still wearing the pre-restyle look, and the only one that lives in the *launcher's*
visual context rather than the app's. Plan and canvas: [[widget-plan]], `.design/widget/`.

**What the measurement settled.** Directions A–D all forced a choice between the cover and the title
because they inherited the current code's single row. `dumpsys appwidget` killed that constraint:
YouTube Music sits at byte-identical geometry to ours (394 x 86.29dp) and fits art, title, artist
and five controls, by stacking one text line over a transport row. Width was never the problem.

**Shipped in phases 1–2**: opaque `surfaceContainerHigh` ground, full-bleed 86dp art, a stacked
right column, the artist unweighted so the title absorbs truncation (the album is dropped), square
controls, the TALL 4x2 breakpoint, and the resize range narrowed to 250x80–530x200 — which closes
the two dead zones where no declared size fitted (landscape 1-row at 34.29dp, and any 2-column
placement at ~189dp). `COMPACT`/`EXPANDED` became `STANDARD`/`TALL`; `NowPlayingWidgetSections.kt`
kept only the shared primitives, with `NowPlayingWidgetStandard.kt` / `NowPlayingWidgetTall.kt`
split off under the 300-line cap.

**COMPARE, pass 1 — three findings, all fixed in `fe685e2`:**

- **The transports were bunched at the leading edge.** Three 44dp buttons wrap to 148dp inside the
  276dp column, leaving a third of the widget visibly dead. Glance has no `horizontalArrangement`,
  which the spike read as "centre the group"; weighted `Spacer`s give the edge-to-edge spread the
  artboard actually draws. Fixed at both breakpoints.
- **The artist read as stranded** at the far right. Decision 4 was not at fault — the artist never
  truncates, as intended — the bunched row beneath it was. Spreading the transports anchors the
  trailing edge and the alignment now reads as the column edge it is.
- **Decision 2 is OVERTURNED**, which the plan explicitly recorded it as overturnable for. The
  filled `#FFB2B8` block was the loudest object on the entire home screen, a flat slab among thin
  white glyphs at exactly the 44dp drawn. Play/pause now carries primacy by glyph size (32dp against
  22dp at STANDARD, 40dp against 26dp at TALL) — what both measured neighbours do, and what the
  standing "accent never on player chrome" rule already required of 2A and DF1. `WidgetAccent` /
  `WidgetOnAccent` are deleted.

**Two plan premises the device disproved**, both asserted from source without ever being measured:

- **The corners were never square.** The launcher clips every widget to a rounded outline whatever
  `widget_background.xml` declares, so removing the 16dp radius changed nothing visible. Decision 1
  stands, but its radius half was moot for this surface from the start.
- **The play block was exactly square**: 154x154px at 3.5x density = 44.0 x 44.0dp. Its problem was
  visual weight, not shape.

The lesson generalises past the widget: a claim about how something *renders* has to come from a
capture, not from reading the composable. It cost a wasted design-decision round here.

**Pass 2 — the full audit (2026-09-15)**: ten findings, six fixed, recorded under §Known defects.

**Pass 3 — W3 and W4 (`952248a`, 2026-09-15).** The audit left both open as design decisions; both
are now fixed, and W4 explains W3's budget.

- **W4: `TALL` was unreachable by construction, and had never once rendered.** Glance does not
  choose a responsive size — on API 31+ `ForEachSize` composes one `SizeBox` per declared size and
  the **host** chooses, keeping entries where `ceil(available) + 1 > declared` and falling back to
  the smallest when none fits. "Available" is the `AppWidgetHostView`'s own content box, **not** the
  `appWidgetSizes` figure `dumpsys` prints: measured on the S22 Ultra, 86.29dp advertised is
  **81.14dp real** at 4x1, and 188.57 is 177.71 at 4x2. A probe build rendering `LocalSize.current`
  against a declared `{72, 81, 84, 174, 178, 182}` pinned it exactly. Declared sizes are now what
  each layout *needs* rather than what the cell nominally measures — STANDARD 72dp, TALL 130dp —
  which also makes a 4x2 landscape placement a real STANDARD fit for the first time. STANDARD at
  86dp had not been a fit either; it drew only because it was the smallest entry.
- **W3: a long artist erased the title.** Decision 4 put title and artist on one row with the artist
  unweighted, reasoning it could never be pushed out. Glance compiles that to a `LinearLayout` whose
  unweighted child is measured at `wrap_content` first, so a four-name Korean credit took the whole
  row and the title rendered as a bare `…`. They are now **one joined `Text`** at STANDARD — what
  both measured neighbours do at this size, and a single string cannot collapse a view to a stub,
  since truncation is character-level from the end and the title always leads. The stack survives at
  TALL, in two colours, where there is room for it. Rejected alternatives and their failure modes
  are recorded in [[widget-plan]].
- The freed vertical bought **48dp tap targets**, up from 44dp, closing a measured gap against both
  neighbours (48.00 and 49.43dp). And a standing question closed: Samsung Music's "extra 16dp per
  axis" is **Nova's per-widget Padding setting**, reproduced by toggling it on our own widget — not
  a padding opt-out an app can take.

**Pass 4 — round 2, direction F2 (`e403eb3` decided, `f6c5330` built, 2026-09-16).** The position
indicator was dropped — it is the one element needing continuous updates, which pass 3 had just
confirmed is what makes the widget go stale — so the round-2 canvas existed to answer what fills the
row it freed. **F2, "up next", wins**: it adds no controls, so `WidgetActionCallbacks` is untouched,
and it speaks the mini player's own NEXT vocabulary at the mini player's own type. F1 (shuffle +
repeat) was rejected for filling the last slot and leaving Decision 5's rating star nowhere to land;
F3 (two text lines) for buying its second line by dropping targets back to 44dp. Both drawings are
kept with their reasoning.

- **Two rules now place every row in the family**: transports **cluster** when they share a row and
  **spread** when they own one; the NEXT band **inlines** where the row is wide enough and **stacks**
  where it is not. The nothing-queued fallback is load-bearing rather than tidy — with the cluster
  anchored trailing, dropping the band alone would leave the left third dead, which is pass 1's
  defect mirrored. Text left, controls trailing is `MiniPlayerNowBand`'s own shape, and reading it is
  what fixed the first draft, which put the heaviest object at 37% of the width and gave the column
  two text left edges.
- **The ground is the cover's own swatch**, multiplied down by the *same* recipe Now Playing uses:
  `PANEL_SCALE` and friends are promoted out of private in `NowPlayingSkin.kt` rather than copied, so
  the two surfaces cannot drift for one track. Palette runs in the **updater**, on the bitmap already
  decoded there, never in a composable — Glance composes once per declared size, so quantizing during
  composition would do that work twice per update, which is the shape of A9. A null swatch falls back
  to the theme's neutral surfaces.
- **W11 is fixed**: TALL's cover fills the band's height at `TallArtSize` wide, closing the ~50dp of
  dead ground down its middle that had been there since the breakpoint first rendered. It costs the
  second decode size the finding predicted, so both sizes are pre-warmed.
- **Phase 4 is built** — the empty state finally offers a Play. It was gated on C14, C14 is W2, and
  W2 was fixed 2026-09-15, so a cold play resumes where you left off instead of restarting at item 0.
  Phase 3 (the rating slot) was blocked on #97, **fixed 2026-09-26** — see [[faves-threshold-design]].
  Phase 3 itself is not built; #97 only removed the blocker.
- `WidgetSkin.kt` is its own file: the sampled ground pushed `Sections` against the 300-line cap, and
  pure colour derivation is a real seam — reachable from a JVM test, which `WidgetSkinTest` uses.
- Verified on device in the same session: the sampled ground is warm brown `#251611` under a red
  cover and the neutral `#201F1F` under two low-saturation ones — the fallback working rather than
  failing — and a widget skip moved the track **and** the NEXT band together.

**The widget going stale — one symptom, two bugs.** Reported twice, as "I changed song in the app
and the widget doesn't show it" and "I changed song and it didn't work".

- **Ordering (`b5e0466`, 2026-09-15).** `updateWidget()` did `serviceScope.launch` per player
  callback, and a single track change fires two or three of those — each writing DataStore, decoding
  art and driving a full Glance recomposition, with **no ordering between them**, so whichever
  finished *last* won regardless of which described the newest state. Measured: 8 skips produced ~15
  concurrent recompositions of one widget, and the widget was caught showing a Play glyph while the
  session was PLAYING — which also makes the button lie, since the next tap calls pause. Callbacks
  now capture one coherent `WidgetSnapshot` **on the player's thread** and `trySend` it to a
  **conflated** channel drained by a single consumer started in `onCreate`. Serial, latest-wins:
  these are snapshots of one current state rather than events, so dropping a superseded one is the
  point. Verified on device: 10 skips then 6 pause/play cycles matched every time, and 6 skips cost
  2 recompositions instead of ~12. **This is also the real #133** — see §Newly surfaced.
- **Latency (W12, `9758d85`, 2026-09-16).** The symptom survived the ordering fix, because it was
  never the same bug: nothing was being lost, the update was just **slow** — which is exactly why the
  widget was always correct by the time you tapped it. Measured on one track change: art decode +
  Palette 181ms, DataStore 51ms, `updateAll` 156ms, and **nothing visible until the last of them
  finished**; 1.15s end to end. `updateAll` is expensive because `SizeMode.Responsive` makes Glance
  compose **every** declared size and serialise a bitmap for each, and round 2's grown cover made the
  art work heavier — two decodes now, one at 170dp (595px, ~1.4MB), a bitmap the build spec had
  flagged "verify before shipping" and which was never verified until the user reported the lag. The
  update is now **two phases**: phase 1 writes only what is already in hand (title, artist, next,
  isPlaying) and calls `updateAll` immediately, deliberately leaving the **old** art URI in place so
  `AlbumArt` cannot miss its cache and decode on Glance's composition thread — the exact path A9
  exists to keep clear; phase 2 decodes, quantizes, then writes art URI and swatch and updates again.
  Phase 2 is skipped entirely when the cover has not changed (a pause, a resume, a queue edit, a
  shuffle toggle), which used to pay for a decode it never needed. Measured after: text visible at
  **220–285ms** against ~476ms, cover following at ~490–570ms. Not eliminated — halved.
- **What the neighbours actually do, measured rather than assumed.** Samsung Music is **not** on a
  lighter framework: it uses Glance too (`dat=glance-action:/…`, and it logs
  `SMUSIC-AppWidget: UseCase updateAll`), and it lands ~172ms against our 220–285ms. The same order,
  not a different league. It simply does **less per update** — no Palette, one small cover, almost
  certainly one declared size. The difference is appetite, not craft, and the appetite is round 2's
  sampled ground and grown cover.
- **The two remaining levers fix different halves**, which were conflated once already: text latency
  is now DataStore + Glance composing **two** declared sizes, cut only by dropping TALL or shrinking
  `TallArtSize`; cover latency is Palette, and its fix is a **Room-backed swatch store** — scoped
  against the `ArtistImage` precedent in [[widget-plan]], **not built**, and it does **not** touch
  the text lag. Today two independent swatch caches exist (`CoverSwatchCache` and
  `WidgetArtCache.swatchOf`), both memory-only, both lost on process death.

**Still outstanding** (see Open gates): the whole of round 2's COMPARE — **F2's empty state and TALL
in either state have never been seen on device**, only built — plus the landscape dead-zone check
(Nova keeps this home screen portrait, W10) and the **A9 jank re-measurement**, owed twice over now
that there are two decode sizes. The filled play block reads **loud** at 48dp against the sampled
ground, which is the same weight objection pass 1 raised against the accent version, in a quieter
colour; it is a colour swap away from bare glyphs if the next pass agrees. Phase 3 (the rating slot)
was blocked on #97, fixed 2026-09-26 (see [[faves-threshold-design]]); Phase 3 itself is unbuilt.

---

## Shared-primitive extraction

Being worked down deliberately.

- `ContrastUtils.kt` extracted from `MiniPlayer.kt` — `relativeLuminance`, `contrastRatio`,
  `seamFillForContrast`.
- `rememberCoverSwatch` is shared by Now Playing, the mini player, the queue sheet and the library
  grids.
- **DEBT-2 (issue #36) merged to `main`** — 3 code commits (`546b22f`…`52b90fe`) plus docs
  `23523c5`:
  - a shared `ui/components/LetterHeader` that owns the 16dp spine (both library grids reworked to
    carry their tile margin per-column, so a full-span header no longer double-insets);
  - the seam constants (fractions, block/corner dims, scrim alpha) moved into `DetailSeam.kt` and
    pinned by `DetailSeamConstantsTest`;
  - the four `*GroundFallback` copies unified into `ui/shared/EmptyNameGround` (History passes
    `survivingBandFraction = null`, having no seam over its hero).
- **Remaining known duplication**: `rotationYFor` in `HistoryHeroGround.kt` and
  `PlaylistCollageGround.kt`.

---

## Open gates and follow-ups

| Item | What is open |
|------|--------------|
| History tab | COMPARE-against-the-drawing pass never device-run — now also covers the #72 grid migration (Albums/Artists facets on `LibraryGrid`, 12dp row gap). **Blocked, and now known to be blocked**: attempted 2026-09-20 and abandoned before driving the device, because DRIFT-5 means there is no artboard on disk to compare against. Fix DRIFT-5 first. |
| DEBT-2 | **Grid COMPARE done 2026-09-20.** Both tabs measured pixel-exact at 3.5px/dp and identical: 56px / 56px / 42px = **16.0dp spine, 16.0dp end margin, 12.0dp gutter**, matching `Spacing.lg` / `Spacing.md`. The per-column inset fix holds; no drift. Residual: only **one of the four coverless grounds** was confirmed (the playlist one, which matches its contract). The other three and the History hero were not reached — a heavily-synced library has too little art-less content to hit them on demand. |
| DRIFT-5 | `.design/history/Synthesis.dc.html` still to be committed — no on-disk or in-git copy exists, so it needs a manual export from canvas artifact `eae2940e`, then one `git add`. Design doc and instrumented test are both done. |
| GRID-5 (#41) | **Closed 2026-09-20.** "1989" (a landscape polaroid cover) renders uncropped in the Albums grid, letterboxed top and bottom by the flat tile background, square tile bounds intact, caption below the art on the list background. Matches GRID-3. |
| B1/B2 (#91/#92) | **Done** — PR #121. Offline gates + data-layer instrumented suite device-run green, #92 measured, `MIGRATION_9_10` verified lossless. Residual: #91 manual acceptance walkthrough (delete/move a file, visual QA) and a Compose-**screen** instrumented re-run (a locked keyguard blocked it). See [[library-reconciliation-design]]. |
| STA-01 (#50) | Rotation **verified**; split-screen with the player expanded still untested |
| #93 — library hygiene | **Landed 2026-09-26** (`8419c39`, pushed 2026-09-27), superseding the "#93 vs #158" gate opened 2026-09-23. Rebuilt on `main` as `feat/93-library-hygiene-v2` rather than renumbered: one `MIGRATION_11_12` straight to the final shape, every view from a `const val` through `createViewSql()`, #158's summary views moved onto `songs_resolved`, albums grouped on `(album, albumArtist)`. **#146–#153 closed**, plus four unfiled findings (N1–N4). Decisions (all put to the human 2026-09-26): two clocks (`hiddenModifiedAt`, `overrideModifiedAt`), dirty-group merge writes, alias chains flattened with the **newest merge winning a cycle**, a separate `SongSyncDao` so sync reads raw rows only, S6 kept out. Both files over the cap were split before merge (`HygieneSync`, `LibrarySummaryDao`; `SyncOrchestrator.kt` and `SongDao.kt` 294 each). **Device-verified 2026-09-26**: the instrumented suite on the branch, 271/272 (the one failure `MiniPlayerBarTest`, below), and the **upgrade install on real data** — v11 → v12, 1,330 songs / 725 plays / 1,096 playlist entries / 2,577 history rows intact, Albums grid **465 → 436**. **Still owed**: the two-device pass (hide / un-hide, tag edit and clear, converging merges; joins #127 / #94 box 1), release-build timing of the Albums/Artists grid queries, and a check of the dev Firestore account for leftovers from the old `feat/93` / `quarantine/93` builds. The old `feat/93-library-hygiene` branch was deleted 2026-09-27, local and `origin` (tip `d421279`), as the plan intended once v2 merged; the blockers plan records what it held. See [[library-hygiene-design]]. |
| #131 — play counting | **Code landed 2026-09-26** (`0180ed1`): counting moved from `PlayerRepositoryImpl`'s tick into `service/PlayCountTracker.kt` — a listener on the service's player, one writer, the stateless "armed" rule so a restore past the threshold does not re-count. Decisions: restart does not re-count, position-crossing (not listened time), no persisted "counted" marker. **Issue open for device acceptance**: app open; Activity swiped away (check pre-fix `main` counted +0 there first — G4's fix likely undid the swipe-away count seen 2026-09-11); a no-Activity start from Bluetooth / widget / Auto; resume past the threshold after process death (+1 total); repeat-one (+2); skip-back (+0); History. See [[play-count-in-service-design]]. |
| #122 — `MiniPlayerBarTest` | **Its fix had never run.** `@JvmStatic @ClassRule` compiled to a private static field, so JUnit rejected the whole class ("must be public") and none of its 33 tests executed — on CI or anywhere. Fixed `88df8b0` (`@JvmField`); 33/33 on device 2026-09-26, animation scales restored after. **Stays open** until a few clean runs, ideally on CI once billing is fixed. |
| #159 / #160 / #162 / #163 | **Found 2026-09-27.** #159 (detail-seam scaffold) and #160 (display locale) landed in full in `8378fd9`, merged 2026-09-23 through `integration/audit-refactors`, and #162's consolidation landed in `b624be2` / `2696e2f`. All three issues were still open. Verified against `77a3c28` with the four gates green (586 tests); #159/#160 still to be closed on GitHub. #160's optional `locales_config.xml` was never done. Unmerged: `refactor/162-widget-transports` (`c1a9f8c`) moves `Transports` / `TransportSpacing` into `NowPlayingWidgetTransports.kt`, which takes `NowPlayingWidgetSections.kt` from 309 back to 232. It still owes the both-sizes widget check on a release build. **#163 / #164 merged 2026-09-27** (`78f3c44`, `--no-ff`, three commits). #164's cause was not the issue's Binder theory: the session held all 1,330 items. The current track sat at a random point in Media3's shuffle order, and with repeat off playback ends at the order's end, so 615 of 1,330 were left after shuffle-playing the library. Every shuffle run now starts at the playing track: `service/ShuffleReshuffler.kt` applies it on the shuffle-on edge and on a queue replace, `data/ShuffleDealer.kt` has the app deal the order and show it at once, and the service applies the same order in-process. That hides ~300ms of `MediaController` masking, when the count read 178 before 1,329. `playSongs` is now one `setMediaItems`. Device-verified on a release build: shuffle-play, toggle and cold restore all read 1,329 from the first update, and a skip lands on the NEXT shown. +22 tests (608). **Still owed**: a listen for an audible hitch when shuffle turns back on. `PlaybackService.kt` is now 350, over the cap with no recorded decision. |
| #129 — album identity | **Code-complete 2026-09-28 on `fix/129-album-key`** (four commits, `55293fe`..`1cb3e5a`, **not merged**). #93's regrouping had fixed the grid; the defect left was `albumId` as the album's identity above the DAO, so a tile showing "6 songs" played 2 and read idle while its own track played. Now an `AlbumKey` (the resolved `(album, albumArtist)`) everywhere: the nav route (query args), tile play / queue / add-to-playlist, the now-playing indicator, artist detail's rows, History's recent albums (regrouped, `artist` = `albumArtist`) and Android Auto (keyed node ids, legacy `[album]<id>` still resolved). Grid and list item keys use the key's string form, since `Album.id` is not unique and a lazy grid throws on a repeat. No schema change. +13 unit (621), +5 instrumented. **Instrumented suite device-run 2026-09-28 on the branch: 309/309** on the S22 Ultra. It ran without a backup at the human's call. **§ (c) dump run 2026-09-28** on the 2026-09-27 backup (the phone has a non-debuggable release build): the album is one 6-song tile; no compilations or `<unknown>` over-merges; **3 case splits**, filed as **#168**, one of which (*Modern Vampires Of/of The City*) makes two tiles share an `id`, a latent duplicate-key crash on `main` that this branch removes. **Device walkthrough passed 2026-09-28**, all six checks (one 6-song tile, disc order in detail and queue, the tile pausing rather than restarting under a non-lowest id, artist-row duration 27:40, History showing the album once). The library survived the uninstall, most likely through Android's auto-backup restore. **Still owed**: merge and close #129. #91's "no album appears twice" waits on #168. See [[duplicate-albums-plan]]. |
| `PlaybackService.kt` line cap | **339 lines** (was 333 before #131's +6), over the 300 cap with no recorded decision. `LibraryViewModel.kt` (349, #135) likewise. |
| Tab-row spike | **Landed 2026-09-23** (`b10af88`..`d3c106e`, seven commits, linear — the `--no-ff` merge was flattened by a rebase onto #140 before push), after three release-build swipe rounds. Round 1 found the row's end stop moving with the active label's width, so faves slid back and forth across the last five tabs (16.0 / 12.2 / 7.4 / 11.8 / 4.4dp, modelled) — fixed by a trailing compensation that holds the content width constant, with the scroll computed from measured unscaled widths instead of last frame's bounds; labels now scale about their vertical centre, not the box bottom (the baseline see-sawed). Round 2 tried an **always-centred** active tab — preferred to the left-pinned spine. Round 3, **accepted**: centred with **give** — an 80dp end inset (`TAB_ROW_END_INSET`) clamps the centring, so songs/albums/artists sit centred, faves 16dp short, and history/playlists settle ~83/74dp toward their own ends. The centring-to-clamp hand-off is a hard stop, not eased; accepted as is. **Residual**: the swipe was judged by feel only, not measured; the baseline profile still lists the two deleted motion tokens until the next regeneration. |
| PRM (scope) | `PermissionScreen` (was `util/PermissionHandler`, moved to `ui/permission/` 2026-09-23, #161) wraps only `HomeScreen`, so detail screens render Room-cached library data with the permission revoked — pre-existing, not PRM-01 |
| WID-01 (#71) | Deep link landed (see below); tapping the widget body / media notification must be device-verified to actually expand Now Playing. **The accent design question is CLOSED** — settled 2026-09-14 by the widget COMPARE in favour of accent off the transport; see below. |
| Widget F2 (round 2) | **CLOSED 2026-09-21.** COMPARE pass 6 (2026-09-20, release build) put the empty state on a screen — the last surface in the effort never seen — via the remove-and-re-add route, and the human accepted it. W13's fix re-verified on release. One caveat recorded rather than smoothed over: the empty state was only ever captured at **218dp**, under its own 250dp minimum, because Nova kept reinterpreting resize drags; its subtitle read truncated there, which may be an artefact of the undersized box. STANDARD and TALL empty remain unseen but are **not gating**. See [[widget-plan]] pass 6. |
| #126 / #130 | **Half verified 2026-09-20.** Confirmed on device: back from album, artist and playlist detail each returns to the originating tab with scroll position (3/3), and kill-and-relaunch reopens on the last tab. **Not verified, and not to be read as green**: the #130 repro did not reproduce in two valid attempts, and the instant-relabel check was inconclusive — `adb input tap` sequencing and a ~300–600ms screencap round trip are both coarser than the interaction being tested, so neither is evidence of a fix. These two want a human thumb, not another automated pass. |

### WID-01 — accent on the widget transport: DECIDED 2026-09-14

Now Playing 2A and mini-player DF1 deliberately took the semantic accent **off** the transport
controls, while the widget's play/pause kept a coloured block — first `BrandAccent`, then (through
Direction E phase 1) the semantic `#FFB2B8`. The question was whether to bring the widget in line
with 2A/DF1 or keep the filled play button as a deliberate widget-only exception.

**Settled in favour of the first option, on the rendered surface rather than in the abstract.**
Direction E phase 1 shipped the exception — the plan argued the widget is a detail-screen-like
surface entitled to accent on its single primary action — and the first device COMPARE showed it
was the loudest thing on the home screen. Play/pause is now a bare glyph, larger than its
neighbours, on the same transparent ground as previous/next. The widget no longer diverges from
the in-app players, and `WidgetAccent` / `WidgetOnAccent` are gone from the tree.

Worth keeping for the next surface that raises this: the argument *for* the exception was
perfectly reasonable on paper and survived a written plan and a review. What settled it was looking
at it next to Samsung Music and YouTube Music on a real home screen.

**The instrumented gate is closed.** 187/187 device-run green on the S22 Ultra / Android 16
(2026-09-03, 230s), which retires the four separate "never device-run" rows this table used to
carry for Now Playing 2A, the queue sheet, the mini player's DRIFT-4 cases and the suite as a
whole. `HistoryTabScreenContentTest` — deliberately un-tracked for hanging `waitForIdle()` on
`HistoryHeroGround` — is back in the suite and passes 5/5.

**The manual acceptance pass ran on 2026-09-03** (S22 Ultra / Android 16, driven over adb). All
three fixes behave as intended:

- **QUE-01 (#45)** — two copies of one track render as two rows with no crash; swiping the *first*
  of two identical rows took the count 296 → 295 and left the *other* copy in place, which is the
  case that mattered (pre-fix, `removeFromQueue` matched the first media item with that song id,
  so removing either copy removed the first); drag-reorder moved the dragged row and left the
  count and total duration unchanged.
- **STA-01 (#50)** — rotating to landscape with the player expanded left it expanded, and the
  portrait round trip restored the correct geometry. Split-screen was not exercised.
- **PRM-01 (#53)** — with the app backgrounded and `READ_MEDIA_AUDIO` revoked, returning to Home
  re-checked on resume and raised the system dialog over an empty content area: no stale library,
  and no prompt UI flashing behind the dialog. Re-granting restored the library without a restart.

Two things the pass turned up that are **not** regressions from this batch:

1. `PermissionHandler` is mounted inside `HomeScreen`, not above the `NavGraph`. Navigate to album
   detail, revoke the permission, and the screen keeps rendering its Room-cached track list — the
   gate never applies there. Worth its own issue.
2. Now Playing has no landscape layout. Expanded and rotated, the cover overflows and no transport
   control is reachable. Previously invisible because rotation collapsed the sheet; STA-01 makes it
   reachable.

Driving this by adb has two traps worth recording: a horizontal swipe starting near the right edge
is eaten by the system back gesture (it closes the sheet instead of dismissing the row), and
swipe-to-dismiss needs a slow drag — `input swipe` under ~500ms reads as a fling and does nothing.
Note also that `connectedAndroidTest` uninstalls the app, so a fresh install and permission grant
is needed before any manual pass.

**GRID-4 (#40) is closed** (`9247959`, 2026-09-03) — `LibraryTile`'s `MoreVert`
`OverlayIconButton` drew unconditionally, so a null `menuContent` left a live-looking 48dp tap
target in the cover's top-end corner that set `menuExpanded` with no `DropdownMenu` behind it (a
latent bug — all four callers pass `menuContent`, so it was never on screen). The button is now
gated on `menuContent != null`, and the button + menu moved into a private `TileOverflowMenu` that
owns the `expanded` state, clearing the `var menuExpanded` that sat wedged between the `AsyncImage`
and the overlay `Box`. `LibraryTileTest` gained two cases — the null path draws no button, the
non-null path opens the menu and fires an item — bringing it to 10, all device-run on the S22
Ultra / Android 16. Four offline gates green. The DEBT-2 caption-padding note in the issue was left
as-is: spine alignment is deliberately the caller's job.

**GRID-6 (#42) is closed** (2026-09-02) — the grid scaffold copy-pasted into `ArtistsTabScreen`
and `AlbumsTabScreen` (fixed columns, 12dp gutters, `MiniPlayerPeek` pad, sticky `LetterHeader`
runs + empty-to-flat fallback, per-column 16dp spine inset, the `"letter_header"` content type —
~60 lines each) moved into a shared `ui/components/LibraryGrid.kt`: a `LibraryGrid(items,
itemKey, letterRuns) { item, tileModifier -> … }` composable plus `LibraryEmptyState` and the
`artistTileSubtitle` / `albumTileSubtitle` builders. Each tab keeps only its `tile` body and its
`rememberXLetterRuns` mapping. `GRID_COLUMNS = 2` is now one constant (`index % 2` and the spine
inset both read it). Both "also seen" items folded in: the hand-concatenated `pluralStringResource`
subtitles (Artists, Albums **and** both History facets) now call the shared builders, and
`ArtistsTabScreen`'s per-tile `songs.filter { it.artist == … }` (O(artists × songs)) is replaced
by `LibraryUiState.Loaded.songsByArtist`, a `by lazy` `groupBy` built once from the same filtered
`songs`. 324 unit tests unchanged; four offline gates green. `LibraryTileTest` is now device-run
(GRID-4, 2026-09-03); the grid COMPARE on both tabs remains the standing post-merge gate.
`HistoryTabScreen`'s own per-tile `artistSongs.filter` was left as-is — different, bounded
(recent-only) list.

**#72 duplication sweep — part 4 (History) is now closed** — this was the one part deferred at
the 5/6 merge (`00e9f16`): `LibraryGrid` owned its `LazyVerticalGrid` with no hoistable scroll
state, which History's travelling seam needs (`canCollapseFurther = { state.canScrollForward }`,
plus per-facet scroll retention). `LibraryGrid` gained two params — `state: LazyGridState =
rememberLazyGridState()` and `isPlayerVisible: Boolean = true` (the latter finally names the
value `TODO(#46)` asked for; the two library tabs keep the `true` default, History passes the
real `currentSongId != null`). The `historyAlbumsItems` / `historyArtistsItems` `LazyListScope`
extensions and both `recentX.chunked(2)` literals are gone, replaced by `HistoryAlbumsGrid` /
`HistoryArtistsGrid` — thin `@Composable` wrappers over `LibraryGrid`. The Songs facet stays a
`LazyColumn` (single-column list, not a grid). One intended visual delta: History's row gap goes
8dp → the canonical 12dp gutter, and the 4dp under-header gap disappears; horizontal geometry is
byte-identical (tile width is `viewport/2 − 22dp` both ways). `HistoryTabScreenContentTest`
gained one case (a 3-album facet flows into a second grid row with no dropped tile); four offline
gates green. **Device COMPARE against `.design/history/Synthesis.dc.html` still pending** — see
Open gates.

**GRID-5 (#41) is closed** (`001f498`, 2026-09-02) — `ContentScale.Crop` centre-cropped non-square
art, contradicting the "square, uncropped cover" the GRID-3 docs promised. Now `ContentScale.Fit`;
non-square art letterboxes onto the cover Box's existing `surfaceContainer` ground. The KDoc and
`library-grids-design.md` were reconciled to match. Four offline gates green. Not yet device-run:
a COMPARE of a non-square cover in the Albums/Artists grid — no test can see `contentScale`.

**PARAMS (#77) is closed** — the Compose audit's VIS-60/VIS-61 finding: `HomeScreenContent` took
**31 parameters** (18 callbacks), against the style guide's "Single Event Handler" rule, and
`HomeScreen.kt` was 372 lines. Now a `HomeUiState` + `sealed interface HomeEvent` (following
`PlayerEvent` / `SettingsEvent`) collapse it to **6 parameters**; `handleHomeEvent`
(`HomeEventHandler.kt`) is the one `when` that routes each event to the four activity-scoped
ViewModels — the album/artist "filter the library by id, order by track, play" bodies moved into
it verbatim, no `HomeViewModel` introduced. `HomeScreen.kt` is **237 lines**. Same pass unifies
the six tabs the other way DRIFT-5 could have gone: instead of adding thin `*TabScreen`
forwarders to Albums/Artists/Favorite, the existing ones on Songs/History were **deleted** too —
`HomeScreenPager` now unwraps `LibraryUiState.Loaded` / `MetadataUiState.Loaded` into the pure
`*TabScreenContent` composables at the call site. Only `PlaylistsTabScreen` keeps a wrapper (it
owns a `PlaylistViewModel`). `LibraryScreenTest` rebuilt against the new signature; four offline
gates green. No behaviour change — device COMPARE not required, but a tab-by-tab smoke of
play / sort / search / overflow is the standing post-merge check.

The instrumented suite is **not** fully device-run post-merge — component runs only.

---

## Tests

**586 unit tests passing** on `main`, measured 2026-09-26 from the `testDebugUnitTest` result XML
of the merged tree (586 tests, 0 failures; local — no CI has run since 2026-09-21). **510 → 586** is
three merges: **+16** #131 (`PlayCountPolicyTest` 9, `PlayCountTrackerTest` 7 — the counting logic's
first tests; `PositionPersistTest` had been cited as covering it and never asserted on it), **+5**
#97 (below), **+55** #93 (the hygiene repository, resolver, orchestrator and normaliser suites).

**Instrumented: 305.** The whole suite was **device-run 2026-09-26** on the #93 branch (the
daily-driver phone, SM-S908B): **271/272**, every #93 view, DAO, migration and reconciler test
passing on their first ever run (`SongsResolvedViewTest` 19, `LibrarySummaryDaoTest` 15,
`SongOverrideDaoTest` 5, `ArtistAliasDaoTest` 5, `SongSyncDaoTest` 4, `migration11To12`). The one
failure was `MiniPlayerBarTest`'s `initializationError` — its 33 tests had never run since #122
(see Open gates); fixed and 33/33 on its own. **The full suite has not been re-run on merged
`main`.** Note: `connectedAndroidTest` **uninstalls the app**, and the test phone is the daily
driver — its data was backed up and restored around the run (`C:\Users\ishim\SyncPlayer-backups\`);
a single class can be run with `adb shell am instrument -w -e class …` without the uninstall.

Before the merges: **515 unit tests passing** on `fix/97-faves-threshold`, measured 2026-09-26 from the
`testDebugUnitTest` result XML (515 tests, 0 failures). **510 → 515** is B4/#97: `RatingTest`
(4 cases, over `Rating.isInFaves` at the default threshold and a non-default one) and
`SongRepositoryImplTest` (1 case, that `getFavoriteSongs()` asks the DAO for
`Rating.FAVES_THRESHOLD.value`). Before that, **510** on `main`, measured 2026-09-23 from the
`testDebugUnitTest` result XML (510 tests, 0 failures) after the merge pass. **507 → 510** is
`SyncPlayerDatabaseMigrationSqlTest`, which drives the real `MIGRATION_10_11` and pins its view SQL
against Room's generated `onValidateSchema` text — so it also re-proved itself against Room 2.8.5
when #139 came in.

Previously: **502 unit tests passing** on `main`, measured 2026-09-17 from the `testDebugUnitTest` result XML
(502 tests, 0 failures) and confirmed by the branch's CI before the merge. `main` stood at **460**
until `de14885`; the +42 is all widget work, in three steps: the audit **460 → 493** (`d831006` —
`SavedPlaybackSessionReaderTest`, `SavedPlaybackSessionWriterTest`, `PlaybackResumptionTest`,
`WidgetPlaybackCommandHandlerTest`, `WidgetArtCacheMissTest`; its commit message says "433 → 493"
against the stale figure, so its real delta is **+33**, not +60), then **493 → 497** (`952248a`,
`WidgetHeadlineTest`, over the pure `joinTitleAndArtist`), then **497 → 502** (`f6c5330`,
`WidgetSkinTest`, over the swatch derivation — the sampled ground was split into `WidgetSkin.kt`
partly *because* pure colour derivation is reachable from a JVM test). The two fixes that carry no
tests are the widget-update ones (`b5e0466`, `9758d85`): both are service-thread ordering and
timing, verified by device measurement. Before all of that, this file carried **433** — a floor set
by #94 and never moved as work landed on top of it. The **+27** is the G4/#134 and A10/#128 worktree merge (`75e23c9`, carrying
`f574669` / `7ec8fb3` / `3a1afc8` / `d420e0c`) plus A9's ported widget tests (`27bf771` —
`NowPlayingWidgetHelpersTest`, `WidgetArtCacheTest`). The widget refinement itself added none: a
Glance restyle reaches no semantics tree, so no test in the suite can see it — the same blind spot
CLAUDE.md records for restyles generally. (404 → 433 was **+29** from #94: `SyncWorkRunnerTest`, `SyncWorkResultTest`,
`LibraryScanGateTest`, and a rewritten `SyncOrchestratorTest` now built on the existing
`FakeDataStore` instead of a mockk'd `SharedPreferences`) and the instrumented suite compiling,
verified with
`assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest`. The reconciliation
(#91/#92) **data-layer** instrumented tests were device-run green on the S22 Ultra / Android 16,
2026-09-08 — `LibraryReconcilerTest` 23/23, `SongDaoTest` 41/41, `SyncPlayerDatabaseMigrationTest`
2/2 (incl. `migration9To10`), plus `PlaylistDao` / `ListeningHistoryDao` / `QueueDao`. A full
`connectedAndroidTest` in the same session had 24 Compose-**screen** tests fail on
`"Activity did not launch"` — the device keyguard was locked, unrelated to the change (other
screen suites passed); pending a re-run with the device unlocked.

*2026-09-26: the last green CI Main was 2026-09-18. On 2026-09-20 `instrumented-tests` failed
(cause not checked), and since 2026-09-21 no CI job has started at all (billing — see Now). Treat
the line below as that date's number, not the suite's current health.*

**The instrumented suite is 262 tests, and it is green on CI as of 2026-09-17** (run
35213827100, on the `CI Main` AVD: api 34 / google_apis / x86_64). That number replaces the
**187/187 of 2026-09-03** this file quoted as the suite's health for two weeks — a *device*
run, which is exactly why nobody saw what follows.

**CI's emulator job had been red for eight consecutive runs**, 2026-09-09 to 2026-09-17,
always the same 13 failures, while `build-and-test` and `release-apk` stayed green. It was
green on run 34330446325 (2026-09-09) and red on the very next one. Eleven of the thirteen
were a **#108 regression in the fixtures, not in the app**: the mini player reads its NEXT
title from `PlayerUiState.nextQueueIndex` rather than `currentQueueIndex + 1` so shuffle
cannot make it name the wrong track, that field defaults to `-1`, and **no fixture in the
tree ever set it** — so every "queued" fixture rendered the *degraded* bar: `hasNext` false,
no NEXT band in the semantics tree, and a 77dp solo NOW band where the test asserts 48
(48 + 29 = 77, the two bands summed). The other two are the #123 disc tests, which had
**never** been green on CI: the tracklist is a `LazyColumn` under a tall hero, so rows far
enough down are never composed on a shorter viewport, and they passed only on the S22's
3088px screen. Fixed test-side in `de14885`'s successor (3 files, +37 lines, no production
code, no assertion weakened); the disc tests now reach their rows through the list's own
scroll action rather than a production test tag.

**Two process lessons, both worth more than the fix.** A *device* number cannot stand in for
CI's health — it is the wrong environment and it ages silently. And the emulator job lived
only in `ci-main.yml`, triggered only by a push to `main`, so it could not be observed until
after the merge that broke it; `workflow_dispatch` was added so it can be run on demand.

| Delta | Source |
|-------|--------|
| unit 402→404 | Home pivot / pager single source of truth (#126, #130): `LibraryViewModelSavedStateTest` +2 — `selectTab` on the already-selected tab writes nothing, and `selectedTab` stays `null` until the persisted ordinal has been read. `LibraryScreenTest` is unchanged in count but its six cases now say which tab they mean with a `pagerState` rather than a `selectedTab` |
| unit 395→402, instr. +3 | Album disc separator (#123): `DiscRunsTest` +7 (new — empty, single disc, two runs, a one-track third disc, four runs tiling the list, a disc recurring after another, and runs addressing the right songs) and `AlbumDetailScreenContentTest` +3 (headers present on a multi-disc album, absent on a single-disc one, and a tap after a disc boundary passing the right index). **The first restyle the suite can actually see** — the header is a `Text`, so it reaches semantics where an icon never would |
| unit 375→384, instr. +27 | Library reconciliation (#91/#92): `LibraryReconcilerTest` +23 and `ListeningHistoryDaoTest` +4 (both new, instrumented), `SongDaoTest` +14/−2, `PlaylistDaoTest` +3, `SyncPlayerDatabaseMigrationTest` +1, plus `SongAudioMetadataEqualsTest` +4 and `SongRelinkKeyTest` +5 (unit). The two removals are `upsertSongs_*`, deleted with the method |
| 324→342 | The 2026-09-03 audit batch, +18 across five branches: `PlayerSheetStateTest` +9 (STA-01, incl. 2 restore-path cases), `PlaylistViewModelTest` +3 (IX-01), `QueueItemTest` +3 (QUE-01), `PermissionHandlerTest` +2 (PRM-01, the `findActivity()` walk), `DetailSeamStateTest` +1 (VIS-47, the stale-gate regression) |
| 318→324 | `ContrastUtilsTest` — `relativeLuminance` / `contrastRatio` / `seamFillForContrast` cases moved out of `MiniPlayer.kt`. `scrimAlphaForContrast` and its 4 cases were added for Direction G's scrim, then removed with it |
| 315→318 | Three DRIFT-5 assertions in `HistoryHeroGroundTest` pinning the hero-mosaic cell fractions against `Synthesis.dc.html` — lead-cell width divide 0.600, A:BC width ratio 1.500, the two stacked cells summing to the full hero height |
| 313→315 | Two DRIFT-4 assertions in `DetailSeamConstantsTest` — the pinned action block clears 48dp in every state, and its bottom still lands on the seam |
| 310→313 | `DetailSeamConstantsTest`'s original three assertions pinning the shared seam fractions and `GROUND_SURVIVING_BAND_FRACTION` |
| 307→310 | `SongMediaItemTest` — the DEF-2 `toMediaItem` / `toSong` round trip |
| 297→307 | `QueueSheetHelpersTest` — `upNextTotalMillis` / `upNextHasUnknownDuration` / `queueMinutes` |

**Instrumented — 187/187, the whole suite device-run in one pass** (2026-09-03). Previously this
list tracked which spike had managed a device run; that bookkeeping is retired, because the answer
is now "all of them". Per class:

| Class | Cases | | Class | Cases |
|-------|-------|--|-------|-------|
| `MiniPlayerBarTest` | 33 | | `PlaylistDetailScreenContentTest` | 7 |
| `SongDaoTest` | 28 | | `LibraryStatusLineContentTest` | 7 |
| `NowPlayingScreenContentTest` | 22 | | `LibraryStripTest` | 6 |
| `PlaylistDaoTest` | 21 | | `ArtistDetailScreenContentTest` | 6 |
| `SongItemTest` | 13 | | `LibraryScreenTest` | 5 |
| `SettingsScreenContentTest` | 10 | | `HistoryTabScreenContentTest` | 5 |
| `LibraryTileTest` | 10 | | `SongMediaItemInstrumentedTest` | 5 |
| `AlbumDetailScreenContentTest` | 4 | | `QueueDaoTest` | 5 |

Two entries worth calling out:

- `HistoryTabScreenContentTest` is **no longer un-tracked**. The `waitForIdle()` hang on
  `HistoryHeroGround`'s animation was fixed in `206012e` and it now passes 5/5 as part of the gate.
- `QueueDaoTest` is new with QUE-01 and is what pins the fix: two queue rows sharing one `songId`
  persist and delete independently.

**A locked or dozing device fails ~110 of these, not 0.** Every Compose class throws
`IllegalStateException: No compose hierarchies found in the app` while the DAO classes still pass,
which reads like a mass regression and is not one. Before a run: `adb shell input keyevent
KEYCODE_WAKEUP`, `adb shell svc power stayon usb`, and confirm `isKeyguardShowing=false` in
`adb shell dumpsys window`. This device is secure-locked, so `wm dismiss-keyguard` will not clear
it — it needs a physical unlock.

---

## Performance harness

The "no test can see a restyle / no perf harness" gap is now partly closed. A `:baselineprofile`
module (`com.android.test` + `androidx.baselineprofile` 1.5.0-rc02, Macrobenchmark) was added under
#84 (daily-driver A1):

- **`BaselineProfileGenerator`** — a two-capture journey (cold launch; then Songs/Albums/Artists
  scroll → Now Playing → queue). `.\gradlew.bat :app:generateReleaseBaselineProfile` writes
  `app/src/release/generated/baselineProfiles/` (checked in) and the release APK packages it.
- **`StartupBenchmark` / `ScrollBenchmark`** — `CompilationMode.None` vs `BaselineProfile(Require)`
  before/after. **Currently cannot run**: AGP 9.0.1's R8 startup-profile DEX optimization
  miscompiles a Media3 method and the plugin's `benchmarkRelease` variant crashes on launch;
  `baselineProfile { dexLayoutOptimization = false }` fixes the shipped `release` build but not
  that variant. Kept as harness for when the R8 bug clears. A1's before/after was taken with
  `dumpsys gfxinfo` instead — details in [[daily-driver-roadmap]].
- Net effect measured: janky frames on cold-launch-then-scroll ~7% → ~3%, p95 ~34ms → ~19ms.
  p99 (~44ms) is still above the <40ms target — that tail is main-thread work for A4/A5/A7.

---

## Known defects

**2026-09-15 — the widget audit.** A full audit of the Now Playing widget, on device, found ten
things and fixed six. The headline one was a **crash**, and it explains the "widget buttons do
nothing" complaint that prompted the audit:

- **The widget crashed the app, and the crash bricked the widget.** `WidgetActionCallbacks` started
  `PlaybackService` with `startForegroundService` and an app-defined action. Media3 only keeps the
  foreground-start promise for intents it recognises (`MediaSessionService.onStartCommand` 1.11.0
  guards `ACTION_MEDIA_BUTTON` and its own `ACTION_CUSTOM` with `stopSelfSafely()`), so any tap that
  did not end in a posted foreground notification — pausing, or a cold start with nothing to resume
  — died 30s later with `ForegroundServiceDidNotStartInTimeException` naming
  `PlayPauseCallback.onAction(WidgetActionCallbacks.kt:16)`. Two of those and the system logged
  `am_process_crashed_too_much` → **`am_proc_bad`**, after which every widget tap failed as
  `startProcessLocked failed` in the broadcast queue and the widget was inert until the app was
  opened by hand. All three transports reproduced it. **Fixed**: the widget now binds a short-lived
  `MediaController` and sends a session command; binding carries no foreground promise. No crash
  60s after a widget pause, verified.
- **Resume played track 1 from 0:00** (C14). Both cold paths ignored the DataStore index/position,
  so a widget showing "Ta reine" paused at 0:52 played item 0 of 1,330. Android Auto, Bluetooth and
  the system resumption notification shared the defect through `onPlaybackResumption`. **Fixed**
  behind a shared `SavedPlaybackSessionReader`, plus a `SavedPlaybackSessionWriter` for the
  follow-on half — nothing persisted widget-driven skips, because only `PlayerRepositoryImpl` wrote
  the index and it dies with the UI. Verified both ways on device.
- Also fixed: skips no longer force playback (W5); failed album-art decodes are memoised instead of
  re-running a failing ContentResolver open on every update, twice (W6 — which also answers whether
  the placeholder disc was a null `artworkUri`: it is an **open miss**,
  `FileNotFoundException: No album art found`); the art content description no longer announces the
  literal `Album art for %1$s` (W7); and the provider finally declares an `initialLayout` (W8).
  `MediaButtonReceiver` is now in the manifest, so `dumpsys media_session` no longer reports
  `mediaButtonReceiver=null`.
- **Left open by the audit as design decisions — and both fixed the next day** (`952248a`, see
  the widget section above): **W3**, a long artist erasing the title (measured: "Wow Thing" by a
  four-name credit rendered the title as a bare `…`), fixed by joining title and artist into one
  `Text` at STANDARD; and **W4**, `TALL` never having rendered at any real placement, fixed by
  declaring what each layout needs (72dp / 130dp) rather than what the cell nominally measures.
  Both are on `main` since `de14885` (2026-09-17).

One left (G4/#134 fixed 2026-09-13, and B4/#97 fixed 2026-09-26, freeing up two slots). Two more
were newly surfaced on device 2026-09-10 while verifying #123 and are recorded under §Newly
surfaced below rather than here, since neither has an issue yet.

1. ~~**Sync does not work in a release build**~~ ([#127]) — **the keep rules landed 2026-09-11**
   (`531a651`), deliberately ahead of #94 so background sync could never run the destructive
   playlist pull unattended. Re-verified against a fresh release `mapping.txt`:
   `FirestoreSongMetadata` now maps to **itself**, its four getters survive unrenamed, and the
   no-arg constructor `CustomClassMapper` needs is kept — all five `Firestore*` symbols.
   **#127's second half — the minified-build regression gate — merged 2026-09-13.** A
   `checkFirestoreKeepRules` Gradle task parses the release R8 `mapping.txt` and fails if any
   `Firestore*` model, field, or getter comes back renamed; wired into `ci-shared.yml` right after
   `assembleRelease`. Found unmerged in a worktree that had sat complete since 2026-09-11 (from an
   untracked earlier session); surfaced only during a 2026-09-13 branch-cleanup pass. Re-verified
   before merging: clean merge against current `main`, and the task itself run directly — it
   passes.

   **The gate was hardened 2026-09-22** (`12afba1`, [[s1-gate-hardening-plan]]). As first merged it
   carried a **hardcoded list of four classes and their fields**, so a fifth model or a new field
   was gated by nothing — and `feat/93-library-hygiene` adds both, touching neither
   `build.gradle.kts` nor `proguard-rules.pro`. `checkFirestoreKeepRules` now discovers
   `Firestore*` data classes and their constructor properties from source (the shape
   `checkWidgetCallbackKeepRules` already used), asserts the no-arg constructor `CustomClassMapper`
   needs, and fails on a model declared outside the package the keep rule covers. Proven against
   #93's own `FirestoreModels.kt`: it checks **5** classes, and forced red it names `getHiddenAt`,
   `getOverrideTitle`, `getOverrideAlbumArtist` and all four `FirestoreArtistAlias` accessors.
   Known hole: the scan matches `data class Firestore*` only, so a plain `class FirestoreFoo`
   would go unverified.

   **#127 is not closed.** Every code deliverable in it has landed; what is left is the
   **two-device round-trip**. The failure was asymmetric — the pushing device always looked
   healthy — so a single device has never been able to show either the bug or the fix. The
   original finding, kept because it is the clearest
   statement of the failure mode — found 2026-09-10 by the daily-driver second-pass review, and
   **verified against the real mapping file**, not inferred. R8 renames the app's own
   `data/sync/Firestore*` classes and their fields (`FirestoreSongMetadata -> gc.k`,
   `FirestorePlaylist.name -> a`, `FirestoreModelsKt -> R8$$REMOVED$$CLASS$$940`), while
   `proguard-rules.pro` keeps only the *library* under `com.google.firebase.firestore.**`.
   Firestore's `toObject` binds by field name, so **every pull deserialises to Kotlin defaults**:
   song metadata and history pulls become silent no-ops, and playlist pull is destructive — it
   creates an empty unnamed local playlist per remote playlist, and blanks the name and song list
   of any local playlist still at `lastModified == 0`. `push` is unaffected (it writes a
   string-keyed map), so the pushing device sees a healthy sync and only the receiver is wrong.
   Invisible to the suite: every sync test fakes `SyncRepository` and all four gates build `debug`.
   Fix and the gate it needs are S1 in [[daily-driver-roadmap]] and in [#127]. **It no longer blocks
   [[library-hygiene-plan]]**: the keep rule is a wildcard, so it already covers that plan's five
   extra fields and its new `FirestoreArtistAlias`, and since `12afba1` the gate discovers them
   from source rather than from a hardcoded list — B5 needs no keep-rule or gate edit of its own.
2. ~~**Favourite collides with five stars**~~ (#97) — **fixed 2026-09-26.** `Rating.FAVORITE` and
   five stars were the same enum value, so a favourite could not be rated anything else. Left
   untouched by the Now Playing 2A spike, which removed the heart (see [[now-playing-plan]]).
   Wider than the issue recorded: `getFavoriteSongs()` was `getSongsByMinRating(4)`, so the
   Favourites tab was really a "rated 4 or 5" filter — **decided on review to be correct, not a
   bug**: Faves is "rated at or above a threshold" by design ([[faves-threshold-plan]]). The fix
   was a naming and single-source-of-truth change rather than a new column: the fifth star renamed
   to `Rating.EXCELLENT`, and the threshold now lives in one place, `Rating.FAVES_THRESHOLD` (=
   `GREAT`), read by `Rating.isInFaves()`. `SongDao.getFavoriteSongs()` is gone;
   `SongRepositoryImpl.getFavoriteSongs()` calls
   `SongDao.getSongsByMinRating(Rating.FAVES_THRESHOLD.value)` directly. No schema, migration, or
   `ConflictResolver` change — nothing stored changes shape. See [[faves-threshold-design]].
3. **A track change costs ~460ms of frames** ([#125]) — in 2–3 stalls, on every change, playing or
   paused, with the main thread **asleep** rather than busy. Surfaced by the deck work (#108),
   which could only work around it. Ruled out with measurements: main-thread blocking, VRR
   throttling, decode bursts, the Palette swatch, and GC. Wants a Perfetto trace and a
   Macrobenchmark. `DECK_MAX_FRAME_STEP_MS` should be re-examined once it is fixed.
   **New candidate, 2026-09-10 — the widget** ([#128]). `NowPlayingWidgetSections.AlbumArt` calls
   `loadAlbumArt` (a blocking `openInputStream` + `BitmapFactory.decodeStream`, **no
   `inSampleSize`**) straight in a Glance composable body, un-`remember`ed; `SizeMode.Responsive`
   composes once per declared size, so it is two full-resolution decodes per widget per update,
   launched from `PlaybackService`'s `Dispatchers.Main` scope on `onMediaItemTransition`. A large
   RemoteViews transaction to the launcher is exactly the shape that produces undrawn frames with
   the app's main thread idle — and `gfxinfo` cannot see it. **The experiment needs no code
   change**: `NowPlayingWidgetUpdater.update` returns immediately when no widget is placed, so
   measure a track change with the widget on the home screen and with it removed. See A9/A10 in
   [[daily-driver-roadmap]].
   **Run 2026-09-13**: confirmed a real, repeatable effect — roughly 2x the legacy jank rate and
   3x the missed-vsync count with the widget placed vs. removed — but no run in either condition
   produced a frame past ~150ms, so the original ~460ms drought was **not** reproduced.
   `KEYCODE_MEDIA_NEXT` may not carry the same cost as the on-screen skip button + #108's deck
   animation. **A9 is confirmed worth fixing but not shown to be the sole cause of #125** — this
   issue stays open pending a re-run of the original manual gesture after A9's fix lands.
   **A9's fix landed 2026-09-13**: `loadAlbumArt` now downsamples (`inJustDecodeBounds` +
   `inSampleSize`), caches by `uri@targetSizePx`, and `NowPlayingWidgetUpdater` pre-warms both
   sizes inside `withContext(Dispatchers.IO)` before `updateAll`. Re-measured on device, widget
   still placed: legacy jank 12.47%/15.24% and missed vsync 27/23 across two runs, matching the
   widget-removed baseline (10–20% / 22–25) rather than the pre-fix placed baseline (32–34% / 79–80).
   Widget verified showing correct, current-track art after a skip.

[#125]: https://github.com/jishimwe/SyncPlayer/issues/125
[#127]: https://github.com/jishimwe/SyncPlayer/issues/127
[#128]: https://github.com/jishimwe/SyncPlayer/issues/128

### Newly surfaced 2026-09-11/12 while verifying #94 on device — both filed

- **The Now Playing widget stops following playback** ([#133]) — **bisected 2026-09-12: pre-existing,
  not a #94 regression.** Same device, same protocol on `494f1c7` (immediately before the
  WorkManager bump) and on current main: the session and the system media notification both followed
  each skip, and the widget sat unchanged on a track played in neither run. The WorkManager
  2.7.1 → 2.11.2 bump is exonerated.

  The mechanism is now visible, and it is not the trigger path. On **both** builds, at the moment of
  a skip: `updateAppWidget() appWidgetIds = [52]`, then **`Null RemoteViews on updateAppWidgetIds`**,
  while Glance's `SessionWorker` reports **SUCCESS**. A worker that succeeds while emitting nothing
  puts the failure inside composition — so the host keeps its last good frame, which is why it looks
  frozen rather than blank. Also settled: there is **exactly one** widget instance (id 52), killing
  the "two instances, one unwritten" hypothesis.

  **Prime suspect was A9 / [#128]** — `loadAlbumArt`'s blocking, un-`remember`ed, no-`inSampleSize`
  decode sat in that composable body, and a throw there would end composition with nothing to emit.
  **A9 fixed 2026-09-13** (downsampled, cached, pre-warmed off Main — see above), but a quick check
  the same session says A9 was **not** the cause: `Null RemoteViews on updateAppWidgetIds` still
  logged ~106 times across 10 track skips on the fixed build, even though the widget's on-screen
  art tracked the current track correctly through the same run. That combination (still-frequent
  null RemoteViews, but a widget that visibly keeps up) was not run through #133's actual
  before/after protocol, so this is a data point, not a verdict — #133 needs its own proper
  re-run, and the working hypothesis should no longer be "A9 caused it."

  **Update, 2026-09-14 — recorded in [[widget-plan]], not re-verified by the session writing this
  entry.** #133 was re-run across a plain skip, the Glance 45s session timeout and a cold launch
  after `am force-stop`, and **did not reproduce**. The `Null RemoteViews on updateAppWidgetIds`
  line the entire diagnosis above rests on was traced to **Samsung Music's** widget and is benign
  for both apps; the plan records #133 as closed on that evidence. Treat the mechanism paragraphs
  above as superseded rather than as the live working theory. Note the widget ids do not line up
  across the two investigations — this entry says one instance at id 52, the plan works against id
  53 with Samsung Music at 32 — so if #133 ever resurfaces, re-establish which id is ours first.

  **Update, 2026-09-15 — and this one is a mechanism and a fix (`b5e0466`).** #133 is the
  **ordering** bug: `updateWidget()` launched one coroutine per player callback with no ordering
  between them, so the last to *finish* won rather than the last to *describe* the state.
  Measured at 8 skips → ~15 concurrent recompositions, and caught showing a Play glyph against a
  PLAYING session. Fixed by a conflated channel drained by one serial consumer; verified over 10
  skips and 6 pause/play cycles. The `Null RemoteViews on updateAppWidgetIds` line that the whole
  diagnosis above rests on is a **red herring on this build** — it *is* logged against our own
  widget (53), not Samsung Music's as the 2026-09-14 update says, but the host receives a real
  view immediately afterwards (`AppWidgetHost: updateAppWidgetView … v = ab.o{…}`), so nothing is
  lost there. The loss was ordering, in our own code. On `main` since `de14885` (2026-09-17), so
  **#133 can be closed** once the widget's COMPARE confirms it in the shipped build. See the widget
  section above.

- **`PlayerRepository` is unscoped *and* never released** ([#134], roadmap G4) — promoted from a
  prediction to an observed mechanism. `repositoryScope` is never cancelled and the `MediaController`
  is never released (no `release()`, no `onCleared()`), so the 500ms tick — including the play-count
  increment — outlives its Activity for the life of the process. Demonstrated while testing #131:
  a track played with the Activity **swiped out of recents** still incremented its play count.
  Combined with the unscoped binding, the next Activity builds a *second* repository and tick on the
  same session: **a double play count**, on the one number this app exists to sync. **It blocks
  #131** — fix it before moving counting into `PlaybackService`, or both counters fire for one play.

  **Fixed 2026-09-13.** `PlayerRepository` is released and scoped as a singleton. Found and fixed,
  along with A10 below, in a worktree that had sat unmerged since 2026-09-11/12 (from an
  untracked earlier session) and surfaced only during a 2026-09-13 branch-cleanup pass — this file
  had not recorded either as done. Re-verified against current `main` before merging: clean merge,
  all four gates pass. **#94's box 1 (cross-device play counts) is now blocked only on the
  two-device test itself, not on #134 → #131.**

- **A10 — every track change rebuilds the whole queue on the main thread** ([#128], roadmap A10) —
  **fixed 2026-09-13**, merged from the same worktree as G4 above. `persistCurrentState()` and
  `syncQueueState()` no longer redo 1,376-entry work on an ordinary transition; a queue-persistence
  regression this introduced (queue-mutating methods like `addSongsToQueue` stopped self-healing
  `PREF_QUEUE_IDS` via the next `AUTO` transition) was found and fixed in the same worktree, with a
  test that fails without the fix. Re-measure a track change per A9's note above before touching
  `DECK_MAX_FRAME_STEP_MS` — #125 is still open.

  **[#128] closed on GitHub 2026-09-14** — both A9 and A10, the issue's two halves, are landed and
  device-verified. #125 (the drought itself) and #133 (the null-RemoteViews failure A9's fix did
  not explain) remain open as their own issues.

- **Two files over the 300-line cap with no recorded decision** ([#135]) — `SyncOrchestrator.kt`
  (319, crossed in #94) and `LibraryViewModel.kt` (349, which was **already 345 before** #94 and had
  been over the cap unnoticed). Each needs either a split along a stated seam or an entry on
  CLAUDE.md's exception list.

### Newly surfaced 2026-09-10 — both now filed

Both found while driving the device for #123's COMPARE; neither is that change's to fix.

- **Three duplicate *The Ultimate Collection* albums** ([#129]), each "2 songs", one of them
  single-disc, the other two carrying discs `{3,4}` and `{2,3}`. **The disc split points away from
  a #91 residual**: a re-ID duplicate carries the *same* tracks under two ids, while these carry
  different discs — which is what a box set ripped into per-disc folders looks like once MediaStore
  derives `ALBUM_ID` from album *and* directory. If so the reconciler cannot fix it and the real
  question is whether `albumId` is the right grouping key. **Still undiagnosed, and #93 has
  now landed** grouping albums on `(album, albumArtist)` (Albums 465 → 436 on the device) — re-check
  whether the three survive that grouping before the `sqlite3` diagnosis. Blocks signing
  off #91's walkthrough either way.
- **The home pivot can desync from its pager** ([#130]) — the tab label read "albums" while the
  songs list was still rendering, and stayed that way across a filter edit; one horizontal swipe
  resynced it. Reproduced by tapping a tab label and then immediately tapping the filter field.
  `CustomTabRow` sits outside the `NavHost` and relabels straight off `selectedTab`, while the
  content waits on a suspending `animateScrollToPage` in `LaunchedEffect(selectedTab)`; interrupt
  that animation and nothing restarts it — the effect will not re-run and `targetPage` already
  equals the target. Same `selectedTab` lifecycle area as #126. **Fix written 2026-09-10, offline
  gates green. Device pass attempted 2026-09-20 and the repro did NOT reproduce in two valid
  attempts — but that is not evidence of a fix**: `adb input tap` sequencing cannot replicate a
  human's "immediately", and the companion instant-relabel check was inconclusive for the same
  reason (a ~300–600ms screencap round trip against a faster animation). This one needs a human
  thumb. See *The home pivot* under Fixed.

[#129]: https://github.com/jishimwe/SyncPlayer/issues/129
[#130]: https://github.com/jishimwe/SyncPlayer/issues/130

### Fixed

- **#93's seven review blockers** (#146–#153) — fixed 2026-09-26 by the #93 rebuild (`8419c39`):
  hidden songs invisible to sync (#146) and blanking Now Playing (#147); an override changing the
  Firestore fingerprint and orphaning play history (#148); override clears never reaching Firestore
  (#149); hidden and override state sharing one `lastModified` (#150); the local-only alias cycle
  guard (#151); pre-override titles in Hidden Tracks (#152); and the per-song override query (#153).
  **Accepted limitations**, none reachable before the Phase 6 hide UI: **N5** — reordering a
  playlist rewrites it from the visible list and would drop hidden members; after an album
  override two tiles can share one `albumId`; and sync still **pushes before it pulls**, so a
  device's first push overwrites the server's counts and ratings. See [[library-hygiene-design]].

- **Sync now runs in the background** (#94, PR #132) — landed 2026-09-11, **device-verified**, but
  the issue stays open. A `SyncWorker` on a 12h periodic job carries the MediaStore rescan *and* the
  metadata sync; a throttled one-shot fires on resume and an expedited one when playback stops.
  Every trigger routes through WorkManager, so the Activity going away can no longer cancel a sync
  mid-flight (**S9**). It closed **A11** and half of **S3** with it.

  Three things worth keeping:

  - **The issue's premise was wrong.** "Grep for `WorkManager` returns zero matches" was a grep of
    the *source*, not the resolved classpath — `androidx.work:work-runtime:2.7.1` was already there
    transitively via `androidx.glance:glance-appwidget:1.1.1`, which is also why
    `proguard-rules.pro` already carried `InputMerger` keep rules nobody remembered adding. This was
    a **bump to 2.11.2**, and the manifest's `WorkManagerInitializer` removal had to land in the
    same commit as `Configuration.Provider` or `getInstance()` would throw for Glance. That bump
    sits underneath the widget — **#133**.
  - **S4 now has a number.** The first sync pushed **1,330 songs in ~106 s**; the second,
    incremental one pushed `0/0/0` in ~2.7 s. That is the sequential-round-trip cost on real data.
  - **Offline retry was verified at the OS level** rather than by inference: in airplane mode the
    job's required `CONNECTIVITY` sat in `Unsatisfied constraints` — held pending, not failed — and
    moved to `Satisfied` the moment the network returned.

  **Still open on #94**: box 1, "play counts reach the other device". The transport half was never
  tested across devices (only one was available), and the capture half is #131. Order:
  **#134 → #131 → re-test on two devices.** #134 fixed 2026-09-13; **#131's code landed 2026-09-26**
  (device checks owed) — so what is left is the device work.

- **A full library scan no longer runs on every return to Home** (A11, via #94) —
  `lastScanTimestamp` was an in-memory flow seeded to `currentTimeMillis()`, so its 24h gate could
  never fire. It now lives in a persisted `LibraryScanGate` whose **absent-key default is `0L`**,
  stamped on a scan's **success path only**. `HomeScreen`'s `LaunchedEffect(Unit)` was **deleted,
  not gated** — the `DisposableEffect` below it already calls `onAppResumed()` on `ON_RESUME`, and
  `LifecycleRegistry` catches a new observer up to the current state, so keeping both would have
  fired the gate twice. Verified: album→back, artist→back, Settings→back logged **zero**
  `refreshLibrary:` lines.

- **The home pivot and its pager are now one state** (#130, and #126 with it) — fixed and
  **device-verified on the S22 Ultra, 2026-09-10**. The two issues turned out to share a cause:
  which tab is showing was held *twice*, once as `LibraryViewModel.selectedTab` (read directly by
  the `CustomTabRow` overlay, which lives outside the `NavHost`) and once as a `PagerState`
  remembered inside `HomeScreenContent` (inside it), with a pair of `LaunchedEffect`s reconciling
  them.

  Both failures come out of that pair rather than out of either half, and a logged pre-fix build
  caught both live:

  - **#126** — the pager's saved page restored **correctly**; what dragged it away was a **stale
    `selectedTab`**. `HomeScreen` receives that value through the `NavGraphBuilder` lambda, which
    `NavHost` `remember`s, so it keeps what was captured when the graph was first built — SONGS,
    the ViewModel's pre-DataStore default — while `CustomTabRow`, reading the flow directly, moves
    on. Backing out of an album on the pre-fix build:

    ```
    ENTER pager=210298658 selectedTab=SONGS current=3 settled=3   ← pager restored to Albums
    RECONCILE selectedTab=SONGS want=2 current=3                  ← the stale value drags it off
    WRITEBACK target=2(SONGS) → VM.selectTab SONGS (was ALBUMS)   ← and clobbers the persisted tab
    RECONCILE done want=2 current=2                               ← landed on Songs
    ```

    So "always Songs" is not a pager reset — Compose's only reset path yields page 0, and `SONGS`
    is index **2** of HISTORY, FAVORITES, SONGS, ALBUMS, ARTISTS, PLAYLISTS. It is the one place
    SONGS is hardcoded, `MutableStateFlow(LibraryTab.SONGS)`, frozen into the graph builder.
  - **#130** — the same trace shows the three holders carrying **three different values at once**:
    `VM.selectTab ALBUMS (was ARTISTS)` fired while `HomeScreenContent` still read
    `selectedTab=SONGS`. That is the permanent desync in one line, and it is why a swipe fixed it —
    a swipe drives `targetPage`, which feeds the *other* effect. On top of that the tab tap moved
    the label instantly and left the content waiting on a suspending `animateScrollToPage` that
    nothing restarted once interrupted, and the guard read `currentPage`, which flips
    *mid*-animation. A single swipe also logged **three** DataStore writes (ALBUMS → SONGS →
    ALBUMS in ~400ms).

  The fix is the shape #130 itself prescribed: **one `PagerState`, hoisted to `NavGraph`**, is the
  single source of truth. The tab row labels itself off `pagerState.targetPage` — which moves
  immediately on a tap but falls back to `currentPage` if that scroll is interrupted, so the row
  and the content cannot disagree — and a tab tap drives the pager directly instead of routing
  through the ViewModel. `selectedTab` keeps only its persistence job: it is now `LibraryTab?`,
  `null` until the DataStore read lands, and `NavGraph` restores it into the pager *before* it
  starts collecting settles, so nothing can write a placeholder over the tab being restored.
  Hoisting it out of the Home destination also means navigating to a detail screen and back no
  longer touches the position at all. `HomeEvent.TabSelected` and its handler branch are gone with
  the write-back, and `selectTab` now returns early on an unchanged tab, which retires the
  per-navigation DataStore write #130 noted as its second, smaller finding.

  Two unit tests pin the contracts the fix rests on: `selectTab` on the already-selected tab
  writes nothing, and `selectedTab` reports `null` until the persisted ordinal has actually been
  read. **Neither issue's symptom is visible to any test in the suite** — both are device
  behaviour — so the device pass was the real gate.

  **Device pass, 2026-09-10, S22 Ultra / Android 16 — run A/B against a logged pre-fix build.**
  Pre-fix: Albums → album → back landed on **Songs**, and a cold start rendered the label
  "artists" over the songs list. Post-fix, same gestures: back from album, artist **and** playlist
  detail each returned to the originating tab, scroll position intact; the #130 repro (tap a tab
  label, then immediately the filter field) left label and content **agreeing** — the interrupted
  scroll now takes the label back with it rather than stranding it; and force-stop → relaunch
  reopened on the last tab. Screens under `$CLAUDE_JOB_DIR` were transient; the traces are quoted
  above.

- **Duplicate albums** — fixed (#91, PR #121). Root cause: nothing ever removed a song row, so a
  MediaStore re-ID inserted the new id while the old row survived and `getAllAlbums` grouped one
  album into two tiles. `LibraryReconciler`'s strict 1:1 re-link plus soft-delete makes the scan
  authoritative. `MIGRATION_9_10` verified lossless on device 2026-09-08; the manual "no album
  twice on a real library" walkthrough is the last open check — see [[library-reconciliation-design]].
- **Disc-encoded track numbers** — the scanner half landed with #96 (`decodeDiscAndTrack` + the
  `disc` column). The remaining half landed 2026-09-07: `updateAudioMetadata` never wrote `disc`
  and `insertAllIgnore` skips existing rows, so after `MIGRATION_8_9` backfilled every row to 1 no
  scan could ever correct a multi-disc album on an upgraded install. `disc` is now in both the
  compare set and the `UPDATE`.
- **No disc separator** — fixed (#123, 2026-09-10). #96 fixed the ordering and left the
  presentation, which made the defect *more* visible: correct per-disc numbering without a break
  reads as a numbering bug where the raw `2001`, `2002` at least looked monotonic. B3's deferred
  "open design question" is now answered — Direction C, a band of raised ground. Verified on
  device across a 3-disc album, a 2-disc/2-track album, two single-disc albums and a disc-3/disc-4
  fragment. See [[album-disc-separator-design]].
- **Empty playlist rendered nothing** — fixed in the Living Collage spike, Wave B2.
- **Mini player's missing-art gap** — fixed in the DF1 spike; falls back to `Icons.Default.Album`
  like the song rows.
- **Queue-sheet opacity** — fixed by the Direction B rebuild; the sheet is an opaque cover-sampled
  panel, no `frostedGlassSurface`.
- **Artist detail's dead album-row navigation** (DEF-1, issue #24) — `NavGraph.kt` now passes a
  real `onNavigateToAlbumDetail` to `ArtistDetailScreen`, and the parameter's no-op default was
  removed so a future omission is a compile error.
- **Every queue row reading `0:00`** (DEF-2, issue #25) — `Song.toMediaItem()` wrote only four
  `MediaMetadata` fields, so the `MediaController` round trip in `syncQueueState()` zeroed
  `duration`, `albumArtist`, `trackNumber`, `year`, `albumId`, `contentUri` and `dateAdded`. It
  now sets the metadata-backed fields and carries `albumId` / `dateAdded` / `contentUri` through
  `MediaMetadata` extras, guarded by `SongMediaItemTest` and `SongMediaItemInstrumentedTest`.
  This is **not** the `MediaStoreScanner` disc-`TRACK` bug (fixed under #96, above) — that one is
  about track numbers. An earlier note pinning the queue's `0:00` on it was wrong.

---

## Scope: streaming — decided 2026-09-06

**SyncPlayer stays local-only and lives alongside YouTube Music** (issue #98, now closed). The
daily-driver goal replaces Samsung Music — the local player; YouTube Music keeps its streaming and
discovery role. `SyncProvider` syncs *metadata* with YTM and does not play anything from it. The
boundary is now recorded in `CLAUDE.md` so it stops being an open question.

Rejected: building a streaming playback path — auth, an unofficial and unstable API, caching, a
whole second playback path, and terms-of-service exposure. That is a different and much larger
product that would stall Phases A–C of the [[daily-driver-roadmap]], whose distinctive value is
the sync layer. If discovery is the real need, a good "recently added" / "rediscover" surface is
the lighter answer. Revisit only with its own phase plan.

This closes Phase D of the daily-driver roadmap.

---

## Deliberate limitations

Three, all documented and all accepted:

1. **Light theme is undesigned** — explicitly excluded from scope.
2. **No test in the suite can see a restyle** — icons never reach the semantics tree, so an
   inverted play/pause glyph shipped and survived undetected. A screenshot harness is proposed in
   [[library-restyle-design]] but not built.
3. **The mini-player NEXT band is a ~29dp disclosure target** — the most it can take inside a fixed
   80dp bar that also seats a 48dp NOW band and the 3dp seam. It relies on the navigation-bar inset
   carrying its `onClick` to reach 48dp, which holds on gesture nav but falls a few dp short on
   3-button nav (DRIFT-4, issue #32).

Proportions throughout are verified on one 450dp phone against a ~640dp design.

---

## Design canvases

Every refined screen keeps its direction canvas under `.design/<screen>/` — `.dc.html` artboards
plus `canvas.json`; seeded HTML payloads are gitignored.

- All committed, including `.design/now-playing/` (2A was picked from `I2A.dc.html`) after DRIFT-6
  (issue #34).
- **`.design/history/` (`Synthesis.dc.html`) is still missing** — it lives only in canvas artifact
  `eae2940e` with no on-disk or in-git copy anywhere, so it can only be re-exported by hand, not
  reconstructed (DRIFT-5, issue #33). The design doc ([[history-tab-refactor-design]]) is written
  from the shipped code in its place.
- **Seeded but undecided, with no plan doc and no spike**: `.design/icons/` (six in-app
  iconography directions) and `.design/logo/` (four in-app logo metaphors — *not* the launcher
  icon). Pick one and write a plan before either goes further.
- `.design/album-disc-separator/` (#123) is committed **with its COMPARE captures** — three
  downsampled device screenshots as their own artboards beside the drawings, the first canvas here
  to carry the built result rather than only the intent. Its "today" artboard is the exception: the
  device was locked when the directions were drawn, so that one is drawn from the code and from the
  measured table in [[album-detail-plan]], never photographed.
- `.design/widget/` (Direction E) is committed — 16 artboards plus `canvas.json`, `cover.jpg` and
  `wallpaper.jpg`, carrying `Main` (the pre-restyle look), A–C and the superseded D/D2, and E in
  both breakpoints with their empty states. Its 2.5MB seeded payload `now-playing-widget.html` is
  gitignored like every other. **The artboards are drawn at 2x** (788x172px for a 394x86.29dp
  surface), so type size cannot be judged from them — a `.design` convention worth knowing before
  reading any widget artboard. No COMPARE captures are in the canvas yet; the pass-1 captures live
  only in this session's scratch.
- **`.design/widget/round-2/` (F2) is committed** — 12 artboards plus
  `canvas.json`, its own `cover.jpg` / `wallpaper.jpg`, and two build specs (`Spec1` / `Spec2`).
  It keeps the rejected **F1** and **F3** with their reasoning, and draws `Main` / `MainTall` in
  both states. **The COMPARE captures reached git this time** — `_compare3-*` (pass 3, before and
  after at both breakpoints, including the long-artist case) and `_compare4-*` (round 2, the
  sampled ground against the neutral fallback), at the canvas root rather than inside `round-2/`.
  They are the first widget device captures in the repository at all.

---

## Recently closed

### The 2026-09-03 audit batch — five issues, merged linearly

Five open audit issues were fixed in parallel worktrees, then rebased onto `main` and merged
fast-forward one at a time, with the four offline gates re-run after every merge. All five GitHub
issues remain **open** on purpose: their manual acceptance boxes are not ticked (see the gates
table).

| Commit | Issue | What changed |
|--------|-------|--------------|
| `def2a7b` | VIS-47 (#61) | `rememberDetailSeamState` wraps the gate in `rememberUpdatedState`, so the lambda is always current. History's nine-line workaround is gone and it passes `{ lazyListState.canScrollForward }` plainly |
| `a699808`…`bba6929` | PRM-01 (#53) | Permission re-checked on `ON_RESUME` instead of trusting a saved verdict; `context as Activity` replaced by a nullable `findActivity()` `ContextWrapper` walk; the `NotRequested` prompt no longer flashes behind the system dialog |
| `32b4320`…`f1ab557` | STA-01 (#50) | Viewport dimensions dropped from `rememberPlayerSheetState`'s saveable **keys** (they were discarding the state the `Saver` existed to preserve) and fed in via `SideEffect` as `mutableFloatStateOf` properties |
| `b1dd508` | IX-01 (#51) | `@Transaction createPlaylistWithSongs` plus `PlaylistEvent.CreatePlaylistWithSongs`; both picker call sites populate the new playlist and clear `pendingSongIds` |
| `d37d6c9` | QUE-01 (#45) | The queue slot gets its own identity, carried in `MediaMetadata` extras (`mediaId` untouched, so `toSong()` and its round-trip tests were unaffected). Keys the list, reorder and remove on it; `syncQueueState()` reads it back instead of minting a UUID, which also fixes the per-tick `PlayerUiState` churn |

`5e0399d` landed alongside them: a settings pass that had accumulated uncommitted in the working
tree, carrying NAV-01 (#43), LAY-01 (#46), DED-01 (#54), VIS-01 (#56), VIS-02 (#57), VIS-03 (#58)
and parts of I18N (#70) and WID-01 (#71). It is **not code-reviewed**. It needed two fixes to
build at all: a missing `androidx.compose.ui.graphics.toArgb` import in `NowPlayingWidget.kt`, and
`ktlintFormat` for six violations. `12bc6e2` adds the foojay toolchain resolver; the generated
`gradle/gradle-daemon-jvm.properties` was deliberately left untracked.

**What the delegation actually cost.** Three of the five agent branches needed correction, and two
of those carried defects that passed all four gates cleanly: an un-`remember`ed `mutableStateOf`
whose every write was discarded on recomposition, and a deleted `DeniedUI` that left a
soft-denied user on a blank screen with no retry. A third restored a `Saver` with `0f` placeholder
dimensions, which would have flashed the sheet fully-expanded for one frame on every
process-death restore. The gates do not catch this class of bug — the diffs have to be read.

- **DRIFT-5 (issue #33)** — History shipped without the `FooScreen` / `FooScreenContent` split, an
  instrumented test, or its committed artboard. `HistoryTabScreenContent` was extracted
  (`HistoryTabScreen` is now a thin `MetadataUiState.Loaded` forwarder, like `SongsTabScreen`);
  `HistoryTabScreenContentTest` added (5 instrumented cases — empty state, default Songs facet,
  counted caps switch, facet switch + re-count, row-click index), un-tracked once for an idle-hang
  (`db00c30`) then **re-tracked device-green** in `206012e` (S22 Ultra / Android 16, 5/5);
  `HistoryHeroGroundTest` gained 3 unit cases pinning the mosaic geometry, with
  `CELL_A_WIDTH_FRACTION` and friends made `internal` — lead-cell divide 0.600, A:BC width ratio
  1.500, *not* the plan prose's "2×". `history-tab-plan.md` flipped to `status: implemented` with a
  What-shipped section; the stale `history-tab-refactor/` plan stays `status: superseded`; the
  design doc is written (`history-tab-refactor-design.md`, `status: implemented`). **Only the
  artboard is still open** — `Synthesis.dc.html` lives solely in canvas artifact `eae2940e` and has
  no on-disk or in-git copy to recover; it needs a manual export, then one `git add`.
- **DRIFT-4 (issue #32)** — the mini-player transport controls and the detail screens' pinned
  action block grew to 48dp touch targets, drawn glyphs unchanged. Play/pause and skip-next wrap
  40dp of art in a 48dp `.size` hit box; the mini-player band split went 50/3/27 → 48/3/29 to seat
  them; `BlockHeightPinned` and `BlockTopAboveSeam` went 40 → 48 (bottom still on the seam, so it
  still clears the first track row). `MiniPlayerBarTest` +2 touch-target cases,
  `DetailSeamConstantsTest` +2. `mini-player-plan.md` corrected: the minimum is 48dp, not the iOS
  44dp, and band + inset still falls a few dp short on 3-button nav — the residual a fixed 80dp bar
  forces on a disclosure target.

---

## Before screen refinement

The [[library-restyle-plan]] plan (Direction E) is **COMPLETE** — all seven waves landed
2026-08-23 to 2026-08-26 in 37 code commits (`be06af7`…`abc8dd3`). See [[library-restyle-design]].

What it shipped: a square flat library on a 16dp spine — corrected pivot, sync status line,
restyled song row with play count and rating, inline filter strip, sticky letter headers, squared
album and artist tiles. The alphabet rail, sort bar and docked search were all retired, and
sorting became locale-aware.

## Archived CLAUDE.md snapshot (as of 2026-09-27)

Moved here verbatim on 2026-11-08 when `CLAUDE.md` switched to computed facts
(`scripts/facts.sh`). Parts of it are stale — #129 and the ci-minutes plan have since landed.

**Snapshot only. The full record — commits, open gates, per-spike test deltas, dropped directions
— is in [[status]]. (This was CLAUDE.md's instruction while the snapshot lived there.)**

**Picking up mid-flight?** [[handoff-2026-09-21]] is the current temporary handoff. It carries the
tab-row motion spike (landed 2026-09-23, `b10af88`..`d3c106e`), the day's closed COMPARE passes,
and the device traps that cost time. It **replaces `handoff-2026-09-18.md`**, whose one surviving
item — the GitHub App — is carried forward as its item 1. **Corrected 2026-09-26: the App's
secrets exist; what blocks a release (and all CI) is GitHub billing** — see the release bullet
below.

- **Phase**: Post-Phase 7. Phase 8 (external integrations) is the next feature phase.
- **Focus**: **component-by-component** since 2026-09-20 — nine of ten screens have shipped a
  direction, so the remaining leverage is in the shared components. Screen refinement's loop
  (canvas → decide → spike in a worktree → COMPARE on device) still governs any **visible
  surface**, components included. See the component audit in [[status]].
- **Last landed**: pushed 2026-09-27 (`c68741b..6f935fb`) — a **merge pass** driven by three plans
  (`ada1c6b`):
  - **#131** (`0180ed1`) — play counting moved out of `PlayerRepositoryImpl`'s UI-bound tick into
    `service/PlayCountTracker.kt`, one writer ([[play-count-in-service-plan]]). **Code only — the
    issue stays open for device acceptance** (swipe-away, no-Activity start, restore, repeat-one).
  - **#97** (`03f2ba5`, closed) — **decided a naming defect, not a data one**: Faves is "rated at or
    above a threshold" *by design*, the threshold to become a setting. The fifth star is now
    `Rating.EXCELLENT` (value 5), and `Rating.FAVES_THRESHOLD` is the one place the threshold
    lives ([[faves-threshold-plan]]). No schema or sync change. The NP rating row at 4★/5★ is
    still owed a look on a release build.
  - **#93** (`8419c39`) — library hygiene **rebuilt on `main` as `feat/93-library-hygiene-v2`**,
    one `MIGRATION_11_12` → **schema v12**, with its review blockers fixed: **#146–#153 closed**,
    plus four unfiled findings (N1–N4). Sync reads raw rows only (`SongSyncDao`); the hygiene sync
    steps live in `HygieneSync`, the tile reads in `LibrarySummaryDao`
    ([[library-hygiene-blockers-plan]], [[library-hygiene-design]]).
  - `88df8b0` — **#122's `MiniPlayerBarTest` fix had never run**: `@JvmStatic @ClassRule` makes a
    private field, so JUnit rejected all 33 tests. Now `@JvmField`; 33/33 once on device. #122
    stays open until a few clean runs.
  - `6f935fb` — the billing correction below.

  Four gates green **locally**, **586 unit**. Before that: `2f8ae7e`, 2026-09-23 (#158's summary
  views → schema v11, the `MIGRATION_10_11` crash fix, #137, #122, Room 2.8.5), then the tab-row
  spike (`b10af88`..`d3c106e`).
- **The widget COMPARE is CLOSED** (pass 6, 2026-09-20, accepted 2026-09-21). The empty state was
  finally seen, via remove-and-re-add; W13's fix re-verified on a release build. One caveat stands
  in [[widget-plan]]: it was only captured at 218dp, under its own 250dp minimum, so STANDARD and
  TALL empty remain unseen — **not gating**.
- **The release is still not cut, and no CI has run since 2026-09-21 — GitHub billing.** Verified
  2026-09-26: every Actions job since 2026-09-21 (CI, CI Main, `bump.yml`, Dependabot branches)
  failed in 2–5s without starting — *"recent account payments have failed or your spending limit
  needs to be increased"*. **`APP_ID` and `APP_PRIVATE_KEY` do exist** (created 2026-09-21
  ~12:52; this file said they did not). `bump.yml` was dispatched 27s later (run 35602276126) and
  hit the billing wall, so the App's installation is still **unproven**. Last green CI Main:
  2026-09-18; on 2026-09-20 its `release-apk` and `instrumented-tests` jobs failed, cause not yet
  checked. So every "four gates green" since then is **local only**. Meanwhile **`v1.1.0-1` is
  still the Latest release** — the build with dead widget transports under R8; the fix has been on
  `main` since 2026-09-17. Next step: fix billing (an account action), then re-run `bump.yml` and
  look at the 2026-09-20 failures.
- Before that: the **Now Playing widget** refinement (Direction E, 2026-09-14) — the last surface
  still wearing the pre-restyle look, and **a branch cleanup on 2026-09-13**
  surfaced and merged three fixes that had been sitting complete and tested in unmerged
  worktrees since 2026-09-11/12: **G4/#134** (leaked
  player repository), **A10/#128** (queue rebuild on every track change), and **S1/#127's**
  minified-build CI gate — none of which this file had recorded as done. **A9/#128** (widget art
  decode) was also fixed 2026-09-13, in-session rather than recovered. Before that: **background
  sync** (#94, PR #132, 2026-09-11) — WorkManager carrying scan + sync; closed **A11** and **S9**
  and half of **S3**. #94 itself **stays open** on box 1 — see the defects list below.
- **Shipped**: album, artist and playlist detail; Now Playing (2A) and its song-change deck
  (D, #108); the mini player (DF1); the queue sheet (B); the History tab (Synthesis); the library
  grids (one `LibraryTile`, GRID-3); the album disc separator (C, #123); the Now Playing widget
  (E, then round 2's F2 — COMPARE closed 2026-09-21).
- **Next screen**: **parked.** Settings is now **#155** — it is not a restyle problem: two rows,
  one of them shown only when signed in, and the last stock-Material screen in the app. What it
  should *hold* is an open design question.
- **Daily-driver roadmap (#99)** — **second full review pass 2026-09-10**, which widened to the
  areas the first never opened (sync, the service, the widget, R8 output, the manifest, the DI
  graph) and added ~25 findings. **Read [[daily-driver-roadmap]] before picking anything up.**
  - **S1 (#127) — code-complete 2026-09-22; the issue stays open for a two-device test.** Keep
    rules landed 2026-09-11 (`531a651`); the minified-build CI gate (`checkFirestoreKeepRules`,
    parses the release R8 `mapping.txt`) merged 2026-09-13, wired into `ci-shared.yml` after
    `assembleRelease`. **Hardened `12afba1`** ([[s1-gate-hardening-plan]]): it carried a hardcoded
    list of four classes, so #93's fifth model and five new fields would have been gated by
    nothing — it now discovers `Firestore*` data classes and their properties from source, asserts
    the no-arg constructor, and fails on a model outside the package the keep rule covers.
    Verified against #93's own models. **What is left is the two-device round-trip**, which is
    manual acceptance, not code.
  - **A9 (#128) — fixed 2026-09-13.** The widget's full-res album art decode (previously on the
    composition thread on every track change) is now downsampled, cached, and pre-warmed off
    `Dispatchers.Main`. Confirmed by device measurement: jank returned to the widget-removed
    baseline (was ~33% legacy jank / 80 missed vsyncs placed, now ~14% / ~25, matching removed).
    **Did not reproduce #125's ~460ms drought** — #125 stays open pending a re-run of the original
    manual on-screen-skip gesture. See [[daily-driver-roadmap]].
  - **Phase A** #84–#90 landed but is **not closable**: p99 never re-measured, **A8** still unfixed
    and untracked, and A9–A13 added — **A11 fixed 2026-09-11** by #94. **Phase B is half** —
    #91/#92/#96 landed, **B6 (#94) shipped**, **#93 landed 2026-09-26** (schema v12; its UI is
    Phase 6), **#97 closed** (B4 — the separate-column direction dropped), B7–B12 added (#129).
    **S6** (rating's own clock) was kept out of #93 and takes the next migration, v13. **Phase C (#95)
    has not started. Phase D decided** (local-only, #98). **Phase E is now empty** — all eight
    issues closed. **Phase S**: **S1 code-complete**, **S9 closed**, S3 half-closed; S2/S4–S8 open, and
    **S4 now has a measured number — ~106s to push 1,330 songs.** **Phase G** (release engineering:
    lint has never gated anything, there is no crash reporting, backup is unspecified); **G4
    (#134) fixed 2026-09-13** — was blocking #131, see the defects list below.
- **Audit batch landed 2026-09-03**: #61, #53, #50, #51 and #45 fixed and merged, plus a settings
  pass carrying #43, #46, #54, #56, #57, #58 and parts of #70 / #71. Details in [[status]].
- **Open gates**: several COMPARE passes are still pending; `.design/history/Synthesis.dc.html` is
  still uncommitted; Now Playing has no landscape layout and `PermissionHandler` only gates
  `HomeScreen`, both newly surfaced. GRID-4 (#40) is closed. The #45 / #50 / #53 manual acceptance
  pass is **done** (2026-09-03). Residual from #91: the manual delete/move walkthrough and the
  Compose-**screen** instrumented re-run. **#94's box 1 is unverified** — "play counts reach the
  other device" needs #134 (done 2026-09-13) → **#131 (code landed 2026-09-26, device checks
  owed)** *and* a **two-device** test; only one device has ever been used, and the cross-device
  pull is exactly what S1 silently broke. **One two-device session now covers #127, #94 box 1,
  #131 and #93's sync** (hide / un-hide, a tag edit and clear, converging artist merges). #93 also
  still owes a release-build timing of the Albums/Artists grid queries and a check of the dev
  Firestore account for leftovers from the old `feat/93` / `quarantine/93` builds.
  **#133 is bisected and fixed on `main`** (`de14885`) — pre-existing, not a #94 regression; the
  cause was widget-update ordering. See [[status]].
- **Tests**: **586 unit** on `main`, all passing (2026-09-26, local) — +16 from #131, +5 from #97,
  +55 from #93. **Instrumented is 305**, and the whole suite was **device-run 2026-09-26** on the
  #93 branch: 271/272, the one failure `MiniPlayerBarTest`'s class rule (fixed `88df8b0`, then 33/33
  on its own). The full suite has not been re-run on merged `main`. **`connectedAndroidTest`
  uninstalls the app, and the test phone is the daily driver** — back its data up first (see
  memory; backups in `C:\Users\ishim\SyncPlayer-backups\`). Before: 510 (2026-09-23) — the +3 was
  `SyncPlayerDatabaseMigrationSqlTest`, pinning `MIGRATION_10_11`'s view SQL. Before it, 507: the +5 since `de14885` is `UpNextCountTest`
  (+8) less the three `MiniPlayerTest` cases the same fix retired; the +42 before that was the
  widget audit (+33) and passes 3–4 (+9). This file carried **433** for a long time: a floor set by
  #94 and never moved as work landed on it. Instrumented grew +27 with the reconciliation work,
  +3 from #123; the data-layer suite is device-run green (2026-09-08) but a locked keyguard
  blocked the Compose-**screen** re-run. **Instrumented is 262 and green on CI's AVD as of
  2026-09-17** (last green 2026-09-18; failed 2026-09-20, cause unchecked; no CI since 2026-09-21,
  billing) — it had been **red for eight consecutive runs** with the same 13 failures,
  unnoticed because this file quoted a *device* run (187/187, 2026-09-03) as the suite's
  health. Eleven were a #108 fixture regression (`nextQueueIndex` defaults to -1 and nothing
  set it, so the bar rendered its degraded no-NEXT-band form), two were #123 tests that had
  never been green on CI. See [[status]].
- **Known defects** — one left, plus the ones filed below:
  1. **A track change costs ~460ms of frames** (#125), in 2–3 stalls, playing or paused, with the
     main thread *asleep* rather than busy. Found under #108; `DECK_MAX_FRAME_STEP_MS` works
     around it rather than fixing it. **A9's widget-decode hypothesis tested and fixed 2026-09-13**
     — it was a real, repeatable contributor but did not reproduce the ~460ms drought itself; #125
     stays open pending a re-run of the original manual on-screen-skip gesture now that A9 is gone.
  - *Fixed 2026-09-26*: **Favourite colliding with five stars** (#97, closed) — resolved by
    deciding Faves *is* a rating threshold and renaming the fifth star, not by a new column; and
    **#93's seven review blockers** (#146–#153).
  - *Accepted limitations from #93* (recorded in [[library-hygiene-design]], none reachable until
    the Phase 6 hide UI): **N5** — reordering a playlist rewrites it from the visible list and would
    drop hidden members; after an album override two tiles can share one `albumId`; and sync still
    **pushes before it pulls**, so a device's first push overwrites the server's counts and ratings.
  - *Fixed*: **sync in a release build** (S1's keep rules, `531a651`, plus the minified-build CI
    gate merged 2026-09-13 and hardened `12afba1` — but **#127 is not closed**: the two-device
    round-trip has never run); **sync only running while the app is open** (#94
    — but its box 1 is unverified, see below); **A11**'s scan on every Home entry (#94); the
    **re-ID cause** of duplicate albums (#91, PR #121) — but see below, duplicates are back on the
    device and the cause may be a different one; disc-encoded track numbers (#96 + the 2026-09-07
    `disc`-in-`UPDATE` follow-up); the missing disc separator (#123); **A9's widget art decode**
    (#128, 2026-09-13 — downsampled, cached, moved off Main; verified back to the widget-removed
    jank baseline on device); **A leaked player tick that could double-count plays** (G4, #134,
    fixed 2026-09-13 — `PlayerRepository` was an unscoped binding *and* never released, so its
    500ms tick outlived its Activity; now released and scoped as a singleton. Was blocking #131,
    which is why #94's box 1 is still unverified: still needs a **two-device** test); **the
    full-queue rebuild on every track change** (A10, #128, fixed 2026-09-13 — `persistCurrentState`
    and `syncQueueState` no longer redo 1,376-entry work on a plain transition; a queue-persistence
    regression this uncovered was fixed in the same merge). Details in [[status]].
  - *Newly surfaced verifying #94 on device, 2026-09-11/12, all filed*: the **Now Playing widget
    stops following playback** (#133 — **bisected 2026-09-12 as pre-existing, then fixed
    2026-09-15 on the widget branch, `b5e0466`.** The cause was ordering, not a lost update:
    `updateWidget()` launched one coroutine per player callback, so the last to *finish* won
    rather than the last to *describe* the state — 8 skips produced ~15 concurrent
    recompositions. The null-RemoteViews line the earlier diagnosis rested on is a red herring:
    the host receives a real view straight after it. On `main` since 2026-09-17. See
    [[status]]); **G4** (#134, above); and **two files over the 300-line cap** with no
    recorded decision (#135 — `LibraryViewModel.kt` 349 is still over; `SyncOrchestrator.kt` is
    back to 294, split under #93). **`PlaybackService.kt` is 339**, also over with no recorded
    decision — #131 added 6 lines to an already-333-line file.
  - *Newly surfaced on device 2026-09-10, both now filed*:
    - **Three duplicate *The Ultimate Collection* albums** (#129), each "2 songs", one single-disc and the
      other two carrying discs `{3,4}` and `{2,3}`. The disc split points away from a #91 residual
      and towards a box set MediaStore assigned three `albumId`s to — in which case the real
      question is whether `albumId` is the right grouping key. **Still undiagnosed** — #93 landed
      grouping albums on `(album, albumArtist)` (Albums grid 465 → 436 on the device), so re-check
      whether the three survive that before diagnosing. B12 in [[daily-driver-roadmap]].
    - **The home pivot can desync from its pager** (#130) — repro: tap a tab label, then immediately tap
      the filter field. `CustomTabRow` relabels straight off the flow while the content waits on a
      suspending `animateScrollToPage`; interrupt that animation and nothing restarts it.
- **Deliberate limitations**: light theme is undesigned; **almost** no test can see a restyle —
  #123's disc header is the exception, being a `Text` that reaches semantics; the mini-player
  NEXT band is a ~29dp disclosure target. Details in [[status]].
- **Judge motion on a release build.** The same gesture script measures 26.6% janky frames on
  debug against 7.6% on release — Compose subcomposition is far slower in debug. A debug build
  cost a whole review cycle on #108. And `gfxinfo` counts frames the app *drew*, so it is blind to
  a defect that lives in the frames it did not.

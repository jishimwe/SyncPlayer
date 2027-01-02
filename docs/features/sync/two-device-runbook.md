---
type: guide
feature: sync
status: complete
tags:
  - type/guide
  - status/complete
  - feature/sync
---

# Two-device sync runbook

Sync is the product's core promise and the biggest
risk in [[audit-2026-10-07]]. This runbook turns the per-issue acceptance lists into one ordered
checklist that one person can run with two physical devices. Issue: #188.

> **Run on 2026-12-23** with v1.2.1-1. Every step that was run passed except 4.4, a play counted twice
> after a restart (#207). See [[#Results]]. The choices behind this runbook are under [[#Decisions]].

## What this covers

| Issue | What the session settles | Steps |
|-------|--------------------------|-------|
| #127 | Pull deserialises correctly **on a minified APK** (R8 keep rules). Code and CI gate are on `main`; only the device round-trip is owed | 2.1-2.6, 1.5 |
| #94 box 1 | Play counts made with the app closed reach the other device without opening it | 4.6 |
| #131 | Play counts are captured when the Activity is dead, and **exactly once** when it is alive | 4.1-4.5 |
| #93 (sync half) | **Not in this session.** The app had no screen for these edits then. Artist merges have one from the first release that has #154 | 5, skipped |
| #173 | The merged fixes hold: first sync does not zero the cloud (SY-1), history does not double (SY-2), pull is atomic (SY-3) | 1.1-1.7, 3.1-3.3 |
| #174 | Baseline numbers only (first-sync duration, Firestore reads) and a check of the SY-7 positions fix | 1.3, 2.5, 6.2 |
| #175 | Live rules match `firestore.rules` | 0.6 |

**Already partly done.** On 2026-12-16 the phone and tablet were synced together on v1.2.0-2 with
"no playlist issues", and the tablet's old duplicate playlists and 6,424 history rows were cleaned
([[status]]). That was an informal run: no checklist, no before/after numbers, and the tablet was
a debug build, so R8 was not in the path on that side. This session is the recorded, minified one.

## How to read a step

Each step is: **Do** → **Expect** → **Fail looks like** → the issue it feeds. A step passes only
if the *Expect* line is observed; "nothing visibly wrong" is not a pass. Write the observed
value in the results table at the end, not just a tick.

## Roles

| Role | Device | Build |
|------|--------|-------|
| **A** | The phone (daily driver) | Release, minified, signed. Never debug (`phone-release-tablet-debug` rule) |
| **B** | The tablet | **Release too, for this session** — see below |

**Why both release.** #127's failure is asymmetric: the device that *pushes* always looks healthy,
and only the *receiver* is wrong. To prove the fix in both directions both ends must be minified.
Logcat is of little use here: `logD`/`logW` are gated on `BuildConfig.DEBUG`, so a
release build logs only `logE` (a failed sync) under the tag `SyncPlayer`. Observation on release
therefore goes through the Settings / library status line, the History tab, and the Firestore
console, not logcat.

Installing the release build on the tablet means uninstalling its debug build first (signature
mismatch), which clears the tablet's data. That is acceptable only after the tablet backup in 0.4.
Put the debug build back after the session. If a step fails and needs logs, reproduce it on the
tablet running a debug build and read `adb logcat -s SyncPlayer`.

**Alternative for B**: an emulator with a Google Play image, release build installed. It needs the
**same audio files** in its MediaStore, because a song's identity is its fingerprint
(`SongFingerprint.compute(title, artist, album, duration)`, see [[firestore-schema]]); a different
library gives you no matching songs and the test proves nothing. The tablet already has the
library, so it is the default.

## Phase 0 — Preflight (do not skip; nothing later is recoverable)

- [ ] **0.1 Same signed build on both, newer than v1.2.0-2.** v1.2.0-2 lacks `f3bd3f7`: batched song
  writes (SY-5), numbered playlist positions (SY-7) and skipping unreadable documents (SY-8). Cut a
  release first (#181), or use a local `assembleRelease` signed with the release key. Check with
  `git merge-base --is-ancestor f3bd3f7 <tag>`, which must exit 0. Record version and commit in the
  results table. Install on A now and on B only after 0.4. Check it is not debuggable:
  `adb -s <serial> shell dumpsys package com.jpishimwe.syncplayer | findstr /i "versionName flags"`
  — `flags` must **not** contain `DEBUGGABLE`. *Fail looks like*: a debuggable build means R8 is not
  in the path and #127 is not being tested.
- [ ] **0.2 The keep-rule gate is green on that commit.** CI Main for the commit shows
  `checkFirestoreKeepRules` passed (`ci-shared.yml`, runs after `assembleRelease`), or run
  `.\gradlew.bat :app:assembleRelease :app:checkFirestoreKeepRules` locally. This proves the
  *mapping file*; the session proves the *pull*.
- [ ] **0.3 Phone (A): no database backup.** Decided 2026-12-23: a release build cannot be copied with
  `run-as`, so the cloud plus the 0.5 snapshot is the backup. Nothing here uninstalls or clears the
  phone's app; if a step ever seems to need that, stop. Do 0.5 in full: it is the only before-state.
- [ ] **0.4 Tablet (B): backup while it still runs its debug build.** Unplug the phone first, the script
  refuses to run while a second device is connected. Then:
  `bash scripts/device-test.sh backup two-device`. It stops the app, copies the data, the installed APK
  and the permissions, and checks the copy. **Expect** `backed up to <folder>`; write the folder in the
  results table, 6.3 needs it. *Fail looks like*: any other last line. Do not install the release.
  From here until 6.3 no agent can use the tablet: the script refuses a build that is not debuggable.
- [ ] **0.5 Before-snapshot, recorded in the results table.** On A, B and the Firestore console:
  total songs; number of songs with plays; the sum of plays; History row count (History tab);
  playlist names with their track counts; **three sentinel songs** (call them X, Y, Z) that are
  unplayed and unrated on both devices, plus **three reference songs** (R1-R3) that already have
  a non-zero play count and a rating in the cloud. Screenshot each. In the console
  (`users/{uid}/songs`) note the document for R1-R3 (id = fingerprint; match on `playCount` and
  `lastPlayed`).
- [ ] **0.6 Same account, rules as committed.** Both devices sign in with the same Google account
  (Settings shows the signed-in state). In the Firebase console, **Firestore → Rules** reads the
  same as `firestore.rules` in the repo (`users/{userId}/{document=**}`, owner only). Feeds #175.
- [ ] **0.7 Know your quota.** Note the Firestore **Usage** tab's read count for today. A first
  sync reads the whole `songs` and `playlists` collections (audit SY-4, #174), ~1,330 reads; two
  devices doing this several times is a visible slice of the 50k/day free tier. Do the session in
  one sitting, not across a day boundary.
- [ ] **0.8 No instrumented tests on either device in this session**, and no orchestrator run. They
  uninstall or replace the app.

## Phase 1 — Fresh device against a populated cloud (SY-1, #173; issue step 1)

The point: a device that has never synced must **read** the cloud before it writes. Before the fix
it pushed `playCount`/`rating`/`lastPlayed` = 0 for every song first, and the merge-write replaced
the server's values.

- [ ] **1.1 Cloud holds real numbers.** In the console, confirm R1-R3's `playCount`, `rating` and
  `lastPlayed` are non-zero (from 0.5). Keep that console tab open.
- [ ] **1.2 Make B genuinely fresh.** After 0.4 and the B half of 0.5: uninstall the debug build
  from B (the signatures differ), install the release build, then
  `adb -s <B> shell pm clear com.jpishimwe.syncplayer`, re-grant `READ_MEDIA_AUDIO`
  (`pm grant`; the app declares no `POST_NOTIFICATIONS`), launch. **Expect**: the library status reads `NOT SIGNED IN`,
  and after sign-in `NEVER SYNCED` before the first sync. *Fail looks like*: it reads as already
  synced, or shows plays you did not make. Then B is not a fresh device, and the test below would
  pass for the wrong reason. Backup is off since #180, so clear again, or note it as a finding
  against #180.
- [ ] **1.3 First sync.** Sign in on B, let the library scan finish (song count equals A's), press
  **Sync now** in Settings. Time it. **Expect**: status ends `SYNCED …`, no error text.
  Baseline for #174: record the duration. The old first push took ~106 s for 1,330 songs, one write
  at a time; pull-first, skipping all-zero rows and batched writes should make it much shorter.
- [ ] **1.4 The cloud was not zeroed (the SY-1 check).** In the console, reload R1-R3. **Expect**:
  `playCount`, `rating` and `lastPlayed` are **unchanged** from 1.1. Also **expect** the `songs`
  collection has no new documents for songs B never touched (an all-zero row is not pushed).
  The console shows no collection total, so use its query builder on `users/<uid>/songs`: `rating > 0`
  must return the same rows, and `playCount == 0` must end each page at the same document id. All-zero
  documents left by the old first push are expected.
  *Fail looks like*: any R1-R3 value is 0, a page ends at an earlier id, or the `songs` document count
  jumped by roughly B's library size. #173's defect, and the session's most important result.
- [ ] **1.5 B received the cloud's values.** On B, R1-R3 show the cloud's play counts and ratings.
  **Expect** equal to the console. *Fail looks like*: B shows 0 while the console is right, with
  status `SYNCED` — the silent #127 signature (a defaults-deserialised pull is a no-op that
  loses to the max-wins resolver).
- [ ] **1.6 Playlists arrived intact.** B shows the same playlists as A: same names, same track
  counts, same order. **Expect** no duplicate playlist, no unnamed or empty playlist. *Fail
  looks like*: an empty unnamed playlist per remote playlist, or a populated one blanked — #127's
  destructive path. Duplicates under one `remoteId` would be the schema-v13 regression
  (see [[status]], 2026-12-16).
- [ ] **1.7 History matches, does not double.** B's History row count equals the number of
  distinct plays in the console's `history` collection (ids `{fingerprint}-{playedAt}`; documents
  with older auto-generated ids can be duplicates in the cloud, which the pull applies once —
  count distinct `(fingerprint, playedAt)` pairs, not documents). *Fail looks like*: roughly twice
  the cloud's distinct plays (S2).
- [ ] **1.8 Atomic pull (best effort).** Clear B again, sign in, and turn airplane mode on a second
  or two after pressing **Sync now**. **Expect**: either the status shows an error and B's local
  state is unchanged (still zero plays, still no playlists), or the sync finished completely —
  never "some songs updated, no playlists". Then turn the network on and sync: it completes and
  1.4-1.7 still hold. This is timing-dependent and a pass is weak evidence; the real test is the
  planned emulator integration test (#188, item 4). Skip if the pull finishes before you can
  react, and record "not observable".

## Phase 2 — Propagation on minified builds (#127)

- [ ] **2.1 A → B play count.** On A, play sentinel X past the threshold (`min(150 s, 70 %)` of
  its length) with the app open. **Expect** on A: X shows 1 play and a History entry. Sync A
  (Settings → Sync now). Console `songs/<fp of X>`: `playCount` 1, `lastPlayed` set; one new
  `history` document `{fp}-{playedAt}`.
- [ ] **2.2 B receives it.** Sync B. **Expect** X shows 1 play on B (sort by Plays, or the row
  figure `1×`), and B's History gained one row. *Fail looks like*: `SYNCED` and no change on B
  (silent no-op), or an error in Settings. A stripped constructor used to
  show a raw Firestore message; since `f3bd3f7` such documents are skipped, and a release build does
  not log it, so **that failure is now silent too**. Compare values, never trust `SYNCED` alone.
- [ ] **2.3 B → A play count.** Repeat 2.1-2.2 in the other direction with sentinel Y played on B,
  received on A. Both directions are required: a one-way pass hides a receiver-side bug on the
  other build.
- [ ] **2.4 Rating A → B and B → A.** Rate Z four stars on A, sync A then B: B shows four stars.
  Rate Z five stars on B, sync B then A: A shows five. (Rating is last-write-wins on
  `lastModified`.)
- [ ] **2.5 Playlist A → B.** On A create a playlist with a name containing a non-ASCII character,
  with three songs, one of them added twice if the app lets you. Sync A, sync B. **Expect**: name,
  tracks and order intact on B, the doubled track in both places. In the console the `songs` entries
  have positions 0, 1, 2, … with none repeated (SY-7, fixed in `f3bd3f7`). *Fail looks like*: a repeated
  position, or a missing or moved track.
- [ ] **2.6 Playlist edits and delete.** On B rename it and move a track; sync B, sync A: A matches.
  Delete it on A, sync A, sync B: gone from B (tombstone, `deletedAt` non-zero in the console, not
  a vanished document).
- [ ] **2.7 Characterisation: simultaneous plays (not a pass/fail).** Put both devices in
  airplane mode. Play sentinel song Z to threshold once on each. Reconnect and sync A, B, A.
  Counts are **max-wins**, so Z ends at 1, not 2 (a lost play). Record what you see. This is the
  documented resolver behaviour, not a regression; it is here so nobody is surprised later.
- [ ] **2.8 Characterisation: rating vs play clock (not a pass/fail).** Rate R2 on B, *then* play R2
  to threshold on A (later wall-clock time), sync both. Expected today: A's rating wins because
  the play bumped `lastModified` (S6 / SY-6, #174). Record the winner; the item is filed.

## Phase 3 — History does not double (S2 / SY-2)

- [ ] **3.1 Exact deltas.** Record History row counts on A, B and the console's `history`
  document count, then play three songs past threshold on A. Sync A, B, A, B. **Expect**: A +3,
  B +3, console +3 documents. *Fail looks like*: +6 anywhere, or the console growing on a
  second round of syncs (a pulled event pushed back).
- [ ] **3.2 Idempotence.** Without playing anything, sync A and B three more times each.
  **Expect**: no count anywhere changes. Also open the Plays sort: no song's count moved.
- [ ] **3.3 Old duplicates.** Note (do not fix) any cloud `history` documents with auto-generated
  ids that duplicate a `{fingerprint}-{playedAt}` document. These pre-date the fix and are known
  ([[firestore-schema]]). They must not produce extra rows on either device.

## Phase 4 — Capture while the Activity is dead, and background transport (#131, #94 box 1)

Use sentinel songs not yet played; take a fresh Plays reading before each. Counting is done by
`PlayCountTracker` in `PlaybackService`; one writer. All steps run on A (the phone), then repeat
the first and the last on B if time allows.

- [ ] **4.1 App open: exactly once.** Play a song past threshold with the app in the foreground.
  **Expect** +1 play and one History row, not +2. This is the double-count check (G4 / #134 made
  the repository a singleton before the move).
- [ ] **4.2 Activity swiped away.** Start a song, swipe the app from Recents while it keeps
  playing, let it cross the threshold. Reopen. **Expect** +1.
- [ ] **4.3 No Activity ever created.** Make sure the app process is not alive (swipe from Recents,
  then `adb shell am kill com.jpishimwe.syncplayer`; **do not** `force-stop`, it also blocks
  WorkManager until the next manual launch and would spoil 4.6). Start playback from a path that
  does not open the Activity: the widget's play button (cold-start path), a Bluetooth headset
  button, or Android Auto / the DHU. **Expect** +1 once past threshold; the History tab shows it
  on next open. *Fail looks like*: +0 (counting still tied to the UI).
  `adb shell input keyevent KEYCODE_MEDIA_PLAY` is not a reliable trigger: the active media
  session is usually Samsung Music, not this app.
- [ ] **4.4 Process death mid-song.** Play past the threshold, then kill the process, restart
  playback and resume past the threshold. **Expect** +1 **total**, not +2.
- [ ] **4.5 Loops and skips.** Repeat-one across two loops: +2. Skip back to restart a song that
  already counted: +0. The History tab shows exactly the counted plays.
- [ ] **4.6 Transport with the app closed (#94 box 1).** Following 4.3, with A's app not open,
  play sentinel Z to threshold, then stop playback. **Do not open the app.** Within a few
  minutes the console's `songs/<fp of Z>` shows the new `playCount` (the expedited one-shot on
  playback stop, a `SyncWorker`). Then sync B and **expect** Z's count on B. *Fail looks like*:
  the console is unchanged until A is opened; that is the capture half working and the transport
  half not. Optional evidence: `adb -s <A> shell dumpsys jobscheduler` filtered on
  `com.jpishimwe.syncplayer`. The 12 h periodic job is not waited on; the offline-retry box was
  verified at the OS level on 2026-09-11 and is not re-run here.

## Phase 5 — Library hygiene sync (#93): skipped

Decided 2026-12-23. At that time no screen hid a song, merged an artist or edited a tag, so testing
this would have meant writing documents into the real cloud by hand.

Merging two artist names can be tested with the first release that has #154: a merged artist shows as
one tile on the other device, and undoing the merge brings both names back there. Hiding a song and
editing a tag still have no screen, so their checks wait: a hidden song disappears on the other device,
and undoing that brings it back. The fields are in [[firestore-schema]].

## Phase 6 — Settle and look for strays

- [ ] **6.1 Final sync.** Sync A, B, A, B with no actions between. **Expect** every count from the
  before-snapshot is explained by something you did, and nothing else changed.
- [ ] **6.2 Console sweep.** In `users/{uid}`: any `songs` document with `playCount`, `rating`
  and `lastPlayed` all 0 for a song you never touched; any `playlists` document with an empty
  `name` or no `songs`; two `playlists` documents with the same name that you did not create.
  Record the read count delta from 0.7 as the #174 baseline.
- [ ] **6.3 Put the tablet back.** Unplug the phone, then
  `bash scripts/device-test.sh restore <folder from 0.4>`. It removes the release build and brings back
  the debug APK, its data and permissions. **Expect** `tablet restored and checked.` The app comes back
  **signed out** and without its widget: reinstalling deletes the key that protects the saved sign-in.
  Sign in again. The next sync pulls
  in what the session added. Leave the test plays and ratings: they are real plays in the real cloud,
  accepted on 2026-12-23, and there is no UI to undo them.

## Results

Fill in on the day. Status: ✅ pass · ❌ fail (file an issue, link it) · ⚠ passed with a
note · ⏭ skipped (say why).

| Step | Issue | Status | Observed (value, not a tick) | Notes / link |
|------|-------|--------|------------------------------|--------------|
| Session date | | | 2026-12-23 | |
| Build A / B (version, commit) |  | ✅ | v1.2.1-1, `af2666c`, on both | `f3bd3f7` is included |
| 0.1 minified, not debuggable | #127 | ✅ | B: `flags` has no `DEBUGGABLE` | Not read on A, which only ever gets signed releases |
| 0.2 keep-rule gate green | #127 | ✅ | CI Main 51325606678 and the release run are green |  |
| 0.4 tablet backup (folder) |  | ✅ | `2026-12-23-130956-two-device-1539` | 18 files checked; 1,331 songs, 5 playlists, 988 history rows |
| 0.5 before-snapshot |  | ⚠ | B: 606 songs with plays, 947 plays, 3 rated, 988 history rows. Cloud: 4 rated songs, 26 history documents since 13:00 | No totals for A or the cloud |
| 0.6 same account, rules match | #175 | ✅ | Same account on both; the live rules match `firestore.rules` | |
| 1.2 B really fresh | #173 | ✅ | `NOT SIGNED IN` after install and clear | `NEVER SYNCED` was not reported |
| 1.3 first sync (duration) | #173, #174 | ✅ | Ended `SYNCED`, too quick to notice | Not timed. The old first push took about 106 s |
| 1.4 cloud not zeroed | #173 | ✅ | All 4 rated songs unchanged to the millisecond (plays 2, 2, 2, 1; ratings 4, 4, 5, 5); the zero-play pages unchanged |  |
| 1.5 B received cloud values | #127 | ✅ | All 4 songs equal to the console, including a rating B had never held |  |
| 1.6 playlists intact | #127 | ✅ | Same on both devices |  |
| 1.7 history matches | #173 | ✅ | History matched, no doubling | By comparing the devices, not by a cloud count |
| 1.8 atomic pull | #173 | ⏭ |  | Optional and timing-dependent |
| 2.1-2.2 count A → B | #127 | ✅ | X: 1 play on both, one history row each |  |
| 2.3 count B → A | #127 | ✅ | Y: 1 play on both |  |
| 2.4 rating both ways | #127 | ✅ | Z: 4 stars from A, then 5 from B |  |
| 2.5 playlist A → B, positions (SY-7) | #127, #174 | ⚠ | Non-ASCII name, tracks and order intact | The app does not let a song be added twice, so SY-7 was not exercised |
| 2.6 playlist edit and delete | #127 | ✅ | Rename and move reached A; the delete reached B and survived another sync |  |
| 2.7 simultaneous plays (info) |  | ⏭ |  | Known behaviour |
| 2.8 rating vs play clock (info) | #174 | ⏭ |  | Known behaviour, #174 |
| 3.1 history exact deltas | #173 | ✅ | 3 plays: +3 on A, on B and in the console |  |
| 3.2 idempotent syncs | #173 | ✅ | No change after 3 more syncs of each |  |
| 3.3 old duplicate docs (info) |  | ⏭ |  | Only the documents since 13:00 were listed; none was a duplicate |
| 4.1 once, app open | #131 | ✅ | +1 | Same run as 2.1 |
| 4.2 Activity swiped | #131 | ✅ | +1 on A |  |
| 4.3 no Activity | #131 | ✅ | +1 on B, started from the widget | Run on B so the process could be killed over adb. The event log shows no Activity was created |
| 4.4 process death | #131 | ❌ | **+2 for one listen** on B: 1, then 2, then 3 after a crash at 5:26 and a resume at about 5:28 | #207, fixed the same day and rechecked on the tablet |
| 4.5 loops and skip-back | #131 | ✅ | Two loops +2; going back to the start +0 |  |
| 4.6 closed-app transport | #94 | ✅ | Z: 1 play in the console and on A, with B's app never opened | The upload job ran on pause and took about 1.4 s |
| 5 hygiene | #93 | ⏭ | | Skipped: the app had no screen for it. Merges can be tested with the first release that has #154, the other two cannot |
| 6.1 final sync stable | all | ✅ | Counts agree, nothing else moved |  |
| 6.2 stray documents | all | ✅ | No stray playlists. 18K reads and 711 writes in 24 hours | Writes: see below |
| 6.3 tablet restored |  | ⚠ | Data matches the backup | Signed out, widget gone |

### Found along the way

- **#207, a play counted twice after a restart.** The restored item is treated as "seen below the
  threshold" while its duration is still unknown. The likely cause comes from reading the code.
- **A first sync uploads what it just downloaded.** Pulled rows carry a `lastModified` newer than a
  `lastSync` of 0, so every played song is pushed back: over 600 of the 711 writes, by estimate. The
  values are the same, but a play uploaded by another device in between could be overwritten. Noted on #174.
- **Every sync reads the whole library**, about 1,340 reads, so the free 50K a day is about 37 syncs (SY-4, #174).
- **A play is judged by position, not by time listened** (decided 2026-09-26), so skipping ahead past the
  threshold counts.

## After the session

"Done when" for #188 is the results recorded on #127, #94, #131 and #173, and a note on #93 that its
half was left out on purpose. One comment per issue, quoting only its rows from the table and the console evidence:

| Issue | Can close if | Otherwise |
|-------|--------------|-----------|
| #127 | 1.5, 1.6, 2.1-2.6 pass on minified A and B | Keep open and say which values did not arrive. To see why, check the keep rules: a release build does not log skipped documents |
| #131 | 4.1-4.5 pass | Keep open with the failing case |
| #94 | 4.6 passes (its other boxes are already ticked) | Open, pointing at the transport result |
| #93 | Not tested here. Merges can be tested with the first release that has #154; hiding and tag editing still need a screen, so it stays open | Note that it was left out |
| #173 | 1.4, 1.7, 3.1, 3.2 pass (it is already closed; record the result on it) | Reopen / file a new SY issue |
| #188 | The above is recorded and the runbook edited for anything that was unclear | |

Anything in the "info" rows that surprises you becomes an issue, not a quiet edit here.

## Assumptions

Things the runbook rests on that were not checked on a device. If any is wrong, fix the step.

1. **Both devices run release builds** for the session (the tablet's debug build is replaced).
   If the tablet stays on debug, A (release) still proves the A-receives direction, but B's pull
   is un-minified, so it proves nothing about #127 on B. If you pick that anyway, mark 1.5 and
   2.3 as "B unminified" in the results table.
2. **`device-test.sh restore` can replace a release build with the backed-up debug one.** The script
   has that path (it uninstalls when the signatures differ). **Confirmed 2026-12-23**, except that the
   sign-in and the widget are lost.
3. **The UI that shows a play count** is the `Plays` sort order / row figure `N×`, the Now Playing
   `N PLAYS` label and the History tab. The step text names them from `strings.xml`; the exact
   place to read a count on the day may differ.
4. **Status line wording** (`NOT SIGNED IN`, `NEVER SYNCED`, `SYNCING…`, `SYNCED <time>`,
   `SYNC FAILED`) is taken from `strings.xml`.
5. **Playback stop triggers an expedited sync** (from the #94 design and status). 4.6's "within a
   few minutes" is an assumption about WorkManager scheduling, not a measured bound; the phone's
   battery optimisation or Doze can delay it, which is itself a finding.
6. **`pm clear` yields a fresh device** for sync purposes, i.e. it also drops `last_sync_time`
   (DataStore). 1.2's `NEVER SYNCED` check exists to catch the case where it does not.
7. **The session takes about two hours** and needs the phone on charge and both devices on
   fast Wi-Fi. A guess, not a measurement.

## Decisions

If the session moves, change the date at the top, in the results table and on [[status]]'s Next line.

Decided on 2026-12-23:

| Question | Decision |
|----------|----------|
| Phone backup | The cloud plus the 0.5 snapshot. Nothing in the session uninstalls the phone's app |
| Device B | The tablet on a release build, not an emulator: it already has the same music |
| Hygiene (#93) | Skipped until the app can make those edits. From the first release that has #154 it can make merges, not the other two |
| Test plays and ratings in the real cloud | Accepted. Only a few songs are touched |

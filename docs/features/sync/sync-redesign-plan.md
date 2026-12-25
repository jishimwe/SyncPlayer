---
type: plan
feature: sync
status: planned
tags:
  - type/plan
  - status/planned
  - feature/sync
---

# Sync redesign - Plan

> **Waiting for approval. Nothing is built.** Issues: #174 (all sync faults) and #233 (changes made
> during a sync). Today's sync is described in [[sync-design]], and the question that started this in
> [[sync-many-sources-notes]].

## Context

Sync decides what is new by comparing times. One time often stands for several things, so changes get
lost. A first fix for #233 kept that idea and failed six reviews.

This plan stops using times to decide what is new:

- **What to send** is found by counting changes, not by looking at a clock.
- **What to fetch** is found with the server's time, never a device's.
- **Every cloud document has one writer, or never changes**, so no device can overwrite another's change.
- **Plays are counted one by one**, so sending a play twice cannot count it twice.

A clock is still used for one thing: choosing between two ratings (or names, or positions) set on two
devices that did not know about each other.

## Scope

**Included:** plays, ratings, listening history, playlists, hidden songs, tag edits and artist merges,
between SyncPlayer devices, in a form that more sources can join. The move from today's data.

**Excluded:** building the MusicBee or YouTube Music side, any visible change to a screen, and
automatic matching of songs whose tags differ.

## Decided

Answered by the maintainer on 2026-12-25:

| Question | Answer |
|----------|--------|
| Which play count does a song start from? | The higher of today's count and the plays in the listening history |
| Two files with identical tags? | They share one rating and one play count |
| A playlist is deleted on one device and edited on another that did not know? | The playlist comes back, with the edit |
| One device updated, the other not? | They pause: changes cross over once both are updated |

Two earlier answers on #233 stay valid: changes that were already missed are sent too (each kind when
it moves to the new layout), and the design must hold for more than three sources.

## What the code does today

Checked by reading `main` at `ff865c3`. Nothing here was reproduced on a device.

| Claim | Holds? | Where |
|-------|--------|-------|
| A change made during a sync can be missed for good (#233) | Yes | `SyncOrchestrator.sync` stores the time *after* the push |
| A play moves the rating's clock (S6) | Yes | `SongDao.incrementPlayCount` sets `lastModified`; `ConflictResolver` compares ratings by it |
| Plays from two devices do not add up | Yes | `ConflictResolver` keeps the highest count |
| A play uploaded late is never fetched (#237) | Yes | `pullHistoryEvents` filters on `playedAt` |
| Every sync reads all songs and playlists (S3) | Yes | About 1,340 reads each |
| A device forgets playlist songs it does not have | Yes, and worse | The pulled playlist looks new to the same sync, so the short list can go back **without any edit** |
| The last writer wins, not the last editor | Yes | A push does not look at what changed since its pull |
| Two syncs can overlap (#242) | Yes | Three WorkManager names, and no lock in `SyncOrchestrator` |
| A missing file gets a new clock without an edit | Yes | `softDeleteSongs`. A re-linked file does too, in `LibraryReconciler.relink` |
| `FieldValue.increment` counts a repeated play twice | Yes | [[android-prereqs-plan]] accepts this; this plan replaces that step |

Found on top of those:

- **Offline, a fetch can look like an empty cloud.** The reads use Firestore's default, which falls back
  to its cache, and gives an empty result for a collection it never cached.
- **Changes made offline can land much later.** Firestore queues them, so an old value can overwrite a
  newer one hours afterwards.
- **History of songs a device lacks is thrown away**, and never asked for again.
- **An unsent rating of a file that goes missing is never sent**, because sync skips such rows.
- **A play is two separate writes**, count and history, so a crash in between leaves only one.
- **A cancelled sync is reported as a failed one**, because the cancellation is caught as an error.

**Real numbers**, from a tablet backup of 2026-12-25: 1,331 songs, 606 of them played, 947 plays by count
and 988 by history, 3 rated songs, no files with identical tags, 4 live playlists of 8 to 25 songs,
and one deleted playlist of 1,063 entries. Count and history disagree for 368 songs. The tablet's
Firestore cache holds 1,336 song, 7 playlist and 3,251 history documents. Most of those history documents are old
duplicates.

## How it will work

### 1. What a device still has to send

Each thing that syncs gets two numbers in a new table, `sync_changes`:

- `changed` goes up by one with every local edit, **in the same database transaction as the edit**.
- `sent` is the last number the cloud confirmed.

Something is waiting when `changed` is higher than `sent`. A sync reads the value and its number together,
sends the value, and stores **that** number as `sent`. An edit made in the meantime has a higher
number, so it is still waiting. That is the whole fix for #233, and no clock is involved.

A fetched change never touches `changed`, so nothing is sent back just because it was downloaded.

Plays never change once made, so a play only needs a yes/no mark: sent or not.

### 2. What a device still has to fetch

Every document carries `updatedAt`, filled in by the server. A sync goes like this:

1. Write this device's own document in `devices`, and read back the server's time.
2. Fetch, from the server only, every document stamped since the saved position.
3. Merge a page and save the new position **in one transaction**.
4. Send what is waiting. Mark it as sent when the cloud confirms.

The new position is the server time from step 1, **minus 10 minutes**. The margin is needed because
Firestore stamps a write when it starts processing it, and it becomes visible a little later. Google's
limit for a transaction is 270 seconds, so 10 minutes is safe. Reading a document twice does no harm.

A long first fetch goes in pages of 500 and remembers the last document, so it continues where it stopped.

### 3. One writer for each document

| Document (under `users/{uid}/`) | Written by | Holds |
|---------------------------------|------------|-------|
| `history/{song}-{playedAt}` | the device that made the play, or one that joins. The play itself never changes | the play, plus `counted` and `updatedAt` |
| `songStates/{song}_{device}` | that device only | starting count, rating, hidden, tag edits, earlier tags |
| `playlistStates/{playlist}_{device}` | that device only | name, deleted or not, every song with its place |
| `aliasStates/{artist}_{device}` | that device only | an artist merge |
| `devices/{device}` | that device only | name, app version, last sync |

`{song}` is today's fingerprint. `{device}` is a random id kept in the same database as the data, so
the two are always wiped together.

A device writes its **whole view** of a song or playlist, and every reader merges the views. Merging
gives the same result in any order and any number of times. This is why late, repeated or overlapping
writes are harmless.

**A device also reads its own documents back.** Two cases need it:

- An old copy of the database was put back, as `device-test.sh` does. The device gets back what it had
  sent.
- A late write replaced a newer one of its own. The document then carries a lower number than `sent`,
  and the device sends it again.

### 4. Plays

The plays themselves are the count:

> **plays = starting number + new plays + totals from other players**

- **Starting number**: the higher of the old play count and the old plays in the history. Each device
  reports its own, and the highest is used.
- **New plays**: one document each, marked `counted`. All devices add up exactly.
- **Totals from other players**: for a source that only knows a total, such as MusicBee's own counter.
  Each has one number, replaced and never added to. This also fits the separate YouTube count that is planned.

A play is saved with its history row in one transaction, and touches nothing else. So it cannot affect
a rating any more.

*Why not one count per device, as the notes suggested?* That also adds up, but a restored database would
count wrongly. Every device already receives every play for its history, so this costs nothing extra.

### 5. Ratings, hidden songs, tag edits, names and positions

Each has its own time, set only by an edit of that thing. The newest wins. The time of a new edit is
**this device's clock, or one more than the time it replaces, whichever is later**. So an edit
always beats the one the user was looking at, even on a device whose clock is wrong.

"Never rated" has time 0. "Rating cleared" has a real time. They can no longer be confused.

### 6. Playlists

- **Edits are kept per song**, not per list. Adding on one device and moving on another both survive.
- **Songs a device does not have stay in the list.** They are not shown there, but are kept and sent on.
- **Adding and removing are counted per device.** A removal notes which additions it knew about. An
  addition it did not know about survives. Deleting a playlist follows the same rule.
- **Each song has its own place** as a sort key that fits between its neighbours. A move changes one
  song, not the whole list.
- A song that is in a list twice keeps both places, numbered 1 and 2.
- A playlist gets its cloud id when it is created, not after its first upload.

### 7. Songs and files

The synced facts move to tables keyed by the song's tags (`song_state`, `playlist_entry`, and
`listening_history` with a `fingerprint` column). The columns the screens read today (`songs.playCount`,
`songs.rating`, `playlist_songs` and so on) stay as **display copies**, refreshed in the same transaction.
No screen changes, and the old columns are also the way back.

| Case | What happens |
|------|--------------|
| Files with identical tags | One record, so both show the same rating and count |
| A file goes missing and returns | Its record is untouched. No clock moves, and unsent edits still go out |
| A file returns under another id | It finds its record by its tags |
| A song this device never had | Its record, history and playlist places are kept until the file arrives |
| A file's tags change | The new song points to the old one and includes its plays, rating and playlist places. A retag never lowers the number you see |

The last row matters because tags are edited on the PC. If both devices retag the same file, both write the same
pointer, so nothing is counted twice. A file that gets a new id **and** new tags at once is not
recognised, as today.

## When two edits conflict

| Conflict | Which wins | Why |
|----------|------------|-----|
| Two plays | Both count | Nothing to choose |
| Two ratings, one made after seeing the other | The later one | It was a deliberate change |
| Two ratings, neither device knew of the other | The newest by device clock | There is no better information. The other stays in the cloud until that device next changes the song |
| Song removed here, moved there | Removed | A move is not a new addition |
| Song removed here, added there without knowing | Added | An addition is never lost silently |
| Playlist deleted here, edited there without knowing | The playlist comes back | Decided 2026-12-25 |
| Same song moved on both, or both renamed | The newest | Only one place or name is possible |
| Both rated the same song during the pause | The device with the new version | The old version's clock cannot be trusted |

**A wrong device clock** can only pick the "wrong" winner in the rows that say newest. It can no longer hide
a change. It also dates a play wrongly in the history, as today.

## Moving today's data

Old cloud data in `songs`, `playlists` and `artistAliases` is **never changed or deleted** by the new
version. `history` keeps its place and only gains documents and fields that the old version ignores.

The first time a device syncs a kind of data in the new layout, it **joins**:

1. Fetch everything already in the new layout.
2. Read the old layout once and merge it with what the device has.
3. Mark whatever the new layout lacks as waiting, then send it as usual.

It can stop anywhere and start again, because nothing in it adds up or removes.

- **Joining only adds.** It never removes a song from a list, and never replaces a rating with "none".
- **Old times are kept in seconds, new ones in milliseconds.** So an old rating always loses to one made in
  the new version, and the order among old ones stays.
- **Changes missed by #233 are recovered here**, because the device compares all it has.
- **One device updated first:** it joins and works alone. The other goes on with the old layout. When it
  is updated, it joins too and brings its changes. A device that was wiped instead of updated is
  covered as well, because every join reads the old layout.

**What can come back:** a song removed from a playlist, or a rating cleared, on the *old* version during the
pause. To avoid it: sync both devices, update both, then sync both.

**Another account:** the saved positions belong to one account. Signing in to another one makes the device
join there with everything it has. Nothing doubles when you switch back.

### Undoing it

Android does not install an older version over a newer one, so undoing means a new release.

| After | How to go back |
|-------|----------------|
| Step 1 or 2 | Revert the code. The old times are still kept up to date, and the new tables are ignored |
| Steps 3 to 6 | Release the old sync again. It finds its cloud data untouched and its columns filled, and must send everything once |
| Step 7 | No way back to the old layout. That is why it comes last, and only with your go-ahead |

Before the first test run, the tablet is backed up with `device-test.sh`. The phone cannot be copied, so for
it the untouched old cloud data is the way back.

## Cost

Free per day: 50,000 reads and 20,000 writes. A query costs at least one read.

| | Today | New |
|--|-------|-----|
| A sync with nothing new | about 1,340 reads | 5 reads, 1 write |
| One play | 2 writes | 1 write, 1 read per device |
| Two devices, 40 syncs each, 100 plays a day | about 107,000 reads, **over the limit** | under 1,000 reads, about 200 writes |
| Each extra source, same use | about 54,000 reads | about 300 reads, 40 writes |
| Joining, both devices together, once | - | about 11,000 reads, 2,000 writes |

These are calculated from the numbers above, not measured. Step 3 measures them.

**The limit that will come:** a new device reads every play ever made. At 50 plays a day that is about 18,000 a
year, so after roughly two and a half years a first sync takes more than one day. It would continue the next day by itself. The
remedy is to bundle old months into one document each. It needs no change to this design, and is not built now.

A playlist document may hold 1 MiB, by estimate about 6,000 songs. Each playlist is sent separately, so one that is too
large stays waiting and does not block the others.

## Tasks

Each step is one worktree and one PR, with the gates, `instrumented.yml` and a fresh review. Each
works alone on `main`. Every step is tier 3, so you approve each PR.

1. **Send what changed, by number. Closes #233.** `sync_changes`, and a sent mark on history. One sync at a
   time. Playlist id chosen at creation, M3U import in one transaction, rename changes only the name.
   Missing and re-linked files no longer get a new clock. Fetch from the server only. A cancelled sync
   is not an error. The cloud layout does not change. It also stops short playlists going back without
   an edit, and the first sync uploading what it downloaded.
   *On update*: rows waiting by the old rule are marked, and all history is sent once, which is harmless,
   in batches of 500. From the unmerged branch it takes `setRemoteId`, the batching of history, and the tests
   `SyncChangeDuringSyncTest`, `SyncStoredStateTest` and `SyncRepositoryImplTest`, adapted.
2. **Store each song's fingerprint, and remember earlier tags.** Nothing visible, no cloud change.
3. **Fetch by server time, history first.** `devices`, saved positions, pages, joining, accounts, and unreadable
   documents. History is kept for songs the device lacks. Turns Firestore's own disk queue
   off, because step 1 replaces it. Adds the Firestore emulator tests.
4. **Songs: plays add up, ratings have their own time.** `song_state` and `songStates`, with hidden songs and
   tag edits. Files with identical tags share one record.
5. **Playlists, song by song.** `playlist_entry` and `playlistStates`.
6. **Artist merges.** `aliasStates`. The cleaned-up merge list becomes a display copy that is never sent. Before #154.
7. **Clean up**, after some months and with your go-ahead: stop reading the old layout, delete it, and write the
   rules for outside players.

**Releases:** step 1 can go out by itself, and should, with step 2 or without. Steps 3 to 6 go out together, so
there is one pause and one update day. The two-device check comes after that release, and you do it.

**If a step fails its review twice for the same cause, work stops** and comes back to this plan.

### What closes what

| Item | Step |
|------|------|
| #233, #241, #242, first sync uploads what it downloaded, two syncs overlap, a missing file's new clock | 1 |
| Reads of the whole library (S3), late plays (#237), stored time per account, no adapter tests (TS-2) | 3, and S3 is complete after 6 |
| Shared clock (S6), lost plays, identical tags | 4 |
| Songs a device lacks, two playlist edits | 5 |
| Last writer wins | 4, 5 and 6, for each kind of data |
| Unreadable documents overwritten | 3 to 6. A device never writes another's document |
| Serial pushes (S4), repeated positions (S7), one bad document stops sync (SY-8) | Already on `main` since `f3bd3f7`, except that playlists are still sent one by one |

## Rules, what would break them, and the test

| Rule | The case that breaks it | Test | Step |
|------|-------------------------|------|------|
| Store the number that was sent, not the current one | An edit while the send is on its way | Edit at every point of a sync, then sync again | 1 |
| Read value and number together | An edit between the two reads | Same test, with the reads split | 1 |
| Every edit counts up in its own transaction | A new writer that forgets it | One test per writing function, checking that something waits | 1 |
| One sync at a time | "Sync now" during a background sync | Two syncs at once give one upload | 1 |
| A stop at any point loses nothing | Stopped after sending, before confirmation | Cancel at each step, then sync again | 1, 3 to 6 |
| The fetch position comes from the server, before the fetch | A device clock one year off; an upload during the fetch | Both cases, with a fake server clock | 3 |
| Go back 10 minutes | An upload stamped early and visible late | Hold back a commit past another device's sync | 3 |
| Data and position are saved together | A crash between them | Fail inside the transaction | 3 |
| A first fetch continues | Stopped after every page, with 600 documents on one stamp | It finishes and misses none | 3 |
| Offline is not empty | A first sync without a connection | It fails and marks nothing as sent | 1, 3 |
| Read your own documents back | An old database is restored; an old write lands late | Both cases, then compare devices | 4 |
| **A waiting change stays waiting when its number is already taken** | Restore a backup, then rate: same number as in the cloud | The exact case, found by the model below | 4 |
| A play counts once | Sent twice; two devices with identical plays to send | Totals stay exact | 3, 4 |
| The starting number is a highest value | Both devices join at once; one joins weeks later | Same total in every order | 4 |
| A new edit beats what it replaces | This device's clock is an hour behind | Rate after seeing a "future" rating | 4 |
| Joining only adds | A device with an empty rating or a short list joins last | Nothing disappears | 4, 5 |
| Tags changed twice, or back again | Pointers that form a circle | The total is right, and it ends | 4 |
| An unknown addition survives a removal | Remove, add again and remove, against an add elsewhere | Every order of two devices | 5 |
| An unknown edit survives a deletion | Delete against rename, add and remove | Every order of two devices | 5 |
| Songs a device lacks stay | It reorders the visible part and sends | The missing songs keep their place | 5 |
| Places never run out | 1,000 insertions at the same spot | Order stays right | 5 |
| An unreadable document is left alone | A damaged document from another device | It is skipped, remembered, tried again and not overwritten | 3 |
| Accounts stay apart | Switch account, and back | Everything is sent, and no total changes | 3, 4 |
| Display copies match the facts | Any of the above | Compare both after every test | 4, 5 |

**Two devices in every order.** Step 1 adds a test that runs the real sync code for two devices against a fake
cloud, tries every order of their steps, and stops at each one. Later steps add their cases to it.

**The real Firestore code** is tested from step 3 against Google's local Firestore emulator, inside
`instrumented.yml`. The project name starts with `demo-`, so it cannot reach the real cloud.

### Already tried, before writing this

A small throwaway model of these rules ran two devices through every order of up to three edits each, with
their syncs. Most cases also had one crash and one late upload, and three restored an old database: 12 cases, about 7.1 million states.

- **All 12 cases pass**: no lost play, no lost edit, both devices equal, and the conflict rules above hold.
- **Each of the 8 rules it covers was switched off once, and a loss was found every time.** So the model does
  notice. One of them, the fetch position, showed only in a separate run without the 10-minute margin, which hides it.
- **It found one real mistake**, the bold row above. That rule was added because of it.

It does not cover joining, changed tags, missing files, a third device or the real Firestore. The tests must.

## Effect on other plans

- **[[android-prereqs-plan]], tier 3** (`FieldValue.increment`) must not be built: step 4 replaces it. The status
  document in its tier 2 can use `devices`. Its fingerprint fixture stays.
- **[[musicbee-plugin-plan]]** sends its plays as `history` documents and its own counter as a total,
  instead of increments.
- **YouTube Music:** the separate YouTube count fits as a total from another player.
- **Any outside player:** write only your own documents, use the server's time stamp, and never delete. Whether
  one may edit playlists is decided in its own plan. The layout allows it.
- **#176** (database groundwork) touches the same tables. Whichever comes second adapts.

These plans are not edited here, because the main checkout holds unsaved work on them.

## Dependencies

No new library in the app. One new tool in CI, for tests only: the Firebase command line (`firebase-tools`),
which runs the Firestore emulator. Its version is checked and pinned in step 3.

## Verification

- Every step: `/gates`, `instrumented.yml` on the branch, and a fresh `code-reviewer`.
- Database changes: a test that upgrades a filled database, and one that compares it with a new one.
- Steps 3 to 6: a run on the tablet with a debug build that uses the emulator, never the real cloud.
- Step 3: count the reads and writes of a sync and compare them with the table above.
- After the release with steps 3 to 6: a new [[two-device-runbook]] session on phone and tablet, by the maintainer.

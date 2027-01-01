---
type: plan
feature: sync
status: in-progress
tags:
  - type/plan
  - status/in-progress
  - feature/sync
---

# Sync redesign - Plan

> **Steps 1 to 6 are on `main`.** v1.4.1-1 has steps 1 and 2 only. Steps 3 to 6 ship together, after a
> phone-to-tablet test. Step 7, the clean-up, comes later. Issues: #174 (all sync faults) and #233 (changes made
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
| One of those two files is hidden, or its tags are corrected in the app? | Only that file changes, and only on that device |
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
and two deleted ones: one of 1,063 entries, and one of 2 that was never uploaded. Count and history
disagree for 368 songs. The tablet's Firestore cache holds 1,336 song, 7 playlist and 3,251 history
documents. Most of those history documents are old duplicates.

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

Every new document carries `updatedAt`, filled in by the server. A sync goes like this:

1. Write this device's own document in `devices`, and read back the server's time.
2. Fetch, from the server only, every document stamped since the saved position.
3. Merge a page and save the new position **in one transaction**.
4. Send what is waiting. Mark it as sent when the cloud confirms.

The new position is the server time from step 1, **minus 10 minutes**. The margin is needed because
Firestore stamps a write when it starts processing it, and it becomes visible a little later. Google's
limit for a transaction is 270 seconds, so 10 minutes is safe. Reading a document twice does no harm.

A long first fetch goes in pages of 500 and remembers the last document, so it continues where it stopped.

**Unconfirmed writes are ignored when fetching.** Firestore shows a device its own unsent writes, even in a
read that goes to the server. Without this rule, a device could take its own write for a confirmed one,
and lose it when the app is closed. This rule starts in step 1.

### 3. One writer for each document

Everything new lives under `users/{uid}/sync/2/`, next to today's data:

| Document | Written by | Holds |
|----------|------------|-------|
| `plays/{song}-{playedAt}` | the device that made the play, or one that joins. The play itself never changes | the play, and whether it is `counted` |
| `songStates/{song}_{device}` | that device only | starting count, last played before the move, rating, hidden, tag edits, earlier tags |
| `playlistStates/{playlist}_{device}` | that device only | name, deleted or not, every song with its place |
| `aliasStates/{artist}_{device}` | that device only | an artist merge |
| `devices/{device}` | that device only | name, app version, last sync |

`{song}` is today's fingerprint. `{device}` is a random id kept in the same database as the data, so
the two are always wiped together. If the database turns up on another device, that device takes a new id.

A device writes its **whole view** of a song or playlist, and every reader merges the views. Merging
gives the same result in any order and any number of times. This is why late, repeated or overlapping
writes are harmless.

**A device also reads its own documents back.** Two cases need it:

- An old copy of the database was put back, as `device-test.sh` does. The device gets back what it had
  sent.
- A late write replaced a newer one of its own. The document then carries a lower number than `sent`,
  and the device sends it again.

Plays get a new collection because the old version replaces whole `history` documents. Sharing that
collection would let it erase the new fields, and a play would then count twice.

### 4. Plays

The plays themselves are the count:

> **plays = starting number + new plays + totals from other players**

- **New plays** are those made after the update that brings step 4. Each is one document, marked `counted`.
  All devices add up exactly.
- **Starting number**: the higher of two numbers. One is the highest play count any device had **at that update**,
  frozen there. The other is how many different older plays the devices know together. Under linked tags (part 7),
  two old plays with the same time are one play.
- **Totals from other players**: for a source that only knows a total. Each has one number, replaced and
  never added to. This also fits the separate YouTube count that is planned.

**A source reports a play once: as a single play, or inside a total, never both.** If SyncPlayer's count is
written into another player, that player leaves it out of the total it reports.

A play is saved with its history row in one transaction, and touches nothing else. So it cannot affect
a rating any more.

*Why not one count per device, as the notes suggested?* That also adds up, but a restored database would
count wrongly. Every device already receives every play for its history, so this costs nothing extra.

**What stays inexact:** plays made on two devices *before* the update add up only if the history has them
all. Today's count and history disagree for 368 songs, so an old total can be a little low. It is never lower
than what a device showed.

### 5. Ratings, hidden songs, tag edits, names and positions

Each has its own time, set only by an edit of that thing. The newest wins. The time of a new edit is
**this device's clock, or one more than the time it replaces, whichever is later**. So an edit
always beats the one the user was looking at, even on a device whose clock is wrong.

If two times are equal, the higher device id wins, so all devices choose the same one. Two ratings from before the
move carry no device id, so there the higher rating wins.

"Never rated" has time 0. "Rating cleared" has a real time. They can no longer be confused.

### 6. Playlists

- **Edits are kept per song**, not per list. Adding on one device and moving on another both survive.
- **Songs a device does not have stay in the list.** They are not shown there, but are kept and sent on.
- **Every addition and every edit has its own random id.** A removal notes the ids it knew about. An
  addition it did not know about survives. Deleting a playlist follows the same rule.
- **Each song has its own place** as a sort key that fits between its neighbours. A move changes one
  song, not the whole list. Songs with the same key are ordered by their own id.
- A song that is in a list twice keeps both places, numbered 1 and 2.
- A playlist gets its cloud id when it is created, not after its first upload.

The songs are stored as one text field, because Firestore allows only 40,000 index entries in a document and
would index every song several times.

### 7. Songs and files

The synced facts move to tables keyed by the song's tags (`song_state`, `playlist_entry`, and
`listening_history` with a `fingerprint` column). The columns the screens read today (`songs.playCount`,
`songs.rating`, `playlist_songs` and so on) stay as **display copies**, refreshed in the same transaction.
No screen changes, and the old columns are also the way back.

| Case | What happens |
|------|--------------|
| Files with identical tags | One record, so both show the same rating and count |
| One of them is hidden, or its tags are corrected in the app | Only that file changes, on that device only. The cloud cannot tell the two apart. A change that arrives from another device applies to both, except where a file has its own |
| A file goes missing and returns | Its record is untouched. No clock moves, and unsent edits still go out |
| A file returns under another id | It finds its record by its tags |
| A song this device never had | Its record, history and playlist places are kept until the file arrives |
| A file's tags change | The new song points to the old one and takes over its plays, rating and playlist places |

**How the pointer works.** It says: "the new tags include everything the old ones had up to this moment". The moment
is the device's clock, or the newest play or rating known for the old tags, whichever is later. If devices wrote
different moments, the latest counts.

- The number you see never drops because of changed tags, even after a wrong clock was corrected.
- If another file still has the old tags, its *later* plays stay its own. One exception: if two devices change the
  tags at different times, plays in between can show under both songs. No play is lost.
- Of the starting numbers, the highest counts. They are not added, because two devices often report the same
  plays under old and new tags. So when two *different* songs get the same tags, their old counts do not add
  up. Their new plays do.
- A place in a playlist keeps the tags it was added with. It shows the file that has exactly those tags, or else
  the one that points to them. If a playlist reaches one file through both, it is shown once.

Tags changed before step 2 are not recognised, nor is a file that gets a new id **and** new tags at once.
On the tablet, five cloud songs match no file. None of them has a play or a place in a playlist.

## When two edits conflict

| Conflict | Which wins | Why |
|----------|------------|-----|
| Two plays | Both count | Nothing to choose |
| Two ratings, one made after seeing the other | The later one | It was a deliberate change |
| Two ratings, neither device knew of the other | The newest by device clock | There is no better information. The other stays in the cloud until that device next changes the song |
| Two ratings from *before* the move | The one whose song changed last | The old data has no time for the rating itself, so a play may have decided it. The tablet has 3 rated songs |
| Song removed here, moved there | Removed | A move is not a new addition |
| Song removed here, added there without knowing | Added | An addition is never lost silently |
| Playlist deleted here, edited there without knowing | The playlist comes back | Decided 2026-12-25 |
| Same song moved on both, or both renamed | The newest | Only one place or name is possible |
| Rated in the new version here, in the old version there | The new version | The old version's clock cannot be trusted. This includes clearing a rating |

**A wrong device clock** can only pick the "wrong" winner in the rows that say newest. It can no longer hide
a change. As today, it also dates a play wrongly in the history, and can delay the sync on opening the app. The
12-hour sync still runs.

## Moving today's data

The old collections (`songs`, `playlists`, `artistAliases`, `history`) are **never written again** by the new
version. The old version does not see the new ones. So neither can damage the other.

**Step 1 prepares this.** It writes down every unsent playlist edit as it is made: which song was added or removed, or
that the list was renamed, reordered or deleted. Each note carries the change number of its edit, and goes only when
the cloud confirms that number. A noted removal counts for all linked tags of the song. Ratings get their own number
in `sync_changes`, so an unsent clearing is visible too.

Working the edits out later, by comparing lists, was tried and rejected. It takes a song the device lacks for a
removal.

**Edits that #233 made the app miss** have no note. So the first sync with step 1 compares each playlist with its cloud
copy:

- If the list on the device is newer, songs that only the device has are noted as added. Its name, order and deletion
  are noted too. These notes go out when the device joins.
- A playlist without a cloud copy is sent as a whole.

The join repeats this comparison for lists with nothing waiting, because in step 1 an older list can still land on a
newer one. Missed ratings need no note, because joining compares every rating anyway.

The first time a device syncs a kind of data in the new layout, it **joins**:

1. Fetch everything already in the new layout.
2. Add the old cloud copy. Everything from it carries one shared mark, "old", on every device. So a song that was
   already removed in the new layout stays removed.
3. Add this device's own unsent edits from the notes, removals included. The notes are used once, then deleted.
4. Mark whatever the new layout lacks as waiting, then send it as usual.

It can stop anywhere and start again, and a device can join months later.

- **Old times are kept in seconds, new ones in milliseconds.** So an old rating always loses to one made in
  the new version, and the order among old ones stays.
- **An old empty rating never replaces a rating**, because the old data cannot tell "cleared" from "never rated".
  The exception is this device's own unsent clearing.
- **One device updated first:** it joins and works alone. The other goes on with the old layout. When it
  is updated, it joins too and brings its changes. A device that was wiped instead of updated is
  covered as well, because every join reads the old layout.

**What can still go wrong with old data:**

- Something removed, deleted or cleared **on the old version** comes back if it was synced there after the other
  device had moved. The same goes for a cleared rating that the other device had not fetched before its update.
- The other way round: a song removed in the new version, then added again and synced on the old one, stays removed.
- If both devices had added the same song to a list on the old version, removing it once removes it for both.
- A song removal that #233 made the app miss comes back. So can one from a device that never synced with step 1.
- If one device has a missed edit in a list, songs that the other device removed from that list come back.
- An edit whose confirmation never arrived is sent again. If the other device undid it in between, it returns.
- If one of two files with identical tags had its rating cleared, the rating of the other file wins.
- What the old version had already overwritten stays lost. This includes a song that the device still shows, but
  that a newer list in the cloud no longer has.

To avoid nearly all of these: install step 1 on both and sync them, update both on the same day, then sync both again.

**Another account:** the device remembers which account it synced with. When that changes, it clears its
position and all its "sent" marks, and joins again, this time without notes. It also reads the old layout of that
account. This happens on switching back too, and nothing doubles.

### Undoing it

Undoing means a **new release with the old behaviour**. It keeps the new database version and tables. The
older code itself could not open the upgraded database, and the app would crash at the start.

| After | How to go back |
|-------|----------------|
| Step 1 or 2 | Switch back to comparing times, which are still kept up to date, and send everything once that is newer than its cloud copy |
| Steps 3 to 6 | Bring back the sync of step 1. Its cloud data is untouched, and the new version kept the old columns and their times up to date. It sends everything once that is newer than its old cloud copy. Playlists are built from the new tables, so songs a device lacks stay in them |
| Step 7 | No way back to the old layout. That is why it comes last, and only with your go-ahead |

"Newer" matters: sending every list again would put short lists over full ones.

**Going forward again** uses a fresh place (`sync/3/` instead of `sync/2/`) and empty new tables. All devices join as if
for the first time. Everything until then counts as old data, plays already marked `counted` included, and the counts
shown at that moment become the starting numbers. So plays made in between are neither lost nor doubled. Before the
tables are emptied, every playlist in them that is newer than its old cloud copy is noted as this device's own edits,
songs it lacks included. So a device that skipped the undo loses nothing either.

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
| Joining, both devices together, once | - | about 14,000 reads, 2,200 writes |

These are calculated from the numbers above, not measured. Step 3 measures them.

**The limit that will come:** a new device reads every play ever made. At 50 plays a day that is about 18,000 a
year, so after roughly two and a half years a first sync takes more than one day. It would continue the next
day by itself. The remedy is to bundle old months into one document each. It needs no change to this design,
and is not built now.

A playlist document may hold 1 MiB, by estimate about 6,000 songs, removed ones included. Each playlist is sent
separately, so one that is too large stays waiting and does not block the others. The sync then ends as failed,
which the app already shows, and the message names the playlist.

## Tasks

Each step is one worktree and one PR, with the gates, `instrumented.yml` and a fresh review. Each
works alone on `main`. Every step is tier 3, so you approve each PR.

1. **Send what changed, by number. Closes #233.** The cloud layout does not change.
   - `sync_changes`, with one number for each group of fields that is sent on its own (#150), one for ratings, and a
     sent mark on history. A re-linked file takes its numbers along.
   - The notes on unsent playlist edits, and the comparison for edits missed earlier.
   - A cloud list replaces the one on the device only if it is newer, not equally new. If it replaces a waiting one,
     nothing is left to send. So a short list cannot go back afterwards.
   - One sync at a time. A cancelled sync is not an error. Fetch from the server only, and ignore
     unconfirmed writes.
   - Playlist id chosen at creation, M3U import in one transaction, rename changes only the name.
   - Missing and re-linked files no longer get a new clock, and unsent edits of missing files are sent.
   - Files with identical tags send one merged document: the highest count, and the rating
     that waits. If none waits, the newest one that is not empty.
   - *On update*: rows waiting by the old rule are marked, and all history is sent once in batches of 500, which
     is harmless.
   - From the unmerged branch it takes `setRemoteId`, the batching of history, and the tests
     `SyncChangeDuringSyncTest`, `SyncStoredStateTest` and `SyncRepositoryImplTest`, adapted.
2. **Store each song's fingerprint, also on every play in the history, and remember earlier tags.** Nothing visible, no
   cloud change.
3. **Fetch by server time, history first.** `plays` and `devices`, saved positions, pages, joining, accounts,
   and unreadable documents. No play is marked `counted` yet. History is kept for songs the device lacks. Turns
   Firestore's own disk queue off, because step 1 replaces it. Adds the Firestore emulator tests.
4. **Songs: plays add up, ratings have their own time.** `song_state` and `songStates`, with hidden songs and
   tag edits. The database upgrade freezes the starting numbers. Files with identical tags share one record: the
   highest count and the newest rating that is not empty.
5. **Playlists, song by song.** `playlist_entry` and `playlistStates`.
6. **Artist merges.** `aliasStates`. The cleaned-up merge list becomes a display copy that is never sent. Before #154.
7. **Clean up**, after some months and with your go-ahead: stop reading the old layout, delete it, and write the
   rules for outside players.

**Releases:** steps 1 and 2 go out together, soon. Both devices should run that release and sync before the next.
Steps 3 to 6 go out together, so there is one pause and one update day. The two-device check comes after that
release, and you do it.

**Known and left alone after step 1**, so a review should not count them as new faults: a play still moves the
rating's clock, the last writer still wins between a fetch and a send, a playlist sent after a real edit still
lacks the songs this device does not have, and every sync still reads everything. Steps 3 to 5 fix these.

**If a step fails its review twice for the same cause, work stops** and comes back to this plan.

### What closes what

| Item | Step |
|------|------|
| #233, #241, #242, first sync uploads what it downloaded, two syncs overlap, a missing file's new clock | 1 |
| Reads of the whole library (S3), late plays (#237), stored time per account, no adapter tests (TS-2) | 3, and S3 is complete after 6 |
| Shared clock (S6), lost plays, identical tags | 4 |
| Songs a device lacks, two playlist edits | 5 |
| Last writer wins | 4, 5 and 6, for each kind of data |
| One bad document stops sync (SY-8) | Fixed on `main` for songs and playlists (`f3bd3f7`), and history skips a bad one too. Remembering and retrying a skipped history document is step 3 |
| Unreadable documents overwritten | 3 to 6. A device never writes another's document |
| Serial pushes (S4), repeated positions (S7) | Already on `main` since `f3bd3f7`, except that playlists are still sent one by one |

## Rules, what would break them, and the test

| Rule | The case that breaks it | Test | Step |
|------|-------------------------|------|------|
| Store the number that was sent, not the current one | An edit while the send is on its way | Edit at every point of a sync, then sync again | 1 |
| Read value and number together | An edit between the two reads | Same test, with the reads split | 1 |
| Every edit counts up in its own transaction | A new writer that forgets it | One test per writing function, checking that something waits | 1 |
| Only what was really sent is marked | Two files with identical tags, one rated, one played | Both reach the cloud, and nothing waits | 1 |
| One sync at a time | "Sync now" during a background sync | Two syncs at once give one upload | 1 |
| A stop at any point loses nothing | Stopped after sending, before confirmation | Cancel at each step, then sync again | 1, 3 to 6 |
| Offline is not empty | A first sync without a connection | It fails and marks nothing as sent | 1, 3 |
| The fetch position comes from the server, before the fetch | A device clock one year off; an upload during the fetch | Both cases, with a fake server clock | 3 |
| Go back 10 minutes | An upload stamped early and visible late | Hold back a commit past another device's sync | 3 |
| Data and position are saved together | A crash between them | Fail inside the transaction | 3 |
| A first fetch continues | Stopped after every page, with 600 documents on one stamp | It finishes and misses none | 3 |
| Unconfirmed writes are ignored | Send, lose the network, sync again, close the app | The edit still waits | 1, 3 |
| Edits missed by #233 arrive | During a sync on today's version: add a song, rename, reorder or delete a list, create a new one. Then two updates | Every one of them is on both devices after the join | 1, 5 |
| An older list landing on a newer one is noticed | In step 1, another device sends between a fetch and a send | The song that got lost in the cloud is back after the join | 5 |
| No list goes back short without an edit | A pulled playlist holds a song this device lacks; the same while an own edit waits, with a newer or equally new cloud list | Nothing is sent | 1 |
| Missing and re-linked files keep their edits | Rate a song, then its file goes missing or gets a new id | The rating is sent once | 1 |
| A note goes only when its own number is confirmed | The answer never arrives; a song is removed while the list is being sent | The note stays, and the edit is sent again | 1 |
| A removal counts for all linked tags | Change the tags, remove the song offline, then update | It stays removed | 5 |
| An unreadable document is left alone | A damaged document from another device | It is skipped, remembered, tried again and not overwritten | 3 |
| Accounts stay apart | Add a song in account 2, go back to account 1, where it was removed in between; account 2 has only old data | Edits arrive, removals hold, old data is read, and no play counts twice | 3 to 5 |
| Old and new version never touch each other's data | Old sync code next to the new version, in every order | The old collections are unchanged, and no play counts twice | 3 to 6 |
| Read your own documents back | An old database is restored; an old write lands late | Both cases, then compare devices | 4 |
| A waiting change stays waiting when its number is already taken | Restore a backup, then rate: same number as in the cloud | The exact case, found by the model below | 4 |
| One device id, one database | The database is copied to another device | The copy takes a new id | 3 |
| A play counts once | Sent twice; two devices with identical plays to send | Totals stay exact | 3, 4 |
| Starting numbers are frozen at the update | Update offline, play three times, then sync | Those three count once | 4 |
| The starting number is a highest value | Both devices join at once; one joins weeks later | Same total in every order | 4 |
| Another player's play counts once | It reports plays and a total; our count is written into it | Each play adds one | 4 |
| A new edit beats what it replaces | This device's clock is an hour behind | Rate after seeing a "future" rating | 4 |
| Any new rating beats any old one | The old one was made on a clock a year ahead | The new one wins, also when it clears the rating | 4 |
| Equal times give the same winner | Two ratings, or two sort keys, that are equal | Both devices agree | 4, 5 |
| A hidden twin stays local | Hide one of two files with identical tags | The other stays visible, here and elsewhere | 4 |
| Changed tags never change a count | Changed between the two releases; on one device before it joins, on the other after | Same total on both, neither lower nor higher | 4 |
| A corrected clock does not hide plays | Two plays with the clock a year ahead, correct it, change the tags | The total stays | 4 |
| An old empty rating never replaces a rating | One device rated a song, the other only played it, later | The rating stays | 4 |
| Two routes to one file show once | A list holds the song under old and new tags | One entry, and removing it removes both | 5 |
| A twin keeps its later plays | One of two identical files gets new tags | The other's later plays do not count for it | 4 |
| Tags changed twice, or back again | Pointers that form a circle | The total is right, and it ends | 4 |
| An unknown addition survives a removal | Remove, add again and remove, against an add elsewhere | Every order of two devices | 5 |
| An addition has its own id | Restore a backup and add a song that was removed elsewhere | The song stays | 5 |
| An unknown edit survives a deletion | Delete against rename, add and remove | Every order of two devices | 5 |
| A removal survives a later join | Remove a song or delete a list, then the other device joins; also a new device a month later | It stays removed | 5 |
| A deletion covers all earlier old copies | The devices joined from different old copies | The list stays deleted | 5 |
| Unsent edits survive the update | Remove, add, move, rename, delete or clear a rating offline, update, then sync | Every one of them holds | 4, 5 |
| A song the device lacks is never taken for removed | The list has one, the device adds another song offline, then updates | Both songs are there | 5 |
| Songs a device lacks stay | It reorders the visible part and sends | The missing songs keep their place | 5 |
| Places never run out | 1,000 insertions at the same spot | Order stays right | 5 |
| One large playlist does not block the rest | A playlist over 1 MiB | The others arrive, and the sync names it | 5 |
| Undo loses nothing | Back to the old sync, play and edit, then forward again; one device lacks a playlist song; one device skips the undo | Nothing missing, nothing doubled, no list shorter | 1, 3 to 6 |
| Display copies match the facts, except a hidden twin | Any of the above | Compare both after every test | 4, 5 |

**Two devices in every order.** Step 1 adds a test that runs the real sync code for two devices against a fake
cloud, tries every order of their steps, and stops at each one. Later steps add their cases to it, and a third
device.

**The real Firestore code** is tested from step 3 against Google's local Firestore emulator, inside
`instrumented.yml`. The project name starts with `demo-`, so it cannot reach the real cloud.

### Already tried, before writing this

Small throwaway models of these rules were run through every order of events, with stops, late uploads and restored
databases:

| Part | Tried | Result |
|------|-------|--------|
| Two devices syncing | 14 cases, 7.9 million states | All pass |
| Joining, playlists | 18 cases, 1.2 million states, also with a song one device lacks | All pass, within the limits listed under "Moving today's data" |
| Joining, play counts | 24 cases, 460,000 states | All pass |
| Changed tags | 120,000 random runs, also with wrong clocks | All pass |

- **Each of the 19 rules the models cover was switched off once, and a loss was found every time.** So the models do
  notice. The rule about the fetch position showed only in a separate run without the 10-minute margin, which hides it.
- **The models and three reviews found mistakes in earlier versions of this plan**, mostly in joining. The rules
  above are the corrected ones.

They do not cover a third device, moving songs within a list, ratings during a join, undoing, accounts or the
real Firestore. The tests must.

## Effect on other plans

- **[[android-prereqs-plan]], tier 3** (`FieldValue.increment`) must not be built: step 4 replaces it. The status
  document in its tier 2 can use `devices`. Its fingerprint fixture stays.
- **[[musicbee-plugin-plan]]** sends each new play as a `plays` document, instead of increments. A total holds only
  the plays from before the plugin. It writes SyncPlayer's count into MusicBee, so it must never report that back.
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
- Steps 3 to 6: sync itself is tested on the Android emulator with the Firestore emulator, never the real cloud.
- Steps 1 to 5: the upgrade also runs on the tablet's own data through `device-test.sh`, which keeps the tablet
  offline. Counts, ratings and playlists are compared before and after.
- Step 3: count the reads and writes of a sync and compare them with the table above.
- After the release with steps 3 to 6: a new [[two-device-runbook]] session on phone and tablet, by the maintainer.

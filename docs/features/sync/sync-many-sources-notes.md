---
type: plan
feature: sync
status: planned
tags:
  - type/plan
  - status/planned
  - feature/sync
---

# Sync with more than three sources: notes

> **Notes, not a plan. Nothing here is decided.** Asked for with #233. A source is anything that
> writes to the same cloud data: a phone, a tablet, MusicBee, YouTube Music. How sync works today is
> in [[sync-design]], partly out of date; the planned players are in [[sync-providers-plan]].
>
> **#233 is fixed**, by step 1 of [[sync-redesign-plan]] (on `main` 2026-12-30). A first fix was put on
> hold on 2026-12-25 and never merged. It and its tests are kept under the tag
> `archive/fix/233-sync-start-time`, and #174 lists what its reviews found.
>
> **Answered by [[sync-redesign-plan]].** Where the two differ, the plan counts. The problems below are as
> read before the redesign.

## Conclusion

**Yes: review and redesign parts of it before the first outside player writes anything.** The base
can stay: one cloud store, and songs matched by their tags. Three rules cannot: how plays are
counted, how changes are found, and how playlists are saved. They already lose data with two
devices, and each new source makes that more likely. A full rewrite is not needed.

## What holds for any number of sources

Read in the code:

- **Song identity.** `SongFingerprint` uses only tags and length, so any source can compute it.
  Its limit: files with identical tags share one song document (#174).
- **History.** One play is one document, named after the song and the time. Sending it twice changes
  nothing.
- **Hiding, tag edits and artist merges.** Each has its own clock, and the newest edit wins unless
  two syncs overlap. A push writes only the groups that changed, or that it just pulled.

## What breaks or gets worse

### Read in the code

| Problem | With each source added | Issue |
| ------- | ---------------------- | ----- |
| **Plays are not added up.** The highest count wins. A song at 10, played twice on one device and three times on another, ends at 13, not 15 | More plays lost | none yet |
| **A rating shares its clock with plays.** A play after a rating makes an older rating look newer | More plays, so more ratings undone | #174 (S6) |
| **An edit made during a sync can be missed.** The stored time is when the sync ended, so later syncs skip it | Longer and more frequent syncs | #233, since fixed |
| **Late plays are never fetched.** A source asks for plays made since its last sync, not for plays uploaded since then | More sources that upload late | #174 (#237) |
| **A playlist is saved whole.** Two edits between syncs: one is lost | More editors | none yet |
| **A playlist forgets songs a device lacks.** A pull drops them, and the same sync can send the short list back. It then replaces the full one everywhere, **without any edit on that device** | Each player has a different library, so this becomes normal | #174 |
| **The last writer wins, not the last editor.** A source reads, merges, then writes. A write by another source in between is overwritten | More overlap | #174 |
| **Every sync reads every song and playlist.** About 1,340 reads, of 50,000 free a day: about 37 syncs a day for all sources together | The same limit, shared by more | #174 (S3) |

"Newest wins" also compares clocks of different devices. A source whose clock runs ahead wins too
often. Nothing in the code checks for this.

Finding what to send mixes clocks too. A pulled row keeps the clock of the device that edited it, so
if that clock runs ahead, the row looks new here until this device's own clock has passed it. Even
with correct clocks, a row that was just pulled looks new to the push of the same sync, and is sent
back. `AliasGraph.normalize` builds the
clock of a rewritten artist merge from other rows, so it can be older than this device's last sync
and is then never sent. Every SyncPlayer rewrites it the same way, but an outside player reads the
unrewritten version.

### Suspected, not tested

- **YouTube Music will hit the playlist problem hardest**, because many of its songs are not on the
  phone at all.
- **Tags will differ more between players** than between two copies of the same files, so more songs
  will not match. The number of unmatched songs is not measured today.
- **Two syncs on one device can overlap.** Nothing in `SyncOrchestrator` prevents it, and the
  duplicate playlists in [[2026-12]] were put down to it.

### A conflict with the existing plan

[[android-prereqs-plan]] wants each source to add its new plays to the cloud count
(`FieldValue.increment`). That adds plays up correctly, but **sending the same play twice then counts
it twice**. A sync that fails after sending its plays sends them again. That plan accepts the risk, but
assumes a window of milliseconds. The step should be reconsidered before it is built.

One option: each source stores its own count in the song document, and the total is the sum. Sending
it twice is harmless, and no source overwrites another.

## What to change, in which order

1. **Give ratings their own clock** (#174, S6). Small, and it helps with two devices already.
2. **Stamp each upload with the server's time, and fetch by that** (#174: #237 and S3). One change fixes
   late plays, cuts the reads, and stops relying on other devices' clocks for finding changes.
3. **Count plays per source.** Needs a decision, a change to the cloud data, and a way to carry over
   today's totals.
4. **Keep playlist songs a device does not have**, then merge edits per song instead of per list.
5. **Then add the first outside player**, reading only. Let it write once steps 1 to 4 hold.

Steps 1 and 2 are worth doing even if no player is ever added. Step 4 matters today as
well: two devices with different songs are enough to shorten a playlist. Step 3 and merging playlist
edits per song have no issue yet.

## To decide first

- Must plays from all sources add up exactly, or is "roughly right" enough?
- May an outside player change playlists, or only read them?

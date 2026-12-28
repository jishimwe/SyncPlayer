---
type: plan
feature: external-integrations
status: planned
tags:
  - type/plan
  - status/planned
  - feature/external-integrations
  - provider/ytm
---

# YouTube Music sync — plan

**Written** 2026-09-26. **Consolidated** 2026-12-22 (absorbs `ytm-extension-plan`; its April design is
in git history). **Reworked 2026-12-24** after the Phase 0a spike ran on the real account; see
[[#Findings]]. Schema at the time: **v13**. Parents: [[sync-providers-plan]],
[[android-prereqs-plan]]. Scope boundary: CLAUDE.md § Scope boundary / #98 — **metadata only**;
nothing here plays or downloads audio from YouTube Music.

## Context

Three goals:

1. **Bring YouTube Music plays into SyncPlayer** for songs the library holds.
2. **Suggest songs worth owning.** About 70% of YouTube Music plays are of songs that are *not* in the
   library. Those plays say which ones are missed most, so the app lists them.
3. **Keep both current**, by observing plays as they happen.

YouTube Music exposes no play counts, so plays are rebuilt from two kinds of source that cover each
other's gaps:

| | Google Takeout | Live capture |
|---|---|---|
| Covers | The past, and every device on the account | Only from when it is switched on, only where it runs |
| Repeats | ❌ **one entry per track per UTC day** (measured) | ✅ every play |
| Skips | Inferred from the gap to the next entry | ✅ seen directly |
| Track identity | ✅ `videoId` | `videoId` in the browser; title, artist and duration on the phone |
| Effort | **Manual**: request an export, then pick the file in the app | None once set up |

Dropped: the internal API's recent-history feed. It cannot see skips, so on the real data it would
have counted about 47% too many plays, on top of being unofficial.

### Decisions

| # | Decision | By |
|---|----------|----|
| D1 | **Takeout is the backfill and the cross-check; live capture is the day-to-day source.** Replaces the earlier "pull only" decision. The import is by hand, normally **once** (see [[#Automating Takeout]]). | user, 2026-12-24; manual import 2026-12-27 |
| D2 | **Android does the matching**, on the device that holds the library, with the answer remembered. | user, 2026-09-26 |
| D3 | **One ledger.** Live capture decides what it saw; Takeout adds only what no observer saw. | proposed |
| D4 | **Official APIs and exports only.** No internal YouTube API, and no pasted browser headers: they are a full sign-in session. | user, 2026-12-22; internal API dropped 2026-12-24 |
| D5 | **One owner device ingests**, recorded in `providers/ytm.ownerInstallId`. The others receive the result through song sync. | proposed |
| D6 | **YouTube plays get their own field**, `ytmPlayCount`, with its own sync clock. Never added into `playCount`. | user, 2026-12-22 |
| D7 | **YouTube history rows stay on the owner device** (see [[#History rows]]). | proposed |
| D8 | **A section suggests songs to add to the library**: often played, liked, **or** on several playlists. | user, 2026-12-24 |
| D9 | **Capture on the phone before the desktop.** It runs inside the app, with no extension, sign-in or cloud inbox. The browser comes **right after**, because much of the listening happens there. | proposed; browser use confirmed by the user 2026-12-28 |

## The ledger

### Buckets

Every YouTube play belongs to a **bucket** = `(track, utcDay)`. The day is **UTC** because that is the
day Takeout deduplicates on. A bucket's **effective plays**:

```
plays = live starts in the bucket with verdict COUNTED
if Takeout has an entry for the bucket:
    it pairs with a live start (same track, |Δt| ≤ 60 s) → already judged, add nothing
    else → it happened where nothing was watching       → add 1 if its inferred verdict is COUNTED
```

A live play with no Takeout entry stands: YouTube history may be paused, or the export older. There is
no overlap to resolve beyond the pairing, so importing in any order gives the same answer. What is
still lost: repeats on the same day that no observer saw.

### Verdicts

The app counts a play at `min(150 000 ms, duration × 70%)` (`PlayCountPolicy` in
`service/PlayCountTracker.kt`).

- **Live**: the same `PlayCountPolicy`, fed the observed position. A start that ends without crossing
  the threshold is SKIPPED. One left unfinished by a crash has no verdict and does not count, but
  does not pair either, so Takeout's entry can still count it.
- **Takeout, inferred**: the gap from one start to the **next entry in the whole export** is the
  longest the track can have played. Below the threshold it was **SKIPPED**, otherwise **COUNTED**.
  Take the gap *before* filtering to YouTube Music, since the next entry may be an ordinary video.
  Phase 0a confirmed that `time` is when the track started.
- The inferred rule misses a track abandoned at the end of a session. Deduplicated entries are
  missing from the export, so some gaps look longer than they were. Both err towards counting.
  Listening on two devices at once errs the other way.
- Verdicts for Takeout are **computed when a bucket is resolved, not stored**: a later import can
  add the entry that follows the last one of an earlier import.

### Applying changes

YouTube's contribution is a **replacement value, not a delta**. For each song touched by new
observations or by a match change:

```
ytmPlayCount  = sum of effective plays over every bucket whose track matches the song
ytmLastPlayed = latest effective play
ytmModifiedAt = now, only if either value changed
```

`playCount`, `lastPlayed` and `lastModified` are never written. That matters because:

- **Every device writes `playCount`**, and it merges max-wins. Adding YouTube plays into it loses
  data: phone 10→15 from YouTube and tablet 10→12 locally would merge to 15, not 17.
- **`lastModified` is also the rating's clock.** A bulk import that stamped every matched song
  could make the owner's old ratings beat newer ones from another device.
- [[android-prereqs-plan]] **Tier 3 would not help**: it pushes only positive deltas derived from
  recent history, so it would neither propagate decreases nor include a backfill.

A replacement value also makes decreases, corrected matches and re-imports ordinary updates.
Several tracks (audio and music-video versions) may match one song; they sum. Unmatched
tracks stay in the ledger and contribute once a match appears.

### Showing it

`songs_resolved` (`model/SongResolved.kt`) returns `playCount + ytmPlayCount AS playCount` and the
later of the two last-played times, so sorts, sections and Now Playing need no change. **Sync and
the reconciler must keep reading raw `songs` rows**, as they do today: a resolved total written
back to `playCount` would count YouTube twice. That needs a test. Sorting on the sum cannot use
`index_songs_playCount`; check the Most Played query on the real library.

### Worked example

You play song X four times on Tuesday: twice on the phone, twice on desktop. Phone capture is on;
there is no extension.

| When | Source arrives | Bucket (X, Tue) | `ytmPlayCount` from this bucket |
|---|---|---|---|
| Tue, live | 2 phone starts, both COUNTED | 2 | 2 |
| Next month | Takeout: its single entry for X on Tuesday. If it is a phone play, it pairs | 2 | 2 |
| | If it is a desktop play, it is unpaired | 2 + 1 | 3 |

The extension would make this 4 as it happens.

## Suggestions — songs to add to the library

A list of songs played on YouTube Music that the library does not hold.

- **A song qualifies on any one signal**: at least **10 counted plays**, **liked**, or on **2 or more
  playlists**. On the real data the first signal alone gives 273 songs covering 68% of unowned plays
  (5+: 485 songs; 20+: 136). Drop songs skipped more often than played.
- **Order**: songs meeting more signals first, then by plays in the last 12 months, so old favourites
  do not crowd out current ones.
- **One row per song, not per video**: group by normalised title and primary artist, summing the
  audio, music-video and re-release versions.
- **Owned in another version** (a live take, a remix): keep it out of the main list, or mark it. On
  the real data this is 9 of the 273.
- **Actions**: open in YouTube Music; **"I have this"**, which picks a library song and writes the
  match; **dismiss**, remembered for good.
- **It clears itself.** When a scan adds a matching file, the song leaves the list and the new library
  row receives all its past YouTube plays.
- **It never downloads or plays anything.** Getting the file is up to the user.
- **"High rated" means liked.** YouTube Music has no stars, and a song outside the library has no
  SyncPlayer rating.
- Lives on the owner device, computed from the ledger; other devices do not show it (Q3).
- A new surface, so it goes through [[screen-refinement-prompt]], starting with what each row should
  say, before any layout.

## Where the data lives

### Local (Room)

| Table | Key | Holds |
|---|---|---|
| `songs` + 3 columns | — | `ytmPlayCount`, `ytmLastPlayed`, `ytmModifiedAt`, all default 0 |
| `ytm_tracks` | `trackKey` | `videoId?`, title, artist (channel name minus ` - Topic`), album (from auto-generated "Provided to YouTube by…" descriptions; `""` for music videos), `durationMs`, `category`, `songGroup` (normalised title + artist), `liked`, `fetchedAt`. Kept for unowned tracks too: suggestions are built from them |
| `ytm_matches` | `trackKey` | `songId?` (null = remembered "no match"), `method` (exact / normalised / manual), `decidedAt` |
| `ytm_plays` | `(source, trackKey, startedAt)` unique | One row per raw observation: `utcDay`, `source` (TAKEOUT / PHONE / BROWSER), and the gap to the next Takeout entry or the live verdict |
| `ytm_buckets` | `(trackKey, utcDay)` | Cached effective count; rebuildable from `ytm_plays` |
| `ytm_playlist_tracks` | `(playlist, trackKey)` | Which playlists hold a track, for suggestions and Phase 5 |
| `ytm_dismissed` | `songGroup` | Suggestions the user dismissed |
| `listening_history` + `ytmPlayId` | — | Nullable; set on YouTube-sourced rows |
| `playlists` + `ytmPlaylistId` | — | Nullable; links the mirror of a YouTube playlist |

`trackKey` is the `videoId`. The phone does not report one, so a play of a track not seen before gets
a **provisional key** from its title, artist and duration. When a Takeout entry pairs with it by time
and title, the key becomes the real `videoId` and its rows move across. Counts do not wait for that:
a provisional track can match the library directly.

**Re-links.** When a rescan gives a file a new row, `LibraryReconciler.relink` moves user state
across. It must also repoint `ytm_matches.songId` and carry the three `ytm*` columns, keeping their
clock as it does for the hidden group. Changing a match by hand recomputes both songs.

### Firestore

- `users/{uid}/songs/{fingerprint}` gains `ytmPlayCount`, `ytmLastPlayed`, `ytmModifiedAt`: a
  **fourth sync group** beside metadata, hidden and override (#150). Written only when
  `ytmModifiedAt > lastSync`; last-write-wins on that clock. This touches `songSyncPayload`,
  `ConflictResolver`, `SyncPullApplier` and `SongSyncDao.hasPendingSongChanges`.
- `users/{uid}/providers/ytm`: `{ownerInstallId, connectedAt, takeoutCoversUntil, lastCaptureAt}`,
  extending [[android-prereqs-plan]] Tier 2's document.
- `FirestorePlaylist` gains `ytmPlaylistId`, so a second device links to an existing mirror.
  `pushPlaylist` replaces the whole document, so **every** device must carry the field through, and
  an older app version would erase it.
- `users/{uid}/ytmLivePlays/{eventId}`: the browser extension's inbox, Phase 3 on.
- `firestore.rules` already covers all of these through `users/{userId}/{document=**}`.
  [[firestore-schema]] is updated with each phase that adds a field.

**The ledger stays local.** Because the synced value is a replacement, a new owner importing a full
Takeout recomputes the total instead of adding to it. A new owner's ledger starts **empty**,
though, so one captured play alone would replace 40 with 1. Therefore **an install publishes no
`ytm*` value until it has completed a Takeout import**; until then the pulled values stand. What a
new owner still loses is live repeats, and days YouTube has since auto-deleted (Q1).

### History rows

Counted YouTube plays also appear in `listening_history`, tagged with `ytmPlayId`. They are **not
pushed**:

- Push selects `playedAt > lastSync`, so a backfill of old plays would never be sent anyway.
- A row removed after a correction would leave its document in Firestore, and other devices keep it.
- Tier 3 counts recent history rows into `playCount`; YouTube rows would leak into it.

So the push query and `hasPendingHistoryChanges` filter on `ytmPlayId IS NULL`. The cost is that
Recently Played on other devices does not show YouTube listens (Q2).

## How each source is read

### Takeout importer (Android)

- **The export must come from the account that listens.** With a **brand account**, switch to it on
  takeout.google.com first; the main account's export looks valid but is nearly empty. Warn when the
  newest YouTube Music entry is months old.
- **Input**: the SAF file picker, taking the Takeout `.zip` or `watch-history.json`. Takeout exports
  history as **HTML by default**; detect that and tell the user to choose JSON.
- **Parsing**: stream it with `android.util.JsonReader`; the real file holds 144 000 entries. Use
  every entry's `time` for the gap rule, but store only `header == "YouTube Music"`. Take `videoId`
  from `titleUrl` (`watch?v=`). Skip ads, and count entries with no `titleUrl`.
- **Enrich**: `videos.list` in batches of 50 for new `videoId`s, then match and resolve. This is
  public data, so an **API key** restricted to the app's package and signing certificate is enough:
  no consent screen, and no brand-account problem. The key comes from `local.properties` / CI
  secrets, never the repo.
- **Idempotent**: re-importing a file changes nothing, and a newer overlapping export adds only what
  is new. Both follow from the `ytm_plays` unique key.
- **Not concurrent with a sync.** `sync()` saves `lastSyncTime` as the time it *finishes*, so a
  value stamped while it runs would never be pushed. Share a mutex.

### Automating Takeout

There is no API that downloads a Takeout. What exists:

- **Scheduled exports**: Google can make one every 2 months for a year and put it in Drive. Each file is
  still picked by hand in the app, and the schedule renewed yearly. Fine as an occasional cross-check.
- **Fetching from Drive**: needs broad read access to the user's whole Drive, for six files a year. No.
- **Data Portability API**: has a YouTube activity scope, but it is *restricted*, needs Google's app
  verification, is not offered everywhere, and brand accounts are untested. Not worth it here.

So Takeout is imported once for the past, and again only to pick up plays no observer saw.

### Live capture on the phone

The media controls Chrome shows for every tab have an Android equivalent: each player publishes a
**media session**, and an app the user has granted **notification access** may read the others' through
`MediaSessionManager.getActiveSessions()`. This is how scrobblers work.

- A `NotificationListenerService` exists only to hold the permission. It **never reads
  notifications**: no `onNotificationPosted` override.
- Watches only `com.google.android.apps.youtube.music`. SyncPlayer's own session is excluded, or its
  plays would count twice.
- Metadata gives title, artist, album and duration; playback state gives the position, which feeds
  `PlayCountPolicy`. Repeats and skips are therefore exact, including plays of YouTube Music
  downloads while offline.
- Events are written straight to the local ledger. No account, sign-in or network is involved.
- The permission is broad and is granted in system settings. A sideloaded app may first need
  "Allow restricted settings". The app has to say plainly what it reads, and work without it.
- Only the owner device captures. Listening on another Android device is left to Takeout.
- **Skipping ahead makes live capture and Takeout disagree**: capture goes by position and counts the
  song, Takeout goes by the gap and calls it a skip. For a listen both saw, live capture decides (D3).
- **A track change arrives in pieces** (measured, see [[#Findings]]): the title comes first, the artist,
  album and duration up to about half a second later, and the position resets about a second after the
  title. Ignore samples until artist and duration are present, and take the start time from the first
  position after the reset. Otherwise one song inherits the previous song's position.
- **The rating is a like signal**: `METADATA_KEY_USER_RATING` is a thumbs up/down that follows the like
  button. Read it from the metadata, not from the "Like" / "Undo like" action, which lags into the next
  song. It only covers songs that are played, so it adds to Phase 5 and does not replace it.

### Live capture in the browser (Phase 3)

An extension reading `navigator.mediaSession` on `music.youtube.com`, the same data behind Chrome's
media controls. Chrome offers extensions no way to read *that* panel itself, so it needs a script in
the page. It does no matching; the owner device consumes its events.

**`ytmLivePlays/{eventId}`**, where `eventId` = first 16 hex chars of `SHA-256(videoId|startedAt)`,
written with merge so a retry is a no-op:

| Field | Notes |
|---|---|
| `videoId` | from the player, **not the page URL**: the URL need not match the playing track while you browse |
| `title`, `artist`, `album`, `durationMs` | from `navigator.mediaSession.metadata` and the `<video>` element |
| `startedAt` | pairs with Takeout's `time` (±60 s) |
| `verdict` | `PENDING` → `COUNTED` / `SKIPPED`, final on a track change, the video ending, or `pagehide` |

- **Shape**: MV3. A content script in `world: "MAIN"` (the isolated world cannot see the page's
  `mediaSession`), an isolated relay, and a service worker that writes over Firestore REST and
  queues offline in `chrome.storage.local`, flushed by `chrome.alarms`. Lives in `ytm-extension/`.
- **Auth**: Firestore rules check a **Firebase** uid, so exchange a Google identity for one:
  `chrome.identity.launchWebAuthFlow` (`response_type=id_token`, `scope=openid email`, a `nonce`) →
  `accounts:signInWithIdp` → refresh through `securetoken.googleapis.com`. This flow uses a **"Web
  application"** OAuth client with the `https://<extension-id>.chromiumapp.org/` redirect. It must be
  **SyncPlayer's** Google account; the brand account that YouTube Music uses does not matter here.
- **Permissions**: `storage`, `alarms`, `identity`, and hosts for `music.youtube.com`,
  `identitytoolkit`, `securetoken` and `firestore.googleapis.com`. Not `cookies`, `tabs`,
  `webRequest` or `<all_urls>`.
- **Read the player, not the `<video>` element**: `#movie_player` gives `getVideoData().video_id`,
  `getCurrentTime()` and `getDuration()`. This is undocumented and can change without notice.
- **Keep the last album seen for a `videoId`**: the page drops the album when a song loops.
- **Limits**: Chrome and Edge only; sees only the browser profile it is installed in; `pagehide` is
  best-effort.

### Playlists and likes

Two possible routes; Phase 0b picks one:

- **Takeout** can include playlists, and possibly likes and the music library. Same manual step as
  history, no sign-in, and it works with a brand account.
- **Data API** with `youtube.readonly` is automatic, but Android's Google sign-in may not offer the
  **brand account**, whose playlists are the ones wanted. The scope is also *sensitive*: an app left
  in "Testing" has its grants **expire after 7 days**.

Either way:
- **Playlists** are mirrored **one way** into a local playlist linked by `ytmPlaylistId`. Matched
  tracks keep YouTube's order; unowned ones are skipped, counted, and feed suggestions. A playlist
  gone from the listing is tombstoned only when the read succeeded **and** held at least one playlist.
- **Not everything is music.** Ordinary YouTube playlists and liked videos may come back too. Filter
  likes on `categoryId == 10` (Music); the user picks which playlists to mirror.

## Matching

For each track:
1. `ytm_matches`, the remembered answer, including a remembered "no match".
2. Exact title + artist, duration within ±3 s.
3. Normalised: any shared title variant **and** any shared artist variant, within ±4 s. The rules,
   from the spike (`suggest.py`):
   - compare lower-cased letters and digits only, without accents;
   - drop "feat." parts and bracketed noise (official, video, remaster, …);
   - a **title** gives the whole, the part outside brackets, and each bracketed part; a title with
     Hangul also gives its Korean and Latin halves (`도깨비불 Illusion` = `Illusion`);
   - an **artist** gives the same, plus each name in a list (`프로미스나인 (fromis_9)` = `fromis_9`);
   - repair broken encoding in library tags (`Jâ€™suis` → `J'suis`).
4. Album is a tie-breaker only (music videos have none).
5. No confident match → unowned, and a candidate for suggestions.

These rules raised matched plays from 20% to about 30%. Bracketed parts can be generic ("Remix"), so a
variant alone is never enough without the artist and the duration. Same title and artist at a different
length is another version, not a match. A remembered "no match" is retried when songs are added to the
library, unless it was set by hand. A match whose song row no longer exists is looked up again.

## Phasing

**Phase 0a — spike. Done 2026-12-24.** See [[#Findings]]. The scripts live outside the repo, in
`SyncPlayer-ytm-spike`, because they sit beside personal data.

**Phase 0b — short checks before the phase that needs each.**
- **Media session test: run 2026-12-28 on the tablet, passed.** Phase 2 can work; see
  [[#Phone capture]]. Left for Phase 2: long listening with the screen off **on battery**, on the phone.
  Still open: how close the captured start time is to Takeout's (needs an export covering 2026-12-28).
- *Before Phase 1*, read the recent rows of `skips.csv` and `matched.csv` for mistakes. Play one song
  three times in a day and export: which of the three does Takeout keep?
- **Browser test: run 2026-12-28 in Chrome, passed.** Phase 3 can work; see [[#Browser capture]]. Not
  covered: a like, closing the tab in the middle of a song on the real site, and moving on to a
  *different* song in a background tab.
- *Before Phase 5*: a Takeout with playlists and the music library ticked. Are likes in it? Can
  Android's sign-in pick the brand account?

**Phase 1 — Takeout import.** The importer, enrichment, the matcher, the ledger, the `ytm*` song
columns and sync group, the `songs_resolved` total, local history rows, `ownerInstallId`, and a
Settings entry. **Exit**: each matched song's `ytmPlayCount` equals its counted Takeout entries;
`playCount`, ratings and `lastModified` are unchanged; re-importing changes nothing; a newer
overlapping export adds only new plays; a second device shows the same totals, and a local play there
during the import survives.

**Phase 2 — live capture on the phone.** Ahead of suggestions because it cannot wait: repeats that
nobody captured are gone for good, while the suggestions list can be built at any time. **Exit**: on
a release build, one song played twice and another skipped in YouTube Music show +2 and +0 without an
import; a Takeout covering that day changes neither; playing in SyncPlayer itself adds nothing to
`ytmPlayCount`; revoking the permission leaves the rest working; an
hour of listening on the phone, on battery with the screen off, misses nothing.

**Phase 3 — live capture in the browser.** Moved up from last on 2026-12-28: much of the user's YouTube
Music listening is in the browser, which Phase 2 cannot see, and its uncaptured repeats are lost the same
way. **Exit**: a browser song played twice shows +2 after a sync, a skipped one +0, and a later Takeout
changes nothing.

**Phase 4 — suggestions**, from plays alone. **Exit**: the list matches the spike's for the same
export; "I have this" moves the plays to the chosen song; a dismissed song stays gone after a new
import; adding a matching file removes the song and gives it its past plays.

**Phase 5 — playlists and likes.** The mirror, plus both signals added to suggestions. A like raises an
owned song to **`Rating.FAVES_THRESHOLD`** if it is rated lower ([[faves-threshold-design]]), and never
lowers a higher rating. **Exit**: a chosen playlist appears with its matched tracks; renaming renames
it; deleting tombstones it; a second device links instead of duplicating; a liked, unowned song is
suggested.

## Sequencing against other work

- **Schema**: take the next free version after v13 when the code is written. The migration must
  recreate `songs_resolved` and the views over it from their constants.
- **Two-device sync passed its first session** on 2026-12-23 ([[two-device-runbook]]), so Phase 1 can
  build on it. #93's hidden and override groups, the pattern the fourth group copies, still wait for
  #154.
- **R8 keep rules**: new `Firestore*` models are picked up by `checkFirestoreKeepRules` if they live
  in the package the rule covers.
- **Tier 3 is not a prerequisite**, and stays compatible because YouTube never touches `playCount`
  and its history rows are excluded from push.

## Edge cases

- **E1 History paused or auto-deleted in YouTube.** Takeout is empty for that period; only live
  capture has those plays.
- **E2 Music videos.** No album; match on title + artist + duration.
- **E3 The same song played locally and on YouTube.** Both count; they are separate listens.
- **E4 Owner changes.** Reconnecting moves `ownerInstallId`. The old owner sees it on its next sync
  and stops capturing and publishing; the new one publishes after its first Takeout import.
- **E5 Restored backups.** The app's backup restores Room, so `ownerInstallId` must live in
  `noBackupFilesDir`, or a restored phone would believe it is the owner too.
- **E6 Casting.** YouTube Music on the phone may keep a session while playing on a speaker. It is a
  real listen, so it counts.
- **E7 Quota.** The whole real history cost 87 of the daily 10 000 units.

## Testing

- **Unit (JVM)**:
  - the Takeout parser: JSON fixtures, HTML detection, ads, UTC days, the stale-export warning;
  - the gap rule: below, at and above the threshold; a non-music next entry; the last entry, then a
    later import that supplies its successor;
  - the resolver, table-driven: live only, Takeout only, paired, unpaired, within and outside 60 s, no
    verdict, and the same result for any import order;
  - applying: idempotent re-import, several `videoId`s on one song, a changed match recomputing both
    songs, no publishing before the first import, and `playCount` / `lastModified` never written;
  - the sync group: pushed only when dirty, last-write-wins, YouTube history rows never pushed;
  - re-link carrying the match and the `ytm*` columns;
  - the matcher, with cases from the spike, including pairs that must **not** match;
  - suggestions: each signal alone, grouping, dismissal, leaving the list once owned;
  - capture: repeat, skip, seek, pause and resume, other apps ignored; a provisional key promoted.
- **DAO**: `songs_resolved` returns the sum while `getLiveRows()` returns the raw count.
- **Migration**: a SQL test in the style of `SyncPlayerDatabaseMigrationSqlTest`.
- **Manual, on a release build**: each phase's exit test, with a second device where it names one.

## Open questions

1. **Is a local ledger enough?** Leaning yes. Syncing it to Firestore would save a new owner the
   losses listed under *Firestore*, at about one document per active (track, day).
2. **Should other devices show YouTube listens in Recently Played?** D7 says no. Yes would need a
   separate collection the owner can rewrite.
3. **Where do suggestions live, and on which devices?** Leaning: its own screen reached from Home, on
   the owner device only.
4. **Is 10 plays the right bar, and 2 playlists?** Try them on the real list before making either a
   setting.
5. **What does Settings say?** Something like "Imported through Dec 24 · capturing on this phone".
6. **Is a mirrored playlist editable?** The mirror overwrites local edits; the choice is read-only,
   or "editing detaches the mirror".
7. **What does an unlike do?** Leaning: nothing. Clearing a rating the user may have set by hand is
   worse than a stale one.

8. **Should ListenBrainz replace our own capture?** See below; undecided.

### Option under consideration: ListenBrainz

Noted 2026-12-28; the user has not decided. Scrobblers already do what Phases 2 and 5 would build. They
send each finished play to ListenBrainz, which has an open API, and SyncPlayer would pull new plays from
it: Pano Scrobbler for the YouTube Music app, Web Scrobbler for the browser, and built in for clients
such as Limusic.

- **For**: one importer instead of a capture service *and* an extension. It runs by itself, covers
  desktop from the start, and should keep same-day repeats, which Takeout drops. Takeout stays the
  backfill.
- **Against**: it needs a third-party service and two extra apps. Listening history leaves the user's
  devices. Its counting rule differs (Limusic sends at half the track or 4 minutes; SyncPlayer counts at
  70% or 2.5 minutes). Only plays arrive, not skips.
- **Check first**: whether listens can be private; how plays are identified (`videoId`, or only title
  and artist); that a real repeat arrives twice; and that SyncPlayer's own plays are never scrobbled,
  or they would count twice.
- **Phase 0b's probe still matters**: Pano reads the same media session, so whatever YouTube Music does
  not share, Pano cannot send either.

Rejected at the same time: **embedding a YouTube Music client**, as Limusic does. It means keeping up
with YouTube's private API, stream protection and bot checks, and it breaks the scope boundary (#98).

## Findings

Phase 0a, 2026-12-24, on the real account. The library is the 2026-11-14 backup (1 330 songs).

| Measure | Result |
|---|---|
| Export | 11.4 MB zip, 144 439 entries, from 2024-03-12 on |
| YouTube Music | 22 921 entries, 4 331 tracks |
| Skip rule | 15 614 counted (68%), 7 279 skipped (32%), 28 unknown |
| Skips within 30 s of starting | 78% of skips |
| `time` is the start of the track | Yes: the gap equals this track's length 9 773 times, the next track's 77 times |
| Same track twice in one UTC day | **0** in about 141 000 entries, so Takeout deduplicates per day |
| Matched plays, exact + simple normalising | 3 141 (20%) |
| Matched plays, with the rules in [[#Matching]] | about 4 600 (30%), on about 348 library songs |
| Unowned | 3 701 songs, 11 000 plays |
| Unowned with 10+ plays | 273 songs, 68% of unowned plays |
| Tracks gone from YouTube | 19 |
| API cost | 87 units |

- **The first export was of the wrong account.** Music is played through a brand account; the main
  account's export was valid and nearly empty.
- **The skip rule and the matches are not yet checked by hand** (Phase 0b). The 30% figure comes from a
  quick test whose matches were only sampled.
- **Not tested**: playlists and likes in an export, the Data API sign-in.

### Phone capture

Phase 0b, 2026-12-28: a throwaway notification listener on the tablet (Android 16, YouTube Music
9.51.51, debug build), on the real account.

| Question | Result |
|---|---|
| Title, artist, album, duration | Yes, duration to the millisecond |
| Position | Yes, usable while playing and across a 10 s pause |
| `videoId` | **No**, neither in the metadata nor in the queue |
| Repeats | One song on repeat gave 4 plays, a second gave 2. Takeout keeps one per day |
| Play or skip | All 18 finished listens agreed with the play rule. The closest was a skip at 98 s, just under its 98.8 s threshold |
| Likes | Liking a song changed its rating to thumbs up within a second |
| Start time | Correct on all 4 listens logged after the fix for the late position reset |
| Screen off | Yes: a song change 21 s after the screen went off was logged within 0.1 s, and the next song counted. The screen was off for 92 s, **with the tablet plugged in** |
| Skipping ahead | Counts once past the threshold, as in SyncPlayer. A song heard for about 59 s of 353 s counted |
| Ads | Not applicable: the user has YouTube Premium |
| Survives in the background | Same process after 27 hours, although the tablet kept trying to freeze it |

### Browser capture

Phase 0b, 2026-12-28: a throwaway Chrome extension on the user's own Chrome, with no sign-in or upload.

| Question | Result |
|---|---|
| `videoId` | **Yes**, for every track |
| Title, artist, duration, position | Yes. Duration is rounded to the second |
| Album | Yes on the first play, usually **empty when the song loops** |
| Repeats | One song left on repeat gave 16 plays, one after the other with none missed |
| Play or skip | All 18 finished listens agreed with the play rule: 17 plays and 1 skip at 43 s |
| Pause | A 10 s pause did not split the play |
| Background tab | 17 of the 18 listens ended with the tab hidden, over about 45 minutes. No sampling gap was longer than 0.5 s |
| Tab closed in the middle of a song | Saved, but only tested against a fake page |
| Likes | The page exposes them. No song was liked during the test |

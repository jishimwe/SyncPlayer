---
type: plan
feature: faves-threshold
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/faves-threshold
---

# B4 · Faves is a rating threshold — plan (issue #97, DEF-4)

**Written**: 2026-09-26, against `dc71a07` (`refactor/list-row`, schema **v11** as on `main`).
Parent: [[daily-driver-roadmap]] § B4. **Replaces the favourite-flag plan of the same day**, which
planned a separate `favorite` column; that direction was dropped on review (below).

## Decision (2026-09-26)

**Favourite is not a state of its own. Faves is "rated at or above a threshold", by design**, and
the threshold is meant to become a setting later. A favourite that is rated 3★, or a 5★ song that
is not in Faves, is deliberately not expressible.

So #97 is a **naming defect, not a data defect**. The issue read `Rating.FAVORITE` as a favourite
state that 5★ was accidentally sharing. There is no such state: the Faves tab
(`SongDao.getFavoriteSongs()` = `getSongsByMinRating(4)`, `data/local/SongDao.kt:211-217`) already
does what is intended. What is wrong:

1. **The fifth star is called `FAVORITE`** (`model/Song.kt:110`), and Now Playing's words tie
   "favourite" to that one star: `np_rating_favorite` = `FAVOURITE · IN FAVES`
   (`res/values/strings.xml:266`), while 4★ is also `· IN FAVES` (`:265`).
2. **The threshold 4 is written down in four separate places**, so a settings row would have to
   find them all: the DAO default (`SongDao.kt:217`), `FavesThreshold = Rating.GREAT`
   (`ui/player/NowPlayingRating.kt:37-38`), the two `· IN FAVES` suffixes baked into
   `strings.xml:265-266`, and the empty state "rate a song 4 stars or higher" (`strings.xml:12`).

## Scope

**In**: rename the fifth star (Q1); one threshold constant that every reader takes; the NP rating
words and the empty state derived from it; tests; docs that still describe a favourite flag.

**Out**:
- **The settings row.** This plan only makes it a one-place change. Whether the threshold then
  syncs or is per-device is decided when it is built (Open question 2 records it).
- **Schema, migration, Firestore, `ConflictResolver`, the S1 keep-rules gate.** Nothing stored
  changes. `RatingConverter` stores `rating.value` (`model/Song.kt:119-121`), `Rating.fromInt`
  maps by value (`:113-115`), and `FirestoreSongMetadata.rating` is an `Int`
  (`data/sync/FirestoreModels.kt:10`), so renaming the enum constant touches no stored byte.
  **#93 keeps `MIGRATION_11_12`, and S6 takes the next number** — #97 no longer claims one.
- **The Phase 8 port code.** Only the port plans' wording changes (Task 6).

## Approach

### 1. The threshold, in one place

Add to `Rating` (`model/Song.kt:102-116`) — the constant in the companion, the check as a member:

```kotlin
fun isInFaves(threshold: Rating = FAVES_THRESHOLD): Boolean =
    this != NONE && value >= threshold.value

companion object {
    /** The rating at which a song enters Faves. A constant until the settings row exists. */
    val FAVES_THRESHOLD: Rating = GREAT
    ...
}
```

Readers take the threshold **as a parameter**, defaulting to the constant, so the future setting
only has to supply a value from above rather than find call sites:

| Reader | Today | Change |
|---|---|---|
| `SongDao.getFavoriteSongs()` / `getSongsByMinRating(minRating = 4)` (`:211-217`) | default `4` | Drop the `= 4` default and `SongDao.getFavoriteSongs()`; the query itself is unchanged. |
| `SongRepositoryImpl.getFavoriteSongs()` (`data/SongRepositoryImpl.kt:70`) | `songDao.getFavoriteSongs()` | `songDao.getSongsByMinRating(Rating.FAVES_THRESHOLD.value)` — the one data-side reader. Callers `MetadataViewModel.kt:35` and `MediaBrowseTree.kt:157` are unchanged. |
| `NowPlayingRatingRow` (`ui/player/NowPlayingRating.kt`) | private `FavesThreshold = Rating.GREAT` | Parameter `favesThreshold: Rating = Rating.FAVES_THRESHOLD`; the tick offset (`:40-42`) is already computed from it. |
| Empty state `empty_favorites` (`strings.xml:12`) | literal "4 stars" | A `<plurals>` taking the threshold's value, formatted by `FavoriteTabScreen`. |

On #93's rebuilt branch the Faves query is one of the browse queries that moves onto
`songs_resolved` (R2 in [[library-hygiene-blockers-plan]]). That is #93's edit, not this plan's;
whichever lands second carries the other's change to that one query.

### 2. The fifth star's name

Rename `Rating.FAVORITE` to the name Q1 decides (recommended `EXCELLENT`). Value `5` is unchanged.
The compiler finds every use: `NowPlayingRating.kt:132` (`ratingWordRes`), `NowPlayingPreviews.kt:139`,
and the tests listed under Tests. Fix the `NowPlayingRating.kt:57-59` KDoc, which calls the model
"knowingly wrong" — it no longer is.

### 3. Now Playing's words

The rating word and the `· IN FAVES` suffix become two things:

- `np_rating_great` → `GREAT`; `np_rating_favorite` → renamed per Q1 (e.g. `np_rating_excellent` =
  `EXCELLENT`).
- New `np_rating_in_faves` = `%1$s · IN FAVES`, applied when `rating.isInFaves(favesThreshold)`.

At the default threshold the rendered result is **identical for 1–4★**, and 5★ reads
`EXCELLENT · IN FAVES` instead of `FAVOURITE · IN FAVES`. `FAVES FROM HERE` and its tick stay:
under this decision they are true. **One word changes on a visible surface**, so it still needs a
device look on a release build — not a full canvas → COMPARE loop (no layout, colour or motion
changes), unless the new word is wide enough to collide with the `FAVES FROM HERE` label; check
that at the longest candidate.

## Tasks

1. Settle Q1 (the name).
2. `Rating.FAVES_THRESHOLD` + `isInFaves`; the rename; `assembleDebug`.
3. DAO default removal and repository reader; `assembleDebug`.
4. NP row parameter, strings split, empty-state plural (strings in `strings.xml`, no literals);
   `assembleDebug`.
5. Tests; four gates.
6. Docs:
   - [[ytm-sync-plan]] Phase 5 — likes map to a **rating at the threshold**, not a flag; unlike
     needs its own rule (what rating a song drops to). Decide it there.
   - [[sync-providers-plan]] (`:104`, `:214-216`, `:318`, `:392`) and [[musicbee-plugin-plan]]
     (`:479`) — rename `FAVORITE`; MusicBee "Love" maps the same way as a YTM like.
   - [[daily-driver-roadmap]] § B4 and item 14 — the "own boolean column" direction is dropped.
   - CLAUDE.md "Known defects" item 1 and [[status]]; then a `faves-threshold-design.md`.
7. Device: NP rating row at 4★ and 5★, release build.

## Tests

- **Unit** new `RatingTest`: `isInFaves` at the default (NONE/1–3 false, 4–5 true) and at a
  non-default threshold (e.g. 5 → only 5; 1 → all rated, never NONE).
- **Unit** `SongRepositoryImpl` (or the DAO fake): `getFavoriteSongs` asks for the constant's value.
- **Unit + instrumented** `NowPlayingScreenContentTest` (both source sets,
  `app/src/test/.../NowPlayingScreenContentTest.kt:28-88`, `app/src/androidTest/...:188-207`):
  rename the constant and the test name ("the fifth star sets Rating FAVORITE"); add a case that a
  rating below a non-default threshold renders without `· IN FAVES` (a `Text`, so it reaches the
  semantics tree).
- **Unit** `PlayerViewModelTest.kt:306-365`, `FakeSongRepository.kt:118`,
  `SyncOrchestratorTest.kt:655`: rename / signature only.
- **Instrumented** `SongDaoTest` (`getFavoriteSongs_returnsOnlySongsWithRatingAtLeast4`): retarget
  to `getSongsByMinRating(4)`.

## Verification

```
.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

Then on device (release build): Now Playing at 4★ reads `GREAT · IN FAVES`, at 5★ the new word
plus `· IN FAVES`, and the Faves tab lists the same songs as before the change.

## Open questions

**Q1 — The fifth star's name.** `EXCELLENT`, `FIVE`, `LOVE`, or other. `LOVE` would reintroduce
the "favourite" meaning this plan removes. **Recommend `EXCELLENT`**, word `EXCELLENT`.
**Resolved 2026-09-26: `EXCELLENT`, word `EXCELLENT`.**

**Q2 — (deferred to the settings row) Does the threshold sync?** Per-device means each phone can
show a different Faves list over the same synced ratings; synced means a new field on the user's
Firestore settings document. Not decided here — this plan only makes either one a one-place change.

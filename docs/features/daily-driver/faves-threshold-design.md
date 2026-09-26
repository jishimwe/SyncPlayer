---
type: design
feature: faves-threshold
status: implemented
tags:
  - type/design
  - status/implemented
  - feature/faves-threshold
---

# B4 · Faves is a rating threshold — design (issue #97, DEF-4)

**Built**: 2026-09-26, against `faves-threshold-plan.md` (Q1 resolved same day: the fifth star is
`EXCELLENT`, word `EXCELLENT`; Q2 stays deferred, no settings row).

## Overview

`Rating.FAVORITE` and five stars were the same enum value, which read as a data defect — a
favourite that could not be rated anything else. On review it wasn't one: Faves is "rated at or
above a threshold" by design, and the threshold is meant to become a setting later. What was
actually wrong was that the threshold (4) was written down in four separate places with no shared
name, and the fifth star's name (`FAVORITE`) claimed a meaning ("this song is a favourite") that
the model doesn't carry. This was a naming and single-source-of-truth fix: rename the fifth star,
and give the threshold one home that every reader takes a value from.

Nothing stored changed shape. `RatingConverter` still stores `rating.value`, `Rating.fromInt` still
maps by value, and `FirestoreSongMetadata.rating` is still a plain `Int` — renaming the enum
constant and moving a default from one file to another touches no persisted byte, no migration, and
no `ConflictResolver` rule.

## What was built

- `model/Song.kt`: `Rating.FAVORITE` renamed to `Rating.EXCELLENT` (value unchanged, `5`). Added
  `Rating.isInFaves(threshold: Rating = FAVES_THRESHOLD): Boolean`, and the companion constant
  `Rating.FAVES_THRESHOLD: Rating = GREAT` — the one place a future settings row needs to change.
- `data/local/SongDao.kt`: removed `getFavoriteSongs()` (the DAO-level convenience that hid the
  hardcoded default) and dropped `getSongsByMinRating`'s `= 4` default. The query itself is
  unchanged.
- `data/SongRepositoryImpl.kt`: `getFavoriteSongs()` now calls
  `songDao.getSongsByMinRating(Rating.FAVES_THRESHOLD.value)` directly — the one data-side reader.
  `SongRepository`'s interface, and its callers (`MetadataViewModel`, `MediaBrowseTree`), are
  unchanged.
- `ui/player/NowPlayingRating.kt`: `NowPlayingRatingRow` takes `favesThreshold: Rating =
  Rating.FAVES_THRESHOLD` (before `modifier`, which stays last). The tick offset that marks where
  Faves begins is now computed from the parameter inside the composable rather than from a
  file-level `private val`, so it moves if a caller ever supplies a non-default threshold. The
  rating word (`ratingWordRes`) and the "in Faves" suffix are now two separate strings, joined only
  when `rating.isInFaves(favesThreshold)` is true — at the default threshold the rendered result is
  unchanged for 1–4★, and 5★ now reads `EXCELLENT · IN FAVES` instead of `FAVOURITE · IN FAVES`.
- `res/values/strings.xml`: `np_rating_great` and the renamed `np_rating_excellent` no longer carry
  the suffix themselves; a new `np_rating_in_faves` (`"%1$s · IN FAVES"`) is applied conditionally.
  `empty_favorites` became a `<plurals>` taking the threshold's value instead of a literal "4
  stars".
- `ui/home/tabs/FavoriteTabScreen.kt`: reads the empty-state string via `pluralStringResource`,
  passing `Rating.FAVES_THRESHOLD.value`.
- `ui/player/NowPlayingPreviews.kt`: preview updated to `Rating.EXCELLENT`.
- Docs: `sync-providers-plan.md`, `musicbee-plugin-plan.md` and `daily-driver-roadmap.md` updated
  to the new name and to record B4 as implemented rather than pending a schema change.

### Tests

- `model/RatingTest.kt` (new): `isInFaves` at the default threshold (NONE–GOOD false, GREAT/
  EXCELLENT true) and at non-default thresholds (EXCELLENT admits only itself; POOR admits every
  rated song but never NONE).
- `data/SongRepositoryImplTest.kt` (new): `getFavoriteSongs()` asks the DAO for
  `Rating.FAVES_THRESHOLD.value`, not a hardcoded number.
- `ui/player/NowPlayingScreenContentTest.kt` (both source sets) and `ui/player/PlayerViewModelTest.kt`:
  renamed `Rating.FAVORITE` → `Rating.EXCELLENT`. The instrumented suite gained
  `ratingRow_hidesInFavesSuffixBelowANonDefaultThreshold`, composing `NowPlayingRatingRow` directly
  (the screen itself has no reason to expose the threshold parameter yet) to prove a rating below a
  non-default threshold renders without the suffix — a `Text`, so it reaches the semantics tree.
- `data/local/SongDaoTest.kt`: `getFavoriteSongs_returnsOnlySongsWithRatingAtLeast4` retargeted to
  `getSongsByMinRating(4)`, since the DAO convenience method is gone.

## Design decisions

- **A rating range, not a flag.** The plan's alternative — a separate `favorite: Boolean` column —
  was dropped before implementation started: it would have needed its own migration, its own
  `ConflictResolver` rule, and a decision about whether it propagates to the YTM/MusicBee ports,
  all to express something the existing `rating` column already expresses once it has one name.
- **The threshold is a parameter with a default, not a hidden constant.** `isInFaves` and
  `NowPlayingRatingRow` both take `favesThreshold`/`threshold` defaulting to
  `Rating.FAVES_THRESHOLD`. A future settings row only has to supply a different value from one
  place; it does not have to find call sites.
- **The suffix is data, not baked into the word.** Splitting `np_rating_great` from
  `np_rating_in_faves` means the "in Faves" label is applied by the same rule
  (`rating.isInFaves(threshold)`) that decides tab membership, rather than being hardcoded onto two
  specific enum constants.

## Known gaps

- **No settings row.** The threshold is still a compile-time constant (Q2, deferred by design).
  Whether it ever syncs across devices or stays per-device is an open question for when that row
  is built.
- **Device verification pending.** The plan's Task 7 (Now Playing rating row at 4★ and 5★, on a
  release build) has not been run — this change shipped from an isolated worktree without a
  connected device.

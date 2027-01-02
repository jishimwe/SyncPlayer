---
type: plan
feature: merge-artists
status: in-progress
tags:
  - type/plan
  - status/in-progress
  - feature/merge-artists
---

# Merge artists - Plan

Issue #154. Drawn in `.design/merge-artists/`. What was built is in [[merge-artists-design]].

## Context

One artist can be in the library under two names, such as `(여자)아이들` and `(G)I-DLE`. The data layer
can join them (`artist_alias`), and it syncs, but no screen could ask for it.

## Decision

Three ways were drawn. The maintainer chose **B: from the artist's page, then choose the name**.

- Open an artist, choose "Merge with another artist", pick the other one, then tap the name that should
  stay.
- Why: both names are side by side before anything happens, so the wrong one cannot win by accident. It
  does not matter which artist was opened first.
- Undo: from the message right away, or later in Settings, on a page that lists the merges.

Not chosen: A, where the picked artist always wins, and C, which starts from the Artists grid.

## Scope

**Included:** the menu item, the sheet, the message with Undo, the Settings row, the Merged artists page,
and two older faults that merging would show: a page open on a name that was merged away is empty, and a
kept name is lost once a newer merge spells it differently.

**Excluded:** hiding songs, editing tags, a new look for Settings (#155), and any change of the database
or the sync format.

## Current screens

The screen-refinement workflow starts from pictures of the current screens. None were taken: the tablet
was not available. The drawings and the build follow the shipping components instead. The COMPARE on a
device is still owed.

## Tasks

1. Lookups follow a merge, and the names of merges get spelling rows.
2. The list of merges, and the two ViewModels.
3. The sheet, the message, the Settings row and the Merged artists page.
4. Tests and the design doc.

## Verification

The four gates, the instrumented tests on GitHub, then COMPARE on the tablet with BPick, BKeep, BDone,
Settings, SettingsList and SettingsEmpty.

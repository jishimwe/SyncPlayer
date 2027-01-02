---
type: home
tags:
  - type/home
---

# SyncPlayer Docs

Local Android music player that syncs metadata (play counts, playlists, favorites) across devices through Firebase. Syncing with other music players (MusicBee, YouTube Music) via a `SyncProvider` plugin interface is planned for Phase 8.

> **Where things stand right now → [[status]]** — current focus, what is next, known defects. Checks still owed: [[open-gates]], built by `node scripts/pages.mjs`.
>
> **Where it is going → [[daily-driver-roadmap]]** — the plan to make SyncPlayer the phone's only music app. Measured review, five phases, tracked as issue #99.

---

## Guides

| Doc | Purpose |
|-----|---------|
| [[process]] | Step-by-step feature implementation workflow |
| [[architecture]] | MVVM layers, package structure, data flow |
| [[style-guide]] | Naming conventions, patterns, file organisation |
| [[coding-guidelines]] | Official Android / Compose / Kotlin guidelines |
| [[debugging]] | Reading a crash or a failure, above all from a release build |
| [[dependencies]] | Full tech stack with versions and AGP 9 notes |
| [[token-optimization]] | Working efficiently with Claude Code |

## Reference

| Doc | Purpose |
|-----|---------|
| [[view-tree-audit]] | NavGraph → screens → composables hierarchy |
| [[icons]] | All icons used in the project, grouped by origin |

---

## Feature Tracker

> Filter by `status` in the Properties panel, or use the Tag Pane to browse `#status/planned`, `#status/complete`, etc.

### Phase 1 — Library ✅
- [[library-browsing-plan]] / [[library-browsing-design]]
- [[name-spellings-design]]

### Phase 2 — Playback ✅
- [[playback-plan]] / [[playback-design]]

### Phase 3 — Library → Playback Navigation ✅
- [[library-playback-nav-plan]] / [[library-playback-nav-design]]
- [[bugfixes-phase2-plan]] / [[bugfixes-phase2-design]]

### Phase 4 — Playlists ✅
- [[playlists-plan]] / [[playlists-design]]
- [[bugfix-plan]] *(post-phase bugfixes)*

### Phase 5 — Metadata Tracking ✅
- [[metadata-tracking-plan]] / [[metadata-tracking-design]]

### Phase 6 — Sync ✅
- [[sync-plan]] / [[sync-design]]
- [[fix-firestore-sync-plan]] *(sub-plan: Firestore write fix)*
- [[two-device-runbook]] ✅ *the two-device sync session checklist and its results (#188)*
- [[sync-many-sources-notes]] 📝 *notes, nothing decided: does sync hold with more than three sources?*
- [[sync-redesign-plan]] 🔲 *planned: sync finds changes by counting, not by clocks (#174, #233)*

### Phase 7 — Polish ✅
- [[phase7-plan]] / [[phase7-design]]
- [[open-bugs-plan]] / [[open-bugs-design]]
- [[ui-library-analysis]] / [[data-analysis]] *(audits)*
- [[testing-plan]] / [[testing-design]]
- [[tabs-plan]] / [[tabs-design]]

### Phase 7.5 — UI Redesign ✅
- [[ui-redesign-plan]] / [[visual-design-spec]]

### Phase 8 — External Integrations
- [[widget-plan]] / [[widget-design]] ✅ *Now Playing home screen widget*
- [[android-auto-plan]] / [[android-auto-design]] ✅ *Android Auto browse tree*
- [[m3u-import-export-plan]] 🔲 *planned*
- [[sync-providers-plan]] 🔲 *planned — umbrella for MusicBee and YouTube Music*
- [[ytm-sync-plan]] 🔲 *planned — YouTube Music plays, and suggestions for songs to add; spike done*

### Daily Driver 🔨 — the programme
- [[daily-driver-roadmap]] 🔨 *in progress — Phase A (performance) ✅ and Phase D (local-only) ✅; Phase B half done; Phase C not started. Issue #99.*

### Post-Phase 7.5 — Infrastructure & Polish ✅
- [[state-restoration-plan]] / [[state-restoration-design]] ✅ *Player + library tab restoration*
- [[now-playing-sheet-plan]] ✅ *Draggable Now Playing sheet*
- [[animation-improvements-plan]] ✅ *Motion system polish*
- [[logger-plan]] / [[logger-design]] ✅ *Zero-boilerplate caller-aware logger*
- [[song-details-design]] ✅ *Song details panel, and rating from any list*
- [[ci-cd-plan]] ✅ *GitHub Actions CI/CD pipeline*
- [[orchestrator-plan]] 🔨 *in progress — unattended issue work: decision tiers, approvals, device queue*

### Library Restyle ✅
- [[library-restyle-plan]] / [[library-restyle-design]] ✅ *Direction E — square flat library on a 16dp spine, seven waves*

### Screen Refinement 🔨 — current focus
> Canvas → decide → spike in a worktree → COMPARE on device. The workflow is [[screen-refinement-prompt]] and it is **not optional**. Live status and commit ranges: [[status]]; checks still owed: [[open-gates]].

| Screen | Direction | Doc | Status |
| ------ | --------- | --- | ------ |
| Album detail | I+H | [[album-detail-plan]] | ✅ implemented |
| Artist detail | I+H | [[artist-detail-plan]] | ✅ implemented |
| Playlist detail | 2 — Living Collage | [[playlist-detail-plan]] | ✅ implemented |
| History tab | Synthesis | [[history-tab-plan]] · [[history-tab-refactor-design]] | ✅ implemented |
| Now Playing | 2A — cover as ground | [[now-playing-plan]] | ✅ implemented |
| Mini player | DF1 — now/next | [[mini-player-plan]] | ✅ implemented |
| Mini player | H — a slice of Now Playing | [[mini-player-hue-plan]] | 🔲 planned *(replaces DF1)* |
| Queue sheet | B — opaque sectioned sheet | [[queue-redesign-plan]] | ✅ implemented |
| Library grids | GRID-3 — one `LibraryTile` | [[library-grids-design]] | ✅ implemented |
| Library grids | G — name as ground | [[library-grids-plan]] | ⛔ superseded *(dropped at device COMPARE)* |
| Now Playing widget | E — the stack, then F2 — up next | [[screen-refinement/widget-plan\|widget-plan]] | 🔨 built and merged (`de14885`), COMPARE open — unreleased pending it |
| Merge artists | B — from the artist page, then the name | [[merge-artists-plan]] · [[merge-artists-design]] | 🔨 built, COMPARE open |
| Settings | — | — | 🔲 next |

- [[session-2-handoff]] *(working notes)*

---

## Backlog

| Plan                          | Priority | Status     |
| ----------------------------- | -------- | ---------- |
| [[songs-tab-refactor-plan]]   | High     | 🔲 planned |
| [[queue-sheet-plan]]          | Medium   | 🔲 planned |
| [[letter-scrollbar-analysis]] | Medium   | 🔲 planned |
| [[release-automation-plan]]   | Medium   | 🔲 planned |
| [[github-app-plan]]           | Medium   | 🔲 planned |
| [[improvements-plan]]         | Low      | 📋 backlog |

**Superseded**: [[history-tab-refactor-plan]] ⛔ — the History tab was rebuilt instead under screen refinement ([[history-tab-plan]]); what shipped is documented in [[history-tab-refactor-design]].

---

## Project Plan

See [[docs/PLAN]] for the full phase-by-phase project overview with completion checklists.
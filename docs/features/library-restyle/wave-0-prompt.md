---
type: reference
feature: library-restyle
status: complete
tags:
  - type/reference
  - status/complete
  - feature/library-restyle
---

# Wave 0 — session handoff prompt

> **⚠ SUPERSEDED — Wave 0 is complete (2026-08-23). Do not paste this prompt into a new session.**
> It is kept as a record of the handoff, not as instructions. **Three of its five “verified facts”
> turned out to be wrong**, and the corrected versions live in [[library-restyle-plan]]. Work from
> the plan, not from this page.

## Outcome

Wave 0 landed in `be06af7`…`6dfd61a` (6 commits, after the two duplicate `Untitled.base` commits
were squashed). 199 unit tests and 79 instrumented tests pass. The
invariant held: the only visible change is `titleMedium` going Thin → SemiBold.

**Where this prompt was wrong** — all corrected in [[library-restyle-plan]]:

| Claim on this page | Reality |
|---|---|
| Task 2: drop the `labelSmall` override, it “restates its own default” | False. M3 1.4.0 defaults to `Medium`/11sp; the override is `Normal`/12sp, and dropping it would also have stripped Nunito Sans off four call sites. Left untouched. |
| Fact 3: `NowPlayingWidgetPreview.kt` is Glance and has no `LocalExtendedColorScheme` | False. Zero `androidx.glance.*` imports; it already imports and uses `LocalExtendedColorScheme`. It needed no exception. |
| Fact 3: task 4 is “a pure literal → token swap” with no visual change | False. `myAccentColor` (`0xFFFF1D58`) ≠ `accentColor.color` (`0xFFB9003A` / `0xFFFFB2B8`). Doing it as written would have recoloured ~15 files. Resolved by introducing same-valued `brandAccent` / `frostedGlassSurface` tokens instead. |
| Task 3: six downstream weight patches | Only one was real. The list came from grepping `FontWeight.SemiBold` instead of `titleMedium`; four entries styled unrelated type roles. |
| Task 6: `SongItem.kt` projected at ~306 lines | Landed at 265. Decision 5's fallback was not needed. |

What the prompt got right: `displaySmall` having four consumers, the glass modifiers being
unconsolidatable, `concave` having zero callers, the dead `SongListItem` composable, and the warning
that line numbers drift. Waves 1–5 were audited the same way on 2026-08-23 — see the plan's
**Plan health** note.

---

## The prompt (historical record — do not reuse)

```text
Execute Wave 0 of docs/features/library-restyle/library-restyle-plan.md.

Read that plan first — the whole thing, not just Wave 0 — so you understand what the later
waves depend on. The plan is APPROVED for Wave 0 only. Do not ask for approval again, and do
not start Wave 1.

Wave 0 is tasks 1-7. Its defining constraint: NO VISIBLE CHANGE anywhere in the app except
the `titleMedium` weight going Thin -> SemiBold. Everything else in this wave is tokens,
deletions and file moves. If a change would alter what a screen looks like, it belongs to a
later wave — stop and tell me instead of doing it.

Work task by task. After each one: ktlintFormat, ktlintCheck, assembleDebug. Do not batch
tasks before the first build. Commit each task separately, and commit task 4 entirely on its
own — it is the largest mechanical diff.

Five things I have already verified, so trust these over what you might assume:

1. `displaySmall` has FOUR consumers, not one — CustomTabRow plus the alphabet-scrub hint
   letter in AlbumsTabScreen.kt:198, ArtistsTabScreen.kt:207, SongsTabScreen.kt:239. Do NOT
   retarget it in Type.kt. The pivot's weight is a Wave 1 change at the CustomTabRow call site.

2. The glass modifiers CANNOT be consolidated in this plan. frostedGlass, frostedGlassRendered
   and frostedGlass2 all retain callers on excluded detail screens. Delete only `concave`
   (zero callers). Leave `innerShadow` — it has 2 live callers in PlayerControls.

3. Task 4 necessarily edits out-of-scope files (AlbumDetailScreen, ArtistSubTabHeader,
   PlayerControls, QueueSheet, SeekBar, FrostedGlassPill). That is expected. It is a pure
   literal -> token swap and must not change how any of them render.
   Two exceptions, both deliberate: NowPlayingWidgetPreview.kt is Glance and has no
   LocalExtendedColorScheme, so leave it on a literal; and PlayerControls.kt:51,67 imports
   `tertiaryContainerDark` by name — that is a known separate light-theme bug, out of scope,
   leave it exactly as it is.

4. The `SongListItem` composable at SongListItem.kt:60-96 has zero callers. It is dead. The
   live one is `SongItem`, with 7 production call sites.

5. Line numbers in the plan are from 2026-08-22 and will drift as you edit. Grep for the
   symbol rather than trusting a line number.

Two things I want you to push back on rather than silently absorb:
- Task 6 is projected to land SongItem.kt at ~306 lines, over the 300 limit in CLAUDE.md. If
  it comes out materially worse than that, stop and say so — the fallback is documented in
  Decision 5 but I want to choose, not discover.
- If any task turns out to be impossible or wrong the way tasks 2 and 5 originally were,
  stop and tell me. Do not improvise a substitute.

When Wave 0 is done: run the full `test` suite, report anything that broke, and summarise the
diff per task. Then stop. Do not write the design doc — that is Wave 5.
```

---

## Why the prompt is shaped this way

**It names the invariant, not just the tasks.** "No visible change except `titleMedium`" is a
falsifiable check a fresh session can apply to its own work. Task lists alone don't give it a way to
notice it has drifted into Wave 1.

**It front-loads the five verified facts.** Each one is somewhere a reasonable session would
otherwise guess wrong — and two of them (`displaySmall`, glass consolidation) are places where the
plan itself was wrong until they were checked against the code.

**It authorises pushback.** Tasks 2 and 5 were both wrong in the first draft. Telling the session to
stop rather than improvise is the difference between finding out at task 2 and finding out at task 7.

**It fences the end.** Without the last paragraph, a session that finishes Wave 0 cleanly will
usually keep going into Wave 1, because the plan is right there and the momentum is real.

## If you'd rather not start a fresh session

The prompt works as-is in this session too. The only thing a fresh session loses is the reasoning
behind the five decisions, and those are all recorded in the plan's Decisions section.

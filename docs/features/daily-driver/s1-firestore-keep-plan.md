---
type: plan
feature: daily-driver
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/daily-driver
---

# S1 — keep the Firestore models through R8, and gate it — plan (issue #127)

**Written**: 2026-09-10, against `1428546` (branch `fix/127-firestore-r8-keep-gate`, cut from
`main`). Detail and evidence live in [[daily-driver-roadmap]] § S1.

> **This is a handoff spec.** It is written to be executed by someone — or some agent — with no
> access to the conversation that produced it. Everything needed is in this document. If something
> here is ambiguous or looks wrong, **stop and ask**; do not fill the gap with your own judgement.
> Read `AGENTS.md` at the repo root before your first tool call.

---

## Context

`SyncRepositoryImpl` reads every remote document through Firestore's reflective mapper:

```kotlin
doc.toObject(FirestoreSongMetadata::class.java)!!
```

Firestore's `CustomClassMapper` binds document fields to Java fields and getters **by name**.
`app/proguard-rules.pro` keeps the Firestore *library* (`com.google.firebase.firestore.**`,
`com.google.firestore.**`, `io.grpc.**`) but keeps **nothing** in
`com.jpishimwe.syncplayer.data.sync`. The release build sets `isMinifyEnabled = true`.

Confirmed against the real mapping file from a release build
(`app/build/outputs/mapping/release/mapping.txt`, 2026-09-04):

```
com.jpishimwe.syncplayer.data.sync.FirestoreHistoryEvent -> gc.h:
    java.lang.String fingerprint -> a
    long playedAt -> b
com.jpishimwe.syncplayer.data.sync.FirestorePlaylist -> gc.i:
    java.lang.String name -> a
    long createdAt -> b
    long lastModified -> c
    java.lang.Long deletedAt -> d
    java.util.List songs -> e
com.jpishimwe.syncplayer.data.sync.FirestorePlaylistSong -> gc.j:
com.jpishimwe.syncplayer.data.sync.FirestoreSongMetadata -> gc.k:
```

Every field is renamed to a single letter. A document with a `playCount` field has nothing to bind
to on `gc.k`, so **every `pull()` in a release build deserialises to defaults**:

| Pull | Deserialises to | Effect |
|---|---|---|
| `songs/{fingerprint}` | `playCount=0, rating=0, lastPlayed=0, lastModified=0` | `ConflictResolver` is max-wins on counts and last-write-wins on `lastModified`, so zeros always lose. Silent no-op. |
| `history/{autoId}` | `fingerprint="", playedAt=0` | `fingerprintToSong[""]` misses; every event is skipped. Silent no-op. |
| `playlists/{remoteId}` | `name="", createdAt=0, lastModified=0, songs=[]` | **Destructive.** A remote playlist with no local match creates an empty unnamed local playlist; and `remotePlaylistWins(local, 0)` is true for any local playlist still at `lastModified == 0`, which then has its **name overwritten with `""` and its song list cleared**. |

`push` is unaffected — it writes literal maps and serialises *out* of the objects, which
obfuscation does not break. The failure is therefore **asymmetric**: the pushing device sees a
perfectly healthy sync and only the receiving device is wrong.

Why nothing caught it, and why this plan is mostly about the gate rather than the fix:

- `SyncOrchestratorTest`'s 17 cases all inject a **fake** `SyncRepository`, so `toObject` is never
  called in any test.
- All four offline gates build `debug`, where minification is off.
- CI (`.github/workflows/ci-shared.yml`) never builds `release` at all.

The keep rules are four lines. **The gate is the actual deliverable** — without it this regresses
the next time someone touches `proguard-rules.pro`, and regresses just as silently.

---

## Scope

**Included**

1. Keep rules in `app/proguard-rules.pro` for the app's own Firestore document classes.
2. A **Gradle verification task** that builds the minified release, reads the R8 mapping file, and
   fails if any of the four document classes or their fields have been renamed or removed.
3. That task wired into CI.
4. Uncommenting `-keepattributes SourceFile,LineNumberTable` (and its paired
   `-renamesourcefileattribute SourceFile`) so the next release crash has a readable stack trace.

**Excluded** — out of scope, do not do these:

- Any change to sync *logic*: `SyncOrchestrator`, `SyncRepositoryImpl`, `ConflictResolver`.
- S2–S6 from the roadmap (history dedup, incremental pull, batched push, transactions, splitting
  the arbitration timestamp). They are separate issues. Several of them *look* broken while reading
  this code. Leave them.
- Migrating off reflective `toObject` to manual field mapping. That is a valid alternative fix and
  it is **rejected** here: it is a much larger diff across every read site, and it does not remove
  the need for a gate.
- Adding `@Keep` annotations to the four data classes instead of ProGuard rules. Also valid, also
  rejected — the rules keep the policy in one reviewable file next to the other keep rules.

## Do not touch

Binding. Anything in this list is deliberate as it stands:

- **`FirestoreModelsKt -> R8$$REMOVED$$CLASS$$940` in the old mapping file is not a bug.** That
  facade holds the `isDeleted` extension property, which is resolved at **compile time**, not
  reflectively. R8 inlining it away is correct and harmless. Do not chase it.
- **`FirestorePlaylist.deletedAt` stays `Long?`.** Its nullability is documented as deliberate —
  historical documents may lack the field. Do not "clean up" the type or the `isDeleted` helper.
- **Do not remove the `-keepclassmembers … <init>()` rule as redundant.** `-keep class X { *; }`
  does already retain constructors; the second rule is kept deliberately as documentation of *why*
  (Firestore needs a no-arg constructor). Leave both.
- **`baselineProfile { dexLayoutOptimization = false }`** in `app/build.gradle.kts` — a prior R8
  miscompile workaround. Do not touch it, and do not enable it "now that R8 is newer".
- `testBuildType` is unset (so it defaults to `debug`). **Do not set it to `release`** — that would
  silently move `assembleDebugAndroidTest`/`connectedAndroidTest` off debug and break an existing
  gate. See the rejected alternatives below.
- Every other keep rule already in `proguard-rules.pro`. Add to the file; change nothing in it.
- No `.md` file is a deliverable of this task. Do not edit `CLAUDE.md`, `docs/status.md`, or this
  plan. A design doc is written separately, not by you.

---

## Approach

### The fix

Append to `app/proguard-rules.pro`:

```proguard
# The app's own Firestore documents are bound by reflection on field names, so R8 must not
# rename them or strip the synthesised no-arg constructor. See #127.
-keep class com.jpishimwe.syncplayer.data.sync.Firestore** { *; }
-keepclassmembers class com.jpishimwe.syncplayer.data.sync.Firestore** {
    <init>();
}
```

and uncomment the two attribute lines near the top of the same file (currently commented out at
lines 17 and 21):

```proguard
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
```

### The gate

A Gradle task in `app/build.gradle.kts` — suggested name `checkFirestoreKeepRules`, group
`verification` — that:

1. depends on `assembleRelease` (the minified build is the point; nothing weaker exercises R8's
   real release configuration),
2. reads `app/build/outputs/mapping/release/mapping.txt`,
3. asserts, for each of the four classes below, that **the class is present** in the mapping file
   **and** maps to itself, and that **every listed field maps to itself**,
4. fails the build with a message naming the offending class or field.

The four document classes and the fields the deserialiser binds
(`app/src/main/java/com/jpishimwe/syncplayer/data/sync/FirestoreModels.kt`):

| Class | Fields |
|---|---|
| `FirestoreSongMetadata` | `playCount`, `rating`, `lastPlayed`, `lastModified` |
| `FirestorePlaylistSong` | `fingerprint`, `position` |
| `FirestorePlaylist` | `name`, `createdAt`, `lastModified`, `deletedAt`, `songs` |
| `FirestoreHistoryEvent` | `fingerprint`, `playedAt` |

Mapping-file syntax, for reference. A **renamed** class and field look like this:

```
com.jpishimwe.syncplayer.data.sync.FirestorePlaylist -> gc.i:
    java.lang.String name -> a
```

A **kept** one maps to itself:

```
com.jpishimwe.syncplayer.data.sync.FirestorePlaylist -> com.jpishimwe.syncplayer.data.sync.FirestorePlaylist:
    java.lang.String name -> name
```

**The trap, and the reason presence is asserted separately:** if R8 removes a class outright it
does not appear in `mapping.txt` at all. A naive check that only scans for renamed entries passes
happily on an absent class — which is the *worse* failure. Assert presence first, then identity.

Firestore's mapper also binds through getters (`getPlayCount()` and friends). Checking the fields
is the core assertion; also asserting the getters are unrenamed is welcome but not required.

### Rejected gate shapes

State these as decided; do not re-open them:

- **A `connectedAndroidTest` on the release variant.** Requires `testBuildType = "release"`, which
  moves the existing instrumented gate off debug, and requires a physical device — so it could
  never run in CI.
- **A `testProguardFiles`-based unit check.** Runs R8 over a *different*, synthetic configuration,
  so it can pass while the real release build fails. It does not test the artifact that ships.

---

## Tasks

Build after each step. Do not write everything and build once at the end.

1. **Baseline the failure first.** Before adding any keep rule, run `.\gradlew.bat assembleRelease`
   and inspect `app/build/outputs/mapping/release/mapping.txt`. Confirm with your own eyes that the
   four classes are renamed to short names. **Paste what you found.** If they are *not* renamed,
   stop and report that — the premise of this plan would be wrong.
2. Write the `checkFirestoreKeepRules` task. Run it. **It must fail**, naming a renamed class.
   Paste the failure output.
3. Add the keep rules and uncomment the two `-keepattributes` lines.
4. Run the task again. It must now pass. Paste the output, plus the new `mapping.txt` lines for the
   four classes.
5. **Prove the gate is real**: comment the keep rules out again, re-run, confirm it goes back to
   red, then restore them. A gate that has never been observed failing is not a gate. Paste both.
6. Wire it into CI — add a step to `.github/workflows/ci-shared.yml` that runs the task. Note that
   CI runs on Ubuntu and that file uses `./gradlew`; the `.\gradlew.bat` form is for the local
   Windows shell only. `assembleRelease` is slow, so check whether the job's `timeout-minutes: 15`
   needs raising, and say what you observed rather than guessing.
7. Run the four offline gates.

---

## Verification

Copy-pasteable, with the expected result. Local shell is Windows.

```
.\gradlew.bat :app:checkFirestoreKeepRules
```

→ **BUILD SUCCESSFUL**, and with the keep rules removed → **BUILD FAILED** with a message naming
the renamed class.

```
.\gradlew.bat assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest
```

→ all four succeed. `testDebugUnitTest` is **402 tests, all passing** as of `1428546`; report the
number you actually get. Any new test you add moves that number and that is fine — say so.

Then confirm by hand, in `app/build/outputs/mapping/release/mapping.txt`:

```
com.jpishimwe.syncplayer.data.sync.FirestoreSongMetadata -> com.jpishimwe.syncplayer.data.sync.FirestoreSongMetadata:
    int playCount -> playCount
```

**Not in scope to verify**, and do not attempt it: an end-to-end two-device sync. That needs two
signed-in devices and a real Firestore project. It is the user's manual acceptance step, after
this lands.

---

## Handoff notes

- **Parallel work, expect one conflict.** The four keep rules also exist, uncommitted, in the main
  checkout's working tree on branch `feat/94-background-sync`. That branch is not this task's
  problem — but whichever lands second will conflict trivially in `app/proguard-rules.pro`. Resolve
  by keeping one copy of the rules. Do not go looking for that branch.
- `app/proguard-rules.pro` currently has **no trailing newline**. Appending to it will show as a
  modified last line in the diff. That is expected, not a mistake.
- The release build is signed with the **debug** key unless `RELEASE_KEYSTORE_PATH` is set in the
  environment, so `assembleRelease` works with no keystore setup. It is slow — several minutes.
- `local.properties` and `app/google-services.json` are gitignored and have already been copied
  into this worktree. They are required for the build; do not commit them.

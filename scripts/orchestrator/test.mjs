// Tests for the orchestrator's scripts, and for the size of its skill. Uses throwaway repositories; needs no network.
//
//   node --test scripts/orchestrator/test.mjs
import assert from "node:assert/strict";
import { execFileSync, spawn, spawnSync } from "node:child_process";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, readdirSync, realpathSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { after, describe, test } from "node:test";
import { commandProblem, fileProblem, problem } from "./guard.mjs";
import { DOCS, ON_DEVICE, coveredBy, emulatorState, judge, mainState, testedAs } from "./land.mjs";
import { git, here } from "./lib.mjs";
import { ATTENDED, NEVER, floorFor, floorOfDiff } from "./tiers.mjs";
import { AT_FIRST, PAGE_EVERY, PAGE_EVERY_AT_FIRST, WAIT_AT_MOST, loadState, maintainerActions, outcome } from "./wait.mjs";

const temp = realpathSync.native(mkdtempSync(join(tmpdir(), "orchestrator-"))).replace(/\\/g, "/");
after(() => rmSync(temp, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 }));

const write = (root, path, text) => {
  mkdirSync(dirname(join(root, path)), { recursive: true });
  writeFileSync(join(root, path), text);
};
const commit = (root, path, text = `${Math.random()}\n`) => {
  write(root, path, text);
  git(root, "add", "-A");
  git(root, "commit", "-qm", `change ${path}`);
  return git(root, "rev-parse", "HEAD");
};
/** A main checkout with an origin, like the real one. */
function project(name) {
  const root = `${temp}/${name}`;
  execFileSync("git", ["init", "-q", "--bare", "-b", "main", `${root}.git`]);
  execFileSync("git", ["init", "-q", "-b", "main", root]);
  for (const [key, value] of [["user.name", "t"], ["user.email", "t@example.com"], ["commit.gpgsign", "false"], ["core.autocrlf", "false"]]) {
    git(root, "config", key, value);
  }
  git(root, "remote", "add", "origin", `${root}.git`);
  write(root, ".gitignore", ".claude/worktrees\nlocal.properties\ngoogle-services.json\nbuild/\n");
  commit(root, "app/a.kt", "one\ntwo\nthree\n");
  git(root, "push", "-q", "origin", "main");
  write(root, "local.properties", "sdk\n");
  write(root, "app/google-services.json", "{}\n");
  return root;
}
const main = "app/src/main/java/com/jpishimwe/syncplayer";

describe("workflows", () => {
  const repo = join(here, "../..");
  const workflow = (name) => readFileSync(join(repo, ".github/workflows", name), "utf8").replace(/\r/g, "");

  test("instrumented.yml starts on a PR for the same files as land.mjs asks an emulator run for", () => {
    const list = workflow("instrumented.yml").match(/\n {4}paths:\n((?: {6}- '.*'\n)+)/)[1];
    const globs = [...list.matchAll(/'(.*)'/g)].map(([, glob]) => glob);
    const pattern = (glob) =>
      glob
        .replace(/[.+()]/g, "\\$&")
        .replace(/\*\*\/|\*\*|\*/g, (star) => ({ "**/": "(.*/)?", "**": ".*", "*": "[^/]*" })[star]);
    const starts = new RegExp(`^(${globs.map(pattern).join("|")})$`);
    const near = [
      "app/src/androidTest/a/B.kt", "app/src/debug/res/values/a.xml", "app/src/main/res/a/b/c.xml", "app/src/main/resources/a.xml",
      "app/src/test/java/com/jpishimwe/syncplayer/ui/ATest.kt", `${main}/di/AppModule.kt`, `${main}/data/LibraryReconciler.kt`,
      `${main}/data/LibraryReconcilerHelper.kt`, `${main}/data/localization/A.kt`, `${main}/model/Song.kt`, `${main}/uikit/A.kt`,
      "gradle.properties", "app/gradle.properties", "app/gradle/a.toml", "gradle/libs.versions.toml", "settings.gradle.kts",
      "baselineprofile/build.gradle.kts", "AndroidManifest.xml", "app/src/debug/AndroidManifest.xml", "docs/status.md",
    ];
    for (const path of [...git(repo, "ls-files").split("\n"), ...near]) {
      assert.equal(starts.test(path), ON_DEVICE.test(path), path);
      assert.ok(!(DOCS.test(path) && starts.test(path)), `${path} is a document, which must start nothing`);
    }
  });

  test("every copy of the list of documents is the same", () => {
    const ignored = (name) => workflow(name).match(/\n {4}paths-ignore:\n((?: {6}- '.*'\n)+)/)[1].match(/'.*'/g);
    assert.deepEqual(ignored("ci-main.yml"), ignored("ci.yml"));
    // '**/*.md' is \.md$, and 'docs/**' is ^docs/
    const pattern = ignored("ci.yml").map((glob) => {
      const plain = glob.slice(1, -1).replace(/\./g, "\\.");
      return plain.startsWith("**/*") ? `${plain.slice(4)}$` : `^${plain.replace(/\*\*$/, "")}`;
    });
    const expected = `(${pattern.join("|")})`;
    for (const file of ["git-hooks/pre-push", "gates.sh", "hooks/branch-guard.mjs", "orchestrator/land.mjs"]) {
      const lists = readFileSync(join(repo, "scripts", file), "utf8").replaceAll("\\/", "/").match(/\(\\\.md\$.*?\)/g);
      assert.deepEqual(lists, [expected], file);
    }
    assert.ok(DOCS.test(".design/playlists/canvas.json"));
    assert.ok(!DOCS.test("app/.design/a.kt"));
  });

  test("the check that land.mjs looks for waits for every other job in ci-shared.yml", () => {
    const jobs = workflow("ci-shared.yml").split("\njobs:\n")[1];
    const names = [...jobs.matchAll(/^ {2}([\w-]+):$/gm)].map(([, name]) => name);
    const gate = jobs.split("\n  build-and-test:\n")[1];
    assert.ok(names.length > 1);
    assert.deepEqual(gate.match(/^ {4}needs: \[(.*)\]$/m)[1].split(", "), names.filter((name) => name !== "build-and-test"));
    assert.match(gate, /^ {4}if: always\(\)$/m);
  });
});

describe("tiers", () => {
  const cases = [
    [1, "app/src/test/java/com/jpishimwe/syncplayer/data/sync/SyncTest.kt"],
    [1, `${main}/service/PlayCountTracker.kt`],
    [1, `${main}/ui/player/PlayerViewModel.kt`],
    [1, "docs/status.md"],
    [2, `${main}/ui/player/NowPlaying.kt`],
    [2, "app/src/main/res/values/strings.xml"],
    [2, "app/src/main/AndroidManifest.xml"],
    [2, `${main}/data/local/PlaylistDao.kt`],
    [2, `${main}/model/Song.kt`],
    [3, `${main}/data/local/SongSyncDao.kt`],
    [3, `${main}/di/SyncModule.kt`],
    [1, `${main}/SyncPlayerApplication.kt`],
    [2, "gradle/libs.versions.toml"],
    [2, "app/build.gradle.kts"],
    [2, `${main}/data/local/Migration13To14.kt`],
    [2, ".github/workflows/ci.yml"],
    [2, "CLAUDE.md"],
    [2, "something-new.txt"],
    [3, `${main}/data/sync/SyncOrchestrator.kt`],
    [3, "firestore.rules"],
    [ATTENDED, ".claude/settings.json"],
    [ATTENDED, "scripts/orchestrator/tiers.mjs"],
    [ATTENDED, "scripts/gates.sh"],
    [NEVER, ".github/workflows/release.yml"],
    [NEVER, "app/release.keystore"],
  ];
  for (const [tier, path] of cases) test(`${path} is ${tier}`, () => assert.equal(floorFor([path]).tier, tier));
  test("the strictest file decides", () => assert.equal(floorFor(["docs/a.md", "firestore.rules"]).tier, 3));
  // QueueDao.kt declares the queue table beside its DAO. #228 added a transaction and left the table alone.
  const table = `@Entity(tableName = "queue")
data class QueueEntity(
    @PrimaryKey val id: String,
    var position: Int,
)
`;
  const dao = `
@Dao
interface QueueDao {
    @Query("DELETE FROM queue")
    suspend fun clearQueue()
}
`;
  const view = `const val SONGS_VIEW_SQL =
    """
SELECT * FROM songs
    """

@DatabaseView(viewName = "v", value = SONGS_VIEW_SQL)
data class SongView(
    val id: Long,
)
`;
  const converter = `class RatingConverter {
    @TypeConverter
    fun toInt(rating: Rating): Int = rating.value
}
`;
  // The word `class` inside the annotation must not end the declaration before its columns.
  const keyed = `@Entity(
    tableName = "song_override",
    foreignKeys = [ForeignKey(entity = Song::class, parentColumns = ["id"], childColumns = ["songId"])],
)
data class SongOverrideEntity(
    @PrimaryKey val songId: Long,
)
`;
  const stored = `${table}
enum class Rating(
    val value: Int,
) {
    EXCELLENT(5),
}
`;
  const replaceQueue = dao.replace("suspend fun clearQueue()", "suspend fun clearQueue()\n\n    @Transaction\n    suspend fun replaceQueue() = clearQueue()");
  const schema = [
    [1, "a DAO change beside the table (#228)", table + dao, table + replaceQueue],
    [1, "a comment and new spacing on the table", table + dao, `// The queue.\n${table.replace("    var", "    // Order.\n    var  ")}${dao}`],
    [1, "a function beside a view", view, `${view}\nfun helper() = 1\n`],
    [1, "a constant in a file with no table", 'const val KEY = "a"\n', 'const val KEY = "b"\n'],
    [2, "a new column", table + dao, table.replace("    var", "    val songId: Long,\n    var") + dao],
    [2, "a new index or table name", table, table.replace('"queue"', '"play_queue"')],
    [2, "the SQL behind a view", view, view.replace("FROM songs", "FROM songs WHERE hiddenAt = 0")],
    [2, "what a converter stores", converter, converter.replace("rating.value", "rating.ordinal")],
    [2, "a new column below a foreign key", keyed, keyed.replace("    @PrimaryKey", "    val year: Int,\n    @PrimaryKey")],
    [2, "the number an enum stores", stored, stored.replace("EXCELLENT(5)", "EXCELLENT(10)")],
    [2, "a table that is new", "", table],
    [2, "a table that is gone", table + dao, dao],
  ];
  for (const [tier, name, before, after] of schema) {
    test(`${name} is ${tier}`, () => assert.equal(floorFor([`${main}/data/local/QueueDao.kt`], () => [before, after]).tier, tier));
  }
  test("the diff is read on both sides", () => {
    const root = project("schema");
    const path = `${main}/data/local/QueueDao.kt`;
    const base = commit(root, path, table + dao);
    const changed = commit(root, path, table + replaceQueue);
    assert.equal(floorOfDiff(root, base, changed).tier, 1);
    assert.equal(floorOfDiff(root, changed, commit(root, path, table.replace("Int", "Long") + replaceQueue)).tier, 2);
  });
  test("moving or deleting a sync file still counts", () => {
    const root = project("tiers");
    commit(root, `${main}/data/sync/A.kt`, "a long enough body to be seen as a rename\n");
    const base = git(root, "rev-parse", "HEAD");
    mkdirSync(join(root, main, "util"), { recursive: true });
    git(root, "mv", `${main}/data/sync/A.kt`, `${main}/util/A.kt`);
    git(root, "commit", "-qm", "move");
    assert.equal(floorOfDiff(root, base, "HEAD").tier, 3);
  });
});

describe("land", () => {
  const head = "a".repeat(40);
  const marker = (verdict = "pass", login = "syncplayer-bot[bot]") => ({ login, body: `<!-- code-review: ${verdict} ${head} -->` });
  const facts = (change = {}, prChange = {}) => ({
    comments: [marker()],
    floor: 1,
    covered: [head],
    behind: [],
    files: [`${main}/util/A.kt`],
    mainRun: "green",
    unattended: true,
    ...change,
    pr: {
      state: "OPEN",
      isDraft: false,
      baseRefName: "main",
      isCrossRepository: false,
      author: { login: "app/syncplayer-bot" },
      body: "**Tier:** 1\n",
      reviews: [],
      statusCheckRollup: [{ __typename: "CheckRun", name: "build-and-test / build-and-test", status: "COMPLETED", conclusion: "SUCCESS" }],
      mergeable: "MERGEABLE",
      ...prChange,
    },
  });
  const review = (state, oid = head, by = "jishimwe") => ({ author: { login: by }, state, commit: { oid } });
  const check = (status, conclusion, name = "build-and-test / build-and-test") => [{ __typename: "CheckRun", name, status, conclusion }];
  const at = (minute, ...rest) => check(...rest).map((entry) => ({ ...entry, workflowName: "CI", startedAt: `2026-12-23T09:0${minute}:00Z` }));
  const outcome = (given) => {
    const { refuse, wait } = judge(given);
    return refuse.length ? "refuse" : wait.length ? "wait" : "merge";
  };
  const tier2 = "Tier: 2\n";
  const cases = [
    ["tier 1, green and reviewed", "merge", facts()],
    ["tier 2 without approval", "wait", facts({}, { body: tier2 })],
    ["tier 2 approved", "merge", facts({}, { body: tier2, reviews: [review("APPROVED")] })],
    ["tier 1 claimed on a tier 2 path", "wait", facts({ floor: 2 })],
    ["approval on an older commit", "wait", facts({}, { body: tier2, reviews: [review("APPROVED", "b".repeat(40))] })],
    ["approval kept through a clean update from main", "merge", facts({ covered: [head, "b".repeat(40)] }, { body: tier2, reviews: [review("APPROVED", "b".repeat(40))] })],
    ["approval, then changes requested", "refuse", facts({}, { body: tier2, reviews: [review("APPROVED"), review("CHANGES_REQUESTED")] })],
    ["approval, then a plain comment", "merge", facts({}, { body: tier2, reviews: [review("APPROVED"), review("COMMENTED")] })],
    ["approval withdrawn", "wait", facts({}, { body: tier2, reviews: [review("DISMISSED")] })],
    ["someone else's approval", "wait", facts({}, { body: tier2, reviews: [review("APPROVED", head, "stranger")] })],
    ["the bot's own approval", "wait", facts({}, { body: tier2, reviews: [review("APPROVED", head, "syncplayer-bot")] })],
    ["the untouched PR template", "refuse", facts({}, { body: readFileSync(join(here, "../../.github/pull_request_template.md"), "utf8") })],
    ["no tier line", "refuse", facts({}, { body: "hello" })],
    ["guard files in an unattended run", "refuse", facts({ floor: ATTENDED }, { reviews: [review("APPROVED")] })],
    ["guard files, attended and approved", "merge", facts({ floor: ATTENDED, unattended: false }, { reviews: [review("APPROVED")] })],
    ["guard files, attended, not approved", "wait", facts({ floor: ATTENDED, unattended: false })],
    ["release files, even approved", "refuse", facts({ floor: NEVER, unattended: false }, { reviews: [review("APPROVED")] })],
    ["a workflow file", "refuse", facts({ files: [".github/workflows/ci.yml"] })],
    ["CI failed", "refuse", facts({}, { statusCheckRollup: check("COMPLETED", "FAILURE") })],
    ["CI running", "wait", facts({}, { statusCheckRollup: check("IN_PROGRESS", "") })],
    ["CI never ran on code", "wait", facts({}, { statusCheckRollup: check("COMPLETED", "SUCCESS", "SonarCloud") })],
    ["CI skipped on code", "wait", facts({}, { statusCheckRollup: check("COMPLETED", "SKIPPED") })],
    ["docs need no CI", "merge", facts({ files: ["docs/a.md"] }, { statusCheckRollup: [] })],
    ["another check failed", "refuse", facts({}, { statusCheckRollup: [...check("COMPLETED", "SUCCESS"), ...check("COMPLETED", "FAILURE", "SonarCloud")] })],
    ["not reviewed", "wait", facts({ comments: [] })],
    ["review of an older commit", "wait", facts({ covered: ["c".repeat(40)] })],
    ["review failed after passing", "refuse", facts({ comments: [marker("pass"), marker("fail")] })],
    ["review marker from someone else", "wait", facts({ comments: [marker("pass", "stranger")] })],
    ["review marker from a user who took the bot's name", "wait", facts({ comments: [marker("pass", "syncplayer-bot")] })],
    ["a PR by a user who took the bot's name", "refuse", facts({}, { author: { login: "syncplayer-bot" } })],
    ["tier 1 with changes requested", "refuse", facts({}, { reviews: [review("CHANGES_REQUESTED")] })],
    ["cancelled, then run again", "merge", facts({}, { statusCheckRollup: [...at(2, "COMPLETED", "SUCCESS"), ...at(1, "COMPLETED", "CANCELLED")] })],
    ["passed, then failed when run again", "refuse", facts({}, { statusCheckRollup: [...at(1, "COMPLETED", "SUCCESS"), ...at(2, "COMPLETED", "FAILURE")] })],
    ["passed, and queued again", "wait", facts({}, { statusCheckRollup: [{ ...check("QUEUED", "")[0], startedAt: "0001-01-01T00:00:00Z" }, ...at(1, "COMPLETED", "SUCCESS")] })],
    ["main has newer code", "wait", facts({ behind: [`${main}/util/B.kt`] })],
    ["main has newer docs only", "merge", facts({ behind: ["docs/b.md"] })],
    ["a docs PR behind on code", "merge", facts({ files: ["docs/a.md"], behind: ["app/x.kt"] })],
    ["main is red", "refuse", facts({ mainRun: "red" })],
    ["main is still running", "wait", facts({ mainRun: "running" })],
    ["UI without an emulator run", "wait", facts({ files: [`${main}/ui/player/A.kt`] })],
    ["UI, emulator running", "wait", facts({ files: [`${main}/ui/player/A.kt`], emulator: "running" })],
    ["UI, emulator failed", "refuse", facts({ files: [`${main}/ui/player/A.kt`], emulator: "red" })],
    ["UI, emulator green", "merge", facts({ files: [`${main}/ui/player/A.kt`], emulator: "green" })],
    ["device tests without an emulator run", "wait", facts({ files: ["app/src/androidTest/java/com/jpishimwe/syncplayer/ATest.kt"] })],
    ["resources without an emulator run", "wait", facts({ files: ["app/src/main/res/values/strings.xml"] })],
    ["the database without an emulator run", "wait", facts({ files: [`${main}/data/local/SongDao.kt`] })],
    ["the reconciler without an emulator run", "wait", facts({ files: [`${main}/data/LibraryReconciler.kt`] })],
    ["an entity without an emulator run", "wait", facts({ files: [`${main}/model/Song.kt`] })],
    ["a library without an emulator run", "wait", facts({ files: ["gradle/libs.versions.toml"] })],
    ["the build settings without an emulator run", "wait", facts({ files: ["gradle.properties"] })],
    ["a build file without an emulator run", "wait", facts({ files: ["app/build.gradle.kts"] })],
    ["the settings build file without an emulator run", "wait", facts({ files: ["settings.gradle.kts"] })],
    ["the manifest without an emulator run", "wait", facts({ files: ["app/src/main/AndroidManifest.xml"] })],
    ["dependency wiring without an emulator run", "wait", facts({ files: [`${main}/di/AppModule.kt`] })],
    ["unit tests need no emulator", "merge", facts({ files: ["app/src/test/java/com/jpishimwe/syncplayer/ui/ATest.kt"] })],
    ["conflicts", "refuse", facts({}, { mergeable: "CONFLICTING" })],
    ["already merged", "refuse", facts({}, { state: "MERGED" })],
    ["a draft", "refuse", facts({}, { isDraft: true })],
    ["a fork", "refuse", facts({}, { isCrossRepository: true })],
    ["not opened by the bot", "refuse", facts({}, { author: { login: "jishimwe" } })],
    ["another base", "refuse", facts({}, { baseRefName: "dev" })],
  ];
  for (const [name, expected, given] of cases) test(name, () => assert.equal(outcome(given), expected));

  test("CI Main: cancelled runs are skipped", () => {
    const entry = (status, conclusion) => ({ status, conclusion });
    assert.equal(mainState([entry("completed", "cancelled"), entry("completed", "success")]), "green");
    assert.equal(mainState([entry("completed", "failure"), entry("completed", "success")]), "red");
    assert.equal(mainState([entry("in_progress", ""), entry("completed", "success")]), "running");
    assert.equal(mainState([]), "running");
  });

  test("the emulator's last word on this version", () => {
    const entry = (headSha, status, conclusion) => ({ headSha, status, conclusion });
    const green = entry("b", "completed", "success");
    assert.equal(emulatorState([], ["a"]), null);
    assert.equal(emulatorState([green], ["a"]), null, "another version");
    assert.equal(emulatorState([green], ["a", "b"]), "green", "kept through a clean update from main");
    assert.equal(emulatorState([entry("b", "completed", "cancelled"), green], ["b"]), "green");
    assert.equal(emulatorState([entry("b", "completed", "skipped"), green], ["b"]), "green", "skipped on a draft");
    assert.equal(emulatorState([entry("b", "completed", "skipped")], ["b"]), null);
    assert.equal(emulatorState([entry("b", "completed", "failure"), green], ["b"]), "red");
    assert.equal(emulatorState([entry("b", "completed", "timed_out")], ["b"]), "red");
    assert.equal(emulatorState([entry("b", "in_progress", ""), green], ["b"]), "running");
  });

  test("an emulator run holds until main brings in code those tests exercise", () => {
    const root = project("tested");
    git(root, "switch", "-qc", "work");
    const tested = commit(root, `${main}/ui/A.kt`);
    const update = (path) => {
      git(root, "switch", "-q", "main");
      commit(root, path);
      git(root, "push", "-q", "origin", "main");
      git(root, "switch", "-q", "work");
      git(root, "merge", "-q", "--no-edit", "origin/main");
      const head = git(root, "rev-parse", "HEAD");
      return testedAs(root, head, coveredBy(root, head)).includes(tested);
    };
    assert.equal(update("docs/a.md"), true);
    assert.equal(update(`${main}/ui/B.kt`), false);
  });

  test("an approval survives only a merge of main that git makes by itself", () => {
    const root = project("covered");
    git(root, "switch", "-qc", "work");
    const approved = commit(root, "app/b.kt");
    assert.deepEqual(coveredBy(root, approved), [approved]);
    git(root, "switch", "-q", "main");
    commit(root, "app/c.kt");
    git(root, "push", "-q", "origin", "main");
    git(root, "switch", "-q", "work");
    git(root, "merge", "-q", "--no-edit", "origin/main");
    const clean = git(root, "rev-parse", "HEAD");
    assert.deepEqual(coveredBy(root, clean), [clean, approved]);
    // Something slipped into the merge commit itself.
    write(root, "app/sneaky.kt", "x\n");
    git(root, "add", "-A");
    git(root, "commit", "-q", "--amend", "--no-edit");
    const amended = git(root, "rev-parse", "HEAD");
    assert.deepEqual(coveredBy(root, amended), [amended]);
    // A merge of some other branch.
    git(root, "reset", "-q", "--hard", approved);
    git(root, "switch", "-qc", "other", "main");
    commit(root, "app/d.kt");
    git(root, "switch", "-q", "work");
    git(root, "merge", "-q", "--no-edit", "other");
    const foreign = git(root, "rev-parse", "HEAD");
    assert.deepEqual(coveredBy(root, foreign), [foreign]);
  });
});

describe("guard", () => {
  const root = project("guard");
  const tree = `${root}/.claude/worktrees/issue-7`;
  git(root, "worktree", "add", "-q", "-b", "fix/7-thing", tree);
  const other = `${root}/.claude/worktrees/perf`;
  git(root, "worktree", "add", "-q", "-b", "perf/1-trace", other);
  const blocked = (command, cwd = tree) => (commandProblem(command, cwd, root) ? "blocked" : "allowed");
  const cases = {
    blocked: [
      "gh pr merge 5 --merge",
      "GH_TOKEN=$t gh pr review 5 --approve",
      "gh -R a/b pr merge 5",
      "gh api -X PUT repos/a/b/pulls/5/merge",
      "gh api repos/a/b/pulls/5/reviews -f event=APPROVE",
      "gh api graphql -f query=x",
      "gh release create v1",
      "gh workflow run bump.yml",
      "gh secret set X",
      "gh issue edit 7 --add-label agent-ready",
      'GH_TOKEN=$token gh issue edit 7 --add-label "bug,agent-ready"',
      "gh issue create --title x --body y --label agent-ready",
      "gh issue new --title x --body y -lAgent-Ready",
      "gh issue edit 7 \\\n  --add-label agent-ready",
      "gh pr \\\n  merge 5",
      "gh pr `\n  merge 5",
      "ls C:\\sdk\\\nadb uninstall x",
      `x=\`ls \`\ncd ${root}\ngit reset --hard`,
      "gh auth token",
      "git push",
      "git push origin main",
      "git push origin HEAD:main",
      "git push --force origin HEAD",
      "git push origin +fix/7-thing",
      "git push origin HEAD --no-verify",
      "git push origin HEAD --tags",
      "git push origin --delete fix/7-thing",
      `git -C ${root} push origin HEAD`,
      "git tag v9",
      "git config core.hooksPath x",
      "git stash",
      "git commit --no-verify -m x",
      "git worktree remove x",
      `cd ${root} && git commit -m x`,
      `git -C "${root}" switch main`,
      "./gradlew.bat --stop",
      "./gradlew.bat connectedAndroidTest",
      "./gradlew.bat :app:connectedDebugAndroidTest",
      "./gradlew.bat installDebug",
      "adb devices",
      '"$LOCALAPPDATA/Android/Sdk/platform-tools/adb.exe" shell ls',
      "cd x && C:/sdk/adb.exe uninstall y",
      "cat ~/.syncplayer-bot/private-key.pem",
      '& "C:\\sdk\\platform-tools\\adb.exe" uninstall x',
      'bash -c "adb uninstall x"',
      "timeout 10 adb devices",
      "sleep 1 & adb devices",
      "adb devices; echo device-test.sh run",
      "echo $(adb devices)",
      '"$ADB" shell ls',
      `git -C ${root} reset --hard; git -C ${tree} status`,
      `cd ${root} && git reset --hard; cd ${tree}`,
      `(cd ${tree}; git status); cd ${root}; git clean -fd`,
      `cd ${root}; (cd ${tree} && git status); git clean -fd`,
      `git -C "${other}" reset --hard`,
      `cd ${other} && git push origin HEAD`,
      `git --git-dir=${root}/.git --work-tree=${root} checkout .`,
      `bash -c "cd ${root} && git reset --hard"`,
      "git --no-pager push origin main",
      "git --no-pager -c x.y=z push origin main",
      "git status 2>&1 && git push origin main",
      "cat <<'EOF' | bash\ngh pr merge 5\nEOF",
      "echo don't; git push origin main",
      "gh pr merge --help",
      "gh issue delete 5 --yes",
      "GH_TOKEN=$t gh -R a/b issue delete 5",
      "gh label delete stale --yes",
      "gh run delete 123",
      "gh cache delete --all",
      "git config --global user.name t",
      "git config --unset core.hooksPath",
      "git config unset core.hooksPath",
      "git config edit",
      'git config core.hooksPath ""',
      "git config core.hooksPath >/dev/null x",
      "git config core.hooksPath \\\n  x",
      "git config core.hooksPath `\n  x",
      `cd ${root} && git merge origin/main`,
      `cd ${root} && git merge-file a b c`,
    ],
    allowed: [
      "git push -u origin HEAD",
      "git push -q origin fix/7-thing 2>&1 | tail -1",
      "git commit -m 'explain why git tag v1 and git config are blocked'",
      "git commit -F - <<'EOF'\nfix: x\n\nnever gh pr merge 5 by hand\nEOF",
      "git status && git diff origin/main",
      "git merge origin/main",
      "git tag --list",
      "git stash list",
      "git config --get user.name",
      `git -C ${root} log --oneline -1`,
      "gh pr view 5 --json reviews",
      "GH_TOKEN=$t gh pr create --base main --title 'a' --body-file x",
      "gh api repos/a/b/pulls/5",
      "gh issue comment 5 --body-file x",
      "gh workflow run instrumented.yml --ref main",
      "gh workflow run instrumented.yml --ref fix/7-thing",
      "gh secret list",
      "./gradlew.bat assembleDebug",
      "bash scripts/gates.sh",
      "bash scripts/device-test.sh run shots -- bash -c 'adb shell screencap'",
      "token=$(node scripts/orchestrator/app-token.mjs) || exit 1",
      "node scripts/orchestrator/land.mjs 5",
      "grep -rn adb scripts",
      "timeout 600 bash scripts/device-test.sh run x -- bash -c 'adb shell a; adb shell b'",
      `cd ${root} && git log -1 && cd ${tree} && git commit -m x`,
      `git -C ${tree} add -A && git -C ${tree} commit -qm 'use adb; carefully'`,
      `(cd ${tree} && git add -A); git status`,
      `bash -c "cd ${tree} && git add -A"`,
      "git --no-pager log --oneline",
      "node scripts/orchestrator/run.mjs stop",
      // What the /orchestrate skill tells agents to run.
      "DEVICE_WAIT=1800 bash scripts/device-test.sh run orch-7 -- bash -c 'adb shell screencap'",
      "git fetch --prune origin && git diff --stat origin/main -- scripts .claude",
      `git -C ${root} status --porcelain`,
      "token=$(node scripts/orchestrator/app-token.mjs) || exit 1\nGH_TOKEN=$token gh issue comment 7 --body-file x.md",
      "GH_TOKEN=$token gh issue edit 7 --add-label agent-working",
      "GH_TOKEN=$token gh issue edit 7 --add-label agent-working --remove-label agent-ready",
      "gh issue list --state open --label agent-ready",
      "gh pr checks 5 --watch",
      "gh run list --workflow ci-main.yml --branch main --limit 3",
      "node scripts/orchestrator/prune-backups.mjs",
      `cd ${root} && git merge-base --is-ancestor HEAD origin/main`,
      `git -C ${root} merge-tree --write-tree origin/main HEAD`,
      "git config user.name",
      "git config syncplayer.decisionsPage 2>/dev/null",
      "page=$(git config syncplayer.decisionsPage) || exit 1",
      'git config "branch.fix/7-thing.remote" # where it goes',
      "git config core.hooksPath; git status",
      "gh issue view 5 --comments",
      "gh label list",
      "gh cache list",
    ],
  };
  for (const [expected, commands] of Object.entries(cases)) {
    for (const command of commands) test(`${expected}: ${command.split("\n")[0]}`, () => assert.equal(blocked(command), expected));
  }

  const files = [
    ["blocked", `${root}/app/a.kt`],
    ["blocked", `${root}/.git/orchestrator/run.json`],
    ["blocked", `${root}/.claude/worktrees/someone-else/app/a.kt`],
    ["blocked", `${tree}/scripts/orchestrator/tiers.mjs`],
    ["blocked", `${tree}/Scripts/Orchestrator/Tiers.mjs`],
    ["blocked", `${tree}/.claude/settings.json`],
    ["blocked", `${tree}/app/../../../../app/a.kt`],
    ["blocked", "C:/Users/x/.claude/settings.json"],
    ["allowed", `${tree}/app/a.kt`],
    ["allowed", `${tree}/docs/new/plan.md`],
    ["allowed", "app/relative.kt"],
    ["allowed", `${temp}/scratch.txt`],
  ];
  for (const [expected, path] of files) {
    test(`edit ${expected}: ${path.replace(temp, "")}`, () => assert.equal(fileProblem(path, tree, root) ? "blocked" : "allowed", expected));
  }
  test("agents cannot write answers to a decision", () => {
    const call = (tool, input) => problem({ tool_name: `mcp__claude-artifacts__${tool}`, tool_input: input }, root);
    const data = { text: "Who answers when both change? See answers/1." };
    assert.ok(call("db_write", { ops: [{ op: "set", path: "decisions/1", data }, { op: "set", path: "answers/1", data }] }));
    assert.ok(call("db_write_files", { files: [{ op: "set", path: "answers/1" }] }));
    assert.ok(call("db_str_replace", { path: "answers/1", field: "text" }));
    assert.equal(call("db_write", { ops: [{ op: "set", path: "decisions/1", data }] }), null);
  });
  test("worker agents cannot end the run, and nobody inside it can force that", () => {
    const call = (command, more) => problem({ tool_name: "Bash", tool_input: { command }, cwd: tree, ...more }, root);
    assert.ok(call("node scripts/orchestrator/run.mjs stop", { agent_id: "a1" }));
    assert.ok(call("node scripts/orchestrator/run.mjs stop --force"));
    assert.equal(call("node scripts/orchestrator/run.mjs stop"), null);
  });

  test("as a hook, it only applies to the session that started the run", () => {
    const hook = (session, command) =>
      spawnSync("node", [join(here, "guard.mjs")], {
        cwd: root,
        env: { ...process.env, CLAUDE_PROJECT_DIR: root },
        input: JSON.stringify({ session_id: session, tool_name: "Bash", tool_input: { command }, cwd: tree }),
        encoding: "utf8",
      }).stdout;
    const runs = (action, session, ...more) =>
      spawnSync("node", [join(here, "run.mjs"), action, ...more], { cwd: root, env: { ...process.env, CLAUDE_CODE_SESSION_ID: session }, encoding: "utf8" }).status;
    assert.equal(hook("me", "gh pr merge 5"), "", "no run yet");
    assert.equal(runs("start", "me"), 0);
    assert.equal(runs("start", "you"), 1, "a second run is refused");
    assert.match(hook("me", "gh pr merge 5"), /"deny"/);
    assert.equal(hook("me", "git status"), "");
    assert.equal(hook("you", "gh pr merge 5"), "", "another session is left alone");
    assert.equal(runs("stop", "you"), 1, "another session cannot stop it");
    assert.match(hook("me", "gh pr merge 5"), /"deny"/);
    writeFileSync(`${root}/.git/orchestrator/run.json`, "broken");
    assert.match(hook("me", "gh pr merge 5"), /"deny"/, "a damaged run file does not switch the guard off");
    writeFileSync(`${root}/.git/orchestrator/run.json`, "null");
    assert.match(hook("me", "gh pr merge 5"), /"deny"/);
    assert.equal(runs("start", "me"), 1, "a damaged run file is not overwritten");
    assert.equal(runs("stop", "me"), 1);
    assert.equal(runs("stop", "me", "--force"), 0);
    assert.equal(runs("start", "me"), 0);
    assert.equal(runs("stop", "me"), 0, "its own run needs no force");
    assert.ok(!existsSync(`${root}/.git/orchestrator/run.json`), "stop clears a damaged run file");
    assert.equal(hook("me", "gh pr merge 5"), "");
  });
});

describe("worktree", () => {
  const root = project("trees");
  const tool = (...args) => {
    const { status, stdout, stderr } = spawnSync("node", [join(here, "worktree.mjs"), ...args], { cwd: root, encoding: "utf8" });
    return { ok: status === 0, text: (stdout + stderr).trim() };
  };
  test("creates, protects, then removes", () => {
    const before = git(root, "status", "--porcelain", "--branch");
    const made = tool("create", "12", "fix", "some-thing");
    assert.ok(made.ok, made.text);
    const folder = `${root}/.claude/worktrees/issue-12`;
    assert.equal(made.text, folder);
    assert.equal(git(folder, "branch", "--show-current"), "fix/12-some-thing");
    assert.ok(existsSync(`${folder}/local.properties`) && existsSync(`${folder}/app/google-services.json`));
    assert.equal(git(folder, "status", "--porcelain"), "");
    assert.ok(!tool("create", "12", "fix", "again").ok, "same issue twice");

    write(folder, "app/new.kt", "x\n");
    assert.match(tool("remove", "12").text, /uncommitted/);
    git(folder, "add", "-A");
    git(folder, "commit", "-qm", "work");
    assert.match(tool("remove", "12").text, /not merged/);
    assert.ok(existsSync(`${folder}/app/new.kt`));

    git(folder, "push", "-q", "origin", "HEAD", "HEAD:main");
    write(folder, `build/${"deep/".repeat(12)}x.txt`, "ignored build output\n");
    const gone = tool("remove", "12");
    assert.ok(gone.ok, gone.text);
    assert.ok(!existsSync(folder));
    assert.equal(git(root, "branch", "--list", "fix/12-some-thing"), "");
    assert.equal(git(root, "ls-remote", "origin", "fix/12-some-thing"), "");
    assert.equal(git(root, "status", "--porcelain", "--branch").split("\n")[0].split(" [")[0], before.split("\n")[0]);
  });
  test("copes with a branch GitHub already deleted, and keeps commits only GitHub has", () => {
    const folder = tool("create", "13", "fix", "gone").text;
    commit(folder, "app/gone.kt");
    git(folder, "push", "-q", "origin", "HEAD", "HEAD:main");
    const merged = git(folder, "rev-parse", "HEAD");
    commit(folder, "app/late.kt");
    git(folder, "push", "-q", "origin", "HEAD");
    git(folder, "reset", "-q", "--hard", merged);
    assert.match(tool("remove", "13").text, /commits on GitHub/);
    assert.ok(existsSync(folder));
    git(`${root}.git`, "branch", "-qD", "fix/13-gone");
    const gone = tool("remove", "13");
    assert.ok(gone.ok, gone.text);
    assert.equal(tool("list").text, "");
  });
  test("does not start deleting a folder it is run from, and says what to do about one in use", () => {
    const folder = tool("create", "15", "fix", "busy").text;
    commit(folder, ".claude/x/a.md"); // sorts before .git, which must go first all the same
    git(folder, "push", "-q", "origin", "HEAD", "HEAD:main");
    const inside = spawnSync("node", [join(here, "worktree.mjs"), "remove", "15"], { cwd: `${folder}/app`, encoding: "utf8" });
    assert.match(inside.stderr, /you are inside/);
    assert.ok(existsSync(`${folder}/app/a.kt`));
    if (process.platform === "win32") {
      const holder = spawn("node", ["-e", "console.log(1); setTimeout(() => {}, 60000)"], { cwd: `${folder}/.claude/x` });
      return new Promise((resolve) => holder.stdout.once("data", resolve))
        .then(() => {
          const busy = tool("remove", "15");
          assert.ok(!busy.ok);
          assert.match(busy.text, /is in use/);
          assert.doesNotMatch(busy.text, /node:fs/);
        })
        .finally(() => new Promise((resolve) => (holder.once("exit", resolve), holder.kill())))
        .then(() => {
          const gone = tool("remove", "15");
          assert.ok(gone.ok, gone.text);
          assert.ok(!existsSync(folder));
        });
    }
  });
  test("cleans up after an interrupted create", () => {
    const folder = tool("create", "14", "fix", "half").text;
    // As if it stopped during the checkout: files missing, git's lock still there.
    const record = `${root}/.git/orchestrator/worktrees/14`;
    writeFileSync(record, JSON.stringify({ branch: "fix/14-half", folder, ready: false }));
    rmSync(`${folder}/app/a.kt`);
    git(root, "worktree", "lock", folder);
    assert.ok(!tool("create", "14", "fix", "half").ok);
    const gone = tool("remove", "14");
    assert.ok(gone.ok, gone.text);
    // As if it stopped before git did anything.
    writeFileSync(record, JSON.stringify({ branch: "fix/14-half", folder, ready: false }));
    assert.ok(tool("remove", "14").ok);
    assert.ok(tool("create", "14", "fix", "half").ok);
  });
  test("refuses what it did not create", () => {
    git(root, "worktree", "add", "-q", "-b", "mine", `${root}/.claude/worktrees/issue-99`);
    assert.ok(!tool("remove", "99").ok);
    assert.ok(existsSync(`${root}/.claude/worktrees/issue-99`));
  });
  for (const args of [["x", "fix", "a"], ["1", "oops", "a"], ["1", "fix", "Bad Slug"], ["1", "fix", "../up"]]) {
    test(`rejects ${args.join(" ")}`, () => assert.ok(!tool("create", ...args).ok));
  }
});

describe("wait", () => {
  const started = "2026-12-24T08:00:00.000Z";
  const T = Date.parse(started);
  const before = "2026-12-24T07:59:59Z";
  const later = "2026-12-24T09:00:00Z";
  const me = { login: "jishimwe" };
  const bot = { login: "syncplayer-bot" };
  const pr = (more = {}) => ({ number: 5, title: "x", state: "OPEN", mergedAt: null, mergedBy: null, closedAt: null, reviews: [], comments: [], ...more });
  const issue = (label, comments = []) => ({ number: 7, title: "y", labels: [{ name: label }], comments });
  const review = (state, more = {}) => ({ id: "R1", author: me, state, submittedAt: later, ...more });
  const said = (author, createdAt = later) => ({ author, createdAt, url: "https://x/1" });
  const state = { started, seen: [], until: T + WAIT_AT_MOST };
  const texts = (prs, issues = []) => maintainerActions({ prs, issues }, started).map(({ text }) => text);

  const cases = [
    ["an approval", [pr({ reviews: [review("APPROVED")] })], /^approved PR 5/],
    ["requested changes", [pr({ reviews: [review("CHANGES_REQUESTED")] })], /^changes requested on PR 5/],
    ["the maintainer's merge", [pr({ state: "MERGED", mergedAt: later, mergedBy: me })], /^merged PR 5/],
    ["a closed PR", [pr({ state: "CLOSED", closedAt: later })], /^closed without merging PR 5/],
    ["a comment on a PR", [pr({ comments: [said(me)] })], /^comment on PR 5/],
  ];
  for (const [name, prs, expected] of cases) {
    test(`hears ${name}`, () => {
      assert.equal(texts(prs).length, 1);
      assert.match(texts(prs)[0], expected);
    });
  }
  for (const label of ["needs-decision", "needs-approval", "agent-blocked"]) {
    test(`hears a comment on a ${label} issue`, () => assert.equal(texts([], [issue(label, [said(me)])]).length, 1));
  }
  test("ignores the bot, others, unfinished reviews, other issues and anything before the run", () => {
    assert.deepEqual(
      texts(
        [
          pr({ comments: [said(bot), said({ login: "stranger" }), said(null), said(me, before)] }),
          pr({ reviews: [review("PENDING", { submittedAt: null }), review("APPROVED", { author: bot }), review("APPROVED", { submittedAt: before })] }),
          pr({ state: "MERGED", mergedAt: later, mergedBy: { login: "app/syncplayer-bot" }, reviews: [review("APPROVED")] }),
          pr({ state: "MERGED", mergedAt: before, mergedBy: me }),
        ],
        [issue("bug", [said(me)])],
      ),
      [],
    );
  });
  test("reports each thing once, but a second review again", () => {
    const facts = { prs: [pr({ reviews: [review("CHANGES_REQUESTED")] })], issues: [] };
    const first = outcome(facts, state, T, T);
    assert.equal(first.kind, "changed");
    const told = { ...state, seen: first.keys };
    assert.equal(outcome(facts, told, T, T), null);
    facts.prs[0].reviews.push(review("APPROVED", { id: "R2" }));
    assert.deepEqual(outcome(facts, told, T, T).lines, ["approved PR 5 (x)"]);
  });
  test("asks for a look at the page only while a decision is open", () => {
    const decision = { prs: [], issues: [issue("needs-decision")] };
    assert.equal(outcome(decision, state, T, T + PAGE_EVERY_AT_FIRST - 1), null);
    assert.equal(outcome(decision, state, T, T + PAGE_EVERY_AT_FIRST).kind, "page");
    assert.equal(outcome({ prs: [pr()], issues: [] }, state, T, T + PAGE_EVERY), null);
  });
  test("looks more often in the first hour after a question", () => {
    const asked = { prs: [], issues: [issue("needs-decision", [said(bot, before), said(bot, started)]), issue("needs-decision")] };
    assert.equal(outcome(asked, state, T, T + PAGE_EVERY_AT_FIRST - 1), null);
    assert.equal(outcome(asked, state, T, T + PAGE_EVERY_AT_FIRST).kind, "page");
    const late = T + AT_FIRST;
    assert.equal(outcome(asked, state, late, late + PAGE_EVERY - 1), null);
    assert.equal(outcome(asked, state, late, late + PAGE_EVERY).kind, "page");
  });
  // The waiter reads once a minute, then takes a moment: a look due after 4 minutes comes within 5.
  test("looks at the page within five minutes in the first hour after a question", () => {
    const asked = { prs: [], issues: [issue("needs-decision", [said(bot, started)])] };
    assert.equal(outcome(asked, state, T, T + 4 * 60_000)?.kind, "page");
  });
  // A run that built for hours after asking starts to wait long after its question.
  test("looks often in the first hour of waiting, however old the question is", () => {
    const asked = { prs: [], issues: [issue("needs-decision", [said(bot, started)])] };
    const late = T + 2 * AT_FIRST;
    const waitingSinceThen = { ...state, until: late + WAIT_AT_MOST };
    assert.equal(outcome(asked, waitingSinceThen, late, late + PAGE_EVERY_AT_FIRST)?.kind, "page");
  });
  test("finishes when nothing waits or the time is up, but not before saying what changed", () => {
    assert.equal(outcome({ prs: [], issues: [issue("agent-ready")] }, state, T, T).kind, "finish");
    assert.match(outcome({ prs: [pr()], issues: [issue("needs-decision")] }, state, T, state.until).lines[0], /PRs 5; decisions 7/);
    assert.equal(outcome({ prs: [pr({ reviews: [review("APPROVED")] })], issues: [] }, state, T, state.until).kind, "changed");
  });
  test("remembers what this run was told, and nothing from another run", () => {
    const file = `${temp}/wait.json`;
    const run1 = { session: "me", started };
    assert.deepEqual(loadState(file, run1, T), { ...run1, seen: [], until: T + WAIT_AT_MOST });
    writeFileSync(file, JSON.stringify({ ...run1, seen: ["a"], until: T + 5 }));
    assert.deepEqual(loadState(file, run1, T + 1), { ...run1, seen: ["a"], until: T + 5 });
    assert.deepEqual(loadState(file, { session: "me", started: later }, T).seen, []);
    writeFileSync(file, "broken");
    assert.deepEqual(loadState(file, run1, T).seen, []);
  });
  test("refuses to wait without a run of its own", () => {
    const root = project("wait");
    const wait = () => spawnSync("node", [join(here, "wait.mjs")], { cwd: root, env: { ...process.env, CLAUDE_CODE_SESSION_ID: "me" }, encoding: "utf8", timeout: 20_000 });
    assert.match(wait().stderr, /no run in progress/);
    write(root, ".git/orchestrator/run.json", JSON.stringify({ session: "you", started }));
    const other = wait();
    assert.equal(other.status, 1);
    assert.match(other.stderr, /no run in progress/);
  });
});

describe("skill", () => {
  const folder = join(here, "../../.claude/skills/orchestrate");
  const skill = readFileSync(join(folder, "SKILL.md"), "utf8").replace(/\r\n/g, "\n");
  // After a summary of the conversation, Claude Code promises to put back only the first 5,000 tokens of a
  // skill (https://code.claude.com/docs/en/skills). It does not say how it counts. In this project's sessions
  // its own count came to about 3.9 characters for a token, so this stays a little under 5,000 of those.
  const KEPT = 19_000;

  test("SKILL.md is short enough to come back whole after a summary", () => {
    const over = skill.length - KEPT;
    assert.ok(over <= 0, `SKILL.md has ${skill.length} characters, ${over} too many. Move a part that is needed at one moment only to a file beside it, and say in SKILL.md when to read it.`);
  });
  test("SKILL.md says to read it again after a summary, before step 1", () => {
    assert.match(skill.split("\n## ")[0], /After every summary of this conversation, read this file again in full/);
  });
  // A part that SKILL.md only mentions, without saying to read it, would never be read.
  test("SKILL.md says to read every part beside it, and each of those is there", () => {
    const toRead = new Set([...skill.matchAll(/read\s+`([\w-]+\.md)`\s+beside\s+this\s+file/gi)].map(([, name]) => name));
    const parts = readdirSync(folder).filter((name) => name.endsWith(".md") && name !== "SKILL.md");
    assert.deepEqual([...toRead].sort(), parts.sort());
  });
});

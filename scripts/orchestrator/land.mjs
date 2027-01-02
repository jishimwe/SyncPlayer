// The only way an agent merges a PR. Checks everything, then merges as syncplayer-bot.
//
//   node scripts/orchestrator/land.mjs <pr> --dry-run
//   node scripts/orchestrator/land.mjs <pr>
//
// Exit codes: 0 merged (or could be), 2 waiting for something, 1 refused.
import { join } from "node:path";
import { pathToFileURL } from "node:url";
import { activeRun, git, here, run } from "./lib.mjs";
import { ATTENDED, NEVER, floorOfDiff, tierName } from "./tiers.mjs";

const MAINTAINER = "jishimwe";
const BOT = "syncplayer-bot";
const GATE = "build-and-test / build-and-test";
// The same paths CI ignores (paths-ignore in ci.yml).
export const DOCS = /(\.md$|^docs\/|^\.design\/|^\.obsidian\/|^\.idea\/)/;
// Code with instrumented tests, the tests, and what can break either without touching them: libraries, build
// files and settings, the manifest and dependency wiring. CI only compiles the tests; instrumented.yml runs them on an emulator.
// It starts by itself on a PR with these paths: change them in both files, then run test.mjs.
export const ON_DEVICE =
  /^app\/src\/(androidTest\/|[^/]+\/res\/|main\/java\/com\/jpishimwe\/syncplayer\/(ui\/|model\/|di\/|data\/local\/|data\/LibraryReconciler\.kt$))|^gradle\/|^gradle\.properties$|\.gradle\.kts$|(^|\/)AndroidManifest\.xml$/;
// How GitHub names an App. No user account can contain "/" or "[", so nobody can pose as the bot.
const BOT_AS_AUTHOR = `app/${BOT}`; // gh pr view
const BOT_AS_COMMENTER = `${BOT}[bot]`; // REST API

/**
 * The commits whose content a verdict on `commit` still describes: `commit` itself, and any merge of
 * origin/main on top of it that git makes by itself. A hand-resolved merge does not count.
 */
export function coveredBy(cwd, head) {
  const covered = [head];
  for (let commit = head; ; ) {
    const [, first, second, ...more] = git(cwd, "rev-list", "--parents", "-n", "1", commit).split(" ");
    if (!second || more.length) return covered;
    try {
      git(cwd, "merge-base", "--is-ancestor", second, "origin/main");
      const clean = git(cwd, "merge-tree", "--write-tree", first, second).split("\n")[0];
      if (clean !== git(cwd, "rev-parse", `${commit}^{tree}`)) return covered;
    } catch {
      return covered; // not from main, or it had conflicts
    }
    covered.push(first);
    commit = first;
  }
}

/** GitHub keeps every run on a commit. A cancelled run that was started again must not count. */
function newestChecks(rollup) {
  const newest = new Map();
  // A queued check has no real start time yet, but it is the latest one.
  const started = (check) => (check.status && check.status !== "COMPLETED" ? Infinity : Date.parse(check.startedAt) || 0);
  for (const check of rollup) {
    const key = `${check.workflowName ?? ""}/${check.name ?? check.context}`;
    if (!newest.has(key) || started(check) >= started(newest.get(key))) newest.set(key, check);
  }
  return [...newest.values()];
}

/** The covered commits whose emulator result still holds: main brought in no ON_DEVICE file. */
export function testedAs(cwd, head, covered) {
  return covered.filter((commit) => !git(cwd, "diff", "--name-only", "--no-renames", commit, head).split("\n").some((path) => ON_DEVICE.test(path)));
}

/** runs: newest first. The last word on this version, or null. A cancelled run, or a draft's skipped one, says nothing. */
export function emulatorState(runs, commits) {
  const latest = runs.find((entry) => commits.includes(entry.headSha) && !["cancelled", "skipped"].includes(entry.conclusion));
  if (!latest) return null;
  if (latest.status !== "completed") return "running";
  return latest.conclusion === "success" ? "green" : "red";
}

/** Pure: facts in, reasons not to merge out. `wait` can clear by itself or by the maintainer. */
export function judge(facts) {
  const { pr, comments, floor, covered, behind, files, mainRun, emulator, unattended } = facts;
  const refuse = [];
  const wait = [];

  if (pr.state !== "OPEN") refuse.push(`it is ${pr.state.toLowerCase()}`);
  if (pr.isDraft) refuse.push("it is a draft");
  if (pr.baseRefName !== "main") refuse.push(`it targets ${pr.baseRefName}, not main`);
  if (pr.isCrossRepository) refuse.push("it comes from a fork");
  if (pr.author?.login !== BOT_AS_AUTHOR) refuse.push(`${pr.author?.login} opened it, not ${BOT}`);
  if (files.some((path) => path.startsWith(".github/workflows/"))) {
    refuse.push("it changes a workflow, which only the maintainer can merge");
  }

  const claimed = Number(pr.body.match(/^\**Tier:?\**:?\s*([123])\b/im)?.[1] ?? 0);
  if (!claimed) refuse.push('its description has no "Tier: 1", "Tier: 2" or "Tier: 3" line');
  const tier = Math.max(claimed, floor);
  if (tier >= NEVER) refuse.push("it touches files an agent may never change");
  if (tier === ATTENDED && unattended) refuse.push("it touches files that need the maintainer present");

  const verdict = pr.reviews
    .filter((review) => review.author?.login === MAINTAINER && review.state !== "COMMENTED" && review.state !== "PENDING")
    .at(-1);
  if (verdict?.state === "CHANGES_REQUESTED") refuse.push("the maintainer asked for changes");
  else if (tier >= 2) {
    if (verdict?.state !== "APPROVED") wait.push(`${tierName(tier)} needs the maintainer's approval`);
    else if (!covered.includes(verdict.commit?.oid)) wait.push("it changed after the maintainer approved it");
  }

  const reviewed = comments
    .filter((comment) => comment.login === BOT_AS_COMMENTER)
    .flatMap((comment) => [...comment.body.matchAll(/<!-- code-review: (pass|fail) ([0-9a-f]{40}) -->/g)])
    .at(-1);
  if (!reviewed || !covered.includes(reviewed[2])) wait.push("no code review of this version is recorded");
  else if (reviewed[1] !== "pass") refuse.push("the code review found problems");

  const checks = newestChecks(pr.statusCheckRollup).map((check) => ({
    name: check.name ?? check.context,
    result: check.__typename === "StatusContext" ? check.state : check.status === "COMPLETED" ? check.conclusion : "PENDING",
  }));
  for (const { name, result } of checks) {
    if (["PENDING", "EXPECTED"].includes(result)) wait.push(`${name} is still running`);
    else if (!["SUCCESS", "NEUTRAL", "SKIPPED"].includes(result)) refuse.push(`${name}: ${result.toLowerCase()}`);
  }
  const needsBuild = files.some((path) => !DOCS.test(path));
  const gate = checks.find(({ name }) => name === GATE)?.result;
  if (needsBuild && (!gate || gate === "SKIPPED" || gate === "NEUTRAL")) wait.push("CI has not built this version");

  if (files.some((path) => ON_DEVICE.test(path))) {
    if (emulator === "red") refuse.push("the emulator tests failed");
    else if (emulator === "running") wait.push("the emulator tests are still running");
    else if (emulator !== "green") wait.push("the emulator tests have not run on this version; they start with the PR, or start instrumented.yml on the branch");
  }

  if (pr.mergeable === "CONFLICTING") refuse.push("it conflicts with main");
  else if (pr.mergeable !== "MERGEABLE") wait.push("GitHub is still working out whether it can merge");
  // CI tested the branch without what main gained since. That only matters if both sides are code.
  if (needsBuild && behind.some((path) => !DOCS.test(path))) wait.push("main has newer code; merge origin/main into the branch first");

  if (mainRun === "red") refuse.push("CI Main is red; fix main first");
  else if (mainRun !== "green") wait.push("CI Main is still running on the last merge");

  return { tier, refuse, wait };
}

/** runs: newest first. A cancelled run was replaced by a newer push, so it says nothing. */
export function mainState(runs) {
  const latest = runs.find((entry) => entry.conclusion !== "cancelled");
  if (!latest || latest.status !== "completed") return "running";
  return latest.conclusion === "success" ? "green" : "red";
}

function main() {
  const cwd = process.cwd();
  const number = process.argv[2];
  const dryRun = process.argv.includes("--dry-run");
  if (!/^\d+$/.test(number ?? "")) throw new Error("which PR? land.mjs <number> [--dry-run]");

  const token = run("node", [join(here, "app-token.mjs")]);
  if (!token) throw new Error("no bot token");
  const gh = (...args) => run("gh", args, { cwd, env: { ...process.env, GH_TOKEN: token } });
  const fields =
    "state,isDraft,baseRefName,headRefName,headRefOid,isCrossRepository,author,body,reviews,statusCheckRollup,mergeable";
  const pr = JSON.parse(gh("pr", "view", number, "--json", fields));
  git(cwd, "fetch", "--quiet", "origin", "main", `refs/pull/${number}/head`);
  const comments = gh("api", "--paginate", `repos/{owner}/{repo}/issues/${number}/comments`, "--jq", ".[] | {login: .user.login, body} | tojson")
    .split("\n")
    .filter(Boolean)
    .map((line) => JSON.parse(line));
  const head = pr.headRefOid;
  const { tier: floor, reasons } = floorOfDiff(cwd, "origin/main", head);
  const from = git(cwd, "merge-base", "origin/main", head);
  const covered = coveredBy(cwd, head);
  const emulatorRuns = gh("run", "list", "--workflow", "instrumented.yml", "--branch", pr.headRefName, "--limit", "20", "--json", "status,conclusion,headSha");
  const verdict = judge({
    pr,
    comments,
    floor,
    files: reasons.map(({ path }) => path),
    covered,
    emulator: emulatorState(JSON.parse(emulatorRuns), testedAs(cwd, head, covered)),
    behind: git(cwd, "diff", "--name-only", "--no-renames", from, "origin/main").split("\n").filter(Boolean),
    mainRun: mainState(
      JSON.parse(gh("run", "list", "--workflow", "ci-main.yml", "--branch", "main", "--limit", "10", "--json", "status,conclusion")),
    ),
    unattended: activeRun(cwd) !== null,
  });

  console.log(`PR ${number}, ${tierName(verdict.tier)}, at ${head.slice(0, 7)}`);
  for (const reason of verdict.refuse) console.log(`  refused: ${reason}`);
  for (const reason of verdict.wait) console.log(`  waiting: ${reason}`);
  if (verdict.refuse.length) return 1;
  if (verdict.wait.length) return 2;
  if (dryRun) {
    console.log("  ready to merge (dry run)");
    return 0;
  }
  gh("pr", "merge", number, "--merge", "--match-head-commit", head);
  const merged = JSON.parse(gh("pr", "view", number, "--json", "state,mergeCommit"));
  if (merged.state !== "MERGED") throw new Error(`GitHub says it is ${merged.state}`);
  console.log(`  merged as ${merged.mergeCommit.oid.slice(0, 7)}`);
  return 0;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  try {
    process.exitCode = main();
  } catch (error) {
    console.error(`land: ${error.stderr?.trim() || error.message}`);
    process.exitCode = 1;
  }
}

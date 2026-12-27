// Waits, without using Claude, until the maintainer has done something a run can act on.
//
//   node scripts/orchestrator/wait.mjs          # start it in the background; its end wakes the session
//
// It reads GitHub every minute and never writes to it. It ends with one of these as its first word:
//   changed:   the maintainer acted on a PR or a waiting issue. Each thing is reported once per run.
//   page:      a decision is open and it is time to look at its page, which only Claude can read.
//   finish:    nothing is waiting any more, or 12 hours have passed since the run's first wait.
// Exit code 1 means it cannot wait: this session has no run, or GitHub stayed out of reach.
import { readFileSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { setTimeout as sleep } from "node:timers/promises";
import { pathToFileURL } from "node:url";
import { activeRun, here, run, stateDir } from "./lib.mjs";
import { sign } from "./record.mjs";

const MAINTAINER = "jishimwe";
const BOT_AS_AUTHOR = "app/syncplayer-bot"; // gh pr list
const MINUTE = 60_000;
// Each look costs a little Claude usage, so look often only while an answer is likely.
export const PAGE_EVERY = 30 * MINUTE;
export const PAGE_EVERY_AT_FIRST = 4 * MINUTE; // under 5: a read once a minute adds up to one more
// Counted from the run's first wait, or from the newest comment on a waiting issue (asking posts one) if later.
export const AT_FIRST = 60 * MINUTE;
export const WAIT_AT_MOST = 12 * 60 * MINUTE;
const GIVE_UP_AFTER = 30; // failed tries in a row. Not clock time: a PC that wakes from sleep needs a moment
const NEW_TOKEN_EVERY = 30 * MINUTE; // it lasts an hour

const has = (issue, label) => issue.labels.some(({ name }) => name === label);
const REVIEW = { APPROVED: "approved", CHANGES_REQUESTED: "changes requested on", DISMISSED: "review dismissed on", COMMENTED: "review comment on" };

/** Everything the maintainer did since `started`, as { key, text }. */
export function maintainerActions({ prs, issues }, started) {
  const actions = [];
  const add = (key, at, text) => Date.parse(at) >= Date.parse(started) && actions.push({ key, text });
  const comments = (list, on) => {
    for (const { author, createdAt, url } of list) if (author?.login === MAINTAINER) add(url, createdAt, `comment on ${on}: ${url}`);
  };
  for (const pr of prs) {
    const name = `PR ${pr.number} (${pr.title})`;
    const landedByRun = pr.state === "MERGED" && pr.mergedBy?.login === BOT_AS_AUTHOR;
    if (pr.state === "MERGED" && !landedByRun) add(`merged ${pr.number}`, pr.mergedAt, `merged ${name}`);
    // GitHub does not say here who closed it, so the agent may be told of its own closing.
    if (pr.state === "CLOSED") add(`closed ${pr.number} ${pr.closedAt}`, pr.closedAt, `closed without merging ${name}`);
    for (const { id, author, state, submittedAt } of pr.reviews) {
      if (author?.login === MAINTAINER && state !== "PENDING" && !landedByRun) add(`${id} ${state}`, submittedAt, `${REVIEW[state] ?? state} ${name}`);
    }
    comments(pr.comments, name);
  }
  for (const issue of issues) {
    if (["needs-decision", "needs-approval", "agent-blocked"].some((label) => has(issue, label))) {
      comments(issue.comments, `issue ${issue.number} (${issue.title})`);
    }
  }
  return actions;
}

/** Pure: what to end with now, or null to keep waiting. */
export function outcome(facts, { started, seen, until }, startedWaiting, now) {
  const fresh = maintainerActions(facts, started).filter(({ key }) => !seen.includes(key));
  if (fresh.length) return { kind: "changed", lines: fresh.map(({ text }) => text), keys: fresh.map(({ key }) => key) };

  const asked = facts.issues.filter((issue) => has(issue, "needs-decision"));
  const decisions = asked.map(({ number }) => number);
  const askedAt = Math.max(0, ...asked.flatMap(({ comments }) => comments.map(({ createdAt }) => Date.parse(createdAt))));
  const firstFrom = Math.max(askedAt, until - WAIT_AT_MOST);
  const pageEvery = startedWaiting - firstFrom < AT_FIRST ? PAGE_EVERY_AT_FIRST : PAGE_EVERY;
  const open = facts.prs.filter(({ state }) => state === "OPEN").map(({ number }) => number);
  if (!decisions.length && !open.length) return { kind: "finish", lines: ["nothing is waiting for the maintainer"], keys: [] };
  if (now >= until) {
    const left = [open.length && `PRs ${open.join(", ")}`, decisions.length && `decisions ${decisions.join(", ")}`].filter(Boolean);
    return { kind: "finish", lines: [`12 hours have passed. Still waiting: ${left.join("; ")}`], keys: [] };
  }
  if (decisions.length && now - startedWaiting >= pageEvery) {
    return { kind: "page", lines: [`look for answers to: ${decisions.join(", ")}`], keys: [] };
  }
  return null;
}

/** What this run was told already, and when its waiting ends. Another run's file does not count. */
export function loadState(file, active, now) {
  try {
    const state = JSON.parse(readFileSync(file, "utf8"));
    if (state.session === active.session && state.started === active.started && Array.isArray(state.seen) && state.until > 0) return state;
  } catch {
    // none yet, or damaged: hearing something twice is harmless
  }
  return { session: active.session, started: active.started, seen: [], until: now + WAIT_AT_MOST };
}

function readGitHub(token) {
  const gh = (...args) => JSON.parse(run("gh", args, { env: { ...process.env, GH_TOKEN: token }, timeout: MINUTE }));
  return {
    prs: gh("pr", "list", "--state", "all", "--author", BOT_AS_AUTHOR, "--limit", "50", "--json", "number,title,state,mergedAt,mergedBy,closedAt,reviews,comments"),
    issues: gh("issue", "list", "--state", "open", "--limit", "200", "--json", "number,title,labels,comments"),
  };
}

async function main() {
  const mine = () => {
    const active = activeRun();
    return active && !active.damaged && active.session === process.env.CLAUDE_CODE_SESSION_ID ? active : null;
  };
  const active = mine();
  if (!active) throw new Error("this session has no run in progress, so there is nothing to wait for");

  const file = join(stateDir(), "wait.json");
  const startedWaiting = Date.now();
  const state = loadState(file, active, startedWaiting);
  const save = () => writeFileSync(file, JSON.stringify(state));
  save();

  let token;
  let tokenAt = 0;
  let failures = 0;
  for (;;) {
    if (mine()?.started !== active.started) throw new Error("the run was ended while this was waiting");
    try {
      sign("look", { since: startedWaiting, at: Date.now() }); // even if GitHub cannot be read: this is alive
    } catch {
      // the next look is a minute away
    }
    let result = null;
    try {
      if (Date.now() - tokenAt >= NEW_TOKEN_EVERY) {
        token = run("node", [join(here, "app-token.mjs")], { timeout: MINUTE });
        if (!token) throw new Error("no bot token");
        tokenAt = Date.now();
      }
      const facts = readGitHub(token);
      failures = 0;
      result = outcome(facts, state, startedWaiting, Date.now());
    } catch (error) {
      tokenAt = 0;
      const reason = (error.stderr?.trim() || error.message).split("\n")[0];
      if (++failures >= GIVE_UP_AFTER) throw new Error(`GitHub could not be read ${failures} times in a row: ${reason}`);
    }
    if (result) {
      state.seen.push(...result.keys);
      save();
      console.log(`${result.kind}: ${result.lines.join(`\n${result.kind}: `)}`);
      return;
    }
    await sleep(MINUTE);
  }
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  main().catch((error) => {
    console.error(`wait: ${error.message}`);
    process.exitCode = 1;
  });
}

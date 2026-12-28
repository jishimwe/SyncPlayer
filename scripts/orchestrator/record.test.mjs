// Tests for what a run leaves behind. Uses throwaway repositories; needs no network.
//
//   node --test scripts/orchestrator/record.test.mjs
import assert from "node:assert/strict";
import { execFileSync, spawn, spawnSync } from "node:child_process";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, realpathSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { after, describe, test } from "node:test";
import { git, here } from "./lib.mjs";
import { COMMAND_SILENT, LOOK_SILENT, differences, liveness, timeSheet } from "./record.mjs";

const temp = realpathSync.native(mkdtempSync(join(tmpdir(), "record-"))).replace(/\\/g, "/");
after(() => rmSync(temp, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 }));

const write = (root, path, text) => {
  mkdirSync(dirname(join(root, path)), { recursive: true });
  writeFileSync(join(root, path), text);
};
function project(name) {
  const root = `${temp}/${name}`;
  execFileSync("git", ["init", "-q", "-b", "main", root]);
  for (const [key, value] of [["user.name", "t"], ["user.email", "t@example.com"], ["commit.gpgsign", "false"], ["core.autocrlf", "false"]]) {
    git(root, "config", key, value);
  }
  write(root, "kept.txt", "one\n");
  git(root, "add", "-A");
  git(root, "commit", "-qm", "first");
  return root;
}
const runIn = (root, session, ...args) => {
  const { status, stdout } = spawnSync("node", [join(here, "run.mjs"), ...args], {
    cwd: root,
    env: { ...process.env, CLAUDE_CODE_SESSION_ID: session },
    encoding: "utf8",
  });
  return { status, text: stdout.trim() };
};
const stateFile = (root, name) => `${root}/.git/orchestrator/${name}`;

describe("liveness", () => {
  const started = "2026-12-24T08:00:00.000Z";
  const T = Date.parse(started);
  const minute = 60_000;
  const at = (minutes) => T + minutes * minute;
  const state = (command, look, now) => liveness(started, command && { at: command }, look && { since: look[0], at: look[1] }, now);

  test("a run that just started is working", () => assert.equal(state(null, null, at(1)).state, "working"));
  test("a recent command is work", () => assert.deepEqual(state(at(10), null, at(11)), { state: "working", since: T, last: at(10) }));
  test("a long quiet job is still work", () => assert.equal(state(at(10), null, at(10) + COMMAND_SILENT - 1).state, "working"));
  test("no command for too long is silence, since the last one", () => {
    assert.deepEqual(state(at(10), null, at(10) + COMMAND_SILENT), { state: "silent", since: at(10), last: at(10) });
  });
  test("a wait that looks is waiting, since it began", () => {
    assert.deepEqual(state(at(10), [at(11), at(200)], at(200)), { state: "waiting", since: at(11), last: at(200) });
  });
  test("a wait that stopped looking is silence, however recent the command before it", () => {
    assert.deepEqual(state(at(10), [at(11), at(20)], at(20) + LOOK_SILENT), { state: "silent", since: at(20), last: at(20) });
  });
  test("a command beside a wait is work", () => assert.equal(state(at(30), [at(11), at(31)], at(31)).state, "working"));
  test("and the wait is waiting again once the commands stop", () => assert.equal(state(at(30), [at(11), at(40)], at(40)).state, "waiting"));
  test("a command after a wait ended is work, since the wait stopped looking", () => {
    assert.deepEqual(state(at(30), [at(11), at(29)], at(40)), { state: "working", since: at(29), last: at(30) });
  });
  test("signs of an earlier run do not count", () => {
    assert.deepEqual(state(at(-5), [at(-9), at(-1)], at(60)), { state: "silent", since: T, last: T });
  });
});

describe("time sheet", () => {
  const at = (minute) => Date.parse("2026-12-24T08:00:00Z") + minute * 60_000;
  const note = (issue, event, minute, run = "now") => ({ run, issue, event, at: at(minute) });
  const rows = (notes) => timeSheet(notes.map((each) => ({ ...each, run: each.run === "now" ? NOW : each.run })), NOW).split("\n").slice(4);
  const NOW = "2026-12-24T07:00:00.000Z";

  test("shows each time, the failed reviews and the end", () => {
    const notes = [note(5, "asked", -10), note(5, "taken", 0), note(5, "review-failed", 5), note(5, "review-failed", 9), note(5, "ready", 20), note(5, "approved", 30), note(5, "merged", 31)];
    assert.deepEqual(rows(notes), ["| #5 | 12-24 07:50 | 12-24 08:00 | 12-24 08:20 | 12-24 08:30 | 12-24 08:31 | 2 | merged |"]);
  });
  test("says on hold, blocked or open", () => {
    const notes = [note(1, "taken", 0), note(1, "on-hold", 1), note(2, "taken", 2), note(2, "blocked", 3), note(3, "taken", 4)];
    assert.deepEqual(rows(notes).map((row) => row.split("|").at(-2).trim()), ["on hold", "blocked", "open"]);
  });
  test("a ticket taken again is open, and keeps its first time", () => {
    const [row] = rows([note(1, "taken", 0), note(1, "blocked", 1), note(1, "taken", 50)]);
    assert.match(row, /^\| #1 \| - \| 12-24 08:00 .*\| open \|$/);
  });
  test("shows every question, also one asked after the work began", () => {
    const [row] = rows([note(1, "asked", 0), note(1, "taken", 20), note(1, "asked", 60)]);
    assert.match(row, /^\| #1 \| 12-24 08:00, 12-24 09:00 \| 12-24 08:20 \|/);
  });
  test("a ticket asked about again is no longer on hold", () => {
    const [row] = rows([note(1, "taken", 0), note(1, "on-hold", 1), note(1, "asked", 50)]);
    assert.match(row, /\| open \|$/);
  });
  test("keeps what an earlier run noted, and leaves out tickets this one did not touch", () => {
    const notes = [note(1, "taken", 0, "before"), note(2, "taken", 1, "before"), note(1, "merged", 90)];
    assert.deepEqual(rows(notes), ["| #1 | - | 12-24 08:00 | - | - | 12-24 09:30 | 0 | merged |"]);
  });
  test("says so when there is nothing", () => assert.match(timeSheet([], "now"), /nothing was noted/));
  test("names its run, so that an old sheet is not taken for this one", () => {
    const run = "2026-12-24T08:00:00.000Z";
    assert.match(timeSheet([note(1, "asked", 0, run)], run), /run started 2026-12-24 08:00 \(UTC\)[^]*\| #1 \| 12-24 08:00 \| - \|.*\| open \|/);
  });
});

describe("main folder", () => {
  test("names each thing that differs", () => {
    const before = { head: "main at a", files: { same: "?? 1", edited: " M 1", undone: " M 1", removed: "?? 1" } };
    const after = { head: "main at b", files: { same: "?? 1", edited: " M 2", added: "?? 1", touched: " M 1" } };
    assert.deepEqual(differences(before, after), [
      "HEAD moved: main at a, now main at b",
      "new file: added",
      "changed again: edited",
      "removed or committed: removed",
      "now changed: touched",
      "no longer changed: undone",
    ]);
    assert.deepEqual(differences(before, before), []);
  });

  test("is stored at the start and compared by stop, and left out of the report", () => {
    const root = project("main");
    write(root, "kept.txt", "already changed\n");
    write(root, "notes with space/à côté.txt", "already there\n");
    assert.equal(runIn(root, "me", "start").status, 0);
    // The same status line as before: only the hash tells.
    write(root, "kept.txt", "changed once more\n");
    write(root, ".design/logo/new.html", "x\n");
    assert.doesNotMatch(runIn(root, "me", "report").text, /kept|new\.html|Main folder/, "the report is public");
    const { text } = runIn(root, "me", "stop");
    assert.match(text, /changed again: kept\.txt/);
    assert.match(text, /new file: \.design\/logo\/new\.html/);
    assert.doesNotMatch(text, /à côté/);
  });

  test("stop says so when nothing differs", () => {
    const root = project("unchanged");
    write(root, "kept.txt", "already changed\n");
    runIn(root, "me", "start");
    assert.match(runIn(root, "me", "stop").text, /as it was at the start/);
  });

  test("a run with no record of it can still be stopped", () => {
    const root = project("damaged");
    write(root, ".git/orchestrator/run.json", "broken");
    for (const command of ["status", "start", "stop"]) {
      assert.match(runIn(root, "me", command).text, /^run: .*(unknown state|damaged)/, command);
    }
    const { status, text } = runIn(root, "me", "stop", "--force");
    assert.equal(status, 0);
    assert.match(text, /not compared/);
    assert.ok(!existsSync(stateFile(root, "run.json")));
  });
});

describe("run", () => {
  test("notes events only for its own run, and prints them", () => {
    const root = project("notes");
    assert.equal(runIn(root, "me", "note", "5", "taken").status, 1, "no run");
    runIn(root, "me", "start");
    assert.equal(runIn(root, "you", "note", "5", "taken").status, 1, "another session's run");
    for (const bad of [["x", "taken"], ["5", "done"], ["5", "taken", "yesterday"]]) assert.equal(runIn(root, "me", "note", ...bad).status, 1, bad.join(" "));
    assert.equal(runIn(root, "me", "note", "5", "taken").status, 0);
    assert.equal(runIn(root, "me", "note", "5", "merged", "2030-01-02T03:04:05Z").status, 0);
    assert.match(runIn(root, "me", "report").text, /\| #5 \| .* \| 01-02 03:04 \| 0 \| merged \|$/);
    runIn(root, "me", "stop");
    assert.match(runIn(root, "me", "report").text, /#5/, "still printed after the stop");
  });

  test("status says working, waiting or silent", () => {
    const root = project("status");
    assert.match(runIn(root, "me", "status").text, /not running/);
    runIn(root, "me", "start");
    assert.match(runIn(root, "you", "status").text, /^run: working since .* session me$/);
    const started = Date.now() - 3 * 60 * 60_000;
    write(root, ".git/orchestrator/run.json", JSON.stringify({ session: "me", started: new Date(started).toISOString() }));
    assert.match(runIn(root, "you", "status").text, /^run: silent since /);
    assert.match(runIn(root, "you", "start").text, /silent since .* Only the maintainer/);
    write(root, ".git/orchestrator/last-look.json", JSON.stringify({ since: Date.now() - 60_000, at: Date.now() }));
    assert.match(runIn(root, "you", "status").text, /^run: waiting since /);
  });

  test("the guard leaves a sign for the run's own session only", () => {
    const root = project("signs");
    const hook = (session) =>
      spawnSync("node", [join(here, "guard.mjs")], {
        cwd: root,
        env: { ...process.env, CLAUDE_PROJECT_DIR: root },
        input: JSON.stringify({ session_id: session, tool_name: "Bash", tool_input: { command: "git status" }, cwd: root }),
        encoding: "utf8",
      }).stdout;
    const file = stateFile(root, "last-command.json");
    runIn(root, "me", "start");
    assert.equal(hook("you"), "");
    assert.ok(!existsSync(file), "another session is not a sign of life");
    const before = Date.now();
    assert.equal(hook("me"), "");
    assert.ok(JSON.parse(readFileSync(file, "utf8")).at >= before);
    // A sign that cannot be written refuses nothing.
    rmSync(file);
    mkdirSync(file);
    assert.equal(hook("me"), "");
  });

  test("a wait leaves a sign even when GitHub is out of reach", async () => {
    const root = project("looks");
    runIn(root, "me", "start");
    const file = stateFile(root, "last-look.json");
    const waiter = spawn("node", [join(here, "wait.mjs")], {
      cwd: root,
      // No bot key there, so it fails before it reaches the network.
      env: { ...process.env, CLAUDE_CODE_SESSION_ID: "me", SYNCPLAYER_BOT_DIR: `${temp}/no-key` },
      stdio: "ignore",
    });
    try {
      for (let tries = 0; !existsSync(file) && tries < 200; tries++) await new Promise((resolve) => setTimeout(resolve, 100));
      assert.ok(existsSync(file));
      assert.match(runIn(root, "you", "status").text, /^run: waiting since /);
    } finally {
      await new Promise((resolve) => (waiter.once("exit", resolve), waiter.kill()));
    }
  });
});

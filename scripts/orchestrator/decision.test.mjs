// Tests for decisions and backup pruning:  node --test scripts/orchestrator/decision.test.mjs
import assert from "node:assert/strict";
import { execFileSync, spawnSync } from "node:child_process";
import { mkdirSync, mkdtempSync, readFileSync, readdirSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { after, test } from "node:test";
import { answerComment, decisionProblems } from "./decision.mjs";
import { here } from "./lib.mjs";

const temp = mkdtempSync(join(tmpdir(), "decision-"));
after(() => rmSync(temp, { recursive: true, force: true }));

const option = (id, recommended) => ({ id, name: `Option ${id}`, recommended, plain: "p", gain: "g", lose: "l", undo: "u", technical: "t" });
const decision = (change = {}) => ({
  issue: 7, rev: 2, status: "open", askedAt: "2026-12-23", title: "Which?", inShort: "Short.",
  questions: [{ id: "q1", title: "First?", eli5: "e", options: [option("a", true), option("b")] }],
  technical: [{ heading: "h", text: "t" }],
  ...change,
});
const answer = (change = {}) => ({
  issue: 7, rev: 2, verdict: "approved", comment: "", answeredAt: "2026-12-23T10:00:00Z", choices: [{ questionId: "q1", optionId: "b" }], ...change,
});

test("a complete decision has no problems", () => assert.deepEqual(decisionProblems(decision()), []));
const question = (change) => ({ questions: [{ ...decision().questions[0], ...change }] });
for (const [name, change, expected] of [
  ["no plain explanation", question({ eli5: " " }), /no eli5/],
  ["no recommendation", question({ options: [option("a"), option("b")] }), /recommend exactly one/],
  ["two recommendations", question({ options: [option("a", true), option("b", true)] }), /recommend exactly one/],
  ["one option", question({ options: [option("a", true)] }), /at least two/],
  ["same option id twice", question({ options: [option("a", true), option("a")] }), /share an id/],
  ["option without a downside", question({ options: [option("a", true), { ...option("b"), lose: "" }] }), /no lose/],
  ["no technical part", { technical: [] }, /no technical explanation/],
  ["long summary", { inShort: "word ".repeat(91) }, /over 90 words/],
  ["no version", { rev: 0 }, /rev/],
  ["no questions", { questions: undefined }, /no questions/],
]) test(`refuses: ${name}`, () => assert.match(decisionProblems(decision(change)).join("\n"), expected));

test("the comment names the choice and quotes every line of the answer", () => {
  const { text } = answerComment(decision(), answer({ comment: "yes, but\nkeep `X`" }));
  assert.match(text, /\*\*Option b\*\*/);
  assert.match(text, /^> yes, but\n> keep `X`$/m);
});
test("an answer to an older version is not used", () => assert.equal(answerComment(decision(), answer({ rev: 1 })).stale, true));
for (const [name, change] of [
  ["another issue", { issue: 8 }],
  ["an unknown option", { choices: [{ questionId: "q1", optionId: "z" }] }],
  ["a missing choice", { choices: [] }],
  ["no verdict", { verdict: undefined }],
  ["turned down without a reason", { verdict: "rejected" }],
]) test(`refuses an answer with ${name}`, () => assert.ok(answerComment(decision(), answer(change)).error));

test("the page and this checker agree on the answer's shape", () => {
  const page = readFileSync(join(here, "../../.claude/skills/orchestrate/decision-page.html"), "utf8");
  for (const field of ["issue:d.issue", "rev:d.rev", "verdict", "answeredAt:", "questionId:q.id", "optionId:w.choices"]) assert.ok(page.includes(field), field);
});

test("pruning deletes only its own old backups, and none while a restore is owed", () => {
  const repo = join(temp, "repo");
  const backups = join(temp, "backups");
  execFileSync("git", ["init", "-q", repo]);
  const own = [1, 2, 3, 4, 5].map((day) => `2026-12-0${day}-101010-orch-${day}-77`);
  const theirs = ["2020-01-01-101010-mine-5", "2026-09-26-pre-minibar", "signing-material-2026-12-16", "orch-notes"];
  for (const name of [...own, ...theirs]) mkdirSync(join(backups, name), { recursive: true });
  const prune = (...args) => spawnSync("node", [join(here, "prune-backups.mjs"), ...args], { cwd: repo, env: { ...process.env, DEVICE_BACKUPS: backups }, encoding: "utf8" });
  const pending = join(repo, ".git/orchestrator/device.pending");
  mkdirSync(join(repo, ".git/orchestrator"));
  writeFileSync(pending, join(backups, own[0]));
  assert.equal(prune().status, 1);
  rmSync(pending);
  prune("--dry-run");
  assert.equal(readdirSync(backups).length, 9);
  assert.equal(prune().status, 0);
  assert.deepEqual(readdirSync(backups).sort(), [...own.slice(2), ...theirs].sort());
});

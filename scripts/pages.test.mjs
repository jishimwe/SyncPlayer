// Tests for the page builder. Uses throwaway repositories; needs no network.
//
//   node --test scripts/pages.test.mjs
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { after, describe, test } from "node:test";
import { build } from "./pages.mjs";

const temp = mkdtempSync(join(tmpdir(), "pages-"));
after(() => rmSync(temp, { recursive: true, force: true, maxRetries: 5, retryDelay: 200 }));

const write = (root, files) => {
  for (const [path, text] of Object.entries(files)) {
    mkdirSync(dirname(join(root, path)), { recursive: true });
    writeFileSync(join(root, path), text);
  }
};
const git = (root, args, date) =>
  execFileSync("git", ["-C", root, "-c", "user.name=t", "-c", "user.email=t@example.com", "-c", "commit.gpgsign=false", ...args], {
    env: { ...process.env, ...(date && { GIT_AUTHOR_DATE: date, GIT_COMMITTER_DATE: date }) },
  });
const commit = (root, files, hour) => {
  write(root, files);
  git(root, ["add", "-A"]);
  git(root, ["commit", "-qm", "entry"], `2026-12-24T${hour}:00:00Z`);
};

/** A repository holding `files`, not committed, given as path: text. */
function project(files) {
  const root = mkdtempSync(join(temp, "p-"));
  execFileSync("git", ["init", "-q", "-b", "main", root]);
  mkdirSync(join(root, "docs/log"), { recursive: true });
  write(root, files);
  return root;
}
const read = (root, path) => readFileSync(join(root, path), "utf8");
const inOrder = (text, ...parts) => {
  const found = parts.map((part) => text.indexOf(part));
  assert.ok(!found.includes(-1), `missing from:\n${text}`);
  assert.deepEqual(found, [...found].sort((a, b) => a - b), `wrong order in:\n${text}`);
};
const december = "docs/built/2026-12.md";

describe("the log", () => {
  test("is newest first by day", () => {
    const root = project({ "docs/log/2026-12/09-300-c.md": "ninth\n", "docs/log/2026-12/24-99-a.md": "day 24\n" });
    assert.deepEqual(build(root), [december, "docs/built/open-gates.md"]);
    assert.match(read(root, december), /# Log — December 2026/);
    inOrder(read(root, december), "day 24", "ninth");
  });

  test("within a day, is newest first by commit, whatever the ticket, and uncommitted on top", () => {
    const root = project({});
    commit(root, { "docs/log/2026-12/24-900-early.md": "early entry\n" }, "08");
    commit(root, { "docs/log/2026-12/24-100-late.md": "late entry\n" }, "09");
    // A later change to a file does not move it.
    commit(root, { "docs/log/2026-12/24-900-early.md": "early entry, corrected\n" }, "10");
    write(root, { "docs/log/2026-12/24-1-new.md": "not committed\n" });
    build(root);
    inOrder(read(root, december), "not committed", "late entry", "early entry");
  });

  test("keeps a fixed order below every entry added since, and leaves its note out", () => {
    const root = project({});
    commit(root, {
      "docs/log/2026-12/24-a.md": "moved, older\n\n<!-- order: 1 -->\n",
      "docs/log/2026-12/24-b.md": "moved, newer\r\n\r\n<!-- order: 2 -->\r\n",
    }, "12");
    commit(root, { "docs/log/2026-12/24-c.md": "added since\n" }, "08");
    build(root);
    const log = read(root, december);
    inOrder(log, "added since", "moved, newer", "moved, older");
    assert.doesNotMatch(log, /order:/);
  });

  test("reads files checked out with Windows line ends", () => {
    const root = project({ "docs/log/2026-12/24-a.md": "one\r\ntwo\r\n" });
    build(root);
    assert.ok(read(root, december).endsWith("\n\none\ntwo\n"));
  });

  test("leaves the single-file months as they are", () => {
    const root = project({ "docs/log/2026-11.md": "by hand\n" });
    build(root);
    assert.equal(read(root, "docs/log/2026-11.md"), "by hand\n");
    assert.ok(!existsSync(join(root, "docs/built/2026-11.md")));
  });

  for (const path of ["docs/log/2026-12.md", "docs/log/2027-01.md", "docs/log/2026-12-28-250-x.md", "docs/log/2027-1/04-a.md"]) {
    test(`refuses ${path}, which it would leave out, and writes nothing`, () => {
      const root = project({ [path]: "entry\n" });
      assert.throws(() => build(root), /left out of the log/);
      assert.ok(!existsSync(join(root, "docs/built")));
    });
  }

  test("refuses a name it would have to leave out, and an empty file", () => {
    assert.throws(() => build(project({ "docs/log/2026-12/28-250-R8.md": "x" })), /must look like/);
    assert.throws(() => build(project({ "docs/log/2026-12/24-a.md": "\n" })), /empty/);
  });
});

describe("open gates", () => {
  test("make one table, newest ticket first", () => {
    const root = project({
      "docs/gates/launcher-icon.md": "Launcher icon\n\nLook at it.\n",
      "docs/gates/93-hygiene.md": "#93, hygiene\n\nTime the grid\nqueries, see [[plan|the plan]].\n",
      "docs/gates/215-rating.md": "#215, rating\n\nRate a few songs.\n",
    });
    build(root);
    const table = read(root, "docs/built/open-gates.md");
    inOrder(table, "| #215, rating |", "| #93, hygiene |", "| Launcher icon |");
    assert.ok(table.includes("| Time the grid queries, see [[plan\\|the plan]]. |"), table);
  });

  test("say so when none is left", () => {
    const root = project({});
    build(root);
    assert.match(read(root, "docs/built/open-gates.md"), /Nothing is owed/);
  });

  test("need something owed", () => {
    assert.throws(() => build(project({ "docs/gates/1-a.md": "Only a title\n" })), /what is owed/);
  });

  test("are refused in a table in status.md", () => {
    const root = project({ "docs/status.md": "## Open gates\n\n| Item | What is owed |\n|---|---|\n| #1 | x |\n" });
    assert.throws(() => build(root), /gate table again/);
  });
});

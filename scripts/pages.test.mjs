// Tests for the page builder. Uses throwaway folders.
//
//   node --test scripts/pages.test.mjs
import assert from "node:assert/strict";
import { existsSync, mkdirSync, mkdtempSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { tmpdir } from "node:os";
import { dirname, join } from "node:path";
import { after, describe, test } from "node:test";
import { build } from "./pages.mjs";

const temp = mkdtempSync(join(tmpdir(), "pages-"));
after(() => rmSync(temp, { recursive: true, force: true }));

/** A repository holding `files`, given as path: text. */
function project(files) {
  const root = mkdtempSync(join(temp, "p-"));
  mkdirSync(join(root, "docs/log"), { recursive: true });
  for (const [path, text] of Object.entries(files)) {
    mkdirSync(dirname(join(root, path)), { recursive: true });
    writeFileSync(join(root, path), text);
  }
  return root;
}
const read = (root, path) => readFileSync(join(root, path), "utf8");
const inOrder = (text, ...parts) => {
  const found = parts.map((part) => text.indexOf(part));
  assert.ok(!found.includes(-1), `missing from:\n${text}`);
  assert.deepEqual(found, [...found].sort((a, b) => a - b), `wrong order in:\n${text}`);
};

describe("the log", () => {
  test("is newest first: by day, then by ticket, then entries without one", () => {
    const root = project({
      "docs/log/2026-12/09-300-c.md": "ninth\n",
      "docs/log/2026-12/24-99-a.md": "ticket 99\n",
      "docs/log/2026-12/24-215-b.md": "ticket 215\n",
      "docs/log/2026-12/24-no-ticket.md": "no ticket\n",
    });
    assert.deepEqual(build(root), ["docs/log/2026-12.md", "docs/open-gates.md"]);
    const log = read(root, "docs/log/2026-12.md");
    assert.match(log, /# Log — December 2026/);
    inOrder(log, "ticket 215", "ticket 99", "no ticket", "ninth");
  });

  test("reads files checked out with Windows line ends", () => {
    const root = project({ "docs/log/2026-12/24-a.md": "one\r\ntwo\r\n" });
    build(root);
    assert.ok(read(root, "docs/log/2026-12.md").endsWith("\n\none\ntwo\n"));
  });

  test("leaves a month without a folder as it is", () => {
    const root = project({ "docs/log/2026-11.md": "by hand\n" });
    build(root);
    assert.equal(read(root, "docs/log/2026-11.md"), "by hand\n");
  });

  test("rebuilds its own page", () => {
    const root = project({ "docs/log/2026-12/24-a.md": "older entry\n" });
    build(root);
    writeFileSync(join(root, "docs/log/2026-12/25-b.md"), "newer entry\n");
    build(root);
    inOrder(read(root, "docs/log/2026-12.md"), "newer entry", "older entry");
  });

  test("does not overwrite a page written by hand, and writes nothing", () => {
    const root = project({ "docs/log/2026-12.md": "by hand\n", "docs/log/2026-12/24-a.md": "entry\n" });
    assert.throws(() => build(root), /written by hand/);
    assert.equal(read(root, "docs/log/2026-12.md"), "by hand\n");
    assert.ok(!existsSync(join(root, "docs/open-gates.md")));
  });

  test("refuses a name it would have to leave out, and an empty file", () => {
    assert.throws(() => build(project({ "docs/log/2026-12/notes.md": "x" })), /must look like/);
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
    const table = read(root, "docs/open-gates.md");
    inOrder(table, "| #215, rating |", "| #93, hygiene |", "| Launcher icon |");
    assert.ok(table.includes("| Time the grid queries, see [[plan\\|the plan]]. |"), table);
  });

  test("say so when none is left", () => {
    const root = project({});
    build(root);
    assert.match(read(root, "docs/open-gates.md"), /Nothing is owed/);
  });

  test("need something owed", () => {
    assert.throws(() => build(project({ "docs/gates/1-a.md": "Only a title\n" })), /what is owed/);
  });
});

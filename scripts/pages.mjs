// Builds the pages that many pull requests add to. Each entry is its own file, so two open PRs never
// edit the same one (#248). The built pages are not committed.
//
//   docs/log/YYYY-MM/DD-[ticket-]short-name.md  ->  docs/log/YYYY-MM.md, newest first
//   docs/gates/[ticket-]short-name.md           ->  docs/open-gates.md, newest ticket first
//
//   node scripts/pages.mjs
import { existsSync, readFileSync, readdirSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

/** Marks a page as built, so that a page written by hand is never overwritten. */
const MARK = "Built by `node scripts/pages.mjs`, do not edit.";
const MONTHS = [
  "January", "February", "March", "April", "May", "June",
  "July", "August", "September", "October", "November", "December",
];
const LOG_NAME = /^(\d{2})-(?:(\d+)-)?[a-z0-9-]+\.md$/;
const GATE_NAME = /^(?:(\d+)-)?[a-z0-9-]+\.md$/;

/** The files of one folder, parsed by `pattern`. A name that does not match would be left out, so it fails. */
function read(folder, pattern, shape) {
  return readdirSync(folder)
    .filter((name) => !name.startsWith("."))
    .map((name) => {
      const match = pattern.exec(name);
      if (!match) throw new Error(`${join(folder, name)}: the name must look like ${shape}`);
      const text = readFileSync(join(folder, name), "utf8").replace(/\r\n/g, "\n").trim();
      if (!text) throw new Error(`${join(folder, name)}: the file is empty`);
      return { name, match, text };
    });
}

const byName = (a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0);
const page = (title, intro, body) =>
  `---\ntype: overview\ntags:\n  - type/overview\n---\n\n# ${title}\n\n${intro}\n\n${body}\n`;

function logPage(folder, month) {
  const entries = read(folder, LOG_NAME, "24-215-song-details.md or 24-song-details.md").sort(
    (a, b) => b.match[1].localeCompare(a.match[1]) || Number(b.match[2] ?? 0) - Number(a.match[2] ?? 0) || byName(a, b),
  );
  const [year, number] = month.split("-");
  return page(
    `Log — ${MONTHS[Number(number) - 1]} ${year}`,
    `Newest first. ${MARK} Current state: [[status]].`,
    entries.map((entry) => entry.text).join("\n\n"),
  );
}

/** A gate file holds what is waiting on its first line, then a blank line and what is owed. */
function gateRow({ name, text }) {
  const [item, ...rest] = text.split("\n");
  const owed = rest.join(" ").trim();
  if (!owed) throw new Error(`docs/gates/${name}: write what is owed under the first line`);
  // A bare | would start a new column, also the one in a [[link|label]].
  const cell = (value) => value.trim().replace(/(?<!\\)\|/g, "\\|");
  return `| ${cell(item)} | ${cell(owed)} |`;
}

function gatesPage(folder) {
  const gates = read(folder, GATE_NAME, "215-rating-from-lists.md or launcher-icon.md").sort(
    (a, b) => Number(b.match[1] ?? 0) - Number(a.match[1] ?? 0) || byName(a, b),
  );
  return page(
    "Open gates",
    `Work that is on \`main\` but not yet accepted. ${MARK} Current state: [[status]].`,
    ["| Item | What is owed |", "|------|--------------|", ...gates.map(gateRow)].join("\n"),
  );
}

/** Writes every page of the repository at `root`, and returns their paths. Nothing is written if one fails. */
export function build(root) {
  const logs = join(root, "docs/log");
  const pages = readdirSync(logs, { withFileTypes: true })
    .filter((entry) => entry.isDirectory() && /^\d{4}-\d{2}$/.test(entry.name))
    .map((entry) => [`docs/log/${entry.name}.md`, logPage(join(logs, entry.name), entry.name)]);
  const gates = join(root, "docs/gates");
  // Git keeps no empty folder, so it is gone once the last gate is closed.
  if (existsSync(gates)) pages.push(["docs/open-gates.md", gatesPage(gates)]);
  else pages.push(["docs/open-gates.md", page("Open gates", `${MARK} Current state: [[status]].`, "Nothing is owed.")]);

  for (const [path] of pages) {
    const file = join(root, path);
    if (existsSync(file) && !readFileSync(file, "utf8").includes(MARK)) {
      throw new Error(`${path} was written by hand. Move its new text into its own file, then delete it.`);
    }
  }
  for (const [path, text] of pages) writeFileSync(join(root, path), text);
  return pages.map(([path]) => path);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
  try {
    for (const path of build(root)) console.log(path);
  } catch (error) {
    console.error(error.message);
    process.exitCode = 1;
  }
}

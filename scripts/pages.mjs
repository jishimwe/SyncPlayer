// Builds the pages that many pull requests add to. Each entry is its own file, so two open PRs never
// edit the same one (#248). The built pages are not committed.
//
//   docs/log/YYYY-MM/DD-[ticket-]short-name.md  ->  docs/built/YYYY-MM.md, newest first
//   docs/gates/[ticket-]short-name.md           ->  docs/built/open-gates.md, newest ticket first
//
//   node scripts/pages.mjs
import { spawnSync } from "node:child_process";
import { existsSync, mkdirSync, readFileSync, readdirSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";

/** The months before each entry had its own file. */
const SINGLE_FILES = ["2026-09.md", "2026-10.md", "2026-11.md"];
const MONTHS = [
  "January", "February", "March", "April", "May", "June",
  "July", "August", "September", "October", "November", "December",
];
const MONTH = /^\d{4}-(0[1-9]|1[0-2])$/;
const LOG_NAME = /^(\d{2})-(?:(\d+)-)?[a-z0-9-]+\.md$/;
const GATE_NAME = /^(?:(\d+)-)?[a-z0-9-]+\.md$/;
/** Fixes the place of an entry among those of its day. Only the entries moved out of 2026-12.md have one. */
const ORDER = /^<!-- order: (\d+) -->$/m;

const entriesOf = (folder) => readdirSync(folder, { withFileTypes: true }).filter((entry) => !entry.name.startsWith("."));

/** The files of one folder, parsed by `pattern`. A name that does not match would be left out, so it fails. */
function read(folder, pattern, shape) {
  return entriesOf(folder).map(({ name }) => {
    const match = pattern.exec(name);
    if (!match) throw new Error(`${join(folder, name)}: the name must look like ${shape}`);
    const text = readFileSync(join(folder, name), "utf8").replace(/\r\n/g, "\n").trim();
    if (!text) throw new Error(`${join(folder, name)}: the file is empty`);
    return { name, match, text };
  });
}

/** When each log file was first committed, in seconds. A file that is not committed yet is not listed. */
function committed(root) {
  const { status, stdout } = spawnSync(
    "git",
    ["-C", root, "log", "--diff-filter=A", "--no-renames", "--diff-merges=first-parent", "--format=@%at", "--name-only", "--", "docs/log"],
    { encoding: "utf8", maxBuffer: 1 << 26 },
  );
  const times = new Map();
  if (status !== 0) return times;
  let time;
  // Newest commit first, so the oldest one that added a file is the one that stays.
  for (const line of stdout.split("\n")) {
    if (line.startsWith("@")) time = Number(line.slice(1));
    else if (line) times.set(line, time);
  }
  return times;
}

const byName = (a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0);
const page = (title, intro, body) =>
  `---\ntype: overview\ntags:\n  - type/overview\n---\n\n# ${title}\n\n${intro} Built by \`node scripts/pages.mjs\`, do not edit. Current state: [[status]].\n\n${body}\n`;

function logPage(root, month, times) {
  const entries = read(join(root, "docs/log", month), LOG_NAME, "24-215-song-details.md or 24-song-details.md")
    .map(({ name, match, text }) => ({
      name,
      day: match[1],
      // A fixed order is a small number, so every commit time comes after it. Not committed yet is newest.
      rank: Number(ORDER.exec(text)?.[1] ?? times.get(`docs/log/${month}/${name}`) ?? Number.MAX_SAFE_INTEGER),
      text: text.replace(ORDER, "").trim(),
    }))
    .sort((a, b) => b.day.localeCompare(a.day) || b.rank - a.rank || byName(a, b));
  const [year, number] = month.split("-");
  return page(`Log — ${MONTHS[Number(number) - 1]} ${year}`, "Newest first.", entries.map((entry) => entry.text).join("\n\n"));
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

function gatesPage(root) {
  const folder = join(root, "docs/gates");
  // Git keeps no empty folder, so it is gone once the last gate is closed.
  const gates = existsSync(folder) ? read(folder, GATE_NAME, "215-rating-from-lists.md or launcher-icon.md") : [];
  gates.sort((a, b) => Number(b.match[1] ?? 0) - Number(a.match[1] ?? 0) || byName(a, b));
  const table = ["| Item | What is owed |", "|------|--------------|", ...gates.map(gateRow)].join("\n");
  return page("Open gates", "Work that is on `main` but not yet accepted.", gates.length ? table : "Nothing is owed.");
}

/** Text written where it used to go would never reach a built page, so it fails instead. */
function refuseOldPlaces(root) {
  for (const entry of entriesOf(join(root, "docs/log"))) {
    const known = entry.isDirectory() ? MONTH.test(entry.name) : SINGLE_FILES.includes(entry.name);
    if (!known) {
      throw new Error(`docs/log/${entry.name} is left out of the log. Move each entry to docs/log/YYYY-MM/DD-ticket-short-name.md`);
    }
  }
  const status = join(root, "docs/status.md");
  if (existsSync(status) && /^\|\s*Item\s*\|\s*What is owed\s*\|/m.test(readFileSync(status, "utf8"))) {
    throw new Error("docs/status.md has a gate table again. Move each row to its own file in docs/gates/");
  }
}

/** Writes every page of the repository at `root`, and returns their paths. Nothing is written if one fails. */
export function build(root) {
  refuseOldPlaces(root);
  const times = committed(root);
  const pages = entriesOf(join(root, "docs/log"))
    .filter((entry) => entry.isDirectory())
    .map((entry) => [`docs/built/${entry.name}.md`, logPage(root, entry.name, times)]);
  pages.push(["docs/built/open-gates.md", gatesPage(root)]);

  mkdirSync(join(root, "docs/built"), { recursive: true });
  for (const [path, text] of pages) writeFileSync(join(root, path), text);
  return pages.map(([path]) => path);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const root = resolve(dirname(fileURLToPath(import.meta.url)), "..");
  try {
    const paths = build(root);
    const gates = readFileSync(join(root, "docs/built/open-gates.md"), "utf8");
    console.log(gates.split("\n").filter((line) => /^(\||Nothing is owed)/.test(line)).join("\n"));
    console.log(`\nBuilt: ${paths.join(", ")}`);
  } catch (error) {
    console.error(error.message);
    process.exitCode = 1;
  }
}

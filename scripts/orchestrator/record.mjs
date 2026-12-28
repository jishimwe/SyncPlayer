// What a run leaves behind: signs of life, a time sheet, and how the main checkout looked at its start.
import { createHash } from "node:crypto";
import { appendFileSync, lstatSync, readFileSync, readlinkSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { git, stateDir } from "./lib.mjs";

const MINUTE = 60_000;
export const LOOK_SILENT = 5 * MINUTE; // wait.mjs looks every minute
export const COMMAND_SILENT = 45 * MINUTE; // a run may sit out a 30 minute wait for the tablet

// Each sign has its own file. run.json switches the guard on, so a command that rewrote it could switch
// a stopped run back on.
export function sign(kind, data, cwd) {
  writeFileSync(join(stateDir(cwd), `last-${kind}.json`), JSON.stringify(data));
}

export function readSign(kind, cwd) {
  try {
    return JSON.parse(readFileSync(join(stateDir(cwd), `last-${kind}.json`), "utf8"));
  } catch {
    return null; // none yet, or half written
  }
}

/** Pure. command: { at }, look: { since, at }, times in milliseconds. Signs of an earlier run do not count. */
export function liveness(started, command, look, now) {
  const from = Date.parse(started);
  const ran = command?.at >= from ? command.at : 0;
  const looked = look?.at >= from ? look : null;
  const looking = looked !== null && now - looked.at < LOOK_SILENT;
  // A command after the wait began: the session was spoken to, and works beside it.
  const beside = looking && ran > looked.since && now - ran < LOOK_SILENT;
  if (looking && !beside) return { state: "waiting", since: looked.since, last: looked.at };
  const last = Math.max(from, ran, looked?.at ?? 0);
  if (beside || (!(looked?.at > ran) && now - last < COMMAND_SILENT)) {
    // Since the last wait stopped looking. Beside one, only the command is known.
    return { state: "working", since: beside ? ran : (looked?.at ?? from), last: ran || from };
  }
  return { state: "silent", since: last, last };
}

export const when = (time) => new Date(time).toISOString().slice(0, 16).replace("T", " ");
const ago = (time, now) => {
  const minutes = Math.max(0, Math.round((now - time) / MINUTE));
  if (minutes < 120) return `${minutes} min ago`;
  return `${Math.round(minutes / 60)} hours ago`;
};

export function describe({ state, since, last }, now) {
  if (state === "waiting") return `waiting since ${when(since)} UTC (its last look was ${ago(last, now)})`;
  if (state === "working") return `working since ${when(since)} UTC (last command ${ago(last, now)})`;
  return `silent since ${when(since)} UTC (${ago(since, now)}): no command or look since. It may be dead, or alive and quiet: waiting for an answer in its chat, paused at a usage limit, or in a long job`;
}

export const EVENTS = ["asked", "taken", "ready", "approved", "merged", "review-failed", "on-hold", "blocked"];
const ENDS = ["merged", "on-hold", "blocked"];
const timesFile = (cwd) => join(stateDir(cwd), "times.jsonl");

/** One file over all runs, so that a ticket merged by a later run keeps the times of the first. */
export function addNote(note, cwd) {
  appendFileSync(timesFile(cwd), `${JSON.stringify(note)}\n`);
}

export function readNotes(cwd) {
  let text = "";
  try {
    text = readFileSync(timesFile(cwd), "utf8");
  } catch (error) {
    if (error.code !== "ENOENT") throw error;
  }
  return text.split("\n").flatMap((line) => {
    try {
      return [JSON.parse(line)];
    } catch {
      return []; // the empty last line, or one cut short
    }
  });
}

/** Pure: the tickets `run` noted something about, each with all that any run noted. */
export function timeSheet(notes, run) {
  const tickets = [...new Set(notes.filter((note) => note.run === run).map(({ issue }) => issue))];
  if (!tickets.length) return "**Time sheet:** nothing was noted in this run.";
  const rows = tickets.map((issue) => {
    const own = notes.filter((note) => note.issue === issue).sort((a, b) => a.at - b.at);
    const all = (event) => own.filter((note) => note.event === event);
    const shown = (note) => (note ? when(note.at).slice(5) : "-");
    // A ticket taken or asked about again is open again.
    const since = own.findLastIndex(({ event }) => event === "taken" || event === "asked") + 1;
    const end = own.slice(since).findLast(({ event }) => ENDS.includes(event));
    const cells = [
      `#${issue}`,
      all("asked").map(shown).join(", ") || "-", // a ticket can be asked about again, after failed reviews
      shown(all("taken")[0]),
      shown(all("ready").at(-1)),
      shown(all("approved").at(-1)),
      shown(all("merged").at(-1)),
      all("review-failed").length,
      end ? end.event.replace("-", " ") : "open",
    ];
    return `| ${cells.join(" | ")} |`;
  });
  return [
    `**Time sheet** of the run started ${when(Date.parse(run))} (UTC)`,
    "",
    "| Ticket | Asked | Taken | Ready | Approved | Merged | Failed reviews | Ended |",
    "|---|---|---|---|---|---|---|---|",
    ...rows,
  ].join("\n");
}

function fingerprint(path) {
  try {
    const found = lstatSync(path);
    if (found.isDirectory()) return "folder";
    const content = found.isSymbolicLink() ? readlinkSync(path) : readFileSync(path);
    return createHash("sha1").update(content).digest("hex");
  } catch (error) {
    return error.code === "ENOENT" ? "gone" : "unreadable";
  }
}

/** What `git status` shows in the checkout at `root`, with a hash of each file it names. Writes nothing there. */
export function snapshot(root) {
  const head = `${git(root, "rev-parse", "--abbrev-ref", "HEAD")} at ${git(root, "rev-parse", "--short", "HEAD")}`;
  const status = git(root, "--no-optional-locks", "status", "--porcelain", "-z", "--no-renames", "--untracked-files=all");
  const files = status.split("\0").filter(Boolean).map((entry) => {
    const path = entry.slice(3);
    return [path, `${entry.slice(0, 2)} ${fingerprint(join(root, path))}`];
  });
  return { head, files: Object.fromEntries(files) };
}

/** Pure: one line for each thing that differs between two snapshots. */
export function differences(before, after) {
  const lines = before.head === after.head ? [] : [`HEAD moved: ${before.head}, now ${after.head}`];
  const paths = new Set([...Object.keys(before.files), ...Object.keys(after.files)]);
  for (const path of [...paths].sort()) {
    const was = before.files[path];
    const is = after.files[path];
    if (was === is) continue;
    if (!was) lines.push(`${is.startsWith("??") ? "new file" : "now changed"}: ${path}`);
    else if (!is) lines.push(`${was.startsWith("??") ? "removed or committed" : "no longer changed"}: ${path}`);
    else lines.push(`changed again: ${path}`);
  }
  return lines;
}

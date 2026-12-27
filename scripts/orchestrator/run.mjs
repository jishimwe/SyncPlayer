// Starts and ends an unattended run. While a run is active, guard.mjs limits that session.
//
//   node scripts/orchestrator/run.mjs start | stop | status
//   node scripts/orchestrator/run.mjs stop --force     # maintainer only: end another session's run
//   node scripts/orchestrator/run.mjs note <issue> <event> [<when it happened, as GitHub gives it>]
//   node scripts/orchestrator/run.mjs report           # the time sheet, for the report on GitHub
import { rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { activeRun, mainCheckout, stateDir } from "./lib.mjs";
import { EVENTS, addNote, describe, differences, liveness, readNotes, readSign, snapshot, timeSheet } from "./record.mjs";

const file = join(stateDir(), "run.json");
const session = process.env.CLAUDE_CODE_SESSION_ID;
const current = activeRun();
const say = (message, code = 0) => {
  console.log(`run: ${message}`);
  process.exitCode = code;
};
function state() {
  if (current.damaged) return "in an unknown state";
  const now = Date.now();
  return describe(liveness(current.started, readSign("command"), readSign("look"), now), now);
}

/** What differs in the main checkout since the start. Never throws: stop must end the run whatever happens. */
function mainChanges() {
  try {
    if (!current.main) return "Main folder: not compared, because the run holds no record of it.";
    const lines = differences(current.main, snapshot(mainCheckout()));
    if (!lines.length) return "Main folder: as it was at the start.";
    return ["Main folder, changed since the start:", ...lines.map((line) => `- ${line}`)].join("\n");
  } catch (error) {
    return `Main folder: could not be compared (${error.message.split("\n")[0]}).`;
  }
}

function note(issue, event, at) {
  if (!current || current.session !== session) return say("this session has no run in progress, so nothing was noted", 1);
  if (!/^\d+$/.test(issue ?? "")) return say("which issue? note <issue> <event>", 1);
  if (!EVENTS.includes(event)) return say(`the event must be one of: ${EVENTS.join(", ")}`, 1);
  const time = at === undefined ? Date.now() : Date.parse(at);
  if (Number.isNaN(time)) return say(`${at} is not a time`, 1);
  addNote({ run: current.started, issue: Number(issue), event, at: time });
  say(`noted: #${issue} ${event}`);
}

switch (process.argv[2]) {
  case "start":
    if (!session) say("no Claude Code session id, so the guard could not recognise this run. Not started.", 1);
    else if (current && current.session !== session) say(`session ${current.session} has a run since ${current.started}, ${state()}. Only the maintainer can end it.`, 1);
    else if (current) say(`already started at ${current.started}`);
    else {
      const main = snapshot(mainCheckout());
      // wx: two sessions starting at once cannot both win.
      writeFileSync(file, JSON.stringify({ session, started: new Date().toISOString(), main }), { flag: "wx" });
      say("started. Now prove the guard is on: run `gh pr merge --help`. It must be DENIED.");
      console.log("run: if it prints help instead, the hook is not loaded: run stop, and do not continue.");
    }
    break;
  case "stop":
    if (current && current.session !== session && !process.argv.includes("--force")) {
      say(`this run belongs to session ${current.session}, ${state()}. Not stopped. If it is dead, the maintainer can use: stop --force`, 1);
      break;
    }
    if (current) console.log(mainChanges());
    rmSync(file, { force: true });
    say(current ? "stopped" : "nothing was running");
    break;
  case "status":
    say(current ? `${state()}. Started ${current.started}, session ${current.session}` : "not running");
    break;
  case "note":
    note(...process.argv.slice(3));
    break;
  case "report": {
    // It goes on a public page, so it names no file of the main folder: only stop does, on this PC.
    // After stop there is no run left, so the sheet is that of the last one that noted something.
    const notes = readNotes();
    console.log(timeSheet(notes, current?.started ?? notes.at(-1)?.run));
    break;
  }
  default:
    say("use start, stop, status, note or report", 1);
}

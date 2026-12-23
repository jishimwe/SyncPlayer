// Starts and ends an unattended run. While a run is active, guard.mjs limits that session.
//
//   node scripts/orchestrator/run.mjs start | stop | status
import { rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { activeRun, stateDir } from "./lib.mjs";

const file = join(stateDir(), "run.json");
const session = process.env.CLAUDE_CODE_SESSION_ID;
let current;
try {
  current = activeRun();
} catch {
  current = { session: "unknown (run.json is damaged)", started: "unknown" }; // stop must still work
}
const say = (message, code = 0) => {
  console.log(`run: ${message}`);
  process.exitCode = code;
};

switch (process.argv[2]) {
  case "start":
    if (!session) say("no Claude Code session id, so the guard could not recognise this run. Not started.", 1);
    else if (current && current.session !== session) say(`session ${current.session} has been running since ${current.started}. If it is dead, run stop first.`, 1);
    else if (current) say(`already started at ${current.started}`);
    else {
      // wx: two sessions starting at once cannot both win.
      writeFileSync(file, JSON.stringify({ session, started: new Date().toISOString() }), { flag: "wx" });
      say("started. Now prove the guard is on: run `gh pr merge --help`. It must be DENIED.");
      console.log("run: if it prints help instead, the hook is not loaded: run stop, and do not continue.");
    }
    break;
  case "stop":
    rmSync(file, { force: true });
    say(current ? "stopped" : "nothing was running");
    break;
  case "status":
    say(current ? `active since ${current.started}, session ${current.session}` : "not running");
    break;
  default:
    say("use start, stop or status", 1);
}

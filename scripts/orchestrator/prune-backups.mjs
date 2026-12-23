// Deletes the orchestrator's own old tablet backups, about 110 MB each. Only folders whose label
// starts with "orch-" are its own; every other backup is the maintainer's and is never touched.
//
//   node scripts/orchestrator/prune-backups.mjs            # keep the newest 3
//   node scripts/orchestrator/prune-backups.mjs --dry-run
import { existsSync, readFileSync, readdirSync, rmSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";
import { stateDir } from "./lib.mjs";

const KEEP = 3;
const OWN = /^\d{4}-\d{2}-\d{2}-\d{6}-orch-[\w.-]*$/; // as device-test.sh names them
const folder = process.env.DEVICE_BACKUPS || join(homedir(), "SyncPlayer-backups");
const pending = join(stateDir(), "device.pending");

if (existsSync(pending) && readFileSync(pending, "utf8").trim()) {
  // The tablet still needs one of these.
  console.error("prune-backups: a restore is still owed to the tablet. Run device-test.sh recover first.");
  process.exitCode = 1;
} else {
  const own = existsSync(folder)
    ? readdirSync(folder, { withFileTypes: true }).filter((entry) => entry.isDirectory() && OWN.test(entry.name)).map(({ name }) => name).sort()
    : [];
  const old = own.slice(0, -KEEP);
  for (const name of old) {
    if (!process.argv.includes("--dry-run")) rmSync(join(folder, name), { recursive: true });
    console.log(`prune-backups: ${process.argv.includes("--dry-run") ? "would delete" : "deleted"} ${name}`);
  }
  console.log(`prune-backups: ${own.length - old.length} of my backups kept`);
}

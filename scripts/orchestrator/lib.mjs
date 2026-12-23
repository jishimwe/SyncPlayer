// Shared by the orchestrator's scripts. See docs/features/orchestrator/orchestrator-plan.md.
import { execFileSync } from "node:child_process";
import { mkdirSync, readFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { fileURLToPath } from "node:url";

export const here = dirname(fileURLToPath(import.meta.url));

export function run(command, args, options = {}) {
  return execFileSync(command, args, {
    encoding: "utf8",
    maxBuffer: 64 * 1024 * 1024,
    stdio: ["ignore", "pipe", "pipe"],
    ...options,
  }).trimEnd();
}

export const git = (cwd, ...args) => run("git", ["-c", "core.quotepath=off", ...args], { cwd });

/** The folder every worktree shares: device lock, run file, worktree records. */
export function stateDir(cwd = process.cwd()) {
  const dir = join(resolve(cwd, git(cwd, "rev-parse", "--git-common-dir")), "orchestrator");
  mkdirSync(dir, { recursive: true });
  return dir;
}

/** The main checkout, which the orchestrator never touches. */
export function mainCheckout(cwd = process.cwd()) {
  return git(cwd, "worktree", "list", "--porcelain").split("\n")[0].replace(/^worktree /, "");
}

export function activeRun(cwd = process.cwd()) {
  try {
    return JSON.parse(readFileSync(join(stateDir(cwd), "run.json"), "utf8"));
  } catch (error) {
    if (error.code === "ENOENT") return null;
    throw error;
  }
}

// Claude Code PreToolUse hook: asks before a `git commit` that would put code directly on main.
// It asks rather than blocks, because a fix-up commit on main is sometimes intended. Any problem
// in here lets the command through: this is a reminder, not a security boundary. See issue #190.
import { execFileSync } from "node:child_process";
import { readFileSync } from "node:fs";
import { resolve } from "node:path";

// The same paths CI ignores (paths-ignore in ci-main.yml).
const DOCS = /(\.md$|^docs\/|^\.design\/|^\.obsidian\/|^\.idea\/)/;
const unquote = (text) => text.replace(/^(['"])(.*)\1$/, "$2");
// Git Bash writes C:\ as /c/, which Node does not understand.
const windowsPath = (path) => path.replace(/^\/([a-z])(?=\/|$)/i, "$1:");
const ARG = `"[^"]*"|'[^']*'|[^\\s;&|]+`;

function git(cwd, ...args) {
  return execFileSync("git", args, { cwd, encoding: "utf8", stdio: ["ignore", "pipe", "ignore"] });
}

function changedPaths(cwd, onlyStaged) {
  if (onlyStaged) return git(cwd, "diff", "--cached", "--name-only", "--no-renames", "-z").split("\0").filter(Boolean);
  return git(cwd, "status", "--porcelain", "--no-renames", "-uall", "-z")
    .split("\0")
    .filter(Boolean)
    .map((line) => line.slice(3));
}

function codeGoingToMain(command, startDir) {
  let cwd = startDir;
  let stagesMore = false;
  let newBranch = false;
  for (const part of command.split(/&&|\|\||[;\n|]/)) {
    const text = part.trim();
    const cd = text.match(new RegExp(`^(?:cd|Set-Location)\\s+(${ARG})`));
    if (cd) cwd = resolve(cwd, windowsPath(unquote(cd[1])));
    const call = text.match(new RegExp(`^(?:\\w+=\\S*\\s+)*git\\s+((?:-C\\s+(?:${ARG})\\s+|-c\\s+(?:${ARG})\\s+)*)(\\w[\\w-]*)(.*)`));
    if (!call) continue;
    const [, options, verb, rest] = call;
    const target = options.match(new RegExp(`-C\\s+(${ARG})`));
    const dir = target ? resolve(cwd, windowsPath(unquote(target[1]))) : cwd;
    if (verb === "add" || verb === "rm" || verb === "mv") stagesMore = true;
    if (/^(checkout|switch)$/.test(verb)) newBranch = !/\smain\s*$/.test(rest);
    if (verb !== "commit" || newBranch) continue;
    if (git(dir, "branch", "--show-current").trim() !== "main") continue;
    const all = stagesMore || /\s(-[a-z]*a[a-z]*|--all)(\s|$)/.test(rest.replace(/(["']).*?\1/g, ""));
    const code = changedPaths(dir, !all).filter((path) => !DOCS.test(path));
    if (code.length) return code;
  }
  return [];
}

try {
  const input = JSON.parse(readFileSync(0, "utf8"));
  const code = codeGoingToMain(input.tool_input?.command ?? "", input.cwd ?? process.cwd());
  if (code.length) {
    const shown = code.slice(0, 3).join(", ") + (code.length > 3 ? ` and ${code.length - 3} more` : "");
    console.log(
      JSON.stringify({
        hookSpecificOutput: {
          hookEventName: "PreToolUse",
          permissionDecision: "ask",
          permissionDecisionReason: `This commits code directly to main (${shown}). The usual route is a branch and a PR.`,
        },
      }),
    );
  }
} catch {
  // Fail open.
}

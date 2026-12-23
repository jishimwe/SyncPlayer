// Claude Code PreToolUse hook. During an unattended run it blocks the shortcuts around the rules, for
// the orchestrator's session and the agents it starts. Any other session is left alone.
//
// It reads command text, so it stops mistakes and habits. It is not a security boundary.
import { realpathSync, readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { pathToFileURL } from "node:url";
import { activeRun, git, mainCheckout, stateDir } from "./lib.mjs";
import { ATTENDED, floorFor } from "./tiers.mjs";

const BRANCH = /^(?:HEAD|(?:feat|fix|docs|refactor|test|chore|build)\/\d+-[a-z0-9-]+)$/;
const BLOCKED = [
  [/\bgh\b[^;&|\n]*?\bpr\s+(merge|review)\b/, "Merge with: node scripts/orchestrator/land.mjs <pr>. Agents never review as the maintainer."],
  [/\bgh\b[^;&|\n]*?\b(release|secret|variable|auth|ssh-key|gpg-key|ruleset)\s+(?!list\b|view\b|status\b)\w/, "Releases, secrets and sign-in are the maintainer's."],
  [/\bgh\b[^;&|\n]*?\brepo\s+(edit|delete|rename|archive|deploy-key)\b/, "Repository settings are the maintainer's."],
  [/\bgh\b[^;&|\n]*?\bworkflow\s+(run|enable|disable)\s+(?!["']?instrumented\.yml\b)/, "Only instrumented.yml may be started during a run."],
  [/\bgh\s+api\b[^;&|\n]*(\s-X\s*["']?(?!GET\b)\w|--method[\s=]+["']?(?!GET\b)\w|\s-[fF]\b|--(raw-)?field\b|--input\b|\bgraphql\b)/, "gh api is read-only during a run. Use the gh commands instead."],
  [/\bgit\b[^;&|\n]*?\stag\s+(?!-l\b|--list\b|--points-at\b|--contains\b)\S/, "Tags belong to releases, which are the maintainer's."],
  [/\bgit\b[^;&|\n]*?\b(commit|merge)\b[^;&|\n]*--no-verify\b/, "Hooks stay on."],
  [/\bgit\b[^;&|\n]*?\sconfig\s+(?!--get|--list|-l\b|get\b|list\b)/, "Git settings are shared by every worktree."],
  [/\bgit\b[^;&|\n]*?\sstash\b(?!\s+list\b)/, "The stash is shared by every session. Commit to the branch instead."],
  [/\bgit\b[^;&|\n]*?\sworktree\s+(add|remove|move|prune)\b/, "Use scripts/orchestrator/worktree.mjs."],
  [/(gradlew|gradle)\b[^;&|\n]*\s--stop\b/, "That kills other sessions' builds."],
  [/\b(connected\w*AndroidTest|connectedCheck|installDebug|installRelease|uninstall(All|Debug|Release))\b/, "Device work goes through scripts/device-test.sh run."],
  [/\.syncplayer-bot\b/, "The bot's key is only read by app-token.mjs."],
];

const windowsPath = (path) => path.replace(/^\/([a-z])(?=\/|$)/i, "$1:");
const same = (path) => path.replace(/\\/g, "/").replace(/\/$/, "").toLowerCase();

/** Resolves links in the part of the path that exists, so a link cannot hide the real target. */
function realPath(path) {
  try {
    return realpathSync.native(path);
  } catch {
    const parent = dirname(path);
    return parent === path ? path : resolve(realPath(parent), path.slice(parent.length).replace(/^[\\/]/, ""));
  }
}

/** Drops message text, so a commit that mentions "git tag" is not taken for one. */
function withoutProse(command) {
  return command
    .replace(/((?:\bcat\b|-F\s*-)[^\n]*<<-?\s*(["'])(\w+)\2[^\n]*\n)[\s\S]*?\n\s*\3(?=\s|$)/g, "$1")
    .replace(/(\s(?:-m|-am|--message|--title|--body)[\s=]+)("(?:[^"\\$`]|\\.)*"|'[^']*')/g, "$1TEXT");
}

export function commandProblem(fullCommand, cwd, root) {
  const command = withoutProse(fullCommand);
  for (const [pattern, why] of BLOCKED) if (pattern.test(command)) return why;

  for (const [, args] of command.matchAll(/\bgit\b(?:\s+-[cC]\s+(?:"[^"]*"|'[^']*'|\S+))*\s+push\b([^;&|\n)]*)/g)) {
    const words = args.replace(/\d?>\S*(\s*\S+)?/g, "").trim().split(/\s+/).filter(Boolean);
    const [remote, ref, ...rest] = words.filter((word) => !/^(-u|--set-upstream|-q|--quiet)$/.test(word));
    if (remote !== "origin" || !BRANCH.test(ref ?? "") || rest.length) {
      return "During a run, push only as: git push -u origin HEAD (or your own <type>/<issue>-<slug> branch).";
    }
    if (ref === "HEAD" && currentBranch(directoryOf(command, cwd)) === "main") return "This would push main.";
  }

  const device = /\bdevice-test\.sh["']?\s+run\b/;
  for (const part of command.split(/&&|\|\||[;\n|]|\$\(/)) {
    if (/^\s*(\w+=\S*\s+)*["']?([^\s"']*[\\/])?\$?\{?adb(\.exe)?\}?["']?\s/i.test(`${part} `) && !device.test(command)) {
      return "Talk to the tablet only through: bash scripts/device-test.sh run <label> -- <command>.";
    }
  }

  const writes = /\bgit\b(?:\s+-[cC]\s+(?:"[^"]*"|'[^']*'|\S+))*\s+(add|am|apply|checkout|cherry-pick|clean|commit|merge|mv|pull|rebase|reset|restore|revert|rm|switch)\b/;
  if (writes.test(command)) {
    const top = topLevel(directoryOf(command, cwd));
    if (!top || same(top) === same(root)) return "The main checkout is the maintainer's. Work in the issue's worktree.";
  }
  return null;
}

/** Where the command's last git call runs: after any cd, or its own -C. */
function directoryOf(command, cwd) {
  const target = `("[^"]*"|'[^']*'|[^\\s;&|]+)`;
  let dir = cwd;
  for (const [, , to] of command.matchAll(new RegExp(`(^|[;&|\\n(]\\s*)(?:cd|Set-Location)\\s+${target}`, "g"))) {
    dir = resolve(dir, windowsPath(to.replace(/^["']|["']$/g, "")));
  }
  const last = [...command.matchAll(new RegExp(`\\bgit\\s+-C\\s+${target}`, "g"))].at(-1);
  return last ? resolve(dir, windowsPath(last[1].replace(/^["']|["']$/g, ""))) : dir;
}
function topLevel(dir) {
  try {
    return git(dir, "rev-parse", "--show-toplevel");
  } catch {
    return null;
  }
}
function currentBranch(dir) {
  try {
    return git(dir, "branch", "--show-current");
  } catch {
    return "main";
  }
}

export function fileProblem(path, cwd, root) {
  const target = same(realPath(resolve(cwd, windowsPath(path))));
  const base = same(realPath(root));
  if (!target.startsWith(`${base}/`)) {
    return target.includes("/.syncplayer-bot/") || /\/\.claude\/settings[^/]*\.json$/.test(target)
      ? "Keys and settings are the maintainer's."
      : null; // scratch files and the like
  }
  const inside = target.slice(base.length + 1);
  const [, relative] = inside.match(/^\.claude\/worktrees\/issue-\d+\/(.+)$/) ?? [];
  if (!relative) return "The main checkout is the maintainer's. Work in the issue's worktree.";
  // Compared in lower case on both sides, because Windows ignores case.
  return floorFor([relative]).tier >= ATTENDED ? "Changes to agent settings, guards or releases need the maintainer present." : null;
}

export function problem(input, root) {
  const { tool_name: tool = "", tool_input: args = {}, cwd = process.cwd() } = input;
  if (/^(Bash|PowerShell)$/.test(tool)) return commandProblem(args.command ?? "", cwd, root);
  if (/^(Edit|Write|NotebookEdit)$/.test(tool)) return fileProblem(args.file_path ?? args.notebook_path ?? "", cwd, root);
  if (/db_(write|write_files|str_replace)$/.test(tool) && /"[^"]*\banswers\b/.test(JSON.stringify(args))) {
    return "Only the maintainer writes answers to a decision.";
  }
  if (/set_auto_merge$|run_in_terminal$|set_session_permission_mode$/.test(tool)) return "Not during an unattended run.";
  return null;
}

function deny(reason) {
  console.log(
    JSON.stringify({
      hookSpecificOutput: {
        hookEventName: "PreToolUse",
        permissionDecision: "deny",
        permissionDecisionReason: `Unattended run: ${reason}`,
      },
    }),
  );
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  let active = null;
  try {
    const project = process.env.CLAUDE_PROJECT_DIR || process.cwd();
    active = activeRun(project);
    if (active) {
      const input = JSON.parse(readFileSync(0, "utf8"));
      if (input.session_id === active.session) {
        const reason = problem(input, mainCheckout(project));
        if (reason) deny(reason);
      }
    }
  } catch (error) {
    // With no run, never get in the way. During one, a guard that cannot decide must say no.
    if (active) deny(`the guard failed (${error.message.split("\n")[0]}).`);
  }
}

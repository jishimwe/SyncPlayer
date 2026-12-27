// Claude Code PreToolUse hook. During an unattended run it blocks the shortcuts around the rules, for
// the orchestrator's session and the agents it starts. Any other session is left alone.
//
// It reads command text, so it stops mistakes and habits. It is not a security boundary.
import { realpathSync, readFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { pathToFileURL } from "node:url";
import { activeRun, git, mainCheckout } from "./lib.mjs";
import { sign } from "./record.mjs";
import { ATTENDED, floorFor } from "./tiers.mjs";

const BRANCH = /^(?:HEAD|(?:feat|fix|docs|refactor|test|chore|build)\/\d+-[a-z0-9-]+)$/;
/** After "git config": a name with no value, which only reads it. */
const CONFIG_NAME_ONLY = String.raw`(["']?)[A-Za-z][\w-]*\.[^\s;&|<>()"'\`\\]+\1(?:[ \t]*\d?>>?(?:&\d|[ \t]*[^\s;&|<>()]+))*(?=\`|[ \t]*(?:$|[;&|)\r\n])|[ \t]+#)`;
const BLOCKED = [
  [/\bgh\b[^;&|\n]*?\bpr\s+(merge|review)\b/, "Merge with: node scripts/orchestrator/land.mjs <pr>. Agents never review as the maintainer."],
  [/\bgh\b[^;&|\n]*?\b(release|secret|variable|auth|ssh-key|gpg-key|ruleset)\s+(?!list\b|view\b|status\b)\w/, "Releases, secrets and sign-in are the maintainer's."],
  [/\bgh\b[^;&|\n]*?\b(issue|label|run|cache)\s+delete\b/, "A deletion on GitHub cannot be undone."],
  [/\bgh\b[^;&|\n]*?\brepo\s+(edit|delete|rename|archive|deploy-key)\b/, "Repository settings are the maintainer's."],
  [/\bgh\b[^;&|\n]*?\bworkflow\s+(run|enable|disable)\s+(?!["']?instrumented\.yml\b)/, "Only instrumented.yml may be started during a run."],
  [/\bgh\s+api\b[^;&|\n]*(\s-X\s*["']?(?!GET\b)\w|--method[\s=]+["']?(?!GET\b)\w|\s-[fF]\b|--(raw-)?field\b|--input\b|\bgraphql\b)/, "gh api is read-only during a run. Use the gh commands instead."],
  [/\bgh\b[^;&|\n]*?\bissue\s+(edit|create|new)\b[^;&|\n]*(--add-label|--label|\s-l)[\s=]*("[^"]*|'[^']*|[^\s"']*)agent-ready\b/i, "Only the maintainer adds work to the queue."],
  [/\bgit\b[^;&|\n]*?\stag\s+(?!-l\b|--list\b|--points-at\b|--contains\b)\S/, "Tags belong to releases, which are the maintainer's."],
  [/\bgit\b[^;&|\n]*?\b(commit|merge)\b[^;&|\n]*--no-verify\b/, "Hooks stay on."],
  [new RegExp(String.raw`\bgit\b[^;&|\n]*?\sconfig\s+(?!--get|--list|-l\b|get\b|list\b|${CONFIG_NAME_ONLY})`), "Git settings are shared by every worktree."],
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
    .replace(/((?:\bcat\b|-F\s*-)[^\n]*<<-?\s*(["'])(\w+)\2[^\n]*\n)[\s\S]*?\n\s*\3(?=\s|$)/g, (all, opening) =>
      /\b(bash|sh|zsh|pwsh|powershell|node|python3?)\b/.test(opening) ? all : opening, // a script, not a message
    )
    .replace(/(\s(?:-m|-am|--message|--title|--body)[\s=]+)("(?:[^"\\$`]|\\.)*"|'[^']*')/g, "$1TEXT");
}

const ARG = `(?:"[^"]*"|'[^']*'|[^\\s;&|"']+)`;
/** "git", its options, then the verb. Group 1 is the options, group 2 the verb, group 3 the rest. */
const GIT = `\\bgit(?:\\.exe)?["']?((?:\\s+(?:-[cC]\\s+${ARG}|--(?:git-dir|work-tree|namespace|exec-path)\\s+${ARG}|--?[a-zA-Z][\\w-]*(?:=${ARG})?))*)\\s+`;
const WRITES = "add|am|apply|checkout|cherry-pick|clean|commit|merge(?!-base|-tree)|mv|pull|rebase|reset|restore|revert|rm|switch";
const DEVICE = /^\s*(?:\w+=\S*\s+)*(?:timeout\s+\S+\s+)?(?:bash\s+)?["']?[^\s"']*\bdevice-test\.sh["']?\s+run\b/;
const ADB = /(?:^|[\s"'`\\/${(=:])adb(?:\.exe)?(?=$|[\s"'`})])/i;
const ONLY_READS = /^\s*(?:grep|rg|echo|printf|ls|cat|head|tail|which|where|type|gh|git|command\s+-v|Get-Command|Test-Path|Select-String|Write-Output)\s/i;
const unquote = (text) => text.replace(/^(["'])(.*)\1$/s, "$2");

/** Splits at ; & | && || and new lines, but not inside quotes. */
function segments(command) {
  const parts = [""];
  let quote = null;
  for (let i = 0; i < command.length; i++) {
    const char = command[i];
    if (quote) {
      if (char === quote) quote = null;
    } else if (char === '"' || char === "'") {
      quote = char;
    } else if (/[;\n|]/.test(char) || (char === "&" && command[i - 1] !== ">" && command[i + 1] !== ">")) {
      parts.push("");
      continue;
    }
    parts[parts.length - 1] += char;
  }
  // An apostrophe in a comment, say. Splitting everywhere is the careful choice.
  return quote ? command.split(/[;\n|&]/) : parts;
}

export function commandProblem(fullCommand, cwd, root) {
  const command = withoutProse(fullCommand);
  // Also as one line where a line end is escaped. Not only so: some of these the shell does not join.
  const joined = command.replace(/(?<!\\)\\\r?\n|\s`\r?\n/g, " ");
  return problemIn(command, cwd, root) ?? problemIn(joined, cwd, root);
}

function problemIn(command, cwd, root) {
  for (const [pattern, why] of BLOCKED) if (pattern.test(command)) return why;
  return segmentsProblem(command, cwd, root);
}

function segmentsProblem(command, cwd, root) {
  let dir = cwd;
  const outer = []; // folders to return to when a ( ) group ends
  for (const segment of segments(command)) {
    for (const _ of segment.match(/^\s*\(+/)?.[0].trim() ?? "") outer.push(dir);
    const cd = segment.match(new RegExp(`^[\\s({]*(?:(?:then|do|else)\\s+)?(?:cd|pushd|Set-Location)\\s+(?:--\\s+)?(${ARG}(?:[^\\s;&|]*))`));
    if (cd) dir = resolve(dir, windowsPath(unquote(cd[1].replace(/\)+$/, ""))));

    const reason = segmentProblem(segment, dir, root);
    if (reason) return reason;
    if (!segment.includes("$(") && /\)\s*$/.test(segment) && outer.length) dir = outer.pop();
  }
  return null;
}

function segmentProblem(segment, dir, root) {
  if (!DEVICE.test(segment)) {
    const start = segment.replace(/^\s*(\w+=\S*\s+)*/, "");
    if (ADB.test(segment) && (!ONLY_READS.test(start) || /\$\(|`/.test(segment))) {
      return "Talk to the tablet only through: bash scripts/device-test.sh run <label> -- <command>.";
    }
    // A command handed to another shell is a command too.
    const inner = segment.match(/\b(?:bash|sh|zsh|pwsh|powershell)(?:\.exe)?["']?\s(?:[^"']*\s)?-(?:\w*c|Command)\s+("[^"]*"|'[^']*')/i);
    const reason = inner && segmentsProblem(unquote(inner[1]), dir, root);
    if (reason) return reason;
  }

  for (const [, options, verb, rest] of segment.matchAll(new RegExp(`${GIT}(push|${WRITES})\\b([^)]*)`, "g"))) {
    if (/--(git-dir|work-tree)\b/.test(options)) return "Use git -C <worktree> instead of --git-dir or --work-tree.";
    let where = dir;
    for (const [, to] of options.matchAll(new RegExp(`\\s-C\\s+(${ARG})`, "g"))) where = resolve(where, windowsPath(unquote(to)));

    if (verb === "push") {
      const words = rest.replace(/\d?>\S*(\s*\S+)?/g, "").trim().split(/\s+/).filter(Boolean);
      const [remote, ref, ...more] = words.filter((word) => !/^(-u|--set-upstream|-q|--quiet)$/.test(word));
      if (remote !== "origin" || !BRANCH.test(ref ?? "") || more.length) {
        return "During a run, push only as: git push -u origin HEAD (or your own <type>/<issue>-<slug> branch).";
      }
      if (ref !== "HEAD") continue;
      if (currentBranch(where) === "main") return "This would push main.";
    }
    const top = topLevel(where);
    if (!top || !isIssueWorktree(top, root)) return "Only an issue's worktree may be changed: not the main checkout, nor another session's.";
  }
  return null;
}

const isIssueWorktree = (folder, root) => {
  const [base, path] = [root, folder].map((each) => same(realPath(each)));
  return path.startsWith(`${base}/`) && /^\.claude\/worktrees\/issue-\d+$/.test(path.slice(base.length + 1));
};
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

/** The documents a db_ call writes to, as opposed to the text it writes. */
const writtenPaths = (args) => [args, ...(args.ops ?? []), ...(args.files ?? [])].map(({ path }) => String(path ?? ""));

export function problem(input, root) {
  const { tool_name: tool = "", tool_input: args = {}, cwd = process.cwd() } = input;
  if (/^(Bash|PowerShell)$/.test(tool) && /\brun\.mjs["']?\s+stop\b/.test(args.command ?? "")) {
    // Worker agents share the run's session id; only they have an agent id.
    if (input.agent_id) return "Only the orchestrator ends the run.";
    if (/--force\b/.test(args.command)) return "Only the maintainer may force a run to stop.";
  }
  if (/^(Bash|PowerShell)$/.test(tool)) return commandProblem(args.command ?? "", cwd, root);
  if (/^(Edit|Write|NotebookEdit)$/.test(tool)) return fileProblem(args.file_path ?? args.notebook_path ?? "", cwd, root);
  if (/db_(write|write_files|str_replace)$/.test(tool) && writtenPaths(args).some((path) => /(^|\/)answers(\/|$)/i.test(path))) {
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
      // With a damaged run file nobody knows whose run it is, so the limits hold for everyone.
      if (active.damaged || input.session_id === active.session) {
        try {
          sign("command", { at: Date.now() }, project);
        } catch {
          // a sign of life that cannot be written is no reason to refuse the command
        }
        const reason = problem(input, mainCheckout(project));
        if (reason) deny(active.damaged ? `${reason} (run.json is damaged; the maintainer can clear it with run.mjs stop --force in a terminal.)` : reason);
      }
    }
  } catch (error) {
    // With no run, never get in the way. During one, a guard that cannot decide must say no.
    if (active) deny(`the guard failed (${error.message.split("\n")[0]}).`);
  }
}

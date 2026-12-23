// One issue, one worktree, one branch.
//
//   node scripts/orchestrator/worktree.mjs create <issue> <type> <slug>   # prints the new folder
//   node scripts/orchestrator/worktree.mjs remove <issue>                 # only if clean and merged
//   node scripts/orchestrator/worktree.mjs list
import { copyFileSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { git, mainCheckout, stateDir } from "./lib.mjs";

const cwd = process.cwd();
const root = mainCheckout(cwd);
const records = join(stateDir(cwd), "worktrees");
mkdirSync(records, { recursive: true });

function fail(message) {
  console.error(`worktree: ${message}`);
  process.exit(1);
}
const succeeds = (action) => {
  try {
    action();
    return true;
  } catch {
    return false;
  }
};

function create(issue, type, slug) {
  if (!/^\d+$/.test(issue ?? "")) fail("the issue must be a number");
  if (!/^(feat|fix|docs|refactor|test|chore|build)$/.test(type ?? "")) fail("unknown type; see Commits in CLAUDE.md");
  if (!/^[a-z0-9]+(-[a-z0-9]+)*$/.test(slug ?? "") || slug.length > 40) fail("the slug must be short, lower-case and dashed");
  const branch = `${type}/${issue}-${slug}`;
  const folder = `${root}/.claude/worktrees/issue-${issue}`;
  if (existsSync(folder)) fail(`${folder} already exists`);
  git(cwd, "fetch", "--quiet", "origin");
  for (const ref of [`refs/heads/${branch}`, `refs/remotes/origin/${branch}`]) {
    if (succeeds(() => git(cwd, "rev-parse", "--verify", "--quiet", ref))) fail(`${ref} already exists`);
  }
  git(cwd, "worktree", "add", "--quiet", "--no-track", "-b", branch, folder, "origin/main");
  writeFileSync(join(records, issue), JSON.stringify({ branch, folder }));
  // Gitignored, but the build needs both.
  for (const file of ["local.properties", "app/google-services.json"]) {
    if (!existsSync(`${root}/${file}`)) fail(`created ${folder}, but it cannot build: ${file} is missing from the main checkout`);
    copyFileSync(`${root}/${file}`, `${folder}/${file}`);
  }
  console.log(folder);
}

function remove(issue) {
  const record = join(records, issue ?? "");
  if (!/^\d+$/.test(issue ?? "") || !existsSync(record)) fail(`no worktree of mine for issue ${issue}`);
  const { branch, folder } = JSON.parse(readFileSync(record, "utf8"));
  if (folder !== `${root}/.claude/worktrees/issue-${issue}`) fail(`refusing to delete ${folder}`);
  git(cwd, "fetch", "--quiet", "origin");
  if (existsSync(join(folder, ".git"))) {
    if (git(folder, "status", "--porcelain")) fail(`${folder} has uncommitted work`);
    const actual = git(folder, "branch", "--show-current");
    if (actual !== branch) fail(`${folder} is on ${actual || "no branch"}, not ${branch}`);
  }
  const exists = succeeds(() => git(cwd, "rev-parse", "--verify", "--quiet", `refs/heads/${branch}`));
  if (exists && !succeeds(() => git(cwd, "merge-base", "--is-ancestor", branch, "origin/main"))) {
    fail(`${branch} is not merged into origin/main`);
  }
  // git cannot delete Gradle's long paths on Windows; Node can. The checks above make this safe.
  if (existsSync(folder)) rmSync(folder, { recursive: true, force: true, maxRetries: 3, retryDelay: 500 });
  git(cwd, "worktree", "prune");
  if (exists) git(cwd, "branch", "--quiet", "-D", branch);
  if (succeeds(() => git(cwd, "rev-parse", "--verify", "--quiet", `refs/remotes/origin/${branch}`))) {
    git(cwd, "push", "--quiet", "origin", "--delete", branch);
  }
  rmSync(record);
  console.log(`removed ${folder} and ${branch}`);
}

const [command, ...args] = process.argv.slice(2);
if (command === "create") create(...args);
else if (command === "remove") remove(...args);
else if (command === "list") {
  for (const issue of readdirSync(records)) {
    const { branch, folder } = JSON.parse(readFileSync(join(records, issue), "utf8"));
    console.log(`${issue}\t${branch}\t${folder}`);
  }
} else fail("use create, remove or list");

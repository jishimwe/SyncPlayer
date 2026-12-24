// One issue, one worktree, one branch.
//
//   node scripts/orchestrator/worktree.mjs create <issue> <type> <slug>   # prints the new folder
//   node scripts/orchestrator/worktree.mjs remove <issue>                 # only if clean and merged
//   node scripts/orchestrator/worktree.mjs list
import { copyFileSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { dirname, join, relative } from "node:path";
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
  const record = join(records, issue);
  if (existsSync(record)) fail(`issue ${issue} already has a worktree. Remove it first.`);
  if (existsSync(folder)) fail(`${folder} already exists`);
  // Gitignored, but the build needs both.
  const needed = ["local.properties", "app/google-services.json"];
  for (const file of needed) if (!existsSync(`${root}/${file}`)) fail(`${file} is missing from the main checkout`);
  git(cwd, "fetch", "--quiet", "--prune", "origin");
  for (const ref of [`refs/heads/${branch}`, `refs/remotes/origin/${branch}`]) {
    if (succeeds(() => git(cwd, "rev-parse", "--verify", "--quiet", ref))) fail(`${ref} already exists`);
  }
  // Recorded first, so remove can clean up after a create that was interrupted.
  writeFileSync(record, JSON.stringify({ branch, folder, ready: false }));
  git(cwd, "worktree", "add", "--quiet", "--no-track", "-b", branch, folder, "origin/main");
  for (const file of needed) {
    mkdirSync(dirname(`${folder}/${file}`), { recursive: true });
    copyFileSync(`${root}/${file}`, `${folder}/${file}`);
  }
  writeFileSync(record, JSON.stringify({ branch, folder, ready: true }));
  console.log(folder);
}

function remove(issue) {
  const record = join(records, issue ?? "");
  if (!/^\d+$/.test(issue ?? "") || !existsSync(record)) fail(`no worktree of mine for issue ${issue}`);
  const { branch, folder, ready } = JSON.parse(readFileSync(record, "utf8"));
  if (folder !== `${root}/.claude/worktrees/issue-${issue}`) fail(`refusing to delete ${folder}`);
  if (!/^(\.\.|[A-Za-z]:)/.test(relative(folder, cwd))) fail(`you are inside ${folder}. Run this from ${root}`);
  const remoteRef = `refs/remotes/origin/${branch}`;
  const has = (ref) => succeeds(() => git(cwd, "rev-parse", "--verify", "--quiet", ref));
  const merged = (ref) => succeeds(() => git(cwd, "merge-base", "--is-ancestor", ref, "origin/main"));
  const prune = () => git(cwd, "fetch", "--quiet", "--prune", "origin"); // forgets branches deleted on GitHub
  prune();
  // Nobody was ever given a worktree that create did not finish, so it holds no work.
  if (ready && existsSync(join(folder, ".git"))) {
    if (git(folder, "status", "--porcelain")) fail(`${folder} has uncommitted work`);
    const actual = git(folder, "branch", "--show-current");
    if (actual !== branch) fail(`${folder} is on ${actual || "no branch"}, not ${branch}`);
  }
  const exists = has(`refs/heads/${branch}`);
  if (exists && !merged(`refs/heads/${branch}`)) fail(`${branch} is not merged into origin/main`);
  if (has(remoteRef) && !merged(remoteRef)) fail(`${branch} has commits on GitHub that are not merged into origin/main`);
  // git cannot delete Gradle's long paths on Windows; Node can. The checks above make this safe.
  try {
    // First, so that a removal cut short is not taken for uncommitted work the next time.
    rmSync(join(folder, ".git"), { force: true });
    rmSync(folder, { recursive: true, force: true, maxRetries: 3, retryDelay: 500 });
  } catch (error) {
    if (!["EPERM", "EBUSY", "EACCES", "ENOTEMPTY"].includes(error.code)) throw error;
    fail(`${folder} is in use (${error.code}), usually by a shell or wait.mjs started in it. Everything in it is merged. Move your shell to ${root}, then run remove again.`);
  }
  succeeds(() => git(cwd, "worktree", "unlock", folder)); // git locks it while creating it
  git(cwd, "worktree", "prune");
  if (exists) git(cwd, "branch", "--quiet", "-D", branch);
  if (has(remoteRef)) {
    // The lease refuses if someone pushed since the check above.
    const lease = `--force-with-lease=refs/heads/${branch}:${git(cwd, "rev-parse", remoteRef)}`;
    if (!succeeds(() => git(cwd, "push", "--quiet", lease, "origin", `:refs/heads/${branch}`))) {
      prune();
      if (has(remoteRef)) fail(`could not delete ${branch} on GitHub. Run remove again.`);
    }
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

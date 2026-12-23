// The minimum tier a change can have, from the files it touches. A tier can be raised by judgement,
// never lowered. The table in docs/features/orchestrator/orchestrator-plan.md explains the rules;
// this file is what enforces them.
//
//   node scripts/orchestrator/tiers.mjs                 # this branch against origin/main
//   node scripts/orchestrator/tiers.mjs <base> <head>
import { pathToFileURL } from "node:url";
import { git } from "./lib.mjs";

export const ATTENDED = 4; // only with the maintainer present
export const NEVER = 5; // never by an agent

const main = "app/src/main/java/com/jpishimwe/syncplayer";
// First match wins, so the strictest rules come first.
const RULES = [
  [NEVER, /^\.github\/workflows\/(bump|release|recover-keystore)\.yml$/, "release workflow"],
  [NEVER, /\.(keystore|jks|pem|p12)$/, "signing or key material"],
  [ATTENDED, /^\.claude\//, "agent settings"],
  [ATTENDED, /^scripts\/(orchestrator|hooks|git-hooks|device)\/|^scripts\/(gates|device-test)\.sh$/, "the agent's own limits"],
  [3, new RegExp(`^${main}/data/sync/`), "sync"],
  // SyncModule, SongSyncDao and the like, but not the many names that start with SyncPlayer.
  [3, new RegExp(`^${main}/(?!ui/)(.*/)?[^/]*Sync(?!Player)[^/]*\\.kt$`), "sync"],
  [3, /^(firestore\.rules|firestore\.indexes\.json|firebase\.json)$/, "Firestore rules"],
  [1, new RegExp(`^${main}/ui/.*(ViewModel|UiState)\\.kt$`), "UI state, not visible UI"],
  [2, new RegExp(`^${main}/ui/`), "visible UI"],
  [2, /^app\/src\/[^/]+\/res\//, "resources"],
  [2, /(^|\/)AndroidManifest\.xml$/, "manifest"],
  [2, new RegExp(`^${main}/data/local/(SyncPlayerDatabase|Migration[^/]*)\\.kt$`), "database schema"],
  [2, new RegExp(`^${main}/data/(LibraryReconciler|local/(SongDao|PlaylistDao|ListeningHistoryDao))\\.kt$`), "holds data that sync relies on"],
  [2, /^gradle\/|\.gradle\.kts$|^gradle\.properties$|^gradlew(\.bat)?$|^app\/proguard-rules\.pro$/, "build or dependencies"],
  [2, /^\.github\//, "CI"],
  [2, /^(CLAUDE|AGENTS)\.md$|^docs\/process\.md$|^docs\/features\/orchestrator\//, "working rules"],
  [1, /^app\/src\/(test|androidTest)\//, "tests"],
  [1, new RegExp(`^${main}/`), "app code"],
  [1, /^docs\/|^README\.md$/, "docs"],
  [1, /^scripts\/facts\.sh$/, "facts script"],
];

/** files: paths. read: path -> every version of its text, to spot schema changes outside data/local. */
export function floorFor(files, read = () => "") {
  const reasons = files.map((path) => {
    const [tier, , why] = RULES.find(([, pattern]) => pattern.test(path)) ?? [2, null, "no rule covers this path"];
    const isSchema = tier < 2 && path.startsWith(`${main}/`) && /@(Entity|DatabaseView)\b/.test(read(path));
    return isSchema ? { path, tier: 2, why: "database schema" } : { path, tier, why };
  });
  return { tier: Math.max(1, ...reasons.map((reason) => reason.tier)), reasons };
}

export function changedFiles(cwd, base, head) {
  // Without rename detection, a move counts as both its old and its new path.
  return git(cwd, "diff", "--name-only", "--no-renames", `${base}...${head}`).split("\n").filter(Boolean);
}

export function floorOfDiff(cwd, base, head) {
  const from = git(cwd, "merge-base", base, head);
  const show = (commit, path) => {
    try {
      return git(cwd, "show", `${commit}:${path}`);
    } catch {
      return ""; // added or deleted
    }
  };
  return floorFor(changedFiles(cwd, base, head), (path) => show(from, path) + show(head, path));
}

export const tierName = (tier) =>
  ({ [ATTENDED]: "attended only", [NEVER]: "never by an agent" })[tier] ?? `tier ${tier}`;

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const [base = "origin/main", head = "HEAD"] = process.argv.slice(2);
  const { tier, reasons } = floorOfDiff(process.cwd(), base, head);
  console.log(`minimum: ${tierName(tier)}`);
  for (const { path, why } of reasons.filter((reason) => reason.tier === tier)) console.log(`  ${path} (${why})`);
}

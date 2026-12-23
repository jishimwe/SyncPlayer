#!/usr/bin/env node
// Mints a one-hour GitHub App token, limited to this repository, so agents open PRs as
// syncplayer-bot and the maintainer can approve them. See docs/features/orchestrator/orchestrator-plan.md.
//
//   node scripts/orchestrator/app-token.mjs --check          # verify the setup, print no token
//   GH_TOKEN=$(node scripts/orchestrator/app-token.mjs) gh pr create ...
//
// Reads <home>/.syncplayer-bot/app-id and <home>/.syncplayer-bot/private-key.pem.
// SYNCPLAYER_BOT_DIR overrides the folder. Never commit either file.
import { createSign } from "node:crypto";
import { readFileSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";

const OWNER = "jishimwe";
const REPO = "SyncPlayer";
const NEEDED = {
  contents: "write",
  pull_requests: "write",
  issues: "write",
  actions: "read",
  checks: "read",
  statuses: "read",
};

const check = process.argv.includes("--check");
const dir = process.env.SYNCPLAYER_BOT_DIR || join(homedir(), ".syncplayer-bot");

// Throws rather than calling process.exit(), which crashes Node on Windows while a socket is closing.
class SetupError extends Error {}
process.on("uncaughtException", (error) => {
  console.error(`app-token: ${error instanceof SetupError ? error.message : error.stack}`);
  process.exitCode = 1;
});

function fail(message) {
  throw new SetupError(message);
}

function read(name) {
  try {
    return readFileSync(join(dir, name), "utf8").trim();
  } catch {
    return fail(`cannot read ${join(dir, name)}`);
  }
}

function appJwt() {
  const id = read("app-id");
  if (!/^\d+$/.test(id)) fail("app-id must contain only the numeric App ID");
  const encode = (value) => Buffer.from(JSON.stringify(value)).toString("base64url");
  const now = Math.floor(Date.now() / 1000);
  // Backdated a minute for clock drift; GitHub rejects anything over ten minutes.
  const body = `${encode({ alg: "RS256", typ: "JWT" })}.${encode({ iat: now - 60, exp: now + 480, iss: id })}`;
  const key = read("private-key.pem");
  try {
    return `${body}.${createSign("RSA-SHA256").update(body).sign(key, "base64url")}`;
  } catch {
    return fail("private-key.pem is not a usable private key");
  }
}

async function call(method, path, jwt, body) {
  const response = await fetch(`https://api.github.com${path}`, {
    method,
    headers: {
      Accept: "application/vnd.github+json",
      Authorization: `Bearer ${jwt}`,
      "User-Agent": "app-token-script",
      "X-GitHub-Api-Version": "2022-11-28",
    },
    body: body && JSON.stringify(body),
    signal: AbortSignal.timeout(20_000),
  }).catch((error) => fail(`cannot reach GitHub (${error.message})`));
  const json = await response.json().catch(() => ({}));
  if (!response.ok) fail(`${method} ${path} returned ${response.status}: ${json.message ?? "no message"}`);
  return json;
}

const jwt = appJwt();
const app = await call("GET", "/app", jwt);
const installation = await call("GET", `/repos/${OWNER}/${REPO}/installation`, jwt);

const rank = { read: 1, write: 2, admin: 3 };
const missing = Object.entries(NEEDED).filter(
  ([name, level]) => (rank[installation.permissions[name]] ?? 0) < rank[level],
);
if (missing.length) {
  const list = missing.map(([name, level]) => `${name}: ${level}`).join(", ");
  fail(`${app.slug} is missing permissions (${list}). Add them, then accept them on the installation.`);
}

const grant = await call("POST", `/app/installations/${installation.id}/access_tokens`, jwt, {
  repositories: [REPO],
  permissions: NEEDED,
});

if (check) {
  const list = Object.entries(NEEDED).map(([name, level]) => `${name}: ${level}`).join(", ");
  console.log(`OK: ${app.slug} can act on ${OWNER}/${REPO} (${list}). Token expires ${grant.expires_at}.`);
} else {
  process.stdout.write(grant.token);
}

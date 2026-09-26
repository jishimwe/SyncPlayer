---
type: plan
feature: github-app
status: in-progress
tags:
  - type/plan
  - status/in-progress
  - feature/github-app
---

# GitHub App - Plan

## Context

`bump.yml` pushes a tag to trigger `release.yml`, but GitHub blocks downstream workflow triggers when the push uses the default `GITHUB_TOKEN`. A GitHub App generates a short-lived token that GitHub treats as a real user push, allowing the tag to trigger `release.yml` normally.

## Scope

**Included:**
- GitHub App creation and installation on this repo
- Storing App ID and private key as repo secrets
- Updating `bump.yml` to generate and use the app token for checkout and push

**Excluded:**
- Changes to any other workflow
- Org-level app installation

## Approach

Use `actions/create-github-app-token` to exchange the app credentials for a short-lived token at the start of the job, and pass that token to `actions/checkout`, which persists it for the pushes. This makes the tag push come from the app rather than from `GITHUB_TOKEN`, which GitHub allows to trigger downstream workflows.

**Pinned at `@v3`**, not the `@v1` this plan originally named -- the action is at v3.2.0 as of 2026-09-17. Checked against the tag list rather than assumed, since a wrong major here fails the release, not the build.

## Tasks

### You (manual setup in GitHub UI)

1. Go to **GitHub → Settings → Developer settings → GitHub Apps → New GitHub App**
2. Fill in:
   - **Name**: anything (e.g. `syncplayer-bot`)
   - **Homepage URL**: your repo URL
   - **Webhook**: uncheck "Active" — not needed
3. Under **Repository permissions**, set **Contents** to `Read and write`
4. Under **Where can this GitHub App be installed**, select `Only on this account`
5. Click **Create GitHub App**
6. On the app page, note the **App ID**
7. Scroll to **Private keys** → **Generate a private key** → save the downloaded `.pem` file
8. Click **Install App** → install it on this repo only
9. Go to the repo → **Settings → Secrets and variables → Actions** and add:
   - `APP_ID` — the numeric App ID from step 6
   - `APP_PRIVATE_KEY` — the full contents of the `.pem` file from step 7

### Me (code change)

10. Update `bump.yml` — add token generation step, pass token to checkout and push

## Open questions

None.

## Verification

- Trigger `bump.yml` and confirm `release.yml` starts automatically after the tag is pushed.

## State, 2026-09-26

**Tasks 1–9 appear done; the verification is not.** `gh secret list` shows `APP_ID` and
`APP_PRIVATE_KEY`, created 2026-09-21 ~12:52. `bump.yml` was dispatched 27s later (run
35602276126), but the job **never started**. GitHub refused it on billing: *"recent account
payments have failed or your spending limit needs to be increased"*. Every Actions job since has
failed the same way. So whether the App is installed on this repo with Contents read/write is
still unproven. The Verification step above runs as soon as billing is fixed.

## State, 2026-09-17

**Task 10 (the code) is done; tasks 1-9 (the app itself) are not.** `bump.yml` mints an app token
and hands it to `actions/checkout`, and a first step fails the job outright, before anything is
committed or tagged, if `APP_ID` or `APP_PRIVATE_KEY` is missing. That guard is **verified**: a
dispatch with neither secret set failed in 3s with `Checkout`, `Bump version` and
`Commit, tag, and push` all skipped, and `origin/main` and the tag list both unchanged (run
35252216965, which was still pointed at a PAT secret at the time -- the shape of the guard is the
same).

**Until the app exists, `bump.yml` cannot cut a release at all.** That is deliberate: the failure it
replaces looked like a complete success and produced nothing.

What this plan diagnosed in April is now measured. The default `GITHUB_TOKEN` push really does
swallow the trigger: **`v1.0.0-2` and `v1.0.0-3` are both real tags with no GitHub Release behind
them**, and `v1.1.0-1` (2026-09-17) only produced a signed APK and AAB because the tag was deleted
and re-pushed by hand afterwards. The bump commit is skipped too -- `8462aa9` has no `CI Main` run,
so the version commit never met the gates; the app token fixes that half as well.

A fine-grained PAT was implemented first (`02bd00a`) and then replaced by this, on the reasoning
that a PAT expires *into the release path*: the guard would fire on some future release day and the
renewal would land at the worst moment. The app's token is minted per run, lives an hour, and
belongs to the app rather than to an account.
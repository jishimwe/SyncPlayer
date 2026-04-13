---
type: plan
feature: github-app
status: planned
tags:
  - type/plan
  - status/planned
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

Use `actions/create-github-app-token@v1` to exchange the app credentials for a short-lived token at the start of the job. Pass that token to the `actions/checkout` step and to the `git push` commands. This makes the tag push appear to come from the app (not `GITHUB_TOKEN`), which GitHub allows to trigger downstream workflows.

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

- Trigger `bump.yml` and confirm `release.yml` starts automatically after the tag is pushed
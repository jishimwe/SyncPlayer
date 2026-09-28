---
type: plan
feature: release-automation
status: implemented
tags:
  - type/plan
  - status/implemented
  - feature/release-automation
---

# Release Automation - Plan

> **Implemented.** `.github/workflows/bump.yml` matches this plan's bump rules and dropdown, and
> `versionName` is on the `MAJOR.MINOR.PATCH-HOTFIX` format. The workflow now depends on the
> GitHub App's installation token to push a tag that actually triggers `release.yml` — see
> [[github-app-plan]] — which is why triggering it is still blocked on GitHub billing, not on
> anything in this plan.

## Context

Releasing currently requires manually creating and pushing a git tag. The goal is a single GitHub Actions button that bumps the version, commits, tags, and pushes — triggering the existing `release.yml` to build and publish the signed APK/AAB.

## Scope

**Included:**
- New 4-component version format: `MAJOR.MINOR.PATCH-HOTFIX`
- `workflow_dispatch` workflow with a release type dropdown
- Bumps `versionName` and `versionCode` in `app/build.gradle.kts`
- Commits, tags, and pushes — triggering the existing `release.yml`

**Excluded:**
- Changes to `release.yml`, `ci-main.yml`, or any other existing workflow
- Automatic triggering from commit messages or branch merges

## Approach

A `workflow_dispatch` workflow with a dropdown input (`major` / `feature` / `bugfix` / `hotfix`). On run, it parses the current `versionName`, applies the bump rules, writes back to `build.gradle.kts`, commits as the bot, creates an annotated tag, and pushes both — which triggers `release.yml` automatically.

Bump rules:
- `major`   → `MAJOR+1 . 0 . 0-1`
- `feature` → `MAJOR . MINOR+1 . 0-1`
- `bugfix`  → `MAJOR . MINOR . PATCH+1-1`
- `hotfix`  → `MAJOR . MINOR . PATCH-HOTFIX+1`

## Tasks

1. Change `versionName = "1.0"` to `"1.0.0-1"` in `app/build.gradle.kts`
2. Create `.github/workflows/bump.yml` with the bump + tag logic

## Open questions

- Does `main` have branch protection requiring PRs? If so, the bot push in step 2 will be rejected and you'll need to allow `github-actions[bot]` to bypass the rule in your GitHub repo settings.

## Verification

- Trigger the workflow once with any type and confirm `versionName` and `versionCode` updated correctly in `build.gradle.kts`
- Confirm the tag appears in GitHub and `release.yml` was triggered
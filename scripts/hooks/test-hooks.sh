#!/usr/bin/env bash
# Tests scripts/git-hooks/pre-push and scripts/hooks/branch-guard.mjs in a throwaway repository.
# Touches nothing in this checkout and needs no network.
#
#   bash scripts/hooks/test-hooks.sh
set -u
here=$(cd "$(dirname "$0")" && pwd)
# A Windows path, because Node cannot resolve Git Bash's /tmp.
tmp=$(cd "$(mktemp -d)" && (pwd -W 2>/dev/null || pwd))
trap 'rm -rf "$tmp"' EXIT
pass=0
fail=0

check() { # name, expected, actual
    if [ "$2" = "$3" ]; then pass=$((pass + 1)); else
        fail=$((fail + 1))
        echo "FAIL $1: expected $2, got $3"
    fi
}
push() { git push -q "$@" >/dev/null 2>&1 && echo allow || echo refuse; }
guard() { # command, cwd
    CMD=$1 DIR=$(cd "$2" && (pwd -W 2>/dev/null || pwd)) node -e \
        'console.log(JSON.stringify({cwd:process.env.DIR,tool_input:{command:process.env.CMD}}))' |
        node "$here/branch-guard.mjs" | grep -q '"permissionDecision":"ask"' && echo ask || echo allow
}
green() { mkdir -p build && echo "1 $1 2026-01-01 00:00" >build/gates-last-green.txt; }
head() { git rev-parse --short HEAD; }
commit() { echo "$RANDOM$RANDOM" >>"$1" && git add "$1" && git commit -qm "$1"; }

git init -q --bare "$tmp/remote.git"
git init -q -b main "$tmp/repo"
cd "$tmp/repo" || exit 1
git config user.name test
git config user.email test@example.com
git config commit.gpgsign false
git config core.autocrlf false
git remote add origin "$tmp/remote.git"
echo build/ >.gitignore
mkdir docs
git add .gitignore && git commit -qm init
git push -q origin main
cp -r "$here/../git-hooks" "$tmp/hooks"
git config core.hooksPath "$tmp/hooks"

# --- pre-push
commit a.kt
check "main, gates never ran" refuse "$(push origin main)"
green "$(head)-dirty"
check "main, gates ran on uncommitted code" refuse "$(push origin main)"
green deadbeef
check "main, gates ran on an unknown commit" refuse "$(push origin main)"
green "$(head)"
check "main, gates green on this commit" allow "$(push origin main)"
commit a.kt
check "main, code after the green run" refuse "$(push origin main)"
green "$(head)"
commit docs/x.md
check "main, only docs after the green run" allow "$(push origin main)"
rm -r build
commit docs/x.md
check "main, only docs since the last push" allow "$(push origin main)"
mkdir .design
commit .design/a.html
check "main, only drawings since the last push" allow "$(push origin main)"
git switch -qc feature
commit b.kt
check "another branch, gates never ran" allow "$(push origin feature)"
git worktree add -q -b other "$tmp/other" feature
(cd "$tmp/other" && commit c.kt && green "$(head)")
git switch -q main
git merge -q --no-ff -m merge other
check "main, merge whose branch was green in another worktree" allow "$(push origin main)"
git reset -q --hard HEAD~1
check "main, rewriting history" refuse "$(push --force origin main)"
check "main, deleting it" refuse "$(push origin :main)"
git reset -q --hard origin/main

# --- branch guard
echo x >>a.kt
check "commit -am code on main" ask "$(guard 'git commit -am "x"' .)"
check "unstaged code is not in a plain commit" allow "$(guard 'git commit -m "say -a"' .)"
check "add then commit on main" ask "$(guard 'git add a.kt && git commit -m x' .)"
git add a.kt
check "staged code on main" ask "$(guard 'git commit -m x' .)"
check "from elsewhere with -C" ask "$(guard "git -C '$tmp/repo' commit -m x" "$tmp")"
check "from elsewhere with cd" ask "$(guard "cd '$tmp/repo' && git commit -m x" "$tmp")"
check "new branch in the same command" allow "$(guard 'git switch -c y && git commit -m x' .)"
check "switching to main in the same command" ask "$(guard 'git switch main && git commit -m x' .)"
check "worktree on another branch" allow "$(guard "git -C '$tmp/other' commit -m x" .)"
check "not a commit" allow "$(guard 'git status' .)"
git reset -q --hard
echo x >>docs/x.md
check "docs on main" allow "$(guard 'git commit -am x' .)"
git reset -q --hard
echo x >>.design/a.html
check "drawings on main" allow "$(guard 'git add -A && git commit -m x' .)"
check "bad input lets the command through" 0 "$(echo nonsense | node "$here/branch-guard.mjs" >/dev/null 2>&1; echo $?)"

echo "$pass passed, $fail failed"
[ "$fail" -eq 0 ]

#!/usr/bin/env bash
# Prints the project's volatile facts, computed from source, build output and GitHub,
# so no doc has to carry them by hand. Docs drifted every time they did (CLAUDE.md said
# 586 unit tests when there were 625).
#
#   bash scripts/facts.sh            # everything, including GitHub (needs `gh` auth)
#   bash scripts/facts.sh --offline  # local only, fast enough for a SessionStart hook
set -u
# Runs against the checkout you call it from, so one copy serves every worktree.
cd "$(git rev-parse --show-toplevel 2>/dev/null)" || exit 1
top=$(pwd -W 2>/dev/null || pwd)

offline=0
[ "${1:-}" = "--offline" ] && offline=1

src=app/src/main/java/com/jpishimwe/syncplayer
line_cap=300
# Files allowed over the cap, each decided in CLAUDE.md's "File organization".
cap_exceptions='data/PlayerRepositoryImpl.kt ui/components/PlayerControls.kt ui/navigation/NavGraph.kt ui/components/MiniPlayerSections.kt'

echo "## Project facts ($(date +%F), computed by scripts/facts.sh)"

# --- Git -------------------------------------------------------------------------------
branch=$(git branch --show-current)
echo "- Branch: \`${branch:-detached}\` at \`$(git rev-parse --short HEAD)\`"
if git rev-parse -q --verify origin/main >/dev/null; then
    read -r behind ahead < <(git rev-list --left-right --count origin/main...HEAD)
    echo "- vs origin/main: $ahead ahead, $behind behind (as of last fetch)"
    if git rev-parse -q --verify main >/dev/null; then
        local_behind=$(git rev-list --count main..origin/main)
        [ "$local_behind" -gt 0 ] && echo "- Local \`main\` is $local_behind commits behind origin/main — fast-forward it"
    fi
fi
echo "- Last on origin/main: $(git log -1 --format='`%h` %ad %s' --date=short origin/main 2>/dev/null)"
worktrees=$(git worktree list | awk -v top="$top" 'tolower($1) != tolower(top) {print $3}' | tr -d '[]' | paste -sd ' ' -)
[ -n "$worktrees" ] && echo "- Other worktrees: $worktrees"

# --- Schema ----------------------------------------------------------------------------
schema=$(grep -ho 'version = [0-9]*' "$src"/data/local/*Database*.kt | head -1 | grep -o '[0-9]*')
echo "- Room schema: v$schema"

# --- Tests -----------------------------------------------------------------------------
unit_src=$(grep -r --include='*.kt' -c '@Test' app/src/test 2>/dev/null | awk -F: '{s+=$2} END {print s+0}')
inst_src=$(grep -r --include='*.kt' -c '@Test' app/src/androidTest 2>/dev/null | awk -F: '{s+=$2} END {print s+0}')
echo "- Tests in source: $unit_src unit, $inst_src instrumented (\`@Test\` count)"

results=app/build/test-results/testDebugUnitTest
if ls "$results"/*.xml >/dev/null 2>&1; then
    read -r t s f e < <(grep -h '<testsuite ' "$results"/*.xml |
        sed -E 's/.* tests="([0-9]+)" skipped="([0-9]+)" failures="([0-9]+)" errors="([0-9]+)".*/\1 \2 \3 \4/' |
        awk '{t+=$1; s+=$2; f+=$3; e+=$4} END {print t+0, s+0, f+0, e+0}')
    when=$(date -r "$(ls -t "$results"/*.xml | head -1)" '+%F %H:%M')
    echo "- Last unit run ($when, this checkout): $t tests, $((f + e)) failing, $s skipped"
else
    echo "- Last unit run: none in this checkout"
fi

# --- Line cap --------------------------------------------------------------------------
over=$(find "$src" -name '*.kt' -print0 | xargs -0 wc -l | grep -v ' total$' |
    awk -v cap="$line_cap" '$1 > cap {print $1, $2}' | sort -rn |
    while read -r n f; do
        rel=${f#"$src"/}
        case " $cap_exceptions " in *" $rel "*) continue ;; esac
        printf '%s (%s), ' "$rel" "$n"
    done)
if [ -n "$over" ]; then
    echo "- Over the $line_cap-line cap, no recorded exception: ${over%, }"
else
    echo "- Over the $line_cap-line cap, no recorded exception: none"
fi

[ "$offline" = 1 ] && exit 0

# --- GitHub ----------------------------------------------------------------------------
if ! command -v gh >/dev/null || ! gh auth status >/dev/null 2>&1; then
    echo "- GitHub: skipped (gh not authenticated)"
    exit 0
fi

ci=$(gh run list --workflow 'CI Main' --limit 1 --json conclusion,createdAt,headSha \
    --template '{{range .}}{{.conclusion}} on {{slice .headSha 0 7}}, {{slice .createdAt 0 10}}{{end}}' 2>/dev/null)
echo "- Last CI Main: ${ci:-unknown}"

release=$(gh release list --limit 1 --exclude-drafts --json tagName,publishedAt \
    --template '{{range .}}{{.tagName}} ({{slice .publishedAt 0 10}}){{end}}' 2>/dev/null)
if [ -n "$release" ]; then
    tag=${release%% *}
    since=$(git rev-list --count "$tag"..origin/main 2>/dev/null || echo '?')
    echo "- Latest release: $release — origin/main is $since commits past it"
fi

# Open issues that a code commit on main names: likely fixed and never closed.
# Only fix/feat/refactor/perf subjects count, because plan and docs commits name issues too.
# Some stay open on purpose (code landed, device acceptance owed), so this is a list to check.
code_log=$(git log origin/main --no-merges --format='%h %ad %s' --date=short |
    grep -E '^[0-9a-f]+ [0-9-]+ (fix|feat|refactor|perf)(\(|:)')
lagging=$(gh issue list --state open --limit 300 --json number --jq '.[].number' 2>/dev/null |
    while read -r n; do
        hit=$(printf '%s\n' "$code_log" | grep -E "#$n([^0-9]|$)" | head -1 | cut -d' ' -f1-2)
        [ -n "$hit" ] && printf '#%s (%s), ' "$n" "$hit"
    done)
open_count=$(gh issue list --state open --limit 300 --json number --jq 'length' 2>/dev/null)
echo "- Open issues: ${open_count:-?}"
[ -n "$lagging" ] && echo "- Open, but named by a code commit on origin/main — check whether they are done: ${lagging%, }"
exit 0

#!/usr/bin/env bash
# Runs the four offline gates in one Gradle invocation and prints a short verdict:
# which gates failed, the real unit-test counts from this run's XML, and the change
# since the previous run in this checkout. The full Gradle log goes to build/gates.log.
#
#   bash scripts/gates.sh
#
# Exit code: 0 only if every gate passed.
set -u
cd "$(git rev-parse --show-toplevel 2>/dev/null)" || exit 1

mkdir -p build
log=build/gates.log
last=build/gates-last-green.txt
marker=build/.gates-start
results=app/build/test-results/testDebugUnitTest
gates=(assembleDebug assembleDebugAndroidTest ktlintCheck testDebugUnitTest)

touch "$marker"
start=$(date +%s)
# --continue so one failing gate does not hide the others.
./gradlew.bat "${gates[@]}" --continue --console=plain >"$log" 2>&1
status=$?
secs=$(($(date +%s) - start))

echo "## Gates — $(git branch --show-current) @ $(git rev-parse --short HEAD), ${secs}s"

failed=$(grep -E '^> Task :[^ ]+ FAILED' "$log" | sed -E 's/^> Task (:[^ ]+) FAILED/\1/' | paste -sd ' ' -)
if [ "$status" -eq 0 ]; then
    echo "- All four gates passed: ${gates[*]}"
else
    echo "- FAILED tasks: ${failed:-none reported, see $log}"
fi

# Count only XML written by this run; stale files from an earlier run must not pass for fresh.
fresh=$(find "$results" -name '*.xml' -newer "$marker" 2>/dev/null)
# An UP-TO-DATE test task proves the existing XML still describes these inputs.
if [ -z "$fresh" ] && grep -qE '^> Task :app:testDebugUnitTest (UP-TO-DATE|FROM-CACHE)' "$log"; then
    fresh=$(find "$results" -name '*.xml' 2>/dev/null)
    echo "- testDebugUnitTest was up-to-date: counts are from its previous run of the same inputs"
fi
if [ -n "$fresh" ]; then
    read -r t s f e < <(printf '%s\n' "$fresh" | xargs grep -h '<testsuite ' |
        sed -E 's/.* tests="([0-9]+)" skipped="([0-9]+)" failures="([0-9]+)" errors="([0-9]+)".*/\1 \2 \3 \4/' |
        awk '{t+=$1; s+=$2; f+=$3; e+=$4} END {print t+0, s+0, f+0, e+0}')
    bad=$((f + e))
    line="$t tests, $bad failing, $s skipped"
    if [ -f "$last" ]; then
        prev=$(cut -d' ' -f1 "$last")
        delta=$((t - prev))
        [ "$delta" -ge 0 ] && delta="+$delta"
        line="$line ($delta since the last green run, $(cut -d' ' -f2- "$last"))"
    fi
    echo "- Unit: $line"
    # Only a green run becomes the baseline, so the delta always reads against a known-good count.
    [ "$status" -eq 0 ] && echo "$t $(git rev-parse --short HEAD) $(date '+%F %H:%M')" >"$last"
    if [ "$bad" -gt 0 ]; then
        echo "- Failing tests:"
        printf '%s\n' "$fresh" | xargs grep -l -E '<(failure|error) ' | while read -r x; do
            cls=$(basename "$x" .xml | sed 's/^TEST-//')
            grep -B1 -E '<(failure|error) ' "$x" | grep -o 'testcase name="[^"]*"' |
                sed -E "s/testcase name=\"(.*)\"/  - ${cls##*.}: \1/"
        done | head -30
    fi
else
    echo "- Unit: no fresh results (testDebugUnitTest did not run — a compile gate failed first?)"
fi

if [ "$status" -ne 0 ]; then
    echo "- First errors from $log:"
    grep -E '^e: |^\* What went wrong|Lint error|\.kt:[0-9]+:[0-9]+ ' "$log" | head -15 | sed 's/^/    /'
fi
exit "$status"

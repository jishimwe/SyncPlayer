#!/usr/bin/env bash
# Checks that a minified APK can be debugged later and holds no developer logging:
#
#   1. its dex carries the same map id as the mapping, so this mapping is the one that reads its traces
#   2. its stack traces name that id (`r8-map-id-<id>` is the source file of an obfuscated frame)
#   3. logD really is stripped: the text of chosen logD calls is absent
#   4. the text of a logE call is present, so 3 cannot pass because the search itself is broken
#   5. the text of a logW call is present: warnings are meant to reach release (#206)
#
#   bash scripts/check-release-apk.sh <apk> <mapping.txt>
#
# Needs only bash, unzip and grep, so it runs in Git Bash and on ubuntu-latest. See docs/debugging.md.
set -uo pipefail
export LC_ALL=C

# Text that follows `logD("` or `logE(LogTag.SYNC, "` in the sources. Each must sit in code that release really
# runs: R8 drops the text of an unused function whatever logD does, and the check would prove nothing.
# That is why `pushSongMetadata: ` is not here.
debug_only=('AuthState: SignedIn uid=' 'sync() starting for userId=' "Got image for '")
control='sync() failed'
warning='No colour from the cover'

if [ $# -ne 2 ]; then
    echo "usage: bash scripts/check-release-apk.sh <apk> <mapping.txt>" >&2
    exit 2
fi
apk=$1
mapping=$2
src=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/app/src/main/java
for f in "$apk" "$mapping"; do
    [ -f "$f" ] || { echo "FAIL: no such file: $f" >&2; exit 2; }
done

tmp=$(mktemp -d) || exit 2
trap 'rm -rf "$tmp"' EXIT
dex=$tmp/all.dex
if ! unzip -p "$apk" 'classes*.dex' >"$dex" || [ ! -s "$dex" ]; then
    echo "FAIL: could not read any classes*.dex from $apk" >&2
    exit 2
fi

failed=0
ok() { echo "ok:   $1"; }
fail() { echo "FAIL: $1"; failed=1; }

# The id comes from the mapping's header; R8 writes the same one into the dex.
map_id=$(grep -m1 '^# pg_map_id: ' "$mapping" | tr -d '\r' | cut -d' ' -f3)
if [ -z "$map_id" ]; then
    fail "the mapping has no pg_map_id header"
else
    dex_id=$(grep -aoE '"pg-map-id":"[^"]+"' "$dex" | cut -d'"' -f4 | sort -u | paste -sd ' ' -)
    if [ "$dex_id" = "$map_id" ]; then
        ok "the APK and the mapping have the same map id, $map_id"
    else
        fail "the APK's map id is '${dex_id:-missing}', the mapping's is '$map_id': they are not from the same build"
    fi
    frame_id=$(grep -aoE 'r8-map-id-[0-9a-zA-Z]+' "$dex" | sort -u | paste -sd ' ' -)
    if [ "$frame_id" = "r8-map-id-$map_id" ]; then
        ok "stack traces name their mapping"
    else
        fail "stack traces should carry r8-map-id-$map_id, found '${frame_id:-nothing}' (is -renamesourcefileattribute back?)"
    fi
fi

# in_source <call up to the text> <text>: the text must still be what that call logs, or a reworded
# message would leave this script checking for something nobody writes.
in_source() {
    grep -rqF --include='*.kt' -- "$1\"$2" "$src" && return 0
    fail "no $1\"$2...\") in the sources any more: choose another marker in scripts/check-release-apk.sh"
    return 1
}

for marker in "${debug_only[@]}"; do
    in_source 'logD(' "$marker" || continue
    if grep -qaF -- "$marker" "$dex"; then
        fail "debug-only text is in the APK: '$marker'"
    else
        ok "debug-only text is absent: '$marker'"
    fi
done

if in_source 'logE(LogTag.SYNC, ' "$control"; then
    if grep -qaF -- "$control" "$dex"; then
        ok "error text is present: '$control'"
    else
        fail "error text is missing: '$control', so the absent texts above prove nothing"
    fi
fi

if in_source 'logW(LogTag.IMAGES, ' "$warning"; then
    if grep -qaF -- "$warning" "$dex"; then
        ok "warning text is present: '$warning'"
    else
        fail "warning text is missing: '$warning', so logW is being stripped from release"
    fi
fi

if [ "$failed" -ne 0 ]; then
    echo "Release APK check FAILED: $apk"
    exit 1
fi
echo "Release APK check passed: $apk"

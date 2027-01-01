#!/usr/bin/env bash
# Turns an obfuscated release stack trace back into class, function and line names.
#
#   bash scripts/retrace.sh v1.5.0-1 trace.txt   # a published release; its mapping is downloaded once
#   bash scripts/retrace.sh local trace.txt      # this checkout's last assembleRelease
#
# Needs the Android SDK command-line tools, and `gh` for a release that is not cached yet.
# See docs/debugging.md, which also covers releases published without a mapping.
set -euo pipefail

die() {
    echo "retrace: $*" >&2
    exit 1
}

if [ $# -ne 2 ]; then
    echo "usage: bash scripts/retrace.sh <tag|local> <trace.txt>" >&2
    exit 2
fi
build=$1
trace=$2
[ -f "$trace" ] || die "no such trace file: $trace"
root=$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT

# --- The mapping -----------------------------------------------------------------------
if [ "$build" = local ]; then
    mapping=$root/app/build/outputs/mapping/release/mapping.txt
    [ -f "$mapping" ] || die "no local mapping. Run assembleRelease first, in this checkout: $root"
else
    [[ $build =~ ^v[0-9A-Za-z._-]+$ ]] || die "'$build' is neither 'local' nor a release tag such as v1.5.0-1"
    # Outside the checkout, so that worktrees share it and a clean build keeps it.
    cache=${XDG_CACHE_HOME:-$HOME/.cache}/syncplayer/mappings
    asset=mapping-$build.txt.gz
    if [ ! -f "$cache/$asset" ]; then
        command -v gh >/dev/null || die "$asset is not cached, and downloading it needs the GitHub CLI (gh)"
        # Asked separately, so that "no such release" and "no mapping" are different messages.
        assets=$(cd "$root" && gh release view "$build" --json assets --jq '.assets[].name') ||
            die "could not read release $build from GitHub (its message is above)"
        grep -qxF -- "$asset" <<<"${assets//$'\r'/}" ||
            die "release $build has no $asset. Take the mapping out of its AAB instead:" \
                "docs/debugging.md, \"A release without a mapping\""
        echo "retrace: downloading $asset" >&2
        (cd "$root" && gh release download "$build" --pattern "$asset" --output -) >"$tmp/$asset" ||
            die "the download of $asset failed"
        gzip -t "$tmp/$asset" || die "the downloaded $asset is damaged"
        mkdir -p "$cache"
        mv "$tmp/$asset" "$cache/$asset"
    fi
    mapping=$tmp/mapping.txt
    gzip -dc "$cache/$asset" >"$mapping" || die "$cache/$asset is damaged: delete it and try again"
fi

# --- Is it the right one? --------------------------------------------------------------
# Frames name their mapping since #206. Older traces say `SourceFile`, and cannot be checked.
map_id=$(sed -n '/^# pg_map_id: /{s///;s/\r$//;p;q;}' "$mapping")
if [ -z "$map_id" ]; then
    [ "$build" = local ] || mapping=$cache/$asset
    die "$mapping is empty or not an R8 mapping: delete it and try again"
fi
trace_ids=$(grep -oE 'r8-map-id-[0-9a-zA-Z]+' "$trace" | sort -u | sed 's/^r8-map-id-//' | paste -sd ' ' - || true)
if [ -z "$trace_ids" ]; then
    echo "retrace: the trace names no map id, so nothing proves that it came from '$build'" >&2
elif [ "$trace_ids" != "$map_id" ]; then
    die "wrong mapping: the trace needs map id $trace_ids, and '$build' is $map_id"
fi

# --- The tool --------------------------------------------------------------------------
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}
if [ -z "$sdk" ] && [ -f "$root/local.properties" ]; then
    # Android Studio writes it with escapes: sdk.dir=C\:\\Users\\me\\Android\\Sdk
    sdk=$(sed -n 's/\r$//;s/^sdk\.dir=//p' "$root/local.properties" | sed 's/\\\(.\)/\1/g;s/\\/\//g')
fi
[ -n "$sdk" ] || die "no Android SDK: set ANDROID_HOME, or sdk.dir in local.properties"
for tool in "$sdk/cmdline-tools/latest/bin/retrace.bat" "$sdk/cmdline-tools/latest/bin/retrace"; do
    if [ -f "$tool" ]; then
        "$tool" "$mapping" "$trace"
        exit
    fi
done
die "no retrace in $sdk/cmdline-tools/latest/bin. Install \"Android SDK Command-line Tools (latest)\" from the SDK Manager"

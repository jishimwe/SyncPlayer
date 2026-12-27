#!/usr/bin/env bash
# Tests scripts/device-test.sh against a fake tablet: what it must refuse, and that it always puts
# the app back. Also runs test-drive.sh. Touches no real device.
#
#   bash scripts/device/test-device-test.sh
set -u
here=$(cd "$(dirname "$0")" && pwd)
tmp=$(cd "$(mktemp -d)" && (pwd -W 2>/dev/null || pwd))
trap 'rm -rf "$tmp"' EXIT
pass=0
fail=0
check() { # name, expected, actual
    if [ "$2" = "$3" ]; then pass=$((pass + 1)); else
        fail=$((fail + 1))
        echo "FAIL $1: expected '$2', got '$3'"
        sed 's/^/     | /' "$tmp/out" 2>/dev/null | tail -5
    fi
}

git init -q "$tmp/repo" && cd "$tmp/repo" || exit 1
git config syncplayer.testDevice TAB1
git config syncplayer.testDeviceModel SM-TAB
export ADB="$here/fake-adb.sh" DEVICE_BACKUPS="$tmp/backups" FAKE="$tmp/tablet"
state="$tmp/repo/.git/orchestrator"

library() { # song count
    python - "$FAKE/app/databases/syncplayer.db" "$1" <<'PY'
import sqlite3, sys
db = sqlite3.connect(sys.argv[1])
for table in ("songs", "playlists", "listening_history"):
    db.execute(f"CREATE TABLE {table} (id INTEGER)")
db.executemany("INSERT INTO songs VALUES (?)", [(n,) for n in range(int(sys.argv[2]))])
db.commit()
PY
}
reset() {
    rm -rf "$FAKE" "$state" "$tmp/backups"
    mkdir -p "$FAKE/app/databases" "$FAKE/app/shared_prefs" "$FAKE/app/files/datastore" "$FAKE/tmp"
    printf 'TAB1\tdevice\n' >"$FAKE/devices"
    echo SM-TAB >"$FAKE/model"
    echo 80 >"$FAKE/battery"
    echo false >"$FAKE/locked"
    echo 1 >"$FAKE/wifi"
    : >"$FAKE/size"
    echo 300 >"$FAKE/density"
    echo 1.15 >"$FAKE/font_scale"
    echo 1 >"$FAKE/accelerometer_rotation" # user_rotation was never set
    echo original-apk >"$FAKE/installed.apk"
    library 5
    printf 'a\r\nb\0c' >"$FAKE/app/shared_prefs/auth%5B1%5D.xml"
    echo settings >"$FAKE/app/files/datastore/app_state.pb"
    before=$(snapshot)
}
snapshot() { (cd "$FAKE" && find app -type f -exec sha256sum {} + | sort -k2; cat installed.apk wifi size density font_scale accelerometer_rotation; ls user_rotation 2>/dev/null); }
dt() { bash "$here/../device-test.sh" "$@" >"$tmp/out" 2>&1; echo $?; }
intact() { [ "$(snapshot)" = "$before" ] && echo yes || echo no; }
said() { grep -q "$1" "$tmp/out" && echo yes || echo no; }
cat >"$tmp/wreck.sh" <<'JOB'
echo "wifi=$(cat "$FAKE/wifi") serial=$ANDROID_SERIAL" >"$FAKE/seen"
rm "$FAKE/app/databases/syncplayer.db"
echo junk >"$FAKE/app/shared_prefs/new.xml"
echo branch-apk >"$FAKE/installed.apk"
touch "$FAKE/test.apk"
for change in "wm size 320x640" "wm density 160" "settings put system font_scale 2.0" \
    "settings put system user_rotation 1" "settings put system accelerometer_rotation 0"; do
    bash "$ADB" -s TAB1 shell "$change"
done
exit "${1:-0}"
JOB
refuses() { # name, expected message, args...
    local name=$1 message=$2
    shift 2
    check "$name: exit code" 1 "$(dt "$@")"
    check "$name: reason" yes "$(said "$message")"
    check "$name: job never ran" no "$([ -f "$FAKE/seen" ] && echo yes || echo no)"
    check "$name: tablet untouched" yes "$(intact)"
}
job=(run job -- bash "$tmp/wreck.sh")

group_refusals() {
    reset; printf 'PHONE\tdevice\n' >"$FAKE/devices"; refuses "only the phone" "not connected" "${job[@]}"
    reset; printf 'PHONE\tdevice\n' >>"$FAKE/devices"; refuses "phone and tablet" "another device" "${job[@]}"
    reset; printf 'TAB1\tunauthorized\n' >"$FAKE/devices"; refuses "unauthorised" "not connected" "${job[@]}"
    reset; echo SM-PHONE >"$FAKE/model"; refuses "wrong model" "not the configured" "${job[@]}"
    reset; echo 9 >"$FAKE/battery"; refuses "low battery" "battery is at 9" "${job[@]}"
    reset; echo true >"$FAKE/locked"; refuses "locked screen" "tablet is locked" "${job[@]}"
    reset; touch "$FAKE/release-build"; refuses "release build" "not debuggable" "${job[@]}"
    reset; rm "$FAKE/installed.apk"; before=$(snapshot 2>/dev/null); refuses "app missing" "not installed" "${job[@]}"
    reset; rm "$FAKE/app/databases/syncplayer.db"; library 0; before=$(snapshot); refuses "empty library" "no songs" "${job[@]}"
    reset; rm -r "$FAKE/app"/*; before=$(snapshot); refuses "no data" "backup is empty" "${job[@]}"
    reset; echo garbage >"$FAKE/app/databases/syncplayer.db"; before=$(snapshot); refuses "damaged database" "unreadable\|damaged" "${job[@]}"
    reset; touch "$FAKE/wifi-stuck"; refuses "network will not go off" "still online" "${job[@]}"
    reset; touch "$FAKE/wm-unreadable"; refuses "screen cannot be read" "could not read the screen" "${job[@]}"
}
group_restores() {
    reset
    check "good job" 0 "$(dt "${job[@]}")"
    check "good job: ran offline on the tablet" "wifi=0 serial=TAB1" "$(cat "$FAKE/seen")"
    check "good job: everything back" yes "$(intact)"
    check "good job: only granted permissions" android.permission.READ_MEDIA_AUDIO "$(cat "$FAKE/grants")"
    check "good job: test APK removed" no "$([ -e "$FAKE/test.apk" ] && echo yes || echo no)"
    check "good job: lock freed" no "$([ -e "$state/device.lock" ] && echo yes || echo no)"
    reset
    check "failed job" 1 "$(dt run job -- bash "$tmp/wreck.sh" 7)"
    check "failed job: everything back" yes "$(intact)"
    reset
    check "job uninstalls the app" 0 "$(dt run job -- bash "$ADB" -s TAB1 uninstall x)"
    check "job uninstalls the app: everything back" yes "$(intact)"
    reset
    check "tablet unplugged mid-job" 3 "$(dt run job -- bash -c "bash '$tmp/wreck.sh'; touch '$FAKE/unplugged'")"
    check "tablet unplugged: says so" yes "$(said 'TABLET NOT RESTORED')"
    rm "$FAKE/unplugged"
    check "recover after replugging" 0 "$(dt recover)"
    check "recover: everything back" yes "$(intact)"
    reset
    touch "$FAKE/restore-fails-silently"
    check "restore fails silently" 3 "$(dt "${job[@]}")"
    check "restore fails silently: noticed" yes "$(said 'does not match the backup')"
    check "restore fails silently: stays offline" 0 "$(cat "$FAKE/wifi")"
}
group_settings() {
    reset
    check "screen stays changed" 3 "$(dt run job -- bash -c "bash '$tmp/wreck.sh'; touch '$FAKE/screen-stuck'")"
    check "screen stays changed: says so" yes "$(said 'the screen size, text size or rotation')"
    check "screen stays changed: back online" 1 "$(cat "$FAKE/wifi")"
    check "screen stays changed: data is not called lost" no "$(said 'TABLET NOT RESTORED')"
    echo "a later play" >"$FAKE/app/files/later"
    check "screen still stuck: next job refused" 3 "$(dt run other -- touch "$FAKE/ran")"
    check "screen still stuck: check says so" 1 "$(dt check)"
    check "screen still stuck: job never ran" no "$([ -e "$FAKE/ran" ] && echo yes || echo no)"
    check "screen still stuck: newer data kept" "a later play" "$(cat "$FAKE/app/files/later" 2>&1)"
    rm "$FAKE/screen-stuck"
    check "screen: recover" 0 "$(dt recover)"
    check "screen: newer data still kept" "a later play" "$(cat "$FAKE/app/files/later" 2>&1)"
    rm "$FAKE/app/files/later"
    check "screen: everything back" yes "$(intact)"
    reset
    dt backup old >/dev/null
    sed -i -E '/^(size|density|font|rotation|autorotate)=/d' "$tmp"/backups/*/settings
    check "backup without screen settings" 0 "$(dt restore "$tmp"/backups/*)"
    check "backup without screen settings: nothing changed" yes "$(intact)"
    reset
    dt backup old >/dev/null
    old=$(echo "$tmp"/backups/*)
    sed -i -E '/^(size|density|font|rotation|autorotate)=/d' "$old/settings"
    check "old backup after a killed job: job" 3 "$(dt run job -- bash -c "bash '$tmp/wreck.sh'; touch '$FAKE/unplugged'")"
    rm "$FAKE/unplugged"
    check "old backup after a killed job: restore" 0 "$(dt restore "$old")"
    check "old backup after a killed job: screen back too" yes "$(intact)"
    reset
    touch "$FAKE/wifi-stays-off"
    check "Wi-Fi stays off" 3 "$(dt "${job[@]}")"
    check "Wi-Fi stays off: says so" yes "$(said 'Wi-Fi does not come on')"
    rm "$FAKE/wifi-stays-off"
    touch "$FAKE/wifi-unreadable"
    check "Wi-Fi cannot be read" 3 "$(dt recover)"
    rm "$FAKE/wifi-unreadable"
    check "Wi-Fi stays off: recover" 0 "$(dt recover)"
    check "Wi-Fi stays off: everything back" yes "$(intact)"
    reset
    rm() { [[ "$*" != *device.pending ]] && command rm "$@"; } # as when another program holds the file open
    export -f rm
    check "owed backup cannot be cleared" 3 "$(dt "${job[@]}")"
    check "owed backup cannot be cleared: stays offline" 0 "$(cat "$FAKE/wifi")"
    unset -f rm
    check "owed backup cannot be cleared: recover" 0 "$(dt recover)"
    check "owed backup cannot be cleared: everything back" yes "$(intact)"
}
group_manual() {
    reset
    dt backup manual >/dev/null
    bash "$tmp/wreck.sh"
    check "manual restore" 0 "$(dt restore "$tmp"/backups/*)"
    check "manual restore: everything back" yes "$(intact)"
    touch "$FAKE/vpn"
    check "manual restore cannot go offline" 1 "$(dt restore "$tmp"/backups/*)"
    check "manual restore cannot go offline: everything back" yes "$(intact)"
    check "manual restore cannot go offline: does not claim a restore" no "$(said 'tablet restored')"
    check "manual restore cannot go offline: says so" yes "$(said 'was NOT put back')"
    bash "$here/../device-test.sh" restore "$tmp"/backups/* >/dev/null 2>&1 &
    pid=$!
    for _ in $(seq 100); do [ "$(cat "$FAKE/wifi")" = 0 ] && break; sleep 0.1; done
    kill -9 "$pid" 2>/dev/null
    wait "$pid" 2>/dev/null
    rm "$FAKE/vpn"
    check "manual restore killed while going offline: Wi-Fi is off" 0 "$(cat "$FAKE/wifi")"
    check "manual restore killed while going offline: check says so" 1 "$(dt check)"
    check "manual restore killed while going offline: recover" 0 "$(dt recover)"
    check "manual restore killed while going offline: everything back" yes "$(intact)"
    touch "$FAKE/wifi-unreadable"
    check "manual restore, Wi-Fi unreadable" 1 "$(dt restore "$tmp"/backups/*)"
    rm "$FAKE/wifi-unreadable"
    check "manual restore, Wi-Fi unreadable: tablet untouched" yes "$(intact)"
    touch "$FAKE/screen-stuck"
    echo 200 >"$FAKE/density"
    check "manual restore, screen stuck" 3 "$(dt restore "$tmp"/backups/*)"
    rm "$FAKE/screen-stuck"
    check "manual restore, screen stuck: data not called missing" no "$(said 'was NOT put back')"
    check "manual restore, screen stuck: recover" 0 "$(dt recover)"
    check "manual restore, screen stuck: everything back" yes "$(intact)"
    good=$(echo "$tmp"/backups/*)
    check "owed backup lost: job" 3 "$(dt run lost -- bash -c "bash '$tmp/wreck.sh'; touch '$FAKE/unplugged'")"
    rm "$FAKE/unplugged"
    rm -r "$tmp"/backups/*-lost-*
    check "owed backup lost: recover cannot" 3 "$(dt recover)"
    check "owed backup lost: another backup" 0 "$(dt restore "$good")"
    check "owed backup lost: everything back" yes "$(intact)"
    touch "$FAKE/restore-fails-silently"
    check "manual restore fails" 3 "$(dt restore "$tmp"/backups/*)"
    check "manual restore fails: stays offline" 0 "$(cat "$FAKE/wifi")"
    check "manual restore fails: check says so" 1 "$(dt check)"
    rm "$FAKE/restore-fails-silently"
    check "manual restore fails: recover" 0 "$(dt recover)"
    check "manual restore fails: everything back" yes "$(intact)"
    printf x >>"$(echo "$tmp"/backups/*/manifest.sha256)"
    before=$(snapshot)
    check "tampered backup" 3 "$(dt restore "$tmp"/backups/*)"
    check "tampered backup: tablet untouched" yes "$(intact)"
}
group_locks() {
    reset
    # Killed outright mid-job: no cleanup runs, so the next job must do it.
    bash "$here/../device-test.sh" run killed -- bash -c "bash '$tmp/wreck.sh'; touch '$FAKE/started'; sleep 30" >/dev/null 2>&1 &
    pid=$!
    for _ in $(seq 100); do [ -f "$FAKE/started" ] && break; sleep 0.2; done
    check "second job while one runs" 75 "$(dt run other -- true)"
    check "second job: names the owner" yes "$(said 'busy: killed')"
    check "check while a job runs" 0 "$(dt check)"
    kill -9 "$pid" 2>/dev/null
    wait "$pid" 2>/dev/null
    check "killed job left a mess" no "$(intact)"
    check "check while a restore is owed" 1 "$(dt check)"
    check "check: says how to restore" yes "$(said 'device-test.sh recover')"
    check "next job after a kill" 0 "$(dt run after -- bash -c "sha256sum '$FAKE/app/databases/syncplayer.db' >'$FAKE/db-seen'")"
    check "next job saw the real data" yes "$(grep -qF "$(cut -d' ' -f1 "$FAKE/db-seen")" <<<"$before" && echo yes || echo no)"
    check "after a kill: everything back" yes "$(intact)"
    reset
    for n in 1 2 3; do
        DEVICE_WAIT=60 bash "$here/../device-test.sh" run "q$n" -- bash -c "echo in >>'$FAKE/order'; sleep 1; echo out >>'$FAKE/order'" >"$tmp/q$n" 2>&1 &
    done
    wait
    check "three queued jobs never overlap" "in out in out in out" "$(paste -sd' ' "$FAKE/order")"
    check "queued jobs: everything back" yes "$(intact)"
}

. "$here/test-drive.sh" # group_drive: the step list in drive.py

if [ $# -gt 0 ]; then
    "group_$1"
    echo "$1: $pass passed, $fail failed"
    [ "$fail" -eq 0 ]
    exit
fi
# Each group has its own fake tablet and repository, so they can run side by side.
status=0
for group in refusals restores settings manual locks drive; do bash "$here/test-device-test.sh" "$group" & pids="${pids:-} $!"; done
for pid in $pids; do wait "$pid" || status=1; done
exit "$status"

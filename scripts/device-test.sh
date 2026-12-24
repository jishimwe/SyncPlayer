#!/usr/bin/env bash
# Runs a job on the test tablet and puts the app back exactly as it was: same APK, data,
# permissions, network and screen settings. Refuses any other device. See docs/features/orchestrator/orchestrator-plan.md.
#
#   bash scripts/device-test.sh check                  # is the tablet usable? changes nothing
#   bash scripts/device-test.sh backup [label]         # verified backup only (stops the app)
#   bash scripts/device-test.sh run [label]            # the instrumented suite
#   bash scripts/device-test.sh run <label> -- <cmd>   # any other job; ANDROID_SERIAL is set for it
#   bash scripts/device-test.sh restore <folder>       # put a backup back
#   bash scripts/device-test.sh recover                # finish a restore that was cut off
#
# One job at a time across all worktrees. DEVICE_WAIT=<seconds> queues instead of giving up.
# Set up once:  git config syncplayer.testDevice <serial>; git config syncplayer.testDeviceModel <model>
# Exit codes: 0 fine, 1 refused or the job failed, 3 the tablet was NOT restored, 75 tablet busy.
set -u
export MSYS_NO_PATHCONV=1
here=$(cd "$(dirname "$0")" && (pwd -W 2>/dev/null || pwd))
cd "$(git rev-parse --show-toplevel)" || exit 1

pkg=com.jpishimwe.syncplayer
dirs="databases shared_prefs files no_backup"
adb=${ADB:-${LOCALAPPDATA:-}/Android/Sdk/platform-tools/adb.exe}
backups=${DEVICE_BACKUPS:-${USERPROFILE:-$HOME}/SyncPlayer-backups}
backups=${backups//\\//}
serial=$(git config syncplayer.testDevice)
model=$(git config syncplayer.testDeviceModel)
state=$(cd "$(git rev-parse --git-common-dir)" && (pwd -W 2>/dev/null || pwd))/orchestrator
lock=$state/device.lock
# The backup still owed to the tablet. Outside the lock, so freeing a dead lock cannot lose it.
pending=$state/device.pending
# The network and screen settings still owed once the data is back. Separate, so that finishing them
# later never puts old data over what the app has saved since.
owed=$state/device.settings
holding=0
asked= # the folder a manual restore still has to put back
screen_keys='^(size|density|font|rotation|autorotate)='

say() { echo "device-test: $*"; }
die() { say "$*" >&2; exit 1; }
dev() { "$adb" -s "$serial" "$@" </dev/null; }
sh_() { dev shell "$@" | tr -d '\r'; }
installed() { sh_ pm path --user 0 "$1" | grep -q '^package:'; }
override() { # size or density; "reset" when there is none, nothing when it could not be read
    sh_ wm "$1" | awk -F': ' '/^Physical/ {seen = 1} /^Override/ {value = $2} END {if (seen) print value ? value : "reset"}'
}
screen() { # what a job may change to imitate another device
    echo "size=$(override size)"
    echo "density=$(override density)"
    echo "font=$(sh_ settings get system font_scale)"
    echo "rotation=$(sh_ settings get system user_rotation)"
    echo "autorotate=$(sh_ settings get system accelerometer_rotation)"
}
put_system() { # name, value; "null" means it was never set
    if [ "$2" = null ]; then sh_ settings delete system "$1" >/dev/null; else sh_ settings put system "$1" "$2"; fi
}
restore_screen() { # settings file
    local key value
    grep -q '^size=' "$1" || return 0 # a backup from before this was recorded
    while IFS='=' read -r key value; do
        case $key in
            size | density) sh_ wm "$key" "$value" ;;
            font) put_system font_scale "$value" ;;
            rotation) put_system user_rotation "$value" ;;
            autorotate) put_system accelerometer_rotation "$value" ;;
        esac
    done <"$1"
    diff <(screen) <(grep -E "$screen_keys" "$1") >/dev/null
}
hashes() { # only the folders that exist
    local d present=
    for d in $dirs; do sh_ "run-as $pkg ls -d $d" 2>/dev/null | grep -qx "$d" && present="$present $d"; done
    [ -n "$present" ] && sh_ "run-as $pkg find$present -type f -exec sha256sum {} +" | sort -k2
}

check_device() {
    [ -n "$serial" ] && [ -n "$model" ] || die "no test tablet configured; see the top of this script."
    "$adb" devices </dev/null | tr -d '\r' | grep -qx "$serial"$'\t'device || die "the test tablet ($serial) is not connected and authorised."
    # Gradle and stray adb calls can reach every device, so the phone must not be there at all.
    [ "$("$adb" devices </dev/null | grep -c $'\t')" -eq 1 ] || die "another device is connected. Unplug it: only the tablet may be used."
    local actual level free
    actual=$(sh_ getprop ro.product.model)
    [ "$actual" = "$model" ] || die "$serial is a $actual, not the configured $model."
    level=$(sh_ dumpsys battery | sed -n 's/^ *level: *//p' | head -1)
    [ "${level:-0}" -ge 20 ] || die "tablet battery is at ${level:-unknown}%; it needs 20%."
    free=$(sh_ df -k /data | awk 'NR==2 {print int($4 / 1048576)}')
    [ "${free:-0}" -ge 2 ] || die "tablet has ${free:-unknown} GB free; it needs 2."
}

check_app() {
    installed "$pkg" || die "SyncPlayer is not installed on the tablet, so there is nothing to protect. Install it first."
    sh_ "run-as $pkg id" 2>&1 | grep -q '^uid=' || die "the installed build is not debuggable, so its data cannot be backed up."
}

lock_alive() {
    local pid
    pid=$(cat "$lock/pid" 2>/dev/null) || return 1
    kill -0 "$pid" 2>/dev/null && tr '\0' ' ' <"/proc/$pid/cmdline" 2>/dev/null | grep -q device-test
}

# Frees a lock whose owner died. The inner lock stops two waiters both doing it, where the slower
# one would delete the faster one's new lock.
clear_dead_lock() {
    lock_alive && return
    mkdir "$lock.clearing" 2>/dev/null || return
    # Twice, because a brand-new lock has no pid for a moment.
    if ! lock_alive && sleep 2 && ! lock_alive; then
        rm -rf "$lock"
        say "the previous job ended without freeing the tablet."
    fi
    rmdir "$lock.clearing"
}

take_lock() {
    local start=$SECONDS
    mkdir -p "$state"
    until mkdir "$lock" 2>/dev/null; do
        clear_dead_lock
        mkdir "$lock" 2>/dev/null && break
        if [ $((SECONDS - start)) -ge "${DEVICE_WAIT:-0}" ]; then
            say "the tablet is busy: $(cat "$lock/job" 2>/dev/null)" >&2
            exit 75
        fi
        sleep 3
    done
    echo $$ >"$lock/pid"
    echo "$1 (from $PWD, since $(date '+%F %H:%M'))" >"$lock/job"
    holding=1
}

save_settings() { # file
    {
        echo "wifi=$(sh_ settings get global wifi_on)"
        echo "data=$(sh_ settings get global mobile_data)"
        echo "awake=$(sh_ settings get global stay_on_while_plugged_in)"
        screen
    } >"$1" || die "cannot write $1."
    grep -qE "$screen_keys\$|^wifi=\$" "$1" && die "could not read the screen settings or Wi-Fi; not continuing."
}

backup() { # label; sets $dest
    local tries=0 path n=0
    dest=$backups/$(date +%F-%H%M%S)-$1-$$
    mkdir -p "$dest/apk" || die "cannot create $dest"
    sh_ am force-stop "$pkg"
    hashes >"$dest/manifest.sha256"
    # exec-out keeps the bytes intact; shell would translate line endings.
    local present
    present=$(cut -c67- "$dest/manifest.sha256" | sed 's|^\./||; s|/.*||' | sort -u | tr '\n' ' ')
    [ -n "$present" ] || die "backup is empty; not continuing."
    dev exec-out "run-as $pkg tar -cf - $present" >"$dest/data.tar"
    python "$here/device/check_backup.py" "$dest" || die "backup failed its check; not continuing."
    while IFS= read -r path; do
        dev pull "${path#package:}" "$dest/apk/$n.apk" >/dev/null || die "could not copy the installed APK."
        n=$((n + 1))
    done < <(sh_ pm path --user 0 "$pkg")
    [ -s "$dest/apk/0.apk" ] || die "could not copy the installed APK."
    sh_ dumpsys package "$pkg" | awk '/^    User /{u = /User 0:/} u && /runtime permissions:/{r = 1; next} u && r && /granted=/{if (/granted=true/) {sub(/:.*/, ""); gsub(/ /, ""); print} next} {r = 0}' >"$dest/permissions"
    save_settings "$dest/settings"
    say "backed up to $dest"
}

usable() { # is this folder a complete, undamaged backup?
    [ -f "$1/data.tar" ] && [ -s "$1/apk/0.apk" ] || { say "$1 is not a complete backup." >&2; return 1; }
    python "$here/device/check_backup.py" "$1"
}

restore() { # folder; returns non-zero if anything is not as it was
    local from=$1 perm
    usable "$from" || return 1
    sh_ am force-stop "$pkg"
    # The original APK, not a rebuild: another branch may have a different database version.
    if ! dev install-multiple -r -d -t --user 0 "$from"/apk/*.apk >/dev/null 2>&1; then
        say "the original APK will not install over the current one; reinstalling."
        dev uninstall --user 0 "$pkg" >/dev/null 2>&1
        dev install-multiple -t --user 0 "$from"/apk/*.apk >/dev/null || { say "cannot reinstall the app." >&2; return 1; }
    fi
    # The instrumented run leaves its test APK behind, because the app is kept installed.
    installed "$pkg.test" && dev uninstall --user 0 "$pkg.test" >/dev/null 2>&1
    dev push "$from/data.tar" /data/local/tmp/syncplayer-restore.tar >/dev/null || return 1
    sh_ am force-stop "$pkg"
    sh_ "run-as $pkg rm -rf $dirs"
    sh_ "run-as $pkg tar -xf /data/local/tmp/syncplayer-restore.tar"
    sh_ rm -f /data/local/tmp/syncplayer-restore.tar
    while IFS= read -r perm; do [ -n "$perm" ] && sh_ pm grant --user 0 "$pkg" "$perm"; done <"$from/permissions"
    if ! diff <(hashes) "$from/manifest.sha256" >/dev/null; then
        say "the data on the tablet does not match the backup." >&2
        return 1
    fi
    # An older backup does not know the screen settings, so keep the ones already owed.
    { cat "$from/settings" && { grep -q '^size=' "$from/settings" || grep -sE "$screen_keys" "$owed" || true; }; } >"$owed.new" || return 1
    mv -f "$owed.new" "$owed" || return 1
    # If this fails the backup would be put back again later, over newer data. Stay offline instead.
    rm -f "$pending" || { say "cannot delete $pending." >&2; return 1; }
    asked=
    restore_settings || return 1
    say "tablet restored and checked."
}

# Only after the data: nothing may sync until the real data is back.
restore_settings() {
    local wifi data awake tries=0
    wifi=$(sed -n 's/^wifi=//p' "$owed")
    data=$(sed -n 's/^data=//p' "$owed")
    awake=$(sed -n 's/^awake=//p' "$owed")
    [ "$wifi" = 0 ] || sh_ svc wifi enable
    [ "$data" = 1 ] && sh_ svc data enable 2>/dev/null
    case $awake in '' | null) ;; *) sh_ settings put global stay_on_while_plugged_in "$awake" ;; esac
    until [ "$wifi" = 0 ] || [[ "$(sh_ settings get global wifi_on)" =~ ^[1-9] ]]; do
        if [ $((tries += 1)) -gt 5 ]; then
            say "the app and its data are back, but Wi-Fi does not come on." >&2
            say "Fix the cause, then run: bash scripts/device-test.sh recover" >&2
            return 1
        fi
        sleep 1
    done
    if ! restore_screen "$owed"; then
        say "the app and its data are back, but the screen size, text size or rotation is not as it was." >&2
        say "Fix the cause, then run: bash scripts/device-test.sh recover" >&2
        return 1
    fi
    rm -f "$owed"
    say "the network and screen settings are back."
}

finish() {
    local code=$?
    trap - EXIT INT TERM HUP
    [ "$holding" -eq 1 ] || exit "$code"
    if [ -f "$pending" ]; then
        if ! restore "$(cat "$pending")"; then
            if [ -f "$pending" ]; then
                say "TABLET NOT RESTORED. Backup: $(cat "$pending")" >&2
                say "Fix the cause, then run: bash scripts/device-test.sh recover" >&2
            fi
            code=3
        fi
    elif [ -f "$owed" ]; then
        restore_settings || code=3
        [ -z "$asked" ] || say "$asked was NOT put back." >&2
    fi
    rm -rf "$lock"
    exit "$code"
}

settle_pending() {
    if [ -f "$pending" ]; then
        say "finishing the restore of $(cat "$pending")"
        restore "$(cat "$pending")" || exit 3
    elif [ -f "$owed" ]; then
        say "putting the network and screen settings back"
        restore_settings || exit 3
    fi
}

offline() {
    sh_ svc wifi disable
    sh_ svc data disable 2>/dev/null # a Wi-Fi tablet has no phone service
    local i
    for i in 1 2 3 4 5 6 7 8 9 10; do
        # No default route means nothing can reach Firestore.
        [ -z "$(sh_ ip route show table all | grep '^default' | grep -v 'dev dummy')" ] && return 0
        sleep 1
    done
    die "the tablet is still online; a test build could write to the real account."
}

instrumented() {
    local log=build/device-test.log marker=build/.device-test-start status
    mkdir -p build
    touch "$marker"
    # Without the property Gradle uninstalls the app, which also loses its widgets and sign-in.
    ./gradlew.bat :app:connectedDebugAndroidTest --console=plain \
        -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true >"$log" 2>&1
    status=$?
    find app/build/outputs/androidTest-results -name '*.xml' -newer "$marker" -print0 2>/dev/null |
        xargs -0 -r python "$here/device/count_results.py" || status=1
    [ "$status" -eq 0 ] || say "the suite failed; full log in $log"
    return "$status"
}

cmd=${1:-}
[ $# -gt 0 ] && shift
trap finish EXIT
trap 'exit 130' INT TERM HUP
case $cmd in
    check)
        check_device
        # A running job also owes a restore, but it will do that itself.
        { [ -f "$pending" ] || [ -f "$owed" ]; } && ! lock_alive && die "a killed job left the tablet unrestored. Run: bash scripts/device-test.sh recover"
        check_app
        say "$model ($serial) is ready."
        ;;
    backup)
        check_device
        take_lock "backup ${1:-manual}"
        settle_pending
        check_app
        backup "${1:-manual}"
        ;;
    restore)
        [ -d "${1:-}" ] || die "which backup folder?"
        check_device
        take_lock "restore $1"
        folder=$(cd "$1" && (pwd -W 2>/dev/null || pwd))
        asked=$folder
        usable "$folder" || exit 3
        # Owed from before the first change, so a failure or a kill is reported by check and ended by recover.
        if [ ! -f "$owed" ]; then
            if [ -f "$pending" ]; then
                # That backup may be gone, and this restore is then the only way out.
                cp "$(cat "$pending")/settings" "$owed.new" 2>/dev/null || cp "$folder/settings" "$owed.new" || die "cannot read the backup's settings."
            else
                save_settings "$owed.new"
            fi
            mv -f "$owed.new" "$owed" || die "cannot write $owed."
        fi
        offline
        echo "$folder" >"$pending" || die "cannot write $pending."
        restore "$folder" || exit 3
        ;;
    recover)
        check_device
        take_lock recover
        settle_pending
        say "nothing left to restore."
        ;;
    run)
        label=${1:-instrumented}
        [ $# -gt 0 ] && shift
        [ "${1:-}" = -- ] && shift
        [[ "$label" =~ ^[A-Za-z0-9._-]+$ ]] || die "a label may only use letters, digits, dot, dash and underscore."
        check_device
        if [ $# -eq 0 ]; then
            # Compile first, so a broken build never costs tablet time.
            mkdir -p build
            ./gradlew.bat assembleDebug assembleDebugAndroidTest --console=plain >build/device-test.log 2>&1 ||
                die "the build failed; see build/device-test.log"
        fi
        take_lock "$label"
        settle_pending
        check_device
        check_app
        sh_ dumpsys window | grep -q 'isKeyguardShowing=true' && die "the tablet is locked. Unlock it first."
        backup "$label"
        echo "$dest" >"$pending" || die "cannot write $pending."
        sh_ svc power stayon usb
        sh_ input keyevent KEYCODE_WAKEUP
        offline
        export ANDROID_SERIAL=$serial
        if [ $# -eq 0 ]; then instrumented; else "$@"; fi
        code=$?
        say "job '$label' ended with exit code $code."
        [ "$code" -eq 0 ] || exit 1
        ;;
    *)
        sed -n '2,16p' "$0" | sed 's/^# \{0,1\}//'
        exit 1
        ;;
esac

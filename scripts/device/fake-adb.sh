#!/usr/bin/env bash
# A stand-in for adb, for test-device-test.sh. $FAKE is a folder that plays the tablet.
# Its screen is $FAKE/screens/<name>.xml, <name> being in $FAKE/screen. $FAKE/moves says which input
# leads where, one "from|command prefix|to" a line; "*" is any screen.
set -u
if [ "$1" = devices ]; then
    echo "List of devices attached"
    cat "$FAKE/devices"
    exit
fi
[ "$1" = -s ] && shift 2
verb=$1
shift
echo "$verb $*" >>"$FAKE/log"
case $verb in
    shell | exec-out)
        line="$*"
        case $line in
            'getprop ro.product.model') cat "$FAKE/model" ;;
            'dumpsys battery') echo "  level: $(cat "$FAKE/battery")" ;;
            'dumpsys window') echo "    isKeyguardShowing=$(cat "$FAKE/locked")" ;;
            'dumpsys package '*) printf '    User 0: x\n      runtime permissions:\n        android.permission.READ_MEDIA_AUDIO: granted=true, flags=[]\n        android.permission.READ_PHONE_STATE: granted=false\n    User 150: x\n' ;;
            'df -k /data') printf 'Filesystem 1K-blocks Used Available Use%% Mounted\n/dev/x 1 1 9000000 1%% /data\n' ;;
            'pm path'*.test) [ -f "$FAKE/test.apk" ] && echo "package:$FAKE/test.apk" ;;
            'pm path'*) [ -f "$FAKE/installed.apk" ] && echo "package:$FAKE/installed.apk" ;;
            'ip route'*) { [ "$(cat "$FAKE/wifi")" = 1 ] || [ -f "$FAKE/vpn" ]; } && echo "default via 192.0.2.1 dev wlan0" ;;
            'settings get global wifi_on') [ -f "$FAKE/wifi-unreadable" ] || cat "$FAKE/wifi" ;;
            'settings get global mobile_data') echo 0 ;;
            'settings get global stay_on'*) echo 15 ;;
            'wm size' | 'wm density')
                [ -f "$FAKE/wm-unreadable" ] && exit 1
                echo "Physical ${line#wm }: 1"
                [ -s "$FAKE/${line#wm }" ] && echo "Override ${line#wm }: $(cat "$FAKE/${line#wm }")" ;;
            'wm size reset' | 'wm density reset') set -- $line; : >"$FAKE/$2" ;;
            'wm '*) [ -f "$FAKE/screen-stuck" ] || { set -- $line; echo "$3" >"$FAKE/$2"; } ;;
            'settings get system '*) cat "$FAKE/${line##* }" 2>/dev/null || echo null ;;
            'settings put system '*) set -- $line; echo "$5" >"$FAKE/$4" ;;
            'settings delete system '*) rm -f "$FAKE/${line##* }"; echo "Deleted 1 rows" ;;
            'svc wifi disable') [ -f "$FAKE/wifi-stuck" ] || echo 0 >"$FAKE/wifi" ;;
            'svc wifi enable') [ -f "$FAKE/wifi-stays-off" ] || echo 1 >"$FAKE/wifi" ;;
            'pm grant'*) echo "${line##* }" >>"$FAKE/grants" ;;
            'uiautomator dump /dev/tty')
                if cat "$FAKE/screens/$(cat "$FAKE/screen" 2>/dev/null).xml" 2>/dev/null; then
                    echo "UI hierchary dumped to: /dev/tty"
                else
                    echo "ERROR: could not get idle state."
                fi ;;
            'screencap -p') echo "picture of $(cat "$FAKE/screen" 2>/dev/null)" ;;
            'input '* | 'am start '* | 'cmd statusbar collapse')
                next=$(awk -F'|' -v at="$(cat "$FAKE/screen" 2>/dev/null)" -v did="$line" \
                    '($1 == at || $1 == "*") && index(did, $2) == 1 {print $3; exit}' "$FAKE/moves" 2>/dev/null)
                [ -z "$next" ] || echo "$next" >"$FAKE/screen" ;;
            'run-as '*)
                [ -f "$FAKE/release-build" ] && { echo "run-as: package not debuggable"; exit 1; }
                rest=${line#run-as * }
                [ "$rest" = id ] && { echo "uid=10634"; exit; }
                cd "$FAKE/app" || exit 1
                # Fails without a word, as adb can: exec-out does not pass on exit codes.
                [ -f "$FAKE/restore-fails-silently" ] && [[ "$rest" == "tar -xf"* ]] && exit 0
                # Relative, because tar on the PC takes "C:" for a host name.
                # Git Bash marks binary files with *; the tablet does not.
                eval "${rest//\/data\/local\/tmp/../tmp}" | if [[ "$rest" == find* ]]; then sed 's/ \*/  /'; else cat; fi
                ;;
        esac
        ;;
    pull) cp "$1" "$2" ;;
    install) cp "${@: -1}" "$FAKE/installed.apk" && echo Success ;;
    push) [ -f "$FAKE/unplugged" ] && exit 1; cp "$1" "$FAKE/tmp/${2##*/}" ;;
    install-multiple) [ -f "$FAKE/unplugged" ] && exit 1; cp "${@: -1}" "$FAKE/installed.apk" ;;
    uninstall) [[ "${!#}" == *.test ]] && { rm -f "$FAKE/test.apk"; exit; }
        rm -rf "$FAKE/installed.apk" "$FAKE/app"/* ;;
esac

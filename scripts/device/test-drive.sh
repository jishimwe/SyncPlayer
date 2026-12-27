# Tests scripts/device/drive.py on the fake tablet. Sourced by test-device-test.sh, which has the
# helpers; run it alone with: bash scripts/device/test-device-test.sh drive

# A simulated screen: name, package, then "label|left,top,right,bottom" for each node.
screen() {
    local name=$1 package=$2 entry box
    shift 2
    mkdir -p "$FAKE/screens"
    {
        echo "<?xml version='1.0' encoding='UTF-8'?><hierarchy rotation=\"0\">"
        echo "<node text=\"\" content-desc=\"\" package=\"$package\" bounds=\"[0,0][1000,2000]\">"
        for entry in "$@"; do
            IFS=, read -r -a box <<<"${entry##*|}"
            echo "<node text=\"${entry%|*}\" content-desc=\"\" package=\"$package\" bounds=\"[${box[0]},${box[1]}][${box[2]},${box[3]}]\" />"
        done
        echo "</node></hierarchy>"
    } >"$FAKE/screens/$name.xml"
}
app() { screen "$1" com.jpishimwe.syncplayer "${@:2}"; }
moves() { printf '%s\n' "$@" >"$FAKE/moves"; }
did() { grep -qxF "shell $1" "$FAKE/log" && echo yes || echo no; }
touched() { grep -cE '^shell input (tap|swipe)' "$FAKE/log"; }

ready() { # a fake tablet with a queue and a home screen
    reset
    python - "$FAKE/app/databases/syncplayer.db" <<'PY'
import sqlite3, sys
db = sqlite3.connect(sys.argv[1])
db.execute("CREATE TABLE queue (id TEXT, songId INTEGER, position INTEGER)")
db.executemany("INSERT INTO queue VALUES (?, ?, ?)", [("a", 1, 0), ("b", 2, 1)])
db.commit()
PY
    before=$(snapshot)
    app home "songs|100,100,300,200" "playlists|400,100,600,200"
    app list "mixed 2|0,300,1000,400" "12 songs|0,400,1000,500" "7 songs|0,500,1000,600"
    echo home >"$FAKE/screen"
}

group_drive() {
    local drive shots="$tmp/shots"
    drive="$(cd "$here" && (pwd -W 2>/dev/null || pwd))/drive.py"
    export DRIVE_WAIT=0 DRIVE_PAUSE=0
    steps() { dt run drive -- python "$drive" "$shots" "$@"; }

    ready
    moves "*|am start|home" "home|input tap 500 150|list" "list|input keyevent KEYCODE_BACK|home"
    echo new-apk >"$tmp/new.apk"
    cat >"$tmp/job.sh" <<'JOB'
python "$1" "$2" install "$3" : fresh : tap Playlists : wait-for "mixed 2" : tap '/\d+ songs/' 2 : hold "mixed 2" : shot opened : screen : back
code=$?
bash "$ADB" -s TAB1 shell "run-as x cat databases/syncplayer.db" >"$FAKE/after.db"
cp "$FAKE/installed.apk" "$FAKE/installed-during"
python -c 'import sqlite3, sys; print(sqlite3.connect(sys.argv[1]).execute("SELECT COUNT(*) FROM queue").fetchone()[0])' "$FAKE/after.db" >"$FAKE/queued-during"
exit $code
JOB
    check "steps: exit code" 0 "$(dt run drive -- bash "$tmp/job.sh" "$drive" "$shots" "$tmp/new.apk")"
    check "steps: installed" new-apk "$(cat "$FAKE/installed-during")"
    check "steps: fresh emptied the queue" 0 "$(cat "$FAKE/queued-during")"
    check "steps: tapped the middle of the tab" yes "$(did "input tap 500 150")"
    check "steps: second match of a pattern" yes "$(did "input tap 500 550")"
    check "steps: long press" yes "$(did "input swipe 500 350 500 350 900")"
    check "steps: picture" "picture of list" "$(cat "$shots/opened.png")"
    check "steps: texts beside it" yes "$(grep -q "'mixed 2' (0, 300, 1000, 400)" "$shots/opened.txt" && echo yes || echo no)"
    check "steps: printed the screen" yes "$(said 'mixed 2 | 12 songs | 7 songs')"
    check "steps: back" home "$(cat "$FAKE/screen")"
    check "steps: restored, queue and APK too" yes "$(intact)"

    ready
    check "missing text: exit code" 1 "$(steps tap songs : tap nowhere : back)"
    check "missing text: names the step" yes "$(said 'STOPPED at step 2 (tap nowhere): not on screen: nowhere')"
    check "missing text: says what it saw" yes "$(said 'on screen: songs | playlists')"
    check "missing text: picture" "picture of home" "$(cat "$shots/fail.png" 2>&1)"
    check "missing text: texts" yes "$(grep -q playlists "$shots/fail.txt" && echo yes || echo no)"
    check "missing text: later steps do not run" no "$(did "input keyevent KEYCODE_BACK")"

    ready
    screen shade com.android.systemui "songs|100,100,300,200"
    moves "shade|cmd statusbar collapse|home"
    echo shade >"$FAKE/screen"
    check "shade on top: closed, then tapped" 0 "$(steps tap songs)"
    check "shade on top: tapped the app" yes "$(did "input tap 200 150")"

    ready
    screen dialog com.example.dialog "songs|100,100,300,200"
    echo dialog >"$FAKE/screen"
    check "other window: exit code" 1 "$(steps tap songs)"
    check "other window: says whose" yes "$(said 'another window is on top: com.example.dialog')"
    check "other window: never tapped" 0 "$(touched)"
    check "other window: Back is not pressed either" 1 "$(steps back)"
    check "other window: nothing pressed" no "$(did "input keyevent KEYCODE_BACK")"

    ready
    rm "$FAKE/screen"
    check "unreadable screen" 1 "$(steps tap songs)"
    check "unreadable screen: says so" yes "$(said 'could not read the screen: ERROR: could not get idle state')"

    ready
    app narrow "history|100,100,300,200" "faves|400,100,600,200"
    moves "narrow|input swipe 800 150 200 150|home"
    echo narrow >"$FAKE/screen"
    check "tab off screen: dragged into view" 0 "$(steps tap playlists)"
    check "tab off screen: tapped" yes "$(did "input tap 500 150")"

    ready
    app top "first|0,300,1000,400"
    app bottom "last|0,300,1000,400"
    moves "top|input swipe 500 1500 500 700|bottom" "bottom|input swipe 500 700 500 1500|top"
    echo top >"$FAKE/screen"
    check "scroll down to it" 0 "$(steps scroll-to last)"
    check "scroll back up to it" 0 "$(steps scroll-to first)"
    check "scroll: never there" 1 "$(steps scroll-to nowhere)"
    check "scroll: gives up at the ends" yes "$(said 'scrolled to both ends and never saw: nowhere')"
    moves "top|input swipe 500 1500 500 700|bottom" "bottom|input swipe 500 1500 500 700|top"
    echo top >"$FAKE/screen"
    : >"$FAKE/log"
    check "endless list" 1 "$(steps scroll-to nowhere)"
    check "endless list: says so" yes "$(said 'not there after 40 swipes, and the list goes on')"
    check "endless list: stops there, no way back" 40 "$(touched)"
    check "swipe in percent" 0 "$(steps swipe 50 95 50 20)"
    check "swipe in percent: pixels" yes "$(did "input swipe 500 1900 500 400 300")"

    ready
    moves "home|input text x%sgene|list"
    echo home >"$FAKE/screen"
    check "type" 0 "$(steps type "x gene" : wait-for "mixed 2")"
    check "type: not ASCII" 1 "$(steps type "화")"
    check "typo in a later step: exit code" 1 "$(steps tap songs : tpa playlists)"
    check "typo: reason" yes "$(said "unknown step: 'tpa playlists'")"
    check "typo: nothing was tapped" 0 "$(touched)"
    check "bad swipe" 1 "$(steps swipe sideways)"

    ready
    export ANDROID_SERIAL=TAB1
    python "$drive" "$shots" tap songs >"$tmp/out" 2>&1
    check "outside a job: exit code" 1 $?
    unset ANDROID_SERIAL
    check "outside a job: reason" yes "$(said 'only inside a job')"
    check "outside a job: no adb call" no "$([ -e "$FAKE/log" ] && echo yes || echo no)"
    unset DRIVE_WAIT DRIVE_PAUSE
}

"""Drives SyncPlayer on the test tablet from a list of steps, so a job needs no tapping code of its own.

    bash scripts/device-test.sh run <label> -- python scripts/device/drive.py <out folder> <step> : <step> ...

    fresh                       restart the app with an empty queue, so no song is loaded
    install <apk>               install over the app, keeping its data
    tap <text> [n]              tap a text or content description; n picks the nth match
    hold <text> [n]             long-press it
    wait-for <text> [seconds]   wait until it shows
    scroll-to <text>            scroll down, then up, until it shows; for short lists (40 swipes)
    type <text>                 type into the focused field (ASCII only). The field then matches that text
                                too, so the row under it is the second match:
                                tap Filter : type x-gene : tap x-gene 2
    swipe up|down|left|right    or: swipe x1 y1 x2 y2, in percent of the screen
    back                        press Back
    shot <name>                 save <name>.png and <name>.txt (the texts and where they are)
    screen                      print the texts on screen

<text> is a whole label, ignoring case. /pattern/ is a regular expression found anywhere in one.
A failed step saves fail.png and fail.txt, says what was on screen and exits 1.

Only runs inside a device-test.sh job, which restores the tablet's data afterwards. A job that has
to measure something can import Tablet from here.
"""

import os
import re
import shlex
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ElementTree
from pathlib import Path
from typing import NamedTuple

PKG = "com.jpishimwe.syncplayer"
DB = "databases/syncplayer.db"
DEVICE_COPY = "/data/local/tmp/syncplayer-drive.db"
TABS = ("history", "faves", "songs", "albums", "artists", "playlists")  # as the home screen shows them
SWIPES = {"up": (50, 75, 50, 35), "down": (50, 35, 50, 75), "left": (80, 50, 20, 50), "right": (20, 50, 80, 50)}
SCROLLS = 40  # swipes one way before scroll-to gives up, about three minutes on the tablet
WAIT = float(os.environ.get("DRIVE_WAIT", "8"))  # seconds a text may take to show
PAUSE = float(os.environ.get("DRIVE_PAUSE", "1"))  # seconds for the screen to settle after an input
ARGUMENTS = {  # step: fewest, most
    "fresh": (0, 0), "install": (1, 1), "tap": (1, 2), "hold": (1, 2), "wait-for": (1, 2),
    "scroll-to": (1, 1), "type": (1, 1), "swipe": (1, 4), "back": (0, 0), "shot": (1, 1), "screen": (0, 0),
}  # fmt: skip


class Lost(Exception):
    """A step could not be done; the message says why."""


class Node(NamedTuple):
    text: str
    desc: str
    package: str
    box: tuple  # left, top, right, bottom

    @property
    def label(self):
        return self.text or self.desc

    @property
    def visible(self):
        return self.box[2] > self.box[0] and self.box[3] > self.box[1]

    @property
    def centre(self):
        return (self.box[0] + self.box[2]) // 2, (self.box[1] + self.box[3]) // 2


def matcher(wanted):
    if len(wanted) > 2 and wanted[0] == wanted[-1] == "/":
        pattern = re.compile(wanted[1:-1], re.IGNORECASE)
        return lambda node: node.visible and bool(pattern.search(node.text) or pattern.search(node.desc))
    folded = wanted.casefold()
    return lambda node: node.visible and folded in (node.text.casefold(), node.desc.casefold())


def git(*args):
    return subprocess.run(["git", *args], capture_output=True, text=True).stdout.strip()


class Tablet:
    def __init__(self, out):
        serial = os.environ.get("ANDROID_SERIAL", "")
        state = Path(git("rev-parse", "--git-common-dir")) / "orchestrator"
        # A held lock and an owed restore mean device-test.sh has backed this tablet up.
        in_job = (state / "device.lock").is_dir() and (state / "device.pending").is_file()
        if not serial or serial != git("config", "syncplayer.testDevice") or not in_job:
            raise SystemExit("drive: only inside a job: bash scripts/device-test.sh run <label> -- <this command>")
        adb = os.environ.get("ADB") or os.path.join(
            os.environ.get("LOCALAPPDATA", ""), "Android/Sdk/platform-tools/adb.exe"
        )
        # The tests' fake adb is a shell script.
        self.adb = [shutil.which("bash"), adb] if adb.endswith(".sh") else [adb]
        self.adb += ["-s", serial]
        self.out = Path(out)
        self.out.mkdir(parents=True, exist_ok=True)

    def run(self, *args, timeout=90):
        return subprocess.run([*self.adb, *args], stdin=subprocess.DEVNULL, capture_output=True, timeout=timeout)

    def shell(self, command):
        return self.run("shell", command).stdout.decode("utf8", "replace").replace("\r", "").strip()

    def raw(self, command):
        return self.run("exec-out", command).stdout

    def input(self, command):
        self.shell(f"input {command}")
        time.sleep(PAUSE)

    def nodes(self):
        """Everything in the window that has the focus, whichever app it belongs to."""
        for _ in range(4):
            reply = self.raw("uiautomator dump /dev/tty").decode("utf8", "replace")
            found = re.search(r"<\?xml.*</hierarchy>", reply, re.DOTALL)
            if found:
                return [
                    Node(
                        node.get("text", ""),
                        node.get("content-desc", ""),
                        node.get("package", ""),
                        tuple(int(n) for n in re.findall(r"-?\d+", node.get("bounds", ""))),
                    )
                    for node in ElementTree.fromstring(found[0]).iter("node")
                ]
            time.sleep(PAUSE)
        raise Lost(f"could not read the screen: {reply.strip()[:200]}")

    def front(self):
        """The nodes, once it is sure that they are SyncPlayer's."""
        nodes = self.nodes()
        if nodes and nodes[0].package != PKG:
            self.shell("cmd statusbar collapse")  # the notification shade is the usual one
            time.sleep(PAUSE)
            nodes = self.nodes()
        if not nodes or nodes[0].package != PKG:
            raise Lost(f"another window is on top: {nodes[0].package if nodes else 'none'}")
        return nodes

    def find(self, wanted, nth=1, wait=WAIT):
        """The nth match, or None if it has not shown after `wait` seconds."""
        match, end = matcher(wanted), time.time() + wait
        while True:
            try:
                hits, problem = [node for node in self.front() if match(node)], None
            except Lost as lost:  # an app that is still starting is not lost yet
                hits, problem = [], lost
            if len(hits) >= nth:
                return hits[nth - 1]
            if time.time() >= end:
                if problem:
                    raise problem
                return None
            time.sleep(PAUSE / 2)

    def seek_tab(self, wanted):
        """Drags the home tab row both ways: a narrow screen shows only some of the tabs."""
        for towards_end in (True, True, False, False, False, False):
            nodes = self.front()
            tabs = [node for node in nodes if node.visible and node.label.casefold() in TABS]
            if not tabs:
                return None
            row = min(tabs, key=lambda node: node.box[1]).centre[1]
            width = nodes[0].box[2]
            start, stop = (width * 4 // 5, width // 5) if towards_end else (width // 5, width * 4 // 5)
            self.input(f"swipe {start} {row} {stop} {row} 300")
            found = self.find(wanted, wait=0)
            if found:
                return found
        return None

    def touch(self, wanted, nth=1, hold=False):
        is_tab = wanted.casefold() in TABS
        node = self.find(wanted, nth, min(WAIT, 3) if is_tab else WAIT)
        if not node and is_tab:
            node = self.seek_tab(wanted)
        if not node:
            raise Lost(f"not on screen: {wanted}")
        x, y = node.centre
        self.input(f"swipe {x} {y} {x} {y} 900" if hold else f"tap {x} {y}")

    def swipe(self, x1, y1, x2, y2, nodes=None):
        """In percent of the screen. Pass the nodes if they were just read."""
        width, height = (nodes or self.front())[0].box[2:]
        self.input(f"swipe {width * x1 // 100} {height * y1 // 100} {width * x2 // 100} {height * y2 // 100} 300")

    def scroll_to(self, wanted):
        match = matcher(wanted)
        for direction in ("up", "down"):  # the finger's: "up" moves down the list
            before = None
            for _ in range(SCROLLS):
                nodes = self.front()
                if any(match(node) for node in nodes):
                    return
                if nodes == before:  # the list is at its end
                    break
                before = nodes
                self.swipe(*SWIPES[direction], nodes=nodes)
            else:
                raise Lost(f"not there after {SCROLLS} swipes, and the list goes on: {wanted}")
        raise Lost(f"scrolled to both ends and never saw: {wanted}")

    def type(self, text):
        self.front()
        self.input(f"text {shlex.quote(text.replace(' ', '%s'))}")  # %s is how input spells a space

    def back(self):
        self.front()
        self.input("keyevent KEYCODE_BACK")

    def install(self, apk):
        result = self.run("install", "-r", "-t", "-d", "--user", "0", apk, timeout=300)
        if b"Success" not in result.stdout:
            raise Lost(f"install failed: {(result.stdout + result.stderr).decode('utf8', 'replace').strip()[-300:]}")

    def clear_queue(self):
        """Empties the saved queue, so the app loads no song. The job's restore brings it back."""
        with tempfile.TemporaryDirectory() as temp:
            local = Path(temp) / "syncplayer.db"
            for suffix in ("", "-wal"):
                content = self.raw(f"run-as {PKG} cat {DB}{suffix} 2>/dev/null")
                if content:
                    Path(f"{local}{suffix}").write_bytes(content)
            if not local.is_file() or not local.read_bytes().startswith(b"SQLite format 3\0"):
                raise Lost("could not read the library database")
            database = sqlite3.connect(local)
            try:
                database.execute("DELETE FROM queue")
                database.commit()
                database.execute("PRAGMA wal_checkpoint(TRUNCATE)")
            finally:
                database.close()
            self.run("push", str(local), DEVICE_COPY)
        self.shell(f"chmod 644 {DEVICE_COPY}")
        copied = self.shell(f"run-as {PKG} sh -c 'rm -f {DB}-wal {DB}-shm && cp {DEVICE_COPY} {DB}' && echo copied")
        self.shell(f"rm -f {DEVICE_COPY}")
        if not copied.endswith("copied"):
            raise Lost(f"could not put the database back: {copied[:200]}")

    def fresh(self):
        self.shell(f"am force-stop {PKG}")
        self.clear_queue()
        self.shell("input keyevent KEYCODE_WAKEUP")
        self.shell("cmd statusbar collapse")
        self.shell(f"am start -W -n {PKG}/.MainActivity")
        if not self.find(f"/^({'|'.join(TABS)})$/", wait=WAIT * 2):
            raise Lost("the app started, but no home tab shows")

    def describe(self):
        return [f"{node.label!r} {node.box} {node.package}" for node in self.nodes() if node.label]

    def texts(self):
        return " | ".join(node.label for node in self.nodes() if node.label and node.visible)

    def shot(self, name):
        (self.out / f"{name}.png").write_bytes(self.raw("screencap -p"))
        try:
            lines = self.describe()
        except Lost as lost:  # the picture is still worth having
            lines = [str(lost)]
        (self.out / f"{name}.txt").write_text("\n".join(lines) + "\n", encoding="utf8")


def parse(words):
    """Splits the words into steps and rejects a mistake before the tablet is touched."""
    steps = [[]]
    for word in words:
        if word == ":":
            steps.append([])
        else:
            steps[-1].append(word)
    for step in steps:
        name, args = (step[0], step[1:]) if step else ("", [])
        line = " ".join(step)
        if name not in ARGUMENTS:
            raise SystemExit(f"drive: unknown step: {line!r}")
        fewest, most = ARGUMENTS[name]
        good = fewest <= len(args) <= most
        if good and name in ("tap", "hold") and len(args) == 2:
            good = args[1].isdigit() and int(args[1]) > 0
        if good and name == "wait-for" and len(args) == 2:
            good = args[1].isdigit()
        if good and name == "type":
            good = args[0].isascii()  # input text cannot send anything else
        if good and name == "swipe":
            good = args[0] in SWIPES if len(args) == 1 else len(args) == 4 and all(a.isdigit() for a in args)
        if not good:
            raise SystemExit(f"drive: wrong arguments: {line!r}")
    return steps


def perform(tablet, name, *args):
    if name in ("tap", "hold"):
        tablet.touch(args[0], int(args[1]) if len(args) == 2 else 1, hold=name == "hold")
    elif name == "wait-for":
        if not tablet.find(args[0], wait=int(args[1]) if len(args) == 2 else WAIT):
            raise Lost(f"never showed: {args[0]}")
    elif name == "scroll-to":
        tablet.scroll_to(args[0])
    elif name == "swipe":
        tablet.swipe(*(SWIPES[args[0]] if len(args) == 1 else map(int, args)))
    elif name == "screen":
        print(tablet.texts())
    else:
        getattr(tablet, name)(*args)


def report(tablet):
    """What a failed step leaves behind. Nothing here may hide the first failure."""
    try:
        tablet.shot("fail")
        print(f"drive: on screen: {tablet.texts()[:1500]}")
    except Exception as second:
        print(f"drive: could not record the screen: {second}")
    print(f"drive: see fail.png and fail.txt in {tablet.out}")


def main(argv):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")  # titles are not all Latin-1
    if len(argv) < 2:
        print(__doc__)
        return 1
    steps = parse(argv[1:])
    tablet = Tablet(argv[0])
    for old in ("fail.png", "fail.txt"):
        (tablet.out / old).unlink(missing_ok=True)
    for number, step in enumerate(steps, 1):
        line = " ".join(step)
        try:
            perform(tablet, *step)
        except Exception as problem:  # whatever it was, say where and keep the evidence
            print(f"drive: STOPPED at step {number} ({line}): {problem}")
            report(tablet)
            return 1
        print(f"drive: {number}. {line}", flush=True)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

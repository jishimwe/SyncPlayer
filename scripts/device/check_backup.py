"""Checks a device-test.sh backup folder: every file the device listed is in the archive with the
same SHA-256, the library database is intact, and it holds songs. Prints one summary line.

    python scripts/device/check_backup.py <backup folder>
"""

import hashlib
import pathlib
import sqlite3
import sys
import tarfile
import tempfile

DB = "databases/syncplayer.db"


def fail(message):
    print(f"backup check: {message}")
    sys.exit(1)


folder = pathlib.Path(sys.argv[1])
expected = {}
for line in (folder / "manifest.sha256").read_text(encoding="utf8").splitlines():
    if line.strip():
        digest, name = line.split(maxsplit=1)
        expected[name.lstrip("./")] = digest
if not expected:
    fail("the device listed no files")
if DB not in expected:
    fail(f"{DB} is missing, so there is no library to protect")

found = {}
try:
    with tarfile.open(folder / "data.tar") as archive, tempfile.TemporaryDirectory() as temp:
        for member in archive:
            if not member.isfile():
                continue
            name = member.name.lstrip("./")
            content = archive.extractfile(member).read()
            found[name] = hashlib.sha256(content).hexdigest()
            if name in (DB, f"{DB}-wal"):
                (pathlib.Path(temp) / pathlib.PurePosixPath(name).name).write_bytes(content)
        if found != expected:
            wrong = sorted(n for n in expected.keys() | found.keys() if expected.get(n) != found.get(n))
            fail(f"{len(wrong)} file(s) differ from the device, first: {wrong[0]}")
        database = sqlite3.connect(pathlib.Path(temp) / "syncplayer.db")
        try:
            state = database.execute("PRAGMA integrity_check").fetchone()[0]
            if state != "ok":
                fail(f"the library database is damaged: {state}")
            counts = {
                table: database.execute(f"SELECT COUNT(*) FROM {table}").fetchone()[0]
                for table in ("songs", "playlists", "listening_history")
            }
        finally:
            database.close()
except (tarfile.TarError, sqlite3.Error, OSError) as error:
    fail(f"unreadable: {error}")
if counts["songs"] == 0:
    fail("the library has no songs")
print(f"{len(found)} files match, " + ", ".join(f"{count} {table}" for table, count in counts.items()))

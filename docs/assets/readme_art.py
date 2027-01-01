"""Draws the README header and architecture diagram in the app's own style.

    pip install fonttools
    python docs/assets/readme_art.py

Text becomes outlines of the app's font, because GitHub loads no web fonts inside an SVG.
Change the drawings here, not in the .svg files.
"""

import re
from pathlib import Path

from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

HERE = Path(__file__).parent
RES = HERE.parents[1] / "app/src/main/res"

GROUND, TILE, LINE = "#141313", "#201F1F", "#474648"
TEXT, MUTED, DIM = "#E5E2E1", "#A9A7AA", "#868487"
ACCENT = "#FFB2B8"  # the pink the app shows for the active tab and the play button

_fonts = {}


def font(weight):
    if weight not in _fonts:
        source = TTFont(RES / "font/nunito_sans.ttf")
        axes = {axis.axisTag: axis.defaultValue for axis in source["fvar"].axes}
        axes["wght"] = weight
        made = instantiateVariableFont(source, axes)
        _fonts[weight] = (made, made.getGlyphSet(), made.getBestCmap(), made["head"].unitsPerEm)
    return _fonts[weight]


def text(x, y, words, size, colour, weight=400, spacing=0.0, anchor="start"):
    """Returns the outlines and the width. (x, y) is on the baseline."""
    _, glyphs, cmap, em = font(weight)
    scale = size / em
    names = [cmap[ord(c)] for c in words]
    width = sum(glyphs[n].width * scale + spacing for n in names) - spacing
    x -= {"start": 0, "middle": width / 2, "end": width}[anchor]
    pen = SVGPathPen(glyphs, ntos=lambda v: f"{v:.1f}".rstrip("0").rstrip("."))
    for name in names:
        glyphs[name].draw(TransformPen(pen, (scale, 0, 0, -scale, x, y)))
        x += glyphs[name].width * scale + spacing
    return f'<path fill="{colour}" d="{pen.getCommands()}"/>', width


def logo(x, y, size):
    """The launcher icon's own paths, on their 72-unit grid."""
    xml = (RES / "drawable/launcher_v1_foreground.xml").read_text(encoding="utf8")
    paths = re.findall(r'fillColor="(#\w+)"\s+android:pathData="([^"]+)"', xml)
    body = "".join(f'<path fill="{colour}" d="{d}"/>' for colour, d in paths)
    return f'<g transform="translate({x} {y}) scale({size / 72:.4f})">{body}</g>'


def rect(x, y, w, h, fill):
    return f'<rect x="{x}" y="{y}" width="{w}" height="{h}" fill="{fill}"/>'


def save(name, width, height, title, desc, parts):
    (HERE / name).write_text(
        f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} {height}" width="{width}" '
        f'height="{height}" role="img" aria-labelledby="t d">\n<title id="t">{title}</title>\n'
        f'<desc id="d">{desc}</desc>\n' + "\n".join(parts) + "\n</svg>\n",
        encoding="utf8",
        newline="\n",
    )


def banner():
    parts = [rect(0, 0, 1280, 320, GROUND), logo(64, 58, 188)]
    parts.append(text(304, 164, "syncplayer", 116, TEXT, 200, -1.5)[0])
    # The app's tab row, naming what is synced. One item is active, as in the app.
    x = 310
    for word in ("play counts", "ratings", "playlists", "history"):
        active = word == "ratings"
        path, width = text(x, 232, word, 40 if active else 32, ACCENT if active else DIM, 200)
        parts.append(path)
        x += width + 32
    # The mini player's progress line.
    parts += [rect(0, 314, 1280, 6, "#353434"), rect(0, 314, 486, 6, ACCENT)]
    save("readme-banner.svg", 1280, 320, "SyncPlayer",
         "The SyncPlayer logo and name, over the listening data it syncs: play counts, ratings, "
         "playlists and history.", parts)  # fmt: skip


W, H, GAP, LEFT = 232, 112, 80, 56
ROWS = (56, 232, 408)


def column(n):
    return LEFT + n * (W + GAP)


def tile(col, row, name, *lines, sync=False):
    x, y = column(col), ROWS[row]
    parts = [rect(x, y, W, H, TILE)]
    if sync:
        parts.append(rect(x, y, W, 3, ACCENT))
    parts.append(text(x + 18, y + 44, name, 26, TEXT, 300)[0])
    for n, line in enumerate(lines):
        parts.append(text(x + 18, y + 71 + n * 22, line, 16.5, MUTED)[0])
    return "".join(parts)


def arrow(*points, both=False, sync=False):
    """A line with square corners through the points, and a solid head at its end."""
    colour = ACCENT if sync else "#8C8A8D"

    def head(tip, before):
        (tx, ty), (bx, by) = tip, before
        dx, dy = (tx > bx) - (tx < bx), (ty > by) - (ty < by)
        back = (tx - 11 * dx, ty - 11 * dy)
        side = (6 * dy, 6 * dx)
        d = f"M{tx} {ty}L{back[0] + side[0]} {back[1] + side[1]}L{back[0] - side[0]} {back[1] - side[1]}Z"
        return f'<path fill="{colour}" d="{d}"/>', back

    points = list(points)
    end, points[-1] = head(points[-1], points[-2])
    start = ""
    if both:
        start, points[0] = head(points[0], points[1])
    d = "M" + "L".join(f"{x} {y}" for x, y in points)
    return f'<path fill="none" stroke="{colour}" stroke-width="2" d="{d}"/>{end}{start}'


def architecture():
    mid = [y + H // 2 for y in ROWS]
    right = [column(n) + W for n in range(4)]
    gap = 6
    parts = [rect(0, 0, 1280, 576, GROUND)]
    parts += [
        tile(0, 0, "Compose UI", "screens and sheets"),
        tile(1, 0, "ViewModels", "own the screen state"),
        tile(2, 0, "Repositories", "songs, playlists, player"),
        tile(3, 0, "Room", "source of truth, filled", "by the MediaStore scan", sync=True),
        tile(1, 1, "Widget", "home screen controls"),
        tile(1, 2, "Android Auto", "browse and play"),
        tile(2, 1, "PlaybackService", "Media3, plays in the", "background"),
        tile(2, 2, "WorkManager", "every 12 h, on open,", "after playback", sync=True),
        tile(3, 1, "SyncOrchestrator", "pulls, merges, pushes", sync=True),
        tile(3, 2, "Firestore", "one private space", "per user", sync=True),
    ]
    # Compose UI and the ViewModels talk both ways: events one way, state the other.
    a, b = right[0] + gap, column(1) - gap
    parts += [arrow((a, mid[0] - 14), (b, mid[0] - 14)), arrow((b, mid[0] + 14), (a, mid[0] + 14))]
    centre = (a + b) / 2
    parts.append(text(centre, mid[0] - 25, "events", 13.5, MUTED, anchor="middle")[0])
    parts.append(text(centre, mid[0] + 37, "StateFlow", 13.5, MUTED, anchor="middle")[0])
    parts.append(arrow((right[1] + gap, mid[0]), (column(2) - gap, mid[0])))
    parts.append(arrow((right[2] + gap, mid[0]), (column(3) - gap, mid[0])))
    parts.append(arrow((column(2) + W // 2, ROWS[0] + H + gap), (column(2) + W // 2, ROWS[1] - gap)))
    parts.append(arrow((right[1] + gap, mid[1] - 18), (column(2) - gap, mid[1] - 18)))
    turn = right[1] + GAP // 2
    parts.append(arrow((right[1] + gap, mid[2]), (turn, mid[2]), (turn, mid[1] + 18), (column(2) - gap, mid[1] + 18)))
    turn = right[2] + GAP // 2
    parts.append(arrow((right[2] + gap, mid[2]), (turn, mid[2]), (turn, mid[1]), (column(3) - gap, mid[1]), sync=True))
    down = column(3) + W // 2
    for row in (0, 1):
        parts.append(arrow((down, ROWS[row] + H + gap), (down, ROWS[row + 1] - gap), both=True, sync=True))
    # The empty corner: the key, set like a page title in the app.
    parts.append(text(LEFT, ROWS[2] + 58, "sync", 46, ACCENT, 200)[0])
    parts.append(text(LEFT, ROWS[2] + 86, "is the path in pink", 16.5, MUTED)[0])
    save("readme-architecture.svg", 1280, 576, "SyncPlayer architecture",
         "Compose UI sends events to the ViewModels and receives StateFlow. The ViewModels use the "
         "repositories, which use Room and the PlaybackService. The widget and Android Auto also control the "
         "PlaybackService. WorkManager starts the SyncOrchestrator, which syncs Room with Firestore.",
         parts)  # fmt: skip


if __name__ == "__main__":
    banner()
    architecture()

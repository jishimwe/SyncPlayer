"""Draws blueprint.svg from the measurements in build.py. Run: python blueprint.py"""
import math
from pathlib import Path

import build as b

S, CX, CY = 12.2, 540, 640          # scale and centre of the main drawing
LINE, TEXT, DIM = "#5b7fa8", "#e6e1e1", "#ffd166"
out = []


def xy(p):
    return CX + p[0] * S, CY + p[1] * S


def line(p, q, colour=LINE, w=1.2, dash="6 5"):
    (a, c), (d, e) = xy(p), xy(q)
    out.append(f'<path d="M{a:.1f} {c:.1f}L{d:.1f} {e:.1f}" stroke="{colour}" stroke-width="{w}" stroke-dasharray="{dash}" fill="none"/>')


def circle(r):
    out.append(f'<circle cx="{CX}" cy="{CY}" r="{r * S:.1f}" fill="none" stroke="{LINE}" stroke-width="1.2" stroke-dasharray="6 5"/>')


def text(x, y, s, size=22, colour=TEXT, anchor="start", weight=400):
    out.append(f'<text x="{x:.1f}" y="{y:.1f}" font-size="{size}" fill="{colour}" text-anchor="{anchor}" font-weight="{weight}">{s}</text>')


def note(p, end, label, anchor="start"):
    """Leader from a point of the logo to a label outside it."""
    x, y = xy(p)
    ex, ey = end
    out.append(f'<path d="M{x:.1f} {y:.1f}L{ex} {ey}" stroke="{DIM}" stroke-width="1.6"/><circle cx="{x:.1f}" cy="{y:.1f}" r="4.5" fill="{DIM}"/>')
    text(ex + (8 if anchor == "start" else -8), ey + 7, label, 22, DIM, anchor)


def measure(p, q):
    """Short measured span on the drawing."""
    line(p, q, DIM, 3, "none")
    for e in (p, q):
        x, y = xy(e)
        out.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="4" fill="{DIM}"/>')
    return (p[0] + q[0]) / 2, (p[1] + q[1]) / 2


out.append('<rect width="1640" height="1200" fill="#101a28"/>')
for i in range(-40, 41, 5):
    line((i, -40), (i, 40), "#1c2b40", 1, "none")
    line((-40, i), (40, i), "#1c2b40", 1, "none")
out.append(f'<g transform="translate({CX - 36 * S} {CY - 36 * S}) scale({S})" opacity=".82">{b.shapes(b.INK, b.CRIMSON)}</g>')
circle(b.OUTER)
circle(b.INNER)
for v in (b.HALF, -b.HALF):
    line(b.along(-39, v), b.along(39, v))
for r in (2 * b.OUT_FACE, 2 * b.IN_FACE):
    k = [b.polar(r, a) for a in (0, 120, -120)]
    for i in range(3):
        line(k[i], k[(i + 1) % 3])
line((-40, 0), (40, 0), "#3b5575", 1, "none")
line((0, -40), (0, 40), "#3b5575", 1, "none")
up = b.upper_s()
line((0, 0), up["cut"])
line((0, 0), up["tip"])

text(40, 62, "SyncPlayer logo, blueprint", 40, weight=300)
text(40, 98, "All measurements are in units. The logo sits in a 72 by 72 box. Grid lines are 5 units apart.", 21, "#a9b8cb")

m = measure(b.along(-20, b.HALF), b.along(-20, -b.HALF))
note(m, (120, 240), f"S thickness: {b.BAND}", "start")
k = b.polar(1, 60)
base = (-3 * math.sin(math.radians(60)), 3 * math.cos(math.radians(60)))
m = measure((k[0] * b.IN_FACE + base[0], k[1] * b.IN_FACE + base[1]), (k[0] * b.OUT_FACE + base[0], k[1] * b.OUT_FACE + base[1]))
note(m, (640, 1150), f"Play button thickness: {b.BAND}")
m = measure(b.along(0, b.HALF), b.along(0, b.IN_FACE))
note(m, (700, 160), f"Main gap: {b.GAP}")
x = -9
p = b.on_diagonal_at_x(x, -b.HALF)
d = b.polar(b.THIN, b.SLOPE + 90)
m = measure(p, (p[0] + d[0], p[1] + d[1]))
note(m, (120, 1060), f"Thin gap: {b.THIN}")
text(128, 1096, "Above the S it", 22, DIM)
text(128, 1125, f"opens from {b.THIN} to {b.GAP}", 22, DIM)
m = measure((2 * b.OUT_FACE, 0), (b.INNER, 0))
note(m, (1010, 690), f"Same gap: {b.INNER - 2 * b.OUT_FACE:g}")
note(b.polar(b.OUTER, -100), (330, 160), f"Outer radius: {b.OUTER}", "end")
note(b.polar(b.INNER, 100), (420, 1170), f"Inner radius: {b.INNER}", "end")
note(up["tip"], (930, 330), f"Blade tip: {b.TIP}° above centre")
note(((up["tip"][0] + up["cut"][0]) / 2, (up["tip"][1] + up["cut"][1]) / 2), (900, 240), "Cut: straight, tangent")
text(908, 274, "to the inner circle", 22, DIM)
note(b.along(33, 0), (1000, 960), f"Slope: {b.SLOPE}°")

X = 1180
text(X, 420, "How it is built", 28, weight=300)
for i, s in enumerate(("1. Two circles share one centre.", f"2. A band {b.BAND} wide crosses them at {b.SLOPE}°.", "3. The play button is an equal-sided",
                       "    triangle on the same centre.", "4. The S goes over its left bar and", "    under its lower right bar.",
                       "5. The lower half of the S is the upper", "    half turned 180°, but ends behind the", "    play button instead of inside it.")):
    text(X, 458 + i * 31, s, 21)

for i, (name, thin, info) in enumerate((("Standard", b.THIN, f"Thin gap {b.THIN}"), ("Small and one colour", b.GAP, f"Every gap {b.GAP}"))):
    x0 = X + i * 225
    out.append(f'<rect x="{x0}" y="760" width="205" height="205" fill="#201f1f"/><g transform="translate({x0} 760) scale({205 / 72})">{b.shapes(b.INK, b.CRIMSON, thin)}</g>')
    text(x0, 992, name, 20)
    text(x0, 1018, info, 20, "#a9b8cb")
for i, (c, name) in enumerate(((b.INK, "Ink"), (b.CRIMSON, "Crimson"), (b.DARK, "Ground"), (b.INK_ON_LIGHT, "Ink on light"))):
    x0 = X + i * 112
    out.append(f'<rect x="{x0}" y="1062" width="98" height="44" fill="{c}" stroke="#5b7fa8"/>')
    text(x0, 1130, name, 17)
    text(x0, 1152, c, 17, "#a9b8cb")

Path(__file__).with_name("blueprint.svg").write_text(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1640 1200" font-family="Nunito Sans, Segoe UI, sans-serif">' + "".join(out) + "</svg>\n",
    encoding="utf-8", newline="\n")

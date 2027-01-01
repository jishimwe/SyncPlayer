"""Draws blueprint.svg from the measurements in build.py. Run: python blueprint.py"""
from pathlib import Path

import build as b

S, CX, CY = 14, 540, 640          # scale and centre of the main drawing
LINE, TEXT, DIM, SOFT = "#5b7fa8", "#e6e1e1", "#ffd166", "#a9b8cb"
out = []


def xy(p):
    return CX + p[0] * S, CY + p[1] * S


def line(p, q, colour=LINE, w=1.2, dash="6 5"):
    (a, c), (d, e) = xy(p), xy(q)
    out.append(f'<path d="M{a:.1f} {c:.1f}L{d:.1f} {e:.1f}" stroke="{colour}" stroke-width="{w}" stroke-dasharray="{dash}" fill="none"/>')


def text(x, y, s, size=22, colour=TEXT, anchor="start", weight=400):
    out.append(f'<text x="{x:.1f}" y="{y:.1f}" font-size="{size}" fill="{colour}" text-anchor="{anchor}" font-weight="{weight}">{s}</text>')


def note(p, end, label, anchor="start"):
    """Leader from a point of the logo to a label outside it."""
    x, y = xy(p)
    ex, ey = end
    out.append(f'<path d="M{x:.1f} {y:.1f}L{ex} {ey}" stroke="{DIM}" stroke-width="1.6"/><circle cx="{x:.1f}" cy="{y:.1f}" r="4.5" fill="{DIM}"/>')
    text(ex + (8 if anchor == "start" else -8), ey + 7, label, 22, DIM, anchor)


def measure(p, q):
    """Short measured span on the drawing. Returns its middle."""
    line(p, q, DIM, 3, "none")
    for x, y in (xy(p), xy(q)):
        out.append(f'<circle cx="{x:.1f}" cy="{y:.1f}" r="4" fill="{DIM}"/>')
    return (p[0] + q[0]) / 2, (p[1] + q[1]) / 2


out.append('<rect width="1640" height="1200" fill="#101a28"/>')
for i in range(-35, 36, 5):
    line((i, -35), (i, 35), "#1c2b40", 1, "none")
    line((-35, i), (35, i), "#1c2b40", 1, "none")
out.append(f'<g transform="translate({CX - b.CENTRE * S} {CY - b.CENTRE * S}) scale({S})" opacity=".82">{b.shapes(b.INK, b.CRIMSON)}</g>')
for r in (b.OUTER, b.INNER):
    out.append(f'<circle cx="{CX}" cy="{CY}" r="{r * S}" fill="none" stroke="{LINE}" stroke-width="1.2" stroke-dasharray="6 5"/>')
for v in (b.HALF, -b.HALF, b.INNER, -b.INNER):
    line(b.along(-34, v), b.along(34, v))
gap = [b.polar(b.INNER, a) for a in (0, 120, -120)]
for i in range(3):
    line(gap[i], gap[(i + 1) % 3], DIM)

text(40, 62, "SyncPlayer logo, blueprint", 40, weight=300)
text(40, 98, "All measurements are in units. The logo sits in a 64 by 64 box. Grid lines are 5 units apart.", 21, SOFT)

upper, _ = b.s_points()
note(measure(b.along(-20, b.HALF), b.along(-20, -b.HALF)), (30, 300), f"Spine: {2 * b.HALF:g}")
note(measure(b.polar(b.INNER, 100), b.polar(b.OUTER, 100)), (340, 1160), f"Ring: {b.OUTER - b.INNER:g}", "end")
note(measure((-b.FACE, -2), (b.GAP - b.FACE, -2)), (60, 1040), f"Gap: {b.GAP}, the same on every side")
note(b.polar(b.OUTER, -100), (330, 160), f"Outer radius: {b.OUTER}", "end")
note(b.polar(b.INNER, -95), (700, 160), f"Inner radius: {b.INNER}")
note(((upper[1][0] + upper[2][0]) / 2, (upper[1][1] + upper[2][1]) / 2), (880, 250), "Blade cut: parallel to the")
text(888, 290, "spine, touching the inner circle", 22, DIM)
note((b.INNER, 0), (1020, 600), "Gap corner:")
text(1028, 640, "on the inner", 22, DIM)
text(1028, 670, "circle", 22, DIM)
note(b.along(29, 0), (980, 980), f"Slope: {b.SLOPE}°")

X = 1180
text(X, 420, "How it is built", 28, weight=300)
for i, s in enumerate(("1. Two circles share one centre.", f"2. A spine {2 * b.HALF:g} wide crosses them at {b.SLOPE}°.",
                       "3. The ends of the S are cut parallel", "    to the spine.", "4. A triangle touching the inner circle",
                       "    is cleared from the spine.", f"5. The play button is that triangle,", f"    {b.GAP} smaller on every side.")):
    text(X, 458 + i * 31, s, 21)

for i, (name, bg, ink) in enumerate((("On dark", b.DARK, b.INK), ("On light", b.LIGHT, b.DARK))):
    x0 = X + i * 225
    out.append(f'<rect x="{x0}" y="760" width="205" height="205" fill="{bg}"/><g transform="translate({x0} 760) scale({205 / 64})">{b.shapes(ink, b.CRIMSON)}</g>')
    text(x0, 992, name, 20)
for i, (c, name) in enumerate(((b.INK, "Ink"), (b.CRIMSON, "Crimson"), (b.DARK, "Dark"), (b.SHADOW, "Shadow"))):
    x0 = X + i * 112
    out.append(f'<rect x="{x0}" y="1042" width="98" height="44" fill="{c}" stroke="#5b7fa8"/>')
    text(x0, 1110, name, 17)
    text(x0, 1132, c, 17, SOFT)

Path(__file__).with_name("blueprint.svg").write_text(
    '<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 1640 1200" font-family="Nunito Sans, Segoe UI, sans-serif">' + "".join(out) + "</svg>\n",
    encoding="utf-8", newline="\n")

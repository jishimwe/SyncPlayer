# SyncPlayer logo

An S ribbon woven through a play button. It is the app's launcher icon: `build.py` also writes the
Android files `launcher_v1_foreground.xml`, `launcher_v1_monochrome.xml` and `launcher_v1_background.xml`.

`canvas.json` and the `.dc.html` files next to it are an earlier exploration, kept for reference. The
logo they call "current" is the old one.

## Files

| File | Use it for |
|------|------------|
| `final/syncplayer.svg` | The logo on dark backgrounds, drawn 96 px wide or more |
| `final/syncplayer-on-light.svg` | The same, on light backgrounds |
| `final/syncplayer-small.svg` | Dark backgrounds, below 96 px |
| `final/syncplayer-small-on-light.svg` | Light backgrounds, below 96 px |
| `final/syncplayer-mono.svg` | One colour. Pasted into a page as inline SVG it takes the text colour around it; opened as a file it is black. The app's themed icon is the same drawing, in `launcher_v1_monochrome.xml` |
| `final/blueprint.svg`, `.png` | How the logo is built, with every measurement |
| `final/build.py`, `blueprint.py` | The source. All SVG files above come from the numbers at the top of `build.py` |
| `app/src/main/launcher_v1-playstore.png` | Store icon, 512 px. The app does not use it |

To change the logo, edit `build.py`, then run `python build.py` and `python blueprint.py`. Never edit
the SVG files by hand. The two PNG files are browser screenshots, so redo them by hand: `blueprint.png`
from `blueprint.svg`, and the store icon from the launcher foreground on its background, showing the
middle 72 dp of the canvas.

## Rules

- **Size means physical pixels**, of the logo's 72-unit box. At 96 px the thin gap is 1.3 px wide, about
  the least that stays clear. At 3.5 px per dp (the phone), a logo drawn 48 dp wide is 168 px and uses
  the standard version; one drawn 24 dp wide is 84 px and uses the small one. Do not go below 24 px.
- **One colour always uses `syncplayer-mono.svg`**, at any size.
- **Colours:** ink `#e6e1e1` and crimson `#ff1d58` on `#141313` or `#201f1f`. On light backgrounds
  the S becomes `#201f1f`. Crimson belongs to the play button only.
- **Contrast:** crimson is 4.9:1 on `#141313`, 4.4:1 on `#201f1f` and 3.3:1 on `#f3f0f0`. That is enough for a logo, not
  for small text on light.
- **Clear space:** keep 7 units free around the logo, the thickness of the S. A launcher icon follows
  Android's own margins instead.
- **Launcher icon:** the logo is 56 dp across, centred on the 108 dp canvas. Android's safe zone would
  allow 66, but on the tablet that looked too big beside other apps. It uses the standard version at
  every size, an accepted exception to the size rule: in a 48 dp icon the thin gap is about 1.9 px on
  the phone, but just under 1 px on the tablet (1.75 px per dp).
- **Do not** rotate, mirror, stretch, outline or add shadows, change the gaps, or close the circle.
  A closed circle with this diagonal looks like a "no play" sign.

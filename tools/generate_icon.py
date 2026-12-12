"""Generate Puck's adaptive launcher icon drawables and a preview SVG.

Every element sits on the vertical axis (x = 54) or is symmetric about it, so
the mark is optically centred in circle, squircle, and square launcher masks.
"""
import os

REPO_ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))

# Base geometry on a 512x512 grid, scaled to a 46dp pill on a 108dp canvas.
SCALE = 46.0 / 344.0
CX, CY = 54.0, 54.0

PILL_W, PILL_H, PILL_R = 136.0 * SCALE, 344.0 * SCALE, 50.0 * SCALE
PAD_CY, PAD_R = -104.0 * SCALE, 50.0 * SCALE
DISC_R = PAD_R * 0.56
DOT_R = 14.0 * SCALE
COLS = (-30.0 * SCALE, 30.0 * SCALE)
ROWS = (-14.0 * SCALE, 34.0 * SCALE, 82.0 * SCALE)
CAP_X, CAP_Y0, CAP_Y1, CAP_R = (
    30.0 * SCALE,
    20.0 * SCALE,
    96.0 * SCALE,
    14.0 * SCALE,
)


def _circle(cx, cy, r):
    return (
        f"M{cx - r:.2f},{cy:.2f} a{r:.2f},{r:.2f} 0 1 0 {2 * r:.2f},0 "
        f"a{r:.2f},{r:.2f} 0 1 0 {-2 * r:.2f},0 Z"
    )


def _rrect(x, y, w, h, r):
    return (
        f"M{x + r:.2f},{y:.2f} H{x + w - r:.2f} A{r:.2f},{r:.2f} 0 0 1 {x + w:.2f},{y + r:.2f} "
        f"V{y + h - r:.2f} A{r:.2f},{r:.2f} 0 0 1 {x + w - r:.2f},{y + h:.2f} "
        f"H{x + r:.2f} A{r:.2f},{r:.2f} 0 0 1 {x:.2f},{y + h - r:.2f} "
        f"V{y + r:.2f} A{r:.2f},{r:.2f} 0 0 1 {x + r:.2f},{y:.2f} Z"
    )


pill = _rrect(CX - PILL_W / 2, CY - PILL_H / 2, PILL_W, PILL_H, PILL_R)
holes = [
    _circle(CX, CY + PAD_CY, PAD_R),
    _circle(CX + COLS[0], CY + ROWS[0], DOT_R),
    _circle(CX + COLS[1], CY + ROWS[0], DOT_R),
    _circle(CX + COLS[0], CY + ROWS[1], DOT_R),
    _circle(CX + COLS[0], CY + ROWS[2], DOT_R),
    _rrect(CX + CAP_X - CAP_R, CY + CAP_Y0, 2 * CAP_R, CAP_Y1 - CAP_Y0, CAP_R),
]
glyph = pill + " " + " ".join(holes)
disc = _circle(CX, CY + PAD_CY, DISC_R)

foreground = f'''<?xml version="1.0" encoding="utf-8"?>
<!--
  Puck remote-pill mark matching the store listing icon: symmetric about
  x = 54, subtle #FFFFFF -> #E8E9F0 vertical sheen, buttons cut out with
  evenOdd, and the #AAC7FF accent disc centred in the clickpad ring.
-->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillType="evenOdd"
        android:pathData="{glyph}">
        <aapt:attr name="android:fillColor">
            <gradient
                android:type="linear"
                android:startX="54"
                android:startY="31"
                android:endX="54"
                android:endY="77">
                <item android:offset="0" android:color="#FFFFFFFF" />
                <item android:offset="1" android:color="#FFE8E9F0" />
            </gradient>
        </aapt:attr>
    </path>
    <path
        android:fillColor="#AAC7FF"
        android:pathData="{disc}" />
</vector>
'''

monochrome = f'''<?xml version="1.0" encoding="utf-8"?>
<!--
  Flat single-colour silhouette for Android 13+ themed icons. Same symmetric
  x = 54 geometry as ic_launcher_foreground without the colour disc accent.
-->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#FFFFFF"
        android:fillType="evenOdd"
        android:pathData="{glyph}" />
</vector>
'''

background = '''<?xml version="1.0" encoding="utf-8"?>
<!--
  Adaptive icon background matching the store icon: #121316 charcoal base with
  the subtle #2A2C31 radial lift behind the mark.
-->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:aapt="http://schemas.android.com/aapt"
    android:width="108dp"
    android:height="108dp"
    android:viewportWidth="108"
    android:viewportHeight="108">
    <path
        android:fillColor="#121316"
        android:pathData="M0,0 H108 V108 H0 Z" />
    <path android:pathData="M0,0 H108 V108 H0 Z">
        <aapt:attr name="android:fillColor">
            <gradient
                android:type="radial"
                android:centerX="54"
                android:centerY="48.09"
                android:gradientRadius="42.19">
                <item android:offset="0" android:color="#D92A2C31" />
                <item android:offset="1" android:color="#002A2C31" />
            </gradient>
        </aapt:attr>
    </path>
</vector>
'''

svg = f'''<svg xmlns="http://www.w3.org/2000/svg" width="432" height="432" viewBox="0 0 108 108">
  <defs>
    <radialGradient id="lift" cx="54" cy="48.09" r="42.19" gradientUnits="userSpaceOnUse">
      <stop offset="0" stop-color="#2A2C31" stop-opacity="0.85"/>
      <stop offset="1" stop-color="#2A2C31" stop-opacity="0"/>
    </radialGradient>
    <linearGradient id="face" x1="54" y1="31" x2="54" y2="77" gradientUnits="userSpaceOnUse">
      <stop offset="0" stop-color="#FFFFFF"/>
      <stop offset="1" stop-color="#E8E9F0"/>
    </linearGradient>
  </defs>
  <rect width="108" height="108" fill="#121316"/>
  <rect width="108" height="108" fill="url(#lift)"/>
  <path fill="url(#face)" fill-rule="evenodd" d="{glyph}"/>
  <path fill="#AAC7FF" d="{disc}"/>
</svg>
'''

drawables = os.path.join(REPO_ROOT, "app/src/main/res/drawable")
fg_path = os.path.join(drawables, "ic_launcher_foreground.xml")
mono_path = os.path.join(drawables, "ic_launcher_monochrome.xml")
bg_path = os.path.join(drawables, "ic_launcher_background.xml")
svg_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "icon_check.svg")

open(fg_path, "w").write(foreground)
open(mono_path, "w").write(monochrome)
open(bg_path, "w").write(background)
open(svg_path, "w").write(svg)
print(f"wrote {fg_path}")
print(f"wrote {mono_path}")
print(f"wrote {bg_path}")
print(f"wrote {svg_path}")

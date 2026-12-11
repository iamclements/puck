"""Generate Fastlane store graphics for F-Droid, IzzyOnDroid, and Google Play.

Produces:
  - fastlane/metadata/android/en-US/images/icon.png            (512x512 full-bleed)
  - fastlane/metadata/android/en-US/images/featureGraphic.png  (1024x500)
  - fastlane/metadata/android/en-US/images/phoneScreenshots/   (ordered copies)

Uses Puck's own bundled OFL fonts, brand palette (PuckTheme.kt), launcher-icon
geometry (generate_icon.py), and live demo screenshot (docs/screenshots/).
"""
from pathlib import Path
import shutil
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
FONTS_DIR = ROOT / "app/src/main/res/font"
SHOTS_DIR = ROOT / "docs/screenshots"
IMAGES_DIR = ROOT / "fastlane/metadata/android/en-US/images"
PHONE_DIR = IMAGES_DIR / "phoneScreenshots"

# Launcher icon proportions (identical to tools/generate_icon.py & preview_icon.py).
ICON_BG = (16, 16, 20, 255)      # @color/ic_launcher_background (#101014)
WHITE = (255, 255, 255, 255)
BODY_W_REL, BODY_H_REL = 0.235, 0.62
PAD = dict(cx=0.465, cy=0.229, r=0.37)
DOTS_ROW = dict(lx=0.296, rx=0.661, y=0.466, r=0.113)
LEFT_DOTS = (0.598, 0.729)
CAPSULE = dict(x0=0.557, x1=0.783, y0=0.559, y1=0.788)

# Brand dark palette (from PuckTheme.kt / PuckFallbackDark).
BG = (18, 19, 22, 255)                 # #121316
SURFACE_LOW = (26, 27, 31, 255)        # #1A1B1F
SURFACE = (31, 32, 37, 255)            # #1F2025
SURFACE_HIGH = (42, 44, 49, 255)       # #2A2C31
PRIMARY = (170, 199, 255, 255)         # #AAC7FF
PRIMARY_CONTAINER = (40, 71, 119, 255) # #284777
ON_BG = (227, 226, 230, 255)           # #E3E2E6
ON_SURFACE_VAR = (196, 198, 208, 255)  # #C4C6D0
OUTLINE = (142, 144, 153, 255)         # #8E9099
OUTLINE_VAR = (68, 71, 79, 255)        # #44474F

ORDERED_SCREENSHOTS = [
    ("1_remote.png", "remote.png"),
    ("2_remote_dark.png", "remote_dark.png"),
    ("3_devices.png", "devices.png"),
    ("4_apps.png", "apps.png"),
    ("5_widgets.png", "widgets.png"),
    ("6_settings.png", "settings.png"),
]


def load_font(filename: str, size: int, axes: list[float] | None = None) -> ImageFont.FreeTypeFont:
    font = ImageFont.truetype(str(FONTS_DIR / filename), size)
    if axes is not None and hasattr(font, "set_variation_by_axes"):
        font.set_variation_by_axes(axes)
    return font


def build_icon(out_path: Path, size: int = 512) -> None:
    """512x512 full-bleed PNG icon (no pre-baked rounded corners)."""
    s = 4
    canvas = size * s
    # Size the mark for a 512x512 store listing icon (not an uncropped 108dp
    # adaptive canvas): bold at list-thumbnail scale while staying comfortably
    # inside circular and squircle masks.
    visible = canvas * 0.90

    img = Image.new("RGBA", (canvas, canvas), ICON_BG)
    d = ImageDraw.Draw(img)

    bw = visible * BODY_W_REL
    bh = visible * BODY_H_REL
    x0 = (canvas - bw) / 2.0
    y0 = (canvas - bh) / 2.0

    d.rounded_rectangle([x0, y0, x0 + bw, y0 + bh], radius=bw * 0.30, fill=WHITE)

    def px(rx: float, ry: float) -> tuple[float, float]:
        return x0 + rx * bw, y0 + ry * bh

    cx, cy = px(PAD["cx"], PAD["cy"])
    r = PAD["r"] * bw
    d.ellipse([cx - r, cy - r, cx + r, cy + r], fill=ICON_BG)

    r = DOTS_ROW["r"] * bw
    for rx in (DOTS_ROW["lx"], DOTS_ROW["rx"]):
        bx, by = px(rx, DOTS_ROW["y"])
        d.ellipse([bx - r, by - r, bx + r, by + r], fill=ICON_BG)

    for ry in LEFT_DOTS:
        bx, by = px(DOTS_ROW["lx"], ry)
        d.ellipse([bx - r, by - r, bx + r, by + r], fill=ICON_BG)

    ax, ay = px(CAPSULE["x0"], CAPSULE["y0"])
    bx2, by2 = px(CAPSULE["x1"], CAPSULE["y1"])
    d.rounded_rectangle([ax, ay, bx2, by2], radius=(bx2 - ax) / 2.0, fill=ICON_BG)

    final = img.resize((size, size), Image.LANCZOS).convert("RGB")
    final.save(out_path, format="PNG", optimize=True)


def build_feature_graphic(out_path: Path, width: int = 1024, height: int = 500) -> None:
    """1024x500 feature graphic following Puck's disc-system dark theme."""
    s = 2
    w, h = width * s, height * s
    canvas = Image.new("RGBA", (w, h), BG)

    # Subtle ambient tonal glow behind the phone (quiet, not glossy).
    glow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow)
    gd.ellipse(
        [int(520 * s), int(-80 * s), int(1120 * s), int(560 * s)],
        fill=(40, 71, 119, 85),
    )
    gd.ellipse(
        [int(-120 * s), int(240 * s), int(380 * s), int(640 * s)],
        fill=(40, 71, 119, 38),
    )
    glow = glow.filter(ImageFilter.GaussianBlur(radius=95 * s))
    canvas = Image.alpha_composite(canvas, glow)

    # Subtle concentric disc rings on the right, echoing Puck's empty-state radar.
    rings = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    rd = ImageDraw.Draw(rings)
    rcx, rcy = 795 * s, 265 * s
    for radius, alpha in ((190 * s, 45), (275 * s, 30), (360 * s, 18)):
        rd.ellipse(
            [rcx - radius, rcy - radius, rcx + radius, rcy + radius],
            outline=(170, 199, 255, alpha),
            width=int(1.5 * s),
        )
    canvas = Image.alpha_composite(canvas, rings)

    # Generic Android phone frame on the right showing the live dark remote UI.
    shot = Image.open(SHOTS_DIR / "remote_dark.png").convert("RGBA")
    # Crop out the Android status bar (top ~40px) and gesture pill (bottom ~28px)
    # so the frame presents pure Puck UI cleanly.
    sw, sh = shot.size
    shot_crop = shot.crop((0, int(sh * 0.036), sw, int(sh * 0.972)))

    screen_w = int(248 * s)
    screen_h = int(screen_w * (shot_crop.height / shot_crop.width))
    shot_scaled = shot_crop.resize((screen_w, screen_h), Image.LANCZOS)

    bezel = int(12 * s)
    phone_w = screen_w + bezel * 2
    phone_h = screen_h + bezel * 2
    phone_x = int(655 * s)
    phone_y = int(38 * s)

    # Soft shadow beneath the phone frame.
    shadow = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shadow)
    sd.rounded_rectangle(
        [phone_x - 6 * s, phone_y + 10 * s, phone_x + phone_w + 6 * s, phone_y + phone_h + 16 * s],
        radius=38 * s,
        fill=(0, 0, 0, 150),
    )
    shadow = shadow.filter(ImageFilter.GaussianBlur(radius=22 * s))
    canvas = Image.alpha_composite(canvas, shadow)

    # Outer frame + hairline highlight.
    d = ImageDraw.Draw(canvas)
    d.rounded_rectangle(
        [phone_x, phone_y, phone_x + phone_w, phone_y + phone_h],
        radius=34 * s,
        fill=SURFACE,
        outline=OUTLINE_VAR,
        width=int(1.5 * s),
    )

    # Rounded mask for the inner screenshot.
    mask = Image.new("L", (screen_w, screen_h), 0)
    md = ImageDraw.Draw(mask)
    md.rounded_rectangle([0, 0, screen_w, screen_h], radius=24 * s, fill=255)
    canvas.paste(shot_scaled, (phone_x + bezel, phone_y + bezel), mask)

    # Subtle inner edge around screenshot.
    d.rounded_rectangle(
        [phone_x + bezel, phone_y + bezel, phone_x + bezel + screen_w, phone_y + bezel + screen_h],
        radius=24 * s,
        outline=(255, 255, 255, 22),
        width=int(1 * s),
    )

    # Left column typography (kept comfortably inside Play/F-Droid safe margins).
    left_x = int(76 * s)

    # Disc logo + lowercase "puck" wordmark (mirrors DeviceListScreen header).
    disc_d = int(46 * s)
    disc_y = int(117 * s)
    d.ellipse([left_x, disc_y, left_x + disc_d, disc_y + disc_d], fill=PRIMARY)

    # Optical size 72, Weight 800, Width 100
    f_wordmark = load_font("bricolage_grotesque.ttf", int(78 * s), [72, 800, 100])
    word_x = left_x + disc_d + int(18 * s)
    # Vertically align lowercase wordmark with the disc center.
    d.text((word_x, disc_y - int(27 * s)), "puck", font=f_wordmark, fill=ON_BG)

    # Main value proposition.
    f_headline = load_font("instrument_sans.ttf", int(34 * s), [100, 600])
    d.text((left_x, int(202 * s)), "Remote for Apple TV", font=f_headline, fill=ON_BG)

    # Supporting line.
    f_sub = load_font("instrument_sans.ttf", int(22 * s), [100, 400])
    d.text(
        (left_x, int(252 * s)),
        "Talks straight over your Wi-Fi. No account, no ads.",
        font=f_sub,
        fill=ON_SURFACE_VAR,
    )

    # Feature pills (raised disc-system pills).
    f_pill = load_font("instrument_sans.ttf", int(18 * s), [100, 500])
    pills = ["Trackpad & D-pad", "Multi-TV", "Open source"]
    px = left_x
    py = int(312 * s)
    pill_h = int(40 * s)
    pad_x = int(18 * s)
    for label in pills:
        bbox = d.textbbox((0, 0), label, font=f_pill)
        tw = bbox[2] - bbox[0]
        th = bbox[3] - bbox[1]
        pw = tw + pad_x * 2
        d.rounded_rectangle(
            [px, py, px + pw, py + pill_h],
            radius=pill_h // 2,
            fill=SURFACE_HIGH,
            outline=OUTLINE_VAR,
            width=int(1.2 * s),
        )
        d.text(
            (px + pad_x, py + (pill_h - th) // 2 - bbox[1]),
            label,
            font=f_pill,
            fill=ON_BG,
        )
        px += pw + int(12 * s)

    # Trademark disclaimer in subtle monospace.
    f_mono = load_font("jetbrains_mono.ttf", int(13 * s), [500])
    d.text(
        (left_x, int(420 * s)),
        "APACHE 2.0  ·  NOT AFFILIATED WITH APPLE INC.",
        font=f_mono,
        fill=OUTLINE,
    )

    final = canvas.resize((width, height), Image.LANCZOS).convert("RGB")
    final.save(out_path, format="PNG", optimize=True)


def sync_screenshots() -> None:
    PHONE_DIR.mkdir(parents=True, exist_ok=True)
    for dest_name, src_name in ORDERED_SCREENSHOTS:
        shutil.copy2(SHOTS_DIR / src_name, PHONE_DIR / dest_name)


def main() -> None:
    IMAGES_DIR.mkdir(parents=True, exist_ok=True)
    build_icon(IMAGES_DIR / "icon.png")
    build_feature_graphic(IMAGES_DIR / "featureGraphic.png")
    sync_screenshots()
    print(f"wrote {IMAGES_DIR / 'icon.png'}")
    print(f"wrote {IMAGES_DIR / 'featureGraphic.png'}")
    print(f"copied {len(ORDERED_SCREENSHOTS)} screenshots -> {PHONE_DIR}")


if __name__ == "__main__":
    main()

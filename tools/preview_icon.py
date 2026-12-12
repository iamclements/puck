"""Render launcher-icon mask previews using the symmetric Puck remote mark."""
from PIL import Image, ImageDraw
import os

S = 4                      # supersampling factor
CANVAS = 432               # adaptive-icon canvas (108dp @ 4x)
VISIBLE = 288              # circle mask diameter (72dp @ 4x)
SCALE = (46.0 / 344.0) * 4 * S  # 108dp -> CANVAS * S


def draw_remote(bg, body, hole, accent=None):
    """Render one icon at CANVAS size with the given colours."""
    size = CANVAS * S
    cx = cy = size / 2
    img = Image.new("RGBA", (size, size), bg)
    d = ImageDraw.Draw(img)

    bw, bh, br = 136 * SCALE, 344 * SCALE, 50 * SCALE
    x0, y0 = cx - bw / 2, cy - bh / 2
    d.rounded_rectangle([x0, y0, x0 + bw, y0 + bh], radius=br, fill=body)

    # Clickpad ring + optional accent disc
    py = cy - 104 * SCALE
    pr = 50 * SCALE
    d.ellipse([cx - pr, py - pr, cx + pr, py + pr], fill=hole)
    if accent is not None:
        dr = pr * 0.56
        d.ellipse([cx - dr, py - dr, cx + dr, py + dr], fill=accent)

    # Symmetric button columns
    dot_r = 14 * SCALE
    for col, row in [(-30, -14), (30, -14), (-30, 34), (-30, 82)]:
        bx, by = cx + col * SCALE, cy + row * SCALE
        d.ellipse([bx - dot_r, by - dot_r, bx + dot_r, by + dot_r], fill=hole)

    # Volume rocker
    rx = cx + 30 * SCALE
    d.rounded_rectangle(
        [rx - dot_r, cy + 20 * SCALE, rx + dot_r, cy + 96 * SCALE],
        radius=dot_r,
        fill=hole,
    )

    return img.resize((CANVAS, CANVAS), Image.LANCZOS)


def mask(img, shape):
    m = Image.new("L", (CANVAS * S, CANVAS * S), 0)
    md = ImageDraw.Draw(m)
    if shape == "circle":
        inset = (CANVAS - VISIBLE) / 2 * S
        md.ellipse([inset, inset, CANVAS * S - inset, CANVAS * S - inset], fill=255)
    else:  # squircle-ish
        inset = (CANVAS - VISIBLE * 1.06) / 2 * S
        md.rounded_rectangle(
            [inset, inset, CANVAS * S - inset, CANVAS * S - inset],
            radius=VISIBLE * 0.28 * S, fill=255)
    m = m.resize((CANVAS, CANVAS), Image.LANCZOS)
    out = Image.new("RGBA", (CANVAS, CANVAS), (0, 0, 0, 0))
    out.paste(img, (0, 0), m)
    return out


VARIANTS = [
    ("A  Charcoal + Accent", (18, 19, 22, 255), (244, 245, 250, 255), (18, 19, 22, 255), (170, 199, 255, 255)),
    ("B  Charcoal Flat",     (18, 19, 22, 255), (255, 255, 255, 255), (18, 19, 22, 255), None),
    ("C  Blue",              (40, 71, 119, 255), (255, 255, 255, 255), (40, 71, 119, 255), (170, 199, 255, 255)),
]

pad, label_h = 28, 34
sheet_w = pad + len(VARIANTS) * (CANVAS + pad)
sheet_h = label_h + pad + (CANVAS + pad) * 2
sheet = Image.new("RGBA", (sheet_w, sheet_h), (245, 245, 248, 255))
sd = ImageDraw.Draw(sheet)

for i, (name, bg, body, hole, accent) in enumerate(VARIANTS):
    icon = draw_remote(bg, body, hole, accent)
    x = pad + i * (CANVAS + pad)
    sd.text((x + 6, 10), name, fill=(30, 30, 35, 255))
    sheet.paste(mask(icon, "circle"), (x, label_h), mask(icon, "circle"))
    sheet.paste(mask(icon, "squircle"), (x, label_h + CANVAS + pad),
                mask(icon, "squircle"))

sd.text((pad, label_h + CANVAS + pad // 3), "circle mask", fill=(90, 90, 95, 255))
out_path = os.path.join(os.path.dirname(os.path.abspath(__file__)), "icon_preview.png")
sheet.save(out_path)
print(f"wrote preview {sheet.size} -> {out_path}")

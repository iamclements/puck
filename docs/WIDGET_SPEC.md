# Puck widgets — engineering spec

There are two home-screen widgets (**Room**, **Rooms**) plus two
surfaces that aren't widgets (**Quick Settings tile**, **pinned shortcuts**). The visual
reference is the **Widgets** page of the Puck design canvas: every size, light and dark,
bright and dark wallpaper, dynamic and brand colour, the edge states, a 2× anatomy with tap
targets, and launcher stress tests.

Units: **dp** for sizes, **sp** for text. Everything below is RemoteViews-safe: Linear,
Frame and RelativeLayout, TextView, ImageView, `<shape>` and vector
drawables, colour state lists with alpha. Nothing uses blur, shadows, runtime gradients,
custom fonts or animation.

Both widgets are shortcuts: tapping one opens a remote. Neither sends commands to a TV.
Earlier builds had control buttons and an Action button widget; both were removed because
they didn't work well enough.

---

## 1. Shared foundations

### 1.1 Colour tokens

All colours are resources. Brand values go in `values/` and `values-night/`. Dynamic
values go in `values-v31/` and `values-night-v31/` and point at `@android:color/system_*`.

| Resource (`@color/…`) | Light, API 31+ | Dark, API 31+ | Brand light | Brand dark | Used for |
|---|---|---|---|---|---|
| `puck_w_surface` | `system_neutral1_50` | `system_neutral1_900` | `#F0F0F7` | `#1D1E23` | Card fill (2x1 and up), state fills |
| `puck_w_on_surface` | `system_neutral1_900` | `system_neutral1_100` | `#1A1B20` | `#E3E2E6` | Names, titles |
| `puck_w_on_surface_variant` | `system_neutral2_700` | `system_neutral2_200` | `#44474E` | `#C4C6D0` | Model line, hints, dashed set-up marks |
| `puck_w_outline` | `system_neutral2_200` | `system_neutral2_700` | `#C4C6D0` | `#44474F` | Card stroke, "Add TV" dashes |
| `puck_w_tile` | `system_accent1_100` | `system_accent1_700` | `#D6E3FF` | `#284777` | 1x1 fill, mark tiles |
| `puck_w_glyph` | `system_accent1_700` | `system_accent1_100` | `#284777` | `#D6E3FF` | Remote glyph, ring, 1x1 name |
| `puck_w_hero` | `system_accent1_600` | `system_accent1_200` | `#3D5F90` | `#AAC7FF` | Last-used dot |
| `puck_w_error` | `#BA1A1A` | `#FFB4AB` | `#BA1A1A` | `#FFB4AB` | Removed badge, "No longer paired" line |
| `puck_w_on_error` | `#FFFFFF` | `#690005` | `#FFFFFF` | `#690005` | "!" in the badge |

**Light and dark tiles are swapped on purpose.** The brief gives tile `#284777` with glyph
`#D6E3FF`. That stays as the **dark** theme. In the light theme the pair inverts (light
tile, dark glyph), which is how Android's own themed icons behave. If you want the dark
tile in both themes, swap the two light-column values for `tile` and `glyph`; nothing else
changes.

**Alpha variants.** These are colour state lists in `res/color/`, each a single `<item
android:color="…" android:alpha="…"/>`. They work on API 23 and up.

| `@color/…` | Base | Light alpha | Dark alpha (`res/color-night/`) |
|---|---|---|---|
| `puck_w_ring` | `puck_w_glyph` | 0.40 | 0.40 |
| `puck_w_card_stroke` | `puck_w_outline` | 0.80 | 0.60 |
| `puck_w_tile_stroke` | `puck_w_glyph` | 0.12 | 0.15 |
| `puck_w_key` | `#FFFFFF` (light) / `puck_w_on_surface` (dark) | 0.70 | 0.07 |

**Contrast** (checked on the brand values; dynamic tones are tone-matched and come out at
least as high):
* Body text on its fill is 7:1 or better.
* `error` on `surface` is 5.5:1 or better.

No text ever sits directly on the wallpaper.

### 1.2 Type

There are no custom fonts. Use `sans-serif` for regular and `sans-serif-medium` for medium
and semibold; these map to the OEM's system face. Every TextView sets `maxLines`,
`ellipsize="end"` and `includeFontPadding="false"`.

| Role | Size | Weight | Lines |
|---|---|---|---|
| 1x1 name | 11sp, line height 13sp | medium | 2, centred |
| Card name | 14sp | medium | 2 |
| Secondary line (model, set-up hint, "No longer paired") | 11.5sp | regular | 1 |
| Rooms key name | 11.5sp, 12sp when keys are 72dp tall or more | medium; the last-used key uses `sans-serif-medium` + bold style (600) | 1 |

### 1.3 Shape, mark and icons

* **Widget background.** The root view has `android:id="@android:id/background"`.
  * Radius is `@android:dimen/system_app_widget_background_radius` on API 31+, otherwise
    22dp.
  * Plus the 1dp stroke described per widget.
* **Inner tiles** (the mark tile and the Rooms keys): the radius given per element.
* **Mark** = ring + glyph:
  * Ring: an `oval` shape with a 1.5dp stroke in `puck_w_ring`.
  * Glyph: `ic_widget_remote.xml`, the pill with three cut-out dots (even-odd fill), tinted
    `puck_w_glyph`.
  * ImageViews are exact dp with `scaleType="centerInside"`, never `fitXY`.
* **Icons:** 24×24 viewport vectors with 2.1–2.4 stroke. Each needs a content description.
  * `ic_w_add`: plus.

  Nothing from Apple, tvOS or SF Symbols.

### 1.4 Sizing model

* **Android 12+:** build `RemoteViews(Map<SizeF, RemoteViews>)` from the breakpoint tables
  below. The system shows the largest entry that fits.
* **Android 8–11:** in `onAppWidgetOptionsChanged` and `onUpdate`, read
  `OPTION_APPWIDGET_MIN_WIDTH` and `OPTION_APPWIDGET_MIN_HEIGHT`. Use the smaller pair to
  stay safe in both orientations. Pick the same breakpoint by hand.
* Breakpoints always use the **reported dp size, never cell counts**. Cells differ between
  launchers.
* Content never scales. Only fills use `match_parent`; content is centred with
  `gravity`.
* When space runs out, drop secondary lines first (set them `GONE`), then shrink the mark
  tile from 56 to 44. Tap targets never shrink below 48dp.

---

## 2. Room

**Provider:**
* `targetCellWidth="1" targetCellHeight="1"`, `minWidth="40dp" minHeight="40dp"`,
  `resizeMode="horizontal|vertical"`.
* `widgetFeatures="reconfigurable|configuration_optional"` (API 31+).
* `previewLayout="@layout/widget_room_preview"` (the card with "Your TV").
* `previewImage` PNG of the same card for API 26–30.
* Description: "One tap to open a TV's remote."

**Config:** if exactly one TV is paired, bind it automatically and skip the picker.
Otherwise show the picker.

### 2.1 Breakpoints

Here *w* and *h* are the reported widget size.

| Layout | When | Contents |
|---|---|---|
| **micro** | h < 72 or w < 64, and w < 110 | Mark only |
| **tile** (1x1) | w < 110 | Mark and name |
| **card** (2x1 and up) | w ≥ 110 | Tile, name and model |

The card is the largest layout. In a wider or taller space it stretches its fill and keeps
the content centred.

A card with h < 76 uses the **short** variant:
* Tile shrinks from 56 to 44 (radius 14, ring 30, glyph 18).
* Model line `GONE`.
* Padding 8 instead of 10.

### 2.2 Layouts

**micro**
* Fill: `tile`, radius 18, 1dp `tile_stroke`.
* Content: mark (ring 34, glyph 20), centred.
* The name goes into `contentDescription`.

**tile (1x1), designed at 76×84**
* Fill: `tile`, with the system radius (fallback 22) and a 1dp `tile_stroke`.
* Padding: 8 top, 6 sides, 7 bottom.
* A vertical stack, centred:
  * Ring 34 (1.5 stroke, `ring`) holding glyph 20.
  * 5dp gap.
  * Name: 11sp medium, line height 13sp, `maxLines=2`, centred, colour `glyph`.

**card (2x1), 164×84**
* Fill: `surface`, with a 1dp `card_stroke`. Padding 10.
* Horizontal row:
  * Tile 56 (radius 16, fill `tile`) holding ring 38 and glyph 22.
  * 10dp gap.
  * A text column:
    * Name: 14sp medium, 2 lines, line height 17.
    * Model: 11.5sp, `on_surface_variant`, 1 line, 2dp below.

### 2.3 Tap targets

| Target | Action | contentDescription |
|---|---|---|
| Whole widget | Open the remote for this TV: activity `PendingIntent` with the TV id | "Open Living Room remote" |

### 2.4 States

**No TV chosen.** Happens with `configuration_optional`, a cancelled config, or a restore
from backup.
* Fill: `surface`.
* 1x1:
  * A ring 34 with a 1.5 **dashed** stroke (`dashWidth 3dp`, `dashGap 2.5dp`) in
    `on_surface_variant`, with `ic_w_add` (18) inside.
  * Label "Choose TV": 11sp medium, `on_surface`.
* 2x1:
  * A 56 rounded square (radius 16) with the same dashed stroke and add icon 22.
  * "Choose a TV" (14sp medium) and "Tap to set up" (11.5sp).
* Micro: the dashed ring only.
* **Tap** opens the configure activity for this widget id.

**TV removed** (the stored id isn't paired any more).
* Fill: `surface`.
* Mark: ring in `muted_ring`, glyph in `on_surface_variant`.
* Badge: 16dp, filled `error`, with "!" (11sp bold, `on_error`) and a 2dp ring in
  `surface`. It sits at the ring's top right (offset right −5, top −4).
* Name in `on_surface_variant`.
* 2x1: the tile becomes a 1.5 `outline` stroke with no fill, and the secondary line reads
  "No longer paired" (11.5sp medium, `error`).
* **Tap** opens the configure activity.
* When a TV is forgotten in the app, push an update to every widget instance.

### 2.5 Minimum cells

* micro works down to 40×40.
* tile needs 64×72.
* card needs 110×56 (short variant).

---

## 3. Rooms

**Provider:**
* `targetCellWidth="2" targetCellHeight="1"`, `minWidth="110dp" minHeight="40dp"`,
  `resizeMode="horizontal|vertical"`.
* `widgetFeatures="reconfigurable|configuration_optional"`.
* Description: "All your TVs. Tap a room to open its remote."

**Hide it until a second TV is paired.**
* Disable the receiver with `PackageManager.setComponentEnabledSetting` while fewer than 2
  TVs are paired **and** `getAppWidgetIds()` for it is empty.
* Never disable it while instances exist, because that breaks them.
* Re-enable it when the second TV is paired.

**Config** (optional): choose which rooms appear and in what order. By default, all paired
TVs ordered by last use.

### 3.1 Breakpoints

Cols = how many keys fit across. Rows = 1 if h < 150, otherwise 2.

| Size | Keys |
|---|---|
| w < 230 | 2 across (a 2×2 when h ≥ 150) |
| w ≥ 230 | 4 across (4×2 when h ≥ 150) |

* Rooms fill the keys in order.
* If there's a free slot, the **last** slot is "Add TV".
* If there are more rooms than slots, show the first *n* in configured order. Show no
  overflow indicator; the config sets which rooms show.

### 3.2 Layout

* Fill: `surface`, with a 1dp `card_stroke` and the system radius. Padding 10.
* Keys share the width equally, with 6dp gaps both ways.
* **Key:**
  * Fill `key`, radius 18.
  * Vertical stack, centred:
    * Mark tile: 34 radius 11 with glyph 18, or 38 radius 12 with glyph 20 when the key
      is at least 72 tall. Fill `tile`, glyph `glyph`, no ring.
    * Gap 4 (small) or 6 (large).
    * Name: 11.5 or 12sp medium, 1 line, side padding 4.
* **Last-used key:**
  * Name in bold (600).
  * A 7dp `hero` dot, inset 7 top and 8 right (8 and 9 on large keys).
  * "Last used" is a timestamp saved whenever a remote opens. Refresh all Rooms instances
    when it changes.
* **Add TV key:**
  * No fill, with a 1.5 dashed `outline` stroke.
  * `ic_w_add` in `on_surface_variant`.
  * Label "Add TV" in `on_surface_variant`.
* **Short (h < 68):**
  * Card padding 6.
  * Mark tiles `GONE`, so keys show the name only.
  * Each key's clickable area is its whole column, padding included, so it stays at least
    48 tall.

### 3.3 Tap targets

* Each key opens its room's remote. contentDescription: "Open Bedroom remote".
* Add TV opens pairing. contentDescription: "Pair another TV".

### 3.4 States

* **One TV paired** (it was placed with 2+, then some were forgotten): one room key plus
  Add TV.
* **No TVs paired:** the whole widget becomes one tap target that opens pairing.
  * A dashed 48 rounded square (radius 16) with add icon 22.
  * "No TVs yet" (14sp medium) and "Tap to pair one in Puck" (11.5sp).
* **A TV is removed:** it drops out and the remaining keys reflow. No removed state is
  needed.

### 3.5 Minimum cells

* 110×56: two keys, name-only below 68 tall.
* Comfortable from 164×84.

---

## 4. Not widgets

* **Quick Settings tile (`TileService`):** one per saved TV.
  * Label = the TV's name, with a subtitle on API 29+.
  * Tap opens that TV's remote. Long-press chooses which TV the tile is pinned to.
  * The icon is the remote glyph.
* **Pinned shortcuts:**
  * `ShortcutManager.requestPinShortcut` from the device list ("Add to home screen") and
    from the app drawer's long-press ("Add [App] on Bedroom to home screen").
  * Publish dynamic shortcuts for the top 3 rooms, so they show on the launcher icon's
    long-press.

---

## 5. Launcher behaviour checklist

| Situation | Expected behaviour |
|---|---|
| Tall cells (One UI) | Fill stretches; content keeps its size and stays centred. |
| Short cells (dense grids) | micro / short variants (§2.1, §3.2). |
| Launcher adds ~8dp padding | No outer margin of our own; the next-smaller breakpoint applies. |
| Launcher clips to a larger radius | 10dp padding keeps content clear. |
| No label | Every widget draws its own name on its own fill. |
| Busy or matching wallpaper | Opaque fills plus a 1dp stroke keep the edge. |
| Font scale 200% (Android 14 non-linear) | Secondary lines go first, then the name wraps (2x1). Tile drops to 44. |
| Android 8–9 | Brand light only (no system dark mode). |
| Android 10–11 | Brand light and dark via `values-night`. |
| Picker | `previewLayout` (31+) / `previewImage` (26–30) with "Your TV". |

**Test matrix.** Pixel (stock), Samsung One UI (4×5 and 5×6), Xiaomi HyperOS, OnePlus
OxygenOS, Nothing OS and Motorola, on these configurations:
* API 26, 30, 31, 34 and the latest.
* Light and dark.
* Font scale 100% and 200%.
* A bright and a dark wallpaper.
* Sizes 1x1 and 2x1 (plus 4x1 and 4x2 for Rooms).
* Each edge state.

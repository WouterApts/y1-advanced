"""Render the README's screenshot banners into docs/images and the Pickleball Play Store card.

Run from anywhere: python3 docs/images/source/build.py
Needs Google Chrome (headless) and Pillow. The captures in screens/ are 1080 x 2400 emulator screenshots of the debug
build with the demo data from seed_demo_data.py.

Each image is a row of panels: a caption above a screen, on hills like the training covers. Panels in one group share
one background; groups are separated by a transparent gap.
"""
import pathlib
import subprocess
import tempfile

from PIL import Image

HERE = pathlib.Path(__file__).resolve().parent
OUT = HERE.parent
CHROME = "google-chrome"
# Android's Roboto (a variable font), the app's own typeface.
ROBOTO = pathlib.Path.home() / "Applications/android-studio/plugins/design-tools/resources/layoutlib/data/fonts/Roboto-Regular.ttf"

INK = "#202625"
# Rows 0-100 hold the status bar, rows from 2350 the gesture bar.
CROP_TOP, CROP_BOTTOM = 100, 2350
HEIGHT = 1920
# Both images have the same width, so GitHub shows their screens at the same size.
WIDTH = 3396
GAP = 78
FINAL_WIDTH = 2280

# Hills as on the training covers (coverScene in Theme.kt).
HILLS = {
    "tennis": ("#74B792", "#4C966E"),
    "padel": ("#82B0DF", "#5187C2"),
    "pickleball": ("#74B3B8", "#4A8F96"),
}

# Each image is a list of groups; each group is (sport, [(capture, caption, capture behind it or None)]).
IMAGES = {
    "screenshots-1": [("tennis", [
        ("1-home", "An advanced hub for running your Y1", None),
        ("2-training", "Built-in and custom training", None),
        ("3-mydrills", "Preview every shot in 3D", None),
    ])],
    "screenshots-2": [("tennis", [
        ("4-session", "Play and pause with one tap", None),
        ("5-dynamic-editor", "Build dynamic drills\nImitate real play with randomized shots", None),
        ("6-sequence-editor", "Custom Drills!\nSet up every shot with precision", None),
    ])],
    "screenshots-3": [
        ("tennis", [("7-history", "Track every session", None)]),
        ("padel", [("8-padel-quickshot", "Padel Mode!", "8-padel-home")]),
        ("pickleball", [("9-pickleball-quickshot", "Pickleball Mode!", "9-pickleball-home")]),
    ],
}

FONT_FACE = f"""
@font-face {{ font-family: Roboto; src: url('{ROBOTO.as_uri()}'); font-weight: 100 900; }}
* {{ margin: 0; padding: 0; box-sizing: border-box; }}
html, body {{ font-family: Roboto, sans-serif; -webkit-font-smoothing: antialiased; }}
"""


def render(html: str, width: int, height: int) -> Image.Image:
    with tempfile.TemporaryDirectory() as tmp:
        page = pathlib.Path(tmp) / "page.html"
        shot = pathlib.Path(tmp) / "shot.png"
        page.write_text(html)
        subprocess.run([CHROME, "--headless=new", "--disable-gpu", "--hide-scrollbars",
                        "--force-device-scale-factor=1", "--allow-file-access-from-files",
                        "--default-background-color=00000000", "--virtual-time-budget=2000",
                        f"--window-size={width},{height}", f"--screenshot={shot}", page.as_uri()],
                       check=True, capture_output=True)
        image = Image.open(shot).convert("RGBA")
        assert image.size == (width, height), image.size
        return image


def wave(width: int, levels: list[int], step: int) -> str:
    """A smooth line through (i * step, levels[i]), as a Catmull-Rom spline drawn with cubic Béziers."""
    points = [(i * step, y) for i, y in enumerate(levels)]
    while points[-1][0] < width:
        points.append((points[-1][0] + step, levels[len(points) % len(levels)]))
    path = f"M{points[0][0]} {points[0][1]}"
    for i in range(len(points) - 1):
        p0, p1, p2 = points[max(i - 1, 0)], points[i], points[i + 1]
        p3 = points[min(i + 2, len(points) - 1)]
        c1 = (p1[0] + (p2[0] - p0[0]) / 6, p1[1] + (p2[1] - p0[1]) / 6)
        c2 = (p2[0] - (p3[0] - p1[0]) / 6, p2[1] - (p3[1] - p1[1]) / 6)
        path += f" C{c1[0]:.0f} {c1[1]:.0f} {c2[0]:.0f} {c2[1]:.0f} {p2[0]} {p2[1]}"
    return path


def hills_svg(sport: str, width: int) -> str:
    far, near = HILLS[sport]
    # Heights within the bottom 1100 px, which the screens mostly cover; they echo the store graphics' two hills.
    far_line = wave(width, [250, 150, 190, 290, 210, 140, 230, 300, 180], 400)
    near_line = wave(width, [400, 320, 360, 410, 330, 300, 390, 420, 350], 460)
    return f"""<svg class="hills" viewBox="0 0 {width} 700" width="{width}" height="1100" preserveAspectRatio="none">
  <path fill="{far}" d="{far_line} V700 H0Z"/>
  <path fill="{near}" d="{near_line} V700 H0Z"/>
</svg>"""


def screen_height(width: int) -> int:
    return round((CROP_BOTTOM - CROP_TOP) * width / 1080)


def cropped(name: str, folder: pathlib.Path) -> str:
    path = folder / f"{name}.png"
    if not path.exists():
        source = Image.open(HERE / "screens" / f"{name}.png").convert("RGB")
        source.crop((0, CROP_TOP, source.width, CROP_BOTTOM)).save(path)
    return path.as_uri()


def panel(x: int, width: int, capture: str, caption: str, behind: str | None, folder: pathlib.Path) -> str:
    headline, _, rest = caption.partition("\n")
    subline = f"<small>{rest}</small>" if rest else ""
    if behind:
        # A second screen up and to the left, softened so the front one reads first.
        front_w, back_w = 700, 640
        front_h, back_h = screen_height(front_w), screen_height(back_w)
        front_top, front_left = HEIGHT - front_h - 52, x + width - front_w - 44
        back_top = front_top - 110
        back = f"""<div class="screen back" style="left: {x + 44}px; top: {back_top}px; width: {back_w}px; height: {back_h}px">
  <img src="{cropped(behind, folder)}"></div>"""
        text_bottom = back_top
    else:
        front_w = 768
        front_h = screen_height(front_w)
        front_top, front_left = HEIGHT - front_h - 52, x + (width - front_w) // 2
        back = ""
        text_bottom = front_top
    return f"""<h1 style="left: {x + 80}px; width: {width - 160}px; height: {text_bottom}px">{headline}{subline}</h1>
{back}
<div class="screen" style="left: {front_left}px; top: {front_top}px; width: {front_w}px; height: {front_h}px">
  <img src="{cropped(capture, folder)}"></div>"""


def build(name: str, groups):
    panels = sum(len(items) for _, items in groups)
    panel_width = (WIDTH - GAP * (len(groups) - 1)) // panels
    with tempfile.TemporaryDirectory() as tmp:
        folder = pathlib.Path(tmp)
        body, x = "", 0
        for sport, items in groups:
            group_width = panel_width * len(items)
            inner = "".join(panel(i * panel_width, panel_width, *item, folder) for i, item in enumerate(items))
            body += f"""<div class="group" style="left: {x}px; width: {group_width}px">
{hills_svg(sport, group_width)}{inner}</div>"""
            x += group_width + GAP
        html = f"""<!doctype html><meta charset="utf-8"><style>{FONT_FACE}
body {{ width: {WIDTH}px; height: {HEIGHT}px; position: relative; overflow: hidden; background: transparent; }}
.group {{ position: absolute; top: 0; height: {HEIGHT}px; overflow: hidden; border-radius: 56px;
          background: linear-gradient(#FEF5F1, #FBF0EB); }}
.hills {{ position: absolute; left: 0; bottom: 0; }}
h1 {{ position: absolute; top: 0;
      display: flex; flex-direction: column; align-items: center; justify-content: center;
      text-align: center; text-wrap: balance;
      font-size: 66px; line-height: 1.12; font-weight: 700; letter-spacing: -0.5px; color: {INK}; }}
h1 small {{ display: block; margin-top: 14px; font-size: 44px; line-height: 1.2; font-weight: 500;
           letter-spacing: 0; color: #4A524F; }}
.screen {{ position: absolute; border-radius: 40px; overflow: hidden; background: #fff;
          box-shadow: 0 0 0 1.5px rgba(32,38,37,.10), 0 24px 60px rgba(32,38,37,.22), 0 6px 16px rgba(32,38,37,.10); }}
.screen img {{ display: block; width: 100%; height: 100%; }}
.back {{ border-radius: 36px; }}
.back img {{ filter: blur(2px) saturate(.9); }}
.back::after {{ content: ""; position: absolute; inset: 0; background: rgba(254,245,241,.32); }}
</style>
{body}"""
        image = render(html, WIDTH, HEIGHT)
    final = image.resize((FINAL_WIDTH, round(HEIGHT * FINAL_WIDTH / WIDTH)), Image.LANCZOS)
    final.save(OUT / f"{name}.png", optimize=True)


def store_hills_svg(sport: str) -> str:
    far, near = HILLS[sport]
    return f"""<svg class="hills" viewBox="0 0 1080 700" width="1080" height="1100" preserveAspectRatio="none">
  <path fill="{far}" d="M0 250 C360 60 720 380 1080 141 V700 H0Z"/>
  <path fill="{near}" d="M0 400 C360 245 720 515 1080 300 V700 H0Z"/>
</svg>"""


def build_store_card(out_path: pathlib.Path, sport: str, capture: str, caption: str, behind: str | None):
    width = 1080
    with tempfile.TemporaryDirectory() as tmp:
        folder = pathlib.Path(tmp)
        inner = panel(0, width, capture, caption, behind, folder)
        html = f"""<!doctype html><meta charset="utf-8"><style>{FONT_FACE}
body {{ width: {width}px; height: {HEIGHT}px; position: relative; overflow: hidden;
       background: linear-gradient(#FEF5F1, #FBF0EB); }}
.hills {{ position: absolute; left: 0; bottom: 0; }}
h1 {{ position: absolute; top: 0;
      display: flex; flex-direction: column; align-items: center; justify-content: center;
      text-align: center; text-wrap: balance;
      font-size: 66px; line-height: 1.12; font-weight: 700; letter-spacing: -0.5px; color: {INK}; }}
h1 small {{ display: block; margin-top: 14px; font-size: 44px; line-height: 1.2; font-weight: 500;
           letter-spacing: 0; color: #4A524F; }}
.screen {{ position: absolute; border-radius: 40px; overflow: hidden; background: #fff;
          box-shadow: 0 0 0 1.5px rgba(32,38,37,.10), 0 24px 60px rgba(32,38,37,.22), 0 6px 16px rgba(32,38,37,.10); }}
.screen img {{ display: block; width: 100%; height: 100%; }}
.back {{ border-radius: 36px; }}
.back img {{ filter: blur(2px) saturate(.9); }}
.back::after {{ content: ""; position: absolute; inset: 0; background: rgba(254,245,241,.32); }}
</style>
{store_hills_svg(sport)}{inner}"""
        image = render(html, width, HEIGHT).convert("RGB")
    image.save(out_path, optimize=True)


if __name__ == "__main__":
    for image_name, image_groups in IMAGES.items():
        build(image_name, image_groups)
    store_9 = OUT.parent.parent / "fastlane/metadata/android/en-US/images/phoneScreenshots/9.png"
    build_store_card(store_9, "pickleball", "9-pickleball-quickshot", "Pickleball Mode!", "9-pickleball-home")
    print("Wrote", ", ".join(f"{n}.png" for n in IMAGES), "to", OUT, "and", store_9)

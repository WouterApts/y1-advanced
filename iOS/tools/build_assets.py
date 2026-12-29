#!/usr/bin/env python3
"""Builds Assets.xcassets and AppIcon.icon in iOS/Y1Advanced/Resources from the Android app's resources.

Run it again after a drawable or picture changes on Android: python3 iOS/tools/build_assets.py
It needs Pillow with WebP support. It reads the Android resources and never changes them.
"""
import json
import os
import shutil
import subprocess
import sys

from PIL import Image, ImageDraw

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.dirname(os.path.dirname(HERE))
RES = os.path.join(REPO, "app", "src", "main", "res")
OUT = os.path.join(REPO, "iOS", "Y1Advanced", "Resources", "Assets.xcassets")
APP_ICON = os.path.join(REPO, "iOS", "Y1Advanced", "Resources", "AppIcon.icon")
# The same icon as a picture, for altstore.json and the iphone page, which link to it.
ICON_PICTURE = os.path.join(REPO, "docs", "images", "app-icon.png")

VECTORS = ["ball_mark", "ball_mark_pickleball", "tile_bounce_flight", "tile_court_marks", "tile_padel_court_marks",
           "tile_pickleball_bounce_flight", "tile_pickleball_court_marks", "tile_sequence", "tile_sliders"]
PICTURES = ["cover_backhand_man", "cover_backhand_woman", "cover_forehand_man", "cover_forehand_woman",
            "cover_padel_lunge_man", "cover_pickleball_forehand_woman", "y1_machine"]
INFO = {"author": "xcode", "version": 1}


def write_json(path, data):
    with open(path, "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def image_set(name):
    folder = os.path.join(OUT, name + ".imageset")
    os.makedirs(folder, exist_ok=True)
    return folder


def vector(name):
    folder = image_set(name)
    subprocess.run([sys.executable, os.path.join(HERE, "vector_to_svg.py"), os.path.join(RES, "drawable", name + ".xml"),
                    os.path.join(folder, name + ".svg")], check=True)
    write_json(os.path.join(folder, "Contents.json"), {
        "images": [{"filename": name + ".svg", "idiom": "universal"}],
        "info": INFO,
        "properties": {"preserves-vector-representation": True},
    })


def picture(name):
    """WebP pictures become PNG; Android draws them from drawable-nodpi, unscaled, so they go in as one image."""
    folder = image_set(name)
    Image.open(os.path.join(RES, "drawable-nodpi", name + ".webp")).save(os.path.join(folder, name + ".png"), optimize=True)
    write_json(os.path.join(folder, "Contents.json"), {
        "images": [{"filename": name + ".png", "idiom": "universal"}],
        "info": INFO,
    })


def grain():
    """The court grain tiles at its pixel size; HomeCourt scales it with GrainScale."""
    folder = image_set("court_grain")
    shutil.copy(os.path.join(RES, "drawable-nodpi", "court_grain.png"), os.path.join(folder, "court_grain.png"))
    write_json(os.path.join(folder, "Contents.json"), {
        "images": [{"filename": "court_grain.png", "idiom": "universal"}],
        "info": INFO,
    })


# The adaptive icon's foreground, in its 108 unit viewport.
ICON_SHAPES = [
    ("#CC3045", [(29.9, 36.5), (42.7, 36.5), (53.7, 51.4), (53.7, 71.5), (43.3, 71.5), (43.3, 54)]),
    ("#252A2A", [(56, 36.5), (64.2, 36.5), (78.2, 71.5), (56, 71.5)]),
]


def icon(size):
    """A launcher shows the middle 72 of the icon's 108 units; iOS gets that square on white, with no transparency."""
    scale = 4
    big = size * scale
    image = Image.new("RGB", (big, big), "white")
    draw = ImageDraw.Draw(image)
    unit = big / 72
    for fill, points in ICON_SHAPES:
        draw.polygon([((x - 18) * unit, (y - 18) * unit) for x, y in points], fill=fill)
    return image.resize((size, size), Image.LANCZOS)


def svg_layer(fill, points):
    """One shape on the 1024 unit canvas of an .icon file, placed as icon() places it."""
    unit = 1024 / 72
    path = " L".join(f"{round((x - 18) * unit, 3):g},{round((y - 18) * unit, 3):g}" for x, y in points)
    return ('<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="1024" viewBox="0 0 1024 1024">\n'
            f'  <path fill="{fill}" d="M{path} Z"/>\n</svg>\n')


def app_icon():
    """The app icon is an Icon Composer file with vector layers.

    iOS draws the dark, tinted and clear icons from the layers. With one flat picture it has to cut the logo out of the
    white background itself, which leaves jagged edges.
    """
    shutil.rmtree(APP_ICON, ignore_errors=True)
    os.makedirs(os.path.join(APP_ICON, "Assets"))
    white = {"solid": "extended-gray:1.00000,1.00000"}
    # Red stays red on the dark icon, the black slice turns white. Tinted also covers the clear icon.
    whitened = {"y": ["tinted"], "slice": ["dark", "tinted"]}
    layers = []
    for name, (fill, points) in zip(("y", "slice"), ICON_SHAPES):
        with open(os.path.join(APP_ICON, "Assets", name + ".svg"), "w") as f:
            f.write(svg_layer(fill, points))
        layers.append({
            "fill-specializations": [{"appearance": a, "value": white} for a in whitened[name]],
            "glass": False,
            "image-name": name + ".svg",
            "name": name,
        })
    write_json(os.path.join(APP_ICON, "icon.json"), {
        "fill-specializations": [
            {"value": white},
            {"appearance": "dark", "value": "system-dark"},
        ],
        "groups": [{
            "layers": layers,
            "shadow": {"kind": "none", "opacity": 0.5},
            "specular": False,
            "translucency": {"enabled": False, "value": 0.5},
        }],
        "supported-platforms": {"squares": "shared"},
    })
    icon(1024).save(ICON_PICTURE)
    # About shows the same square at 56 points.
    folder = image_set("about_icon")
    for factor in (1, 2, 3):
        icon(56 * factor).save(os.path.join(folder, f"about_icon@{factor}x.png"))
    write_json(os.path.join(folder, "Contents.json"), {
        "images": [{"filename": f"about_icon@{f}x.png", "idiom": "universal", "scale": f"{f}x"} for f in (1, 2, 3)],
        "info": INFO,
    })


def accent():
    folder = os.path.join(OUT, "AccentColor.colorset")
    os.makedirs(folder, exist_ok=True)
    write_json(os.path.join(folder, "Contents.json"), {
        "colors": [{"color": {"color-space": "srgb", "components": {
            "alpha": "1.000", "red": "0xCC", "green": "0x30", "blue": "0x45"}}, "idiom": "universal"}],
        "info": INFO,
    })


def main():
    os.makedirs(OUT, exist_ok=True)
    write_json(os.path.join(OUT, "Contents.json"), {"info": INFO})
    for name in VECTORS:
        vector(name)
    for name in PICTURES:
        picture(name)
    grain()
    app_icon()
    accent()
    print("Wrote", OUT)


if __name__ == "__main__":
    main()

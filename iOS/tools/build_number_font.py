#!/usr/bin/env python3
"""Cuts iOS/Y1Advanced/Resources/Fonts/RobotoNumbers-*.ttf from Android's Roboto.

The battery reading is drawn in Android's digits. Only the digits, "%" and the dash go in, in the two weights it uses.
Roboto is licensed under Apache-2.0, which Settings > About lists.

    adb pull /system/fonts/Roboto-Regular.ttf
    python3 iOS/tools/build_number_font.py Roboto-Regular.ttf      (needs fonttools)
"""
import os
import sys

from fontTools.subset import Options, Subsetter
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "Y1Advanced", "Resources", "Fonts")

for style, weight in (("Bold", 700), ("SemiBold", 600)):
    font = instantiateVariableFont(TTFont(sys.argv[1]), {"wght": weight, "wdth": 100, "ital": 0})
    options = Options()
    options.name_IDs = [0, 1, 2, 3, 4, 5, 6, 13, 14]
    options.drop_tables += ["STAT"]
    subsetter = Subsetter(options)
    subsetter.populate(text="0123456789%\u2014 ")
    subsetter.subset(font)
    names = {1: f"Roboto Numbers {style}", 2: "Regular", 3: f"RobotoNumbers-{style}", 4: f"Roboto Numbers {style}",
             6: f"RobotoNumbers-{style}"}
    for name_id, text in names.items():
        font["name"].setName(text, name_id, 3, 1, 0x409)
    font["OS/2"].usWeightClass = weight
    font.save(os.path.join(OUT, f"RobotoNumbers-{style}.ttf"))

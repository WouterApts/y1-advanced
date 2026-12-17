#!/usr/bin/env python3
"""Converts the Android app's vector drawables to SVG for the iOS asset catalog.

Usage: vector_to_svg.py <drawable.xml> <out.svg>

It covers what the app's drawables use: paths with fill and stroke, linear and radial gradients given as
aapt:attr, groups with pivot, scale and rotation, and clip paths inside groups.
"""
import sys
import xml.etree.ElementTree as ET

A = "{http://schemas.android.com/apk/res/android}"
counter = [0]


def colour(value):
    """#RGB, #ARGB, #RRGGBB or #AARRGGBB to an SVG colour and opacity."""
    v = value.lstrip("#")
    if len(v) in (3, 4):
        v = "".join(c * 2 for c in v)
    if len(v) == 6:
        return "#" + v, 1.0
    alpha = int(v[:2], 16) / 255
    return "#" + v[2:], round(alpha, 4)


def new_id(prefix):
    counter[0] += 1
    return f"{prefix}{counter[0]}"


def gradient(element, defs):
    g = element.find("gradient")
    kind = g.get(A + "type", "linear")
    gid = new_id("g")
    if kind == "radial":
        node = ET.SubElement(defs, "radialGradient", id=gid, gradientUnits="userSpaceOnUse",
                             cx=g.get(A + "centerX", "0"), cy=g.get(A + "centerY", "0"), r=g.get(A + "gradientRadius", "0"))
    else:
        node = ET.SubElement(defs, "linearGradient", id=gid, gradientUnits="userSpaceOnUse",
                             x1=g.get(A + "startX", "0"), y1=g.get(A + "startY", "0"),
                             x2=g.get(A + "endX", "0"), y2=g.get(A + "endY", "0"))
    items = g.findall("item")
    stops = [(item.get(A + "offset"), item.get(A + "color")) for item in items]
    if not stops:
        stops = [("0", g.get(A + "startColor"))]
        if g.get(A + "centerColor"):
            stops.append(("0.5", g.get(A + "centerColor")))
        stops.append(("1", g.get(A + "endColor")))
    for offset, value in stops:
        c, a = colour(value)
        ET.SubElement(node, "stop", offset=offset, **{"stop-color": c, "stop-opacity": str(a)})
    return f"url(#{gid})"


def paint(path, name, defs):
    value = path.get(A + name)
    if value is not None:
        return colour(value)
    for attr in path.findall("{http://schemas.android.com/aapt}attr"):
        if attr.get("name") == "android:" + name:
            return gradient(attr, defs), 1.0
    return None


def convert_path(path, parent, defs):
    out = ET.SubElement(parent, "path", d=path.get(A + "pathData"))
    fill = paint(path, "fillColor", defs)
    if fill:
        out.set("fill", fill[0])
        if fill[1] != 1.0:
            out.set("fill-opacity", str(fill[1]))
    else:
        out.set("fill", "none")
    if path.get(A + "fillAlpha"):
        out.set("fill-opacity", path.get(A + "fillAlpha"))
    if path.get(A + "fillType") == "evenOdd":
        out.set("fill-rule", "evenodd")
    stroke = paint(path, "strokeColor", defs)
    if stroke:
        out.set("stroke", stroke[0])
        if stroke[1] != 1.0:
            out.set("stroke-opacity", str(stroke[1]))
        out.set("stroke-width", path.get(A + "strokeWidth", "0"))
        if path.get(A + "strokeLineCap"):
            out.set("stroke-linecap", path.get(A + "strokeLineCap"))
        if path.get(A + "strokeLineJoin"):
            out.set("stroke-linejoin", path.get(A + "strokeLineJoin"))
        if path.get(A + "strokeAlpha"):
            out.set("stroke-opacity", path.get(A + "strokeAlpha"))


def convert_children(element, parent, defs):
    target = parent
    for child in element:
        tag = child.tag
        if tag == "path":
            convert_path(child, target, defs)
        elif tag == "clip-path":
            # A clip path clips what follows it in the same group.
            cid = new_id("c")
            clip = ET.SubElement(defs, "clipPath", id=cid)
            ET.SubElement(clip, "path", d=child.get(A + "pathData"))
            target = ET.SubElement(target, "g", **{"clip-path": f"url(#{cid})"})
        elif tag == "group":
            convert_group(child, target, defs)


def convert_group(group, parent, defs):
    px, py = float(group.get(A + "pivotX", 0)), float(group.get(A + "pivotY", 0))
    tx, ty = float(group.get(A + "translateX", 0)), float(group.get(A + "translateY", 0))
    sx, sy = float(group.get(A + "scaleX", 1)), float(group.get(A + "scaleY", 1))
    rotation = float(group.get(A + "rotation", 0))
    # Android scales, then rotates about the pivot, then translates.
    parts = []
    if (tx, ty) != (0, 0) or (px, py) != (0, 0):
        parts.append(f"translate({tx + px:g},{ty + py:g})")
    if rotation:
        parts.append(f"rotate({rotation:g})")
    if (sx, sy) != (1, 1):
        parts.append(f"scale({sx:g},{sy:g})")
    if (px, py) != (0, 0):
        parts.append(f"translate({-px:g},{-py:g})")
    g = ET.SubElement(parent, "g")
    if parts:
        g.set("transform", " ".join(parts))
    convert_children(group, g, defs)


def main(source, destination):
    root = ET.parse(source).getroot()
    width = root.get(A + "width").replace("dp", "")
    height = root.get(A + "height").replace("dp", "")
    svg = ET.Element("svg", xmlns="http://www.w3.org/2000/svg", width=width, height=height,
                     viewBox=f"0 0 {root.get(A + 'viewportWidth')} {root.get(A + 'viewportHeight')}")
    defs = ET.SubElement(svg, "defs")
    convert_children(root, svg, defs)
    if len(defs) == 0:
        svg.remove(defs)
    ET.ElementTree(svg).write(destination, encoding="utf-8", xml_declaration=True)


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2])

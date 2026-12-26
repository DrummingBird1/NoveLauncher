"""
The Habayta mark, palette and typeface, shared by every script here that draws them.

The mark is one line: a house that is also the Hebrew letter bet. Its drawings are
graphics/icon/{background,foreground,monochrome}.svg, on the 108-unit grid of an
Android adaptive icon. The vector drawables in the app (ic_launcher_*.xml,
ic_splash.xml, ic_brand_24.xml) are the same shapes copied by hand, so a change to
one is a change to all.
"""
from __future__ import annotations

import io
import os
import xml.etree.ElementTree as ET

from PIL import Image, ImageDraw, ImageFont

ASSETS = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(ASSETS)
GRAPHICS = os.path.join(ASSETS, "graphics")
RES = os.path.join(ROOT, "android", "app", "src", "main", "res")
SITE = os.path.join(ROOT, "docs", "assets")

NAME = "Habayta"
TAGLINE = "A private Android launcher"
# Only what the app does: the ranking learns from use, and usage data isn't uploaded.
PROMISE = "Learns which apps you use, and keeps that on your phone."

TEAL = "#12A594"
BLUE = "#0A5F78"
DEEP_BLUE = "#062F3D"
AMBER = "#FFC24F"
WHITE = "#FFFFFF"
MIST = "#B9DCDD"  # secondary text on DEEP_BLUE

SUPERSAMPLE = 3
VISIBLE = (18, 18, 72, 72)  # launchers show the middle 72 of the 108 units, cut to their own shape
CORNER = 0.22  # corner radius of the "rounded" shape, as a share of the side

SVG = "http://www.w3.org/2000/svg"
ET.register_namespace("", SVG)


def layer(name: str) -> str:
    """The contents of one of the icon's SVG files, to place inside another SVG."""
    root = ET.parse(os.path.join(GRAPHICS, "icon", f"{name}.svg")).getroot()
    return "".join(ET.tostring(child, encoding="unicode") for child in root)


def render(content: str, size: tuple[int, int], view: tuple[float, float, float, float]) -> Image.Image:
    """Draws SVG content. `view` is the part of its coordinates that fills the image."""
    import resvg_py  # here, so that build_kits.py runs with Pillow alone

    w, h = size
    box = " ".join(str(v) for v in view)
    svg = f'<svg xmlns="{SVG}" width="{w}" height="{h}" viewBox="{box}">{content}</svg>'
    return Image.open(io.BytesIO(resvg_py.svg_to_bytes(svg_string=svg))).convert("RGBA")


def cut(img: Image.Image, shape: str) -> Image.Image:
    """Cuts a square image to a "rounded" or "circle" outline; "square" leaves it whole."""
    if shape == "square":
        return img
    side = img.width * 4
    mask = Image.new("L", (side, side), 0)
    radius = side * (0.5 if shape == "circle" else CORNER)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, side - 1, side - 1), radius=radius, fill=255)
    out = img.convert("RGBA")
    out.putalpha(mask.resize(img.size, Image.LANCZOS))
    return out


def icon(side: int, shape: str) -> Image.Image:
    """The app icon in colour."""
    return cut(render(layer("background") + layer("foreground"), (side, side), VISIBLE), shape)


def font(size: float, weight: int) -> ImageFont.FreeTypeFont:
    """Rubik, from the app's own fonts, so that every computer draws the same picture."""
    face = ImageFont.truetype(os.path.join(RES, "font", "rubik.ttf"), size)
    face.set_variation_by_axes([weight])
    return face


class Scene:
    """
    The brand picture: the house stands on the horizon, and its amber floor line runs
    in from the left edge as the road home. Sizes are in pixels of the finished image;
    `unit` is the size of one unit of the icon's grid, `house_x` the left end of the
    house and `floor` the middle of the floor line.
    """

    def __init__(self, w: int, h: int, unit: float, house_x: float, floor: float):
        self.size = (w, h)
        half = 4.5 * unit  # the line is 9 units thick
        ground = floor + half
        content = f"""
            <linearGradient id="sky" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="{w}" y2="{ground}">
              <stop offset="0" stop-color="{TEAL}"/><stop offset="1" stop-color="{BLUE}"/>
            </linearGradient>
            <rect width="{w}" height="{h}" fill="url(#sky)"/>
            <rect y="{ground}" width="{w}" height="{h - ground}" fill="{DEEP_BLUE}"/>
            <rect y="{floor - half}" width="{house_x}" height="{2 * half}" fill="{AMBER}"/>
            <g transform="translate({house_x - 33.5 * unit} {floor - 73 * unit}) scale({unit})">{layer("foreground")}</g>
        """
        self.img = render(content, (w * SUPERSAMPLE, h * SUPERSAMPLE), (0, 0, w, h))

    def text(self, x: float, baseline: float, text: str, size: float, weight: int, color: str) -> None:
        k = SUPERSAMPLE
        ImageDraw.Draw(self.img).text((x * k, baseline * k), text, font=font(size * k, weight), fill=color, anchor="ls")

    def save(self, path: str) -> None:
        self.img.convert("RGB").resize(self.size, Image.LANCZOS).save(path, "PNG", optimize=True)
        print("wrote", os.path.relpath(path, ROOT))

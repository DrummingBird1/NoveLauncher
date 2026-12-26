"""
Draws every picture of the app icon, and the store banner, from graphics/icon/*.svg:

  android/app/src/main/res/mipmap-*/ic_launcher{,_round}.png
  graphics/playstore-icon-{512,1024}.png     full squares; Google Play cuts the corners
  graphics/logo-monochrome-512.png           white on transparent
  graphics/logo-horizontal-1024x320.png
  graphics/feature-graphic-1024x500.png
  docs/assets/icon-512.png                   the site's logo and favicon

The kits in distribution/stores/ are made from these by distribution/stores/build_kits.py.

Run:  uv run --with pillow==13.0.0 --with resvg-py==0.6.0 python assets/generate_graphics.py
"""
import os

from PIL import Image, ImageDraw

import brand

DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def save(img: Image.Image, *path: str) -> None:
    out = os.path.join(*path)
    img.save(out, "PNG", optimize=True)
    print("wrote", os.path.relpath(out, brand.ROOT))


def horizontal_logo(w: int = 1024, h: int = 320) -> Image.Image:
    k = brand.SUPERSAMPLE
    img = Image.new("RGB", (w * k, h * k), brand.DEEP_BLUE)
    mark = brand.icon(200 * k, "rounded")
    face = brand.font(148 * k, 600)
    gap = 44 * k
    left = (img.width - mark.width - gap - face.getlength(brand.NAME)) / 2
    img.paste(mark, (round(left), (img.height - mark.height) // 2), mark)
    # The capital's height is centred on the icon; the y hangs below, as in running text.
    cap_top, cap_bottom = face.getbbox("H", anchor="ls")[1::2]
    baseline = img.height / 2 - (cap_top + cap_bottom) / 2
    ImageDraw.Draw(img).text((left + mark.width + gap, baseline), brand.NAME, font=face, fill=brand.WHITE, anchor="ls")
    return img.resize((w, h), Image.LANCZOS)


def feature_graphic(path: str) -> None:
    scene = brand.Scene(1024, 500, unit=5, house_x=700, floor=310)
    scene.text(62, 252, brand.NAME, 124, 600, brand.WHITE)
    scene.text(72, 398, brand.TAGLINE, 36, 500, brand.WHITE)
    scene.text(72, 442, brand.PROMISE, 26, 400, brand.MIST)
    scene.save(path)


if __name__ == "__main__":
    for density, side in DENSITIES.items():
        folder = os.path.join(brand.RES, f"mipmap-{density}")
        save(brand.icon(side, "rounded"), folder, "ic_launcher.png")
        save(brand.icon(side, "circle"), folder, "ic_launcher_round.png")

    save(brand.icon(512, "square"), brand.GRAPHICS, "playstore-icon-512.png")
    save(brand.icon(1024, "square"), brand.GRAPHICS, "playstore-icon-1024.png")
    save(brand.icon(512, "rounded"), brand.SITE, "icon-512.png")

    # The monochrome drawing is black, the colour Android tints; the logo is its white version.
    shape = brand.render(brand.layer("monochrome"), (512, 512), brand.VISIBLE)
    white = Image.new("RGBA", shape.size, brand.WHITE)
    white.putalpha(shape.getchannel("A"))
    save(white, brand.GRAPHICS, "logo-monochrome-512.png")

    save(horizontal_logo(), brand.GRAPHICS, "logo-horizontal-1024x320.png")
    feature_graphic(os.path.join(brand.GRAPHICS, "feature-graphic-1024x500.png"))

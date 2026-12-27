"""
Pictures for the public repo and the site:

  graphics/readme-banner.png, docs/assets/readme-banner.png   the same banner
  graphics/social-preview.png                                 the card GitHub shows for a link
  graphics/releases/vX.Y.Z.png                                one card per release

A card that exists is never drawn again: it shows the app as it was on that day.
The cards of v8 to v10 carry the old name and logo, and stay that way.

Run:  uv run --with pillow==13.0.0 --with resvg-py==0.6.0 python assets/generate_brand_assets.py
"""
import os

import brand

RELEASES_DIR = os.path.join(brand.GRAPHICS, "releases")

# (version, one line about it), from 20.0.0 on.
RELEASES: list[tuple[str, str]] = [("20.0.0", "A home screen you arrange")]


def banner() -> brand.Scene:
    scene = brand.Scene(1280, 420, unit=4.4, house_x=944, floor=262)
    scene.text(71, 210, brand.NAME, 118, 600, brand.WHITE)
    scene.text(80, 338, brand.TAGLINE, 34, 500, brand.WHITE)
    scene.text(80, 380, brand.PROMISE, 26, 400, brand.MIST)
    return scene


def release_card(version: str, subtitle: str) -> brand.Scene:
    scene = brand.Scene(1200, 630, unit=6, house_x=812, floor=400)
    scene.text(78, 190, brand.NAME, 56, 500, brand.WHITE)
    scene.text(72, 330, version, 150, 600, brand.WHITE)
    scene.text(80, 510, subtitle, 34, 400, brand.MIST)
    return scene


if __name__ == "__main__":
    for folder in (brand.GRAPHICS, brand.SITE):
        banner().save(os.path.join(folder, "readme-banner.png"))
    release_card("Android", "A private launcher you arrange yourself").save(os.path.join(brand.GRAPHICS, "social-preview.png"))
    for version, subtitle in RELEASES:
        card = os.path.join(RELEASES_DIR, f"v{version}.png")
        if not os.path.exists(card):
            release_card(version, subtitle).save(card)

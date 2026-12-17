#!/usr/bin/env python3
"""Generate standalone ModeGram launcher resources from the supplied artwork.

Requires Pillow. The JPEG's green background is keyed out, with edge de-spill
for compression artifacts. Run from any directory; existing icons are replaced.
"""
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'Tools/assets/modegram_launcher_source.jpg'
RES = ROOT / 'TMessagesProj_AppStandalone/src/main/res'
DENSITIES = {'mdpi': 1, 'hdpi': 1.5, 'xhdpi': 2, 'xxhdpi': 3, 'xxxhdpi': 4}


def cutout():
    original = Image.open(SOURCE).convert('RGB')
    if original.size != (1024, 1024):
        raise ValueError('Unexpected source dimensions')
    original = original.crop((106, 97, 918, 914))
    result = Image.new('RGBA', original.size)
    pixels = []
    for r, g, b in original.getdata():
        alpha = max(0, min(255, 255 - max(0, g - max(r, b))))
        if alpha < 3:
            pixels.append((0, 0, 0, 0))
        elif alpha < 250:
            # Remove the green background that was blended into JPEG edges.
            red = min(255, round(r * 255 / alpha))
            blue = min(255, round(b * 255 / alpha))
            green = min(255, max(0, round((g - 255 + alpha) * 255 / alpha)))
            green = min(green, round(max(red, blue) * .5))
            pixels.append((red, green, blue, alpha))
        else:
            pixels.append((r, g, b, 255))
    result.putdata(pixels)
    return result


def center_art(art, canvas_size, art_size):
    canvas = Image.new('RGBA', (canvas_size, canvas_size))
    resized = art.copy()
    resized.thumbnail((art_size, art_size), Image.Resampling.LANCZOS)
    canvas.alpha_composite(resized, ((canvas_size - resized.width) // 2,
                                     (canvas_size - resized.height) // 2))
    return canvas


def main():
    art = cutout()
    for density, scale in DENSITIES.items():
        directory = RES / ('mipmap-' + density)
        directory.mkdir(parents=True, exist_ok=True)
        # Legacy launchers receive the whole rounded artwork on transparency.
        center_art(art, round(48 * scale), round(46 * scale)).save(directory / 'ic_launcher_sa.png', optimize=True)
        # Fill the launcher mask instead of leaving a thick border. The OS may
        # crop the artwork's outer corners on circular or squircle launchers.
        center_art(art, round(108 * scale), round(70 * scale)).save(directory / 'modegram_icon_foreground.png', optimize=True)
    # Android 12+ clips splash icons to the central two thirds of their bounds.
    # Keep the complete artwork inside that safe region on a transparent canvas.
    splash = RES / 'drawable-nodpi' / 'modegram_splash.png'
    splash.parent.mkdir(parents=True, exist_ok=True)
    center_art(art, 320, 200).save(splash, optimize=True)


if __name__ == '__main__':
    main()

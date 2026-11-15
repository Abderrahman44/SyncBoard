#!/usr/bin/env python3
"""Export every SyncBoard icon and splash raster from the master SVGs (see README.md).

Run from the Gradle root (SyncBoard/): python3 branding/export.py
Needs Python 3 (stdlib only) and ImageMagick 7 (`magick`) with librsvg.
Output is deterministic: metadata is stripped, so a re-run produces identical bytes.
"""
from __future__ import annotations

import re
import struct
import subprocess
import sys
import tempfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent  # SyncBoard/ (Gradle root)
BRANDING = ROOT / "branding"

VIOLET, INK, CREAM = "#6C4CF5", "#141414", "#FFFDF8"
IOS_DARK_BG = "#1F1E3A"
CENTER = "translate(-56.05 -55.75)"  # mark's bbox center in its 100-unit design box

ANDROID_RES = ROOT / "androidApp/src/main/res"
IOS_ASSETS = ROOT / "iosApp/iosApp/Assets.xcassets"
DESKTOP = ROOT / "desktopApp"
FONT = ROOT / "shared/src/commonMain/composeResources/font/unbounded_extrabold.ttf"


def inner(svg_file: str, group_id: str) -> str:
    """The children of <g id="group_id"> in a master (the group holds no nested <g>)."""
    text = re.sub(r"<!--.*?-->", "", (BRANDING / svg_file).read_text(), flags=re.S)
    match = re.search(rf'<g id="{group_id}">(.*?)</g>', text, re.S)
    if not match:
        sys.exit(f"{svg_file}: no <g id=\"{group_id}\">")
    return match.group(1)


MARK = inner("mark.svg", "mark")
MONO = inner("mono.svg", "mono")


def svg(size: int, view: int, body: str) -> str:
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" '
            f'viewBox="0 0 {view} {view}">{body}</svg>')


def placed(content: str, cx: float, cy: float, scale: float) -> str:
    return f'<g transform="translate({cx} {cy}) scale({scale}) {CENTER}">{content}</g>'


def tile_svg(size: int) -> str:
    text = (BRANDING / "tile.svg").read_text()
    return re.sub(r'width="\d+" height="\d+"', f'width="{size}" height="{size}"', text, count=1)


def ios_icon(bg: str, size: int = 1024) -> str:
    return svg(size, 100, f'<rect width="100" height="100" fill="{bg}"/>' + placed(MARK, 50, 50, 0.9))


def ios_tinted(size: int = 1024) -> str:
    white = MONO.replace("#000000", "#FFFFFF")
    return svg(size, 100, '<rect width="100" height="100" fill="#000000"/>' + placed(white, 50, 50, 0.9))


def splash_mark(size: int) -> str:
    """The Android splash look: the mark on a violet circle (iOS launch image)."""
    return svg(size, 100, f'<circle cx="50" cy="50" r="50" fill="{VIOLET}"/>' + placed(MARK, 50, 50, 0.95))


def round_legacy(size: int) -> str:
    return svg(size, 100, f'<circle cx="50" cy="50" r="46" fill="{VIOLET}" stroke="{INK}" stroke-width="3"/>'
               + placed(MARK, 50, 50, 0.92))


def magick(*args: str) -> None:
    subprocess.run(["magick", *args], check=True)


PNG_FLAGS = ["-strip", "-define", "png:exclude-chunks=date,time,tIME"]


def render(svg_text: str, out: Path, tmp: Path) -> Path:
    out.parent.mkdir(parents=True, exist_ok=True)
    src = tmp / (out.stem + ".svg")
    src.write_text(svg_text)
    magick("-background", "none", str(src), *PNG_FLAGS, f"PNG32:{out}")
    return out


def opaque(path: Path, bg: str) -> None:
    """iOS app icons must have no alpha channel."""
    magick(str(path), "-background", bg, "-alpha", "remove", "-alpha", "off", *PNG_FLAGS, f"PNG24:{path}")


def write_icns(out: Path, pngs: dict[str, Path]) -> None:
    """ICNS = 'icns' + total length, then (OSType, length, PNG bytes) chunks. No macOS tool needed."""
    chunks = b""
    for ostype, png in pngs.items():
        data = png.read_bytes()
        chunks += ostype.encode("ascii") + struct.pack(">I", 8 + len(data)) + data
    out.write_bytes(b"icns" + struct.pack(">I", 8 + len(chunks)) + chunks)


def desktop_splash(out: Path, scale: int, tmp: Path) -> None:
    w, h = 480 * scale, 300 * scale
    tile = render(tile_svg(112 * scale), tmp / f"splash-tile-{scale}.png", tmp)
    magick(
        "-size", f"{w}x{h}", f"xc:{CREAM}",
        "-fill", "none", "-stroke", INK, "-strokewidth", str(2 * scale),
        "-draw", f"rectangle {scale},{scale} {w - scale - 1},{h - scale - 1}",
        str(tile), "-geometry", f"+{(w - 112 * scale) // 2}+{58 * scale}", "-composite",
        "-stroke", "none", "-fill", INK, "-font", str(FONT), "-pointsize", str(30 * scale),
        "-gravity", "north", "-annotate", f"+0+{190 * scale}", "SyncBoard",
        *PNG_FLAGS, f"PNG24:{out}",
    )


def main() -> None:
    if not FONT.exists():
        sys.exit(f"missing font {FONT}")
    with tempfile.TemporaryDirectory() as tmp_name:
        tmp = Path(tmp_name)

        # iOS app icon (default / dark / tinted) and launch image.
        icon_set = IOS_ASSETS / "AppIcon.appiconset"
        for name, text, bg in [("app-icon-1024.png", ios_icon(VIOLET), VIOLET),
                               ("app-icon-dark-1024.png", ios_icon(IOS_DARK_BG), IOS_DARK_BG),
                               ("app-icon-tinted-1024.png", ios_tinted(), "#000000")]:
            opaque(render(text, icon_set / name, tmp), bg)
        for suffix, px in [("", 120), ("@2x", 240), ("@3x", 360)]:
            render(splash_mark(px), IOS_ASSETS / "LaunchMark.imageset" / f"launch-mark{suffix}.png", tmp)

        # Android legacy icons (API 24-25; API 26+ uses the adaptive vectors).
        for density, px in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)]:
            folder = ANDROID_RES / f"mipmap-{density}"
            render(tile_svg(px), folder / "ic_launcher.png", tmp)
            render(round_legacy(px), folder / "ic_launcher_round.png", tmp)

        # Desktop package icons.
        icons = DESKTOP / "icons"
        render(tile_svg(512), icons / "syncboard.png", tmp)
        ico_sizes = [16, 24, 32, 48, 64, 128, 256]
        ico_pngs = [render(tile_svg(s), tmp / f"ico-{s}.png", tmp) for s in ico_sizes]
        magick(*map(str, ico_pngs), str(icons / "syncboard.ico"))
        icns_types = {"icp4": 16, "icp5": 32, "icp6": 64, "ic07": 128, "ic08": 256, "ic09": 512, "ic10": 1024}
        write_icns(icons / "syncboard.icns",
                   {t: render(tile_svg(s), tmp / f"icns-{s}.png", tmp) for t, s in icns_types.items()})

        # Desktop startup splash (JVM -splash), 1x and 2x.
        splash_dir = DESKTOP / "resources/common"
        splash_dir.mkdir(parents=True, exist_ok=True)
        desktop_splash(splash_dir / "splash.png", 1, tmp)
        desktop_splash(splash_dir / "splash@2x.png", 2, tmp)

    print("Exported SyncBoard icons and splash images.")


if __name__ == "__main__":
    main()

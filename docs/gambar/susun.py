#!/usr/bin/env python3
"""Builds the README pictures from raw screenshots.  Usage: susun.py <folder-with-screenshots>
Needs laptop-terang/gelap.png and c-{cek,pilihan,antrean,hasil,gelap}.png (phone pictures with the system bars cropped off)."""
import io, pathlib, sys
from PIL import Image
from playwright.sync_api import sync_playwright
here = pathlib.Path(__file__).parent; src = pathlib.Path(sys.argv[1]).resolve()
page = src / "_susun.html"; page.write_text((here / "susun.html").read_text().replace("IN/", src.as_uri() + "/"))
with sync_playwright() as p:
    b = p.chromium.launch(); g = b.new_page(viewport={"width": 1700, "height": 1000}); g.goto(page.as_uri()); g.wait_for_timeout(800)
    for n in ("banner", "hp-1-tempel", "hp-2-pilih", "hp-3-unduh", "hp-4-hasil", "laptop-terang", "laptop-gelap", "tombol-android", "tombol-windows"):
        im = Image.open(io.BytesIO(g.locator(f"#{n}").screenshot(omit_background=True)))
        im.save(here / f"{n}.webp", quality=90, method=6)
    b.close()
page.unlink()

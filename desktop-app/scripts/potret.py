#!/usr/bin/env python3
"""Pictures for the README: the laptop app's own screen and engine, opened through core/examples/bridge.rs.
Usage: potret.py <bridge-url> <out-dir>   (needs the demo page from android/uji/demo on port 8000,
and "127.0.0.1 contoh.test" in the hosts file)"""
import pathlib, sys
from playwright.sync_api import sync_playwright
URL, OUT = sys.argv[1:3]
COVER = pathlib.Path(__file__).parents[2] / "android/uji/demo/sampul.jpg"
SHIM = """window.__TAURI__={core:{invoke:async(_,a)=>{const r=await fetch("/api",{method:"POST",body:JSON.stringify(a)});const j=await r.json();if("err" in j)throw j.err;return j.ok}}};
try{localStorage.setItem("tema","%s")}catch{}"""
with sync_playwright() as p:
    b = p.chromium.launch()
    for theme in ("terang", "gelap"):
        c = b.new_context(viewport={"width": 900, "height": 1075}, device_scale_factor=1.6, reduced_motion="reduce")
        c.add_init_script(SHIM % theme); g = c.new_page()
        g.route("**/sampul.jpg", lambda r: r.fulfill(path=str(COVER)))
        g.goto(URL); g.wait_for_timeout(5000)
        g.fill("#url", "http://contoh.test:8000/daur-air.html"); g.click("#btnCheck")
        g.wait_for_selector("#media", state="visible", timeout=60000); g.wait_for_timeout(1500)
        g.screenshot(path=f"{OUT}/laptop-{theme}.png")
        if theme == "terang":
            g.click("[data-q='1080']"); g.click("#btnDownload"); g.wait_for_selector(".bar", timeout=30000); g.wait_for_timeout(3500)
            g.screenshot(path=f"{OUT}/laptop-antrean.png")
            g.wait_for_selector("[data-act=open]", timeout=120000)
        c.close()
    b.close()

#!/usr/bin/env python3
"""Exercise both packaged Showcase web builds in Chromium."""

from __future__ import annotations

import argparse
import json
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Thread


class DistributionHandler(SimpleHTTPRequestHandler):
    extensions_map = {**SimpleHTTPRequestHandler.extensions_map, ".wasm": "application/wasm"}

    def log_message(self, format, *args):
        pass


def exercise(browser, distribution: Path, screenshot: Path):
    with ThreadingHTTPServer(("127.0.0.1", 0), partial(
        DistributionHandler, directory=str(distribution),
    )) as server:
        thread = Thread(target=server.serve_forever)
        thread.start()
        try:
            origin = f"http://127.0.0.1:{server.server_port}"
            return smoke(browser, origin, screenshot)
        finally:
            server.shutdown()
            thread.join()


def smoke(browser, origin, screenshot):
    page = browser.new_page(viewport={"width": 1280, "height": 920})
    errors = []
    page.on("pageerror", lambda error: errors.append(str(error)))
    page.on("requestfailed", lambda request: errors.append(f"{request.url}: {request.failure}"))

    def check_response(response):
        if response.status >= 400:
            errors.append(f"HTTP {response.status}: {response.url}")

    page.on("response", check_response)
    try:
        page.goto(origin)
        page.locator("#composeApp canvas").first.wait_for(state="visible")
        # Compose 1.12 mirrors positioned semantics into a screen-reader DOM.
        # Use its geometry to send real pointer input to the canvas underneath.
        semantics = page.locator("#cmp_a11y_root")
        home = semantics.locator('[id="home.entry.Button"]')

        def tap(locator):
            locator.wait_for(state="attached")
            point = locator.bounding_box()
            if not point or point["width"] <= 0 or point["height"] <= 0:
                raise AssertionError("Compose semantics node has no tappable bounds")
            page.mouse.click(point["x"] + point["width"] / 2, point["y"] + point["height"] / 2)

        def counter(count):
            return semantics.get_by_text(f"Clicked {count} times", exact=True)

        tap(home)
        home.wait_for(state="detached")
        for current in (0, 1):
            tap(counter(current))
        counter(2).wait_for(state="attached")
        page.screenshot(path=str(screenshot))
        if errors:
            raise AssertionError("\n".join(errors))
        return ["home-opens-adaptive-buttons", "button-counter-reaches-two"]
    finally:
        page.close()


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--js", type=Path, required=True, help="JS production distribution directory")
    parser.add_argument("--wasm", type=Path, required=True, help="WasmJS production distribution directory")
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--chromium", type=Path, help="Use an existing Chromium or Chrome executable")
    args = parser.parse_args()
    if args.js.resolve() == args.wasm.resolve():
        parser.error("use distinct JS and WasmJS distributions")
    for target, distribution in (("js", args.js), ("wasm", args.wasm)):
        for filename in ("index.html", "web.js"):
            if not (distribution / filename).is_file():
                parser.error(f"missing {target} distribution asset: {distribution / filename}")

    from playwright.sync_api import sync_playwright

    args.output.mkdir(parents=True, exist_ok=True)
    with sync_playwright() as playwright:
        browser = playwright.chromium.launch(executable_path=args.chromium)
        try:
            for target, distribution in (("js", args.js), ("wasm", args.wasm)):
                passed = exercise(browser, distribution, args.output / f"{target}.png")
                print(json.dumps({"target": target, "passed": passed}), flush=True)
        finally:
            browser.close()


if __name__ == "__main__":
    main()

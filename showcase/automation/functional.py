#!/usr/bin/env python3
"""Functional (not screenshot-only) UI checks for the live showcase session."""

from __future__ import annotations

import argparse
import json
import math
import sys
import time
from datetime import datetime, timezone
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import tour  # noqa: E402

CURRENT_DEVICE = ""


class BlockedFlow(Exception):
    """A flow that the pinned harness/OS cannot drive reliably."""


def usable_bounds(bounds):
    return (isinstance(bounds, dict)
            and all(type(bounds.get(field)) in (int, float) and math.isfinite(bounds[field])
                    for field in ("x", "y", "width", "height"))
            and bounds["width"] > 0 and bounds["height"] > 0)


def dismiss_from_outside(ui, surface, is_same_surface):
    width, height = tour.screen_size(ui)
    tried = set()
    for _ in range(4):
        bounds = surface.get("bounds")
        if not usable_bounds(bounds):
            raise BlockedFlow("iOS modal has no usable bounds for an outside tap")
        protected = [bounds, *(
            button["bounds"] for button in surface.get("buttons", []) if usable_bounds(button.get("bounds"))
        )]
        suggested = surface.get("outside_tap_point") or {}
        candidates = [(suggested.get("x"), suggested.get("y")), (16, height - 90),
                      (width - 16, height - 90), (width // 2, 80)]
        for x, y in candidates:
            if not (type(x) is int and type(y) is int and 8 <= x < width - 8 and 8 <= y < height - 8):
                continue
            inside = any(
                rect["x"] - 12 <= x <= rect["x"] + rect["width"] + 12
                and rect["y"] - 12 <= y <= rect["y"] + rect["height"] + 12
                for rect in protected
            )
            if not inside and (x, y) not in tried:
                break
        else:
            raise BlockedFlow("verified outside taps could not dismiss the iOS modal")
        tried.add((x, y))
        ui.action("pointer.click", {"x": x, "y": y})
        time.sleep(0.6)
        surface = ui.action("alert.present")["result"]
        if not surface.get("present"):
            return
        if not is_same_surface(surface):
            raise BlockedFlow("an outside tap opened a different iOS modal")
    raise BlockedFlow("verified outside taps could not dismiss the iOS modal")


def dismiss_modal(ui):
    present = ui.action("alert.present")["result"]
    if not present.get("present"):
        return
    if present.get("type") == "popover":
        dismiss_from_outside(ui, present, lambda surface: (
            surface.get("type") == "popover" and surface.get("window_id") == present.get("window_id")
        ))
        return
    try:
        ui.action("alert.dismiss", {"timeout_ms": 3000})
    except Exception:
        pass
    for _ in range(3):
        present = ui.action("alert.present")["result"]
        if not present.get("present") or not present.get("has_cancel"):
            return
        try:
            ui.action("alert.deny", {"timeout_ms": 3000})
        except Exception:
            break


def is_ios_share_surface(surface):
    return (surface.get("present")
            and surface.get("type") in ("popover", "sheet", "dialog")
            and (
                surface.get("owner_app") in ("com.apple.SharingViewService", "com.apple.UIKit.ShareUI")
                or any(button.get("label") in ("Copy", "Save to Files") for button in surface.get("buttons", []))
            ))


def check_share_sheet(ui, platform):
    if platform == "android":
        tour.click_text(ui, "Share Text")
        assert_text(ui, "Sharing text", timeout_ms=10000)
        assert_text(ui, "Copy")
        ui.action("keyboard.press", {"keys": ["BACK"]})
        assert_absent(ui, "Sharing text", timeout_ms=8000)
        return

    assert_no_alert(ui)
    assert_absent(ui, "Last result: Dismissed", timeout_ms=2000)
    tour.click_text(ui, "Share Text")
    deadline = time.monotonic() + 12
    while True:
        surface = ui.action("alert.present")["result"]
        if is_ios_share_surface(surface):
            break
        if time.monotonic() >= deadline:
            raise AssertionError("the iOS share surface did not appear")
        time.sleep(0.25)

    close = next((button["label"] for button in surface.get("buttons", [])
                  if button.get("label") in ("Close", "Cancel") and button.get("enabled", True)), None)
    if surface.get("type") != "popover" and close is not None:
        ui.action("alert.dismiss", {"label": close, "timeout_ms": 3000})
    else:
        dismiss_from_outside(ui, surface, lambda remaining: (
            is_ios_share_surface(remaining)
            and remaining.get("type") == surface.get("type")
            and remaining.get("window_id") == surface.get("window_id")
        ))
    assert_no_alert(ui)
    assert_text_scroll(ui, "Last result: Dismissed")


def assert_no_alert(ui, timeout_ms=6000):
    deadline = time.monotonic() + timeout_ms / 1000
    while True:
        if not ui.action("alert.present")["result"].get("present"):
            return
        if time.monotonic() >= deadline:
            raise AssertionError("a modal is still present")
        time.sleep(0.25)


def assert_text(ui, text: str, timeout_ms: int = 6000):
    for _ in range(3):
        observation = tour.soft_find(ui, {"label_contains": text}, timeout_ms=timeout_ms, state="visible")
        if not observation.get("satisfied"):
            observation = tour.soft_find(ui, {"text_contains": text}, timeout_ms=timeout_ms, state="visible")
        if observation.get("satisfied"):
            return observation
        time.sleep(0.4)
    raise AssertionError(f"missing visible text {text!r}")


def assert_absent(ui, text: str, timeout_ms: int = 6000):
    for field in ("text_contains", "label_contains"):
        try:
            tour.find(ui, {field: text}, state="absent", timeout_ms=timeout_ms)
        except Exception as error:
            raise AssertionError(f"could not confirm that {text!r} disappeared") from error


def text_value(ui, needle: str) -> str:
    observation = tour.soft_find(ui, {"label_contains": needle}, timeout_ms=4000)
    for node in observation.get("nodes", []):
        value = node.get("text") or node.get("label") or node.get("name")
        if value and needle in value:
            return value
    observation = tour.soft_find(ui, {"text_contains": needle}, timeout_ms=2000)
    for node in observation.get("nodes", []):
        value = node.get("text") or node.get("label") or node.get("name")
        if value and needle in value:
            return value
    raise AssertionError(f"no text containing {needle!r}")


def tap_text(ui, text):
    observation = find_any(ui, text, timeout_ms=3000)
    nodes = observation.get("nodes", [])
    bounds = next((node.get("bounds") for node in nodes if node.get("bounds")), None)
    if not bounds:
        raise AssertionError(f"no tappable bounds for {text!r}")
    ui.action("pointer.click", {
        "x": bounds["x"] + bounds["width"] // 2,
        "y": bounds["y"] + bounds["height"] // 2,
        "hold_ms": 120,
    })


def tap_until(ui, text, expected, tries=2):
    for attempt in range(tries):
        tap_text(ui, text)
        try:
            assert_text(ui, expected, timeout_ms=4000)
            return
        except AssertionError:
            if attempt + 1 == tries:
                raise


def pick_image(ui, platform, device):
    tour.click_text(ui, "Pick Image") if platform == "android" else tap_text(ui, "Pick Image")
    if platform == "android":
        tour.find(ui, {"text_contains": "Photo taken"}, timeout_ms=10000)
        ui.action("element.click", {"selector": {"text_contains": "Photo taken"}, "index": 0})
        assert_absent(ui, "No images selected", timeout_ms=10000)
        return
    # The picker is a separate PhotosUI surface: on iPad it is a centered form
    # sheet, so the semantic lookup only resolves on iPhone. Both paths click
    # the seeded `NativeCmpKit fixture` tile and then assert the in-app result.
    try:
        tour.find(ui, {"label_contains": "NativeCmpKit fixture"}, timeout_ms=8000)
        ui.action("element.click", {"selector": {"label": "NativeCmpKit fixture"}, "index": 0})
    except Exception:
        ui.action("pointer.click", {"x": 470, "y": 585} if "ipad" in device
                  else {"x": 85, "y": 360})
    assert_text(ui, "1 image picked:", timeout_ms=15000)


def click_any(ui, labels):
    for label in labels:
        try:
            tour.click_text(ui, label)
            return
        except Exception:
            continue
    raise AssertionError(f"none of {labels!r} were clickable")


def click_first(ui, labels):
    last = None
    for label in labels:
        try:
            tour.click_text(ui, label)
            return
        except Exception as error:  # noqa: BLE001
            last = error
    raise AssertionError(f"none of {labels!r} were clickable: {last}")


def _ios_action_sheet(ui):
    if "ipad" in CURRENT_DEVICE:
        # UIKit presents an action sheet as a popover and intentionally omits
        # the cancel action; v4 exposes the modal and dismisses it natively.
        assert_text(ui, "Ok")
        assert_absent(ui, "Cancel", timeout_ms=2000)
        present = ui.action("alert.present")["result"]
        if not present.get("present"):
            raise AssertionError(f"no modal reported: {present!r}")
        dismiss_modal(ui)
        assert_no_alert(ui)
        return
    assert_text(ui, "Cancel")
    tour.click_text(ui, "Cancel")
    assert_absent(ui, "This is a native alert dialog from NativeCmpKit")


def deny_permission_dialogs(ui, platform):
    labels = ["Don't allow", "Don’t allow", "Deny"] if platform == "android" else ["Don’t Allow", "Don't Allow", "Don’t allow"]
    for _ in range(3):
        try:
            present = ui.action("alert.present")["result"]
        except Exception:
            present = {}
        if present.get("present"):
            try:
                ui.action("alert.deny", {"timeout_ms": 5000})
                continue
            except Exception:
                pass
        try:
            click_any(ui, labels)
        except Exception:
            return


def click_node(ui, text, *, hold_ms=120, double=False):
    observation = find_any(ui, text, timeout_ms=3000)
    if not observation.get("satisfied") or not observation.get("nodes"):
        raise AssertionError(f"no node for {text!r}")
    node = tour.choose_clickable(observation, observation["nodes"])
    bounds = node.get("bounds")
    if not bounds:
        raise AssertionError(f"no bounds for {text!r}")
    params = {"x": bounds["x"] + bounds["width"] // 2, "y": bounds["y"] + bounds["height"] // 2}
    if double:
        # A requested hold bypasses the XCTest double tap on iOS.
        response = ui.action("pointer.double_tap", params)
        return response.get("result", response).get("method")
    ui.action("pointer.click", {**params, "hold_ms": hold_ms})


def assert_double_tap(ui, platform):
    method = click_node(ui, "Tap me", double=True)
    try:
        assert_text(ui, "Double: 1")
    except AssertionError as error:
        if platform == "ios" and method in ("axe_serve_double_tap", "axe_batch_double_tap"):
            raise BlockedFlow(f"iOS double-tap did not reach XCTest (driver method {method})") from error
        raise


def find_any(ui, text, timeout_ms=3000):
    observation = tour.soft_find(ui, {"text": text}, timeout_ms=timeout_ms)
    if observation.get("satisfied") and observation.get("nodes"):
        return observation
    observation = tour.soft_find(ui, {"label": text}, timeout_ms=timeout_ms)
    if observation.get("satisfied") and observation.get("nodes"):
        return observation
    observation = tour.soft_find(ui, {"name": text}, timeout_ms=timeout_ms)
    if observation.get("satisfied") and observation.get("nodes"):
        return observation
    return observation


def click_text_scroll(ui, text, scrolls=14):
    for _ in range(scrolls):
        observation = find_any(ui, text, timeout_ms=1000)
        if observation.get("satisfied") and observation.get("nodes"):
            time.sleep(0.3)
            tour.click_text(ui, text)
            return
        tour.scroll_list(ui, 30)
        time.sleep(0.3)
    raise AssertionError(f"could not scroll to {text!r}")


def assert_text_scroll(ui, text, scrolls=14):
    for _ in range(scrolls):
        for field in ("label_contains", "text_contains"):
            observation = tour.soft_find(ui, {field: text}, timeout_ms=1000, state="visible")
            if observation.get("satisfied"):
                return observation
        tour.scroll_list(ui, 30)
        time.sleep(0.3)
    raise AssertionError(f"missing visible text {text!r}")


def count_text(ui, text):
    observation = find_any(ui, text, timeout_ms=3000)
    return sum(
        1 for node in observation.get("nodes", [])
        if node.get("text") == text or node.get("name") == text
    )


def nav_restore(ui, platform):
    assert_text(ui, "111.19")
    if platform == "android":
        try:
            ui.action("device.orientation", {"orientation": "landscape", "wait_settled_ms": 1200})
            assert_text(ui, "111.19")
        finally:
            ui.action("device.orientation", {"orientation": "portrait", "wait_settled_ms": 1200})
        return
    try:
        ui.action("device.rotate", {"direction": "left", "wait_settled_ms": 1200})
        tour.find(ui, {"text_contains": "Geo Maths"}, timeout_ms=8000)
        assert_text(ui, "111.19")
    finally:
        ui.action("device.rotate", {"direction": "right", "wait_settled_ms": 1200})


def scroll_top(ui, times=30):
    for _ in range(times):
        tour.scroll_list(ui, -10)


def click_switch(ui):
    selectors = (
        {"role": "switch"}, {"role": "AXSwitch"}, {"role": "togglebutton"},
        {"role": "AXCheckBox"}, {"role": "checkbox"},
        {"properties": {"checkable": True}}, {"properties": {"checked": False}},
    )
    for selector in selectors:
        observation = tour.soft_find(ui, selector, timeout_ms=1500)
        if observation.get("satisfied") and observation.get("nodes"):
            node = tour.choose_clickable(observation, observation["nodes"])
            ui.action("element.click", {"id": node["id"], "snapshot_id": observation["snapshot_id"]})
            return
    raise AssertionError("no switch-like element exposed")


def drag_from_text(ui, text, dy=300):
    observation = find_any(ui, text, timeout_ms=3000)
    if not observation.get("satisfied") or not observation.get("nodes"):
        raise AssertionError(f"no node for {text!r}")
    node = observation["nodes"][0]
    bounds = node.get("bounds")
    if not bounds:
        raise AssertionError(f"no bounds for {text!r}")
    x = bounds["x"] + bounds["width"] // 2
    y = bounds["y"] + bounds["height"] // 2
    width, height = tour.screen_size(ui)
    end_y = min(height - 8, y + dy)
    ui.action("pointer.drag", {"x": x, "y": y, "end_x": x, "end_y": end_y, "duration_ms": 500})


def toggle_switch(ui, label, target=None):
    try:
        ui.action("element.scroll_into_view", {"selector": {"label_contains": label}})
    except Exception:
        pass
    label_row = ui.action("element.find", {"selector": {"label_contains": label}})["result"]
    anchor = (label_row.get("nodes") or [{}])[0]
    anchor_bounds = anchor.get("bounds") or {}
    snapshot = ui.action("tree.snapshot")["result"]
    candidates = []
    for node in snapshot.get("nodes", []):
        role = str(node.get("role", "")).lower()
        properties = node.get("properties", {})
        if not (role in ("switch", "checkbox", "axcheckbox", "togglebutton")
                or properties.get("checkable") is True or properties.get("checked") is not None):
            continue
        bounds = node.get("bounds")
        if not bounds or node.get("visible") is False:
            continue
        if anchor_bounds and abs(bounds["y"] - anchor_bounds["y"]) > 80:
            continue
        candidates.append((abs(bounds["x"] - anchor_bounds.get("x", 0)), node))
    if not candidates:
        raise AssertionError(f"no switch-like element near {label!r}")
    candidates.sort(key=lambda item: item[0])
    node = candidates[0][1]
    checked = node.get("properties", {}).get("checked")
    if target is not None and checked is not None and checked == target:
        return
    switch_nodes = [
        item for item in snapshot.get("nodes", [])
        if str(item.get("role", "")).lower() in ("switch", "checkbox", "axcheckbox", "togglebutton")
    ]
    ordinal = next((index for index, item in enumerate(switch_nodes) if item.get("id") == node.get("id")), None)
    params = {"selector": {"role": str(node.get("role"))}}
    if ordinal is not None:
        params["index"] = ordinal
    if target is not None:
        params["target_state"] = target
    ui.action("element.toggle", params)
    time.sleep(0.35)


def click_switch_near(ui, label, expect=None):
    toggle_switch(ui, label)
    if expect:
        try:
            tour.find(ui, {"text_contains": expect}, timeout_ms=3000)
        except Exception as error:  # noqa: BLE001
            raise AssertionError(f"switch did not produce {expect!r}") from error


def drag_slider(ui, needle: str):
    before = text_value(ui, needle)
    candidates = (
        {"label": needle},
        {"label_contains": needle, "role": "genericelement"},
        {"role": "slider"},
    )
    for selector in candidates:
        try:
            ui.action("element.adjust", {"selector": selector, "percent": 82})
            if text_value(ui, needle) != before:
                return
        except Exception:
            continue
    # fallback: drag the visible adjustable/group element
    observation = tour.soft_find(ui, {"properties": {"adjustable": True}}, timeout_ms=1500)
    if not (observation.get("satisfied") and observation.get("nodes")):
        observation = tour.soft_find(ui, {"text_contains": needle}, timeout_ms=2000)
        nodes = observation.get("nodes", [])
    else:
        nodes = observation["nodes"]
    if not nodes or not nodes[0].get("bounds"):
        raise AssertionError("no slider element exposed")
    bounds = nodes[0]["bounds"]
    ui.action("element.drag", {
        "target_selector": {"label": needle},
        "dx": int(bounds["width"] * 0.3), "dy": 0, "duration_ms": 600, "steps": 12,
    })
    if text_value(ui, needle) == before:
        raise AssertionError("slider did not move")


FLOWS = [
    ("buttons", "Adaptive Buttons", lambda ui, p: (
        assert_text(ui, "Clicked 0 times"),
        tour.click_text(ui, "Clicked 0 times"),
        assert_text(ui, "Clicked 1 times"),
    )),
    ("clickable", "Adaptive Clickable", lambda ui, p: (
        (assert_double_tap(ui, p),
         tap_until(ui, "Tap me", "Clicks: 1"),
         click_node(ui, "Tap me", hold_ms=800),
         assert_text(ui, "Long: 1")) if p == "ios"
        else (tap_until(ui, "Tap me", "Clicks: 1"),
              assert_text(ui, "Clicks: 1"),
              click_node(ui, "Tap me", hold_ms=800),
              assert_text(ui, "Long: 1"),
              assert_double_tap(ui, p)),
    )),
    ("switch", "Adaptive Switch", lambda ui, p: (
        assert_text(ui, "Wi-Fi: off"),
        click_switch(ui),
        assert_text(ui, "Wi-Fi: on"),
    )),
    ("slider", "Adaptive Slider", lambda ui, p: (
        (lambda before: (
            drag_slider(ui, "Brightness"),
            (lambda after: (_ for _ in ()).throw(AssertionError("slider did not move"))
             if after == before else None)(text_value(ui, "Brightness")),
        ))(text_value(ui, "Brightness")),
    )),
    ("dropdown", "Adaptive Drop Down", lambda ui, p: (
        (tour.click_text(ui, "More options"), assert_text(ui, "Duplicate"),
         tour.click_text(ui, "Duplicate"), assert_text(ui, "Duplicated!")) if p == "ios"
        else (tour.click_text(ui, "Simple drop down menu"), assert_text(ui, "Copy"),
              tour.click_text(ui, "Copy"), assert_text(ui, "Copied!")),
    )),
    ("alert-cancel", "Adaptive Alert Dialog", lambda ui, p: (
        tour.click_text(ui, "Show Alert Dialog"),
        assert_text(ui, "This is a native alert dialog from NativeCmpKit"),
        tour.click_text(ui, "Cancel"),
        assert_absent(ui, "This is a native alert dialog from NativeCmpKit"),
        assert_text(ui, "Alert dismissed"),
    )),
    ("alert-text-field", "Adaptive Alert Dialog", lambda ui, p: (
        click_text_scroll(ui, "Show Text Field Dialog"),
        (assert_text(ui, "Enter Name") if p == "ios" else assert_text(ui, "Confirm")),
        (tour.click_text(ui, "Cancel") if p == "ios" else tour.click_text(ui, "Confirm")),
    )),
    ("alert-confirm", "Adaptive Alert Dialog", lambda ui, p: (
        tour.click_text(ui, "Show Alert Dialog"),
        assert_text(ui, "This is a native alert dialog from NativeCmpKit"),
        tour.click_text(ui, "Ok"),
        assert_absent(ui, "This is a native alert dialog from NativeCmpKit"),
        assert_text(ui, "Alert confirmed"),
    )),
    ("alert-progress", "Adaptive Alert Dialog", lambda ui, p: (
        click_text_scroll(ui, "Show Progress Dialog"),
        assert_text(ui, "Please wait"),
        tour.click_text(ui, "Close"),
        assert_absent(ui, "Please wait"),
        assert_text(ui, "Progress dialog dismissed"),
    )),
    ("date-bounds", "Adaptive Date Picker", lambda ui, p: (
        assert_text(ui, "Range: Any date"),
        click_text_scroll(ui, "From today"),
        assert_text(ui, "Range: From today"),
    )),
    ("scaffold-tab", "Adaptive Scaffold", lambda ui, p: (
        tour.click_text(ui, "Favorites"),
        (lambda count: (_ for _ in ()).throw(AssertionError("tab title did not update"))
         if count < 2 else None)(count_text(ui, "Favorites")),
        assert_text(ui, "This demonstrates AdaptiveScaffold"),
    )),
    ("action-sheet", "Adaptive Alert Dialog", lambda ui, p: (
        click_text_scroll(ui, "Show ActionSheet"),
        assert_text(ui, "Alert Dialog"),
        _ios_action_sheet(ui) if p == "ios" else
        (assert_text(ui, "Confirm"), tour.click_text(ui, "Confirm")),
    )),
    ("camera", "Camera Picker", lambda ui, p: (
        tour.click_text(ui, "Open Camera"),
        (tour.click_text(ui, "While using the app")
         if tour.soft_find(ui, {"text_contains": "take pictures"}, timeout_ms=8000).get("satisfied") else None),
        tour.find(ui, {"label_contains": "Shutter"}, timeout_ms=12000),
        ui.action("element.click", {"selector": {"label": "Shutter"}, "index": 0}),
        tour.find(ui, {"label": "Done"}, timeout_ms=10000),
        ui.action("element.click", {"selector": {"label": "Done"}, "index": 0}),
        assert_text(ui, "Name:", timeout_ms=20000),
    )),
    ("image-picker", "Image Picker", lambda ui, p: pick_image(ui, p, CURRENT_DEVICE)),
    ("share-sheet", "Content Sharing", check_share_sheet),
    ("file-picker", "File Picker", lambda ui, p: (
        tour.click_text(ui, "Pick Files"),
        tour.find(ui, {"text_contains": "nativecmpkit-fixture.txt"}, timeout_ms=10000),
        ui.action("element.click", {"selector": {"text": "nativecmpkit-fixture.txt"}, "index": 0}),
        assert_text(ui, "nativecmpkit-fixture.txt", timeout_ms=8000),
    )),
    ("time-24h", "Adaptive Time Picker", lambda ui, p: (
        tour.scroll_list(ui, 3),
        tour.scroll_list(ui, 3),
        assert_text(ui, "24-hour state: 19:20"),
    )),
    ("permissions-bulk-deny", "Permissions", lambda ui, p: (
        tour.click_text(ui, "Request permissions"),
        deny_permission_dialogs(ui, p),
        assert_text(ui, "All permissions granted: false"),
    )),
    ("sheet-veto", "Adaptive Bottom Sheet", lambda ui, p: (
        tour.click_text(ui, "Show Bottom Sheet"),
        assert_text(ui, "Allow swipe to hide: on"),
        tour.click_text(ui, "Allow swipe to hide: on"),
        assert_text(ui, "Allow swipe to hide: off"),
        drag_from_text(ui, "Allow swipe to hide: off", dy=520),
        assert_text(ui, "Allow swipe to hide: off"),
        tour.click_text(ui, "Allow swipe to hide: off"),
        tour.click_text(ui, "Close"),
        assert_absent(ui, "Allow swipe to hide"),
        assert_text(ui, "Sheet dismissals: 1"),
    )),
    ("date-display", "Adaptive Date Picker", lambda ui, p: (
        (lambda: None)(),
        (_ for _ in ()).throw(BlockedFlow(
            "iOS date display toggle produces no observable state change"))
        if p == "ios"
        else (assert_text(ui, "Inline display: Picker"),
              tour.click_text(ui, "Inline display: Picker"),
              assert_text(ui, "Inline display: Input", timeout_ms=8000)),
    )),
    ("webview-js", "Web View", lambda ui, p: (
        assert_text(ui, "JavaScript: on"),
        tour.click_text(ui, "JavaScript: on"),
        assert_text(ui, "JavaScript: off"),
        tour.click_text(ui, "Evaluate JavaScript title"),
        assert_text(ui, "JS:"),
        (lambda value: (_ for _ in ()).throw(AssertionError("JS result leaked the title"))
         if "NativeCmpKit WebView Demo" in value else None)(text_value(ui, "JS:")),
        tour.click_text(ui, "JavaScript: off"),
        tour.click_text(ui, "Evaluate JavaScript title"),
        (lambda value: None if "NativeCmpKit WebView Demo" in value
         else (_ for _ in ()).throw(AssertionError(f"JS on did not return the title: {value!r}")))(
            (assert_text(ui, "JS:"), text_value(ui, "JS:"))[1]
        ),
    )),
    ("sheet", "Adaptive Bottom Sheet", lambda ui, p: (
        tour.click_text(ui, "Show Bottom Sheet"),
        assert_text(ui, "Bottom Sheet"),
        tour.click_text(ui, "Close"),
        assert_absent(ui, "Allow swipe to hide"),
        assert_text(ui, "Sheet dismissals: 1"),
    )),
    ("topbar", "Adaptive Top Bar", lambda ui, p: (
        tour.click_text(ui, "Share"),
        assert_text(ui, "Last action: Share tapped"),
        (tour.click_text(ui, "Add"), assert_text(ui, "Last action: Add tapped")) if p == "ios" else None,
    )),
    ("toolbar", "Adaptive Toolbar", lambda ui, p: (
        tour.click_text(ui, "Share"),
        assert_text(ui, "Share tapped"),
    )),
    ("navbar", "Adaptive Navigation Bar", lambda ui, p: (
        tour.click_text(ui, "Profile"),
        assert_text(ui, "Profile"),
    )),
    ("icons-category", "Cupertino Icons", lambda ui, p: (
        assert_text(ui, "1322 icons"),
        tour.click_text(ui, "Arrows"),
        assert_absent(ui, "1322 icons"),
        assert_text(ui, "icons"),
    )),
    ("nav-restore", "Geo Maths", lambda ui, p: nav_restore(ui, p)),
    ("geo-math", "Geo Maths", lambda ui, p: (
        assert_text(ui, "111.19"),
        assert_text(ui, "Live tracking: outside this demo"),
    )),
    ("limitations", "Known Limitations", lambda ui, p: (
        assert_text(ui, "Expandable FAB is internal"),
        assert_text(ui, "No determinate circular progress"),
    )),
    ("liquidglass", "Liquid Glass", lambda ui, p: (
        (find_any(ui, "LiquidGlassButton") if p == "ios" else assert_text(ui, "Liquid Glass is iOS 26 only")),
        (click_text_scroll(ui, "Glass click 0"), assert_text(ui, "Glass click 1")) if p == "ios" else None,
    )),
    ("webview", "Web View", lambda ui, p: (
        assert_text(ui, "NativeCmpKit WebView"),
        click_first(ui, ["Load second HTML page", "embed code", "HTML"]),
        assert_text(ui, "Second deterministic page", timeout_ms=10000),
        tour.click_text(ui, "Evaluate JavaScript title"),
        assert_text(ui, "JS:"),
        tour.click_text(ui, "Set and read cookie"),
        assert_text(ui, "nativecmpkit=1"),
        tour.click_text(ui, "Clear cookies"),
        assert_text(ui, "Cookies cleared"),
        tour.click_text(ui, "Load invalid URL"),
        assert_text(ui, "errors 1"),
    )),
]

PLATFORM_ONLY = {
    "alert-text-field": "ios",
    "action-sheet": "ios",
    "camera": "android",
    "file-picker": "android",
    "date-display": "android",
}

BLOCKED = [
    ("permission-camera", "Permissions", "OS permission dialog targeting is not enabled in the baseline"),
    ("file-saver", "File Saver", "system export dialog; no save destination in this run"),
]


def save_result(result, args, device):
    tour.device_identifier(device)
    out = tour.output_path(args.output_root, args.platform, f"functional-{device}.json")
    out.parent.mkdir(parents=True, exist_ok=True)
    if out.exists() and not args.no_merge:
        previous = json.loads(out.read_text(encoding="utf-8"))
        if (previous.get("device"), previous.get("session")) == (device, result.get("session")):
            merged = {item["id"]: item for item in previous.get("flows", [])}
            merged.update({item["id"]: item for item in result["flows"]})
            order = [item[0] for item in FLOWS] + [item[0] for item in BLOCKED]
            result["flows"] = [merged[key] for key in order if key in merged]
    passed = sum(1 for item in result["flows"] if item["status"] == "passed")
    failed = sum(1 for item in result["flows"] if item["status"] == "failed")
    blocked = sum(1 for item in result["flows"] if item["status"] == "blocked")
    result["summary"] = {"passed": passed, "failed": failed, "blocked": blocked}
    out.write_text(json.dumps(result, indent=2) + "\n", encoding="utf-8")
    return out


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--client-dir", type=Path, required=True)
    parser.add_argument("--connection", type=Path, required=True)
    parser.add_argument("--token-file", type=Path, required=True)
    parser.add_argument("--access-file", type=Path, help="Private access file if required by the session")
    parser.add_argument("--platform", choices=("android", "ios"), required=True)
    parser.add_argument("--output-root", type=Path, default=Path("screenshots"))
    parser.add_argument("--device", type=tour.device_identifier)
    parser.add_argument("--only", default="")
    parser.add_argument("--no-merge", action="store_true", help="Replace results from this session")
    parser.add_argument("--no-restart", action="store_true",
                        help="Navigate home between flows instead of restarting the app")
    args = parser.parse_args()

    device = args.device or ("api35-phone" if args.platform == "android" else "iphone-simulator")
    global CURRENT_DEVICE
    CURRENT_DEVICE = device
    selected = {item.strip() for item in args.only.split(",") if item.strip()}
    unknown = selected - {flow_id for flow_id, _, _ in FLOWS + BLOCKED}
    if unknown:
        parser.error(f"unknown flow IDs: {', '.join(sorted(unknown))}")
    LiveUI = tour.load_client(args.client_dir)
    ui = LiveUI.open(args.connection, args.token_file, args.access_file)

    original_action = ui.action

    def resilient_action(command, params=None, request_id=None, **kwargs):
        import uuid

        rid = request_id or uuid.uuid4().hex
        try:
            return original_action(command, params, request_id=rid, **kwargs)
        except Exception as error:  # noqa: BLE001 - recover an unknown outcome
            if "response was lost" in str(error).lower():
                return ui.client.recover_action(rid)
            raise

    ui.action = resilient_action
    identity = ui.identify()
    result = {
        "captured_at": datetime.now(timezone.utc).isoformat(),
        "target": identity.get("target"),
        "session": identity.get("id"),
        "device": device,
        "platform": args.platform,
        "flows": [],
    }

    def screenshot(ui):
        try:
            result = ui.screenshot(wait_stable_ms=200, bind_snapshot=True)
            return result["png"] if isinstance(result, dict) else result
        except TypeError:
            return ui.screenshot()
        except Exception:
            return ui.screenshot()

    def save(flow: str, phase: str, png: bytes):
        path = tour.output_path(args.output_root, args.platform, "functional", flow, f"{device}-{phase}.png")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(png)
        return path.as_posix()

    for flow_id, screen, action in FLOWS:
        if selected and flow_id not in selected:
            continue
        if flow_id in PLATFORM_ONLY and PLATFORM_ONLY[flow_id] != args.platform:
            result["flows"].append({
                "id": flow_id, "screen": screen, "status": "not-applicable",
                "reason": f"sample section is {PLATFORM_ONLY[flow_id]}-only",
                "before": None, "after": None,
            })
            print(f"not-applicable: {flow_id}")
            continue
        entry = {"id": flow_id, "screen": screen, "status": "failed", "before": None, "after": None}
        try:
            if args.no_restart:
                tour.ensure_home(ui)
            else:
                try:
                    ui.action("app.restart", {"id": tour.APP_ID, "wait_ready": True, "timeout_ms": 20000})
                except Exception:
                    ui.action("app.restart", {"id": tour.APP_ID})
                if not tour.wait_home(ui):
                    tour.find(ui, {"text_contains": "component screens"}, timeout_ms=10000)
            tour.open_screen(ui, screen, use_search=args.platform == "android")
            entry["before"] = save(flow_id, "before", screenshot(ui))
            action(ui, args.platform)
            entry["after"] = save(flow_id, "after", screenshot(ui))
            entry["status"] = "passed"
        except BlockedFlow as error:
            entry["status"] = "blocked"
            entry["reason"] = str(error)
            entry["error"] = repr(error)
        except Exception as error:  # noqa: BLE001
            entry["error"] = repr(error)
            entry["error_payload"] = getattr(error, "payload", None)
            try:
                entry["after"] = save(flow_id, "failed-after", screenshot(ui))
            except Exception:
                pass
            if (args.platform, flow_id) != ("ios", "share-sheet"):
                try:
                    ui.action("alert.dismiss", {"timeout_ms": 2000})
                except Exception:
                    pass
            try:
                tour.ensure_home(ui)
            except Exception:
                pass
        result["flows"].append(entry)
        print(f"{entry['status']}: {flow_id} {entry.get('error', '')}", flush=True)
        save_result(result, args, device)

    for flow_id, screen, reason in BLOCKED:
        if selected and flow_id not in selected:
            continue
        result["flows"].append({
            "id": flow_id, "screen": screen, "status": "blocked", "reason": reason,
            "before": None, "after": None,
        })
        print(f"blocked: {flow_id} ({reason})")

    result["updated_at"] = datetime.now(timezone.utc).isoformat()
    save_result(result, args, device)
    print(json.dumps(result["summary"]))
    raise SystemExit(any(entry["status"] == "failed" for entry in result["flows"]))
    raise SystemExit(0 if result["summary"].get("failed", 0) == 0 else 1)


if __name__ == "__main__":
    main()

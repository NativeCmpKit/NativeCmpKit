#!/usr/bin/env python3
"""Generate the NativeCmpKit showcase coverage manifest and readable index.

The JSON file is authoritative. Rows start as not-run and are updated from
reviewed hosted sessions. Regenerate after editing the row table below:

    python3 showcase/generate_coverage.py
"""

from __future__ import annotations

import json
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BASE_SHA = "814f2d7961ef2f520f72f445776144270c0d680e"
BRANCH = "development/preview-hardening"
ANDROID_APP = "io.github.apdelrahman1911.nativecmpkit.sample"
IOS_BUNDLE = "io.github.apdelrahman1911.nativecmpkit.sample"

SUPPORT_ALL = ("supported", "supported", "supported", "supported")
SUPPORT_MOBILE = ("supported", "supported", "unsupported", "unsupported")
SUPPORT_IOS = ("unsupported", "supported", "unsupported", "unsupported")
SUPPORT_ANDROID = ("supported", "unsupported", "unsupported", "unsupported")
SUPPORT_NONE = ("unsupported", "unsupported", "unsupported", "unsupported")


def slug(value: str) -> str:
    out = []
    for ch in value.lower():
        if ch.isalnum():
            out.append(ch)
        elif out and out[-1] != "-":
            out.append("-")
    return "".join(out).strip("-")


def support(values: tuple[str, str, str, str]) -> dict[str, str]:
    return dict(zip(("android", "ios", "desktop", "web"), values))


def row(
    row_id: str,
    module: str,
    component: str,
    variant: str,
    values,
    route: str,
    steps: list[str],
    expected: list[str],
    *,
    window: str = "phone",
    setup: list[str] | None = None,
    limitations: list[str] | None = None,
    screenshot: str | None = None,
) -> dict:
    values = SUPPORT_ALL if values == "all" else values
    values = SUPPORT_MOBILE if values == "mobile" else values
    values = SUPPORT_IOS if values == "ios" else values
    values = SUPPORT_ANDROID if values == "android" else values
    values = SUPPORT_NONE if values == "none" else values
    support_map = support(values)
    component_slug = slug(component)
    scenario_slug = slug(variant)
    shots = screenshot or {
        "android": f"screenshots/android/{component_slug}/{scenario_slug}/api35-phone.png",
        "ios": f"screenshots/ios/{component_slug}/{scenario_slug}/iphone-simulator.png",
    }
    execution = {
        platform: {
            "status": "not-run" if state == "supported" else "not-applicable",
            "run": None,
            "attempt": None,
            "job": None,
        }
        for platform, state in support_map.items()
    }
    return {
        "id": row_id,
        "module": module,
        "component": component,
        "variant": variant,
        "support": support_map,
        "windowClass": window,
        "route": route,
        "setup": setup or [],
        "steps": steps,
        "expected": expected,
        "flowId": f"android-phone-{slug(component)}-{scenario_slug}",
        "screenshot": shots,
        "execution": execution,
        "defect": None,
        "limitations": limitations or [],
    }


ROWS = [
    # UI controls
    row("UI-BUTTON-001", "nativecmpkit-ui", "AdaptiveButton", "filled enabled and disabled",
        "all", "Button",
        ["Open the Button screen", "Tap the enabled filled button", "Read the click counter"],
        ["Counter increments from 0 to 1", "The disabled button stays visible and unchanged"]),
    row("UI-BUTTON-002", "nativecmpkit-ui", "AdaptiveButton", "icon and label content",
        "all", "Button",
        ["Open the Button screen", "Inspect the icon-label row"],
        ["The label is visible", "The leading icon has a non-empty content description where supplied"]),
    row("UI-BUTTON-003", "nativecmpkit-ui", "AdaptiveIconButton", "three enabled and one disabled",
        "all", "Button",
        ["Open the Button screen", "Inspect the icon-button row"],
        ["Four icon buttons render", "The disabled button cannot be activated"]),
    row("UI-BUTTON-004", "nativecmpkit-ui", "CupertinoButton", "filled, bordered, plain, disabled",
        "all", "Button",
        ["Open the Button screen", "Inspect the Cupertino section", "Tap the filled variant"],
        ["All color factories render distinct containers",
         "Disabled variant uses the disabled alpha and does not count as a tap"],
        limitations=["The public API has no size parameter and no selected state."]),
    row("UI-CLICK-001", "nativecmpkit-ui", "Modifier.adaptiveClickable", "single, long, double, disabled",
        "all", "AdaptiveClickable",
        ["Open the Adaptive Clickable screen", "Tap, long-press, and double-tap the card",
         "Read the event log"],
        ["Each gesture is counted once", "The disabled card stays inert",
         "The Material platform shows indication while iOS uses press scale"]),
    row("UI-SWITCH-001", "nativecmpkit-ui", "AdaptiveSwitch", "on, off and disabled",
        "all", "Switch",
        ["Open the Switch screen", "Toggle the first switch", "Inspect the disabled switch"],
        ["The readout follows the checked state", "The disabled switch does not change"]),
    row("UI-SWITCH-002", "nativecmpkit-ui", "CupertinoSwitch", "on, off, disabled, thumb content",
        "all", "Switch",
        ["Open the Switch screen", "Inspect the Cupertino section"],
        ["The 51x31 track and thumb render on every target",
         "The disabled switch cannot be toggled"],
        limitations=["On iOS 26 AdaptiveSwitch drops thumbContent and custom colors; CupertinoSwitch is the parity control."]),
    row("UI-SLIDER-001", "nativecmpkit-ui", "AdaptiveSlider", "continuous value readout",
        "all", "Slider",
        ["Open the Slider screen", "Drag the brightness slider", "Read the percentage"],
        ["The percentage follows the thumb", "The value stays within 0..100"]),
    row("UI-SLIDER-002", "nativecmpkit-ui", "AdaptiveSlider", "discrete steps",
        "all", "Slider",
        ["Open the Slider screen", "Move the stepped slider to several positions"],
        ["Values snap to the stepped positions", "Tick marks are visible on iOS below 26"],
        limitations=["iOS 26 LiquidGlassSlider silently drops the steps parameter."]),
    row("UI-SLIDER-003", "nativecmpkit-ui", "AdaptiveSlider", "disabled and custom range",
        "all", "Slider",
        ["Open the Slider screen", "Inspect the disabled slider", "Drag the 0..100 slider"],
        ["The disabled slider does not move", "The custom range readout reaches 100"]),
    row("UI-PROGRESS-001", "nativecmpkit-ui", "AdaptiveCircularProgressIndicator", "indeterminate sizes",
        "all", "ProgressBar",
        ["Open the Progress Bar screen", "Inspect the three sizes"],
        ["All three indeterminate indicators render and animate",
         "No determinate progress control is advertised"]),
    row("UI-PROGRESS-002", "nativecmpkit-ui", "CupertinoActivityIndicator", "spinner",
        "all", "ProgressBar",
        ["Open the Progress Bar screen", "Inspect the Cupertino spinner"],
        ["The eight-spoke spinner is visible", "Progress semantics are present"]),
    row("UI-PROGRESS-003", "nativecmpkit-ui", "AdaptiveCircularProgressIndicator", "determinate",
        "none", "ProgressBar",
        ["Attempt to construct a determinate indicator from public API"],
        ["No determinate parameter or overload exists"],
        screenshot={"android": "screenshots/android/ui-progress/unsupported-determinate/api35-phone.png",
                    "ios": "screenshots/ios/ui-progress/unsupported-determinate/iphone-simulator.png"},
        limitations=["Determinate circular progress is not part of the public API."]),
    row("UI-FAB-001", "nativecmpkit-ui", "AdaptiveExpandableFAB", "expanded/collapsed",
        "none", "Button",
        ["Attempt to call AdaptiveExpandableFAB from the showcase module"],
        ["Compilation is impossible because the declaration is internal"],
        screenshot={"android": "screenshots/android/ui-fab/unsupported-internal/api35-phone.png",
                    "ios": "screenshots/ios/ui-fab/unsupported-internal/iphone-simulator.png"},
        limitations=["AdaptiveExpandableFAB and UIKitExpandableFABItem are internal in this revision."]),

    # Date and time
    row("UI-DATE-001", "nativecmpkit-ui", "AdaptiveDatePicker", "inline selection and readout",
        "all", "DatePicker",
        ["Open the Date Picker screen", "Select a different day", "Read the selected date"],
        ["The readout changes", "The native iOS calendar or Material picker is used"]),
    row("UI-DATE-002", "nativecmpkit-ui", "AdaptiveCompactDatePicker", "open, confirm, cancel",
        "all", "DatePicker",
        ["Open the Date Picker screen", "Open the compact picker", "Cancel once",
         "Open again and confirm a date"],
        ["Cancel leaves the previous selection", "Confirm updates the readout"]),
    row("UI-DATE-003", "nativecmpkit-ui", "AdaptiveDateRangePicker", "start and end transition",
        "all", "DatePicker",
        ["Open the Date Picker screen", "Tap a start day", "Tap a later end day",
         "Tap inside the completed range"],
        ["The range start/end readout appears", "A tap inside a completed range starts a new range",
         "The iOS < 16.2 fallback is labelled as Material"]),
    row("UI-DATE-004", "nativecmpkit-ui", "DateBounds and SelectableDates", "bounded weekdays only",
        "all", "DatePicker",
        ["Open the Date Picker screen", "Enable Weekdays only", "Attempt a weekend",
         "Choose Next 30 days"],
        ["Weekend selection is rejected or snapped to a selectable day",
         "Dates outside the bound are unavailable"]),
    row("UI-DATE-005", "nativecmpkit-ui", "UIKitDisplayMode", "picker and wheels",
        "ios", "DatePicker",
        ["Open the Date Picker screen on iOS", "Inspect the wheels picker"],
        ["The wheels presentation differs from the inline calendar",
         "The mode is fixed at state creation"]),
    row("UI-TIME-001", "nativecmpkit-ui", "AdaptiveTimePicker", "12-hour and 24-hour states",
        "all", "TimePicker",
        ["Open the Time Picker screen", "Inspect both states"],
        ["Both time readouts render", "The iOS format follows the device locale even when is24Hour differs"]),

    # Presentation
    row("UI-ALERT-001", "nativecmpkit-ui", "AdaptiveAlertDialog", "two-button confirm and cancel",
        "all", "Dialog",
        ["Open the Alert Dialog screen", "Show the simple dialog", "Tap Cancel",
         "Show again and tap Ok"],
        ["Cancel closes without a confirmation", "Ok closes and records the confirmation"]),
    row("UI-ALERT-002", "nativecmpkit-ui", "AdaptiveAlertDialog", "single button",
        "all", "Dialog",
        ["Open the Alert Dialog screen", "Show the single-button dialog", "Tap Got it"],
        ["Only one action is visible", "The dialog dismisses"]),
    row("UI-ALERT-PROGRESS", "nativecmpkit-ui", "AdaptiveAlertDialog", "indeterminate progress content",
        "all", "Dialog",
        ["Open Adaptive Alert Dialog", "Tap Show Progress Dialog", "Close it"],
        ["Material alert shows an indeterminate spinner", "The dismissal readout updates"],
        limitations=["The native iOS alert displays the waiting message and Close action."]),
    row("UI-ALERT-003", "nativecmpkit-ui", "AdaptiveBasicAlertDialog", "text fields and critical severity",
        "ios", "Dialog",
        ["Open the Alert Dialog screen on iOS", "Show the text-field dialog",
         "Type a name", "Show the complex dialog"],
        ["The confirm action enables after typing", "Secure/number-pad fields are configured",
         "Critical severity is applied on supported UIKit hosts"]),
    row("UI-ALERT-004", "nativecmpkit-ui", "AlertDialogIosStyle.ActionSheet", "iPhone sheet and iPad popover",
        "ios", "Dialog",
        ["Open the Alert Dialog screen", "Show the ActionSheet"],
        ["iPhone presents a bottom action sheet",
         "iPad presents a centred popover because no public anchor API exists"],
        limitations=["The iPad anchor is the presenting view, not a caller-selected source view or bar item."]),
    row("UI-SHEET-001", "nativecmpkit-ui", "AdaptiveBottomSheet", "show, content, dismiss",
        "all", "BottomSheet",
        ["Open the Bottom Sheet screen", "Open the sheet", "Interact with its content",
         "Swipe down"],
        ["The sheet presents with a drag handle", "Dismissal reports back",
         "The iOS inset/shape parameters are ignored"]),

    # Menus and bars
    row("UI-MENU-001", "nativecmpkit-ui", "AdaptiveDropDown", "simple destructive and disabled items",
        "all", "DropDown",
        ["Open the Drop Down screen", "Open the simple menu", "Tap an enabled item",
         "Reopen and inspect the disabled item"],
        ["The selected action readout changes", "The destructive item is styled as destructive",
         "The disabled item does not fire"]),
    row("UI-MENU-002", "nativecmpkit-ui", "AdaptiveDropDownSection", "sections",
        "all", "DropDown",
        ["Open the Drop Down screen", "Open the sectioned menu"],
        ["iOS shows inline submenus", "Material shows the caller-built section divider"]),
    row("UI-BAR-001", "nativecmpkit-ui", "AdaptiveScaffold", "top bar, bottom bar, content padding",
        "all", "ScaffoldDemo",
        ["Open the Scaffold screen", "Inspect the content padding", "Switch tabs"],
        ["Content is not obscured by the bars", "The tab selection changes"]),
    row("UI-BAR-002", "nativecmpkit-ui", "AdaptiveTopBar", "title, leading, trailing, menu",
        "all", "TopBarDemo",
        ["Open the Top Bar screen", "Inspect the title and items", "Open the trailing menu"],
        ["The title is visible", "Bar items render natively on iOS",
         "The menu action fires"]),
    row("UI-BAR-003", "nativecmpkit-ui", "AdaptiveNavigationBar", "items and selected index",
        "all", "NavigationBar",
        ["Open the Navigation Bar screen", "Select a different tab"],
        ["The selected tab changes", "No selection is possible with an invalid index"]),
    row("UI-BAR-004", "nativecmpkit-ui", "AdaptiveToolbar", "collapsed and expanded",
        "all", "Toolbar",
        ["Open the Toolbar screen", "Switch expanded state", "Tap an item"],
        ["The Material toolbar expands", "iOS requires non-empty iosItems and shows a native toolbar"]),

    # Symbols and images
    row("UI-ICON-001", "nativecmpkit-cupertino-icons", "CupertinoIcon catalog", "search and category",
        "all", "CupertinoIconsCatalog",
        ["Open the Cupertino Icons screen", "Search for 'chevron'", "Select a category",
         "Inspect a representative grid"],
        ["The grid filters to matching names", "The count updates",
         "Representative glyphs render without tofu"]),
    row("UI-ICON-002", "nativecmpkit-ui", "SFSymbol and UIKitImage", "system name and vector",
        "ios", "TopBarDemo",
        ["Open the Top Bar screen on iOS", "Inspect the SF Symbol and vector bar items"],
        ["System-name and rasterized vector images render",
         "The icon font fallback is not presented as an SF Symbol",
         "The UIKitImage.Bitmap variant is not exercised by this screen"]),
    row("UI-ICON-003", "nativecmpkit-cupertino-icons", "CupertinoIcon", "size and content description",
        "all", "CupertinoIconsCatalog",
        ["Open the Cupertino Icons screen", "Inspect 16/24/48dp samples"],
        ["Glyphs scale without clipping", "Decorative icons expose no duplicate label"]),

    # IO
    row("IO-CTX-001", "nativecmpkit-core", "LocalPlatformContext", "host context smoke",
        "all", "FilePicker",
        ["Open the File Picker screen", "Read the context type readout"],
        ["Android reports Context", "Other targets report the opaque sentinel"]),
    row("IO-FILE-001", "nativecmpkit-io", "KmpFile", "read, stream, name and path",
        "all", "FilePicker",
        ["Open the File Picker screen", "Pick a small text file", "Read bytes and stream",
         "Inspect name and path"],
        ["Bytes are non-empty", "Stream matches bytes", "Path is platform-shaped, not always a filesystem path"]),
    row("IO-PICK-001", "nativecmpkit-file-picker", "rememberFilePickerLauncher", "single selection",
        "all", "FilePicker",
        ["Open the File Picker screen", "Tap single select", "Choose a seeded file"],
        ["Exactly one result is shown", "The file is readable"]),
    row("IO-PICK-002", "nativecmpkit-file-picker", "rememberFilePickerLauncher", "multiple with limit",
        "all", "FilePicker",
        ["Open the File Picker screen", "Enable multiple", "Select more than the limit"],
        ["Results are truncated to maxItems", "Cancelling yields an empty list"]),
    row("IO-PICK-003", "nativecmpkit-file-picker", "FilePickerFileType.Folder", "folder and cancel",
        "all", "FilePicker",
        ["Open the File Picker screen", "Pick a folder", "Cancel a file pick"],
        ["A folder result is shown where supported", "Web folder selection returns empty",
         "Cancel leaves the previous result unchanged"]),
    row("IO-SAVE-001", "nativecmpkit-file-picker", "rememberFileSaverLauncher", "bytes save and reopen",
        "all", "ProfilePicture",
        ["Open the File Saver screen", "Save generated bytes", "Reopen the saved file"],
        ["Android/iOS/desktop return a readable KmpFile", "Cancel returns null",
         "Web triggers a download and does not invoke onResult"]),
    row("IO-COIL-001", "nativecmpkit-file-picker-coil", "KmpFileFetcher and AsyncImage", "preview success",
        "all", "ImagePicker",
        ["Open the Image Picker screen", "Pick a seeded image"],
        ["The preview renders", "The fetcher streams rather than copying the whole file"]),
    row("IO-CAMERA-001", "nativecmpkit-camera-picker", "rememberCameraPickerLauncher", "capture or fallback",
        "mobile", "CameraPickerScreen",
        ["Open the Camera Picker screen", "Grant camera permission", "Tap capture"],
        ["A captured image returns on a camera-capable device",
         "The iOS simulator falls back to the photo library",
         "Desktop/web do nothing and never call back"]),

    # Permissions
    row("PERM-SINGLE-001", "nativecmpkit-permissions", "rememberPermissionState", "camera grant and deny",
        "mobile", "Permission",
        ["Reset app permissions", "Open Permissions", "Request Camera", "Grant or deny the OS prompt"],
        ["The row status reflects the OS result", "A deny updates the rationale state"]),
    row("PERM-BULK-001", "nativecmpkit-permissions", "rememberMultiplePermissionsState", "camera and microphone",
        "mobile", "Permission",
        ["Open Permissions", "Tap Request permissions", "Answer the prompts"],
        ["allPermissionsGranted follows the results", "revokedPermissions lists denied entries"]),
    row("PERM-STATE-001", "nativecmpkit-permissions", "PermissionState", "determined and settings return",
        "mobile", "Permission",
        ["Grant a permission", "Move the app to the background and return", "Open app settings"],
        ["Granted is retained", "The settings return refreshes status"]),
    row("PERM-NOTIF-001", "nativecmpkit-permissions", "Notification and RemoteNotification",
        "local and remote notification",
        "mobile", "Permission",
        ["Open Permissions", "Request Notification", "Inspect RemoteNotification"],
        ["Android below API 33 reports no represented runtime permission",
         "RemoteNotification has no Android mapping and reports Granted"]),
    row("PERM-LOC-001", "nativecmpkit-permissions", "BackgroundLocation and location leaves",
        "foreground and background location",
        "mobile", "Permission",
        ["Open Permissions", "Request FineLocation", "Request BackgroundLocation"],
        ["Foreground and background requests are separate", "iOS Always requires a prior WhenInUse grant"]),
    row("PERM-PIM-001", "nativecmpkit-permissions", "contacts and calendar leaves",
        "read and write",
        "mobile", "Permission",
        ["Open Permissions", "Request contacts", "Request calendar"],
        ["Read/write rows update independently", "The iOS calendar helper is events-only"]),
    row("PERM-BT-001", "nativecmpkit-permissions", "Bluetooth and Wi-Fi leaves", "scan/connect and nearby",
        "mobile", "Permission",
        ["Open Permissions", "Request Bluetooth", "Request Wi-Fi nearby devices"],
        ["Each leaf reports its own status", "The iOS Wi-Fi probe is a local-network probe, not a Wi-Fi permission"]),
    row("PERM-CORE-001", "nativecmpkit-permissions", "storage leaves", "legacy routes",
        "mobile", "Permission",
        ["Open Permissions", "Inspect storage rows"],
        ["Storage permission availability follows OS prerequisites"]),
    row("PERM-STUB-001", "nativecmpkit-permissions", "desktop and web permission stubs", "unavailable",
        "none", "Permission",
        ["Run the showcase on desktop or web", "Request any permission"],
        ["Status stays Denied(false)", "No callback fires", "The UI labels the platform as unavailable"]),

    # Share and WebView
    row("SHARE-001", "nativecmpkit-share", "ShareContent.Text", "native share sheet",
        "mobile", "Share",
        ["Open Share", "Tap Share Text", "Dismiss the share sheet"],
        ["The native share sheet opens", "iOS reports Dismissed on cancel",
         "Android reports Success when the chooser opens, not delivery"]),
    row("SHARE-002", "nativecmpkit-share", "ShareContent.Url", "native share sheet",
        "mobile", "Share",
        ["Open Share", "Tap Share URL", "Dismiss the sheet"],
        ["The URL is accepted by the share sheet", "The result readout updates"]),
    row("SHARE-003", "nativecmpkit-share", "ShareContent.File and Files", "single and mixed files",
        "mobile", "Share",
        ["Open Share", "Pick one file", "Share File", "Pick multiple files and share"],
        ["The file payload reaches the share sheet", "No real external recipient is used"]),
    row("WEB-001", "nativecmpkit-webview", "WebViewState", "deterministic HTML load",
        "all", "WebView",
        ["Open Web View", "Tap Load HTML", "Read title and loading state"],
        ["The known title appears", "Loading reaches Finished",
         "isLoading is initially true on every platform"]),
    row("WEB-002", "nativecmpkit-webview", "WebViewNavigator", "URL load, back and forward",
        "all", "WebView",
        ["Open Web View", "Load the owned second page", "Go back", "Go forward"],
        ["canGoBack/canGoForward follow the history",
         "Desktop/web HTML base-URL and header parameters are ignored"]),
    row("WEB-003", "nativecmpkit-webview", "WebViewState.errorsForCurrentRequest", "bad destination",
        "all", "WebView",
        ["Open Web View", "Load an invalid destination", "Read the error list"],
        ["Android/iOS append native errors", "Desktop/web add a synthetic error"]),
    row("WEB-004", "nativecmpkit-webview", "WebViewState.evaluateJavascript and settings", "JavaScript on",
        "all", "WebView",
        ["Open Web View", "Enable JavaScript", "Evaluate document.title"],
        ["The callback returns the known title", "JavaScript is off by default"]),
    row("WEB-005", "nativecmpkit-webview", "CookieManager", "set, get, remove",
        "all", "WebView",
        ["Open Web View", "Set a synthetic cookie", "Read it back", "Remove all cookies"],
        ["The cookie round-trips", "Desktop generic handlers refuse removeAllCookies",
         "Web only sees host-page cookies"]),

    # Navigation and geo
    row("NAV-001", "nativecmpkit-navigation", "AdaptiveNavHost", "push, back, restore",
        "all", "Home",
        ["Open a component screen", "Tap Back", "Open it again"],
        ["The route stack returns to Home", "Per-destination saveable state is dropped after pop"]),
    row("NAV-002", "nativecmpkit-navigation", "NavArgument", "typed destination values",
        "none", "Limitations",
        ["Inspect the navigation scope in Known Limitations"],
        ["The sample opens component routes by name"],
        limitations=["The library supports typed route values. This sample has no typed-argument example."]),
    row("GEO-001", "nativecmpkit-geo", "LatLng", "distance and bearing maths",
        "all", "Geo",
        ["Open the geo maths section", "Read the distance and angle for fixed coordinates"],
        ["0,0 to 0,1 is about 111.19 km", "Cardinal bearings round to 0/90/180/270"]),
    row("GEO-002", "nativecmpkit-geo", "LocationTracker", "foreground tracking",
        "none", "Limitations",
        ["Read the platform requirements in Known Limitations"],
        ["Android tracking needs a foreground owner and permission"],
        limitations=["Live tracking is outside the sample. iOS, desktop and web are unsupported."]),

    row("UI-LIQUID-001", "nativecmpkit-ui", "LiquidGlassButton", "filled, bordered, plain, disabled",
        "ios", "LiquidGlass",
        ["Open Liquid Glass on iOS 26", "Tap the filled button", "Inspect bordered/plain/disabled"],
        ["All four glass buttons render", "The click count increments", "Disabled does not fire"]),
    row("UI-LIQUID-002", "nativecmpkit-ui", "LiquidGlassSwitch", "on, off, disabled",
        "ios", "LiquidGlass",
        ["Open Liquid Glass on iOS 26", "Toggle the glass switch"],
        ["The readout follows the switch", "The disabled switch does not change"]),
    row("UI-LIQUID-003", "nativecmpkit-ui", "LiquidGlassSlider", "continuous and disabled",
        "ios", "LiquidGlass",
        ["Open Liquid Glass on iOS 26", "Drag the glass slider"],
        ["The percentage follows the thumb", "The disabled slider does not move"]),
    row("UI-LIQUID-004", "nativecmpkit-ui", "Liquid Glass fallback", "non-iOS runtime",
        "android", "LiquidGlass",
        ["Open Liquid Glass on Android", "Read the fallback card"],
        ["The screen states that Liquid Glass is iOS 26 only",
         "Adaptive controls are named as the fallback"]),
    row("PERM-SMS-001", "nativecmpkit-permissions", "ReadSms, ReceiveSms, SendSms", "legacy SMS routes",
        "none", "Limitations",
        ["Open Known Limitations"],
        ["SMS and call are outside the sample permission surface"]),
    row("UI-ICON-004", "nativecmpkit-cupertino-icons", "CupertinoIcon catalog", "category filters",
        "all", "CupertinoIconsCatalog",
        ["Open Cupertino Icons", "Select Arrows", "Select another category"],
        ["The count changes from the All value", "Representative glyphs remain rendered"]),
    row("UI-ALERT-005", "nativecmpkit-ui", "AdaptiveBasicAlertDialog", "text field and critical severity",
        "ios", "Dialog",
        ["Open Alert Dialog on iOS", "Show the text-field dialog", "Type a name"],
        ["The confirm action enables after typing", "Critical severity is applied"]),
    row("UI-ALERT-006", "nativecmpkit-ui", "AlertDialogIosStyle.ActionSheet", "iPad popover",
        "ios", "Dialog",
        ["Open Alert Dialog on iPad", "Show the ActionSheet", "Tap outside the popover"],
        ["The action sheet is a centred popover with Ok/Remove",
         "UIKit omits the cancel action in a popover, so an outside tap dismisses it"],
        window="tablet"),
    row("NAV-004", "nativecmpkit-ui", "HomeScreen", "large-screen index layout",
        "mobile", "Home",
        ["Open the Home index on a tablet window", "Scroll the component list"],
        ["Cards stay readable without clipping", "Search and category filters remain usable"],
        window="tablet"),
    row("UI-BAR-008", "nativecmpkit-ui", "AdaptiveScaffold", "tablet tab and bar layout",
        "mobile", "ScaffoldDemo",
        ["Open the Scaffold screen on a tablet window", "Switch tabs"],
        ["Bars span the window", "Tab content updates without clipping"],
        window="tablet"),
    row("UI-SHEET-003", "nativecmpkit-ui", "AdaptiveBottomSheet", "tablet presentation",
        "mobile", "BottomSheet",
        ["Open the sheet on a tablet window", "Close it"],
        ["The sheet uses the wide presentation", "Close dismisses it"],
        window="tablet"),
    row("UI-SHEET-002", "nativecmpkit-ui", "AdaptiveSheetState", "detents, veto and dismissal",
        "all", "BottomSheet",
        ["Open the sheet", "Try to dismiss after the content veto", "Close from the button"],
        ["The vetoed dismissal keeps the sheet", "The close button dismisses it"]),
    row("UI-DATE-006", "nativecmpkit-ui", "AdaptiveDatePicker", "Material picker and input display modes",
        "android", "DatePicker",
        ["Open the Date Picker", "Switch the Material display mode"],
        ["The Android Material picker changes between picker and input",
         "iOS has no equivalent: UIKit display mode is fixed at construction"]),
    row("UI-TIME-002", "nativecmpkit-ui", "AdaptiveTimePicker", "24-hour state",
        "all", "TimePicker",
        ["Open the Time Picker", "Inspect the 24-hour state"],
        ["The 24-hour readout renders", "iOS follows the device locale"]),
    row("UI-BAR-005", "nativecmpkit-ui", "UIKitNavigationBarConfiguration", "large titles and tint",
        "ios", "TopBarDemo",
        ["Open Top Bar on iOS", "Inspect the large-title configuration"],
        ["The native bar renders large titles", "The tint is applied"]),
    row("UI-BAR-006", "nativecmpkit-ui", "UIKitTabBarConfiguration", "selected and unselected tint",
        "ios", "NavigationBar",
        ["Open Navigation Bar on iOS", "Inspect the tab tint"],
        ["The native tab bar renders", "The selected item is tinted"]),
    row("UI-BAR-007", "nativecmpkit-ui", "UIKitUIBarButtonItem", "system item, fixed and flexible space",
        "ios", "Toolbar",
        ["Open Toolbar on iOS", "Inspect the spacing patterns"],
        ["System items render", "Flexible and fixed spaces position the items"]),
    row("WEB-006", "nativecmpkit-webview", "WebSettings", "JavaScript off and on",
        "all", "WebView",
        ["Open Web View", "Toggle JavaScript", "Evaluate a title"],
        ["JavaScript starts enabled in the sample", "Disabling it suppresses evaluation"]),
    row("IO-PICK-004", "nativecmpkit-file-picker", "FilePickerFileType.Custom/Extension", "filter modes",
        "all", "FilePicker",
        ["Open File Picker", "Choose a custom MIME filter", "Choose an extension filter"],
        ["The filter reaches the picker", "Unknown desktop MIME fails explicitly"]),
    row("IO-SAVE-002", "nativecmpkit-file-picker", "FileSaverEventLauncher", "bounded image export",
        "all", "ProfilePicture",
        ["Choose a fixture photo", "Export the prepared circle crop", "Cancel and retry",
         "Choose a corrupt or oversized fixture"],
        ["A valid photo produces a PNG up to 512 × 512 pixels",
         "Cancel and invalid image have visible outcomes",
         "Web reports a download request"]),
    row("NAV-003", "nativecmpkit-navigation", "rememberNavController", "saveable state restoration",
        "all", "Home",
        ["Open a screen", "Navigate back", "Reopen the screen"],
        ["The route stack is restored", "Popped destination state is dropped"]),
    row("GEO-003", "nativecmpkit-geo", "ExtendedLocation types", "altitude, speed, azimuth",
        "all", "Geo",
        ["Open Geo Maths", "Inspect the value types"],
        ["Types remain inspectable data", "No live tracker values are implied"]),

    row("SHARE-PREVIEW-001", "nativecmpkit-share", "rememberFilePreviewLauncher",
        "file selection and native preview", "all", "FilePreview",
        ["Read the preview capabilities", "Pick a test PDF or PNG", "Tap Preview file",
         "Close the viewer if dismissal is observed"],
        ["The screen reports availability, dismissal observation and user gesture requirements",
         "The result readout displays Opened, Dismissed, Cancelled, Unsupported or Error as returned"],
        limitations=["Requires a compatible file and a viewer or browser preview API. "
                     "Only the owned iOS preview observes dismissal."]),
    row("PERM-CONTACT-PICKER-001", "nativecmpkit-permissions-contacts", "rememberContactPickerLauncher",
        "single contact selection", "mobile", "ContactsOtp",
        ["Read the contact picker capabilities", "Tap Pick one contact", "Select a fixture contact",
         "Launch again and cancel"],
        ["Success displays the selected name and counts of phone and email fields",
         "Cancelling displays Cancelled"],
        limitations=["Desktop and web return Unsupported. The browser API availability flag is "
                     "reported separately from launcher support."]),
    row("PERM-OTP-RETRIEVE-001", "nativecmpkit-permissions-core", "rememberOtpRetrieverLauncher",
        "consent-based SMS retrieval", ("supported", "unsupported", "unsupported", "supported"), "ContactsOtp",
        ["Read the SMS retrieval and autofill capabilities", "Tap Start OTP retrieval",
         "Send a fixture SMS matching the platform format and approve the prompt if shown",
         "Start another session and cancel"],
        ["Success displays the extracted code", "Cancelling displays Cancelled",
         "An unavailable mechanism displays Unsupported with its reason"],
        limitations=["Android needs SMS User Consent support. Web needs WebOTP in a supported secure context. "
                     "iOS reports its keyboard autofill capability and returns Unsupported for SMS retrieval."]),
    row("PERM-OTP-PARSE-001", "nativecmpkit-permissions-core", "OtpCodeParser",
        "live sample SMS parsing", "all", "ContactsOtp",
        ["Read the default parsed code", "Replace the message with 'Your one-time code is 045678.'",
         "Replace the message with 'The total is 123456 USD.'"],
        ["The readout changes from 123456 to 045678 and then to No matching code"]),

    # Excluded modules
    row("EXCL-MAPS-001", "nativecmpkit-maps", "maps", "excluded build-only module",
        "none", "Home",
        ["Inspect the module"],
        ["Only a build file exists; no app screen is advertised"]),
    row("EXCL-MEDIA-001", "nativecmpkit-media", "media", "excluded module",
        "none", "Home",
        ["Inspect the module"],
        ["Not included in settings.gradle.kts; no app screen is advertised"]),
    row("EXCL-NOTIF-001", "nativecmpkit-notifications", "notification scheduler", "excluded module",
        "none", "Home",
        ["Inspect the module"],
        ["Not included in settings.gradle.kts; the notification PERMISSION remains in scope"]),
]


def render(document: dict, output: Path = ROOT / "showcase/COVERAGE.md") -> None:
    lines = [
        "# Showcase coverage",
        "",
        f"Base: `{document['base']['sha']}` on `{document['base']['branch']}`.",
        "",
        "The authoritative machine-readable manifest is [coverage.json](coverage.json).",
        "Regenerate both files with `python3 showcase/generate_coverage.py`.",
        "",
        "Statuses: **passed** = a functional flow asserted observable state; "
        "**captured** = a reviewed screenshot only; **failed** = flow ran and the "
        "assertion failed; **blocked** = the pinned harness cannot drive the surface; "
        "**not-run** = no hosted evidence yet; "
        "**not-applicable** = the API or sample section does not exist on that platform.",
        "",
    ]
    for platform in ("android", "ios", "desktop", "web"):
        counts = {}
        for item in document["rows"]:
            status = item["execution"][platform]["status"]
            counts[status] = counts.get(status, 0) + 1
        summary = ", ".join(f"{value} {key}" for key, value in sorted(counts.items()))
        lines.append(f"- {platform}: {summary}")
    lines.extend([
        "",
        "The driver writes functional evidence to "
        "`<output-root>/<platform>/functional-<device>.json`.",
        "",
        "| ID | Component | Variant | Android | iOS | Route | Android run | iOS run |",
        "| --- | --- | --- | --- | --- | --- | --- | --- |",
    ])
    for item in document["rows"]:
        a = item["execution"]["android"]
        i = item["execution"]["ios"]
        lines.append(
            "| {id} | {component} | {variant} | {a} | {i} | {route} | {ar} | {ir} |".format(
                id=item["id"], component=item["component"], variant=item["variant"],
                a=item["support"]["android"], i=item["support"]["ios"], route=item["route"],
                ar=a["status"] + (f" ({a['run']})" if a.get("run") else ""),
                ir=i["status"] + (f" ({i['run']})" if i.get("run") else ""),
            )
        )
    output.write_text("\n".join(lines) + "\n", encoding="utf-8")


def main() -> None:
    for item in ROWS:
        if all(value == "unsupported" for value in item["support"].values()):
            item["route"] = "Limitations"
            item["screenshot"] = {
                "android": "screenshots/android/limitations/known-limitations/api35-phone.png",
                "ios": "screenshots/ios/limitations/known-limitations/iphone-simulator.png",
            }
    # Execution, capture and defect evidence are recorded into the manifest by
    # record.py / record_functional.py. Regenerating must not erase them.
    out = ROOT / "showcase" / "coverage.json"
    if out.exists():
        previous = {
            row["id"]: row
            for row in json.loads(out.read_text(encoding="utf-8")).get("rows", [])
        }
        for item in ROWS:
            old = previous.get(item["id"])
            if not old:
                continue
            for key in ("execution", "screenshot", "defect", "functional", "evidence", "captureError"):
                if key in old:
                    item[key] = old[key]
    document = {
        "schemaVersion": 1,
        "generatedBy": "showcase/generate_coverage.py",
        "base": {"repository": "NativeCmpKit/NativeCmpKit", "sha": BASE_SHA, "branch": BRANCH},
        "app": {
            "androidApplicationId": ANDROID_APP,
            "iosBundleId": IOS_BUNDLE,
            "entryPoint": "sample/common/src/commonMain/kotlin/io.github.apdelrahman1911.nativecmpkit.sample/App.kt",
        },
        "platformRuntimes": {
            "android": "API 35 Google APIs emulator, phone or tablet profile",
            "ios": "Explicit iPhone or iPad simulator UDID",
            "desktop": "not part of the mobile capture matrix",
            "web": "not part of the mobile capture matrix",
        },
        "rows": ROWS,
    }
    out = ROOT / "showcase" / "coverage.json"
    out.parent.mkdir(parents=True, exist_ok=True)
    out.write_text(json.dumps(document, indent=2) + "\n", encoding="utf-8")

    render(document)
    print(f"wrote {len(ROWS)} rows")


if __name__ == "__main__":
    main()

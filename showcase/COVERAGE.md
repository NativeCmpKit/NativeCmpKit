# Showcase coverage

Base: `814f2d7961ef2f520f72f445776144270c0d680e` on `development/preview-hardening`.

The authoritative machine-readable manifest is [coverage.json](coverage.json).
Regenerate both files with `python3 showcase/generate_coverage.py`.

Statuses: **passed** = a functional flow asserted observable state; **captured** = a reviewed screenshot only; **failed** = flow ran and the assertion failed; **blocked** = the pinned harness cannot drive the surface; **not-run** = no hosted evidence yet; **not-applicable** = the API or sample section does not exist on that platform.

- android: 21 not-applicable, 72 not-run
- ios: 12 not-applicable, 81 not-run
- desktop: 40 not-applicable, 53 not-run
- web: 39 not-applicable, 54 not-run

The driver writes functional evidence to `<output-root>/<platform>/functional-<device>.json`.

| ID | Component | Variant | Android | iOS | Route | Android run | iOS run |
| --- | --- | --- | --- | --- | --- | --- | --- |
| UI-BUTTON-001 | AdaptiveButton | filled enabled and disabled | supported | supported | Button | not-run | not-run |
| UI-BUTTON-002 | AdaptiveButton | icon and label content | supported | supported | Button | not-run | not-run |
| UI-BUTTON-003 | AdaptiveIconButton | three enabled and one disabled | supported | supported | Button | not-run | not-run |
| UI-BUTTON-004 | CupertinoButton | filled, bordered, plain, disabled | supported | supported | Button | not-run | not-run |
| UI-CLICK-001 | Modifier.adaptiveClickable | single, long, double, disabled | supported | supported | AdaptiveClickable | not-run | not-run |
| UI-SWITCH-001 | AdaptiveSwitch | on, off and disabled | supported | supported | Switch | not-run | not-run |
| UI-SWITCH-002 | CupertinoSwitch | on, off, disabled, thumb content | supported | supported | Switch | not-run | not-run |
| UI-SLIDER-001 | AdaptiveSlider | continuous value readout | supported | supported | Slider | not-run | not-run |
| UI-SLIDER-002 | AdaptiveSlider | discrete steps | supported | supported | Slider | not-run | not-run |
| UI-SLIDER-003 | AdaptiveSlider | disabled and custom range | supported | supported | Slider | not-run | not-run |
| UI-PROGRESS-001 | AdaptiveCircularProgressIndicator | indeterminate sizes | supported | supported | ProgressBar | not-run | not-run |
| UI-PROGRESS-002 | CupertinoActivityIndicator | spinner | supported | supported | ProgressBar | not-run | not-run |
| UI-PROGRESS-003 | AdaptiveCircularProgressIndicator | determinate | unsupported | unsupported | Limitations | not-applicable | not-applicable |
| UI-FAB-001 | AdaptiveExpandableFAB | expanded/collapsed | unsupported | unsupported | Limitations | not-applicable | not-applicable |
| UI-DATE-001 | AdaptiveDatePicker | inline selection and readout | supported | supported | DatePicker | not-run | not-run |
| UI-DATE-002 | AdaptiveCompactDatePicker | open, confirm, cancel | supported | supported | DatePicker | not-run | not-run |
| UI-DATE-003 | AdaptiveDateRangePicker | start and end transition | supported | supported | DatePicker | not-run | not-run |
| UI-DATE-004 | DateBounds and SelectableDates | bounded weekdays only | supported | supported | DatePicker | not-run | not-run |
| UI-DATE-005 | UIKitDisplayMode | picker and wheels | unsupported | supported | DatePicker | not-applicable | not-run |
| UI-TIME-001 | AdaptiveTimePicker | 12-hour and 24-hour states | supported | supported | TimePicker | not-run | not-run |
| UI-ALERT-001 | AdaptiveAlertDialog | two-button confirm and cancel | supported | supported | Dialog | not-run | not-run |
| UI-ALERT-002 | AdaptiveAlertDialog | single button | supported | supported | Dialog | not-run | not-run |
| UI-ALERT-PROGRESS | AdaptiveAlertDialog | indeterminate progress content | supported | supported | Dialog | not-run | not-run |
| UI-ALERT-003 | AdaptiveBasicAlertDialog | text fields and critical severity | unsupported | supported | Dialog | not-applicable | not-run |
| UI-ALERT-004 | AlertDialogIosStyle.ActionSheet | iPhone sheet and iPad popover | unsupported | supported | Dialog | not-applicable | not-run |
| UI-SHEET-001 | AdaptiveBottomSheet | show, content, dismiss | supported | supported | BottomSheet | not-run | not-run |
| UI-MENU-001 | AdaptiveDropDown | simple destructive and disabled items | supported | supported | DropDown | not-run | not-run |
| UI-MENU-002 | AdaptiveDropDownSection | sections | supported | supported | DropDown | not-run | not-run |
| UI-BAR-001 | AdaptiveScaffold | top bar, bottom bar, content padding | supported | supported | ScaffoldDemo | not-run | not-run |
| UI-BAR-002 | AdaptiveTopBar | title, leading, trailing, menu | supported | supported | TopBarDemo | not-run | not-run |
| UI-BAR-003 | AdaptiveNavigationBar | items and selected index | supported | supported | NavigationBar | not-run | not-run |
| UI-BAR-004 | AdaptiveToolbar | collapsed and expanded | supported | supported | Toolbar | not-run | not-run |
| UI-ICON-001 | CupertinoIcon catalog | search and category | supported | supported | CupertinoIconsCatalog | not-run | not-run |
| UI-ICON-002 | SFSymbol and UIKitImage | system name and vector | unsupported | supported | TopBarDemo | not-applicable | not-run |
| UI-ICON-003 | CupertinoIcon | size and content description | supported | supported | CupertinoIconsCatalog | not-run | not-run |
| IO-CTX-001 | LocalPlatformContext | host context smoke | supported | supported | FilePicker | not-run | not-run |
| IO-FILE-001 | KmpFile | read, stream, name and path | supported | supported | FilePicker | not-run | not-run |
| IO-PICK-001 | rememberFilePickerLauncher | single selection | supported | supported | FilePicker | not-run | not-run |
| IO-PICK-002 | rememberFilePickerLauncher | multiple with limit | supported | supported | FilePicker | not-run | not-run |
| IO-PICK-003 | FilePickerFileType.Folder | folder and cancel | supported | supported | FilePicker | not-run | not-run |
| IO-SAVE-001 | rememberFileSaverLauncher | bytes save and reopen | supported | supported | ProfilePicture | not-run | not-run |
| IO-COIL-001 | KmpFileFetcher and AsyncImage | preview success | supported | supported | ImagePicker | not-run | not-run |
| IO-CAMERA-001 | rememberCameraPickerLauncher | capture or fallback | supported | supported | CameraPickerScreen | not-run | not-run |
| PERM-SINGLE-001 | rememberPermissionState | camera grant and deny | supported | supported | Permission | not-run | not-run |
| PERM-BULK-001 | rememberMultiplePermissionsState | camera and microphone | supported | supported | Permission | not-run | not-run |
| PERM-STATE-001 | PermissionState | determined and settings return | supported | supported | Permission | not-run | not-run |
| PERM-NOTIF-001 | Notification and RemoteNotification | local and remote notification | supported | supported | Permission | not-run | not-run |
| PERM-LOC-001 | BackgroundLocation and location leaves | foreground and background location | supported | supported | Permission | not-run | not-run |
| PERM-PIM-001 | contacts and calendar leaves | read and write | supported | supported | Permission | not-run | not-run |
| PERM-BT-001 | Bluetooth and Wi-Fi leaves | scan/connect and nearby | supported | supported | Permission | not-run | not-run |
| PERM-CORE-001 | storage leaves | legacy routes | supported | supported | Permission | not-run | not-run |
| PERM-STUB-001 | desktop and web permission stubs | unavailable | unsupported | unsupported | Limitations | not-applicable | not-applicable |
| SHARE-001 | ShareContent.Text | native share sheet | supported | supported | Share | not-run | not-run |
| SHARE-002 | ShareContent.Url | native share sheet | supported | supported | Share | not-run | not-run |
| SHARE-003 | ShareContent.File and Files | single and mixed files | supported | supported | Share | not-run | not-run |
| WEB-001 | WebViewState | deterministic HTML load | supported | supported | WebView | not-run | not-run |
| WEB-002 | WebViewNavigator | URL load, back and forward | supported | supported | WebView | not-run | not-run |
| WEB-003 | WebViewState.errorsForCurrentRequest | bad destination | supported | supported | WebView | not-run | not-run |
| WEB-004 | WebViewState.evaluateJavascript and settings | JavaScript on | supported | supported | WebView | not-run | not-run |
| WEB-005 | CookieManager | set, get, remove | supported | supported | WebView | not-run | not-run |
| NAV-001 | AdaptiveNavHost | push, back, restore | supported | supported | Home | not-run | not-run |
| NAV-002 | NavArgument | typed destination values | unsupported | unsupported | Limitations | not-applicable | not-applicable |
| GEO-001 | LatLng | distance and bearing maths | supported | supported | Geo | not-run | not-run |
| GEO-002 | LocationTracker | foreground tracking | unsupported | unsupported | Limitations | not-applicable | not-applicable |
| UI-LIQUID-001 | LiquidGlassButton | filled, bordered, plain, disabled | unsupported | supported | LiquidGlass | not-applicable | not-run |
| UI-LIQUID-002 | LiquidGlassSwitch | on, off, disabled | unsupported | supported | LiquidGlass | not-applicable | not-run |
| UI-LIQUID-003 | LiquidGlassSlider | continuous and disabled | unsupported | supported | LiquidGlass | not-applicable | not-run |
| UI-LIQUID-004 | Liquid Glass fallback | non-iOS runtime | supported | unsupported | LiquidGlass | not-run | not-applicable |
| PERM-SMS-001 | ReadSms, ReceiveSms, SendSms | legacy SMS routes | unsupported | unsupported | Limitations | not-applicable | not-applicable |
| UI-ICON-004 | CupertinoIcon catalog | category filters | supported | supported | CupertinoIconsCatalog | not-run | not-run |
| UI-ALERT-005 | AdaptiveBasicAlertDialog | text field and critical severity | unsupported | supported | Dialog | not-applicable | not-run |
| UI-ALERT-006 | AlertDialogIosStyle.ActionSheet | iPad popover | unsupported | supported | Dialog | not-applicable | not-run |
| NAV-004 | HomeScreen | large-screen index layout | supported | supported | Home | not-run | not-run |
| UI-BAR-008 | AdaptiveScaffold | tablet tab and bar layout | supported | supported | ScaffoldDemo | not-run | not-run |
| UI-SHEET-003 | AdaptiveBottomSheet | tablet presentation | supported | supported | BottomSheet | not-run | not-run |
| UI-SHEET-002 | AdaptiveSheetState | detents, veto and dismissal | supported | supported | BottomSheet | not-run | not-run |
| UI-DATE-006 | AdaptiveDatePicker | Material picker and input display modes | supported | unsupported | DatePicker | not-run | not-applicable |
| UI-TIME-002 | AdaptiveTimePicker | 24-hour state | supported | supported | TimePicker | not-run | not-run |
| UI-BAR-005 | UIKitNavigationBarConfiguration | large titles and tint | unsupported | supported | TopBarDemo | not-applicable | not-run |
| UI-BAR-006 | UIKitTabBarConfiguration | selected and unselected tint | unsupported | supported | NavigationBar | not-applicable | not-run |
| UI-BAR-007 | UIKitUIBarButtonItem | system item, fixed and flexible space | unsupported | supported | Toolbar | not-applicable | not-run |
| WEB-006 | WebSettings | JavaScript off and on | supported | supported | WebView | not-run | not-run |
| IO-PICK-004 | FilePickerFileType.Custom/Extension | filter modes | supported | supported | FilePicker | not-run | not-run |
| IO-SAVE-002 | FileSaverEventLauncher | bounded image export | supported | supported | ProfilePicture | not-run | not-run |
| NAV-003 | rememberNavController | saveable state restoration | supported | supported | Home | not-run | not-run |
| GEO-003 | ExtendedLocation types | altitude, speed, azimuth | supported | supported | Geo | not-run | not-run |
| SHARE-PREVIEW-001 | rememberFilePreviewLauncher | file selection and native preview | supported | supported | FilePreview | not-run | not-run |
| PERM-CONTACT-PICKER-001 | rememberContactPickerLauncher | single contact selection | supported | supported | ContactsOtp | not-run | not-run |
| PERM-OTP-RETRIEVE-001 | rememberOtpRetrieverLauncher | consent-based SMS retrieval | supported | unsupported | ContactsOtp | not-run | not-applicable |
| PERM-OTP-PARSE-001 | OtpCodeParser | live sample SMS parsing | supported | supported | ContactsOtp | not-run | not-run |
| EXCL-MAPS-001 | maps | excluded build-only module | unsupported | unsupported | Limitations | not-applicable | not-applicable |
| EXCL-MEDIA-001 | media | excluded module | unsupported | unsupported | Limitations | not-applicable | not-applicable |
| EXCL-NOTIF-001 | notification scheduler | excluded module | unsupported | unsupported | Limitations | not-applicable | not-applicable |

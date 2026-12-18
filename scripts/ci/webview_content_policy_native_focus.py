# SPDX-License-Identifier: Apache-2.0
"""Five exact WebView source/selector/XML profiles, never compiler/native acceptance.

The author's four classes/fourteen bodies and all older native inputs stay authored.
Android adds one zero-test lossless JUnit Filter for NEW4 plus only affected saver1.
"""
from __future__ import annotations

import hashlib
import re

from ios_popover_anchor_plan import _ordinary_bytes
from webview_content_policy_source_pins import CONTRACT_INPUT_SHA256

SOURCE = "scripts/ci/webview_content_policy_native_focus.py"
SPEC_RELATIVE = "scripts/ci/fixtures/webview-content-policy-routing-source-inverse.json"
MODULE = "nativra-webview"
DESKTOP_FOCUS = "webview-content-policy-linux"
ANDROID_FOCUS = "webview-content-policy-android"
ANDROID_RESTORE_FOCUS = "webview-content-policy-android-restore"
ANDROID_FOCUSES = (ANDROID_FOCUS, ANDROID_RESTORE_FOCUS)
JS_FOCUS = "webview-content-policy-js"
WASM_FOCUS = "webview-content-policy-wasm"
IOS_FOCUS = "ios-webview-content-policy"
IOS_RESTORE_FOCUS = "ios-webview-content-policy-restore"
IOS_FOCUSES = (IOS_FOCUS, IOS_RESTORE_FOCUS)
FOCUSES = (DESKTOP_FOCUS, ANDROID_FOCUS, JS_FOCUS, WASM_FOCUS, *IOS_FOCUSES, ANDROID_RESTORE_FOCUS)
CONTRACT_FIELD = "webview_content_policy_source_contract"
ANDROID_FILTER_CLASS = "io.github.nativra.ui.web.AndroidContentPolicyVerificationFilter"
ANDROID_RESTORE_FILTER_CLASS = "io.github.nativra.ui.web.AndroidContentPolicyRestoreVerificationFilter"
ANDROID_FILTER_SOURCE = "nativra-webview/src/androidDeviceTest/kotlin/io/github/nativra/ui/web/AndroidContentPolicyVerificationFilter.kt"
ANDROID_AFFECTED_CLASS = "io.github.nativra.ui.web.AndroidWebViewLifetimeDeviceTest"
ANDROID_AFFECTED_METHOD = "retainedStateReleasesRepeatedRealActivitiesAndViewsAndRestoresSerializedNativeState"
ANDROID_AFFECTED_SOURCE = "nativra-webview/src/androidDeviceTest/kotlin/io/github/nativra/ui/web/AndroidWebViewLifetimeDeviceTest.kt"
ANDROID_NETWORK_SOURCES = (
    "nativra-webview/src/androidDeviceTest/AndroidManifest.xml",
    "nativra-webview/src/androidDeviceTest/res/xml/nativra_webview_test_network_security.xml",
)
ANDROID_SAVER_SOURCE = "nativra-webview/src/androidMain/kotlin/io/github/nativra/ui/web/WebView.android.kt"
IOS_HOST_CONTROL = "nativra-webview/src/iosTest/kotlin/io/github/nativra/ui/web/internal/NativeWebViewApplicationHostTest.kt"
IOS_FIXTURE = "scripts/ci/webview_content_policy_fixture.py"
IOS_HELPER = "nativra-webview/src/iosTest/kotlin/io/github/nativra/ui/web/IosContentPolicyFixture.kt"
_METHOD = re.compile(r"@Test\s+fun\s+([A-Za-z_][A-Za-z0-9_]*)\s*\(\s*\)")
_DISABLED = re.compile(r"@(Ignore|Disabled|IgnoredTest)\b")

SPECS = {'webview-content-policy-linux': {'profile': 'webview-content-policy-linux',
                                  'focus': 'webview-content-policy-linux',
                                  'slot': 'desktop-linux-x64',
                                  'suite': 'desktop',
                                  'task': ':nativra-webview:desktopTest',
                                  'classname': 'io.github.nativra.ui.web.DesktopWebViewContentPolicyAcceptanceTest',
                                  'source': 'nativra-webview/src/desktopTest/kotlin/io/github/nativra/ui/web/DesktopWebViewContentPolicyAcceptanceTest.kt',
                                  'methods': ('savedRemainingStatesRemountWithoutBlankTitleOrFalseHistory',
                                              'documentedGetReplayAndNonSaveablePostOneTimeOptOutAreObserved',
                                              'unsupportedHeadersAndBaseUrlRefuseBeforeNetworkForBothEntryPoints'),
                                  'helpers': ('nativra-webview/src/desktopTest/kotlin/io/github/nativra/ui/web/DesktopContentPolicyWindow.kt',
                                              'nativra-webview/src/desktopTest/kotlin/io/github/nativra/ui/web/OwnedWebViewContentPolicyHttpFixture.kt'),
                                  'report_directory': 'nativra-webview/build/test-results/desktopTest'},
 'webview-content-policy-android': {'profile': 'webview-content-policy-android',
                                    'focus': 'webview-content-policy-android',
                                    'slot': 'android-device-api35',
                                    'suite': 'android-device',
                                    'task': ':nativra-webview:connectedAndroidDeviceTest',
                                    'classname': 'io.github.nativra.ui.web.AndroidWebViewContentPolicyAcceptanceTest',
                                    'source': 'nativra-webview/src/androidDeviceTest/kotlin/io/github/nativra/ui/web/AndroidWebViewContentPolicyAcceptanceTest.kt',
                                    'methods': ('savedRemainingStatesRemountWithoutBlankTitleOrFalseHistory',
                                                'documentedGetReplayAndNonSaveablePostOneTimeOptOutAreObserved',
                                                'initialHeadersRedirectsAndSubresourcesMatchStateAndNavigatorPolicy',
                                                'relativeResourcesPreserveSupportedUnicodeEncoding'),
                                    'helpers': ('nativra-webview/src/androidDeviceTest/kotlin/io/github/nativra/ui/web/OwnedWebViewContentPolicyHttpFixture.kt',
                                                'nativra-webview/src/androidDeviceTest/kotlin/io/github/nativra/ui/web/AndroidWebViewLifetimeDeviceTest.kt'),
                                    'report_directory': 'nativra-webview/build/outputs/androidTest-results/connected/androidMain'},
 'webview-content-policy-js': {'profile': 'webview-content-policy-js',
                               'focus': 'webview-content-policy-js',
                               'slot': 'browser-js',
                               'suite': 'js',
                               'task': ':nativra-webview:jsBrowserTest',
                               'classname': 'io.github.nativra.ui.web.BrowserWebViewContentPolicyAcceptanceTest',
                               'source': 'nativra-webview/src/webTest/kotlin/io/github/nativra/ui/web/BrowserWebViewContentPolicyAcceptanceTest.kt',
                               'methods': ('savedRemainingStatesRemountWithoutBlankTitleOrFalseHistory',
                                           'documentedGetReplayAndNonSaveablePostOneTimeOptOutAreObserved',
                                           'unsupportedHeadersAndBaseUrlRefuseBeforeNetworkForBothEntryPoints'),
                               'helpers': ('nativra-webview/src/webTest/kotlin/io/github/nativra/ui/web/BrowserContentPolicyFixture.kt',
                                           'nativra-webview/karma.config.d/nativra-content-policy-fixture.js'),
                               'report_directory': 'nativra-webview/build/test-results/jsBrowserTest'},
 'webview-content-policy-wasm': {'profile': 'webview-content-policy-wasm',
                                 'focus': 'webview-content-policy-wasm',
                                 'slot': 'browser-wasm',
                                 'suite': 'wasm',
                                 'task': ':nativra-webview:wasmJsBrowserTest',
                                 'classname': 'io.github.nativra.ui.web.BrowserWebViewContentPolicyAcceptanceTest',
                                 'source': 'nativra-webview/src/webTest/kotlin/io/github/nativra/ui/web/BrowserWebViewContentPolicyAcceptanceTest.kt',
                                 'methods': ('savedRemainingStatesRemountWithoutBlankTitleOrFalseHistory',
                                             'documentedGetReplayAndNonSaveablePostOneTimeOptOutAreObserved',
                                             'unsupportedHeadersAndBaseUrlRefuseBeforeNetworkForBothEntryPoints'),
                                 'helpers': ('nativra-webview/src/webTest/kotlin/io/github/nativra/ui/web/BrowserContentPolicyFixture.kt',
                                             'nativra-webview/karma.config.d/nativra-content-policy-fixture.js'),
                                 'report_directory': 'nativra-webview/build/test-results/wasmJsBrowserTest'},
 'ios-webview-content-policy': {'profile': 'ios-webview-content-policy',
                                'focus': 'ios-webview-content-policy',
                                'slot': 'ios-iphone',
                                'suite': 'ios',
                                'task': ':nativra-webview:iosSimulatorArm64ApplicationTest',
                                'classname': 'io.github.nativra.ui.web.IosWebViewContentPolicyAcceptanceTest',
                                'source': 'nativra-webview/src/iosTest/kotlin/io/github/nativra/ui/web/IosWebViewContentPolicyAcceptanceTest.kt',
                                'methods': ('savedRemainingStatesRemountWithoutBlankTitleOrFalseHistory',
                                            'documentedGetReplayAndNonSaveablePostOneTimeOptOutAreObserved',
                                            'initialHeadersRedirectsAndSubresourcesMatchStateAndNavigatorPolicy',
                                            'relativeResourcesPreserveSupportedUnicodeEncoding'),
                                'helpers': ('nativra-webview/src/iosTest/kotlin/io/github/nativra/ui/web/IosContentPolicyFixture.kt',
                                            'scripts/ci/webview_content_policy_fixture.py',
                                            'nativra-webview/src/iosTest/kotlin/io/github/nativra/ui/web/internal/NativeWebViewApplicationHost.kt',
                                            'nativra-webview/src/iosTest/kotlin/io/github/nativra/ui/web/internal/NativeObjectIdentity.kt'),
                                'report_directory': 'nativra-webview/build/test-results/iosSimulatorArm64ApplicationTest'}}

SOURCE_SHA256 = {'nativra-webview/karma.config.d/nativra-content-policy-fixture.js': 'fdb7a5a7e53cb89f19907db2ea18996d34e962d7a32d448860ff617ff15f2f25',
 'nativra-webview/src/androidDeviceTest/AndroidManifest.xml': '01d599729273f5ef51bd783f1e89b98817167366de2f21bbeffbbe032b6e5ebf',
 'nativra-webview/src/androidDeviceTest/kotlin/io/github/nativra/ui/web/AndroidContentPolicyVerificationFilter.kt': 'f325268cc09e4b948640d47c82ddb12d55873c9b0ca53e5cdfa8f1f6a3112243',
 'nativra-webview/src/androidDeviceTest/kotlin/io/github/nativra/ui/web/AndroidWebViewContentPolicyAcceptanceTest.kt': '4802ddee4a0426a5dde135e83058712d980884f8a92cf4e27b101704bf458b6c',
 'nativra-webview/src/androidDeviceTest/kotlin/io/github/nativra/ui/web/AndroidWebViewLifetimeDeviceTest.kt': '74a2a38ed517353fb7b5488b86289c35ce89b58213d7dda9771d5f8f00b66ac4',
 'nativra-webview/src/androidDeviceTest/kotlin/io/github/nativra/ui/web/OwnedWebViewContentPolicyHttpFixture.kt': '81bdcf7af5c58aa5f982f9eeeaffe040a42527a319a99117e68897079047e90d',
 'nativra-webview/src/androidDeviceTest/res/xml/nativra_webview_test_network_security.xml': 'd41572dbbaf67ec740c28ed69a8c5fce4223329c4c96d726f1df9a08f95de71d',
 'nativra-webview/src/androidMain/kotlin/io/github/nativra/ui/web/WebView.android.kt': '40afe4abfa43b9acc8be45ca0610a35f9bc9fd87f986b62c5aa0ce6964269dba',
 'nativra-webview/src/desktopTest/kotlin/io/github/nativra/ui/web/DesktopContentPolicyWindow.kt': 'd6bd075a7349ff3898fb32ffc81e0c008cfb8141bb3f491e85ee7fc10b4ce59c',
 'nativra-webview/src/desktopTest/kotlin/io/github/nativra/ui/web/DesktopWebViewContentPolicyAcceptanceTest.kt': 'ca957966d6e28eaf99443a0b10860773d4a7aa47a6576092095443facde9d98d',
 'nativra-webview/src/desktopTest/kotlin/io/github/nativra/ui/web/OwnedWebViewContentPolicyHttpFixture.kt': '81bdcf7af5c58aa5f982f9eeeaffe040a42527a319a99117e68897079047e90d',
 'nativra-webview/src/iosTest/kotlin/io/github/nativra/ui/web/IosContentPolicyFixture.kt': '2080f046cf165255db98ce74822e488a5ac3b658f7e9856b64c178a2bb4bd853',
 'nativra-webview/src/iosTest/kotlin/io/github/nativra/ui/web/IosWebViewContentPolicyAcceptanceTest.kt': 'bb26f1b64d8b252cfcd2d52e6799d83538bb30c9efaa5fd6f9d7aac8ce341da7',
 'nativra-webview/src/iosTest/kotlin/io/github/nativra/ui/web/internal/NativeObjectIdentity.kt': '7a4462002412c69fc9e1623187b111703aa424f2dc3232ef0c6f3794a6ba88fd',
 'nativra-webview/src/iosTest/kotlin/io/github/nativra/ui/web/internal/NativeWebViewApplicationHost.kt': 'a4403c5e2c07791c48d9ac73427c70b62fd9e5e2bf644899c5b79df40f824b65',
 'nativra-webview/src/iosTest/kotlin/io/github/nativra/ui/web/internal/NativeWebViewApplicationHostTest.kt': 'c02bd51cf3aa3e567de9dc91e9a89fbbe0706dfe87b15187624aa84e645f5d34',
 'nativra-webview/src/webTest/kotlin/io/github/nativra/ui/web/BrowserContentPolicyFixture.kt': 'f0aa9e2822d38a5a8e6a14d11c0d02abb99bf9a8d179242e5354f97f749fa40f',
 'nativra-webview/src/webTest/kotlin/io/github/nativra/ui/web/BrowserWebViewContentPolicyAcceptanceTest.kt': '1dd36b96655f9d6891ea5e5de88504f66f43dfc4599c25597c042608d9d61eb4',
 'scripts/ci/webview_content_policy_fixture.py': 'e9388cf32a52204d5a7e5d82ebca952e4f05c2ee81d0f04dd1f1f27147138ba3'}


def spec(focus: str) -> dict:
    if type(focus) is not str or focus not in FOCUSES:
        raise ValueError("An exact content-policy focus is required")
    if focus == IOS_RESTORE_FOCUS:
        owner = SPECS[IOS_FOCUS]
        return {**owner, "focus": focus, "methods": owner["methods"][:1]}
    if focus == ANDROID_RESTORE_FOCUS:
        owner = SPECS[ANDROID_FOCUS]
        return {**owner, "focus": focus, "methods": owner["methods"][:2]}
    return SPECS[focus]


def allowed(suite: str, modules: tuple[str, ...] | None, focus: str) -> bool:
    return (type(focus) is str and focus in FOCUSES and suite == spec(focus)["suite"] and modules == (MODULE,))


def groups(focus: str) -> tuple[dict, ...]:
    row = spec(focus)
    group = {"classname": row["classname"], "source": row["source"], "methods": row["methods"]}
    if focus == IOS_RESTORE_FOCUS:
        group["declared_methods"] = SPECS[IOS_FOCUS]["methods"]
    selected = (group,)
    if focus == ANDROID_FOCUS:
        selected += ({"classname": ANDROID_AFFECTED_CLASS, "source": ANDROID_AFFECTED_SOURCE,
                      "methods": (ANDROID_AFFECTED_METHOD,)},)
    return selected


def identities(focus: str) -> list[dict]:
    row = spec(focus)
    prefix = "iosSimulatorArm64ApplicationTest." if focus in IOS_FOCUSES else ""
    suffix = "[iosSimulatorArm64]" if focus in IOS_FOCUSES else "[desktop]" if focus == DESKTOP_FOCUS else ""
    return [{"classname": prefix + group["classname"], "name": method + suffix}
            for group in groups(focus) for method in group["methods"]]


def selector(focus: str) -> str:
    row = spec(focus)
    if focus == ANDROID_FOCUS:
        return ANDROID_FILTER_CLASS
    if focus == ANDROID_RESTORE_FOCUS:
        return ANDROID_RESTORE_FILTER_CLASS
    if focus in IOS_FOCUSES:
        return ",".join(row["classname"] + "." + method for method in row["methods"])
    return row["classname"]


def sources(focus: str) -> tuple[str, ...]:
    row = spec(focus)
    selected = {row["source"], *row["helpers"]}
    if focus in ANDROID_FOCUSES:
        selected.update((*ANDROID_NETWORK_SOURCES, ANDROID_SAVER_SOURCE, ANDROID_FILTER_SOURCE))
    if focus in IOS_FOCUSES:
        selected.add(IOS_HOST_CONTROL)
    return tuple(sorted(selected))


def validate_sources(root, focus: str) -> bool:
    row = spec(focus)
    payload = {name: _ordinary_bytes(root, name)[0] for name in sources(focus)}
    for name, raw in payload.items():
        if hashlib.sha256(raw).hexdigest() != SOURCE_SHA256[name]:
            raise ValueError("Exact content-policy native/helper/source image changed: " + name)
    source = payload[row["source"]].decode("utf-8")
    package, classname = row["classname"].rsplit(".", 1)
    owner = {IOS_RESTORE_FOCUS: IOS_FOCUS, ANDROID_RESTORE_FOCUS: ANDROID_FOCUS}.get(focus, focus)
    declarations = SPECS[owner]["methods"]
    if (_METHOD.findall(source) != list(declarations) or _DISABLED.search(source) or
            not re.search(r"(?m)^package\s+" + re.escape(package) + r"\s*$", source) or
            not re.search(r"\bclass\s+" + re.escape(classname) + r"\s*\{", source)):
        raise ValueError("Exact enabled content-policy native declarations are required")
    if focus in ANDROID_FOCUSES:
        helper = payload[ANDROID_FILTER_SOURCE].decode("utf-8")
        filter_class = selector(focus).rsplit(".", 1)[1]
        if (_METHOD.search(helper) or _DISABLED.search(helper) or f"class {filter_class} : Filter()" not in helper):
            raise ValueError("The exact public no-arg zero-test JUnit Filter is required")
    return True


def _contract(focus: str) -> dict:
    row = spec(focus)
    pins = {name: SOURCE_SHA256[name] for name in sources(focus)} | CONTRACT_INPUT_SHA256
    return {"schema_version": 1, "focus": focus, "module": MODULE, "suite": row["suite"],
            "task": row["task"], "selected_testcases": identities(focus), "source_hashes": pins,
            "new_methods": len(row["methods"]), "affected_existing_methods": int(focus == ANDROID_FOCUS),
            "compiler_executions_attested": 0, "native_executions_attested": 0}


def source_contract(root, focus: str) -> dict:
    validate_sources(root, focus)
    wanted = _contract(focus)
    for name, digest in wanted["source_hashes"].items():
        if hashlib.sha256(_ordinary_bytes(root, name)[0]).hexdigest() != digest:
            raise ValueError("Current content-policy owner/native manifest identity changed: " + name)
    return wanted


def configure_item(root, item: dict, focus: str) -> None:
    row = spec(focus)
    contract = source_contract(root, focus)
    item.update(test_filter=selector(focus), required_testcases=identities(focus), required_original_xml=1)
    item[CONTRACT_FIELD] = contract
    # Normal Kotlin source-set inheritance is retained, not narrowed or rewritten.
    item["test_source_files"] = sorted(set(item["test_source_files"]) | set(contract["source_hashes"]))
    if focus in ANDROID_FOCUSES:
        item.update(test_filter_argument="filter", verification_api_level=35,
                    native_fixture_paths=[*ANDROID_NETWORK_SOURCES, row["helpers"][0],
                                          ANDROID_AFFECTED_SOURCE, ANDROID_FILTER_SOURCE])
    elif focus in (JS_FOCUS, WASM_FOCUS):
        item["browser_http_fixture"] = row["helpers"][1]


def validate_plan(test_plan: dict) -> bool:
    focus = test_plan.get("explicit_test_focus")
    row = spec(focus)
    expected = test_plan.get("expected")
    if (type(expected) is not list or len(expected) != 1 or test_plan.get("suite") != row["suite"] or
            test_plan.get("explicit_module_subset") != [MODULE] or test_plan.get("complete_suite_requested") is not False):
        raise ValueError("Content policy requires one exact finite suite and nativra-webview module")
    item = expected[0]; contract = item.get(CONTRACT_FIELD)
    wanted = _contract(focus)
    if (item.get("module") != MODULE or item.get("project") != ":nativra-webview" or
            item.get("task") != row["task"] or item.get("report_directory") != row["report_directory"] or
            item.get("test_filter") != selector(focus) or item.get("required_testcases") != identities(focus) or
            type(item.get("required_original_xml")) is not int or item["required_original_xml"] != 1 or
            contract != wanted or type(contract.get("schema_version")) is not int or
            any(type(contract.get(key)) is not int for key in
                ("new_methods", "affected_existing_methods", "compiler_executions_attested", "native_executions_attested")) or
            not set(wanted["source_hashes"]) <= set(item.get("test_source_files", []))):
        raise ValueError("Content policy requires exact task, class, methods, sources and original XML identity")
    if focus in ANDROID_FOCUSES:
        if (item.get("test_filter_argument") != "filter" or item.get("test_exclusion_annotation") is not None or
                type(item.get("verification_api_level")) is not int or item["verification_api_level"] != 35 or
                item.get("agp_declared_xml_directory") != "nativra-webview/build/intermediates/android_test_results/androidMain/connectedAndroidDeviceTest" or
                item.get("utp_results_directory") != row["report_directory"] or
                item.get("native_fixture_paths") != [*ANDROID_NETWORK_SOURCES, row["helpers"][0],
                                                    ANDROID_AFFECTED_SOURCE, ANDROID_FILTER_SOURCE]):
            raise ValueError("Android content policy requires exact lossless filter and API35 native5 report")
    elif focus in IOS_FOCUSES:
        if (item.get("native_test_host") != "genuine-uikit-application" or
                item.get("test_filter_argument") is not None or item.get("test_exclusion_annotation") is not None):
            raise ValueError("iOS content policy requires the actual owned UIKit application")
    elif (item.get("native_test_host") is not None or item.get("test_filter_argument") is not None or
          item.get("test_exclusion_annotation") is not None):
        raise ValueError("Content-policy host cannot be replaced by a foreign native application")
    if focus in (JS_FOCUS, WASM_FOCUS) and item.get("browser_http_fixture") != row["helpers"][1]:
        raise ValueError("Browser content policy requires its own unchanged Karma fixture")
    return True


def validate_host(focus: str, system: str, machine: str) -> None:
    spec(focus)
    if focus == DESKTOP_FOCUS and (system != "Linux" or machine.lower() not in ("x86_64", "amd64", "x64")):
        raise ValueError("Desktop content policy is registered only for Linux x64")


def case_inventory(focus: str, cases: list[dict]) -> bool:
    row = spec(focus)
    if type(cases) is not list or len(cases) != len(identities(focus)) or any(type(case) is not dict for case in cases):
        return False
    if focus in (JS_FOCUS, WASM_FOCUS):
        task = row["task"].rsplit(":", 1)[1]
        target = "js" if focus == JS_FOCUS else "wasmJs"
        methods = []
        for case in cases:
            name = case.get("name")
            if type(name) is not str or case.get("classname") != task + "." + row["classname"]:
                return False
            method, separator, suffix = name.partition("[")
            if not separator or not re.fullmatch(re.escape(target) + r", browser, [^\[\]\r\n]+\]", suffix):
                return False
            methods.append(method)
        return len(set(methods)) == len(row["methods"]) and set(methods) == set(row["methods"])
    if any(type(case.get("classname")) is not str or type(case.get("name")) is not str for case in cases):
        return False
    return {(case.get("classname"), case.get("name")) for case in cases} == {
        (case["classname"], case["name"]) for case in identities(focus)}


def scope(focus: str) -> str:
    row = spec(focus)
    return (f"Only NEW{len(row['methods'])}" + (" plus exactly the affected existing Android saver native-history/Reload method" if focus == ANDROID_FOCUS else "") +
            "; actual target-native DOM/document/wire/history observations and one fresh exact original task XML remain mandatory. "
            "iOS separately requires nonce/process/install/source-bound localhost fixture, real Worker/protocol/runtime/binary agreement and independent cleanup. "
            "All other accepted native bodies remain authored and unselected. No unchanged replay, full ios/all admission, issue closure, API-ABI, consumer, dependency, security or release/publication certification.")

# SPDX-License-Identifier: Apache-2.0
from pathlib import Path
import re
import tomllib
import unittest

import check_public_api_contract as gate

HEADER = '''
__attribute__((swift_name("Main_iosKt")))
@interface NativeCmpKitMain_iosKt : NativeCmpKitBase
+ (UIViewController * _Nonnull)MainViewController __attribute__((swift_name("MainViewController()")));
@end
'''


class PublicApiContractTest(unittest.TestCase):
    def test_current_builds_keep_the_compatibility_fixture_at_the_declared_floor(self):
        versions = tomllib.loads((gate.ROOT / "gradle/libs.versions.toml").read_text())["versions"]
        fixture = Path(__file__).with_name("build.gradle.kts").read_text()
        gate.require_compatibility_baseline(versions, fixture)
        for key, lower in (("kotlin", "2.4.19"), ("compose", "1.11.9"), ("android-minSdk", "24")):
            with self.subTest(key=key), self.assertRaisesRegex(ValueError, key):
                gate.require_compatibility_baseline({**versions, key: lower}, fixture)
        with self.assertRaisesRegex(ValueError, "independent consumer"):
            gate.require_compatibility_baseline(versions, fixture.replace("minSdk = 23", "minSdk = 24"))

    def test_required_jvm_anchor_and_public_namespace(self):
        anchor = "io.github.apdelrahman1911.nativecmpkit.io.KmpFile"
        getter = {"declaration": "public final java.io.File getFile();", "descriptor": "()Ljava/io/File;"}
        classes = {anchor: {"members": [getter]}}
        gate.require_public_classes("io", classes)
        with self.assertRaisesRegex(ValueError, "missing public class"):
            gate.require_public_classes("io", {"old.io.KmpFile": {}})
        with self.assertRaisesRegex(ValueError, "outside"):
            gate.require_public_classes("io", {**classes, "old.io.KmpFile": {}})
        getter["descriptor"] = "()Ljava/lang/String;"
        with self.assertRaisesRegex(ValueError, "missing public JVM signature"):
            gate.require_public_classes("io", classes)
        getter.update(declaration="public static java.io.File getFile();", descriptor="()Ljava/io/File;")
        with self.assertRaisesRegex(ValueError, "missing public JVM signature"):
            gate.require_public_classes("io", classes)

    def test_source_exports_match_the_independent_jni_contract(self):
        for name in ("file-picker", "share"):
            with self.subTest(name=name):
                source = gate.ROOT / f"nativecmpkit-{name}/native/src"
                symbols = {
                    symbol for file in source.rglob("*.rs")
                    for symbol in re.findall(
                        r'#\[no_mangle\]\s*pub extern "system" fn (Java_\w+)\(',
                        file.read_text(encoding="utf-8"),
                    )
                }
                gate.require_jni_exports(name, symbols)

    def test_jni_gate_does_not_accept_undefined_or_wrong_bridge_symbols(self):
        prefix = "Java_io_github_apdelrahman1911_nativecmpkit_share_platform_NativeShareBridge_"
        methods = "init abiVersion isNativeShareSupported beginShareSheet takeShareResult cancelShare activeRequestCount liveUiOperationCount showShareSheet"
        lines = [f"00000000 T _{prefix}{method}" for method in methods.split()]
        gate.require_jni_exports("share", gate.parse_jni_exports("\n".join(lines)))
        missing = f" U _{prefix}showShareSheet"
        with self.assertRaisesRegex(ValueError, "showShareSheet"):
            gate.require_jni_exports("share", gate.parse_jni_exports("\n".join([*lines[:-1], missing])))
        with self.assertRaisesRegex(ValueError, "foreign JNI"):
            gate.require_jni_exports("share", gate.parse_jni_exports("\n".join([*lines, "123 T Java_old_Bridge_init"])))

    def test_swift_header_requires_the_exported_name_and_signature(self):
        gate.require_swift_header(HEADER)
        for header in (
            HEADER.replace("NativeCmpKitMain_iosKt", "OldMain_iosKt"),
            HEADER.replace("UIViewController", "NSObject"),
            HEADER.replace("MainViewController()", "mainViewController()"),
            HEADER.replace("+ (UIViewController", "- (UIViewController"),
            HEADER.replace("_Nonnull", "_Nullable"),
        ):
            with self.subTest(header=header), self.assertRaisesRegex(ValueError, "Swift Main_iosKt"):
                gate.require_swift_header(header)

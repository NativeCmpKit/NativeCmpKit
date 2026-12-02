"""Source contracts for the standalone packaged browser consumer."""

from pathlib import Path
import re
import unittest


CONSUMER = Path(__file__).resolve().parent


class BrowserRunnerTimeoutTest(unittest.TestCase):
    def test_both_browser_targets_use_the_shared_karma_config(self):
        build = (CONSUMER / "build.gradle.kts").read_text()
        # Both useKarma calls retain KGP's project-relative karma.config.d.
        for target in ("js", "wasmJs"):
            with self.subTest(target=target):
                self.assertRegex(
                    build,
                    rf"\b{target}\s*\{{\s*binaries\.executable\(\)\s*"
                    r"browser\s*\{\s*testTask\s*\{\s*useKarma\s*\{\s*"
                    r"useChromeHeadless\(\)\s*\}\s*\}\s*\}",
                )

        config = (CONSUMER / "karma.config.d/packaged-webview-timeout.js").read_text()
        self.assertIn("base: 'ChromeHeadless'", config)
        self.assertIn("'--use-angle=swiftshader'", config)
        self.assertIn("'--enable-unsafe-swiftshader'", config)
        self.assertIn("browser === 'ChromeHeadless' ? 'PackagedWebViewChrome' : browser", config)
        mocha = re.search(r"config\.client\.mocha\s*=\s*\{[^}]*\btimeout:\s*(\d+)\s*\}", config)
        inactivity = re.search(r"config\.browserNoActivityTimeout\s*=\s*(\d+)\s*;", config)
        self.assertIsNotNone(mocha)
        self.assertIsNotNone(inactivity)
        mocha_timeout = int(mocha[1])
        self.assertGreater(mocha_timeout, 45_000)
        self.assertGreater(int(inactivity[1]), mocha_timeout)

    def test_browser_tools_and_candidate_repositories_stay_isolated(self):
        build = (CONSUMER / "build.gradle.kts").read_text()
        settings = (CONSUMER / "settings.gradle.kts").read_text()
        for plugin, extension in (
            ("NodeJsPlugin", "NodeJsEnvSpec"),
            ("WasmNodeJsPlugin", "WasmNodeJsEnvSpec"),
            ("YarnPlugin", "YarnRootEnvSpec"),
            ("WasmYarnPlugin", "WasmYarnRootEnvSpec"),
        ):
            with self.subTest(plugin=plugin):
                self.assertRegex(
                    build,
                    rf"plugins\.withType<{plugin}>\s*\{{\s*"
                    rf"extensions\.configure<{extension}>\s*\{{\s*download\.set\(false\)",
                )
        self.assertIn("repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)", settings)

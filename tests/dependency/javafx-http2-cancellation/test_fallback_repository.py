"""Exercise consumer staging and rejection paths without running invented JavaFX bytes."""
import hashlib
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from xml.etree import ElementTree

import fallback_repository as fx


class FallbackRepositoryTest(unittest.TestCase):
    def setUp(self):
        case = TemporaryDirectory()
        self.addCleanup(case.cleanup)
        self.root = Path(case.name).resolve()
        self.repository = self.root / "repository"
        self.source = self.root / "stage"
        self.legal = self.root / "sdk-legal"
        self.expected = fx.pins("linux")
        for module in fx.CONSUMER_MODULES:
            name = f"javafx-{module}"
            upstream = self.source / f"org/openjfx/{name}/{fx.CONSUMER_VERSION}"
            upstream.mkdir(parents=True)
            jar = upstream / f"{name}-{fx.CONSUMER_VERSION}-linux.jar"
            jar.write_bytes(f"fixture {name}".encode())
            self.expected[fx.maven_path(module, "-linux.jar")] = fx.sha256(jar)
        for relative in self.expected:
            path = Path(relative)
            if relative.startswith("legal/") and path.name not in fx.NOTICE_FILES:
                notice = self.legal / path.relative_to("legal")
                notice.parent.mkdir(parents=True, exist_ok=True)
                notice.write_bytes(f"fixture {path.name}".encode())
                self.expected[relative] = fx.sha256(notice)

        for module in fx.CONSUMER_MODULES:
            contents = {}
            for name in self.expected:
                if name.startswith(f"legal/javafx.{module}/"):
                    path = Path(name)
                    if path.name in fx.NOTICE_FILES:
                        contents[path.name] = (fx.HERE / ("LICENSE-GPLv2-Classpath.txt" if path.name == "LICENSE" else path.name)).read_bytes()
                    else:
                        contents[path.name] = (self.legal / path.relative_to("legal")).read_bytes()
            self.expected[fx.maven_path(module, "-notices.zip")] = hashlib.sha256(fx.notices_zip(module, contents)).hexdigest()

    def stage(self):
        with patch.object(fx, "pins", return_value=self.expected):
            fx.stage(self.repository, self.source, self.legal, "linux")

    def test_stage_preserves_pinned_binaries_and_uses_only_owned_pom_edges(self):
        self.stage()
        with patch.object(fx, "pins", return_value=self.expected):
            self.assertEqual(fx.verify(self.repository, "linux"), self.expected)
        ns = {"m": "http://maven.apache.org/POM/4.0.0"}
        for module, edges in fx.EDGES.items():
            root = ElementTree.parse(self.repository / fx.maven_path(module, ".pom"))
            self.assertEqual(root.findtext("m:groupId", namespaces=ns), fx.GROUP)
            self.assertEqual(root.findtext("m:version", namespaces=ns), fx.VERSION)
            observed = [(edge.findtext("m:groupId", namespaces=ns),
                         edge.findtext("m:artifactId", namespaces=ns),
                         edge.findtext("m:version", namespaces=ns))
                        for edge in root.findall("m:dependencies/m:dependency", ns)]
            self.assertEqual(observed, [(fx.GROUP, "javafx-" + edge, fx.VERSION) for edge in edges])

    def test_exact_ci_pin_rejects_substitute_and_leaves_no_partial_repository(self):
        with self.assertRaisesRegex(ValueError, "changed fallback input"):
            fx.stage(self.repository, self.source, self.legal, "linux")
        self.assertFalse(self.repository.exists())

    def test_rejects_a_changed_notice_and_extra_artifacts(self):
        self.stage()
        notice = self.repository / "legal/javafx.web/NOTICE.md"
        original = notice.read_bytes()
        notice.write_bytes(b"replacement")
        with patch.object(fx, "pins", return_value=self.expected):
            with self.assertRaisesRegex(ValueError, "changed fallback input"):
                fx.verify(self.repository, "linux")
            notice.write_bytes(original)
            (self.repository / fx.maven_path("web", ".module")).touch()
            with self.assertRaisesRegex(ValueError, "Unexpected artifacts"):
                fx.verify(self.repository, "linux")

    def test_rejects_foreign_pom_edges_even_with_a_matching_hash(self):
        self.stage()
        relative = fx.maven_path("web", ".pom")
        pom = self.repository / relative
        data = pom.read_bytes().replace(fx.GROUP.encode(), b"org.openjfx")
        pom.write_bytes(data)
        self.expected[relative] = hashlib.sha256(data).hexdigest()
        with patch.object(fx, "pins", return_value=self.expected):
            with self.assertRaisesRegex(ValueError, "Unexpected dependency edges"):
                fx.verify(self.repository, "linux")

    def test_all_five_lock_profiles_are_complete(self):
        for target, classifier in fx.CLASSIFIERS.values():
            with self.subTest(classifier=classifier):
                pins = fx.pins(classifier)
                self.assertEqual(len(pins), 58)
                for module in fx.CONSUMER_MODULES:
                    self.assertEqual(pins[fx.maven_path(module, ".pom")], hashlib.sha256(fx.pom(module)).hexdigest())

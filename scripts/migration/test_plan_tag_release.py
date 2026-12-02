import json
from pathlib import Path
import tempfile
import unittest

from plan_tag_release import MAVEN_GROUP, ROOT, publication_roots, tag_version


class TagPreflightTests(unittest.TestCase):
    def test_current_roots_match_the_in_scope_gradle_publications(self):
        roots = publication_roots(ROOT)
        self.assertEqual(23, len(roots))
        for module in ("core", "file-picker", "geo", "navigation", "permissions-location", "share", "webview"):
            self.assertIn(f"{MAVEN_GROUP}:nativecmpkit-{module}", roots)
        self.assertNotIn(f"{MAVEN_GROUP}:nativecmpkit-maps", roots)

    def test_configured_root_drift_refuses_even_if_the_manifest_is_valid(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "settings.gradle.kts").write_text('rootProject.name = "NativeCmpKit"\ninclude(\n    ":nativecmpkit-core",\n)\n')
            manifest = root / "docs/migration/current-identity.json"
            manifest.parent.mkdir(parents=True)
            manifest.write_text(json.dumps({
                "github_repository": "NativeCmpKit/NativeCmpKit",
                "maven_group": MAVEN_GROUP,
                "modules": [{"new_artifact": "nativecmpkit-core", "source_directory": "nativecmpkit-core",
                             "new_group": MAVEN_GROUP, "gradle_project": ":nativecmpkit-core"}],
            }))
            for name in ("nativecmpkit-core", "nativecmpkit-extra"):
                project = root / name
                project.mkdir()
                (project / "build.gradle.kts").write_text('plugins { id("module.publication") }')
            with self.assertRaisesRegex(ValueError, "configured publication roots differ"):
                publication_roots(root)

    def test_publication_root_with_a_build_file_must_still_be_included(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            (root / "settings.gradle.kts").write_text('include(\n    ":sample:android",\n    // ":nativecmpkit-geo",\n)\n')
            manifest = root / "docs/migration/current-identity.json"
            manifest.parent.mkdir(parents=True)
            manifest.write_text(json.dumps({
                "github_repository": "NativeCmpKit/NativeCmpKit",
                "maven_group": MAVEN_GROUP,
                "modules": [{"new_artifact": "nativecmpkit-geo", "source_directory": "nativecmpkit-geo",
                             "new_group": MAVEN_GROUP, "gradle_project": ":nativecmpkit-geo"}],
            }))
            project = root / "nativecmpkit-geo"
            project.mkdir()
            (project / "build.gradle.kts").write_text('plugins { id("module.publication") }')
            with self.assertRaisesRegex(ValueError, "missing from Gradle settings: :nativecmpkit-geo"):
                publication_roots(root)

    def test_joint_inventory_omission_fails_the_fixed_root_count(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            name = "nativecmpkit-core"
            (root / "settings.gradle.kts").write_text(f'include(\n    ":{name}",\n)\n')
            manifest = root / "docs/migration/current-identity.json"
            manifest.parent.mkdir(parents=True)
            manifest.write_text(json.dumps({
                "github_repository": "NativeCmpKit/NativeCmpKit",
                "maven_group": MAVEN_GROUP,
                "modules": [{"new_artifact": name, "source_directory": name,
                             "new_group": MAVEN_GROUP, "gradle_project": f":{name}"}],
            }))
            project = root / name
            project.mkdir()
            (project / "build.gradle.kts").write_text('plugins { id("module.publication") }')
            with self.assertRaisesRegex(ValueError, "Expected 23 NativeCmpKit publication roots, found 1"):
                publication_roots(root)

    def test_only_non_snapshot_release_tag_refs_are_admitted(self):
        self.assertEqual("0.1.0-preview.2", tag_version("refs/tags/v0.1.0-preview.2"))
        for ref in ("refs/heads/main", "v0.1.0", "refs/tags/v0.1.0-SNAPSHOT", "refs/tags/v0.1.0^{commit}"):
            with self.subTest(ref=ref), self.assertRaises(ValueError):
                tag_version(ref)

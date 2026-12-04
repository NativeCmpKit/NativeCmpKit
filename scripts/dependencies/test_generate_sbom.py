"""Offline regression tests for inventory identity, hashes and graph fidelity."""
import base64
import contextlib
import io
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import generate_sbom as sbom


def yarn_entry(selector, *, version="1.0.0", dependencies="", integrity=None, resolved=None):
    integrity = integrity or "sha512-" + base64.b64encode(b"x" * 64).decode()
    return (f'{selector}:\n  version "{version}"\n'
            f'  resolved "{resolved or "https://registry.yarnpkg.com/a/-/a-1.0.0.tgz"}"\n'
            f'  integrity {integrity}\n{dependencies}')


def yarn(*entries):
    return ("# yarn lockfile v1\n\n" + "\n".join(entries)).encode()


class SbomTests(unittest.TestCase):
    def setUp(self):
        self.inventory = sbom.Inventory()

    def test_maven_hashes_belong_to_distinct_artifacts(self):
        entries = {("g", "a", "1", "a-1.jar"): "a" * 64,
                   ("g", "a", "1", "a-1-linux.jar"): "b" * 64}
        with patch.object(sbom, "parse_metadata", return_value=entries):
            sbom.add_maven(self.inventory, "root.xml", b"")
            sbom.add_maven(self.inventory, "convention.xml", b"")
        self.assertEqual(3, len(self.inventory.components))
        parent = self.inventory.components["pkg:maven/g/a@1"]
        self.assertNotIn("hashes", parent)
        artifact = self.inventory.components["pkg:maven/g/a@1?file_name=a-1-linux.jar"]
        self.assertEqual([{"alg": "SHA-256", "content": "b" * 64}], artifact["hashes"])
        self.assertEqual(2, len([p for p in artifact["properties"] if p["name"].endswith(":source")]))

    def test_conflicting_hashes_fail(self):
        for digest in ("a", "b"):
            context = self.assertRaisesRegex(ValueError, "Conflicting") if digest == "b" else contextlib.nullcontext()
            with context:
                self.inventory.library("cargo", "a", "1", "Cargo.lock", "runtime",
                                       hashes=[sbom.hash_value("SHA-256", digest * 64)])

    def test_cargo_qualified_versions_and_local_root(self):
        data = b'''version = 4
[[package]]
name = "root"
version = "1.0"
dependencies = ["leaf 1.0", "leaf 2.0"]
[[package]]
name = "leaf"
version = "1.0"
source = "registry+https://github.com/rust-lang/crates.io-index"
checksum = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
[[package]]
name = "leaf"
version = "2.0"
source = "registry+https://github.com/rust-lang/crates.io-index"
checksum = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
'''
        sbom.add_cargo(self.inventory, "Cargo.lock", data)
        self.assertEqual({"pkg:cargo/leaf@1.0", "pkg:cargo/leaf@2.0"}, self.inventory.edges["pkg:generic/root@1.0"])
        with self.assertRaisesRegex(ValueError, "ambiguous"):
            sbom.add_cargo(sbom.Inventory(), "Cargo.lock", data.replace(b'"leaf 1.0"', b'"leaf"'))

    def test_cargo_unknown_origin_rejected(self):
        with self.assertRaisesRegex(ValueError, "origin"):
            sbom.add_cargo(self.inventory, "Cargo.lock", b'version=4\n[[package]]\nname="a"\nversion="1"\nsource="git+https://example.com"')

    def test_yarn_aliases_use_target_identity_and_keep_edges(self):
        data = yarn(yarn_entry('root@^1', dependencies='  dependencies:\n    alias "npm:@scope/actual@^1"\n'),
                    yarn_entry('"alias@npm:@scope/actual@^1", "@scope/actual@^1"'))
        sbom.add_yarn(self.inventory, "yarn.lock", data)
        self.assertEqual({"pkg:npm/%40scope/actual@1.0.0"}, self.inventory.edges["pkg:npm/root@1.0.0"])
        self.assertEqual(2, len(self.inventory.components))

    def test_yarn_sri_is_decoded_to_hex(self):
        sbom.add_yarn(self.inventory, "yarn.lock", yarn(yarn_entry("a@1")))
        self.assertEqual([{"alg": "SHA-512", "content": (b"x" * 64).hex()}],
                         self.inventory.components["pkg:npm/a@1.0.0"]["hashes"])

    def test_yarn_optional_edges_are_retained(self):
        data = yarn(yarn_entry("a@1", dependencies='  optionalDependencies:\n    b "1"\n'), yarn_entry("b@1"))
        sbom.add_yarn(self.inventory, "yarn.lock", data)
        self.assertEqual({"pkg:npm/b@1.0.0"}, self.inventory.edges["pkg:npm/a@1.0.0"])
        self.assertTrue(any(p["name"].endswith(":optional-dependencies")
                            for p in self.inventory.components["pkg:npm/a@1.0.0"]["properties"]))

    def test_git_commit_not_misrepresented_as_registry_package_or_hash(self):
        commit = "a" * 40
        data = yarn(f'"karma@github:Kotlin/karma#6.4.5":\n  version "6.4.4"\n'
                    f'  resolved "https://codeload.github.com/Kotlin/karma/tar.gz/{commit}"\n')
        sbom.add_yarn(self.inventory, "yarn.lock", data)
        component = self.inventory.components["pkg:github/kotlin/karma@" + commit]
        self.assertEqual(commit, component["version"])
        self.assertNotIn("hashes", component)
        self.assertIn({"name": "nativecmpkit:manifest-version", "value": "6.4.4"}, component["properties"])

    def test_yarn_missing_dependency_rejected(self):
        with self.assertRaisesRegex(ValueError, "Unresolved"):
            sbom.add_yarn(self.inventory, "yarn.lock", yarn(yarn_entry("a@1", dependencies='  dependencies:\n    missing "1"\n')))

    def test_yarn_duplicate_selector_rejected(self):
        with self.assertRaisesRegex(ValueError, "Duplicate Yarn selector"):
            sbom.add_yarn(self.inventory, "yarn.lock", yarn(yarn_entry("a@1"), yarn_entry("a@1")))

    def test_yarn_missing_malformed_or_weak_hash_rejected(self):
        for integrity in ("sha1-" + base64.b64encode(b"x" * 20).decode(), "sha512-AAAA", "sha512-!bad!"):
            with self.subTest(integrity=integrity), self.assertRaises(ValueError):
                sbom.add_yarn(sbom.Inventory(), "yarn.lock", yarn(yarn_entry("a@1", integrity=integrity)))
        with self.assertRaisesRegex(ValueError, "lacks a strong"):
            sbom.add_yarn(self.inventory, "yarn.lock", yarn('a@1:\n  version "1"\n  resolved "https://registry.yarnpkg.com/a.tgz"\n'))

    def test_unknown_yarn_fields_fail_closed(self):
        with self.assertRaisesRegex(ValueError, "Unknown Yarn"):
            sbom.add_yarn(self.inventory, "yarn.lock", yarn(yarn_entry("a@1") + '  surprise "yes"\n'))

    def test_python_canonicalizes_and_deduplicates_across_scopes(self):
        data = ("Example_Pkg==1.2+local --hash=sha256:" + "a" * 64 + "\n").encode()
        sbom.add_python(self.inventory, "docs.lock", data)
        sbom.add_python(self.inventory, "build.lock", data)
        self.assertEqual(["pkg:pypi/example-pkg@1.2%2Blocal"], list(self.inventory.components))
        for bad in (data + data, b"a>=1\n", b"a==1 --hash=sha256:bad\n"):
            with self.subTest(data=bad), self.assertRaises(ValueError):
                sbom.add_python(sbom.Inventory(), "docs.lock", bad)

    def test_purl_escapes_namespace_version_and_name(self):
        self.assertEqual("pkg:npm/%40scope/pkg@1.0%2Blocal", sbom.purl("npm", "pkg", "1.0+local", "@scope"))

    def test_check_mode_detects_stale_bytes_without_overwrite(self):
        with tempfile.TemporaryDirectory() as temporary, patch.object(sbom, "generate", return_value={"components": [], "dependencies": []}), contextlib.redirect_stdout(io.StringIO()), contextlib.redirect_stderr(io.StringIO()):
            output = Path(temporary) / "bom.json"
            args = ["--output", str(output)]
            self.assertEqual(0, sbom.main(args))
            expected = output.read_bytes()
            self.assertEqual(0, sbom.main(args + ["--check"]))
            output.write_bytes(expected + b" ")
            self.assertEqual(1, sbom.main(args + ["--check"]))
            self.assertEqual(expected + b" ", output.read_bytes())

    def test_repository_inventory_is_deterministic_and_refs_resolve(self):
        document = sbom.generate(sbom.ROOT)
        self.assertEqual(sbom.serialize(document), sbom.serialize(sbom.generate(sbom.ROOT)))
        components = document["components"]
        refs = {c["bom-ref"] for c in components}
        self.assertEqual(len(components), len(refs))
        for dependency in document["dependencies"]:
            self.assertIn(dependency["ref"], refs)
            self.assertTrue(set(dependency["dependsOn"]).issubset(refs))
        for component in components:
            for artifact in component.get("components", []):
                self.assertNotIn(artifact["bom-ref"], refs)
                refs.add(artifact["bom-ref"])
        inputs = json.loads(next(p["value"] for p in document["metadata"]["properties"]
                                 if p["name"] == "nativecmpkit:input-sha256"))
        self.assertEqual(set(sbom.INPUTS), {i["path"] for i in inputs})


if __name__ == "__main__":
    unittest.main()

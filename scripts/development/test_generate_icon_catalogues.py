"""Availability pipeline tests with a small representative CoreGlyphs metadata fixture."""

import contextlib
import copy
import io
import json
from pathlib import Path
import plistlib
import shutil
import tempfile
import unittest
from unittest.mock import patch

import generate_icon_catalogues as generator


class SFSymbolCatalogueTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        root = Path(temporary.name).resolve()
        self.bundle = root / "CoreGlyphs.bundle"
        self.resources = self.bundle / "Contents" / "Resources"
        self.resources.mkdir(parents=True)
        (self.resources.parent / "Info.plist").write_bytes(plistlib.dumps({
            "CFBundleIdentifier": "com.apple.CoreGlyphs",
            "CFBundleVersion": "fixture",
        }))
        # Selected real names, releases and rename pairs from the CoreGlyphs
        # mirror linked in the development record. The bundle and host are fixtures.
        self.availability_path = self.resources / generator.AVAILABILITY_FILE
        self.plist = {
            "symbols": {
                "0.circle": "2019",
                "0.circle.ar": "2022.1",
                "person.badge.plus.fill": "2019",
                "person.fill.badge.plus": "2020",
                "smallcircle.fill.circle": "2019",
                "smallcircle.filled.circle": "2021",
            },
            "year_to_release": {
                "2019": {"iOS": "13.0"}, "2020": {"iOS": "14.0"},
                "2021": {"iOS": "15.0"}, "2022.1": {"iOS": "16.1"},
            },
        }
        self.availability_path.write_bytes(plistlib.dumps(self.plist, fmt=plistlib.FMT_BINARY))
        self.alias_path = self.resources / "name_aliases.strings"
        self.alias_path.write_bytes((
            '/* Rename table */\n"person.badge.plus.fill" = "person.fill.badge.plus";\n'
            '"dot.circle" = "smallcircle.filled.circle";\n'
        ).encode("utf-16"))
        (self.resources / "legacy_aliases.strings").write_bytes(
            b'"dot.circle" = "smallcircle.fill.circle";\n'
        )
        self.symbols = [
            {"identifier": "zero", "system_name": "0.circle", "introduced_ios": None},
            {"identifier": "older", "system_name": "person.badge.plus.fill", "introduced_ios": None},
            {"identifier": "newer", "system_name": "person.fill.badge.plus", "introduced_ios": None},
            {"identifier": "smallcircle", "system_name": "smallcircle.filled.circle", "introduced_ios": None},
            {"identifier": "dot", "system_name": "dot.circle", "introduced_ios": None},
            {"identifier": "unknown", "system_name": "example.unknown", "introduced_ios": None},
        ]
        self.root = root

    def extract(self):
        symbols, receipt = generator.extract_sf_availability(self.bundle, self.symbols)
        return symbols, {
            "status": "coreglyphs-fixture",
            "authoritative_source": None,
            "fixture_source": {
                "schema": 1,
                "bundle_path": str(self.bundle),
                "host": {},
                **receipt,
            },
        }

    def test_reads_apple_release_table_and_both_rename_files(self):
        entries, provenance = self.extract()
        first, older, newer, smallcircle, dot, unknown = entries
        self.assertEqual("13.0", first["introduced_ios"])
        self.assertEqual(["person.fill.badge.plus"], older["aliases"])
        self.assertEqual("14.0", newer["introduced_ios"])
        self.assertEqual(["person.badge.plus.fill"], newer["deprecated_aliases"])
        self.assertEqual("person.badge.plus.fill", newer["fallback_name"])
        self.assertEqual("smallcircle.fill.circle", smallcircle["fallback_name"])
        self.assertEqual(["dot.circle"], smallcircle["deprecated_aliases"])
        self.assertEqual(["smallcircle.fill.circle", "smallcircle.filled.circle"], dot["aliases"])
        self.assertIsNone(dot["introduced_ios"])
        self.assertIsNone(unknown["introduced_ios"])
        source = provenance["fixture_source"]
        self.assertEqual(6, source["source_symbol_count"])
        self.assertEqual(4, source["known_catalogue_count"])
        self.assertEqual("14.0", source["release_to_ios_version"]["2020"])
        self.assertEqual("16.1", generator.parse_availability(self.availability_path.read_bytes())[0]["0.circle.ar"])
        self.assertEqual(generator.sha256(self.alias_path.read_bytes()),
                         source["files_sha256"]["name_aliases.strings"])
        generator.validate_records([], entries, set(), provenance, allow_fixture=True)
        generator.verify_sf_source(self.bundle, entries, provenance, allow_fixture=True)

    def test_reads_flat_simulator_bundle_without_optional_alias_files(self):
        shutil.copyfile(self.resources.parent / "Info.plist", self.bundle / "Info.plist")
        shutil.copyfile(self.availability_path, self.bundle / generator.AVAILABILITY_FILE)
        shutil.rmtree(self.resources.parent)
        entries, provenance = self.extract()
        self.assertEqual("14.0", entries[2]["introduced_ios"])
        self.assertEqual([], entries[2]["deprecated_aliases"])
        self.assertIsNone(entries[2]["fallback_name"])
        self.assertEqual({generator.AVAILABILITY_FILE}, set(provenance["fixture_source"]["files_sha256"]))
        generator.validate_records([], entries, set(), provenance, allow_fixture=True)

    def test_replay_rejects_source_byte_changes_even_if_values_are_identical(self):
        entries, provenance = self.extract()
        self.availability_path.write_bytes(plistlib.dumps(self.plist))
        with self.assertRaisesRegex(ValueError, "source bytes"):
            generator.verify_sf_source(self.bundle, entries, provenance, allow_fixture=True)

    def test_duplicate_plist_keys_are_rejected_in_both_formats(self):
        xml = plistlib.dumps(self.plist).replace(
            b"<key>0.circle</key>", b"<key>0.circle</key><string>2020</string><key>0.circle</key>",
        )
        binary = plistlib.dumps({"old": "first", "new": "second"}, fmt=plistlib.FMT_BINARY)
        binary = binary.replace(b"new", b"old")
        for parse, data in ((generator.parse_availability, xml), (generator.parse_aliases, binary)):
            with self.subTest(parse=parse.__name__), self.assertRaisesRegex(ValueError, "Duplicate CoreGlyphs plist key"):
                parse(data)

    def test_availability_needs_dictionary_containers(self):
        for plist in ([], {"symbols": [], "year_to_release": {}}, {"symbols": {}, "year_to_release": {"2019": []}}):
            with self.subTest(plist=plist), self.assertRaisesRegex(ValueError, "CoreGlyphs .*dictionary"):
                generator.parse_availability(plistlib.dumps(plist))

    def test_rejects_symlinked_bundle_root_and_ancestor(self):
        actual = self.root / "actual"
        actual.mkdir()
        self.bundle.rename(actual / self.bundle.name)
        self.bundle.symlink_to(actual / self.bundle.name, target_is_directory=True)
        linked_parent = self.root / "linked"
        linked_parent.symlink_to(actual, target_is_directory=True)
        for bundle in (self.bundle, linked_parent / self.bundle.name):
            with self.subTest(bundle=bundle), self.assertRaisesRegex(ValueError, "Symlinked CoreGlyphs path"):
                generator.extract_sf_availability(bundle, self.symbols)

    def test_rejects_symlinked_resources_and_dangling_optional_alias(self):
        for path in (self.resources.parent / "Info.plist", self.availability_path, self.alias_path, self.resources):
            with self.subTest(path=path):
                actual = path.with_name(path.name + ".actual")
                path.rename(actual)
                path.symlink_to(actual if path != self.alias_path else self.root / "missing",
                                target_is_directory=actual.is_dir())
                with self.assertRaisesRegex(ValueError, "Symlinked CoreGlyphs path"):
                    generator.extract_sf_availability(self.bundle, self.symbols)
                path.unlink()
                actual.rename(path)

    def test_official_import_and_verify_reject_non_apple_paths(self):
        entries, provenance = self.extract()
        with (patch.object(generator.sys, "platform", "darwin"),
              patch.object(generator.subprocess, "check_output",
                           return_value="/Applications/Xcode.app/Contents/Developer\n")):
            with self.assertRaisesRegex(ValueError, "outside an Apple installation"):
                generator.import_sf_availability(self.bundle, self.symbols, {}, self.root / "export")
            with self.assertRaisesRegex(ValueError, "outside an Apple installation"):
                generator.verify_sf_source(self.bundle, entries, provenance)
        self.assertFalse((self.root / "export").exists())

    def test_apple_simulator_import_requires_an_available_listed_runtime(self):
        selected = Path("/Applications/Xcode.app/Contents/Developer")
        runtime = Path("/Library/Developer/CoreSimulator/Volumes/iOS/RuntimeRoot")
        bundle = generator.SYSTEM_COREGLYPHS.relative_to("/")
        listing = {"runtimes": [
            {"identifier": "com.apple.CoreSimulator.SimRuntime.iOS-26-0",
             "runtimeRoot": str(runtime), "isAvailable": True},
            {"identifier": "com.apple.CoreSimulator.SimRuntime.iOS-26-1",
             "runtimeRoot": str(runtime.parent / "Unavailable"), "isAvailable": False},
        ]}

        def apple_tool(command, *, env, text, timeout):
            self.assertTrue(text)
            self.assertEqual(30, timeout)
            self.assertEqual(generator.os.defpath, env["PATH"])
            if command == ["/usr/bin/xcode-select", "-p"]:
                self.assertNotIn("DEVELOPER_DIR", env)
                return str(selected) + "\n"
            self.assertEqual(["/usr/bin/xcrun", "--no-cache", "simctl", "list", "runtimes", "-j"], command)
            self.assertEqual(str(selected), env["DEVELOPER_DIR"])
            return json.dumps(listing)

        with (patch.object(generator.sys, "platform", "darwin"),
              patch.dict(generator.os.environ, {"DEVELOPER_DIR": "/Applications/XcodeFake.app", "PATH": "/fake"}),
              patch.object(generator.subprocess, "check_output", side_effect=apple_tool)):
            self.assertEqual(runtime, generator.installed_simulator_root(runtime / bundle))
            for root in (
                Path("/Applications/XcodeFake.app/Contents/Developer/SDK/RuntimeRoot"),
                Path("/Library/Developer/CoreSimulator/Fake/RuntimeRoot"),
                selected / "Unlisted/RuntimeRoot",
                runtime.parent / "Unavailable",
                runtime / "impostor",
            ):
                with (self.subTest(root=root), patch.object(generator, "extract_sf_availability") as extract,
                      self.assertRaisesRegex(ValueError, "outside an Apple installation")):
                    generator.observe_sf_source(root / bundle, self.symbols, allow_fixture=False)
                extract.assert_not_called()

    def test_replay_checks_recorded_apple_bundle_path_and_host(self):
        entries, fixture = self.extract()
        source = fixture["fixture_source"]
        source["host"] = dict.fromkeys(generator.HOST_COMMANDS, "original")
        provenance = {"status": "coreglyphs", "authoritative_source": source}
        with (patch.object(generator.sys, "platform", "darwin"),
              patch.object(generator, "SYSTEM_COREGLYPHS", self.bundle),
              patch.object(generator.subprocess, "check_output", return_value="original\n") as host):
            generator.verify_sf_source(self.bundle, entries, provenance)
            host.return_value = "different\n"
            with self.assertRaisesRegex(ValueError, "bundle path or host"):
                generator.verify_sf_source(self.bundle, entries, provenance)
            host.return_value = "original\n"
            source["bundle_path"] = str(self.root / "other" / "CoreGlyphs.bundle")
            with self.assertRaisesRegex(ValueError, "bundle path or host"):
                generator.verify_sf_source(self.bundle, entries, provenance)

    def test_unmapped_release_and_invalid_alias_file_fail_closed(self):
        self.plist["symbols"]["example.unknown"] = "2030"
        with self.assertRaisesRegex(ValueError, "unmapped release"):
            generator.parse_availability(plistlib.dumps(self.plist))
        with self.assertRaisesRegex(ValueError, "Invalid or duplicate"):
            generator.parse_aliases(b'"old" = "new"; "old" = "other";')
        with self.assertRaisesRegex(ValueError, "Invalid or duplicate"):
            generator.parse_aliases(b'"old" = "new"')
        self.assertEqual({"old": "new"}, generator.parse_aliases(plistlib.dumps({"old": "new"})))

    def test_availability_and_aliases_require_recorded_provenance(self):
        entries, provenance = self.extract()
        with self.assertRaisesRegex(ValueError, "require authoritative"):
            generator.validate_records([], entries, set())
        for field, value in (("introduced_ios", "26.0"), ("aliases", ["random.name"])):
            with self.subTest(field=field):
                guessed = copy.deepcopy(self.symbols)
                guessed[0][field] = value
                with self.assertRaisesRegex(ValueError, "require authoritative"):
                    generator.validate_records([], guessed, set())
        missing_digest = copy.deepcopy(provenance)
        del missing_digest["fixture_source"]["files_sha256"][generator.AVAILABILITY_FILE]
        with self.assertRaisesRegex(ValueError, "provenance digest"):
            generator.validate_records([], entries, set(), missing_digest, allow_fixture=True)
        entries[0]["introduced_ios"] = "14.0"
        with self.assertRaisesRegex(ValueError, "provenance digest"):
            generator.validate_records([], entries, set(), provenance, allow_fixture=True)

    def test_generation_is_deterministic_with_known_and_unknown_versions(self):
        known, _ = self.extract()
        unknown_kotlin = generator.render([], self.symbols)[generator.SF]
        known_kotlin = generator.render([], known)[generator.SF]
        self.assertIn(" = emptyMap()", unknown_kotlin)
        self.assertIn('const val newer = "person.fill.badge.plus"', known_kotlin)
        self.assertIn('SFSymbolAvailability.Known(14, 0), listOf("person.badge.plus.fill")', known_kotlin)
        self.assertIn('put("dot.circle", SFSymbolMetadata(SFSymbolAvailability.Unknown', known_kotlin)
        self.assertNotIn('put("example.unknown"', known_kotlin)
        self.assertEqual(known_kotlin, generator.render([], self.extract()[0])[generator.SF])

    def copy_catalogue(self):
        manifest, _, _ = generator.load_inputs()
        files = [generator.SF, generator.SAMPLE, generator.CUPERTINO, Path(manifest["font"]["path"])]
        for path in files:
            (self.root / path).parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(generator.ROOT / path, self.root / path)
        shutil.copytree(generator.ROOT / generator.INPUTS, self.root / generator.INPUTS)

    def run_cli(self, *args):
        with (patch.object(generator, "ROOT", self.root),
              patch.object(generator.sys, "argv", ["generate_icon_catalogues.py", *args]),
              contextlib.redirect_stdout(io.StringIO())):
            return generator.main()

    def test_cli_check_is_idempotent_before_and_after_mocked_apple_import(self):
        self.copy_catalogue()
        inputs = self.root / generator.INPUTS
        manifest = json.loads((inputs / "manifest.json").read_bytes())
        unverified_symbols = [
            {"identifier": entry["identifier"], "system_name": entry["system_name"], "introduced_ios": None}
            for entry in json.loads((inputs / "sf-symbols.json").read_bytes())
        ]
        raw_symbols = generator.json_bytes(unverified_symbols)
        (inputs / "sf-symbols.json").write_bytes(raw_symbols)
        manifest["inputs"]["sf-symbols.json"] = generator.sha256(raw_symbols)
        manifest["sf_availability"] = {
            "status": "not-authoritatively-verified",
            "null_meaning": manifest["sf_availability"]["null_meaning"],
            "authoritative_source": None,
        }
        (inputs / "manifest.json").write_bytes(generator.json_bytes(manifest))
        run = self.run_cli
        self.assertEqual(0, run("--write"))
        self.assertEqual(0, run("--check"))
        with (patch.object(generator.sys, "platform", "darwin"),
              patch.object(generator, "SYSTEM_COREGLYPHS", self.bundle),
              patch.object(generator.subprocess, "check_output", return_value="Apple host fixture\n")):
            self.assertEqual(0, run("--import-sf-availability", str(self.bundle)))
            self.assertEqual(1, run("--check"))
            self.assertEqual(0, run("--write"))
            before = (self.root / generator.SF).stat().st_mtime_ns
            self.assertEqual(0, run("--check"))
            self.assertEqual(0, run("--check"))
            self.assertEqual(before, (self.root / generator.SF).stat().st_mtime_ns)
            self.assertEqual(0, run("--verify-sf-availability", str(self.bundle)))
            (self.root / generator.SF).unlink()
            self.assertEqual(1, run("--check"))
            self.assertEqual(0, run("--write"))
            self.assertEqual(0, run("--check"))

    def test_fixture_cli_uses_separate_non_authoritative_output(self):
        self.copy_catalogue()
        production = self.root / generator.INPUTS
        before = {name: (production / name).read_bytes() for name in ("manifest.json", "sf-symbols.json")}
        out = self.root / "export"
        fixture = ("--allow-fixture-bundle", "--sf-availability-directory", str(out))
        with contextlib.redirect_stderr(io.StringIO()), self.assertRaises(SystemExit):
            self.run_cli("--import-sf-availability", str(self.bundle), "--allow-fixture-bundle")
        self.assertEqual(0, self.run_cli("--import-sf-availability", str(self.bundle), *fixture))
        self.assertEqual(0, self.run_cli("--verify-sf-availability", str(self.bundle), *fixture))
        provenance = json.loads((out / "manifest.json").read_bytes())["sf_availability"]
        self.assertEqual("coreglyphs-fixture", provenance["status"])
        self.assertIsNone(provenance["authoritative_source"])
        with self.assertRaisesRegex(ValueError, "require authoritative"):
            generator.load_inputs(self.root, availability_directory=out)
        self.assertEqual(before, {name: (production / name).read_bytes() for name in before})

    def test_confined_apple_system_symlink_succeeds_and_escape_fails(self):
        trusted = self.root / "System" / "Library"
        real_bundle = trusted / "PrivateFrameworks" / "CoreGlyphs.framework" / "Resources" / "CoreGlyphs.bundle"
        real_bundle.parent.mkdir(parents=True)
        shutil.copytree(self.bundle, real_bundle)
        linked = trusted / "CoreServices" / "CoreGlyphs.bundle"
        linked.parent.mkdir(parents=True)
        linked.symlink_to(real_bundle, target_is_directory=True)
        entries, receipt = generator.extract_sf_availability(linked, self.symbols, trusted_root=trusted)
        self.assertEqual("14.0", entries[2]["introduced_ios"])
        self.assertEqual(str(real_bundle.resolve()), receipt["resolved_bundle_path"])

        outside = self.root / "outside" / "CoreGlyphs.bundle"
        outside.parent.mkdir(parents=True)
        shutil.copytree(self.bundle, outside)
        escaped = trusted / "CoreServices" / "Escaped" / "CoreGlyphs.bundle"
        escaped.parent.mkdir(parents=True)
        escaped.symlink_to(outside, target_is_directory=True)
        with self.assertRaisesRegex(ValueError, "escapes"):
            generator.extract_sf_availability(escaped, self.symbols, trusted_root=trusted)


if __name__ == "__main__":
    unittest.main()

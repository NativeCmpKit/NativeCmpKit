"""Availability pipeline tests with a small representative CoreGlyphs metadata fixture."""

import contextlib
import copy
import io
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
        root = Path(temporary.name)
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
            "status": "coreglyphs",
            "authoritative_source": {
                "schema": 1,
                "bundle_path": str(self.bundle),
                "host": dict.fromkeys(
                    ("macos_version", "macos_build", "xcode", "macos_sdk", "ios_simulator_sdk"), "fixture",
                ),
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
        source = provenance["authoritative_source"]
        self.assertEqual(6, source["source_symbol_count"])
        self.assertEqual(4, source["known_catalogue_count"])
        self.assertEqual("14.0", source["release_to_ios_version"]["2020"])
        self.assertEqual("16.1", generator.parse_availability(self.availability_path.read_bytes())[0]["0.circle.ar"])
        self.assertEqual(generator.sha256(self.alias_path.read_bytes()),
                         source["files_sha256"]["name_aliases.strings"])
        generator.validate_records([], entries, set(), provenance)
        generator.verify_sf_source(self.bundle, entries, provenance)

    def test_reads_flat_simulator_bundle_without_optional_alias_files(self):
        shutil.copyfile(self.resources.parent / "Info.plist", self.bundle / "Info.plist")
        shutil.copyfile(self.availability_path, self.bundle / generator.AVAILABILITY_FILE)
        shutil.rmtree(self.resources.parent)
        entries, provenance = self.extract()
        self.assertEqual("14.0", entries[2]["introduced_ios"])
        self.assertEqual([], entries[2]["deprecated_aliases"])
        self.assertIsNone(entries[2]["fallback_name"])
        self.assertEqual({generator.AVAILABILITY_FILE}, set(provenance["authoritative_source"]["files_sha256"]))
        generator.validate_records([], entries, set(), provenance)

    def test_replay_rejects_source_byte_changes_even_if_values_are_identical(self):
        entries, provenance = self.extract()
        self.availability_path.write_bytes(plistlib.dumps(self.plist))
        with self.assertRaisesRegex(ValueError, "source bytes"):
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
        del missing_digest["authoritative_source"]["files_sha256"][generator.AVAILABILITY_FILE]
        with self.assertRaisesRegex(ValueError, "provenance digest"):
            generator.validate_records([], entries, set(), missing_digest)
        entries[0]["introduced_ios"] = "14.0"
        with self.assertRaisesRegex(ValueError, "provenance digest"):
            generator.validate_records([], entries, set(), provenance)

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

    def test_cli_check_is_idempotent_before_and_after_mocked_apple_import(self):
        manifest, _, _ = generator.load_inputs()
        files = [generator.SF, generator.SAMPLE, generator.CUPERTINO, Path(manifest["font"]["path"])]
        for path in files:
            (self.root / path).parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(generator.ROOT / path, self.root / path)
        shutil.copytree(generator.ROOT / generator.INPUTS, self.root / generator.INPUTS)

        def run(*args):
            with (patch.object(generator, "ROOT", self.root),
                  patch.object(generator.sys, "argv", ["generate_icon_catalogues.py", *args]),
                  contextlib.redirect_stdout(io.StringIO())):
                return generator.main()

        self.assertEqual(0, run("--check"))
        with (patch.object(generator.sys, "platform", "darwin"),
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


if __name__ == "__main__":
    unittest.main()

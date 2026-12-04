"""TASK-108 helper regression controls; none are native/device execution evidence."""
from pathlib import Path
import json
import re
import tempfile
import unittest
from unittest.mock import patch

from compare_swift_framework_api import compare, exported_symbols
from run_android_min_sdk23 import build, require_min_sdk23
from stage_verification_publications import MODULES, prepare, stage
from verify_artifacts import InvalidArtifact
from verify_cross_origin_authorization import require_zero_cross_origin_authorization


class CrossOriginAuthorizationTest(unittest.TestCase):
    def fixture(self):
        stages = {}
        for entry in ("state", "navigator"):
            stages[entry + "-cross"] = dict(get=1, redirect=1, main_authorization=1, pending=0, unexpected_authorization=0)
            stages[entry + "-cross-final"] = dict(get=4, page=1, script=1, style=1, image=1, closed=4, pending=0,
                main_authorization=0, script_authorization=0, style_authorization=0, image_authorization=0, unexpected_authorization=0)
        return {"headers": {"claimed": True, "done": True, "stages": stages}}

    def test_positive_initial_and_zero_redirect_auth_are_required(self):
        require_zero_cross_origin_authorization(self.fixture())

    def test_equal_leaks_at_both_entry_points_are_rejected(self):
        for key in ("main_authorization", "script_authorization", "style_authorization", "image_authorization", "unexpected_authorization"):
            with self.subTest(key=key):
                data = self.fixture()
                for entry in ("state", "navigator"):
                    data["headers"]["stages"][entry + "-cross-final"][key] = 1
                with self.assertRaises(ValueError): require_zero_cross_origin_authorization(data)

    def test_missing_requests_and_boolean_counters_cannot_pass(self):
        for entry in ("state", "navigator"):
            for value in (0, True, None):
                data = self.fixture()
                data["headers"]["stages"][entry + "-cross"]["main_authorization"] = value
                with self.assertRaises(ValueError): require_zero_cross_origin_authorization(data)
        data = self.fixture()
        data["headers"]["done"] = False
        with self.assertRaises(ValueError): require_zero_cross_origin_authorization(data)


class SwiftFrameworkApiTest(unittest.TestCase):
    HEADER = '@interface NativeCmpKitFile : NSObject\n- (NSString * _Nonnull)name __attribute__((swift_name("name()")));\n@end\n'
    SYMBOLS = '_OBJC_CLASS_$_NativeCmpKitFile\n_NativeCmpKit_init\n'

    def test_unchanged_api_passes(self):
        self.assertTrue(compare(self.HEADER, self.HEADER, self.SYMBOLS, self.SYMBOLS)["compatible"])

    def test_nullability_or_swift_name_change_fails(self):
        for before, after in (("_Nonnull", "_Nullable"), ("name()", "renamed()")):
            self.assertFalse(compare(self.HEADER, self.HEADER.replace(before, after), self.SYMBOLS, self.SYMBOLS)["compatible"])

    def test_missing_export_fails_and_added_export_is_reported(self):
        self.assertFalse(compare(self.HEADER, self.HEADER, self.SYMBOLS, '_NativeCmpKit_init\n')["compatible"])
        result = compare(self.HEADER, self.HEADER, self.SYMBOLS, self.SYMBOLS + '_extra\n')
        self.assertTrue(result["compatible"])
        self.assertEqual(["_extra"], result["added_symbols"])

    def test_comments_or_preprocessor_cannot_hide_a_removed_declaration(self):
        declaration = self.HEADER.splitlines()[1]
        for replacement in ('/*\n' + declaration + '\n*/', '#if 0\n' + declaration + '\n#endif'):
            self.assertFalse(compare(self.HEADER, self.HEADER.replace(declaration, replacement), self.SYMBOLS, self.SYMBOLS)["compatible"])

    def test_reordered_header_fragments_require_review(self):
        lines = self.HEADER.splitlines()
        reordered = '\n'.join([lines[1], lines[0], lines[2]])
        self.assertFalse(compare(self.HEADER, reordered, self.SYMBOLS, self.SYMBOLS)["compatible"])

    def test_missing_or_unparsed_symbol_output_fails_closed(self):
        for text in ('', 'Undefined symbols for architecture arm64:', '00000000 T _symbol'):
            with self.assertRaises(ValueError): exported_symbols(text)


class AndroidMinSdkTest(unittest.TestCase):
    def test_actual_apk_badging_must_contain_one_exact_sdk23(self):
        require_min_sdk23("package: name='example'\nsdkVersion:'23'\ntargetSdkVersion:'37'\n")
        for text in ("", "sdkVersion:'24'", "sdkVersion:'22'", "sdkVersion:'23'\nsdkVersion:'23'"):
            with self.assertRaises(ValueError): require_min_sdk23(text)

    def test_isolated_build_reads_the_produced_apk_and_records_hash(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            repo = root / 'repo'; repo.mkdir()
            wrapper = root / 'gradlew'; wrapper.touch()
            aapt = root / 'aapt'; aapt.touch()
            scratch = root / 'isolated'
            def assemble(command, **kwargs):
                self.assertIn('assembleDebug', command)
                apk = scratch / 'build/outputs/apk/debug/nativecmpkit-min-sdk23-consumer-debug.apk'
                apk.parent.mkdir(parents=True); apk.write_bytes(b'test-only-apk')
            with patch('run_android_min_sdk23.subprocess.run', side_effect=assemble), patch(
                    'run_android_min_sdk23.subprocess.check_output', return_value="sdkVersion:'23'\n") as inspect:
                result = build(repository=repo, version='0.1.0-preview.1', scratch=scratch, gradlew=wrapper, aapt=aapt)
            self.assertEqual(23, result['min_sdk'])
            self.assertEqual('dump', inspect.call_args.args[0][1])
            self.assertEqual(64, len(result['apk_sha256']))
            self.assertTrue((scratch / 'min-sdk23-report.json').is_file())
            with self.assertRaises(ValueError):
                build(repository=repo, version='0.1.0-preview.1', scratch=scratch, gradlew=wrapper, aapt=aapt)

    def test_gradle_fixture_resolves_all_roots_and_forbids_source_substitution(self):
        source = Path(__file__).with_name('android-min-sdk23')
        build_source = (source / 'build.gradle.kts').read_text()
        settings = (source / 'settings.gradle.kts').read_text()
        modules = re.findall(r'"(nativecmpkit-[a-z-]+)"', build_source.split('val candidateModules = listOf(')[1].split(')')[0])
        manifest = json.loads((source.parents[2] / 'docs/migration/current-identity.json').read_text())
        self.assertEqual(23, len(modules))
        self.assertCountEqual([row['new_artifact'] for row in manifest['modules']], modules)
        self.assertIn('minSdk = 23', build_source)
        self.assertIn('Files.mismatch', build_source)
        self.assertIn('id !is ProjectComponentIdentifier', build_source)
        self.assertNotIn('includeBuild(', settings)
        self.assertIn('exclusiveContent', settings)
        self.assertNotIn('overrideLibrary', (source / 'src/main/AndroidManifest.xml').read_text())


class PublicationNoticePreparationTest(unittest.TestCase):
    def collect(self, metadata, caches, output, **kwargs):
        output.mkdir()
        (output / 'complete.txt').write_text(metadata.name)
        return {'packages': [1], 'complete_material_collection': True, 'gaps': []}

    def test_complete_two_module_collection_installed_before_gradle_staging(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            def run(command, **kwargs):
                if 'stageVerificationPublications' in command:
                    self.assertTrue(all((root / 'build/native-notices' / m / 'complete.txt').exists() for m in MODULES))
                from subprocess import CompletedProcess
                return CompletedProcess(command, 0)
            with patch('stage_verification_publications.subprocess.run', side_effect=run), patch(
                    'stage_verification_publications.collect', side_effect=self.collect):
                self.assertEqual(0, stage(root, [], 'desktop'))

    def test_second_module_gap_never_installs_partial_reports_or_stages(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            def collect(metadata, caches, output, **kwargs):
                if metadata.stem == MODULES[1]:
                    return {'packages': [], 'complete_material_collection': False, 'gaps': ['missing text']}
                return self.collect(metadata, caches, output, **kwargs)
            with patch('stage_verification_publications.subprocess.run') as run, patch(
                    'stage_verification_publications.collect', side_effect=collect):
                with self.assertRaises(InvalidArtifact): stage(root, [], 'desktop')
            self.assertEqual(2, run.call_count)  # metadata only; no Gradle
            self.assertFalse((root / 'build/native-notices').exists())
            self.assertTrue((root / 'build' / (MODULES[1] + '-notice-failure.json')).is_file())

    def test_existing_output_is_never_overwritten(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            output = root / 'build/native-notices'; output.mkdir(parents=True)
            with patch('stage_verification_publications.subprocess.run') as run:
                with self.assertRaises(InvalidArtifact): prepare(root, [])
            run.assert_not_called()


if __name__ == '__main__':
    unittest.main()

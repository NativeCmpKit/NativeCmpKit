"""Adversarial controller fixtures only; no JavaFX/native/consumer runtime evidence."""
from copy import deepcopy
import json
import os
from pathlib import Path
import sys
import tempfile
import time
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, patch

import webview_consumer as c


def resolution(host='linux-x64', mode='module'):
    target = c.MODULE + '-desktop'
    canonical = target + '-' + c.VERSION + '.jar'
    label = 'nativecmpkit-webview-desktop-' + c.VERSION + '.jar'
    directory = c.GROUP.replace('.', '/') + '/' + target + '/' + c.VERSION + '/'
    artifact, metadata = directory + canonical, directory + target + '-' + c.VERSION + '.module'
    staged = {artifact: {'bytes': 17, 'sha256': 'a' * 64}, metadata: {'bytes': 31, 'sha256': 'b' * 64}}
    rows = []
    for configuration in sorted(c.CLASSPATHS):
        filename = label if mode == 'module' else canonical
        rows.append({'configuration': configuration, 'group': c.GROUP, 'module': target, 'version': c.VERSION,
                     'file': filename, 'bytes': 17, 'sha256': 'a' * 64, 'declared_file_name': label, 'resolved_file_name': filename,
                     'declared_file_url': canonical, 'staged_file': artifact, 'metadata_file': metadata, 'metadata_sha256': 'b' * 64})
        for module in sorted(c.FX_MODULES):
            rows.append({'configuration': configuration, 'group': 'org.openjfx', 'module': 'javafx-' + module, 'version': '21.0.13',
                         'file': 'javafx-' + module + '-21.0.13-' + c.HOSTS[host][2] + '.jar', 'bytes': 23, 'sha256': 'c' * 64})
    document = {'schema_version': 2, 'scope': 'PARTIAL WebView desktop Maven consumer', 'candidate_group': c.GROUP,
                'candidate_version': c.VERSION, 'publication_roots_requested': [c.MODULE], 'metadata_mode': mode,
                'complete_23_root_KMP_matrix_requested': False, 'release_readiness_certified': False,
                'candidate_variants_resolved': [target], 'resolved_artifacts': rows}
    return document, staged


class WebViewConsumerControllerTests(unittest.TestCase):
    def test_all_five_hosts_and_both_metadata_modes_use_distinct_exact_runtime_classifiers(self):
        for host in c.HOSTS:
            for mode in c.MODES:
                with self.subTest(host=host, mode=mode):
                    document, staged = resolution(host, mode)
                    result = c.resolution_contract(document, staged, host, mode)
                    self.assertEqual(result['classpath_count'], 4)
                    self.assertEqual(result['native_classifier'], c.HOSTS[host][2])

    def test_finite_matrix_all_and_recovery_never_dispatch_unrelated_library_jobs(self):
        self.assertEqual({row['host'] for row in c.workflow_matrix('consumer-webview')['include']}, set(c.HOSTS))
        remaining = c.workflow_matrix('consumer-webview-remaining')['include']
        self.assertEqual(len(remaining), 4)
        self.assertEqual({row['host'] for row in remaining}, set(c.HOSTS) - {'linux-x64'})
        for host in c.HOSTS:
            rows = c.workflow_matrix('consumer-webview-' + host)['include']
            self.assertEqual(len(rows), 1)
            self.assertEqual(rows[0]['host'], host)
        self.assertEqual(c.workflow_matrix('core')['include'], [])
        self.assertEqual(c.workflow_matrix('consumer-webview-../windows')['include'], [])

    def test_foreign_host_classifier_is_rejected(self):
        document, staged = resolution()
        document['resolved_artifacts'][1]['file'] = 'javafx-base-21.0.13-win.jar'
        with self.assertRaises(c.EvidenceError):
            c.resolution_contract(document, staged, 'linux-x64', 'module')

    def test_source_built_javafx_requires_exact_artifact_bytes_without_stock_fallback(self):
        document, staged = resolution('macos-arm64', 'pom')
        runtime = {}
        javafx_rows = [row for row in document['resolved_artifacts'] if row['group'] == 'org.openjfx']
        for row in javafx_rows:
            row['version'] = c.OPENJFX_SOURCE_VERSION
            row['file'] = f"{row['module']}-{c.OPENJFX_SOURCE_VERSION}-mac-aarch64.jar"
            key = f"org/openjfx/{row['module']}/{row['version']}/{row['file']}"
            runtime[key] = {'bytes': row['bytes'], 'sha256': row['sha256']}
        result = c.resolution_contract(document, staged, 'macos-arm64', 'pom', runtime)
        self.assertEqual(result['native_classifier'], 'mac-aarch64')
        javafx_rows[0]['sha256'] = 'd' * 64
        with self.assertRaisesRegex(c.EvidenceError, 'bytes differ'):
            c.resolution_contract(document, staged, 'macos-arm64', 'pom', runtime)
        javafx_rows[0]['version'] = '21.0.13'
        with self.assertRaisesRegex(c.EvidenceError, 'Misaligned'):
            c.resolution_contract(document, staged, 'macos-arm64', 'pom', runtime)

    def test_missing_native_module_is_rejected_on_every_classpath(self):
        for configuration in c.CLASSPATHS:
            document, staged = resolution()
            document['resolved_artifacts'] = [row for row in document['resolved_artifacts']
                if not (row['configuration'] == configuration and row['module'] == 'javafx-web')]
            with self.subTest(configuration=configuration), self.assertRaises(c.EvidenceError):
                c.resolution_contract(document, staged, 'linux-x64', 'module')

    def test_generic_javafx_jars_never_replace_the_required_native_classifiers(self):
        document, staged = resolution()
        for row in document['resolved_artifacts']:
            if row['group'] == 'org.openjfx':
                row['file'] = row['module'] + '-21.0.13.jar'
        with self.assertRaises(c.EvidenceError):
            c.resolution_contract(document, staged, 'linux-x64', 'module')

    def test_duplicate_rows_original_group_and_unselected_candidate_are_rejected(self):
        original, staged = resolution()
        cases = [deepcopy(original) for _ in range(2)]
        cases[0]['resolved_artifacts'].append(deepcopy(cases[0]['resolved_artifacts'][0]))
        cases[1]['resolved_artifacts'][0]['module'] = 'nativecmpkit-io-desktop'
        for group in c.SUPERSEDED_GROUPS:
            modified = deepcopy(original)
            modified['resolved_artifacts'][0]['group'] = group
            cases.append(modified)
        for document in cases:
            with self.assertRaises(c.EvidenceError):
                c.resolution_contract(document, staged, 'linux-x64', 'module')

    def test_candidate_bytes_metadata_hash_and_display_maven_names_are_bound(self):
        original, staged = resolution()
        changes = {'sha256': 'd' * 64, 'bytes': 19, 'metadata_sha256': 'e' * 64,
                   'declared_file_url': 'elsewhere.jar', 'declared_file_name': 'arbitrary.jar', 'resolved_file_name': 'loose-classes'}
        for key, value in changes.items():
            document = deepcopy(original)
            document['resolved_artifacts'][0][key] = value
            with self.subTest(key=key), self.assertRaises(c.EvidenceError):
                c.resolution_contract(document, staged, 'linux-x64', 'module')

    def test_pom_receipt_cannot_pass_as_module_receipt_when_labels_are_identical(self):
        document, staged = resolution(mode='pom')
        with self.assertRaisesRegex(c.EvidenceError, 'scope/identity mismatch'):
            c.resolution_contract(document, staged, 'linux-x64', 'module')

    def test_partial_resolution_cannot_claim_full_matrix_or_release_readiness(self):
        for key in ('complete_23_root_KMP_matrix_requested', 'release_readiness_certified'):
            document, staged = resolution()
            document[key] = True
            with self.subTest(key=key), self.assertRaises(c.EvidenceError):
                c.resolution_contract(document, staged, 'linux-x64', 'module')

    def test_json_duplicates_nonfinite_links_and_unbounded_inputs_are_rejected(self):
        with tempfile.TemporaryDirectory() as temporary:
            path = Path(temporary) / 'receipt.json'
            for payload in ('{"key":1,"key":2}', '{"x":NaN}'):
                path.write_text(payload)
                with self.assertRaises(c.EvidenceError):
                    c.read_json(path)
            linked = Path(temporary) / 'linked.json'
            linked.symlink_to(path)
            with self.assertRaises(c.EvidenceError):
                c.read_json(linked)
            with path.open('wb') as stream:
                stream.truncate(16 * 1024**2 + 1)
            with self.assertRaises(c.EvidenceError):
                c.read_json(path)

    def test_stale_repository_and_foreign_coordinates_are_not_mutated(self):
        with tempfile.TemporaryDirectory() as temporary:
            repository = Path(temporary)
            foreign = repository / 'com/foreign/module/1/payload.jar'
            foreign.parent.mkdir(parents=True)
            foreign.write_bytes(b'preserved')
            with self.assertRaises(c.EvidenceError):
                c.staged_inputs(repository)
            self.assertEqual(foreign.read_bytes(), b'preserved')

    def test_generated_selectors_reject_javafx_in_both_pom_and_module(self):
        with tempfile.TemporaryDirectory() as temporary:
            repository = Path(temporary)
            for module in c.COORDINATES:
                directory = repository / c.GROUP.replace('.', '/') / module / c.VERSION
                directory.mkdir(parents=True)
                (directory / (module + '-' + c.VERSION + '.pom')).write_text(
                    '<project xmlns="http://maven.apache.org/POM/4.0.0"><dependencies/></project>')
                (directory / (module + '-' + c.VERSION + '.module')).write_text(json.dumps({'variants': [{'name': 'api', 'dependencies': []}]}))
            self.assertEqual(len(c.selectors(repository)), 4)
            directory = repository / c.GROUP.replace('.', '/') / c.MODULE / c.VERSION
            path = directory / (c.MODULE + '-' + c.VERSION + '.module')
            path.write_text(json.dumps({'variants': [{'name': 'api', 'dependencies': [{'group': 'org.openjfx', 'module': 'javafx-web'}]}]}))
            with self.assertRaises(c.EvidenceError):
                c.selectors(repository)
            path.write_text(json.dumps({'variants': [{'name': 'api', 'dependencies': []}]}))
            (directory / (c.MODULE + '-' + c.VERSION + '.pom')).write_text(
                '<project xmlns="http://maven.apache.org/POM/4.0.0"><dependencies><dependency><groupId>org.openjfx</groupId></dependency></dependencies></project>')
            with self.assertRaises(c.EvidenceError):
                c.selectors(repository)

    def test_fresh_xml_requires_both_actual_methods_and_no_skip_failure_duplicate_or_extra(self):
        for mutation in ('valid', 'missing', 'extra', 'duplicate', 'skipped', 'failure'):
            with tempfile.TemporaryDirectory() as temporary:
                consumer, output = Path(temporary) / 'consumer', Path(temporary) / 'evidence'
                directory = consumer / 'build/test-results/test'
                directory.mkdir(parents=True)
                output.mkdir()
                log = output / 'consumer.log'
                log.write_text('NATIVECMPKIT_WEBVIEW_CONSUMER_TEST task=:test gradle=9.7.1 java=17 mode=module\n')
                methods = sorted(c.METHODS)
                if mutation == 'missing': methods.pop()
                if mutation == 'extra': methods.append('notReviewed')
                if mutation == 'duplicate': methods.append(methods[0])
                status = {'skipped': '<skipped/>', 'failure': '<failure/>'}.get(mutation, '')
                cases = ''.join(f'<testcase classname="{c.CLASS}" name="{name}">{status}</testcase>' for name in methods)
                start = time.time_ns()
                (directory / ('TEST-' + c.CLASS + '.xml')).write_text('<testsuite>' + cases + '</testsuite>')
                end = time.time_ns()
                with self.subTest(mutation=mutation):
                    if mutation == 'valid':
                        self.assertEqual(c.fresh_tests(consumer, output, 'module', start, end, log)['totals']['passed'], 2)
                    else:
                        with self.assertRaises(ValueError):
                            c.fresh_tests(consumer, output, 'module', start, end, log)
                    self.assertTrue(list((output / 'module/junit').glob('TEST-*.xml')), 'Preserve original XML even when duplicate identities are rejected')
                    if mutation != 'duplicate':
                        self.assertTrue((output / 'module/test-outcomes.json').is_file(), 'Preserve actual observed failures')

    def test_consumer_commands_are_local_exact_and_never_select_publication_tasks(self):
        producer = c.commands(c.ROOT, None, host='linux-x64')
        self.assertIn('--stacktrace', producer, 'Expose an actual producer failure location without exporting the full log')
        self.assertEqual([
            ':nativecmpkit-webview:publishKotlinMultiplatformPublicationToNativecmpkitVerificationRepository',
            ':nativecmpkit-webview:publishDesktopPublicationToNativecmpkitVerificationRepository',
        ], [value for value in producer if value.startswith(':')])
        self.assertIn('-PnativecmpkitVerification=true', producer)
        self.assertIn('-PnativecmpkitVerificationTargets=desktop', producer)
        self.assertFalse(any('allowPublishing' in value or 'MavenCentral' in value for value in producer))
        opt_in = '-Pkotlin.internal.mpp.allowMultiplatformPublicationsOnUnsupportedHost=true'
        for host in c.HOSTS:
            with self.subTest(host=host):
                self.assertEqual(int(host == 'linux-arm64'), c.commands(c.ROOT, None, host=host).count(opt_in))
        for mode in c.MODES:
            child = c.commands(c.ROOT, c.ROOT / 'build/ci-webview-consumer/fixture', mode)
            self.assertIn('-PnativecmpkitMetadataMode=' + mode, child)
            self.assertIn('test', child)
            self.assertFalse(any('allowPublishing' in value or value.startswith('publish') for value in child))
            self.assertNotIn(opt_in, child)
        with self.assertRaises(c.EvidenceError):
            c.commands(c.ROOT, c.ROOT / 'fixture', 'pom,arbitrary')

    def test_stage_only_requires_both_publication_markers_and_does_not_execute_consumers(self):
        revision = 'a' * 40
        runtime = {'source_revision': revision, 'host': {'system': 'Linux'}}
        package = Mock()
        package.run.return_value = {
            'success': True, 'modules': [c.MODULE], 'targets': ['metadata', 'desktop'],
            'release_readiness_certified': False,
        }
        artifact_verifier = SimpleNamespace(ArtifactVerifier=Mock(return_value=package))
        tasks = [f':nativecmpkit-webview:publish{name}PublicationToNativecmpkitVerificationRepository'
                 for name in ('Desktop', 'KotlinMultiplatform')]

        def execute(root, command, log, *_args, **_kwargs):
            self.assertEqual(c.commands(root, None, host='linux-arm64'), command)
            text = ''.join(f'NATIVECMPKIT_WEBVIEW_STAGE task={task} group={c.GROUP} version={c.VERSION}\n'
                           for task in markers)
            log.write_text(text, encoding='utf-8')
            return {'exit_code': 0}

        for markers in (tasks, tasks[:1]):
            with (
                self.subTest(publications=len(markers)), tempfile.TemporaryDirectory() as directory,
                patch.object(c.lt, 'git_revision', return_value=revision),
                patch.object(c.shutil, 'disk_usage', return_value=SimpleNamespace(free=10 * 1024**3)),
                patch.object(c.runtime_context, 'capture', return_value=runtime),
                patch.object(c, 'inputs', return_value={'held': 'b' * 64}),
                patch.object(c, 'cache_state', return_value={'candidate_group_absent': True}),
                patch.object(c, 'environment', return_value={}),
                patch.object(c.lt, 'execute', side_effect=execute) as runner,
                patch.object(c.daemon_jvm, 'observation', return_value={}),
                patch.object(c, 'staged_inputs', return_value={'verified-staged-input': 'c' * 64}),
                patch.object(c, 'selectors', return_value={}),
                patch.dict(sys.modules, {'verify_artifacts': artifact_verifier}),
                patch.object(sys, 'path', sys.path[:]),
            ):
                result = c.run(Path(directory), 'build/ci-webview-consumer/staging', 'linux-arm64', stage_only=True)
                runner.assert_called_once()
                self.assertEqual(len(markers) == 2, result['passed'])
                self.assertEqual([], result['metadata_modes_requested'])
                self.assertEqual({}, result['modes'])
                if result['passed']:
                    self.assertEqual(tasks, result['actual_publication_tasks'])
                else:
                    self.assertIn('Exactly two actual WebView staging task markers required', result['error']['contract'])

    def test_fixture_uses_public_composable_attached_native_panel_and_strict_pom_mode(self):
        source = (c.ROOT / c.FIXTURE / c.FILES[-1]).read_text()
        self.assertIn('WebView(state,', source)
        self.assertIn('actualPanel.scene', source)
        self.assertNotIn('DesktopWebViewOwner', source)
        self.assertNotIn('Assume', source)
        settings = (c.ROOT / c.FIXTURE / 'settings.gradle.kts').read_text()
        self.assertIn('ignoreGradleMetadataRedirection()', settings)
        self.assertNotIn('includeBuild', settings)
        self.assertNotIn('mavenLocal', settings)

    def test_workflow_is_read_only_and_never_caches_consumers_or_uploads_packages(self):
        workflow = (c.ROOT / '.github/workflows/gradle.yml').read_text()
        job = workflow.split('\n  webview-consumer:\n', 1)[1].split('\n  consumer-core-io:\n', 1)[0]
        self.assertIn("    needs: tooling\n"
                      "    if: needs.tooling.outputs.webviews == 'true' && "
                      "(github.ref == 'refs/heads/development/preview-hardening' || github.ref == 'refs/heads/main')\n", job)
        self.assertIn('max-parallel: 2', job)
        self.assertIn('persist-credentials: false', job)
        self.assertIn('contents: read', workflow)
        cache = job.split('Exact producer dependencies only', 1)[1].split('- name:', 1)[0]
        self.assertNotIn('restore-keys:', cache)
        self.assertNotIn('independent-consumer', cache)
        upload = job.split('Keep bounded JSON', 1)[1]
        for forbidden in ('*.log', '.jar', '.aar', '.apk', 'verification-repo', 'independent-consumer/**'):
            self.assertNotIn(forbidden, upload)

    def test_explicit_jdk_launcher_uses_java_exe_on_windows_without_inheriting_credentials(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            for system, executable in (('Windows', 'java.exe'), ('Linux', 'java'), ('Darwin', 'java')):
                with self.subTest(system=system):
                    jdk = root / system / 'jdk'
                    (jdk / 'bin').mkdir(parents=True)
                    (jdk / 'bin' / executable).write_bytes(b'inert launcher selection only; never executed')
                    output = root / system / 'output'
                    with patch.object(c.platform, 'system', return_value=system), patch.dict(os.environ,
                            {'JAVA_HOME': str(jdk), 'PATH': os.defpath, 'GITHUB_TOKEN': 'synthetic-do-not-inherit'}, clear=True):
                        environment = c.environment(root, output)
                        self.assertEqual(str(jdk), environment['JAVA_HOME'])
                        self.assertNotIn('GITHUB_TOKEN', environment)
                        self.assertTrue((output / 'producer-private/home').is_dir())

    def test_public_failure_diagnostics_keep_exact_compiler_causes_not_unrelated_output(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            output = root / 'build/ci-webview-consumer/fixture'
            output.mkdir(parents=True)
            payload = 'unrelated application output\ne: public.kt:7: Missing symbol\n* What went wrong:\n> Could not resolve fixture\n> password=synthetic\n\n* Try:\n'
            (output / 'producer.log').write_text(payload)
            observed = c.diagnostics(root, output)
            self.assertFalse(observed['test_success_inferred'])
            self.assertFalse(observed['full_logs_uploaded'])
            text = json.dumps(observed)
            self.assertIn('public.kt:7: Missing symbol', text)
            self.assertIn('Could not resolve fixture', text)
            self.assertNotIn('unrelated application output', text)
            self.assertNotIn('password=synthetic', text)
            self.assertIn('omitted credential-related', text)
            self.assertEqual(payload, (output / 'producer.log').read_text())

    def test_failure_diagnostics_reject_foreign_or_shared_logs_and_bound_input(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            output = root / 'build/ci-webview-consumer/fixture'
            output.mkdir(parents=True)
            path = output / 'producer.log'
            with path.open('wb') as stream:
                stream.truncate(c.failure_diagnostics.MAX_LOG_BYTES + 1)
            observed = c.diagnostics(root, output)
            self.assertFalse(observed['logs'][0]['inspected'])
            self.assertNotIn('excerpts', observed['logs'][0])
            for foreign in (root, root / 'build/ci-webview-consumer'):
                with self.assertRaises(c.EvidenceError):
                    c.diagnostics(root, foreign)
            linked = output / 'other.log'
            os.link(path, linked)
            with self.assertRaises(c.EvidenceError):
                c.diagnostics(root, output)



class CacheScandirBoundTests(unittest.TestCase):
    """Tooling-only bounded cache observations; no dependency/native acceptance."""

    def setUp(self):
        temporary = tempfile.TemporaryDirectory(prefix="nativecmpkit-cache-scandir-tooling-")
        self.addCleanup(temporary.cleanup)
        self.root = Path(temporary.name)
        self.cache = self.root / (c.CACHE + '/caches/modules-2')
        self.cache.mkdir(parents=True)

    def observe(self):
        return c.cache_state(self.root)

    def held_file(self, path):
        fields = ("st_dev", "st_ino", "st_mode", "st_nlink", "st_size", "st_mtime_ns", "st_ctime_ns")
        before = path.stat()
        payload = path.read_bytes()
        after = path.stat()
        identity = lambda info: tuple(getattr(info, field) for field in fields)
        self.assertEqual(identity(before), identity(after))
        return payload, identity(after)

    def test_cache_inventory_consumes_at_most_257_entries_and_closes_each_context(self):
        for total in (0, 256, 257, 1000000):
            with self.subTest(total=total):
                consumed = []

                def entries():
                    for number in range(total):
                        self.assertLess(len(consumed), 257, "Enumeration exceeded the refusal sentinel")
                        consumed.append(number)
                        yield Path("ordinary-" + str(number))

                with patch.object(c.os, "scandir") as scan, \
                        patch.object(Path, "iterdir", side_effect=AssertionError("Eager Path.iterdir is forbidden")), \
                        patch.object(c.os, "listdir", side_effect=AssertionError("Eager os.listdir is forbidden")):
                    context = scan.return_value
                    context.__enter__.return_value = entries()
                    context.__exit__.return_value = False
                    if total > 256:
                        with self.assertRaises(ValueError):
                            self.observe()
                    else:
                        self.assertTrue(self.observe()['candidate_group_absent'])
                    scan.assert_called_once_with(self.cache)
                    context.__enter__.assert_called_once_with()
                    self.assertEqual(1, context.__exit__.call_count)
                self.assertEqual(min(total, 257), len(consumed))

    def test_cache_scan_error_closes_context_without_mutating_foreign_data(self):
        foreign = self.cache / "ordinary" / "foreign.bin"
        foreign.parent.mkdir()
        foreign.write_bytes(b"synthetic-foreign-cache-data-not-trusted")
        held = self.held_file(foreign)
        fault = OSError("synthetic-scandir-interruption")

        def interrupted_entries():
            yield Path("ordinary")
            raise fault

        with patch.object(c.os, "scandir") as scan, \
                patch.object(Path, "iterdir", side_effect=AssertionError("Eager Path.iterdir is forbidden")), \
                patch.object(c.os, "listdir", side_effect=AssertionError("Eager os.listdir is forbidden")):
            context = scan.return_value
            context.__enter__.return_value = interrupted_entries()
            context.__exit__.return_value = False
            with self.assertRaises(OSError) as caught:
                self.observe()
            self.assertIs(fault, caught.exception)
            scan.assert_called_once_with(self.cache)
            context.__enter__.assert_called_once_with()
            self.assertEqual(1, context.__exit__.call_count)
            self.assertEqual((OSError, fault), context.__exit__.call_args.args[:2])
        self.assertEqual(held, self.held_file(foreign))

    def test_real_scandir_preserves_candidate_predicates_and_foreign_data_at_refusal(self):
        foreign = self.cache / "files-2.1" / "org.example" / "inert" / "foreign.bin"
        foreign.parent.mkdir(parents=True)
        foreign.write_bytes(b"synthetic-registry-cache-data-not-an-admission")
        held = self.held_file(foreign)
        original_scandir = c.os.scandir
        handles = []

        def recorded_scandir(path):
            self.assertEqual(self.cache, Path(path))
            handle = original_scandir(path)
            handles.append(handle)
            return handle

        candidates = []
        with patch.object(c.os, "scandir", side_effect=recorded_scandir), \
                patch.object(Path, "iterdir", side_effect=AssertionError("Eager Path.iterdir is forbidden")), \
                patch.object(c.os, "listdir", side_effect=AssertionError("Eager os.listdir is forbidden")):
            self.assertTrue(self.observe()['candidate_group_absent'])
            for layout in ("files-2.1", "metadata-2.108/descriptors", "metadata-2.999/descriptors"):
                candidate = self.cache / layout / c.GROUP / "candidate" / "module.bin"
                candidate.parent.mkdir(parents=True, exist_ok=True)
                candidate.write_bytes(b"synthetic-candidate-cache-data")
                candidates.append((candidate, self.held_file(candidate)))
                self.assertFalse(self.observe()['candidate_group_absent'])
            # Three real layout directories plus 255 ordinary entries leaves one
            # unconsumed entry at the 257 sentinel, so post-refusal next() proves
            # the real scandir handle was closed, not merely exhausted.
            for number in range(255):
                (self.cache / ("ordinary-" + str(number))).mkdir()
            with self.assertRaises(ValueError) as refused:
                self.observe()
            self.assertIn("inventory", str(refused.exception).lower())
        self.assertEqual(5, len(handles))
        for handle in handles:
            with self.assertRaises(StopIteration):
                next(handle)
        self.assertEqual(held, self.held_file(foreign))
        for candidate, expected in candidates:
            self.assertEqual(expected, self.held_file(candidate))


if __name__ == '__main__':
    unittest.main()

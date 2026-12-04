import hashlib
import io
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
import tarfile
import subprocess

import distribution_packager as dist
import distribution_consumer as consumer
import fallback_repository as fx
from restore_source_checkout import restore


class DistributionTest(unittest.TestCase):
    def setUp(self):
        case = TemporaryDirectory()
        self.addCleanup(case.cleanup)
        self.root = Path(case.name).resolve()
        self.expected = fx.all_pins()
        self.repo = self.root / "repo"
        for name in self.expected:
            file = self.repo / name
            file.parent.mkdir(parents=True, exist_ok=True)
            if name.endswith('.pom'):
                file.write_bytes(fx.pom(file.parents[1].name.removeprefix('javafx-')))
            elif name.endswith('.jar'):
                file.write_bytes(fx.EMPTY_JAR)
            else:
                file.write_bytes(name.encode())
            self.expected[name] = fx.sha256(file)

        for module in fx.CONSUMER_MODULES:
            folder = self.repo / f"legal/javafx.{module}"
            relative = fx.maven_path(module, "-notices.zip")
            file = self.repo / relative
            file.write_bytes(fx.notices_zip(module, {p.name: p.read_bytes() for p in folder.iterdir()}))
            self.expected[relative] = fx.sha256(file)

    def pins(self, classifier):
        original = fx.pins(classifier)
        return {name: self.expected[name] for name in original}

    def test_combine_all_five_hosts_and_reject_missing_or_changed_classifiers(self):
        selected = {host: self.pins(host) for host in dist.HOSTS}
        with patch.object(fx, 'pins', side_effect=selected.__getitem__):
            self.assertEqual(fx.verify(self.repo, 'linux'), self.expected)
            dest = self.root / 'combined'
            dist.combine([self.repo] * 5, dest)
            self.assertEqual(fx.verify(dest, 'win'), self.expected)
            (dest / fx.maven_path('web', '-mac.jar')).write_bytes(b'tamper')
            with self.assertRaisesRegex(ValueError, 'changed fallback input'):
                fx.verify(dest, 'linux')
            (dest / fx.maven_path('web', '-mac.jar')).unlink()
            with self.assertRaisesRegex(ValueError, 'incomplete'):
                fx.verify(dest, 'linux')

    def test_stock_and_extra_metadata_are_rejected(self):
        selected = {host: self.pins(host) for host in dist.HOSTS}
        (self.repo / 'stock.jar').write_bytes(b'stock')
        with patch.object(fx, 'pins', side_effect=selected.__getitem__):
            with self.assertRaisesRegex(ValueError, 'Unexpected artifacts'):
                fx.verify(self.repo, 'linux')

    def test_symlinked_binary_is_rejected(self):
        selected = {host: self.pins(host) for host in dist.HOSTS}
        file = self.repo / fx.maven_path('base', '-linux.jar')
        target = self.root / 'target'
        target.write_bytes(file.read_bytes())
        file.unlink()
        file.symlink_to(target)
        with patch.object(fx, 'pins', side_effect=selected.__getitem__):
            with self.assertRaisesRegex(ValueError, 'linked'):
                fx.verify(self.repo, 'linux')

    def test_archive_is_reproducible_and_rejects_traversal(self):
        source = self.root / 'a'
        source.write_bytes(b'payload')
        first, second = self.root / '1.tgz', self.root / '2.tgz'
        dist.archive_files(first, {'x/a': source})
        dist.archive_files(second, {'x/a': source})
        self.assertEqual(first.read_bytes(), second.read_bytes())
        with self.assertRaisesRegex(ValueError, 'Unsafe archive'):
            dist.archive_files(self.root / 'bad.tgz', {'../a': source})

    def test_provenance_binds_patches_outputs_lock_and_all_five_receipts(self):
        value = dist.provenance(fx.all_pins())
        self.assertEqual(len(value['subject']), 82)
        self.assertEqual(len(value['nativecmpkitEvidence']['historicalReceipts']), 5)
        materials = value['predicate']['buildDefinition']['resolvedDependencies']
        self.assertEqual(materials[0]['digest']['gitCommit'], '5497f2f46abff58bea405b310fb6c9670686709e')
        self.assertIn({'uri': 'source-sdk-lock.json', 'digest': {'sha256': fx.sha256(dist.LOCK)}}, materials)
        self.assertFalse(value['predicate']['buildDefinition']['internalParameters']['signed'])

    def test_sbom_contains_all_thirty_artifacts_and_no_invented_native_versions(self):
        value = dist.sbom(fx.all_pins())
        components = value['components']
        self.assertEqual(sum(c['bom-ref'].startswith('pkg:') for c in components), 30)
        self.assertEqual(len(components), 43)
        self.assertEqual(value['compositions'][0]['aggregate'], 'incomplete')
        self.assertNotIn('version', next(c for c in components if c['name'] == 'FreeType'))
        refs = {value['metadata']['component']['bom-ref']} | {c['bom-ref'] for c in components}
        for dep in value['dependencies']:
            self.assertTrue(set(dep['dependsOn']) <= refs)

    def test_checked_in_manifests_match_reviewed_inputs(self):
        directory = dist.HERE / 'distribution-manifests'
        self.assertEqual(json.loads((directory / 'sbom.cdx.json').read_text()), dist.sbom(fx.all_pins()))
        self.assertEqual(json.loads((directory / 'provenance.intoto.json').read_text()), dist.provenance(fx.all_pins()))

    def test_mock_https_fetch_uses_pins_and_rejects_tamper(self):
        selected = {host: self.pins(host) for host in dist.HOSTS}
        base = 'https://maven.example.test/'
        class Response(io.BytesIO):
            status = 200
        class Opener:
            def open(inner, request, timeout):
                response = Response((self.repo / request.full_url.removeprefix(base)).read_bytes())
                response.url = request.full_url
                return response
        with patch.object(fx, 'pins', side_effect=selected.__getitem__):
            fx.fetch(self.root / 'remote', base, 'all', opener=Opener())
            self.assertEqual(fx.verify(self.root / 'remote', 'linux'), self.expected)
            (self.repo / fx.maven_path('web', '-linux.jar')).write_bytes(b'tampered')
            with self.assertRaisesRegex(ValueError, 'changed fallback input'):
                fx.fetch(self.root / 'bad', base, 'all', opener=Opener())
            self.assertFalse((self.root / 'bad').exists())

    def test_remote_urls_reject_credentials_insecure_transport_and_redirects(self):
        for url in ('http://example.com', 'file:/tmp/repo', 'https://u:p@example.com', 'https://example.com/?x=1'):
            with self.subTest(url=url), self.assertRaises(ValueError):
                fx.repository_url(url)
        with self.assertRaisesRegex(ValueError, 'redirects'):
            fx.NoRedirect().redirect_request(None, None, 302, '', {}, 'http://example.com')

    def test_consumer_verifies_actual_resolved_bytes_and_all_six_modules(self):
        output = self.root / 'consumer'
        consumer.prepare(output, 'linux')
        jars = [self.repo / fx.maven_path(m, '-linux.jar') for m in fx.CONSUMER_MODULES]
        (output / 'resolved.txt').write_text('\n'.join(str(p) for p in jars))
        selected = self.pins('linux')
        with patch.object(fx, 'pins', return_value=selected):
            self.assertEqual(consumer.verify_classpath(output, 'linux'), 6)
            jars[0].write_bytes(b'tamper')
            with self.assertRaisesRegex(ValueError, 'SHA-256 differs'):
                consumer.verify_classpath(output, 'linux')
            (output / 'resolved.txt').write_text('\n'.join(str(p) for p in jars[1:]))
            with self.assertRaisesRegex(ValueError, 'Stock, missing'):
                consumer.verify_classpath(output, 'linux')

    def test_git_archive_verification_detects_source_blob_tampering(self):
        source = self.root / 'source'
        source.mkdir()
        subprocess.run(['git', 'init', '-q', str(source)], check=True)
        (source / 'file').write_bytes(b'original')
        subprocess.run(['git', '-C', str(source), 'add', 'file'], check=True)
        tree = subprocess.check_output(['git', '-C', str(source), 'write-tree']).decode().strip()
        rows = subprocess.check_output(['git', '-C', str(source), 'ls-tree', '-r', tree])
        raw = subprocess.check_output(['git', '-C', str(source), 'archive', '--format=tar', '--prefix=openjfx/', tree])
        dist.verify_upstream_tar(io.BytesIO(raw), rows, tree)
        with self.assertRaisesRegex(ValueError, 'blob differs'):
            dist.verify_upstream_tar(io.BytesIO(raw.replace(b'original', b'tampered')), rows, tree)
        with self.assertRaisesRegex(ValueError, 'tree identity'):
            dist.verify_upstream_tar(io.BytesIO(raw), rows, '0' * 40)

    def test_corresponding_source_roundtrip_is_reproducible_and_tamper_evident(self):
        source = self.root / 'source-roundtrip'
        source.mkdir()
        subprocess.run(['git', 'init', '-q', str(source)], check=True)
        for module in ('web', 'media'):
            file = source / f'modules/javafx.{module}/src/main/native/file.c'
            file.parent.mkdir(parents=True)
            file.write_bytes(b'fixture source')
        subprocess.run(['git', '-C', str(source), 'add', '.'], check=True)
        subprocess.run(['git', '-C', str(source), '-c', 'user.name=Fixture', '-c', 'user.email=fixture@example.test',
                        'commit', '-qm', 'fixture'], check=True)
        revision = subprocess.check_output(['git', '-C', str(source), 'rev-parse', 'HEAD']).decode().strip()
        tree = subprocess.check_output(['git', '-C', str(source), 'rev-parse', 'HEAD^{tree}']).decode().strip()
        lock = json.loads(dist.LOCK.read_text())
        subprocess.run(['git', '-C', str(source), '-c', 'user.name=Fixture', '-c', 'user.email=fixture@example.test',
                        'tag', '-a', 'fixture', '-m', 'fixture'], check=True)
        tag = subprocess.check_output(['git', '-C', str(source), 'rev-parse', 'refs/tags/fixture']).decode().strip()
        lock.update(revision=revision, tree=tree, tag='fixture', tag_object=tag, materials=[])
        lockfile = self.root / 'fixture-lock.json'
        lockfile.write_text(json.dumps(lock))
        with patch.object(dist, 'LOCK', lockfile):
            one, two = self.root / 'one', self.root / 'two'
            dist.corresponding_source(source, self.root, one)
            dist.corresponding_source(source, self.root, two)
            self.assertEqual(dist.verify_source_bundle(one), dist.verify_source_bundle(two))
            self.assertEqual((one / 'corresponding-source.tar.gz').read_bytes(), (two / 'corresponding-source.tar.gz').read_bytes())
            unpacked = self.root / 'unpacked'
            with tarfile.open(one / 'corresponding-source.tar.gz') as archive:
                archive.extractall(unpacked, filter='data')
            checkout = restore(unpacked, self.root / 'restored')
            self.assertEqual(subprocess.check_output(['git', '-C', str(checkout), 'rev-parse', 'HEAD']).decode().strip(), revision)
            selected = {host: self.pins(host) for host in dist.HOSTS}
            receipts = self.root / 'receipts'
            receipts.mkdir()
            pins = {}
            for host in dist.HOSTS:
                file = receipts / (host + '.zip')
                file.write_bytes(b'fixture receipt')
                pins[host] = (1, 2, 3, fx.sha256(file))
            with patch.object(fx, 'pins', side_effect=selected.__getitem__), patch.object(dist, 'RECEIPTS', pins):
                artifact = self.root / 'distribution.tgz'
                dist.bundle(self.repo, one, receipts, artifact)
                self.assertGreater(dist.verify_bundle(artifact), 82)
                # A changed source archive is rejected even if outer files still exist.
                source_receipt = one / 'source-artifact.json'
                source_receipt.write_text('{"name":"corresponding-source.tar.gz","sha256":"wrong"}')
                with self.assertRaisesRegex(ValueError, 'Source artifact SHA-256 mismatch'):
                    dist.bundle(self.repo, one, receipts, self.root / 'bad.tgz')
            manifest = json.loads((one / 'corresponding-source.json').read_text())
            manifest['files']['upstream/openjfx.tar'] = '0' * 64
            (one / 'corresponding-source.json').write_text(json.dumps(manifest))
            with self.assertRaises(ValueError):
                dist.verify_source_bundle(one)

    def test_release_bundle_refuses_a_single_host_stage(self):
        selected = self.pins('linux')
        stage = self.root / 'single'
        for name in selected:
            path = stage / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes((self.repo / name).read_bytes())
        with patch.object(fx, 'verify', return_value=selected):
            with self.assertRaisesRegex(ValueError, 'five classifiers'):
                dist.bundle(stage, self.root / 'absent-source', self.root / 'receipts', self.root / 'bundle.tgz')


if __name__ == '__main__':
    unittest.main()

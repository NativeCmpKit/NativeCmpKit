#!/usr/bin/env python3
"""Hosted post-build packaging; retain evidence on mismatch, never rewrite approved pins."""
import argparse
import json
import os
from pathlib import Path
import subprocess

import distribution_packager as dist
import fallback_repository as fx
from probe_runner import need


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--source', type=Path, required=True)
    parser.add_argument('--evidence', type=Path, required=True)
    parser.add_argument('--classifier', choices=dist.HOSTS, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    source = args.source.absolute()
    evidence = args.evidence.absolute()
    output = args.output.absolute()
    need(not output.exists(), 'Use new distribution output')
    output.mkdir(parents=True)
    source_materials = output / 'source-materials'
    source_materials.mkdir()
    lock = json.loads(dist.LOCK.read_text())
    for row in lock['materials']:
        if not row['file'].startswith(('v9.', 'v11.', 'v12.', 'ffmpeg-', 'icu4c-77_1-src')):
            continue
        target = source_materials / row['file']
        subprocess.run(['curl', '--fail', '--silent', '--show-error', '--location', '--proto', '=https',
                        '--proto-redir', '=https', '--max-time', '180', '--max-filesize', str(row['bytes']),
                        '--output', str(target), row['url']], check=True, timeout=190)
        fx.checked_file(source_materials, row['file'], row['sha256'])
    dist.corresponding_source(source, source_materials, output / 'source')
    dist.verify_source_bundle(output / 'source')
    dist.dump(output / 'sbom.cdx.json', dist.sbom(fx.all_pins()))
    dist.dump(output / 'provenance.intoto.json', dist.provenance(fx.all_pins(),
              json.loads((output / 'source/source-artifact.json').read_text())))
    dist.dump(output / 'current-build.json', {
        'run': os.environ.get('GITHUB_RUN_ID'), 'attempt': os.environ.get('GITHUB_RUN_ATTEMPT'),
        'workflow_job': os.environ.get('GITHUB_JOB'), 'revision': os.environ.get('GITHUB_SHA'),
        'classifier': args.classifier, 'publication': 'DEFERRED',
        'new_binary_pins': 'unapproved until exact comparison succeeds',
        'observed_jars': json.loads((evidence / 'javafx-consumer-jars.json').read_text()),
    })
    # Intentionally fails if a repeat build differs. Raw SDK/consumer JARs are
    # retained by the workflow for review even on this failure, never relabeled.
    fx.stage(output / 'repository', evidence / 'javafx-maven', source / 'build/sdk/legal', args.classifier)
    dist.dump(output / 'stage-verified.json', {'classifier': args.classifier, 'sha256': fx.verify(output / 'repository', args.classifier)})


if __name__ == '__main__':
    main()

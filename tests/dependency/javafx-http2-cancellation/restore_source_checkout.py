#!/usr/bin/env python3
"""Restore the pinned shallow source Git checkout offline from corresponding source."""
import argparse
import json
from pathlib import Path
import subprocess
import tarfile

from distribution_packager import git_object, source_tree, verify_upstream_tar
from probe_runner import need


def restore(bundle_root, output):
    lock = json.loads((bundle_root / 'tests/dependency/javafx-http2-cancellation/source-sdk-lock.json').read_text())
    upstream = bundle_root / 'upstream'
    rows = (upstream / 'source-tree.tsv').read_bytes()
    with (upstream / 'openjfx.tar').open('rb') as stream:
        verify_upstream_tar(stream, rows, lock['tree'])
    commit = (upstream / 'commit.raw').read_bytes()
    tag = (upstream / 'tag.raw').read_bytes()
    need(git_object('commit', commit) == lock['revision'] and git_object('tag', tag) == lock['tag_object'],
         'Unpinned Git metadata')
    need(not output.exists(), 'Use a new checkout destination')
    output.mkdir(parents=True)
    with tarfile.open(upstream / 'openjfx.tar') as archive:
        archive.extractall(output, filter='data')
    checkout = output / 'openjfx'
    def git(*args, data=None):
        return subprocess.check_output(['git', '-C', str(checkout), *args], input=data)
    git('init', '-q')
    git('config', 'core.autocrlf', 'false')
    git('add', '--force', '--all')
    _, entries = source_tree(rows)
    for name, (mode, _) in entries.items():
        if mode == '100755':
            git('update-index', '--chmod=+x', '--', name)
    need(git('write-tree').decode().strip() == lock['tree'], 'Restored source tree differs')
    need(git('hash-object', '-t', 'commit', '-w', '--stdin', data=commit).decode().strip() == lock['revision'], 'Commit differs')
    git('hash-object', '-t', 'tag', '-w', '--stdin', data=tag)
    (checkout / '.git/shallow').write_text(lock['revision'] + '\n')
    git('update-ref', 'refs/heads/pinned-source', lock['revision'])
    git('symbolic-ref', 'HEAD', 'refs/heads/pinned-source')
    git('update-ref', 'refs/tags/' + lock['tag'], lock['tag_object'])
    need(not git('status', '--porcelain').strip(), 'Restored checkout is dirty')
    return checkout


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--bundle-root', type=Path, required=True)
    parser.add_argument('--output', type=Path, required=True)
    args = parser.parse_args()
    print(restore(args.bundle_root, args.output))

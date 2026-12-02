# Backup, sparse checkout and recovery

Local checkout `/root/projects/nativeCmpKit`, `development/preview-hardening`, `814f2d7961ef2f520f72f445776144270c0d680e`. One worktree remains. Consolidated and Showcase retired through Git. Size 13.59 → 1.12 GiB (12.47 GiB project; 11.83 GiB host net). At cleanup close: 474 MiB sparse checkout including Git, 399 MiB evidence/OpenJFX/recovery, 264 MiB provider logs and 11 MiB audit/recovery. 96 historical native Codex JSONL logs were removed and cannot be restored from GitHub. The active conversation, shared SDKs/tools and chat DBs were preserved.

## Non-cone sparse configuration

    /*
    !/docs/development/evidence/
    !/docs/testing/evidence/
    !/docs/migration/upstream-metadata/
    !/docs/migration/upstream-updates/
    !/docs/migration/git/

A representative file from each tree was fetched independently from the private GitHub backup and matched the original `HEAD:path` Git blob hash. Use a clean normal clone on another machine, checkout the exact source commit and use the pinned toolchain. To recover one file without altering index or worktree:

    git show 814f2d7961ef2f520f72f445776144270c0d680e:docs/migration/<archive-path> > /path/to/owned-output

To expand a disposable clean sparse clone, run `git sparse-checkout disable`. Prefer a separate normal clone for required historical evidence on this machine, because the current worktree had 3,566 historical locally absent evidence paths before sparse mode; their exact state is in a preserved private NUL status manifest. Keep the dirty AGENTS and original 14 handover files untouched. Full Gradle task graph/runtime validation is still pending. [Baseline commands](DEVELOPMENT-RUNBOOK.md)

## Git and archived state

- Private GitHub backup contains 131 original branch tips and original handover. Checkpoint recovery branch tip `ed3a633992815e6980e52c402c855b2f39a566c9` contains 241 exact remotely verified commits. The other 131 original commits (372 total, including one created after the 371 audit) carry private workspace instructions or descend from them; they remain local. None was silently uploaded. Git repacking 833 → 395 MiB preserved every original T3 ref and all 372 checkpoint objects. Do not prune or expire checkpoint refs.
- Recovery branch `safe-checkpoint-refs.txt` maps original names to exact SHAs; fetch into a detached verification clone and check `git rev-list <recovery-sha>` and `git cat-file -t <commit>`. Restore selected approved refs after verifying original namespace; do not overwrite an active workspace. Three exact unique files from excluded commits are under `salvaged/docs/testing/nativecmpkit-physical-device-verification.md`, `salvaged/scripts/ci/library_tests.py`, `salvaged/scripts/ci/webview_content_policy_source_pins.py`. Verify `git show <recovery-sha>:salvaged/<path> | git hash-object --stdin` against `salvaged-checkpoint-files.tsv`; review before applying. The private instructions were omitted.
- Restore Consolidated using `consolidation/20261118` at `d968257ff8dd3340f6b4cda2f1b890044679635f`. Restore Showcase via `feature/showcase-ui-verification` at `a3e0254ce620387cee3cb9253905e794d0170240`. New normal Git checkout/worktree only with authorization. Both tips were fetched back from the backup. Showcase has all 521 original tracked screenshot files at that tip. [Showcase matrix](docs/handover/SHOWCASE-MATRIX.md)
- Four deleted exact fixtures (commits `0d09602f`, `76a9c535`, `d968257f`, `ee879e2c`) had 13,857/13,417/14,624/14,578 matched scoped Git blobs and no changes/extras. Reconstruct by exact revision plus private gzip NUL path list in a fresh owned directory. Compare `git ls-tree -rz <sha>` to selected paths, preserve mode/expected link targets, verify blob hashes, reject escape paths. Whole-tree checkout is not the original subset.
- Expanded SDK qualification is regenerable from the pinned source, tracked patches, signed inputs and hosted receipts. Preserve the original portable corresponding-source tar and provenance when historical equality is important. See [OpenJFX handover](OPENJFX-HANDOVER.md).

## Required private companion

Owner-provided private companion has exact locations/checksums for `CLEANUP-COMPLETE.md`, `deleted-paths.jsonl.gz`, `remaining-paths.tsv`, `CLEANUP-PROPOSAL.md`, `path-inventory.csv`, `keep-evidence.tsv`, preservation checksum manifest, Git/fixture recovery, retained OpenJFX inputs and original receipts. It distinguishes local retained bytes from remotely stored blobs.

Public GitHub plus handover suffices for ordinary source development and reproducible hosted work. Private backup access is needed for old unpublished branches and safe checkpoints. To reproduce the original 131 private commit objects or exact authority/dirty state and retained inputs, request the owner-managed local preservation copy and old machine access. Some hosted assets expire; original signed files and local evidence cannot all be reconstructed from tracked Git files. Do not upload private instructions or raw logs to public repos.

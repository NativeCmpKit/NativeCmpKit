# Project status

## Exact revisions and integration

| Ref | Verified revision | State |
| --- | --- | --- |
| Public `main` | `a2c48c0b9ebf3524192e680ecd4becc1f2880bb8` | Published legacy-preview baseline, 36 commits exclusive relative to migration, including release and functional work to reconcile |
| `development/preview-hardening` | `814f2d7961ef2f520f72f445776144270c0d680e` | Migration and qualifications, 713 commits exclusive relative to `main`. Local HEAD and public tip agree. |
| `feature/showcase-ui-verification` | `a3e0254ce620387cee3cb9253905e794d0170240` | Legacy-identity verification branch, 230 commits after main. Contains sample and automation changes. |
| Source baseline | `af388bd3ad0325b2afdd8c0149cb7ff6f24c5da6` | Imported Calf provenance baseline; preserve history and notices. |

Neither migration nor Showcase is in `main`. No migration merge was performed. The Showcase tip descends from current `main`. `main` and development diverged; do not rebase away imported authorship or replace main with one side. First freeze an isolated integration candidate and compare each main-only commit. The previous reconciliation retained independent UIKit behavior, bitmap and font fixes, provider and cookie paths, and release gating. Track author/receipt custody when translating identities. The [public branch table](docs/handover/PUBLIC-BRANCHES.md) contains all 64 observed remote heads before publication of the docs branch. The [tracker](docs/handover/LIVE-TRACKER.md) contains all 68 observed open issues and both open PRs. Earlier #179 and #180 require exact acceptance review; their presence alone is not a merge decision.

The audited machine had 131 local branches before publishing documentation, no linked worktrees after cleanup, one dirty local `AGENTS.md`, and 14 untracked original handover files. The dirty instructions and earlier handover remain preserved independently. No development source edits were pending in scoped status. The full local/private inventory and checkpoint map belong in the private companion, not the public branch list.

## Objectives and current status

NativeCmpKit is the downstream Kotlin Multiplatform/Compose library derived from Calf. The maintained goals are native-feeling controls and services on supported platforms, verifiable cross-platform packaging with independent API consumers, full migration to a distinct identity, and a reusable sample Showcase. Original evidence and licensing survive namespace changes. The published older preview retains its original coordinates and tag.

- **Implemented:** migrated source, Gradle/VCS identity, 23-root catalog with Geo and Navigation, validator and runner profiles, independent native package inspections, per-platform services and UI, historical Showcase. See [modules](MODULE-INVENTORY.md) for exact source sets and dependencies.
- **Verified within scope:** namespace audit 1,846 files and zero findings; 45 focused Python controls after sparse checkout; earlier focused host/native/app/package runs in [TEST-MATRIX.md](TEST-MATRIX.md); five-host OpenJFX source candidate functional evidence; archived branch recovery.
- **Failed:** current independent browser JS and Wasm WebView tests both hit Mocha 2,000 ms. Normal Desktop WebView cancellation on stock OpenJFX leaves the HTTP exchange open. Historical failed runs remain diagnostic, even where a later narrower test passed.
- **Blocked or pending:** exact development Gradle dry run declined by shared-resource manager before start; full current integration CI, standard Desktop dependency selection, physical devices, final independent staging/ABI/runtime, exact post-merge verification and approved release workflow. No physical hardware lab is currently in the recorded workflow.
- **Unsupported/excluded:** Windows ARM64 native payload, Intel iOS, Apple/Linux/Windows Kotlin/Native targets other than the named iOS targets, Maps placeholder, dormant Media and top-level Notifications. Some cross-compiled APIs have explicit host stubs such as camera/permissions on unsupported targets. Distinguish notifications permissions leaf.
- **Not run or incomplete:** full latest Showcase rerun on its v4.4.2 pin, migration-integrated Showcase, Desktop/Web Showcase automation on applicable rows, notably hardware grant/deny, process death, RTL/Arabic, large font and accessibility breadth.
- **Release:** not production ready. Staging is separate from signing/release. The renamed identity has not been promoted to Maven Central. No tag, publish, deployment, Pages or issue closure was performed for this handover.

## Decision ownership

Starting fixes on the development baseline is independent of publication approval. Final dependency adoption requires matching runtime/security/legal evidence. Obtain owner/lead approval before moving the protected main/Showcase refs, running a release/publish or Pages deployment, retiring private/recovery refs or deleting unrelated session data. Preserve the current physical-device checklist. Coordinate hosted use so only two heavy jobs are reserved, including existing queued work. Prefer targeted runs and avoid re-running accepted unchanged test populations except at intended freeze/post-merge boundaries.

[Exact 36 main-only commits and recorded merge entries](docs/handover/INTEGRATION-HISTORY.md).

# NativeCmpKit engineering handover

**Engineering baseline** `NativeCmpKit/NativeCmpKit`, branch `development/preview-hardening`, commit `814f2d7961ef2f520f72f445776144270c0d680e`. **Verification snapshot** 2026-12-02 UTC. The documentation branch records this baseline; use the engineering commit for fixes. Showcase remains separate at `a3e0254ce620387cee3cb9253905e794d0170240`.

Start with the [continuation prompt](NEXT-AGENT-PROMPT.md), [project status](PROJECT-STATUS.md), and [ordered backlog](REMAINING-WORK.md). The first engineering blocker is the packaged browser fixture's outer Mocha deadline on both engines. The first environment check is the deferred Gradle task graph check. The separate OpenJFX track needs ordinary-runtime adoption and verification after source-build qualification.

| Subject | Document |
| --- | --- |
| Current baseline, integration, tracker and adoption | [PROJECT-STATUS.md](PROJECT-STATUS.md) |
| Source architecture and reusable module guidance | [ARCHITECTURE.md](ARCHITECTURE.md), [MODULE-INVENTORY.md](MODULE-INVENTORY.md) |
| Migration and Calf comparisons | [MIGRATION-STATUS.md](MIGRATION-STATUS.md) |
| All 23 named coordinates and publication acceptance | [PUBLICATION-STATUS.md](PUBLICATION-STATUS.md), [root-by-root table](docs/handover/PUBLICATION-ROOTS.md) |
| Desktop request cancellation and source build | [OPENJFX-HANDOVER.md](OPENJFX-HANDOVER.md) |
| Showcase component, scenario, and device coverage | [SHOWCASE-HANDOVER.md](SHOWCASE-HANDOVER.md), [current matrix](docs/handover/SHOWCASE-MATRIX.md) |
| Automation pins and 18 limitation dispositions | [UI-TEST-ACTIONS-STATUS.md](UI-TEST-ACTIONS-STATUS.md) |
| Verified scenarios and failed experiments | [TEST-MATRIX.md](TEST-MATRIX.md), [KNOWN-ISSUES.md](KNOWN-ISSUES.md) |
| Environment, CI, exact commands and release controls | [DEVELOPMENT-RUNBOOK.md](DEVELOPMENT-RUNBOOK.md) |
| Sparse workspace, cleanup, recoverable versus local-only materials | [BACKUP-AND-RECOVERY.md](BACKUP-AND-RECOVERY.md) |
| Public refs, open issues and open PRs | [Branch index](docs/handover/PUBLIC-BRANCHES.md), [Live tracker snapshot](docs/handover/LIVE-TRACKER.md), [hosted run index](docs/handover/RUN-INDEX.md) |

This public package intentionally points to a maintainer-provided private recovery companion for local-only checkpoint manifests, paths and captured evidence. Regular source development does not require an old provider session. Exact offline custody of private source snapshots and hosted artifacts requires the companion and, for some bytes, access to the prior workstation.

Acceptance must bind **revision, platform, environment, actual executed case, output, and scope**. Source presence, a compile, artifact staging, host JUnit, screenshots, emulator/simulator UI and physical devices each prove different things. Do not infer a green feature from a workflow's overall conclusion.

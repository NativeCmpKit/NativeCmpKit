# Contained development with authorized verification CI

## Current verification policy — 2026-11-28

`NativeCmpKit/NativeCmpKit` uses a selected Actions allowlist and requires full
commit SHA pins. Verification jobs use minimum read-only permissions and
disable persisted checkout credentials. Run Gradle and native builds on GitHub
Actions and coordinate at most two combined hosted-heavy reservations, including
pending and queued work. The tag preflight checks all 23 migrated publication
roots. Packages, releases, Pages and deployments require the applicable release,
security and physical-device verification.

The dated sections below retain decisions made earlier in the migration.

## Delegated-agent model decision — 2026-11-06

The owner explicitly requests **Astra at max reasoning** for delegated agents.
Any new or resumed delegation must use `gpt-6-astra` with `reasoning_effort=max`;
do not silently substitute a different model. Use isolated, disjoint related
patches, with lead-only integration, execution, Git/GitHub mutations, acceptance
and closure. If delegates are unavailable/rate-limited, the lead may continue
from their saved proposals without repeating completed work. This changes no
Actions, permission, concurrency, test-evidence, security or publishing gate.

## Overlapping related-patch amendment — 2026-11-04

The owner explicitly reauthorizes agents and asks for the next independent
related-issue patch to start on a separate branch while the preceding batch's CI
runs. Use isolated worktrees/branches, disjoint ownership and lead-coordinated
delegation. The lead alone integrates, freezes/pushes, dispatches, accepts evidence
and closes verified subsets. Agents do not mutate GitHub or publish. Important
affected tests → source/results review → immediate justified batch closures still
apply; no unchanged accepted-population replay. Maximum two combined hosted-heavy
reservations INCLUDING queued/reserved and serial local heavy builds with an
8 GiB disk reserve and 6 GiB available compiler-memory gate remain.
Actions/all/no mandatory SHA pinning/read-only verification,
all publishing/security/readiness/Pages/main/history gates remain unchanged.
This supersedes the solo amendment below, not its historical receipts.

## Historical solo-execution amendment — 2026-11-02

The owner's latest instruction is to let current agents finish, then continue
solo. Do not spawn agents, resume completed agents or assign follow-up work.
Previously delivered qualified packets may be reviewed/reused without duplicating
accepted tests. This supersedes the 2026-10-31 parallel authorization and earlier
solo/two-agent limits. The lead owns integration, Git/GitHub mutations, immutable
requests and acceptance/closure. Local heavy builds remain serial with an 8 GiB
reserve; at most two combined hosted-heavy reservations include queued work.
Related-patch important tests and immediate verified-subset closures remain the
execution order. Publishing, security, Pages, `main` and history gates are unchanged.

## Reviewed workflow entry points — 2026-11-02

There are now exactly four active read-only verification workflows. `gradle.yml`
and `build-native-libs.yml` remain manual. `javafx-dependency-regression.yml` and
`javafx-library-candidate.yml` also accept only the existing development branch
and exact three/two dependency/probe/builder input paths on push; no broad paths,
main/release/tag/schedule/deployment triggers or write permissions are authorized.
The owner already authorized automatic routine verification. Actions remain all
allowed without mandatory SHA pinning; this does not relax any publishing gate.
Both JavaFX workflows now gate native jobs on `workflow_dispatch` only; their
historical narrow push registration must not replay accepted native cases.
The later dated observation of two workflows describes2026-10-26, not current
inventory. [Owning policy regression evidence](evidence/current-platform-recovery-20261101/platform-preflight300-305/README.md)
retains the stale fixture failure and adversarial scope checks.

## Owner decisions — 2026-10-26–27

The owner explicitly enabled **Allow all actions and reusable workflows** and
authorized that configuration **without mandatory SHA pinning**, automatic CI
configuration/fixes/execution with minimum permissions, and continued development,
Android/Apple/Windows/dependency/consumer verification. Routine development and
verification require no further approval. The then-current supplied maintainer
instructions required **contained single-agent execution**, superseded by the
2026-11-02 solo amendment above.

On **2026-10-27** the owner first reaffirmed single-agent containment, then
explicitly permitted **up to two agents if useful**, asked to close completed
issues, and requested the library spelling **NativeCmpKit**. The subsequently
supplied instructions for this continuation require no spawning/resuming/delegation;
the optional two-agent amendment is retained as history, not current authority.
The lead owns integration, evidence acceptance and Git/GitHub operations.
Close only fully checked findings, not every source
patch. Routine verification remains authorized; publishing/security gates are unchanged.

The owner's later **2026-10-27** execution instruction is **required important
tests → review source/results → close directly**, with documentation afterward.
Do not wait for repeated full documentation/tooling preflights or unrelated release
gates to close an individually verified issue. Preserve its required acceptance
criteria and explicit limitations; source-only/compile/stale/skipped results are
still insufficient. Reuse reviewed same-input results without claiming a fresh run.

This **supersedes** the earlier disabled-Actions, exact-six-action allowlist,
mandatory SHA-pinning and routine-verification approval instructions. Historical
receipts and checkpoints retain their actual observations; they are not current
policy. See [ADR 0005](../decisions/0005-verification-actions-policy.md).

### Related-issue batches — owner decision, 2026-10-29

Fix related issues in a shared owning patch, run the important new/changed tests
together, and review the original criteria for every proposed closure. Close all
verified issues in that batch immediately; do not wait for unrelated issue fixes,
full documentation preflights or whole-release gates. Reuse valid unchanged
evidence without calling it a fresh run. A batch is not permission to close its
unverified members. Read back and document the exact closed subset afterward.
The original single-agent requirement is historical; all publishing/security
restrictions remain, with the current overlapping related-patch amendment above applicable.

### Authorization recorded in this checkpoint

- The finite failed-image-profile recovery may ad-hoc sign its **owned disposable
  test app only** with one explicit debug prerequisite, exact signed readback and
  exclusive-input cleanup; see [ADR0012](../decisions/0012-owned-profile-debug-signing.md).
  This grants no elevation, credentials, public binary signing, publication or
  inference of debugger authorization/profile success. Other modes stay unchanged.
- Repair source/tests/build tooling; acquire necessary dependencies and run
  bounded local or hosted verification, including local-only Maven staging and
  independent packaged consumers. Local staging is not registry publication.
- Configure and execute reviewed verification workflows automatically. Actions
  may remain enabled with `allowed_actions=all`, `sha_pinning_required=false`.
  Existing exact references may remain voluntarily. No new mandatory action
  allowlist is imposed. Review third-party actions and use minimum permissions.
- Commit and push additive development revisions for immutable CI evidence on
  `development/preview-hardening`. Preserve `main` at the completed issue-sync
  checkpoint until reviewed integration. Never rewrite imported refs/history,
  attribution or the upstream repository.
- Select necessary CI jobs, bound concurrency, reuse valid input-bound dependency
  and compilation caches, and rerun failed jobs instead of repeating successful
  unchanged jobs. Never restore old XML as fresh test execution.
- Dependency caches may use exact configured declaration/toolchain/runtime/slot
  keys rather than a new key for every unrelated source/documentation commit.
  Do not include old archived build files, candidate packages or test outputs.
  Real consumers use a fresh **uncached** child Gradle/HOME/tmp tree. The cached
  producer modules-2 home must remain free of known own candidate payload/
  descriptor groups before/after; unexpected data is preserved and fails the job,
  never deleted/waived for a cache save. This is not ordinary dependency trust or
  an OS-sandbox/detached-process attestation; see the
  [metadata/cache checkpoint](checkpoint-consumer-metadata-alert-20261027.md).

### Library registry-cache failure containment — 2026-10-30

Library verification may explicitly retain downloaded registry/compiler dependencies
under the exact existing primary key even if native assertions fail. Require successful
restore and before/after exact recipe/revision/selection/known-candidate absence
checks, refuse cancellation/unknown or contaminated data without deletion, and never
cache compiled outputs, XML, signing or candidate artifacts. Failed tests remain red.
[Current source/tooling evidence](evidence/dependency-cache-failure-safe-20261030/README.md)
is not hosted-cache or dependency-trust certification. Packaged Core/IO/WebView
consumers retain the stronger success-only producer policy and fresh uncached child
homes. No new token permissions or publishing/security gate is authorized.

### Still restricted

- **No packages, releases, snapshots, deployments or Pages** until applicable
  [release-readiness](release-readiness.md) and security requirements pass.
  Conditional preview authorization is not a waiver of any gate.
- Verification jobs keep read-only `GITHUB_TOKEN` permissions; no package,
  deployment, release or OIDC write scope. Do not persist checkout credentials,
  expose secrets, run archived workflows, or dispatch imported historical refs.
  Upload selected test evidence only, not distributable candidate binaries.
- No automatic issue closure on a source patch, compile, stale/empty report or
  unrelated passing suite. Native/device, consumer, ABI, legal and dependency
  gates require their own reviewed execution and exact scope.
- No destructive history changes or unrelated feature/refactor work.
  Parallel agents now work only on isolated, disjoint patches under the
  2026-11-04 amendment above; the lead coordinates integration and verification.
  Preserve all other projects/caches; local builds retain an 8 GiB disk reserve.

## Observed controls and evidence boundaries

The [read-only transition observation](evidence/ci-policy-transition-20261026/observation.json)
at 2026-10-26 17:09 UTC confirms Actions enabled/all/no-required-pinning, default
workflow permissions `read` with PR-review approval disabled, two active
verification workflows, no in-progress run in the returned page, zero GitHub
releases and unchanged `main`. Pages status remains null, with legacy branch
publishing off (`build_type=workflow`). This is not a fresh public-HTTP Pages
measurement or package-registry enumeration. Pages #171's earlier verified
closure and historical deployment remain preserved.

Earlier `evidence/gradle/` and local diagnostic receipts bind commands, source
hashes and actual reports to **dirty development snapshots**, not immutable release
candidates. New hosted runs must record exact commit, run/attempt URL, host/SDK,
task exits and nonzero fresh test counts. Preserve failures and report missing
coverage; repeated target executions are not distinct source test methods.

Actions availability authorizes verification, **not a final-delivery or release
success claim**. No current release gate is lifted merely by this policy change.

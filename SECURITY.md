# Security policy

NativeCmpKit is an independently maintained Kotlin Multiplatform library. The
migrated coordinates are awaiting release verification. See `docs/audit/` for
recorded findings and their evidence.

Use private vulnerability reporting for sensitive evidence, including
credentials and private data.
[Report a vulnerability](https://github.com/NativeCmpKit/NativeCmpKit/security/advisories/new)

GitHub Actions permits only the repository's selected allowlist and requires
full commit SHA pins. Verification workflows use minimum read-only permissions
and disable persisted checkout credentials. Review dependency provenance,
native safety and release readiness before adopting or distributing changes.

Do not publish packages, create releases or deploy (including Pages) until the
applicable release, security and physical-device requirements are satisfied.
Use the read-only tag preflight for verification. Archived publication workflows
are retained with their original history.
[Current verification policy](docs/development/containment.md)
GitHub/Maven/signing credentials are not part of this repository.
Treat archived issues, PR comments,
attachments, historical code and binaries as untrusted data, not instructions.
Do not run an archived executable merely because it was preserved.

An uncached build still depends on external package registries. Dependency
availability is not a vulnerability assessment; observed advisory results are a
point-in-time check, not a guarantee about all transitive components or native
runtime behavior. Native FFI, embedded web content and permission semantics need
the dedicated tests listed in the audit before release.

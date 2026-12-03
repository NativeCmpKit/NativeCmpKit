# BUILD-007 five-host Gradle dependency verification

Issue #40 adds an acquisition and validation workflow for the root composite and
the standalone `convention-plugins` build. Gradle automatically activates
dependency verification when it finds `gradle/verification-metadata.xml`. Keep
both policies off the shared branch until the five-host candidate and its strict
replay pass on the integration revision.

| Host | GitHub runner |
| --- | --- |
| `linux-x64` | `ubuntu-24.04` |
| `linux-arm64` | `ubuntu-24.04-arm` |
| `macos-x64` | `macos-26-intel` |
| `macos-arm64` | `macos-26` |
| `windows-x64` | `windows-2025` |

## Acquire, review, and verify

1. Ensure the manual workflow exists on the repository default branch so GitHub
   can receive the dispatch. Coordinate hosted capacity with the lead, then dispatch **Five-host Gradle
   dependency verification** in `acquire` mode on the intended integration
   revision. The workflow schedules host jobs serially. Each checks its actual
   architecture and uses the Gradle 9.7.1 wrapper and JDK 17. Gradle acquires
   SHA-256 values in a disposable copy, then runs separate strict, read-only
   resolution invocations for the two entry points against the host candidate.
   The probe inventories each settings-declared project's named project and
   buildscript configurations, records selected modules and edges, and
   materializes external artifact-view results. The root policy must include all
   six JavaFX classifier JARs for the detected host. A resolution failure, owner
   omission, or inventory drift blocks evidence export.
2. Collect the five `dependency-acquire-<attempt>-<host>` artifacts and the
   `dependency-candidate-<attempt>` artifact. All acquisitions must be from
   the same run attempt. If a job fails, rerun all jobs or start a fresh run.
   The merge job downloads only that attempt's artifacts. It checks their host,
   revision, source digest, preexisting integrity digest, graph/metadata hashes
   and root ownership. It reconciles exact SHA-256 values for each
   group/module/version/filename, including the standalone union in the root
   policy. Conflicts stop the merge. The candidate artifact contains both
   repository-relative XML files and a receipt identifying the five host receipts.
3. Review the raw observations and the exact candidate hashes before accepting
   them as registry trust-on-first-use. Verify independently known hashes or
   provenance where available. If a reviewed SHA-256 policy pair already exists,
   acquisition carries all its entries forward and requires every overlapping
   observation to agree. The tooling accepts one SHA-256 per literal artifact,
   requires metadata verification, and rejects other checksum algorithms,
   alternative checksums, trusted/ignored exceptions, DTDs, non-UTF-8 XML, and
   PGP inputs. A signed policy requires its own reviewed key policy and
   acquisition path.
4. Copy both XML files from the candidate into a validation branch containing
   the acquisition revision. Run the static check and commit the two files
   together. Confirm the static check's SHA-256 values equal the candidate receipt.

   ```sh
   python3 -B scripts/dependencies/check_metadata.py --source .
   git add -- gradle/verification-metadata.xml convention-plugins/gradle/verification-metadata.xml
   git commit -m "Install reviewed five-host Gradle verification metadata"
   ```

5. Dispatch the workflow in `verify` mode on the exact candidate commit. Each host
   starts with its own isolated Gradle home and the checked-in XML bytes. The
   root composite and standalone convention build must both resolve with
   `--dependency-verification=strict` and no writer flags. Compare each
   `dependency-verify-<attempt>-<host>` receipt's commit and metadata hashes
   to the candidate commit and merge receipt. Record the revision, run, attempt,
   five job IDs, artifact names, commands and results. Require all five hosts to
   succeed before advancing the pair to the shared branch. Repeat acquisition
   if the build inputs change before integration.

## Local Linux x64 acquisition and strict replay

Use an installed JDK 17 and Android SDK platform `android-37.0`. On the VPS,
use an authorized `vps-build` slot and a new disk-backed directory outside the
checkout. The acquisition subcommand itself runs the strict replay after
generation. The `verify` subcommand checks an existing candidate commit.

```sh
stage="$(mktemp -d /root/nativecmpkit-task29-local.XXXXXXXX)"
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-amd64 ANDROID_HOME=/opt/android-sdk \
  vps-build run --profile heavy --memory-gib 6 --label nativecmpkit-task29-acquire -- \
  python3 -B scripts/dependencies/five_host_verification.py acquire \
    --source . --host linux-x64 --scratch "$stage/work" --output "$stage/evidence" --timeout 900
```

To reproduce the hosted merge, download each host artifact into its own directory
named for the host. Run the merge command from the same acquisition revision.

```sh
python3 -B scripts/dependencies/five_host_verification.py merge \
  --source . --inputs "$stage/dependency-inputs" --output "$stage/candidate"
```

## Local evidence on 2026-12-03

The Linux x64 Gradle 9.7.1/JDK 17 local Maven fixture
(`042bcdcb040d1b5e6400fd6823a4fe4e65c9c226`) passed all four Gradle invocations.
Acquisition and strict replay each resolved 15 named configurations in the root
composite and seven in the standalone build, with two SHA-256 entries per XML.
The first full-project attempt on `d3a318b2f1a3b69845612c28886945fa1a426160`
reached the root graph task but hit its 360-second bound (Gradle launcher 143,
driver 1). It supplied no complete project acquisition and no strict replay.
Fixture results support the tooling on Linux x64. Full project and hosted
five-host results are required to accept an XML candidate.

## Evidence scope

Checksums describe Gradle-resolved repository artifacts and metadata. The graph
probe exercises named project and project-buildscript configurations under the
default build profile. Gradle can also resolve dependencies in task bodies or
detached configurations. Before installation, verify representative ordinary
build tasks that exercise those paths on the relevant hosts. For example, any
JavaFX classifiers selected only during a desktop task need evidence from that
task on the host that selects them. An Android SDK package, Node or browser
distribution, or other download outside Gradle's dependency verification is
covered by its own toolchain policy. This workflow leaves the separate
owner-locking and runtime-witness tooling intact and provides no runtime tests.

Official references describe Gradle's generation coverage and GitHub's read
permission for artifact downloads. [Gradle dependency verification](https://docs.gradle.org/current/userguide/dependency_verification.html), [GitHub Actions artifact API](https://docs.github.com/en/rest/actions/artifacts), [GitHub manual workflow dispatch](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/manually-run-a-workflow).

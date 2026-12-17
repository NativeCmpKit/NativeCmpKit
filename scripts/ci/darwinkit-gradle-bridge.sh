#!/usr/bin/env bash
# Strict Gradle bridge used by xtool.yml (producer: gradle) when building
# Nativra.framework on ubuntu-24.04 with darwinkit's Kotlin/Native overlay.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"

: "${XTOOL_WORK:?XTOOL_WORK must point to the prepared Kotlin/Native Linux->Apple directory}"
: "${DARWINKIT_KMP_INIT_SCRIPT:?DARWINKIT_KMP_INIT_SCRIPT must point to repos.init.gradle}"

# Keep APP=nativecmpkit so darwinkit's repos.init.gradle keeps google() ordered ahead of gradlePluginPortal().
export APP=nativecmpkit
export XTOOL_FIXTURE_CENTRAL_MIRROR=1
export GRADLE_OPTS="${GRADLE_OPTS:-} -Dorg.gradle.internal.repository.max.retries=10 -Dorg.gradle.internal.repository.initial.backoff=5000"

extra_args=(
  --init-script "$DARWINKIT_KMP_INIT_SCRIPT"
  --dependency-verification=lenient
  --no-configuration-cache
  --no-build-cache
  --no-daemon
  -Porg.gradle.java.installations.auto-download=false
  -Pkotlin.compiler.execution.strategy=in-process
  -Pkotlin.native.disableCompilerDaemon=true
  -Pkotlin.native.jvmArgs=-Xmx4g
  -Pkotlin.native.cacheKind=none
  -Pkotlin.native.binary.enableDebugTransparentStepping=false
  -Pkotlin.disableSwiftPMImport=true
  "-Pkotlin.native.home=$XTOOL_WORK/kn"
)

delays=(20 60)
for attempt in 1 2 3; do
  status=0
  ./gradlew "${extra_args[@]}" "$@" || status=$?
  if [[ "$status" == 0 ]]; then
    exit 0
  fi
  if [[ "$attempt" == 3 ]]; then
    exit "$status"
  fi
  delay="${delays[$((attempt - 1))]}"
  echo "darwinkit-gradle-bridge: ./gradlew failed (attempt $attempt, exit $status); retrying in ${delay}s" >&2
  sleep "$delay"
done

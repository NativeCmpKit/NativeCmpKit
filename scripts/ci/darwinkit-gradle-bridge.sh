#!/usr/bin/env bash
# Strict Gradle bridge used by xtool.yml (producer: gradle) when building
# NativeCmpKit.framework on ubuntu-24.04 with darwinkit's Kotlin/Native overlay.
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"

: "${XTOOL_WORK:?XTOOL_WORK must point to the prepared Kotlin/Native Linux->Apple directory}"
: "${DARWINKIT_KMP_INIT_SCRIPT:?DARWINKIT_KMP_INIT_SCRIPT must point to repos.init.gradle}"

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
  "-Pkotlin.native.home=$XTOOL_WORK/kn"
)

exec ./gradlew "${extra_args[@]}" "$@"

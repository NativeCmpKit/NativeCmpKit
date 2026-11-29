#!/usr/bin/env bash
# Prepare the matched timing environment. The SDK build and consumer stay on Jammy.
set -euo pipefail

evidence=$(realpath "${1:?evidence directory required}")
base=docker.io/library/ubuntu@sha256:cd04f18ea6639206fcecf4c148bde909cd08098e1d0569117c2af59242059558
base_id=sha256:7cf0c39cbf1f2d11eee47faaec04414d407cec919beca31f81b1ce9f9e75b8ce
docker pull --platform linux/arm64 "$base"
test "$(docker image inspect --format '{{.Os}}/{{.Architecture}} {{.Id}}' "$base")" = "linux/arm64 $base_id"

context=$(mktemp -d)
trap 'rm -rf -- "$context"' EXIT
cat > "$context/Dockerfile" <<'DOCKERFILE'
ARG BASE
FROM ${BASE}
RUN apt-get update \
 && DEBIAN_FRONTEND=noninteractive apt-get install --yes --no-install-recommends \
    fonts-dejavu-core libasound2t64 libegl1 libegl-mesa0 libgl1 libgl1-mesa-dri libgtk-3-0t64 \
    libnss3 libxtst6 libxxf86vm1 xauth xvfb \
 && rm -rf /var/lib/apt/lists/*
DOCKERFILE
tag=nativecmpkit/openjfx-arm64-benchmark:local
docker build --platform linux/arm64 --build-arg "BASE=$base" \
  --tag "$tag" "$context" 2>&1 | tee "$evidence/arm64-benchmark-build.log"

image=$(docker image inspect --format '{{.Id}}' "$tag")
printf '%s\n' "$image" > "$evidence/arm64-benchmark-image-id.txt"
test "$(docker run --rm --pull never --network none "$image" getconf GNU_LIBC_VERSION)" = 'glibc 2.39'
{
  printf 'Base: %s (%s)\n' "$base" "$base_id"
  docker image inspect --format '{{.Os}}/{{.Architecture}} {{.Id}} {{json .RootFS.Layers}}' "$image"
  docker run --rm --pull never --network none "$image" sh -ec 'getconf GNU_LIBC_VERSION; dpkg-query -W'
} > "$evidence/arm64-benchmark-runtime.txt"

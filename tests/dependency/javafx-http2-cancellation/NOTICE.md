# OpenJFX cancellation patch notice

`cancel-response-future.patch` modifies OpenJFX's
`com/sun/webkit/network/HTTP2Loader.java`:

> Copyright (c) 2019, 2022, Oracle and/or its affiliates. All rights reserved.

The upstream source is **GPL version 2 with the Classpath exception**, not
Apache-2.0. The generated modified source retains its complete original header.
NativeCmpKit contributors' 2026 cancellation modification retains/extends that
Classpath exception. The exact GPL/exception text is in
`LICENSE-GPLv2-Classpath.txt`; original `ADDITIONAL_LICENSE_INFO` and
`ASSEMBLY_EXCEPTION` are also retained. These legal files were obtained at
OpenJFX21u commit `f5fb746619a202e59585a59ed3b4f4be0e63643e`.

The independently authored regression program and Python runner are part of
NativeCmpKit's Apache-2.0 test tooling. This separation does not relicense
OpenJFX. Its Maven binary/native dependencies retain their upstream licenses.
No dependency classes, JARs, modified packages or source JARs are committed here.

Source provenance: exact official
`org.openjfx:javafx-web:21.0.13:sources` JAR, SHA256
`1e19f7235b5643c9394c0c526daae530268b21ecb16948d0bb2c43114bab5b9e`.
Selected unmodified source SHA256:
`e2413d1ac8cb78be77f97fc6add5e17bee1859e1c5fcbb97481444eb62eac43f`.
See `artifacts.json` and the dated source-acquisition evidence for exact pins.

The separate `windows-webkit-build.patch` gives only the Windows WebKit compiler
and linker explicit `/Brepro` flags and makes four generators write LF gperf
inputs. The upstream sources retain the Oracle GPLv2 with Classpath exception
notice in the Gradle script and the Apple Inc. and Samuel Weinig BSD notices in
the WebKit generators. `source-sdk-lock.json` pins the original and modified source hashes
for OpenJFX 21.0.13.1+1. The Windows source workflow runs all four generators
with native Python and the verified Cygwin gperf before compiling WebKit.

## Private corresponding-source fallback (2026-12-03)

The opt-in NativeCmpKit fallback uses OpenJFX 21u tag `21.0.13.1+1`,
commit `5497f2f46abff58bea405b310fb6c9670686709e`. Obtain its matching full
Java and native source from the [pinned OpenJFX commit](https://github.com/openjdk/jfx21u/tree/5497f2f46abff58bea405b310fb6c9670686709e).
Apply `cancel-response-future.patch` for every host, `macos-media-xcode26.patch`
for macOS and `windows-webkit-build.patch` for Windows. The source lock and the
[SDK build instructions](../../../docs/testing/openjfx-source-qualification.md)
identify the matching changes, toolchains and build materials. Keep this notice,
the GPLv2 with Classpath exception, `ADDITIONAL_LICENSE_INFO`,
`ASSEMBLY_EXCEPTION` and all module-specific notices with the private
distribution. External redistribution requires the complete matching
corresponding-source and notice package, including native WebKit and Media
sources and the build and installation scripts.

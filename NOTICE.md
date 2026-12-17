# Notices

This repository is a modified fork of the Silksong launcher, distributed under
the MIT License (see `LICENSE`).

## Hollow Knight test APK — important

The test APK in this repository's Releases embeds the prebuilt runtime from
[igawa6/dualsouls](https://github.com/igawa6/dualsouls) 1.0.3. That runtime
contains **Team Cherry's compiled Hollow Knight game code** (`libil2cpp.so`,
`global-metadata.dat`) and Unity's runtime binaries. This is the same gray area
the Dual Souls project documents in its own redistribution audit.

- Hollow Knight is © Team Cherry. This launcher is not affiliated with or
  endorsed by Team Cherry.
- The source tree does **not** contain those game binaries. The build helper
  `tools/fetch-dualsouls.sh` downloads the Dual Souls release from upstream and
  verifies its SHA-256.
- Decide for yourself whether you may redistribute the compiled test APK;
  public distribution carries copyright risk. The test APK is published as a
  test release of this public repository; this notice is informational and is
  not a legal opinion.

## Added by this fork

- **Dual Souls manifest data** — generated from `Assets/HKManifest.cs`
  (igawa6/dualsouls, MIT) into `assets/hk/manifest.json`.
- **xdelta3 3.3.0** — Apache License 2.0, from the Termux aarch64 package.
  License text: `third_party/LICENSE.xdelta3`.
- **liblzma 5.8.5** — 0BSD, from the Termux aarch64 package. License text:
  `third_party/COPYING.liblzma.0BSD`.
- The OBB patch (`hk-android-gog.xdelta`) is not stored in this repository. It
  is fetched at runtime by the app from the Dual Souls release and applied
  locally to the user's own Steam game files.

## Redistributed in the APK

### Apache License 2.0

* **D8** (`assets/d8.zip`) — Copyright (c) The Android Open Source Project
* **AndroidX** (annotation, startup, tracing) — Copyright (c) The Android Open
  Source Project
* **Kotlin standard library** and **kotlinx** (coroutines, serialization, io) —
  Copyright (c) JetBrains s.r.o. and Kotlin Programming Language contributors
* **Ktor** — Copyright (c) JetBrains s.r.o.
* **JetBrains Java Annotations** — Copyright (c) JetBrains s.r.o.
* **OkHttp** and **Okio** — Copyright (c) Square, Inc.
* **Apache Commons Compress** — Copyright (c) The Apache Software Foundation
* **ZXing** ("Zebra Crossing") — Copyright (c) ZXing authors

A copy of the Apache License 2.0 is at
<https://www.apache.org/licenses/LICENSE-2.0>.

### MIT License

* **.NET** — Copyright (c) .NET Foundation and Contributors. The Mono build of
  the .NET runtime for `android-arm64`, from
  `Microsoft.NETCore.App.Runtime.Mono.android-arm64`: the native libraries in
  `lib/arm64-v8a/` (`libmonosgen-2.0.so`, its components, and the
  `libSystem.*.so` shims) and the class library in `assets/mono-bcl/`. The
  launcher runs il2cpp, Roslyn and bundle-surgery on it, on the device.

  Upstream's own `LICENSE.TXT` and `THIRD-PARTY-NOTICES.TXT` are shipped
  beside the assemblies, in `assets/mono-bcl/`.
* **JavaSteam** and **JavaSteam Depot Downloader** — Copyright (c) Lossy and
  JavaSteam contributors
* **BilVaD1/SilksongAndroidFold** — on-screen controls (`TouchControlsView`, `ControlsLayout`, `ShellSettings`, `TabletopGeometry` and the `PlayerActivity` integration) adapted under the MIT License. Copyright (c) BilVaD1 contributors.
* **AssetsTools.NET** — Copyright (c) nesrak1
* **Mono.Cecil** — Copyright (c) Jb Evain
* **AssetRipper.Primitives** — Copyright (c) AssetRipper contributors
* **SLF4J** — Copyright (c) QOS.ch

### BSD family

* **protobuf-java** — Copyright (c) Google Inc. — BSD 3-Clause
* **zstd-jni** — Copyright (c) Luben Karavelov — BSD 2-Clause
* **XZ for Java** — 0BSD

### Bouncy Castle Licence

* **Bouncy Castle** (`bcprov-jdk18on`) — Copyright (c) The Legion of the Bouncy
  Castle Inc. The Bouncy Castle Licence is an adaptation of the MIT licence;
  see <https://www.bouncycastle.org/licence.html>.

## A note on `classdata.tpk`

`assets/ondevice/bundle-surgery/classdata.tpk` is a type-package database that
AssetsTools.NET uses to deserialise Unity asset bundles whose type trees have
been stripped, as Silksong's are. It describes Unity's **serialisation layouts**
— class identifiers, field names and their types — and contains no Unity code,
no Unity assemblies and no game data. It is redistributed from the
AssetsTools.NET ecosystem under the MIT licence.

It is included because parsing a type-tree-stripped bundle is impossible
without it, and it is the same kind of artefact as a file-format description.

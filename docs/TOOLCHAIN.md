# Toolchain

Pinned build components are recorded in the checked-in Gradle catalog and wrapper. Dependency metadata was checked against Google Maven and Maven Central during release preparation.

| Component | Version |
|---|---|
| JDK | 21 (Temurin 21.0.11 verified locally) |
| Gradle Wrapper | 9.9.3, distribution SHA-256 pinned |
| Android Gradle Plugin | 9.5.3 |
| Kotlin / Compose compiler / Serialization plugin | 2.4.21 |
| KSP | 2.3.14 |
| Compose BOM | 2026.11.01 |
| Hilt | 2.60.1 |
| Room | 2.8.5 |
| Lifecycle | 2.11.1 |
| Activity Compose | 1.13.0 |
| Navigation Compose | 2.10.2 |
| DataStore | 1.3.0 |
| WorkManager | 2.12.0 |
| Coroutines | 1.11.0 |
| Kotlinx Serialization JSON | 1.13.0 |

Minimum API 26, target API 37, compile API 37.2 (Compose requires at least 37.1). SDK platform 37.2 and Build Tools 36.0.0 installed during setup. No global Gradle needed. AGP built-in Kotlin is used in the Android module; the JVM module applies the Kotlin JVM plugin.

Machine SDK paths belong only in ignored `local.properties` or `ANDROID_HOME`. Command-line builds use the wrapper independently of the IDE. Android Studio must support the pinned Android Gradle Plugin for IDE sync.

Compose requires API37.1 or later at compile time; the project compiles against37.2 while retaining API26 runtime compatibility.

Gradle parallel execution is disabled and workers are limited to one. A parallel release-check run encountered an internal Kotlin FIR lint failure; the isolated serialized engine/lint/debug/release/bundle run passed. These defaults match the successful packaging invocation and reduce compiler/emulator resource contention. See [verification](VERIFICATION.md) for build evidence.

Android instrumentation requires a booted, healthy disposable emulator. `scripts/run_checks.ps1` checks the explicit `ANDROID_SERIAL`, expected AVD name, boot completion and blocking Android error dialogs before launching connected tests. An OS error during a run invalidates that run; it must be diagnosed and rerun rather than dismissed by a test helper.

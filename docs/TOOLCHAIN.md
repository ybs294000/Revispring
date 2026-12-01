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

Machine SDK paths live only in ignored local.properties or ANDROID_HOME. User SDK environment variables and tool PATH entries were configured. New terminals inherit them. Android Studio 2026.1.1 remains installed: the attempted silent IDE upgrade was blocked by execution policy. Command-line builds are independent of IDE version; update the IDE to an AGP-compatible stable release for editing/sync.

The first build exposed the API37.1 Compose requirement; compileSdk was corrected to 37.2 rather than downgrading dependencies. Initial Kotlin cross-module nullable smart casts were corrected to local values. Initial lint execution required diagnosis/retry; see VERIFICATION.md for its actual final outcome.

Gradle 9.9.2 was verified as the current stable release via services.gradle.org/versions/current and the wrapper was regenerated with its published SHA-256. Compatibility is verified by the debug/release builds and tests recorded in VERIFICATION.md.

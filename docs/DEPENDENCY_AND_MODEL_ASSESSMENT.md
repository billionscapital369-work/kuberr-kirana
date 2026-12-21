# KUBERR KIRANA — Dependency and Model Assessment

## Build tooling audit

At initial audit, repository contains only README.md; no Android plugin, Gradle wrapper, JDK, SDK, dependencies, application modules, tests, CI or signing setup were found. `java`, `gradle`, `adb`, `sdkmanager`, and `ANDROID_HOME` were not available in the shell. Add pinned build configuration and wrapper once a compatible JDK/SDK environment is available; do not claim a successful build before running it.

Current official Android documentation lists AGP 9.5.3 as current on 2026-12-19 and requires JDK 17; this is an option for configuration, not a verified local install. Room stable 2.8.5 is listed by Android Developers. Compatibility and Kotlin/Compose pairing must be verified before pinning. Sources: [Android Gradle Plugin versions](https://developer.android.com/reference/tools/gradle-api), [Room releases](https://developer.android.com/jetpack/androidx/releases/room).

## Libraries

Proposed: Kotlin, Jetpack Compose, AndroidX lifecycle/navigation, Room, and Android Bluetooth APIs. No cloud SDK is permitted. Pin versions and review licences/transitive dependencies before integration. Avoid adding a DI framework until app boundaries justify it.

## ASR/TTS models

No model asset has been fetched or approved. Candidates include sherpa-onnx/ONNX Runtime and IndicConformer Hindi/Kannada, plus separately evaluated English and mixed-language models. Model licence and redistribution conditions, provenance, on-device performance and commercial use require independent verification before bundling. Android TTS is not assumed offline; evaluate offline voices/models. No model weights or accuracy claims are included.

## Signing and secrets

No signing configuration exists. Release signing secrets must remain outside source control and be supplied through protected CI secrets. Ed25519 licence generation keys remain developer-only; only a public verification key may be embedded after a separate reviewed licensing milestone.

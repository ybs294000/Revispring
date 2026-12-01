# Repositories and release channels

Private native source: https://github.com/ybs294000/Revispring . The verified 1.3 baseline is on main; authorized expansion is on phase-six. No source was made public. Public APK/testing repository: https://github.com/ybs294000/Revispring-beta . Preserve existing release assets; publish only verified new artifacts.

The source repository includes Gradle wrapper/catalog, engine/app/tests/exported schemas/synthetic fixtures, architecture/product/phase/verification/security/contribution documentation and issue/PR templates. Generated builds, evidence/logs, local SDK configuration and all credentials/keys stay ignored.

The GitHub Actions engine workflow is manual-only to avoid unrequested runner-minute consumption. Official actions are pinned to resolved commit SHAs. It has read-only repository permission and preserves actual test reports. Configuration does not claim a remote CI run; local verification remains recorded separately. Android builds/emulator tests use the documented local toolchain until runner capacity/SDK setup is deliberately enabled.

Project source is licensed under the root MIT license. Repository visibility and release publication are separate settings. Third-party components and bundled assets retain their original licenses/notices; see THIRD_PARTY_NOTICES.md.

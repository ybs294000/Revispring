# Public GitHub early beta — 2026-11-23

The user explicitly authorized publishing the tested APK and requested a download link and Reddit draft. GitHub CLI itself was not signed in, but the existing Git Credential Manager account authenticated as ybs294000. Credentials were used transiently for GitHub authentication and were not printed, written to project files or committed.

## Published

- Repository: https://github.com/ybs294000/Revispring-beta
- Prerelease: https://github.com/ybs294000/Revispring-beta/releases/tag/v1.2.0-beta.1
- APK: https://github.com/ybs294000/Revispring-beta/releases/download/v1.2.0-beta.1/Revispring-1.2.0-test.apk
- Tag: v1.2.0-beta.1; not a draft; explicitly marked prerelease, not latest stable.
- GitHub release ID: 455455302
- APK internal version: 1.2.0, versionCode3, minimum API26, target API37.
- APK bytes: 2276634
- SHA256: `803a0869b78283ea8b8f87a8d49efcb1e34f39ed0e6efa0609ea5d6953b03c01`

A separate download repository contains README/testing notes/changelog, a bug-report template and two sample-content screenshots. The native development source and signing keys were not uploaded. The APK and SHA256SUMS.txt are release assets. This is the existing development-signed minified 1.2 candidate; the newer phase-four policies are not included in this APK.

## Verification

The repository/release JSON, APK, testing notes and screenshots were fetched anonymously. The downloaded APK exactly matched the tested local APK, and its SHA256 also matched GitHub’s asset digest. No login was needed to fetch it. The APK signature was verified locally before publication. Existing evidence for this artifact remains 62 engine tests and 69 Android tests per API26/API37 emulator, plus recorded release smoke and visual checks. No new build or emulator run is claimed by the publication step.

The checksum identifies bytes, not an independent security certification. The release states real-device, provider and OEM battery verification limits and normal Android installer/security expectations. No Play Store upload occurred.

## Reddit

REDDIT_BETA_POST.md and artifacts/share/Revispring-1.2.0-early-beta/REDDIT_DRAFT.txt contain a ready-to-copy invitation with the real public release link. Nothing was posted to Reddit. This sideload feedback trial does not satisfy the later Google Play closed-test requirement.

Local publication receipt: artifacts/share/github-publication-receipt.json. Local public repository checkout: artifacts/share/Revispring-beta-repository (both ignored by the development repository).

## Expanded 1.3 beta — 2026-11-26

[Release](https://github.com/ybs294000/Revispring-beta/releases/tag/v1.3.0-beta.1) · [APK](https://github.com/ybs294000/Revispring-beta/releases/download/v1.3.0-beta.1/Revispring-1.3.0-beta.apk). Release ID 459303938; source remains private. APK 5,064,746 bytes, SHA-256 `7f588b517999bba6f4443e7d99f18489a91cf71783a4ff63560546030dd602c9`. GitHub asset digest and anonymous download match the exact tested minified APK. APK/checksum, updated testing notes and a self-authored sample-note screenshot were published; the 1.2 release/assets remain unchanged. Final receipts: artifacts/candidates/1.3.0/github-publication-receipt.json. No Reddit post, Play upload, production signing key or source publication occurred. See RELEASE_1_3.md for tests and compatibility limits.

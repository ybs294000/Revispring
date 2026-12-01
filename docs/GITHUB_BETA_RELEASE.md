# Release channels and artifact identity

The native source repository is [Revispring](https://github.com/ybs294000/Revispring). Public sideload packages are distributed separately through [Revispring-beta releases](https://github.com/ybs294000/Revispring-beta/releases). Published artifacts and their checksums are immutable; a newer version receives a new release and asset name.

## Preserved public builds

| Version | Release | APK bytes | SHA256 |
| --- | --- | --- | --- |
| 1.3.0 beta | [v1.3.0-beta.1](https://github.com/ybs294000/Revispring-beta/releases/tag/v1.3.0-beta.1) | 5,064,746 | `7f588b517999bba6f4443e7d99f18489a91cf71783a4ff63560546030dd602c9` |
| 1.2.0 test | [v1.2.0-beta.1](https://github.com/ybs294000/Revispring-beta/releases/tag/v1.2.0-beta.1) | 2,276,634 | `803a0869b78283ea8b8f87a8d49efcb1e34f39ed0e6efa0609ea5d6953b03c01` |

Both public packages were downloaded anonymously and matched their tested local bytes and GitHub asset digests. A checksum identifies an artifact; it is not an independent security certification. The development signing identity is separate from production Play signing.

Current 1.4 artifact identity and acceptance are recorded in [RELEASE_1_4.md](RELEASE_1_4.md). Device feedback uses [the phone checklist](PHONE_TEST_1_4.md). Sideload feedback does not replace store-specific testing eligibility or review.

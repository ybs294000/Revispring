# Android publication setup

Sideload testing does not require a Play Console account. Publication requires a verified developer account, an owner-controlled signing identity, accurate listing and privacy information, and the testing/review steps shown for that account.

## Publication checklist

1. Create and verify the intended developer account through [Play Console](https://play.google.com/console/signup).
2. Complete identity and device verification in the Console. Keep passwords, verification codes, identity documents and payment information outside the repository.
3. Configure the final application identity, upload signing and Play App Signing. Preserve the signing material securely outside version control.
4. Prepare the listing, screenshots, support contact, privacy-policy URL, content rating and Data safety declarations for the exact shipping build.
5. Follow the account's testing-track requirements and collect genuine device feedback before requesting production access.
6. Verify the signed store artifact and update/backup behavior before rollout.

The sideload APK uses a development signature. A differently signed installation can require explicit backup/export and import; do not uninstall the only copy of study data to bypass a signature conflict.

Requirements and review timing are controlled by Google. Consult [account setup](https://support.google.com/googleplay/android-developer/answer/6112435) and [personal-account testing](https://support.google.com/googleplay/android-developer/answer/14151465) for current requirements. Automated emulator tests are product verification and do not replace store testing eligibility.

# Optional store adapter

The distributed 1.4 APK excludes the Play Billing SDK. Its build configuration disables the adapter and contains no billing permission. Ordinary study and all included library tools are available without a store connection.

The repository contains a separate, conditionally compiled Play adapter. It handles signed receipt validation, encrypted no-backup caching, pending/cancelled states, acknowledgement retries, restore and successful-query revocation. Partial callbacks and network errors do not revoke a previously verified cached state. Purchase state and receipt material are excluded from study exports.

Policy and cryptographic tests use synthetic receipts and ephemeral key pairs. They do not establish real Play transaction behavior. Client-only verification cannot provide server-side revocation guarantees and can be bypassed on a modified client. The adapter is not part of the default artifact's runtime acceptance.

Technical references: [integration](https://developer.android.com/google/play/billing/integrate), [security](https://developer.android.com/google/play/billing/security) and [release notes](https://developer.android.com/google/play/billing/release-notes).

# Optional BYOK integration — implementation preparation

This is a design note, not a claim that AI is implemented or live-tested.

Ordinary studying stays offline. Optional AI requires a user-enabled switch, the user's own provider key, a reviewed selection of text and an explicit request. Keys belong in private non-backup storage encrypted using Android Keystore; they never enter study backups, logs or generated content. No developer-owned key or paid backend is introduced.

The first adapter will use OpenAI Responses over a fixed HTTPS endpoint, with server response storage disabled, bounded input/output, no tools, no redirects and explicit cancellation. The model identifier is configurable rather than silently switching to a costlier model. All generated study material needs local validation and a preview before saving; answer-evaluation advice never changes immutable quiz scores automatically. Live API/billing checks remain separate from fake-transport verification.

Official references consulted on 2026-11-28:

- [Developer quickstart](https://developers.openai.com/api/docs/quickstart)
- [Responses creation](https://developers.openai.com/api/reference/resources/responses/methods/create)
- [Structured outputs](https://developers.openai.com/api/docs/guides/structured-outputs)

A successful schema-shaped reply still needs application checks, including incomplete/refusal handling. This feature needs an intentional network-permission and release/privacy-document update before shipping; its current absence is preserved until actual integration.

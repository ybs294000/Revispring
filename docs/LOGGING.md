# Logs and workspace hygiene

New build/check execution logs go to logs/phase-six through scripts/run_checks.ps1. Logs are ignored by Git and must not contain credentials or private study content. API tests must redact authorization headers, keys, prompts and personal responses. No account password is stored in project files.

212 legacy root .log files were moved without deletion to logs/legacy-root on2026-11-26. index.json maps each old filename to its new path and SHA256. Older documentation referring to a bare phase*.log filename can resolve it through this index. Historical artifacts/work logs, APKs, receipts and verification outputs remain preserved in place to keep evidence links intact.

Source, schemas, synthetic fixtures, scripts and documentation are tracked. Build caches, downloaded tooling, app outputs, local SDK configuration, logs and signing material are not. Do not recursively delete/move a computed Windows path without verifying its resolved location stays inside the intended project subdirectory. Cleanup must preserve the verified1.3 release and current checkpoints.

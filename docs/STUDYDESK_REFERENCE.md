# Legacy StudyDesk format reference

StudyDesk is a separate Flutter project at [ybs294000/StudyDesk](https://github.com/ybs294000/StudyDesk), inspected at commit262af8b. Its code and assets are not embedded in Revispring. Revispring is a native Kotlin/Compose application with Room and an independent JVM engine.

StudyDesk wrappers such as `studydesk_version`, `type` and `content` are distinct from Revispring's versioned `format: studyapp` payload. Similar workflows do not imply binary/schema or scheduling compatibility. Legacy-format conversion requires explicit validated mappings and fixtures; no silent converter is included.

Supported current transfers are documented in [import/export](IMPORT_EXPORT.md), [Markdown import](MARKDOWN_IMPORT.md) and [Anki compatibility](ANKI_COMPATIBILITY.md). Reference-project feature descriptions are not test evidence for either application.

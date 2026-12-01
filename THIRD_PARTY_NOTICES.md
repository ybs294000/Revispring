# Third-party notices

The root MIT license covers Revispring project code. It does not replace third-party licenses or ownership of imported study material. Dependency versions are pinned in [the Gradle catalog](gradle/libs.versions.toml).

| Component | Purpose | License and notice |
| --- | --- | --- |
| AndroidX, Compose, Room, DataStore, WorkManager and Media3 | Android UI, storage, background work and media | [Apache 2.0](docs/licenses/Apache-2.0.txt); upstream module notices apply |
| Kotlin, kotlinx libraries and Dagger/Hilt | Language, serialization, concurrency and dependency injection | [Apache 2.0](docs/licenses/Apache-2.0.txt); upstream module notices apply |
| KaTeX | Offline mathematics rendering | [Bundled MIT notice](app/src/main/assets/math/LICENSE) |
| mhchem extension | Offline chemistry notation | [MIT adaptation and inherited Apache 2.0 attribution](docs/licenses/mhchem-notices.txt), [Apache 2.0](docs/licenses/Apache-2.0.txt) |
| KaTeX fonts | Unmodified bundled mathematical fonts | [SIL OFL 1.1](docs/licenses/OFL-1.1.txt), [font copyrights and reserved names](docs/licenses/KaTeX-font-notices.txt) |
| commonmark-java | Markdown parsing | [BSD 2-Clause](docs/licenses/commonmark-java-BSD-2-Clause.txt) |
| jsoup | Safe HTML parsing | [MIT](docs/licenses/jsoup-MIT.txt) |
| zstd-jni | Compressed Anki package interoperability | [BSD 2-Clause](docs/licenses/zstd-jni-BSD-2-Clause.txt) |
| Zstandard | Native compression used by zstd-jni | [BSD 3-Clause](docs/licenses/zstandard-BSD-3-Clause.txt) |

License texts and component notices are retained in this repository and supplied with release downloads in the notices archive. Bundled unmodified fonts also retain their copyright and license declarations in their metadata; KaTeX retains its bundled MIT notice. The Android platform, system WebView, document providers and optional external AI provider operate under their respective terms. Official Anki is an independent development verification tool; its application code is not bundled into Revispring. Imported user content retains its original ownership and permissions.

License sources: [AndroidX](https://android.googlesource.com/platform/frameworks/support/+/androidx-main/LICENSE.txt), [Kotlin](https://github.com/JetBrains/kotlin/blob/master/license/LICENSE.txt), [Dagger](https://github.com/google/dagger/blob/master/LICENSE.txt), [commonmark-java](https://github.com/commonmark/commonmark-java/blob/main/LICENSE.txt), [jsoup](https://jsoup.org/license), [zstd-jni](https://github.com/luben/zstd-jni/blob/master/LICENSE), [Zstandard](https://github.com/facebook/zstd/blob/dev/LICENSE).

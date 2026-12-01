# PDF study workspace

PDF documents belong to a subject and optional chapter. Verified originals remain immutable in private storage; reading position, page bookmarks, highlights and annotations are sidecar study data. Full native ZIP backups retain originals and sidecars. Selected document sharing retains bookmarks/annotations and resets personal reading position unless history is requested.

Rendering and extraction run off the UI thread with bounded bitmap sizes. Page navigation, zoom and bookmarks work independently of extractable text. Supported passages and selected regions can become editable notes or flashcards with stable source-page citations and optional cropped images. No network connection or storage-wide permission is required.

## Text-selection boundary

Newer Android versions can expose PDF text; older versions and scanned/image-only pages use a cropped region or manually entered excerpt. Native extraction is not reliably word-accurate. Guarded line selection uses bounded search geometry: at most 200 lines/page,1,000 characters/line and20,000 excerpt characters. Results include an editable preview and apply only while page, selection and prior excerpt still match. OCR and unrestricted PDF editing are outside the implementation.

Internal citations resolve validated document IDs and bounded page numbers through native navigation. Arbitrary external links remain blocked. Exporting the original file does not embed sidecar annotations. [Printable study exports](PRINTING.md) are a separate feature. Password-protected or unusual PDFs can be rejected with an error.

Native tests cover immutable bytes/pixels, crops, corruption repair, sidecar persistence, recreation, delayed extraction and fresh bundle restoration. [Verification](VERIFICATION.md) records actual release acceptance; [phone checks](PHONE_TEST_1_4.md) cover personal documents and device behavior.

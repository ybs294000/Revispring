# Printable study content

Print notes/revision sheets, bounded flashcard/Q&A ranges and quiz worksheets through Android's PrintManager, including Save as PDF. Answer/hint inclusion is explicit. Output uses white paper colours independently of the app theme, retains offline maths and verified private images, and removes interactive internal links.

## Resource and lifecycle contract

A worker builds an immutable bounded snapshot. Excessive ranges/text reject rather than silently omitting content. Rendering waits for bundled fonts, images and visual readiness; math errors appear before source fallback is allowed.

Preview and print-adapter owners pin referenced images until release. Limits are 200 unique files, 64 MiB and50 million original pixels. A new request cannot destroy a view owned by an existing print job. Ordinary printing retains the preview until framework finish. Owner disposal cancels layout/write signals, finishes the delegate idempotently and releases the view/pins; late framework calls receive cancellation. Printing is not promised to continue through every activity recreation.

After process restart, recovery releases only recognized print-job pins absent from the live registry. Draft/import pins remain protected. Releasing a pin does not itself delete bytes; coherent storage maintenance still checks library/history references.

## Verification

Native tests drive the actual system print/destination flow, reopen generated PDFs with PdfRenderer and inspect original image pixels, complex formula output and supported text. Cancellation and owner disposal have separate coverage. Save as PDF acceptance does not establish physical-printer compatibility. Actual results are recorded in [verification](VERIFICATION.md).

References: [HTML printing](https://developer.android.com/training/printing/html-docs), [PrintDocumentAdapter](https://developer.android.com/reference/android/print/PrintDocumentAdapter).

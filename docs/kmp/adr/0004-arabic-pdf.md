# ADR-0004: Arabic PDF on desktop

- Status: **Accepted**: option B, PDFBox with Java's text shaping
- Date: 2026-12-23
- Task: K6.1
- Owner approval: given on 2026-12-23

## Context

Android writes its PDFs with the platform class `PdfDocument`, which does not exist on desktop. The desktop needs
connected Arabic letters, the right order of numbers inside Arabic text, text that can be searched and copied, and the
same pages as Android. Our layout engine (`util/pdf`) decides every position; only measuring and drawing are Android code.

## Options

| | Result |
|---|---|
| A. Skia's PDF writer through Skiko | **Not possible.** No published Skiko checked (0.144.6, which we use, to 0.158.0) has a PDF class, and the native library of 0.144.6 has no PDF code |
| B. PDFBox writes the file, **Java** (`java.desktop`) shapes the text | Works, see below |
| C. PDFBox writes the file, **Skia** (Skiko) shapes the text | Works with the same results |
| D. HTML to PDF (openhtmltopdf) | Not built: it has its own layout, so pages could not be identical to Android. Last release 2021 |
| E. iText | Not built: AGPL or a paid licence |
| F. Pages as images | Not built: no searchable text, so the verifier cannot pass |

## Spike (throwaway worktree on `0f11653`, not merged)

The engine and the three generators ran on desktop **unchanged**, on top of small stand-ins for the Android classes.
PDFBox receives glyph numbers that are already shaped, so it needs no Arabic support of its own.

| Check | B (Java) | C (Skia) |
|---|---|---|
| `qa/pdf-verifier`, unchanged, on desktop files made from the inputs of the Android fixtures | 10/10 | 10/10 |
| Layout log (page, block, top, bottom) equal to Android's, 13 documents | 13/13 | 13/13 |
| Needs a native library | no | yes |

- File size 21 to 40 KB with the used part of the font embedded. All 13 documents took about one second.
- PDFBox 3.0.8 adds about 3.9 MB of jars to the desktop app only (Apache 2.0). The Android app does not change.
- Skiko's low-level shaping call crashed the JVM when it was given an empty font provider; Java's call cannot do that.

The Android reference is native Robolectric drawing (SDK 33) of the same inputs. The PDFs that a device made in CI could
not be downloaded here, so files were not compared with files.

## Decision

Option B. It needs no native library, so its tests also run in shared modules without Skiko.

## Conditions for K6.3 and K6.4

1. **Text extraction:** the isolate marks around numbers must be written in visual order, with an invisible space after
   every cell. Without them the verifier drops to 8/10, although the page looks right.
2. **Line breaks:** Java breaks `WEIGHT-WALLET` after the hyphen, Android keeps it whole. The number of lines was equal
   here, but the rule must follow Android, with a test.
3. **Characters outside IBM Plex Sans Arabic:** Hebrew, Cyrillic, some Turkish letters and emoji are missing from the
   font. Android takes them from system fonts; the desktop needs a fallback font as well. Not tried.
4. Extraction shows two small faults: a space inside words such as "التاريخ" and swapped round brackets. Whether the
   Android files have them too is not verified.

Not verified: Windows, printing, Acrobat. The files were drawn with Poppler and read with PDFBox and Poppler.

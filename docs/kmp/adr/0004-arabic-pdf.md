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

Option B. Shaping and writing need no native library.

## Conditions for K6.3 and K6.4

1. **Text extraction:** the isolate marks around numbers must be written in visual order, with an invisible space after
   every cell. Without them the verifier drops to 8/10, although the page looks right.
2. **Line breaks:** Java breaks `WEIGHT-WALLET` after the hyphen, Android keeps it whole. The number of lines was equal
   here, but the rule must follow Android, with a test.
3. **Characters outside IBM Plex Sans Arabic:** Hebrew, Cyrillic, some Turkish letters and emoji are missing from the
   font. Android takes them from system fonts; the desktop needs a fallback font as well. Not tried.
4. Extraction shows two small faults: a space inside words such as "التاريخ" and swapped round brackets. Whether the
   Android files have them too is not verified.

## Result of K6.3

1. **Text extraction:** done as described; the unchanged verifier passes 10/10 on the desktop's files.
2. **Line breaks:** `AndroidLineBreaker` follows Android: no break after a hyphen, whole addresses move to the next line,
   words are shaped one by one. Java's own break rules are older than Android's (they cut before "،"), so the places come
   from ICU inside Skiko, which the desktop app ships with Compose anyway. `android-lines.tsv` holds 736 paragraphs laid
   out by Android's `StaticLayout`: lines and heights are identical, widths differ by at most 0.1 pt + 0.1 %. A test in
   `:salesmanager` keeps the file equal to Android. It turns hinting off, which the app does not do: see the result of K6.4.
3. **Fallback fonts:** Segoe UI, Arial, Segoe UI Symbol and Segoe UI Emoji of Windows, when they allow embedding.
   Hebrew and Cyrillic are tested on Linux with DejaVu. Chinese, Japanese and Korean are not covered: they show the
   "missing character" box.
4. The words and brackets of the test page are now extracted correctly.

Not verified: Windows, printing, Acrobat. The files were drawn with Poppler and read with PDFBox and Poppler.

## Result of K6.4

1. `PdfLayoutTests` (`testing/pdf`) runs in `:salesmanager` with Android's text engine and in `:shared:core-pdf` with the
   desktop's. Page counts and block positions of all 13 test documents are identical; both must equal
   `testing/pdf/layout-reference.tsv`. The PDF verifier checks the page counts of 10 of them in the files of every device lane.
2. **Correction to K6.3:** it said that `Paint` turns hinting off on dense screens. In Android's source that line is
   commented out (Android 7 and the main branch), so phones most likely keep hinting on. Not verified on a phone.
3. **Remaining difference:** with hinting on, Android rounds the widths of letters to whole points; the desktop does not.
   Of the 736 test paragraphs, which include very narrow boxes, 96 then have other line contents and 7 another height
   (line widths differ by 1.5 % in the middle, 11 % at most). So a long name can wrap at another word, and rarely a row
   can get another height. `hinting = HINTING_OFF` in `PdfTextPainter` would remove the difference, but it moves the
   letters in Android's PDF files slightly, so it is the owner's decision. Android's output is unchanged.

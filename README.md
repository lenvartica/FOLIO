# Folio — Universal Document Viewer for Android

**Read. Explore. Organize.**

Made by **Decan Konnect** — *Building Technology for the World.*  
Official website: [https://decankonnect.co.ke](https://decankonnect.co.ke)

---

## Overview

Folio is an offline-first universal document viewer for Android built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room**, **DataStore**, **Storage Access Framework (SAF)**, **Android PdfRenderer / PDFBox**, **Apache Commons Compress**, and **Coil (SVG & GIF)**.

- **100% Local Processing**: No accounts, no telemetry, no automatic uploads.
- **Zero Broad Storage Permissions**: Uses Android Storage Access Framework (`OpenDocument`, `OpenMultipleDocuments`, `CreateDocument`) and `ACTION_VIEW` / `ACTION_SEND` intent filters with `FileProvider`.
- **Modular Document Engine**: Multi-layered `FormatDetector` (magic-byte signatures, ZIP/OOXML/ODF/OLE2 inspection, MIME type, and extension) paired with specialized renderer modules.

---

## Format Compatibility Matrix

### Fully Supported
- **PDF**: `.pdf`, PDF/A variants, password-protected PDFs (interactive password prompt, never bypassed), digital signature detection (preserved read-only), continuous/paged scroll, thumbnails, rotation, zoom, text extraction & search, printing.
- **Microsoft Word & OpenDocument**: `.docx`, `.docm`, `.dotx`, `.dotm`, `.odt`, `.ott`, `.rtf`, `.rtfd` (headings, styled text runs, tables, lists, headers/footers, embedded images, macros ignored/disabled).
- **Spreadsheets**: `.xlsx`, `.xlsm`, `.xltx`, `.xltm`, `.ods`, `.ots`, `.fods`, `.csv`, `.tsv`, `.dif`, `.slk` (multi-worksheet tabs, virtualized grid, row/column headers, cached formula values + formula inspector, frozen panes, CSV export).
- **Presentations**: `.pptx`, `.pptm`, `.ppsx`, `.ppsm`, `.potx`, `.potm`, `.odp`, `.otp`, `.fodp`, `.odg` (slide order & dimensions, slide stage, thumbnails, embedded images, speaker notes, full-screen mode).
- **E-Books & Comics**: `.epub` (EPUB2/EPUB3, cover art, TOC, chapters, Light/Sepia/Dark themes, font/line spacing, DRM guard), `.fb2`, `.cbz`, `.cbt`, `.cb7`.
- **Rich Text, Code & Web Data**: `.txt`, `.md`, `.markdown` (AST + TOC + tables + code blocks), `.log`, `.tex`, `.yaml`, `.yml`, `.toml`, `.ini`, `.cfg`, `.conf`, `.properties`, `.json`, `.jsonl`, `.ndjson`, `.xml`, `.html`, `.htm`, `.xhtml`, `.mhtml`, `.mht` (sanitized offline), `.xps`, `.oxps`.
- **Images**: `.jpg`, `.jpeg`, `.png`, `.webp`, `.gif` (animated), `.bmp`, `.heic`, `.heif`, `.avif`, `.ico`, `.tiff`, `.tif` (multi-page IFD splitting), `.svg` (sanitized offline).
- **Archives**: `.zip`, `.7z`, `.tar`, `.gz`, `.tgz`, `.bz2`, `.xz` (path-traversal & decompression-bomb guards, nested document opening, SAF extraction).

### Partial Support (Extraction / Preview / Header Inspection)
- **Legacy Binary Office**: `.doc`, `.dot`, `.xls`, `.ppt`, `.pps`, `.pot` via pure-Kotlin OLE2/BIFF8/Record parser (macros never executed).
- **Unencrypted Kindle/Palm**: `.mobi`, `.azw`, `.azw3`, `.prc`, `.pdb` (PalmDOC LZ77/uncompressed; DRM-encrypted titles are blocked).
- **Specialized Containers**: `.xlsb` (package metadata), `.rar` / `.cbr` (header inspection), `.pages` / `.numbers` / `.key` (QuickLook preview when present), `.vsdx` / `.vsdm` (Visio page & shape text), `.psd` / `.dng` / `.raw` (Android codec or embedded JPEG preview).

### External App Recommended
- `.kfx` (DRM-protected), `.djvu`, `.djv`, `.chm`, `.ps`, `.eps`, `.wps`, `.wpd`, `.pub`, `.vsd`, `.one`, `.onepkg` — Folio displays format diagnostics and provides an **Open with External App** handoff.

---

## Local Testing

Run all unit and Robolectric tests locally on the JVM (no emulator or ADB required):

```bash
gradle :app:testDebugUnitTest
```

## Build Debug APK

```bash
gradle :app:assembleDebug
```

Output APK: `app/build/outputs/apk/debug/app-debug.apk`

## Build Signed Android App Bundle (AAB)

Configure upload keystore environment variables (`KEYSTORE_PATH`, `STORE_PASSWORD`, `KEY_PASSWORD`) and run:

```bash
gradle :app:bundleRelease
```

Output AAB: `app/build/outputs/bundle/release/app-release.aab`

package com.example.engine

enum class DocumentCategory(val displayName: String) {
    PDF("PDF"),
    WORD("Word"),
    SPREADSHEET("Spreadsheets"),
    PRESENTATION("Presentations"),
    EBOOK("E-Books"),
    TEXT("Text & Code"),
    OPENDOCUMENT("OpenDocument"),
    IMAGE("Images"),
    WEB_DATA("Web & Data"),
    ARCHIVE("Archives"),
    PROPRIETARY("Specialized")
}

enum class SupportTier(val label: String) {
    FULL("Fully Supported"),
    PARTIAL("Partial / Text Extraction"),
    UNSUPPORTED("External App Recommended")
}

enum class DocumentFormat(
    val id: String,
    val displayName: String,
    val extensions: List<String>,
    val mimeTypes: List<String>,
    val category: DocumentCategory,
    val supportTier: SupportTier,
    val description: String
) {
    // PDF
    PDF(
        id = "pdf",
        displayName = "PDF Document",
        extensions = listOf("pdf"),
        mimeTypes = listOf("application/pdf", "application/x-pdf"),
        category = DocumentCategory.PDF,
        supportTier = SupportTier.FULL,
        description = "Portable Document Format including PDF/A, encrypted PDFs, and digitally signed documents."
    ),

    // Microsoft Word
    DOCX(
        id = "docx",
        displayName = "Word Document (DOCX)",
        extensions = listOf("docx", "docm", "dotx", "dotm"),
        mimeTypes = listOf(
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.template",
            "application/vnd.ms-word.document.macroEnabled.12",
            "application/vnd.ms-word.template.macroEnabled.12"
        ),
        category = DocumentCategory.WORD,
        supportTier = SupportTier.FULL,
        description = "OpenXML Word document with headings, tables, lists, hyperlinks, headers, footers, and images."
    ),
    DOC(
        id = "doc",
        displayName = "Legacy Word Document (DOC)",
        extensions = listOf("doc", "dot"),
        mimeTypes = listOf("application/msword"),
        category = DocumentCategory.WORD,
        supportTier = SupportTier.PARTIAL,
        description = "Legacy binary OLE2 Word document. Extracts readable text and metadata safely without executing macros."
    ),

    // Spreadsheets
    XLSX(
        id = "xlsx",
        displayName = "Excel Workbook (XLSX)",
        extensions = listOf("xlsx", "xlsm", "xltx", "xltm"),
        mimeTypes = listOf(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.template",
            "application/vnd.ms-excel.sheet.macroEnabled.12",
            "application/vnd.ms-excel.template.macroEnabled.12"
        ),
        category = DocumentCategory.SPREADSHEET,
        supportTier = SupportTier.FULL,
        description = "OpenXML spreadsheet with multi-sheet navigation, cached formula values, merged cells, and frozen headers."
    ),
    XLS(
        id = "xls",
        displayName = "Legacy Excel Workbook (XLS)",
        extensions = listOf("xls"),
        mimeTypes = listOf("application/vnd.ms-excel"),
        category = DocumentCategory.SPREADSHEET,
        supportTier = SupportTier.PARTIAL,
        description = "Legacy binary BIFF8 Excel spreadsheet. Extracts worksheets and cell values safely."
    ),
    XLSB(
        id = "xlsb",
        displayName = "Excel Binary Workbook (XLSB)",
        extensions = listOf("xlsb"),
        mimeTypes = listOf("application/vnd.ms-excel.sheet.binary.macroEnabled.12"),
        category = DocumentCategory.SPREADSHEET,
        supportTier = SupportTier.PARTIAL,
        description = "Binary Excel package. Displays worksheet names and package metadata; binary BIFF12 cell streams have limited support."
    ),
    CSV(
        id = "csv",
        displayName = "CSV Spreadsheet",
        extensions = listOf("csv"),
        mimeTypes = listOf("text/csv", "text/comma-separated-values"),
        category = DocumentCategory.SPREADSHEET,
        supportTier = SupportTier.FULL,
        description = "Comma-separated values rendered in an interactive virtualized spreadsheet grid."
    ),
    TSV(
        id = "tsv",
        displayName = "TSV Spreadsheet",
        extensions = listOf("tsv"),
        mimeTypes = listOf("text/tab-separated-values"),
        category = DocumentCategory.SPREADSHEET,
        supportTier = SupportTier.FULL,
        description = "Tab-separated values rendered in an interactive virtualized spreadsheet grid."
    ),
    DIF(
        id = "dif",
        displayName = "Data Interchange Format (DIF)",
        extensions = listOf("dif"),
        mimeTypes = listOf("application/x-dif", "text/x-dif"),
        category = DocumentCategory.SPREADSHEET,
        supportTier = SupportTier.FULL,
        description = "Structured DIF tabular data rendered as a spreadsheet."
    ),
    SYLK(
        id = "slk",
        displayName = "Symbolic Link (SYLK)",
        extensions = listOf("slk", "sylk"),
        mimeTypes = listOf("text/x-sylk"),
        category = DocumentCategory.SPREADSHEET,
        supportTier = SupportTier.FULL,
        description = "SYLK spreadsheet interchange file parsed into cell coordinates."
    ),

    // Presentations
    PPTX(
        id = "pptx",
        displayName = "PowerPoint Presentation (PPTX)",
        extensions = listOf("pptx", "pptm", "ppsx", "ppsm", "potx", "potm"),
        mimeTypes = listOf(
            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
            "application/vnd.openxmlformats-officedocument.presentationml.slideshow",
            "application/vnd.openxmlformats-officedocument.presentationml.template",
            "application/vnd.ms-powerpoint.presentation.macroEnabled.12",
            "application/vnd.ms-powerpoint.slideshow.macroEnabled.12"
        ),
        category = DocumentCategory.PRESENTATION,
        supportTier = SupportTier.FULL,
        description = "OpenXML slide deck with slide thumbnails, speaker notes, shapes, images, and full-screen presentation mode."
    ),
    PPT(
        id = "ppt",
        displayName = "Legacy PowerPoint (PPT)",
        extensions = listOf("ppt", "pps", "pot"),
        mimeTypes = listOf("application/vnd.ms-powerpoint"),
        category = DocumentCategory.PRESENTATION,
        supportTier = SupportTier.PARTIAL,
        description = "Legacy binary OLE2 presentation. Extracts slide text records safely without executing macros."
    ),

    // OpenDocument
    ODT(
        id = "odt",
        displayName = "OpenDocument Text",
        extensions = listOf("odt", "ott"),
        mimeTypes = listOf("application/vnd.oasis.opendocument.text", "application/vnd.oasis.opendocument.text-template"),
        category = DocumentCategory.OPENDOCUMENT,
        supportTier = SupportTier.FULL,
        description = "OpenDocument word processing document with headings, tables, lists, and embedded images."
    ),
    ODS(
        id = "ods",
        displayName = "OpenDocument Spreadsheet",
        extensions = listOf("ods", "ots", "fods"),
        mimeTypes = listOf("application/vnd.oasis.opendocument.spreadsheet", "application/vnd.oasis.opendocument.spreadsheet-template"),
        category = DocumentCategory.OPENDOCUMENT,
        supportTier = SupportTier.FULL,
        description = "OpenDocument multi-sheet workbook with cell values and merged spans."
    ),
    ODP(
        id = "odp",
        displayName = "OpenDocument Presentation",
        extensions = listOf("odp", "otp", "fodp", "odg"),
        mimeTypes = listOf(
            "application/vnd.oasis.opendocument.presentation",
            "application/vnd.oasis.opendocument.presentation-template",
            "application/vnd.oasis.opendocument.graphics"
        ),
        category = DocumentCategory.OPENDOCUMENT,
        supportTier = SupportTier.FULL,
        description = "OpenDocument slide deck and vector drawing pages."
    ),

    // E-books
    EPUB(
        id = "epub",
        displayName = "EPUB Digital Book",
        extensions = listOf("epub"),
        mimeTypes = listOf("application/epub+zip"),
        category = DocumentCategory.EBOOK,
        supportTier = SupportTier.FULL,
        description = "EPUB2/EPUB3 e-book with cover art, table of contents, chapter navigation, themes, and search."
    ),
    FB2(
        id = "fb2",
        displayName = "FictionBook (FB2)",
        extensions = listOf("fb2"),
        mimeTypes = listOf("application/x-fictionbook+xml", "text/xml"),
        category = DocumentCategory.EBOOK,
        supportTier = SupportTier.FULL,
        description = "XML-based FictionBook e-book with chapters, annotations, and embedded cover images."
    ),
    COMIC_BOOK(
        id = "comic",
        displayName = "Comic Book Archive",
        extensions = listOf("cbz", "cbt", "cb7"),
        mimeTypes = listOf("application/x-cbz", "application/vnd.comicbook+zip", "application/x-cbt"),
        category = DocumentCategory.EBOOK,
        supportTier = SupportTier.FULL,
        description = "Sequential comic/manga image archive (CBZ, CBT, CB7) with page navigation and zoom."
    ),
    MOBI_AZW(
        id = "mobi",
        displayName = "Kindle / Palm E-Book",
        extensions = listOf("mobi", "azw", "azw3", "prc", "pdb"),
        mimeTypes = listOf("application/x-mobipocket-ebook", "application/vnd.amazon.ebook"),
        category = DocumentCategory.EBOOK,
        supportTier = SupportTier.PARTIAL,
        description = "Unencrypted PalmDOC/MOBI e-book reader. DRM-protected titles are respected and blocked from decryption."
    ),
    CBR(
        id = "cbr",
        displayName = "Comic Book RAR (CBR)",
        extensions = listOf("cbr"),
        mimeTypes = listOf("application/x-cbr", "application/vnd.comicbook-rar"),
        category = DocumentCategory.EBOOK,
        supportTier = SupportTier.PARTIAL,
        description = "RAR comic container. Displays archive entries; solid compressed RAR5 streams require an external extractor."
    ),
    KFX(
        id = "kfx",
        displayName = "Kindle KFX E-Book",
        extensions = listOf("kfx"),
        mimeTypes = listOf("application/vnd.amazon.kfx"),
        category = DocumentCategory.EBOOK,
        supportTier = SupportTier.UNSUPPORTED,
        description = "Proprietary encrypted Amazon KFX container cannot be decrypted without bypassing DRM."
    ),

    // Text & Rich Text
    MARKDOWN(
        id = "markdown",
        displayName = "Markdown Document",
        extensions = listOf("md", "markdown"),
        mimeTypes = listOf("text/markdown", "text/x-markdown"),
        category = DocumentCategory.TEXT,
        supportTier = SupportTier.FULL,
        description = "Markdown document rendered with headings, TOC, tables, code blocks, lists, and text selection."
    ),
    RTF(
        id = "rtf",
        displayName = "Rich Text Format (RTF)",
        extensions = listOf("rtf", "rtfd"),
        mimeTypes = listOf("application/rtf", "text/rtf"),
        category = DocumentCategory.TEXT,
        supportTier = SupportTier.FULL,
        description = "Rich Text Format parsed into styled paragraphs, bold/italic/underline runs, and lists."
    ),
    PLAIN_TEXT(
        id = "txt",
        displayName = "Plain Text / Log",
        extensions = listOf("txt", "log", "tex"),
        mimeTypes = listOf("text/plain", "application/x-tex"),
        category = DocumentCategory.TEXT,
        supportTier = SupportTier.FULL,
        description = "Plain text, log files, and LaTeX source with line wrapping, line numbers, search, and zoom."
    ),
    CONFIG_CODE(
        id = "config",
        displayName = "Structured Config / YAML / TOML",
        extensions = listOf("yaml", "yml", "toml", "ini", "cfg", "conf", "properties"),
        mimeTypes = listOf("text/yaml", "application/x-yaml", "application/toml"),
        category = DocumentCategory.TEXT,
        supportTier = SupportTier.FULL,
        description = "Configuration and markup files with syntax highlighting and line numbers."
    ),

    // Web & Structured Data
    HTML(
        id = "html",
        displayName = "HTML / XHTML / MHTML",
        extensions = listOf("html", "htm", "xhtml", "mhtml", "mht"),
        mimeTypes = listOf("text/html", "application/xhtml+xml", "multipart/related"),
        category = DocumentCategory.WEB_DATA,
        supportTier = SupportTier.FULL,
        description = "Sanitized offline HTML/MHTML document rendered safely with scripts and remote fetches blocked."
    ),
    JSON(
        id = "json",
        displayName = "JSON / JSONL / NDJSON",
        extensions = listOf("json", "jsonl", "ndjson"),
        mimeTypes = listOf("application/json", "application/x-ndjson"),
        category = DocumentCategory.WEB_DATA,
        supportTier = SupportTier.FULL,
        description = "Formatted JSON and line-delimited JSON with syntax coloring and search."
    ),
    XML(
        id = "xml",
        displayName = "XML Document",
        extensions = listOf("xml"),
        mimeTypes = listOf("application/xml", "text/xml"),
        category = DocumentCategory.WEB_DATA,
        supportTier = SupportTier.FULL,
        description = "Pretty-printed XML with syntax highlighting, indentation, and search."
    ),
    XPS(
        id = "xps",
        displayName = "XPS / OXPS Document",
        extensions = listOf("xps", "oxps"),
        mimeTypes = listOf("application/oxps", "application/vnd.ms-xpsdocument"),
        category = DocumentCategory.WEB_DATA,
        supportTier = SupportTier.FULL,
        description = "Open XML Paper Specification fixed-layout pages and embedded resources."
    ),

    // Images
    RASTER_IMAGE(
        id = "image",
        displayName = "Raster Image",
        extensions = listOf("jpg", "jpeg", "png", "webp", "bmp", "heic", "heif", "avif", "ico"),
        mimeTypes = listOf("image/jpeg", "image/png", "image/webp", "image/bmp", "image/heic", "image/heif", "image/avif", "image/x-icon"),
        category = DocumentCategory.IMAGE,
        supportTier = SupportTier.FULL,
        description = "High-resolution image viewer with pinch-to-zoom, rotation, fit modes, and EXIF metadata."
    ),
    GIF_IMAGE(
        id = "gif",
        displayName = "Animated GIF",
        extensions = listOf("gif"),
        mimeTypes = listOf("image/gif"),
        category = DocumentCategory.IMAGE,
        supportTier = SupportTier.FULL,
        description = "Animated GIF playback with zoom, rotation, and metadata inspection."
    ),
    TIFF_IMAGE(
        id = "tiff",
        displayName = "TIFF Scanned Image",
        extensions = listOf("tiff", "tif"),
        mimeTypes = listOf("image/tiff"),
        category = DocumentCategory.IMAGE,
        supportTier = SupportTier.FULL,
        description = "Single and multi-page TIFF document viewer with page navigation and zoom."
    ),
    SVG_IMAGE(
        id = "svg",
        displayName = "Scalable Vector Graphics (SVG)",
        extensions = listOf("svg"),
        mimeTypes = listOf("image/svg+xml"),
        category = DocumentCategory.IMAGE,
        supportTier = SupportTier.FULL,
        description = "Sanitized SVG vector rendering with crisp zoom and script stripping."
    ),
    SPECIALIZED_IMAGE(
        id = "specialized_image",
        displayName = "RAW / PSD / JPEG 2000 Image",
        extensions = listOf("psd", "raw", "dng", "cr2", "nef", "arw", "jp2", "j2k", "jpf", "jpx", "jng"),
        mimeTypes = listOf("image/vnd.adobe.photoshop", "image/jp2", "image/x-adobe-dng"),
        category = DocumentCategory.IMAGE,
        supportTier = SupportTier.PARTIAL,
        description = "Extracts embedded preview/thumbnail or Android-supported DNG/RAW decoding where codec allows."
    ),

    // Archives
    ARCHIVE(
        id = "archive",
        displayName = "Compressed Archive",
        extensions = listOf("zip", "7z", "tar", "gz", "tgz", "bz2", "xz"),
        mimeTypes = listOf(
            "application/zip",
            "application/x-7z-compressed",
            "application/x-tar",
            "application/gzip",
            "application/x-bzip2",
            "application/x-xz"
        ),
        category = DocumentCategory.ARCHIVE,
        supportTier = SupportTier.FULL,
        description = "Secure archive inspector with path-traversal & bomb guards, nested document opening, and extraction."
    ),
    RAR_ARCHIVE(
        id = "rar",
        displayName = "RAR Archive",
        extensions = listOf("rar"),
        mimeTypes = listOf("application/vnd.rar", "application/x-rar-compressed"),
        category = DocumentCategory.ARCHIVE,
        supportTier = SupportTier.PARTIAL,
        description = "Inspects RAR headers and file listings safely. Solid/compressed RAR5 streams require an external extractor."
    ),

    // Additional / Proprietary
    APPLE_IWORK(
        id = "iwork",
        displayName = "Apple iWork Package",
        extensions = listOf("pages", "numbers", "key"),
        mimeTypes = listOf("application/vnd.apple.pages", "application/vnd.apple.numbers", "application/vnd.apple.keynote"),
        category = DocumentCategory.PROPRIETARY,
        supportTier = SupportTier.PARTIAL,
        description = "Inspects embedded QuickLook preview images/PDFs when included in the iWork package."
    ),
    VISIO(
        id = "visio",
        displayName = "Microsoft Visio Drawing",
        extensions = listOf("vsdx", "vsdm", "vsd", "vstx", "vstm"),
        mimeTypes = listOf("application/vnd.visio", "application/vnd.ms-visio.drawing"),
        category = DocumentCategory.PROPRIETARY,
        supportTier = SupportTier.PARTIAL,
        description = "Extracts Visio page labels, shape text, and package metadata for VSDX/VSDM."
    ),
    PROPRIETARY_OTHER(
        id = "proprietary",
        displayName = "Specialized / Proprietary Format",
        extensions = listOf("ps", "eps", "djvu", "djv", "chm", "wps", "wpd", "pub", "one", "onepkg"),
        mimeTypes = listOf(
            "application/postscript",
            "image/vnd.djvu",
            "application/vnd.ms-htmlhelp",
            "application/x-mspublisher",
            "application/onenote"
        ),
        category = DocumentCategory.PROPRIETARY,
        supportTier = SupportTier.UNSUPPORTED,
        description = "Proprietary format with limited or external-only support. Folio displays file diagnostics and opens compatible external apps."
    ),
    UNKNOWN(
        id = "unknown",
        displayName = "Unrecognized Format",
        extensions = emptyList(),
        mimeTypes = emptyList(),
        category = DocumentCategory.PROPRIETARY,
        supportTier = SupportTier.UNSUPPORTED,
        description = "Format could not be matched to a supported document engine."
    );

    companion object {
        fun fromExtension(ext: String): DocumentFormat? {
            val clean = ext.lowercase().trimStart('.')
            return entries.firstOrNull { it != UNKNOWN && clean in it.extensions }
        }

        fun fromMimeType(mime: String?): DocumentFormat? {
            if (mime.isNullOrBlank()) return null
            val normalized = mime.lowercase().substringBefore(';').trim()
            return entries.firstOrNull { it != UNKNOWN && normalized in it.mimeTypes }
        }

        fun fromId(id: String): DocumentFormat =
            entries.firstOrNull { it.id == id } ?: UNKNOWN
    }
}

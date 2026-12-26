# Folio Technical Notes

**Read. Explore. Organize.** — *Made by Decan Konnect*

## Supported Engines

- [x] PDF Renderer & Search (`PdfEngine`)
- [x] Office OpenXML (`DOCX`, `XLSX`, `PPTX`)
- [x] E-Books (`EPUB`, `FB2`, `CBZ`)

| Format | Tier | Notes |
| --- | --- | --- |
| PDF | Full | Encrypted prompt + signatures preserved |
| DOCX | Full | Tables, headers, images, lists |
| ZIP / 7Z | Full | Traversal & bomb protection |

```kotlin
fun greet() = "Hello from Folio by Decan Konnect"
```

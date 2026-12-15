# Reader

The reader is Readium's EPUB navigator. Folio's `ReaderPrefs` map to Readium `EpubPreferences` in
`reader/EpubPrefs.kt`.

| Setting | Values | Readium |
|---|---|---|
| Theme | Light, Sepia, Dark, Black, Custom | `theme`, plus `backgroundColor`/`textColor` for Black and Custom |
| Font | Book, Serif, Sans, Mono, OpenDyslexic, AccessibleDfA, Duospace | `fontFamily` |
| Size, weight | 50–300 %, 40–200 % | `fontSize`, `fontWeight` |
| Line height, paragraph spacing, indent | | `lineHeight`, `paragraphSpacing`, `paragraphIndent` |
| Word and letter spacing | | `wordSpacing`, `letterSpacing` |
| Alignment, hyphenation, ligatures | | `textAlign`, `hyphens`, `ligatures` |
| Book's own styles | on/off | `publisherStyles` |
| Layout | Pages or scroll | `scroll` |
| Margins, two columns on wide screens | | `pageMargins`, `columnCount` |
| Dim images in dark themes | | `imageFilter = DARKEN` |
| Tap edges, volume keys, keep screen on, hide system bars | | handled by Folio |
| Codex names | Underline, highlight, off | decorations |

Settings apply to every book unless **Only for this book** is on; then the book keeps its own copy.

Tap the middle of the page for the top and bottom bars (contents, appearance, progress). Tap the edges to turn
pages, if enabled.

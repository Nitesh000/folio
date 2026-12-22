# Architecture

```
FolioActivity (Compose)                 ReaderActivity
  Library ─ Codex browser ─ Settings     Readium EpubNavigatorFragment + Compose overlay
        │                                     │ position (chapter, paragraph)
        └───────────────┬─────────────────────┘
                        ▼
                 AppGraph (lazy singletons)
   Library ── FolioDatabase (SQLite, WAL) ── SqliteCodexStore
   Settings (SharedPreferences JSON)
   ModelManager (DownloadManager, models/ folder)
   CodexService ── Codex (library) ── LlamaEngine (llama.cpp JNI)
                        ▲
                 CodexWorker (WorkManager, one chapter per run)
```

- **AppGraph** builds nothing at startup; each piece is created the first time it is used.
- **Chapters** are linear spine items, counted the same way by Codex (`EpubBook`) and the reader
  (`ChapterMap`), so positions agree.
- **Paragraphs** follow one rule shared by Codex's EPUB parser and the JavaScript the reader runs
  (`Paragraphs.SELECTOR` / `Paragraphs.POSITION_SCRIPT`).
- **The reader** reports its position 400 ms after the page settles: chapter from the locator, paragraph from
  the script (furthest paragraph visible on screen). The position is saved and passed to Codex.
- **CodexService** checks whether the current chapter or the next few are missing. If so it enqueues
  `CodexWorker`, which processes one chapter and enqueues itself again until nothing is needed.
- **Queries** (entries, descriptions, the browser) read SQLite directly with position filters.

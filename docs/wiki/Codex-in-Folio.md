# Codex in Folio

## Spoiler safety in the UI

- Entries open at the reader's position. A tapped name opens at the later of the saved position and the
  paragraph the name is in, so the reader never sees facts from further down the chapter.
- Names are marked only from the paragraph where Codex learned them. An alias revealed at paragraph 40 is not
  marked at paragraph 10.
- The Codex browser uses the book's saved position.
- Selection lookup only matches names visible at the position.

## Processing

- Codex keeps the current chapter and the next *N* (default 2, Settings → Processing) processed.
- Opening a book in the middle (say chapter 639) needs earlier chapters too. That catch-up runs only while
  charging by default.
- The worker runs in the foreground with a notification (chapter, passage, Pause). Each chapter is saved as soon
  as it's done, so stopping it loses at most the chapter in progress.
- Work needs battery not low and storage not low; optionally charging only.
- **Detail** (Quick, Balanced, Detailed) caps how much the model writes per passage, which is most of the time on
  a phone.
- Long-press a book for its Codex card: how many of the chapters you've reached it knows, what it's reading now,
  a time estimate measured on your phone, and **Catch up now** (earlier chapters too, without waiting for the
  charger).

## Going back, starting mid-book

- Reading backwards needs no reset: everything Codex shows is filtered by your current position.
- **Set reading position** (long-press a book) jumps to any chapter, e.g. the one you reached in another app.
  The book opens there and Codex catches up to it.
- **Rebuild Codex** forgets what it learned about the book and starts again, e.g. after switching to a better
  model.

## Export and backup

- **Export** as Markdown (a readable wiki) or JSON, either up to where you are (no spoilers) or everything it has
  read.
- **Back up this Codex** saves everything it knows as a `.folio-codex.json` file. **Restore from a backup** loads
  it on another phone or after a reinstall, without processing the book again. A backup is tied to the exact book
  file; restoring into a different file asks first.

## Descriptions

The sheet shows an instant summary from facts first. If model descriptions are on and a model is available, it
then asks for a rewritten description, cached until new facts appear.

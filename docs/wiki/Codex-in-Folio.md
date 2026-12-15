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
- Each run of the worker processes one chapter, so Android can stop it between chapters without losing work.
- Work needs battery not low and storage not low; optionally charging only.

## Descriptions

The sheet shows an instant summary from facts first. If model descriptions are on and a model is available, it
then asks for a rewritten description, cached until new facts appear.

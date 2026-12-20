# Codex in Folio

## The wiki

Each book's Codex reads like a fan wiki, and everything in it stops where you've read up to.

- **Front page**: the book's masthead, a search bar, featured characters, colourful category cards (each with
  its own sketch: characters, world, groups, power systems, techniques, items, concepts, notes) and the entries
  met most recently.
- **Entry pages**: a header with a portrait, an infobox (aliases, type, rank, affiliation, role, status, origin,
  location, part of, first appearance), contents chips that jump to each section, an overview, then appearance,
  abilities, relationships, members, places within and a chapter-by-chapter history. Names in the text are links.
  Every note is tied to the paragraph it came from; turn on **Settings → Codex & AI model → Paragraph details** to
  see the chapter and paragraph under each one, and a Notes section with everything noted in each chapter.
- **It keeps up while you read**: an open Codex, or an entry open in the reader, fills in as Codex finishes chapters.
- **Category pages** open with a banner illustration. The same bundled set is used for every book; nothing is
  generated per book.
- **Hierarchies are drawn whole.** A power system is a column of realm cards, highest first, with the faces of
  who stands on each stage. Sub-stages nest inside their realm: "Early Earth Fusion", "Earth Fusion (Peak)" and
  "Qi Condensation Layer 7" are grouped by name, shown as a track on the closed card and listed one by one, with
  their people, when it's opened. A stage's page, and the page of anyone holding a rank, shows the ladder with their
  place marked. Places and groups go one level at a time: each place or group is a card with a peek
  at what's inside, tap to go in and Back (or the breadcrumbs) to come out, so a world many levels deep stays
  readable on a phone. Whole map draws everything as one open tree with connecting lines instead.

## Improve this entry

Sometimes a model gets an entry wrong: the wrong role, a mixed-up relation, a description that says too little.
Every entry page has **Improve this entry** under its overview.

1. Tap it. A sheet asks **What's wrong or missing?** You can leave it empty, type a note (up to 400 characters)
   or tap a suggestion such as "Wrong relationships" or "Too short".
2. Tap **Read again and improve**. Codex finds every chapter that mentions the entry (its own notes, notes that
   point at it, the chapter it first appears in), puts first the chapters your note's words point at, and sends
   the model the passages that mention it, with its current notes and your note.
3. The model writes the entry's notes again from those passages. They replace the entry's old notes in those
   chapters; other entries' notes, and everything after your position, stay as they were. The description is
   written afresh, following your note where the facts allow.

Spoiler safety holds: only chapters Codex has already read and that you've reached are used, the chapter you're
in is cut at your paragraph, and every new note is placed at the passage it cites (a note that cites nothing it
was shown goes to the latest passage shown, never earlier). If the model's answer can't be read, nothing changes.

It runs with the same model as processing: on the phone it can take a few minutes, with a provider a few
requests. Progress shows on the page, and the run carries on if you leave it.

## Start, Pause, Stop

Codex is **off for every book** until you tap **Start** on it (on the book's Codex card, on the Codex tab, or in
the reader). Nothing generates when you import or open a book, so a library of thousands of books never floods it.

- It works on **one book at a time**: starting another book pauses the one before.
- **Pause** finishes the chapter in progress, so nothing is wasted, then holds. **Resume** carries on.
- **Stop** ends at once. Both keep everything already built.
- Nothing starts it again by itself (not reading on, not the automatic resume after a provider's limit).
- The notification has Pause and Stop too.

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
- The worker runs in the foreground with a notification (chapter, passage, Pause, Stop). Each chapter is saved as soon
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

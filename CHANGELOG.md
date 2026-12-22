# Changelog

All notable changes are listed here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/)
and versions follow [Semantic Versioning](https://semver.org/).

## [Unreleased]

## [0.1.12] - 2026-12-22

### Fixed

- Pages could stop turning partway through a book until it was closed and opened again. Since 0.1.10, selecting
  text (to copy, highlight, look up…) marked the chapters next to it as having a selection too, and nothing ever
  cleared that, so on reaching one of them every swipe was ignored. Only the page being touched is held now, and
  it's let go as soon as the selection ends.

## [0.1.11] - 2026-12-22

### Fixed

- On phones whose screen can slow down by itself (1–120 Hz LTPO screens), "Lower refresh rate while reading" held
  the screen at 60 Hz. Folio no longer picks a fixed screen mode on Android 15 and later: a page left alone draws
  nothing, and after a few seconds Folio tells the system it needs few frames, so the screen drops as low as the
  phone allows; touching the page brings full speed back at once. The setting is now **Let the screen slow down
  while reading**, still off by default: with it off, a page left alone already draws nothing, and such screens
  drop by themselves.

## [0.1.10] - 2026-12-22

### Added

- Settings → Codex & AI model → **Paragraph details**, off by default. Codex pages no longer list the chapter and
  paragraph under every note, and the chapter-by-chapter Notes section is hidden; turn this on to see both.
- Palettes: Settings → Appearance → Palette recolours the whole app. Folio (paper and ink, in your accent colour)
  stays the default; Library, Catppuccin, Dracula, Nord, Gruvbox, Tokyo Night, Rosé Pine, Everforest, Solarized,
  Festive and Mono each come in a light and a dark version, and Pure black works with all of them.
- App icons: nine new launcher icons next to the classic one (Midnight, Paper, Glacier, Sunset, Holiday, Bold,
  Hairline, Neon, Retro), in Settings → Appearance → App icon. All of them work with themed icons.
- Copy and Search web in the reader's selection menu.
- The phone gives a short buzz when a selection starts in the reader (with Haptic feedback on).
- Reading settings → Behaviour → **Lower refresh rate while reading**, off by default. While the menus are
  hidden Folio asks the screen for its slowest mode; how low it goes is up to the phone.

### Changed

- The Settings tab in Material 3 Expressive's grouped style: pages in rounded groups (Look and feel, Books and
  Codex, Folio) with their icons in shapes of their own, and the switches inside each page grouped the same way.
- Every empty page and list is centred and looks the same (the empty Codex tab was left-aligned).
- An open Codex keeps up while you read: the wiki rebuilds when you move on or Codex finishes another chapter,
  and an entry open in the reader refreshes in place.
- Codex pages stay short in long books. A character read about for hundreds of chapters no longer lists every
  mention: Appearance and personality shows how they were first described and what's changed since, without the
  repeats; History shows the latest events; long lists of relationships, abilities and members show the first
  few. "Show all" under each opens the rest.
- Searching a book's text is instant. Opening a book builds a full-text index of it once, in the background;
  searches then read the index instead of the whole book (a word near the end of a 650-chapter book took
  15–22 seconds before). Searching the Codex by name is quicker too.

### Fixed

- The "add a book" button no longer sits on top of "Add your first book" on an empty library.
- Selecting text in page mode no longer makes the page flicker. Dragging a selection handle could slide the page
  sideways and snap it back over and over (towards the page's last line, or whenever the selection collapsed for
  an instant); the page now holds still while a selection is open.

## [0.1.9] - 2026-12-18

### Added

- **Improve this entry**, on every Codex entry page. When an entry is wrong or thin, tap it, say what's wrong or
  missing if you like ("she's his sister, not his mother", "add her rank"), and Codex reads every passage about
  it again, up to where you are, and rewrites its notes and description. It never reads past your position, and
  a note it can't tie to a passage it was shown is never placed earlier than that passage. It keeps running if you
  leave the page; the entry reloads when it's done and says how many notes it has now.

### Fixed

- An entry's description can no longer show raw JSON when the model answers in the wrong format; the entry keeps
  its summary from facts instead.

## [0.1.8] - 2026-12-16

### Added

- Haptic strength: Settings → Appearance → Haptic feedback now has a Strength slider from 1 (light) to 10 (strong),
  and you feel each step as you drag it. Settings switches and choices tap too. Android's own "Touch feedback"
  switch still turns them off on Android 13 and later.
- Fallback providers have the same controls as the main one: a Provider row with Change, and Choose model to pick
  from the provider's own list, with a search box when it lists many. The header shows one arrow to open it;
  Earlier, Later and Remove sit inside.
- Library shelves: All, Reading, New and Finished chips with counts above your books.

### Changed

- Every page in the app now moves the way the Codex does: a short slide and fade on Material's expressive springs,
  with Back the mirror image of opening, including the back swipe.
- Portraits flying between a list and an entry keep their letters in proportion the whole way, and land exactly
  where they belong: the front page's featured characters are a snapping row instead of a carousel, whose
  drawing effects made the portrait jump at the end.
- Power systems are drawn as realm cards instead of a pyramid, so long names fit at the top too. Sub-stages nest
  inside their realm: Early, Middle, Late and Peak Earth Fusion (or Layers 1 to 9 of Qi Condensation) are one
  realm with a track that shows who holds which stage, and opening it lists each sub-stage with its people.
- The World and Groups pages go one level at a time, so a deep world (realm, continent, kingdom, city, sect)
  stays readable on a phone: each place is a card with a peek at what's inside it; tap to go in, Back or the
  breadcrumbs to come out, and the info button opens its entry. Whole map still shows the full tree at once.
- A new Library home: a larger Continue reading card with a wavy progress line (a still one, so the home screen
  isn't redrawing all the time), the chapter you're on, and Continue and Codex buttons; rounder covers with progress on the cover; a sort menu and a Grid/List switch.

## [0.1.7] - 2026-12-16

### Added

- Start, Pause and Stop for each book's Codex, on the book's Codex card, on the Codex tab and in the notification.
  Pause finishes the chapter in progress so nothing is wasted, then holds; Stop ends at once. Both keep
  everything already built, and nothing starts Codex again by itself (not reading on, not the automatic resume
  after a provider's limit) until you tap Resume or Start. The reader's status line shows when it's paused.
- Fallback AI providers: up to ten, after the main one, in an order you choose (move them up and down, remove
  them). Each has its own provider, key and model, and the same provider can appear more than once, say with a
  second key. When a provider reaches its limit, runs out of credit or fails, Codex moves to the next and tells
  you once with a notification ("Gemini hit its limit · Switching to Fallback 1 · OpenRouter"). It only pauses
  when every provider is resting, and carries on when the first comes back. Each provider shows how it's doing in
  Settings: in use, OK, "Limit reached, retry after 14:30", out of credit, or the error.

### Changed

- Folio's app ID is now `in.thecodingant.folio` (it was `io.github.nitesh000.folio`), ahead of the Play Store.
  Android treats it as a new app: 0.1.7 installs next to the old one rather than over it, so re-add your books
  (export any Codex you want to keep from the old app first), then uninstall the old Folio.
- About shows the maker's picture, and so do the README and the website.
- In dark mode the reader opens dark, from the very first frame: a light page theme turns dark (or black with
  "pure black") while Folio is dark, and the page stays hidden until it's drawn in its colours, so there's no
  white flash. Turn it off with Aa → Page → "Go dark in dark mode", or by picking a light theme there.
- The reader's buttons say what they did: hiding or showing the Codex names shows a short note, and a long
  press on any button shows its name.
- Contents has a search field at the top: type part of a chapter's name or its number and the list narrows as
  you type.
- Codex is off for every book until you tap Start on it, and works on one book at a time: starting another book
  pauses the one before (keeping everything it built). Nothing generates on import or when you open a book, so a
  big library never floods it. Codex already built for your books is kept; tap Start to carry on.
- Codex reads like a fan wiki. Each entry has a header with a portrait, an infobox (aliases, type, rank,
  affiliation, role, status, origin, location, first appearance) and contents that jump to its sections:
  overview, appearance, abilities, relationships, members, places within, and a chapter-by-chapter history.
  "See also" links round it off. People, places and groups named in the text are links. The wiki's front page
  has the book's masthead, a search bar, featured characters, colourful categories and recent arrivals.
  Portraits move from lists into the page. Everything still stops where you've read up to.
- Hierarchies in Codex are drawn whole instead of folder by folder. Each power system is a stepped pyramid,
  lowest stage at the base and highest at the top, with the faces of who stands on each stage; a stage's page,
  and the page of anyone holding a rank, shows the same ladder with their place marked. Places and groups are one
  open tree with connecting lines (realm, kingdom, town; a sect, its halls and its members), every level visible
  at once.
- A fresh About page: the Folio mark on an expressive shape with the version, a card for the maker with
  Buy me a coffee and GitHub, and the project links with icons.
- The app icon is smaller inside its frame, so round and squircle launcher masks no longer cut its edges
  (the themed icon too).
- Releases come as one APK per processor type: `arm64-v8a` for almost every phone, about 5 MB smaller than
  before, and `x86_64` for emulators and Chromebooks, plus a universal APK. Any of them updates an earlier Folio.

## [0.1.6] - 2026-12-16

### Added

- Codex with your own API key: choose where Codex runs (this phone or an AI provider) in Settings → Codex.
  24 providers to pick from (Gemini, OpenAI, Anthropic, OpenRouter, Groq, DeepSeek, Mistral and more, plus
  Ollama, LM Studio or llama.cpp on your own computer). One request reads a whole chapter, up to 8 chapters at
  once, kept inside the provider's requests-per-minute limit; a daily limit and fallback to the phone are optional.
  The key is stored encrypted on the phone.
- When the provider says to slow down, every chapter in flight waits. When its daily quota or the account's credit
  is used up, or it asks for a long wait, Codex stops and starts again by itself when the provider allows (from
  its reset time, or the next day for a daily quota). The Codex card says when.
- Search in the reader: find a chapter by title or number as you type, or search the whole text.
- Highlights and notes: select text and choose Highlight or Note; four colours; all of a book's highlights in one
  list.
- Dictionary: select a word and choose Define. An offline English dictionary (Open English WordNet) downloads
  once, the first time you use it.
- A button in the reader's top bar hides or brings back the Codex names in the text.
- About shows who made Folio, with links to GitHub and Ko-fi.

### Changed

- Material 3 Expressive look: springier motion, rounder shapes and new top bars.
- Pencil-sketch drawings on empty pages.

## [0.1.5] - 2026-12-15

### Added

- Tabs: Library, Codex and Settings sit in a bar at the bottom. The reader stays full screen.
- The Codex tab: every book's Codex on one shelf, with what it knows so far and how far it has caught up.
- A book's Codex is now a small library instead of a search box. Category folders on the front page
  (Characters, World, Groups, Power systems, Techniques, Items, Concepts), and folders inside them built from the
  story itself: characters filed under their sect or clan, places inside places, each power system as a ladder,
  techniques and items by kind. Breadcrumbs show where you are; search is a button in the top bar. Entries open
  as full pages.
- Notes: read exactly what Codex wrote down in each chapter, paragraph by paragraph, and on every entry see the
  chapter and paragraph each fact came from.
- Gemini Nano: on phones that have it built in (through Android AICore), Codex uses it by default: nothing to
  download into Folio, light on battery and memory. Android only lets it run while Folio is on screen, so
  Codex reads as you read; in the background it switches to a downloaded model if there is one, or waits and
  says so. It can be turned off in Settings → Codex & AI model.

### Changed

- Codex is quicker per chapter: it writes shorter notes (at most 6 entries and 2 short facts each per
  passage), skips walk-ons, moods and small talk, reads bigger passages so a chapter takes fewer asks, and no
  longer asks twice when a passage simply had nothing worth noting. "Quick" detail is now the default and the
  detail levels write about half as much as before.

## [0.1.4] - 2026-12-15

### Changed

- Codex reads two passages side by side on phones with 8 GB of RAM or more: each step of the model reads its
  weights once for both, so chapters arrive sooner and cost less battery each. Smaller phones keep one.
- Codex reads earlier chapters without waiting for the charger, in story order from the first chapter, so a
  book you start mid-way fills in from the beginning. The separate "Catch up earlier chapters only while
  charging" switch is gone (it was on by default and held earlier chapters back even with "Only run while
  charging" off); "Only run while charging" is now the one charging setting.
- The model's working memory is about a fifth smaller (4-bit values in the KV cache).
- Codex starts straight away when you set a reading position or tap Catch up now (it no longer queues behind
  a job that is waiting), and live progress shows in the card and notification: "reading the text, 40%",
  then "writing notes, ~300 words", and how long the passage has taken so far.
- If Codex stops, the card says why (the model didn't load, Android refused to start it in the background)
  instead of sitting at 0%. It also says when it's waiting for the charger or a low battery.
- Chapters appear on the library card as soon as each one is saved.

### Fixed

- Back swipes no longer stall: the page follows your finger and, when you let go, finishes the same motion
  instead of freezing for a moment and then jumping.
- Status bar icons stay readable when Folio's theme differs from the phone's (dark icons on a dark app).
- Book covers are described for TalkBack.

## [0.1.3] - 2026-12-15

### Added

- Codex progress on every book (a tick when it's caught up, or a percentage) and a Codex card in the book
  sheet: chapters known of those you've reached, what it's reading now, time to catch up measured on this
  phone, and Catch up now.
- Rebuild Codex; export a Codex as Markdown or JSON (spoiler-free up to your position, or everything); back up
  a Codex to a file and restore it on another phone or after a reinstall.
- Set reading position: jump to any chapter from a searchable list ("639" finds Chapter 639).
- Book details: description, publisher, language, subjects, size; edit them, or find them online (sends only
  the title and author to Google Books, and only when you tap it).
- Add several EPUBs at once, or a library folder whose new EPUBs are added each time Folio opens.
- Uninstalling offers to keep Folio's data, so a reinstall picks up where you left off.
- Codex detail setting (Quick, Balanced, Detailed) under Settings → Codex & model. It caps how much Codex
  writes per passage, which is most of the time on a phone. Balanced is the default.

### Changed

- Cover thumbnails are no longer included in Android backups.

## [0.1.2] - 2026-12-15

### Changed

- Codex is several times faster on the phone: the JSON check only runs when the model's pick doesn't fit,
  answers are compact (no indentation), the shared instructions stay cached between passages, Qwen3 hybrid
  models skip their thinking step, and the prompt asks for fewer, more important entries.
- Codex runs as a foreground job with a notification ("Chapter 12 · passage 2 of 3", Pause). Before, Android
  stopped it after ten minutes and a slow chapter never finished.
- The reader's Codex line shows the chapter and passage being read and how long the rest will take,
  measured on this phone.

## [0.1.1] - 2026-12-15

### Added

- About section in Settings: developer, version, source code, privacy policy, licences.
- Settings pages for Appearance, Reading defaults, Codex & model and About.
- App themes: system, light or dark; six accent colours or wallpaper colours; pure black; serif headings.
- Library: continue-reading card, grid or list, sort, cover size, long-press actions, haptics.

### Changed

- Model downloads use four parallel connections, resume after interruptions and run in the foreground
  with speed, time left and Cancel in the notification.
- Shared-axis page transitions; books open by growing out of their cover.

### Fixed

- Importing a book no longer crashes on Android 9 and 10 (cover thumbnails used an Android 11 API).
- Settings no longer stutters when going back (it polled downloads and read files on the main thread).

## [0.1.0] - 2026-12-15

### Added

- Library: import EPUBs (also "Open with"), covers, continue reading, delete.
- Reader on Readium: themes (light, sepia, dark, black, custom), fonts, size, weight, spacing, margins,
  alignment, pages or scroll, two columns on wide screens, tap zones, volume keys, keep screen on,
  fullscreen, per-book settings, contents, progress slider.
- Codex: names marked in the text, entry sheet on tap or selection, per-book browser (characters, world,
  power systems, techniques, items, concepts), background processing a few chapters ahead.
- On-device model through llama.cpp, with downloads of Apache-2.0 Qwen3 models or any GGUF file.
- CI, signed release builds, Play internal-track upload, GitHub Pages site with privacy policy.

[Unreleased]: https://github.com/Nitesh000/folio/compare/v0.1.12...HEAD
[0.1.12]: https://github.com/Nitesh000/folio/compare/v0.1.11...v0.1.12
[0.1.11]: https://github.com/Nitesh000/folio/compare/v0.1.10...v0.1.11
[0.1.10]: https://github.com/Nitesh000/folio/compare/v0.1.9...v0.1.10
[0.1.9]: https://github.com/Nitesh000/folio/compare/v0.1.8...v0.1.9
[0.1.8]: https://github.com/Nitesh000/folio/compare/v0.1.7...v0.1.8
[0.1.7]: https://github.com/Nitesh000/folio/compare/v0.1.6...v0.1.7
[0.1.6]: https://github.com/Nitesh000/folio/compare/v0.1.5...v0.1.6
[0.1.5]: https://github.com/Nitesh000/folio/compare/v0.1.4...v0.1.5
[0.1.4]: https://github.com/Nitesh000/folio/compare/v0.1.3...v0.1.4
[0.1.3]: https://github.com/Nitesh000/folio/compare/v0.1.2...v0.1.3
[0.1.2]: https://github.com/Nitesh000/folio/compare/v0.1.1...v0.1.2
[0.1.1]: https://github.com/Nitesh000/folio/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/Nitesh000/folio/releases/tag/v0.1.0

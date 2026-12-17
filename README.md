<p align="center">
  <img src="branding/folio-logo.svg" width="120" alt="Folio logo">
</p>

<h1 align="center">Folio</h1>

<p align="center">
  An Android EPUB reader for long novels, with a wiki that never spoils.<br>
  <a href="https://github.com/Nitesh000/folio/actions/workflows/ci.yml"><img src="https://github.com/Nitesh000/folio/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-Apache--2.0-blue" alt="License"></a>
</p>

Folio is made for web novels and long series (Murim, cultivation, fantasy; 30 to 2,000+ chapters). When a
name comes back 400 chapters later, tap it: **Codex** shows who they are, as of exactly where you are in the
book. Nothing from later chapters, nothing from later in the same chapter.

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1.png" width="24%" alt="Folio: long novels, zero spoilers">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2.png" width="24%" alt="Codex never shows what comes next">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3.png" width="24%" alt="A wiki for every book you read">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4.png" width="24%" alt="Power systems, realm by realm">
</p>
<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5.png" width="24%" alt="The world, one place at a time">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/6.png" width="24%" alt="A reader made for long nights">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/7.png" width="24%" alt="Themes and fonts, your way">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/8.png" width="24%" alt="On your phone or with your own AI key">
</p>

## Features

- **Codex, the spoiler-free wiki.** Each book gets a fan-wiki of its own: entry pages with a portrait, an
  infobox, sections and a chapter-by-chapter history, linked names, category pages with illustrated banners, and
  search. Everything stops exactly where you've read up to. An entry looks wrong? **Improve this entry** reads its
  passages again, with your note on what's off, and rewrites it.
- **Hierarchies at a glance.** Power systems as realm cards from the highest to the lowest, with sub-stages
  (Early, Middle, Late, Peak; or Layers 1 to 9) nested inside each realm and the faces of who holds each; places and groups one level at a time (realm › kingdom › town, sect › hall › members), with the whole map a tap away.
- **You decide when it runs.** Codex is off for every book until you tap Start, works on one book at a time, and
  has Pause and Stop that keep everything already built.
- **On your phone or with your own key.** Gemini Nano or a downloaded model on the phone, or an AI provider with
  your own API key (Gemini, OpenAI, Claude, OpenRouter, Groq and more, or your own computer). Add up to ten
  fallback providers: when one hits its limit or runs out of credit, Codex moves to the next and tells you.
- **Tap any name** marked in the text, or select any text, to open its entry.
- **Read your way.** Light, sepia, dark, black and custom themes; fonts including OpenDyslexic; size, weight,
  line height, paragraph and word spacing, margins; pages or scroll; tap zones, volume keys, keep screen on;
  settings for all books or just one. Dark mode is dark from the first frame.
- **Find things.** Search the whole book, filter the chapter list as you type, highlight and take notes, and look
  words up in an offline dictionary.
- **Private.** No accounts, analytics or ads. Books and everything Codex learns stay on your phone (with a
  provider, only the chapter text goes to the provider you chose).
- **Light.** Nothing runs at startup. The model loads only when needed and unloads when idle, and Codex slows
  down or rests when the phone warms up.

## Screenshots

**Codex, the spoiler-free wiki** (shown on *Treasure Island*, public domain)

| Front page | Category | Entry | Entry, dark |
|:-:|:-:|:-:|:-:|
| <img src="docs/screenshots/codex/3-codex-light.png" width="190" alt="Codex front page"> | <img src="docs/screenshots/codex/3c-codex-category-light.png" width="190" alt="A category with its banner"> | <img src="docs/screenshots/codex/4-codex-entry-light.png" width="190" alt="An entry with portrait and infobox"> | <img src="docs/screenshots/codex/4-codex-entry-dark.png" width="190" alt="An entry in dark mode"> |
| **Sections and links** | **History** | **Places** | **Start, Pause, Stop** |
| <img src="docs/screenshots/codex/4b-codex-entry-sections-light.png" width="190" alt="Overview with linked names and relationships"> | <img src="docs/screenshots/codex/4c-codex-entry-history-light.png" width="190" alt="Chapter-by-chapter history"> | <img src="docs/screenshots/codex/4d-codex-place-light.png" width="190" alt="A place entry"> | <img src="docs/screenshots/app/codex-controls-light.png" width="190" alt="Codex paused, with Resume and Stop"> |
| **Ranks and realms** | **The world, one level at a time** | **Inside a place** | **The whole map** |
| <img src="docs/screenshots/codex/16-codex-ladder-light.png" width="190" alt="Power systems: every realm as a card, highest first, with who holds each stage"> | <img src="docs/screenshots/codex/17-codex-world-tree-light.png" width="190" alt="The world's top level: each place as a card with a peek at what's inside"> | <img src="docs/screenshots/codex/17b-codex-world-inside-light.png" width="190" alt="Inside Treasure Island: its places, with breadcrumbs back up"> | <img src="docs/screenshots/codex/17c-codex-world-map-dark.png" width="190" alt="Whole map: every place nested in one open tree"> |
| **Groups** | **Inside a crew** | **A rank on its entry** | |
| <img src="docs/screenshots/codex/18-codex-groups-tree-light.png" width="190" alt="Groups: crews and factions with a peek at their members"> | <img src="docs/screenshots/codex/18b-codex-groups-tree-light.png" width="190" alt="Inside the Hispaniola's crew: the captain's party and the mutineers"> | <img src="docs/screenshots/codex/19-codex-rank-on-entry-light.png" width="190" alt="A character's page showing their realm card, outlined"> | |

**Reading**

| Library | Book | Reader | Reader, dark | Appearance |
|:-:|:-:|:-:|:-:|:-:|
| <img src="docs/screenshots/app/library-light.png" width="150" alt="Library"> | <img src="docs/screenshots/app/book-sheet-light.png" width="150" alt="A book's sheet with its Codex card"> | <img src="docs/screenshots/app/reader-light.png" width="150" alt="Reader in sepia"> | <img src="docs/screenshots/app/reader-dark.png" width="150" alt="Reader in dark mode"> | <img src="docs/screenshots/app/reader-settings-light.png" width="150" alt="Reader appearance settings"> |

**AI providers and the app**

| Provider at its limit | Switching to a fallback | About | About, dark |
|:-:|:-:|:-:|:-:|
| <img src="docs/screenshots/app/provider-limited-light.png" width="190" alt="Provider settings showing Limit reached, retry after"> | <img src="docs/screenshots/app/provider-switch-notification.png" width="190" alt="Notification: Google Gemini hit its limit, switching to Fallback 1"> | <img src="docs/screenshots/app/about-light.png" width="190" alt="About page"> | <img src="docs/screenshots/app/about-dark.png" width="190" alt="About page in dark mode"> |

## Install

Download the APK from [Releases](https://github.com/Nitesh000/folio/releases): `-arm64-v8a.apk` for almost every
phone (the smallest), `-x86_64.apk` for emulators and Chromebooks, or `-universal.apk` if unsure. Google Play is coming.

Then choose where Codex runs in **Settings → Codex & AI model**:

- **On this phone**: Gemini Nano if your phone has it, or download a model (Wi-Fi, 1–2.5 GB) or pick a GGUF
  file you already have.
- **AI provider**: paste your own API key; add fallback providers if you like.

| Model | Size | RAM | Licence |
|---|---|---|---|
| Qwen3 4B Instruct 2507 (Q4_K_M) | 2.5 GB | 8 GB+ | Apache-2.0 |
| Qwen3 1.7B (Q4_K_M) | 1.1 GB | 4 GB+ | Apache-2.0 |

Downloaded models need an ARMv8.2 phone with dot-product support (most phones from 2019 on). Reading, and Codex
with a provider, work everywhere. Then long-press a book and tap **Start** to build its Codex.

## How it fits together

```
app/      Android app: library, reader (Readium), Codex sheets and browser, settings
llama/    llama.cpp through JNI, wrapped as Codex's LlmEngine
codex/    the Codex library (git submodule of Nitesh000/Codex-for-folio)
site/     the GitHub Pages site, privacy policy and terms of service
```

More in [DEVELOPMENT.md](DEVELOPMENT.md) and the [wiki](https://github.com/Nitesh000/folio/wiki) (its pages live in
[docs/wiki](docs/wiki/Home.md) and are published to the wiki from `master`).

## Contributing

Bug reports, ideas and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md). Please report
security issues privately as described in [SECURITY.md](SECURITY.md).

## Made by

<a href="https://github.com/Nitesh000"><img src="docs/branding/maker-avatar.jpg" width="72" height="72" alt="Nitesh000" align="left" style="border-radius: 50%; margin-right: 12px"></a>

Folio is made by [Nitesh000](https://github.com/Nitesh000). If it's useful to you, you can
[buy me a coffee](https://ko-fi.com/nitesh000).
<br clear="left">

## Licence

Copyright 2026 Nitesh Kumar Tudu (Nitesh000). Licensed under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE) for
third-party software.

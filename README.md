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

## Features

- **Codex, the spoiler-free wiki.** Characters, nested places and groups, ordered power systems, techniques,
  items. Built on your phone by a small language model, a chapter or two ahead of you.
- **Descriptions that grow.** Each entry is rewritten as the story goes on, and the newest fact wins.
- **Tap any name** marked in the text, or select any text, to open its entry. Browse the whole Codex per book.
- **Read your way.** Light, sepia, dark, black and custom themes; fonts including OpenDyslexic; size, weight,
  line height, paragraph and word spacing, margins; pages or scroll; tap zones, volume keys, keep screen on;
  settings for all books or just one.
- **Private.** No accounts, analytics or ads. Books and everything Codex learns stay on your phone.
- **Light.** Nothing runs at startup. The model loads only when needed and unloads after 20 seconds idle.
  Codex runs one chapter per background job, never on low battery.

## Install

Download the APK from [Releases](https://github.com/Nitesh000/folio/releases): `-arm64-v8a.apk` for almost every
phone (the smallest), `-x86_64.apk` for emulators and Chromebooks, or `-universal.apk` if unsure. Google Play is coming.
Then open **Settings → Codex model** and download a model (Wi-Fi, 1–2.5 GB) or pick a GGUF file you already have.

| Model | Size | RAM | Licence |
|---|---|---|---|
| Qwen3 4B Instruct 2507 (Q4_K_M) | 2.5 GB | 8 GB+ | Apache-2.0 |
| Qwen3 1.7B (Q4_K_M) | 1.1 GB | 4 GB+ | Apache-2.0 |

Codex needs an ARMv8.2 phone with dot-product support (most phones from 2019 on). Reading works everywhere.

## How it fits together

```
app/      Android app: library, reader (Readium), Codex sheets and browser, settings
llama/    llama.cpp through JNI, wrapped as Codex's LlmEngine
codex/    the Codex library (git submodule of Nitesh000/Codex-for-folio)
site/     the GitHub Pages site and privacy policy
```

More in [DEVELOPMENT.md](DEVELOPMENT.md) and the [docs](docs/wiki/Home.md).

## Contributing

Bug reports, ideas and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md). Please report
security issues privately as described in [SECURITY.md](SECURITY.md).

## Made by

Folio is made by [Nitesh000](https://github.com/Nitesh000). If it's useful to you, you can
[buy me a coffee](https://ko-fi.com/nitesh000).

## Licence

Copyright 2026 Nitesh Kumar Tudu (Nitesh000). Licensed under the [Apache License 2.0](LICENSE). See [NOTICE](NOTICE) for
third-party software.

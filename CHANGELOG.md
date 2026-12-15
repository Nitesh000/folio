# Changelog

All notable changes are listed here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/)
and versions follow [Semantic Versioning](https://semver.org/).

## [Unreleased]

### Added

- Codex detail setting (Quick, Balanced, Detailed) under Settings → Codex & model. It caps how much Codex
  writes per passage, which is most of the time on a phone. Balanced is the default.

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

[Unreleased]: https://github.com/Nitesh000/folio/compare/v0.1.2...HEAD
[0.1.2]: https://github.com/Nitesh000/folio/compare/v0.1.1...v0.1.2
[0.1.1]: https://github.com/Nitesh000/folio/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/Nitesh000/folio/releases/tag/v0.1.0

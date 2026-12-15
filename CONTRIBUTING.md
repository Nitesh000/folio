# Contributing to Folio

Thanks for helping. Folio is a reader first: changes should keep it fast, private, light on battery and free
of spoilers.

## Ways to help

- **Report bugs** with the issue template. For Codex problems, say which model you use and roughly where in the
  book it went wrong. Never paste large parts of a copyrighted book into an issue.
- **Suggest features** with the feature template. Explain the reading problem it solves.
- **Send pull requests.** For anything bigger than a fix, open an issue first so we can agree on the approach.

## Pull requests

1. Fork, then branch from `master`.
2. Follow [DEVELOPMENT.md](DEVELOPMENT.md) to build.
3. Before pushing: `./gradlew spotlessApply :app:lintDebug :app:testDebugUnitTest :app:assembleDebug`.
4. Use a [Conventional Commits](https://www.conventionalcommits.org/) title, e.g. `feat(reader): page curl`,
   `fix(codex): alias marked too early`. CI checks it.
5. Fill in the pull request template. Add screenshots for UI changes.

Codex itself (extraction, spoiler rules, queries) lives in
[Codex-for-folio](https://github.com/Nitesh000/Codex-for-folio); send those changes there.

## Rules of thumb

- **Lazy by default.** Nothing new at app start. Load on first use, release when done.
- **No spoilers, ever.** Anything shown from Codex must be filtered by the reader's position.
- **No tracking.** No analytics, ads or network calls beyond what the privacy policy describes.
- **Keep dependencies few.** Ask before adding a library.

By contributing you agree that your contributions are licensed under the Apache License 2.0, and you agree to
follow the [Code of Conduct](CODE_OF_CONDUCT.md).

# Play Store

Everything the Play Console asks for, ready to paste or upload. The listing text and graphics live in
`fastlane/metadata/android/en-US/`, where the release workflow and fastlane `supply` can read them.

## Before the first upload

- [ ] Google Play developer account (one-time fee).
- [ ] Create the app in Play Console: name **Folio: Novel Reader & Codex**, default language English (United
      States), App, Free. The package name is `in.thecodingant.folio`; it can never change once a build is
      uploaded.
- [ ] Upload the first `.aab` by hand (from the GitHub release) to **Testing → Internal testing**. Google
      doesn't let a service account create an app, so automation starts with the second build.
- [ ] Play App Signing: accept it. Keep the upload key from DEVELOPMENT.md → Releasing safe.
- [ ] New personal developer accounts: run a **closed test with at least 12 testers for 14 days** before
      Production can be requested.
- [ ] After that: a Google Cloud service account with release permissions in Play Console, saved as the
      repository secret `PLAY_SERVICE_ACCOUNT_JSON`. From then on every tagged release goes to the internal track
      by itself (`.github/workflows/release.yml`).

## Main store listing

| Field | Where | Limit |
|---|---|---|
| App name | `fastlane/metadata/android/en-US/title.txt` | 30 |
| Short description | `short_description.txt` | 80 |
| Full description | `full_description.txt` | 4000 |
| What's new (per release) | `changelogs/default.txt` | 500 |

### Graphics

| Asset | File | Size |
|---|---|---|
| App icon | `images/icon.png` | 512 × 512 |
| Feature graphic | `images/featureGraphic.png` | 1024 × 500 |
| Phone screenshots (8) | `images/phoneScreenshots/1.png` … `8.png` | 1080 × 1920 |
| Promo video | `docs/play-store/folio-promo.mp4`, uploaded to YouTube | 1920 × 1080 |

The screenshots are captioned and framed from the app's own store-screenshot run on public-domain *Treasure
Island* (the `store-assets` branch). Their order tells the story: the wiki, spoiler-free facts, hierarchies,
the world tree, the reader, its settings, AI providers, the library.

**Promo video.** Play only takes a YouTube link. Upload `folio-promo.mp4` to YouTube as **Public** or
**Unlisted** (not Private), with ads off, then paste the link under *Store listing → Video*. It's silent: add a
track from the YouTube Audio Library in YouTube Studio if you like.

### Category, tags and contact

- **App category:** Books & Reference.
- **Tags** (Play offers a fixed list; pick up to five of the closest): Book reader, eBook reader, Books,
  Reading, Reference.
- **Contact email:** the address you want shown publicly on the listing (required).
- **Website:** `https://nitesh000.github.io/folio/`
- **Privacy policy:** `https://nitesh000.github.io/folio/privacy.html`
- **Terms of service:** `https://nitesh000.github.io/folio/terms.html`

## App content (Policy → App content)

**Privacy policy:** the URL above.

**Ads:** No, the app doesn't contain ads.

**App access:** All functionality is available without special access (no login). Codex needs a book and
**Start**; mention that in the notes if a reviewer asks.

**Content rating questionnaire:** category *Reference, News, or Educational*. Answer **No** to violence, sexual
content, profanity, drugs, gambling and user interaction. There's no chat, no sharing between users, no location
sharing and no purchases. Folio ships with no books; the reader brings their own.

**Target audience:** 13 and over. Folio isn't designed for children. The books are the reader's own, so
targeting under-13s would bring in the Families policy for content the app can't vet.

**News app:** No. **COVID-19 apps:** No. **Government app:** No. **Financial features:** None.
**Health:** None.

### Data safety

Folio has no server, no analytics and no crash reporting, and the developer receives nothing. Play still counts
anything the app sends off the phone, so declare the one case where book text leaves the device:

- **Does your app collect or share any of the required user data types?** Yes.
- **Data type:** App activity → *Other user-generated content* (the text of book chapters).
  - Collected: **Yes**. Shared: **No** (it goes to an AI provider only because the reader set that provider up
    with their own key; Play exempts user-initiated transfers from "shared").
  - Processed ephemerally: **No** (the provider's own terms apply).
  - Required or optional: **Optional**. Off by default: Codex runs on the phone unless the reader picks an AI
    provider.
  - Purpose: **App functionality**.
- **Is all user data encrypted in transit?** **No.** Cloud providers and downloads use HTTPS, but a model server
  on the reader's own computer (Ollama, LM Studio, llama-server) can be reached over plain HTTP on the home
  network. Answering No is the accurate choice.
- **Can users request their data be deleted?** Yes: everything is on the phone. Stopping Codex, deleting a book
  or uninstalling removes it, and the developer holds none.
- Everything else (location, contacts, identifiers, financial info, photos, audio, messages, web history, device
  IDs, crash logs, diagnostics): **not collected**.

API keys never count as collected: they're stored encrypted on the phone and sent only to their own provider.

## Each release

1. Tag a release (`release.yml`), which builds signed APKs and an AAB.
2. Before the service account is set up: upload the AAB by hand to the track you're testing on.
3. Paste `changelogs/default.txt` (or a fresh note) into *What's new*.
4. Refresh the screenshots if the UI changed. The `store-assets` workflow takes new ones;
   `tools/play-assets/` frames and captions them (see its README).

## Checks

- [ ] `targetSdk` in `app/build.gradle.kts` meets Play's current requirement.
- [ ] Models download in the app; nothing large ships in the AAB.
- [ ] The listing shows no Google Play badge or other brands' marks beyond plain provider names.

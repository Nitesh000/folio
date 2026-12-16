# Developing Folio

## Requirements

- JDK 21 (17 works)
- Android SDK with platform 37.2, build tools 37, NDK `29.0.14206865` and CMake `3.31.6`
  (`sdkmanager "platforms;android-37.2" "build-tools;37.0.0" "ndk;29.0.14206865" "cmake;3.31.6"`)
- About 4 GB of free memory for a build with the native library

## Get the code

```bash
git clone --recurse-submodules https://github.com/Nitesh000/folio.git
cd folio
echo "sdk.dir=$ANDROID_HOME" > local.properties
```

The Codex library is the `codex/` submodule and is built from source as an included Gradle build. If you
work on Codex at the same time, clone [Codex-for-folio](https://github.com/Nitesh000/Codex-for-folio) next to
this repository as `../codex-for-folio` and remove the submodule checkout; Gradle then uses your copy.

## Build and check

```bash
./gradlew :app:assembleDebug           # APK in app/build/outputs/apk/debug
./gradlew :app:installDebug            # to a connected phone
./gradlew spotlessApply                # format (ktlint)
./gradlew :app:lintDebug :app:testDebugUnitTest
```

The first build downloads and compiles llama.cpp (a few minutes). Later builds reuse it.

## Layout

| Path | What |
|---|---|
| `app/src/main/kotlin/.../data` | SQLite database, library, settings, the SQLite `CodexStore` |
| `app/src/main/kotlin/.../reader` | Readium setup, preference mapping, chapter mapping |
| `app/src/main/kotlin/.../codex` | `CodexService` (lazy engine, status, scheduling) and the WorkManager worker |
| `app/src/main/kotlin/.../model` | Model catalog, downloads, import |
| `app/src/main/kotlin/.../ui` | Compose screens: library, reader overlay and sheets, Codex browser, settings |
| `llama/` | llama.cpp JNI bridge (`folio_llama.cpp`) and `LlamaEngine` |
| `site/` | GitHub Pages site and privacy policy |

See [docs/wiki/Architecture.md](docs/wiki/Architecture.md) for how the pieces talk to each other.

## Branches and versions

- `master` is the default branch and always releasable. Work happens on branches and lands through pull
  requests, which must pass CI.
- Versions follow [Semantic Versioning](https://semver.org/): `vMAJOR.MINOR.PATCH`, with `-beta.N` style
  suffixes for pre-releases. A tag on `master` makes a release; the version name comes from the tag and the
  version code from the workflow run number, so it always increases.

## Releasing

Until the upload key secrets below exist, tagged releases are signed with a throwaway debug key and published as
GitHub pre-releases (fine for testing, not for Play; users will need to reinstall once the real key is used).

1. Create an upload key once:
   `keytool -genkeypair -v -keystore upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000`
2. Add repository secrets: `FOLIO_KEYSTORE_BASE64` (`base64 -w0 upload.jks`), `FOLIO_STORE_PASSWORD`,
   `FOLIO_KEY_ALIAS`, `FOLIO_KEY_PASSWORD`. Optional: `PLAY_SERVICE_ACCOUNT_JSON` to upload to the Play
   internal track.
3. Update `CHANGELOG.md`, then tag (`git tag v0.1.0 && git push origin v0.1.0`) or run the Release workflow from the Actions tab with the version.

The release workflow builds signed APKs (one per processor type, arm64-v8a and x86_64, plus a universal one; set
`FOLIO_ABI_SPLITS=true` to build them locally) and an AAB, attaches them to a GitHub release and, if configured,
uploads the AAB to Play as a draft on the internal track. Version code is the workflow run number.

For local release builds put the same values in `keystore.properties` (ignored by git):

```properties
store_file=/path/to/upload.jks
store_password=...
key_alias=upload
key_password=...
```

## Pages

`site/` is deployed to GitHub Pages by `.github/workflows/pages.yml` on every change to `master`. In the
repository settings, set Pages → Source to "GitHub Actions" once.

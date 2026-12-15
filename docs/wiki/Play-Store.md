# Play Store checklist

- [ ] Upload key created and secrets set (see DEVELOPMENT.md → Releasing); Play App Signing enabled
- [ ] AAB from the release workflow uploaded to internal testing
- [ ] Privacy policy URL: `https://nitesh000.github.io/folio/privacy.html`
- [ ] Data safety form: no data collected, no data shared
- [ ] Content rating questionnaire
- [ ] Store listing: icon (512 px, from `branding/folio-logo.svg`), feature graphic, phone screenshots
- [ ] Target API level meets Play's current requirement (`targetSdk` in `app/build.gradle.kts`)
- [ ] Models are downloaded in the app, not bundled (keeps the AAB small)

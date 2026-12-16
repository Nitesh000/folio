# Play Store graphics

`make.sh` turns the app's own screenshots into the Play listing's graphics:

- eight captioned phone screenshots, 1080 × 1920, in a phone frame (`shots.py`),
- the 1024 × 500 feature graphic (`feature.html`),
- with `--video`, a 40-second 1080p promo video (`video.html`, rendered frame by frame by `video.js`).

```sh
git fetch origin store-assets
mkdir -p /tmp/store && git archive origin/store-assets | tar -x -C /tmp/store
tools/play-assets/make.sh /tmp/store/store --video
```

The captions and which screenshot goes with each are at the top of `shots.py` and in `scenes` in
`video.html`. Headlines use Fraunces (SIL Open Font License), downloaded on first run; body text uses Inter.
The screenshots come from public-domain *Treasure Island*, so they're safe to publish.

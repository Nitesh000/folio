"""Copies a store-assets run's screenshots into the README's docs/screenshots and the site's site/screens.

    python3 tools/play-assets/refresh-docs.py <store dir>

<store dir> is the store/ folder of the store-assets branch (git archive origin/store-assets | tar -x -C somewhere).
App shots go in at 720 x 1280, Codex shots at full size, and the site's as 540 x 960 WebP.
"""

import os
import sys

from PIL import Image

store = sys.argv[1]
root = os.path.abspath(os.path.join(os.path.dirname(__file__), "../.."))

APP = {  # docs/screenshots/app/<name> <- store shot
    "library-light": "1-library-light",
    "library-dark": "1-library-dark",
    "book-sheet-light": "2-book-light",
    "reader-light": "5-reader-light",
    "reader-dark": "5-reader-dark",
    "reader-settings-light": "6-reader-settings-light",
    "codex-controls-light": "10b-codex-paused-light",
    "codex-controls-dark": "10b-codex-paused-dark",
    "provider-limited-light": "11-provider-light",
    "provider-limited-dark": "11-provider-dark",
    "provider-switch-notification": "12-notification-light",
    "about-light": "15-about-light",
    "about-dark": "15-about-dark",
}
CODEX = [  # docs/screenshots/codex/<name>, same name in the store run
    "3-codex-light", "3-codex-dark", "3b-codex-browse-light", "3b-codex-browse-dark",
    "3c-codex-category-light", "3c-codex-category-dark", "4-codex-entry-light", "4-codex-entry-dark",
    "4b-codex-entry-sections-light", "4b-codex-entry-sections-dark", "4c-codex-entry-history-light",
    "4c-codex-entry-history-dark", "4d-codex-place-light", "4d-codex-place-dark",
    "16-codex-ladder-light", "16-codex-ladder-dark", "17-codex-world-tree-light", "17-codex-world-tree-dark",
    "17b-codex-world-inside-light", "17c-codex-world-map-dark", "18-codex-groups-tree-light", "18b-codex-groups-tree-light",
    "19-codex-rank-on-entry-light",
]
SITE = {  # site/screens/<name>.webp
    "library": "1-library-light",
    "codex-home": "3-codex-light",
    "codex-category": "3c-codex-category-light",
    "codex-entry": "4-codex-entry-light",
    "codex-sections": "4b-codex-entry-sections-light",
    "codex-ladder": "16-codex-ladder-light",
    "codex-world-tree": "17-codex-world-tree-dark",
    "codex-world-inside": "17b-codex-world-inside-light",
    "codex-entry-dark": "4-codex-entry-dark",
}


def load(name):
    return Image.open(os.path.join(store, name + ".png")).convert("RGB")


for out, name in APP.items():
    load(name).resize((720, 1280), Image.LANCZOS).save(f"{root}/docs/screenshots/app/{out}.png", optimize=True)
for name in CODEX:
    load(name).save(f"{root}/docs/screenshots/codex/{name}.png", optimize=True)
for out, name in SITE.items():
    load(name).resize((540, 960), Image.LANCZOS).save(f"{root}/site/screens/{out}.webp", quality=82, method=6)
print(f"Refreshed {len(APP) + len(CODEX)} README screenshots and {len(SITE)} site screens")

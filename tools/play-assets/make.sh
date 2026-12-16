#!/usr/bin/env bash
# Builds the Play Store graphics from a store-assets run.
#   tools/play-assets/make.sh <store dir> [--video]
# <store dir> is the store/ folder of the store-assets branch
# (git archive origin/store-assets | tar -x -C somewhere).
# Writes fastlane/metadata/android/en-US/images/{featureGraphic.png,phoneScreenshots/1-8.png}
# site/posters/1-8.webp and, with --video, docs/play-store/folio-promo.mp4. Needs node with playwright, python3 and ffmpeg.
set -euo pipefail
here=$(cd "$(dirname "$0")" && pwd)
root=$(cd "$here/../.." && pwd)
store=$(cd "$1" && pwd)
work=$(mktemp -d)
fonts="$here/.fonts"
images="$root/fastlane/metadata/android/en-US/images"

# Fraunces (SIL Open Font License), fetched once into a git-ignored folder.
if [ ! -f "$fonts/fonts.css" ]; then
  mkdir -p "$fonts"
  ua="Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120 Safari/537.36"
  curl -sSL -A "$ua" "https://fonts.googleapis.com/css2?family=Fraunces:opsz,wght@9..144,600;9..144,700&display=swap" \
    -o "$fonts/all.css"
  url=$(python3 -I -c "import re,sys;c=open(sys.argv[1]).read();print(re.findall(r'/\* latin \*/\s*@font-face \{.*?url\((\S+?)\)',c,re.S)[0])" "$fonts/all.css")
  curl -sSL -o "$fonts/fraunces.woff2" "$url"
  printf "@font-face{font-family:'Fraunces';font-weight:100 900;src:url(fraunces.woff2) format('woff2')}\n" >"$fonts/fonts.css"
fi
# Caveat (SIL Open Font License) for the handwritten notes on the screenshots.
if [ ! -f "$fonts/caveat.woff2" ]; then
  ua="Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120 Safari/537.36"
  curl -sSL -A "$ua" "https://fonts.googleapis.com/css2?family=Caveat:wght@700&display=swap" -o "$fonts/caveat.css"
  url=$(python3 -I -c "import re,sys;c=open(sys.argv[1]).read();print(re.findall(r'/\* latin \*/\s*@font-face \{.*?url\((\S+?)\)',c,re.S)[0])" "$fonts/caveat.css")
  curl -sSL -o "$fonts/caveat.woff2" "$url"
fi
grep -q Caveat "$fonts/fonts.css" ||
  printf "@font-face{font-family:'Caveat';font-weight:400 700;src:url(caveat.woff2) format('woff2')}\n" >>"$fonts/fonts.css"

fill() { sed -e "s|__FONTS__|file://$fonts/fonts.css|g" -e "s|__STORE__|file://$store|g" \
  -e "s|__LOGO__|file://$root/branding/folio-logo.svg|g" "$here/$1" >"$work/$1"; }

python3 -I "$here/shots.py" "$store" "$work/shots" "$fonts/fonts.css"
node "$here/render.js" "$work/shots/pages.json"
mkdir -p "$images/phoneScreenshots"
cp "$work"/shots/[1-8].png "$images/phoneScreenshots/"
# Smaller copies for the website's poster row (the README shows the Play images themselves).
mkdir -p "$root/site/posters"
python3 -I -c '
import sys
from PIL import Image
src, dst = sys.argv[1], sys.argv[2]
for i in range(1, 9):
    Image.open(f"{src}/{i}.png").convert("RGB").resize((540, 960), Image.LANCZOS).save(f"{dst}/{i}.webp", quality=84, method=6)
' "$images/phoneScreenshots" "$root/site/posters"

fill feature.html
printf '[{"html":"%s","png":"%s","w":1024,"h":500}]' "$work/feature.html" "$images/featureGraphic.png" >"$work/feature.json"
node "$here/render.js" "$work/feature.json"

if [ "${2:-}" = "--video" ]; then
  fill video.html
  mkdir -p "$root/docs/play-store"
  node "$here/video.js" "$work/video.html" "$root/docs/play-store/folio-promo.mp4"
fi
echo "Play assets written to $images"

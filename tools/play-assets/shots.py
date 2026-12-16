import json, sys, os, html
"""Frames and captions the store screenshots: python3 shots.py <store dir> <out dir> <fonts.css>."""
SRC = sys.argv[1]  # the store/ folder from the store-assets branch
OUT = sys.argv[2]
shots = [
  ("3-codex-light", "light", "CODEX", "A wiki for every book", "Built as you read. It never shows what comes next."),
  ("4-codex-entry-light", "light", "SPOILER-FREE", "Every fact, from the page it came from", "Tagged to its chapter and paragraph, so you only see what you've read."),
  ("19-codex-rank-on-entry-dark", "dark", "HIERARCHIES", "Every rank, at a glance", "Power levels as one ladder, with who stands on each step."),
  ("17-codex-world-tree-dark", "dark", "THE WORLD", "The whole map, every level open", "Realms, cities, sects and crews, nested as one tree."),
  ("5-reader-light", "light", "THE READER", "A reader that gets out of the way", "Pages or scrolling, with names you can tap to see who's who."),
  ("6-reader-settings-light", "light", "MAKE IT YOURS", "Your fonts, your colours", "Sepia, dark, pure black, OpenDyslexic and more, for every book or one."),
  ("11b-fallbacks-light", "light", "YOUR CHOICE", "On your phone, or with your own key", "Runs on-device, or with Gemini, OpenAI and 20 more. Fallbacks take over at a limit."),
  ("1-library-dark", "dark", "NO ADS, NO ACCOUNTS", "Your library, private by design", "Add a pile of EPUBs or a folder. Nothing you read leaves the phone."),
]
os.makedirs(OUT, exist_ok=True)
fonts = os.path.abspath(sys.argv[3])  # a stylesheet with the Fraunces @font-face
pages = []
for i, (name, theme, label, head, sub) in enumerate(shots, 1):
    img = os.path.abspath(f"{SRC}/{name}.png")
    dark = theme == "dark"
    doc = f"""<!DOCTYPE html><html><head><meta charset="utf-8"><link rel="stylesheet" href="file://{fonts}"><style>
*{{box-sizing:border-box;margin:0}}
html,body{{width:1080px;height:1920px;overflow:hidden}}
body{{background:{'linear-gradient(165deg,#24325a 0%,#141b31 70%)' if dark else 'linear-gradient(165deg,#fbf7ef 0%,#f1e6d1 75%)'};
 font-family:Inter,sans-serif;color:{'#f3ede0' if dark else '#1e2a4a'};position:relative}}
.blob{{position:absolute;border-radius:50%;filter:blur(2px)}}
.b1{{width:760px;height:760px;right:-300px;top:-260px;background:radial-gradient(circle,{'rgba(224,178,92,.30)' if dark else 'rgba(232,162,58,.32)'} 0%,transparent 70%)}}
.b2{{width:520px;height:520px;left:-260px;top:1100px;background:radial-gradient(circle,{'rgba(143,164,232,.28)' if dark else 'rgba(169,189,240,.55)'} 0%,transparent 70%)}}
.cap{{position:absolute;left:96px;right:96px;top:118px}}
.pill{{display:inline-block;font-weight:700;font-size:28px;letter-spacing:.14em;padding:12px 26px;border-radius:40px;
 background:{'rgba(224,178,92,.18)' if dark else 'rgba(200,137,42,.14)'};color:{'#f0c873' if dark else '#a8661a'}}}
h1{{font-family:Fraunces,serif;font-weight:650;font-size:88px;line-height:1.04;margin-top:34px;letter-spacing:-.01em}}
p{{font-size:38px;line-height:1.36;margin-top:26px;color:{'#bcc4d8' if dark else '#56607a'}}}
.phone{{position:absolute;left:50%;transform:translateX(-50%);top:640px;width:760px;padding:18px;border-radius:68px;
 background:{'#05070d' if dark else '#1b2236'};box-shadow:0 50px 120px rgba(10,14,30,{.6 if dark else .32}),0 0 0 3px {'#2c3557' if dark else '#2a324a'} inset}}
.phone img{{display:block;width:100%;border-radius:48px}}
.cam{{position:absolute;top:40px;left:50%;width:30px;height:30px;margin-left:-15px;border-radius:50%;background:#05070d}}
</style></head><body>
<div class="blob b1"></div><div class="blob b2"></div>
<div class="cap"><span class="pill">{html.escape(label)}</span><h1>{html.escape(head)}</h1><p>{html.escape(sub)}</p></div>
<div class="phone"><img src="file://{img}"><div class="cam"></div></div>
</body></html>"""
    f = f"{OUT}/shot{i}.html"
    open(f, "w").write(doc)
    pages.append({"html": os.path.abspath(f), "png": os.path.abspath(f"{OUT}/{i}.png"), "w": 1080, "h": 1920})
json.dump(pages, open(f"{OUT}/pages.json", "w"))

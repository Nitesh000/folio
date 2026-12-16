import html
import json
import math
import os
import sys

"""Poster-style store screenshots: python3 shots.py <store dir> <out dir> <fonts.css>.

Each poster is 1080 x 1920 (9:16, what Play shows on phones): a coloured background, a big headline,
a tilted phone with the real screenshot, and one or two parts of the screen lifted out and enlarged,
with a handwritten note. Crops are in screenshot pixels (x0, y0, x1, y1) of the 1080 x 1920 originals.
"""
SRC = os.path.abspath(sys.argv[1])  # the store/ folder from the store-assets branch
OUT = sys.argv[2]
FONTS = os.path.abspath(sys.argv[3])  # Fraunces and Caveat @font-face rules
LOGO = os.path.abspath(os.path.join(os.path.dirname(__file__), "../../branding/folio-logo.svg"))

SLIDES = [
    dict(
        kicker="Novel reader",
        head="Long novels.<br><em>Zero spoilers.</em>",
        sub="An EPUB reader with a wiki that writes itself as you read.",
        bg=("#24306a", "#0d1330"), ink="#f7f1e3", soft="#c3c9e4", accent="#f4bb4f", dark=True,
        hero=True,
        phones=[("1-library-dark", 40, 900, -9, 560), ("3-codex-light", 440, 840, 6, 600)],
        chips=["No ads", "No account", "Works offline"],
    ),
    dict(
        kicker="Spoiler-free",
        head="It only knows<br>what <em>you've read.</em>",
        sub="Every fact is tagged to the chapter and paragraph it came from.",
        bg=("#ffe5e8", "#f2b0bf"), ink="#2b1220", soft="#6e4453", accent="#c0284f",
        phones=[("4-codex-entry-light", 230, 860, -4, 660)],
        callouts=[("4-codex-entry-light", (30, 630, 840, 810), 30, 1230, 1.05, -3),
                  ("4-codex-entry-light", (30, 870, 1060, 1480), 330, 1540, 0.72, 3)],
        notes=[("stops right at your page", 520, 1130, -4, "M640 1185 Q610 1215 560 1232")],
    ),
    dict(
        kicker="Codex",
        head="A wiki that<br><em>writes itself.</em>",
        sub="Characters, places, powers and ties, gathered while you read, on your phone.",
        bg=("#e6f3df", "#b3d9ae"), ink="#14301b", soft="#4b6a50", accent="#2d7a3d",
        phones=[("3-codex-light", 330, 860, 5, 660)],
        callouts=[("3-codex-light", (30, 950, 745, 1500), 34, 1270, 0.84, -4)],
        notes=[("everyone you've met", 60, 1150, -5, "M190 1205 Q200 1240 230 1262")],
    ),
    dict(
        kicker="Power systems",
        head="Who's stronger?<br><em>See it.</em>",
        sub="Every realm as a card, with sub-stages like Early, Late and Peak inside.",
        bg=("#47215f", "#170a22"), ink="#fbeffd", soft="#d4bfdc", accent="#f2a7ff", dark=True,
        phones=[("16-codex-ladder-dark", 200, 860, -5, 680)],
        callouts=[("19-codex-rank-on-entry-light", (60, 522, 1000, 830), 90, 1450, 0.95, 3)],
        notes=[("their rank, as of your chapter", 300, 1760, -3, "M560 1756 Q600 1740 640 1745")],
    ),
    dict(
        kicker="The world",
        head="The whole world,<br><em>mapped.</em>",
        sub="Go in one place at a time: islands, cities, sects and crews.",
        bg=("#11474a", "#061d1e"), ink="#eafaf5", soft="#a9d1c8", accent="#7fe6c6", dark=True,
        phones=[("17b-codex-world-inside-dark", 340, 860, 5, 660)],
        callouts=[("17-codex-world-tree-light", (40, 1010, 1000, 1440), 30, 1320, 0.9, -3)],
        notes=[("a peek at what's inside", 70, 1205, -4, "M240 1262 Q250 1295 280 1318")],
    ),
    dict(
        kicker="The reader",
        head="Made for <em>long<br>nights</em> of reading.",
        sub="Pages or scrolling, with the book's own art, drop caps and type.",
        bg=("#fcf2df", "#ecd0a0"), ink="#2d1a0e", soft="#6f5440", accent="#b5482a",
        phones=[("5-reader-light", 190, 860, -4, 670)],
        callouts=[("5-reader-light", (60, 1090, 450, 1490), 650, 1260, 1.0, 6)],
        notes=[("the book's own art", 640, 1160, 4, "M800 1215 Q820 1240 800 1262")],
    ),
    dict(
        kicker="Make it yours",
        head="Your page,<br><em>your way.</em>",
        sub="Sepia, dark, pure black, OpenDyslexic, and fonts for every taste.",
        bg=("#fff3cc", "#ffd36e"), ink="#2d1d05", soft="#6b5420", accent="#a45608",
        phones=[("6-reader-settings-light", 330, 860, 5, 660)],
        callouts=[("6-reader-settings-light", (30, 1090, 1060, 1300), 24, 1330, 0.9, -3),
                  ("6-reader-settings-light", (30, 1460, 1080, 1580), 90, 1610, 0.84, 2)],
        notes=[("for every book, or just one", 70, 1225, -4, "M300 1280 Q320 1310 340 1328")],
    ),
    dict(
        kicker="Your choice",
        head="On your phone,<br>or <em>your own AI.</em>",
        sub="Runs on-device. Or bring a key for Gemini, OpenAI and 20 more.",
        bg=("#e4e9ff", "#aebcff"), ink="#121a45", soft="#46507e", accent="#3346b5",
        phones=[("11b-fallbacks-light", 220, 860, -4, 670)],
        callouts=[("11b-fallbacks-light", (36, 548, 1044, 786), 80, 1330, 0.92, 3)],
        notes=[("hits a limit? the next one takes over", 150, 1570, -3, "M330 1560 Q350 1535 380 1528")],
    ),
]


def cookie(cx, cy, r, lobes=9, depth=0.075, rot=0):
    pts = []
    for i in range(361):
        a = math.radians(i)
        rr = r * (1 + depth * math.cos(lobes * (a + math.radians(rot))))
        pts.append(f"{cx + rr * math.cos(a):.1f},{cy + rr * math.sin(a):.1f}")
    return "M" + " L".join(pts) + "Z"


def sparkle(x, y, s, fill, op):
    p = "M0,-1 C.12,-.12 .12,-.12 1,0 C.12,.12 .12,.12 0,1 C-.12,.12 -.12,.12 -1,0 C-.12,-.12 -.12,-.12 0,-1Z"
    return f'<path d="{p}" transform="translate({x},{y}) scale({s})" fill="{fill}" opacity="{op}"/>'


def phone(name, left, top, rot, width, dark):
    rim = "#3a4157" if dark else "#2b3247"
    return f"""<div class="phone" style="left:{left}px;top:{top}px;width:{width}px;transform:rotate({rot}deg);--rim:{rim}">
<i class="btn b1"></i><i class="btn b2"></i><img src="file://{SRC}/{name}.png"><div class="cam"></div></div>"""


def callout(name, box, left, top, scale, rot):
    x0, y0, x1, y1 = box
    w, h = (x1 - x0) * scale, (y1 - y0) * scale
    return f"""<div class="call" style="left:{left}px;top:{top}px;width:{w:.0f}px;height:{h:.0f}px;transform:rotate({rot}deg)">
<div style="width:100%;height:100%;background:url(file://{SRC}/{name}.png) {-x0 * scale:.1f}px {-y0 * scale:.1f}px / {1080 * scale:.1f}px auto no-repeat"></div></div>"""


def poster(s):
    dark = s.get("dark", False)
    c1, c2 = s["bg"]
    acc, ink = s["accent"], s["ink"]
    shapes = (
        f'<path d="{cookie(930, 330, 330, rot=10)}" fill="{acc}" opacity="{0.16 if dark else 0.14}"/>'
        f'<path d="{cookie(120, 1500, 260, lobes=7, depth=0.09)}" fill="{ink if not dark else acc}" opacity="0.06"/>'
        + sparkle(1000, 700, 26, acc, 0.9)
        + sparkle(70, 760, 16, acc, 0.6)
        + sparkle(960, 1180, 14, ink, 0.25)
    )
    grain = (
        "url(\"data:image/svg+xml;utf8,<svg xmlns='http://www.w3.org/2000/svg' width='300' height='300'>"
        "<filter id='n'><feTurbulence type='fractalNoise' baseFrequency='.9' numOctaves='2'/></filter>"
        "<rect width='300' height='300' filter='url(%23n)' opacity='.5'/></svg>\")"
    )
    dy = s.get("dy", 0 if s.get("hero") else -170)
    phones = "".join(phone(n, x, y + dy, r, w, dark) for n, x, y, r, w in s["phones"])
    calls = "".join(callout(n, b, x, y + dy, k, r) for n, b, x, y, k, r in s.get("callouts", []))
    notes = "".join(
        f'<div class="note" style="left:{x}px;top:{y + dy}px;transform:rotate({r}deg)">{html.escape(t)}</div>' for t, x, y, r, _ in s.get("notes", [])
    )
    arrows = "".join(
        f'<path d="{d}" fill="none" stroke="{acc}" stroke-width="5" stroke-linecap="round" marker-end="url(#h)"/>'
        for *_, d in s.get("notes", [])
    )
    chips = "".join(f"<span>{html.escape(c)}</span>" for c in s.get("chips", []))
    hero = s.get("hero", False)
    brand = (
        f'<div class="brand big"><img src="file://{LOGO}"><b>Folio</b></div>'
        if hero
        else f'<div class="brand"><img src="file://{LOGO}"><b>Folio</b><span>{html.escape(s["kicker"])}</span></div>'
    )
    return f"""<!DOCTYPE html><html><head><meta charset="utf-8"><link rel="stylesheet" href="file://{FONTS}"><style>
*{{box-sizing:border-box;margin:0}}
html,body{{width:1080px;height:1920px;overflow:hidden}}
body{{background:linear-gradient(170deg,{c1} 0%,{c2} 100%);font-family:Inter,sans-serif;color:{ink};position:relative}}
.grain{{position:absolute;inset:0;background:{grain};opacity:{0.10 if dark else 0.07};mix-blend-mode:overlay}}
svg.deco,svg.arrows{{position:absolute;left:0;top:0;width:1080px;height:1920px}}
.top{{position:absolute;left:88px;right:88px;top:110px}}
.brand{{display:flex;align-items:center;gap:16px}}
.brand img{{width:64px;height:64px;border-radius:18px;box-shadow:0 8px 20px rgba(0,0,0,.25)}}
.brand b{{font-family:Fraunces,serif;font-weight:700;font-size:44px;letter-spacing:-.01em}}
.brand span{{margin-left:10px;font-weight:700;font-size:26px;letter-spacing:.16em;text-transform:uppercase;padding:10px 22px;border-radius:30px;
 color:{acc};background:{acc}22;border:2px solid {acc}55}}
.brand.big img{{width:116px;height:116px;border-radius:30px}}
.brand.big b{{font-size:120px;line-height:1}}
h1{{font-family:Fraunces,serif;font-weight:700;font-size:{104 if hero else 112}px;line-height:1.0;letter-spacing:-.01em;margin-top:{44 if hero else 52}px}}
h1 em{{font-style:normal;color:{acc};background:linear-gradient(transparent 70%,{acc}33 70%,{acc}33 94%,transparent 94%)}}
p.sub{{font-size:40px;line-height:1.32;margin-top:30px;color:{s['soft']};max-width:880px}}
.chips{{display:flex;gap:14px;margin-top:34px}}
.chips span{{font-weight:600;font-size:30px;padding:14px 26px;border-radius:40px;background:{acc};color:{c2}}}
.phone{{position:absolute;padding:18px;border-radius:84px;background:linear-gradient(140deg,var(--rim),#07090f 55%,var(--rim));
 box-shadow:0 60px 120px rgba(0,0,0,{0.55 if dark else 0.30}),0 18px 40px rgba(0,0,0,.25),inset 0 0 0 2px rgba(255,255,255,.12)}}
.phone img{{display:block;width:100%;border-radius:66px}}
.cam{{position:absolute;top:44px;left:50%;width:30px;height:30px;margin-left:-15px;border-radius:50%;background:#05070d;box-shadow:0 0 0 3px #11141c}}
.btn{{position:absolute;right:-7px;width:8px;border-radius:0 4px 4px 0;background:var(--rim)}} .b1{{top:260px;height:120px}} .b2{{top:420px;height:200px}}
.call{{position:absolute;border-radius:34px;overflow:hidden;background:#fff;
 box-shadow:0 0 0 8px {'#ffffff' if not dark else '#ffffff22'},0 40px 90px rgba(0,0,0,{0.55 if dark else 0.32}),0 10px 24px rgba(0,0,0,.18)}}
.note{{position:absolute;font-family:Caveat,cursive;font-weight:700;font-size:52px;line-height:1;white-space:nowrap;
 color:{c1 if not dark else c2};background:{acc};padding:10px 24px 14px;border-radius:22px;box-shadow:0 14px 30px rgba(0,0,0,.28)}}
</style></head><body>
<svg class="deco" viewBox="0 0 1080 1920">{shapes}</svg>
<div class="grain"></div>
<div class="top">{brand}<h1>{s['head']}</h1><p class="sub">{html.escape(s['sub'])}</p>{f'<div class="chips">{chips}</div>' if chips else ''}</div>
{phones}{calls}
<svg class="arrows" viewBox="0 {-dy} 1080 1920"><defs><marker id="h" viewBox="0 0 10 10" refX="6" refY="5" markerWidth="4" markerHeight="4" orient="auto">
<path d="M0,0 L10,5 L0,10 z" fill="{acc}"/></marker></defs>{arrows}</svg>{notes}
</body></html>"""


os.makedirs(OUT, exist_ok=True)
pages = []
for i, s in enumerate(SLIDES, 1):
    f = os.path.abspath(f"{OUT}/shot{i}.html")
    open(f, "w").write(poster(s))
    pages.append({"html": f, "png": os.path.abspath(f"{OUT}/{i}.png"), "w": 1080, "h": 1920})
json.dump(pages, open(f"{OUT}/pages.json", "w"))

# Draws the Dragon Scale item texture in Aseprite through the aseprite-mcp tools (create_canvas / draw_pixels /
# export_sprite), with this folder as the workspace (the MCP server in a session can be stuck on System32): one big
# Ender Dragon scale shaped like a shield (broad top, a two-pixel point), black-purple, a keel ridge down the middle
# (lit side left, shadow side right), one growth line following the outline, a lavender rim where the light (upper
# left) catches it and a glint. Pixels left undrawn stay transparent.
# usage: C:/Users/Carson/aseprite-mcp/.venv/Scripts/python.exe draw_dragon_scale.py
import asyncio, math, os, shutil
from pathlib import Path

ART = Path(__file__).resolve().parent
os.environ['ASEPRITE_WORKSPACE'] = str(ART)
os.environ.setdefault('ASEPRITE_PATH', 'E:/SteamLibrary/steamapps/common/Aseprite/Aseprite.exe')
from aseprite_mcp.tools import canvas, drawing, export  # noqa: E402  (reads the workspace on use)

TEX = ART.parent / 'res' / 'assets' / 'trusty' / 'textures' / 'item' / 'dragon_scale.png'
N = 16
OUTLINE, RIM, GLINT = '#0b0610', '#a874d6', '#efdcff'
BODY = ['#150c1c', '#22142e', '#2f1c40', '#412758', '#583474']   # dark -> light


# Half-widths by row (columns 8 - w .. 7 + w): symmetric round x = 7.5, rows 1-14.
WIDTH = {1: 3, 2: 5, 3: 6, 4: 6, 5: 7, 6: 7, 7: 7, 8: 6, 9: 6, 10: 5, 11: 4, 12: 3, 13: 2, 14: 1}
cells = {(x, y) for y, w in WIDTH.items() for x in range(8 - w, 8 + w)}
# Steps in from the outline (0 on it), for the growth line.
depth = {p: 0 for p in cells if any((p[0] + dx, p[1] + dy) not in cells for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))}
frontier = list(depth)
while frontier:
    nxt = []
    for x, y in frontier:
        for q in ((x + 1, y), (x - 1, y), (x, y + 1), (x, y - 1)):
            if q in cells and q not in depth:
                depth[q] = depth[(x, y)] + 1
                nxt.append(q)
    frontier = nxt
g = {}
for (x, y), d in depth.items():
    if d == 0:   # the outline: the light catches its upper-left run
        g[(x, y)] = RIM if x <= 7 and y <= 7 and (x <= 3 or y <= 2) else OUTLINE
        continue
    s = 3 if x < 7 else 4 if x == 7 else 0 if x == 8 else 2   # keel: lit crest at 7, shadow at 8
    if y >= 10: s = max(0, s - 1)                             # deeper toward the point
    if d == 2 and x != 7: s = max(0, s - 2)                   # the growth line
    g[(x, y)] = BODY[s]
for p in ((4, 3), (5, 3), (3, 4)):   # glint just inside the rim, top left
    g[p] = GLINT


async def main():
    print(await canvas.create_canvas(N, N, 'dragon_scale.aseprite'))
    print(await drawing.draw_pixels('dragon_scale.aseprite', [{'x': x, 'y': y, 'color': c} for (x, y), c in sorted(g.items())]))
    print(await export.export_sprite('dragon_scale.aseprite', 'dragon_scale.png'))
    TEX.parent.mkdir(parents=True, exist_ok=True)
    shutil.copyfile(ART / 'dragon_scale.png', TEX)


asyncio.run(main())

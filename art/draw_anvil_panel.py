"""Trusty's anvil panel and slot-mark GUI sprites (res/assets/trusty/textures/gui/sprites).

Dark theme to sit beside the pack's anvil (Recolourful Containers DARK): black outline, 2 px highlight #7F7F7F
top/left, face #535353, 2 px shadow #252525 bottom/right, vanilla's corner shapes. Nine-slice ones get a .mcmeta, so a
resource pack can retexture any of them. slot/renown_star and slot/milestone are placeholders until the user draws them.
usage: python -I art/draw_anvil_panel.py   (from the repo root)
"""
import json
import os
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'res', 'assets', 'trusty', 'textures', 'gui', 'sprites')
T = (0, 0, 0, 0)


def rgb(h, a=255):
    return ((h >> 16) & 255, (h >> 8) & 255, h & 255, a)


def save(name, im, border=None):
    path = os.path.join(ROOT, name + '.png')
    os.makedirs(os.path.dirname(path), exist_ok=True)
    im.save(path)
    meta = path + '.mcmeta'
    if border is not None:
        with open(meta, 'w') as f:
            json.dump({'gui': {'scaling': {'type': 'nine_slice', 'width': im.width, 'height': im.height, 'border': border}}}, f, indent=2)
            f.write('\n')
    elif os.path.exists(meta):
        os.remove(meta)


def window(hl, face, sh, size=16):
    """Vanilla's container frame: 2-step top-left/bottom-right corners, 3-step top-right/bottom-left ones."""
    w = h = size
    cut = {(0, 0), (1, 0), (0, 1), (w - 1, h - 1), (w - 2, h - 1), (w - 1, h - 2),
           (w - 3, 0), (w - 2, 0), (w - 1, 0), (w - 2, 1), (w - 1, 1), (w - 1, 2),
           (0, h - 3), (0, h - 2), (1, h - 2), (0, h - 1), (1, h - 1), (2, h - 1)}
    im = Image.new('RGBA', (w, h), T)
    inside = lambda x, y: 0 <= x < w and 0 <= y < h and (x, y) not in cut
    for y in range(h):
        for x in range(w):
            if not inside(x, y):
                continue
            edge = any(not inside(x + dx, y + dy) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            if edge:
                im.putpixel((x, y), rgb(0))
            elif x in (w - 3, w - 2) or y in (h - 3, h - 2):
                # the top-right and bottom-left diagonals meet the highlight on a face pixel
                im.putpixel((x, y), rgb(face if (x, y) in ((w - 3, 2), (2, h - 3)) else sh))
            elif (x, y) == (w - 4, h - 4):
                im.putpixel((x, y), rgb(sh))  # vanilla's inner corner pixels
            elif x in (1, 2) or y in (1, 2) or (x, y) == (3, 3):
                im.putpixel((x, y), rgb(hl))
            else:
                im.putpixel((x, y), rgb(face))
    return im


def box(size, outline, face, inner_shadow=None):
    w, h = size
    im = Image.new('RGBA', (w, h), rgb(face))
    for x in range(w):
        im.putpixel((x, 0), rgb(outline))
        im.putpixel((x, h - 1), rgb(outline))
    for y in range(h):
        im.putpixel((0, y), rgb(outline))
        im.putpixel((w - 1, y), rgb(outline))
    if inner_shadow is not None:
        for x in range(1, w - 1):
            im.putpixel((x, 1), rgb(inner_shadow))
        for y in range(1, h - 1):
            im.putpixel((1, y), rgb(inner_shadow))
    return im


def card(outline, glow=None):
    """Perk/keepsake card: an inset box; a coloured outline (and a faint inner glow) marks the chosen or removed one."""
    im = box((8, 8), outline, 0x3E3E3E, 0x343434 if glow is None else glow)
    return im


def slot():
    im = Image.new('RGBA', (18, 18), rgb(0x3B3B3B))
    for i in range(17):
        im.putpixel((i, 0), rgb(0x252525))
        im.putpixel((0, i), rgb(0x252525))
    for i in range(1, 18):
        im.putpixel((i, 17), rgb(0x636363))
        im.putpixel((17, i), rgb(0x636363))
    return im


def column(colours):
    im = Image.new('RGBA', (1, len(colours)))
    for y, c in enumerate(colours):
        im.putpixel((0, y), rgb(c))
    return im


def pip(border, rows):
    im = Image.new('RGBA', (5, 5), rgb(border))
    for y, c in enumerate(rows):
        for x in range(1, 4):
            im.putpixel((x, y + 1), rgb(c))
    return im


def pixels(rows, palette):
    im = Image.new('RGBA', (len(rows[0]), len(rows)), T)
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch != '.':
                im.putpixel((x, y), rgb(palette[ch]))
    return im


if __name__ == '__main__':
    save('anvil_panel/panel', window(0x7F7F7F, 0x535353, 0x252525), 4)
    save('anvil_panel/panel_masterwork', window(0xB27CFF, 0x4A4458, 0x4E2390), 4)
    save('anvil_panel/card', card(0x1E1E1E), 2)
    save('anvil_panel/card_selected', card(0xF0BE3C, 0x6E5520), 2)
    save('anvil_panel/card_removed', card(0xD24A4A, 0x5E2626), 2)
    save('anvil_panel/slot', slot(), 2)
    # XP bar: a dark trough, and a fill shaded light at the top to deep gold at the bottom (stretched sideways only).
    trough = box((8, 6), 0x101010, 0x2E2E2E)
    for x in range(1, 7):
        trough.putpixel((x, 1), rgb(0x1E1E1E))
    save('anvil_panel/bar', trough, 1)
    save('anvil_panel/bar_fill', column([0xFFEB9C, 0xF7C443, 0xE09F1F, 0xA8690C]))
    save('anvil_panel/pip', pip(0x1A1A1A, [0x2C2C2C, 0x353535, 0x353535]))
    save('anvil_panel/pip_filled', pip(0x6B4A08, [0xFFE27A, 0xF2B530, 0xD99418]))
    save('anvil_panel/pip_new', pip(0x1F5E14, [0xB4FF96, 0x5BE03A, 0x3CB024]))
    save('anvil_panel/pip_master', pip(0x8A4FE0, [0x3A2552, 0x2E1D42, 0x2E1D42]))
    # Placeholders for the user's own art.
    save('slot/renown_star', pixels([
        '....o....',
        '...oyo...',
        'oooyyyooo',
        'oyyyyyyyo',
        '.oyyyyyo.',
        '..oyyyo..',
        '.oyyoyyo.',
        '.oyo.oyo.',
        '.oo...oo.',
    ], {'o': 0x3F2A00, 'y': 0xFFC93C}))
    save('slot/milestone', pixels([
        'ooooo',
        'oyyyo',
        'oyyyo',
        'oyyyo',
        'oyyyo',
        'oyyyo',
        'ooooo',
        'oyyyo',
        'oyyyo',
        'ooooo',
    ], {'o': 0x3F1A00, 'y': 0xFFE040}))
    print('sprites written to', os.path.normpath(ROOT))

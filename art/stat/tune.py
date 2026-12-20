# Tuned copies of the user's 9x9 stat symbols (art/stat/user/, never overwritten): one 3-step grey ramp, light from the
# top left, solid shapes. breath, spring, stride and toughness stay the user's own (user 2026-12-12). Writes res/.../gui/sprites/stat/<id>.png. usage: python tune.py
from pathlib import Path
from PIL import Image
RAMP = {'W': (255, 255, 255, 255), 'm': (200, 200, 200, 255), 'd': (128, 128, 128, 255), 'l': (168, 168, 168, 255), '.': (0, 0, 0, 0)}
OUT = Path(__file__).resolve().parents[2] / 'res/assets/trusty/textures/gui/sprites/stat'
ICONS = {
'speed': '''
Wm..Wm...
WWm.WWm..
.WWm.WWm.
..WWm.WWm
...Wm..Wm
..Wmd.Wmd
.Wmd.Wmd.
Wmd.Wmd..
md..md...''',
'reach': '''
...WWWWW.
..W..m..m
.....m...
.....m...
WWWWWWW..
WWWWWWm..
mmmmmmd..
.....d...
.........''',
'swiftness': '''
...WWWWmd
..WWWmd..
.WWWm....
WWWWWWmdd
....WWmd.
...WWmd..
..Wmmd...
.Wmd.....
Wm.......''',
'sturdy': '''
.........
WWWWWWWW.
mmmmmmmmW
.mmmmmmd.
..WWmd...
..WWmd...
.WWWWmd..
dddddddd.
.........''',
'glide': '''
.........
..Wm.Wm..
.WWm.WWm.
WWWm.WWmd
WWm...WWd
WWm...WWd
Wm.....Wd
Wm.....Wd
.m.....d.''',
'thrust': '''
....W....
...WWm...
..WWWmd..
...WWm...
...Wmm...
...Wmm...
...Wmm...
..WWmmd..
..m...d..''',
'plating': '''
.WW...md.
WWWWWWmmd
WWWWWWmmd
WWWWWmmmd
.WWWWmmd.
.WWWmmmd.
.mmmmmmd.
..mmmmd..
...ddd...''',
'steadiness': '''
...WWm...
...W.m...
...WWm...
..WWWmd..
....W....
....W....
W...W...d
Wm..W..md
.mmmmddd.''',
}
for name, grid in ICONS.items():
    rows = grid.strip().splitlines()
    assert len(rows) == 9 and all(len(r) == 9 for r in rows), name
    im = Image.new('RGBA', (9, 9))
    im.putdata([RAMP[c] for r in rows for c in r])
    im.save(OUT / f'{name}.png')

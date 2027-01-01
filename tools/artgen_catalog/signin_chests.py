"""Sign-in rewards. Run python -B -m tools.artgen_catalog.signin_chests to rebuild."""
from pathlib import Path

from tools.artgen_catalog.pocket_gui.pngwrite import encode_grid

DEST = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/gtit/textures/gui/signin'

# Outline, chest body (5), metal (4), enamel (4).
INK = "#=-+olMghWabcd"
OAK = "341b18 64321b 98501f c6762b e9a041 ffc964 713b20 bb6920 f4ac30 ffee89 342337 657190 b4cddd f9ffff"
RUBY = "30192b 57223c 952745 cf3854 f36762 ffad6b 814025 d78322 ffd544 fff5a2 471332 a61652 f53b68 ffccd3"
ROYAL = "221631 36214e 532881 7942ad a566d4 d2a6fe 843918 e27d19 ffc634 fff895 172257 165bba 11cce6 b3ffff"

LID = """
........................
......############......
....##WWhhhhhhhhgg##....
...#WhgggggggggggggM#...
..#WhgM##########MghM#..
..#hgM#lloooooool#Mhg#..
.#WhgM#oo++++++oo#MhgM#.
.#hhgM#++++++++++#MhgM#.
.#hggM#----------#MggM#.
.#gWgM#===####===#MgWM#.
.#gggM####Whhg####MggM#.
""".split()
CROWN = """
..........####..........
....######Wddh######....
....#Wh##Whcchh##Wh#....
...#WhhhhhhhhhhhhhgM#...
""".split()
BASE = """
.#hggM#==#gggM#==#MhgM#.
.#hggM#oo+####+oo#MhgM#.
.#gWgM#++++++++++#MgWM#.
.#gggM#----------#MggM#.
.#gggM#++++++++++#MggM#.
.#gggM#----------#MggM#.
.#hggM#==========#MggM#.
.#WhhhhhhhhhhhhhhhhggM#.
.#gggggggggggggggggMMM#.
..####################..
""".split()
KEY = """
.#WWhhhhh#WWWh#hhhhhgg#.
.#ggggggg#h##g#gggggMM#.
.#########g##g#########.
""".split()
GEM = """
.#WWhhhhh#hddg#hhhhhgg#.
.#ggggggg#gcag#gggggMM#.
.#########gabg#########.
""".split()
PLATE = """
.#gWgMh#++++++++#hgWMg#.
.#gggMhg#------#hgMggM#.
.#WhhhhhhhhhhhhhhhhggM#.
.#ghhggggggggggggggghM#.
..####################..
""".split()

# Draw the smaller tab icons at their own resolution so the latch stays legible.
TAB = """
................
....########....
..##Whhhhhgg##..
.#Whg#looo#hgM#.
.#hgM#++++#ggM#.
.#ggM#----#ggM#.
.#gWg#####MgWM#.
.#Whh#hddg#hgM#.
.#####gbcg#####.
.#hgM#gggM#hgM#.
.#ggM+####+ggM#.
.#gWM+----+gWM#.
.#ggM======ggM#.
.#WhhhhhhhhggM#.
..############..
................
""".split()
DIADEM = """
......####......
..####Wcch####..
..#Whhhhhhhhg#..
""".split()

ICONS = {
    "chest_7": (LID + KEY + BASE, OAK),
    "chest_14": (LID + GEM + BASE, RUBY),
    "chest_30": (CROWN + LID[4:] + GEM + BASE[:5] + PLATE, ROYAL),
    "streak": (TAB, RUBY),
    "total": (DIADEM + TAB[3:], ROYAL),
}


def generate():
    for name, (rows, colors) in ICONS.items():
        size = 24 if name.startswith("chest_") else 16
        assert len(rows) == size and all(len(r) == size for r in rows)
        palette = {key: tuple(bytes.fromhex(value)) for key, value in zip(INK, colors.split())}
        yield name, encode_grid(size, rows, palette)


if __name__ == "__main__":
    for name, data in generate():
        (DEST / f"{name}.png").write_bytes(data)

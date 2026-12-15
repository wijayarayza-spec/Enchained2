#!/usr/bin/env python3
"""
Generates the Elemental Chains resource pack (textures, 3D models, item
definitions, pack.mcmeta) and zips it to dist/ElementalChains-ResourcePack.zip

Requires: Python 3 + Pillow.   Usage:  python3 tools/generate_resourcepack.py

Texture layout (32x32 per chain, four 16x16 regions):
    A (0,0)   metal links          B (16,0)  glowing details
    C (0,16)  crystals / gems      D (16,16) accent / pendant
Model UV space is 0..16, so the regions are:
    A=[0,0,8,8]  B=[8,0,16,8]  C=[0,8,8,16]  D=[8,8,16,16]
"""
import json
import os
import random
import zipfile

from PIL import Image

ROOT = os.path.dirname(os.path.abspath(__file__))
PACK = os.path.normpath(os.path.join(ROOT, "..", "resourcepack"))
DIST = os.path.normpath(os.path.join(ROOT, "..", "dist"))
NS = "elementalchains"
PACK_FORMAT = 46  # Minecraft 1.21.4 (item model definitions). Newer clients still load it.

A_ORG, B_ORG, C_ORG, D_ORG = (0, 0), (16, 0), (0, 16), (16, 16)
UV_A, UV_B, UV_C, UV_D = [0, 0, 8, 8], [8, 0, 16, 8], [0, 8, 8, 16], [8, 8, 16, 16]


# --------------------------------------------------------------------------
# Pixel helpers
# --------------------------------------------------------------------------
class Tex:
    def __init__(self, size=32):
        self.img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
        self.px = self.img.load()

    def put(self, org, x, y, c):
        if 0 <= x < 16 and 0 <= y < 16:
            self.px[org[0] + x, org[1] + y] = (c[0], c[1], c[2], 255)

    def get(self, org, x, y):
        return self.px[org[0] + x, org[1] + y][:3]


def noise(t, org, colors, rng, streaks=0):
    for y in range(16):
        for x in range(16):
            t.put(org, x, y, rng.choice(colors))
    for _ in range(streaks):
        y, x = rng.randrange(16), rng.randrange(16)
        ln, c = rng.randrange(3, 9), rng.choice(colors)
        for i in range(ln):
            t.put(org, (x + i) % 16, y, c)


def bevel(t, org, light, dark):
    for i in range(16):
        t.put(org, i, 0, light)
        t.put(org, 0, i, light)
        t.put(org, i, 15, dark)
        t.put(org, 15, i, dark)


def stamp(t, org, pattern, cmap, x0, y0):
    for j, row in enumerate(pattern):
        for i, ch in enumerate(row):
            if ch in cmap:
                t.put(org, x0 + i, y0 + j, cmap[ch])


def crystal(t, org, ramp, rng):
    """Faceted gem look: diagonal gradient, facet lines, bright glint."""
    n = len(ramp)
    for y in range(16):
        for x in range(16):
            v = (x * 0.55 + (15 - y) * 0.45) / 15.0
            idx = min(n - 1, int(v * n + rng.random() * 0.6))
            t.put(org, x, y, ramp[idx])
    dark, light = ramp[0], ramp[-1]
    for i in range(16):
        if i % 5 != 4:
            t.put(org, i, i, dark)
            t.put(org, 15 - i, i, ramp[max(0, n - 3)])
    for i in range(4, 8):
        t.put(org, i, 3, light)
        t.put(org, 3, i, light)
    bevel(t, org, light, dark)


def veins(t, org, rng, core, halo, count=5, length=14):
    for _ in range(count):
        x, y = rng.randrange(16), rng.randrange(16)
        for _ in range(length):
            for dx in (-1, 0, 1):
                for dy in (-1, 0, 1):
                    if (dx or dy) and rng.random() < 0.35:
                        t.put(org, x + dx, y + dy, halo)
            t.put(org, x, y, core)
            x = (x + rng.choice((-1, 0, 1, 1))) % 16
            y = (y + rng.choice((-1, 0, 1, 1))) % 16


BOLT = [
    "...###.",
    "..###..",
    ".###...",
    "#######",
    "...###.",
    "..###..",
    ".##....",
    "##.....",
]
DROP = [
    "...#...",
    "..###..",
    "..###..",
    ".#####.",
    "#######",
    "#######",
    "#######",
    ".#####.",
    "..###..",
]
SWIRL = [
    "#########",
    "#.......#",
    "#.#####.#",
    "#.#...#.#",
    "#.#.#.#.#",
    "#.#.###.#",
    "#.#.....#",
    "#.#######",
    "#........",
]
RUNE1 = ["#...#", "#.#.#", "#####", "..#..", "..#.."]
RUNE2 = [".###.", "#...#", "..#..", "#...#", ".###."]


# --------------------------------------------------------------------------
# Per-chain texture painters
# --------------------------------------------------------------------------
def tex_lightning():
    rng, t = random.Random(101), Tex()
    noise(t, A_ORG, [(30, 33, 46), (40, 44, 62), (52, 57, 80), (24, 26, 38)], rng, 6)
    bevel(t, A_ORG, (96, 106, 140), (14, 15, 24))
    stamp(t, A_ORG, BOLT, {"#": (53, 200, 255)}, 4, 4)
    noise(t, B_ORG, [(30, 120, 255), (60, 180, 255), (140, 230, 255), (20, 90, 210)], rng, 5)
    for _ in range(3):
        x, y = rng.randrange(16), 0
        while y < 16:
            t.put(B_ORG, x, y, (240, 252, 255))
            x = max(0, min(15, x + rng.choice((-1, 0, 1))))
            y += 1
    bevel(t, B_ORG, (200, 245, 255), (10, 60, 160))
    crystal(t, C_ORG, [(10, 60, 190), (30, 120, 240), (70, 190, 255), (150, 235, 255), (235, 252, 255)], rng)
    noise(t, D_ORG, [(18, 22, 50), (28, 36, 80), (40, 60, 120)], rng, 4)
    stamp(t, D_ORG, BOLT, {"#": (255, 245, 150)}, 4, 4)
    bevel(t, D_ORG, (120, 170, 255), (8, 10, 30))
    return t.img


def tex_fire():
    rng, t = random.Random(202), Tex()
    noise(t, A_ORG, [(20, 17, 17), (32, 25, 23), (44, 32, 28), (14, 12, 12)], rng, 6)
    veins(t, A_ORG, rng, (255, 150, 30), (150, 45, 10), count=5)
    bevel(t, A_ORG, (80, 55, 45), (8, 6, 6))
    noise(t, B_ORG, [(255, 210, 60), (255, 150, 20), (230, 80, 10), (190, 40, 5)], rng, 8)
    veins(t, B_ORG, rng, (255, 250, 170), (255, 190, 60), count=3, length=10)
    bevel(t, B_ORG, (255, 240, 150), (120, 20, 0))
    crystal(t, C_ORG, [(70, 8, 0), (160, 30, 5), (240, 90, 10), (255, 170, 40), (255, 235, 150)], rng)
    noise(t, D_ORG, [(255, 120, 10), (255, 80, 0), (200, 40, 0), (255, 170, 30)], rng, 6)
    veins(t, D_ORG, rng, (255, 240, 120), (255, 160, 40), count=4, length=8)
    bevel(t, D_ORG, (255, 220, 100), (110, 15, 0))
    return t.img


def tex_water():
    rng, t = random.Random(303), Tex()
    noise(t, A_ORG, [(150, 176, 196), (124, 152, 176), (176, 198, 214), (104, 132, 158)], rng, 6)
    for y in range(2, 16, 4):  # wave lines
        for x in range(16):
            t.put(A_ORG, x, y + (1 if (x // 2) % 2 else 0), (60, 190, 230))
    stamp(t, A_ORG, DROP, {"#": (30, 150, 230)}, 4, 3)
    bevel(t, A_ORG, (225, 240, 250), (70, 95, 120))
    noise(t, B_ORG, [(0, 150, 215), (40, 195, 245), (120, 235, 255), (0, 110, 190)], rng, 6)
    for y in range(1, 16, 3):
        for x in range(16):
            t.put(B_ORG, x, y + (1 if (x // 3) % 2 else 0), (220, 255, 255))
    bevel(t, B_ORG, (230, 255, 255), (0, 70, 140))
    crystal(t, C_ORG, [(5, 50, 150), (15, 100, 210), (40, 170, 240), (110, 225, 255), (210, 250, 255)], rng)
    noise(t, D_ORG, [(200, 235, 245), (170, 220, 240), (230, 250, 255)], rng, 4)
    stamp(t, D_ORG, DROP, {"#": (20, 130, 220)}, 4, 3)
    bevel(t, D_ORG, (255, 255, 255), (90, 160, 200))
    return t.img


def tex_air():
    rng, t = random.Random(404), Tex()
    noise(t, A_ORG, [(204, 211, 222), (226, 232, 240), (186, 196, 210), (214, 222, 232)], rng, 6)
    stamp(t, A_ORG, SWIRL, {"#": (130, 190, 235)}, 3, 3)
    bevel(t, A_ORG, (255, 255, 255), (140, 152, 172))
    noise(t, B_ORG, [(238, 249, 255), (200, 230, 252), (255, 255, 255), (176, 215, 245)], rng, 6)
    stamp(t, B_ORG, SWIRL, {"#": (255, 255, 255)}, 4, 4)
    bevel(t, B_ORG, (255, 255, 255), (150, 195, 235))
    crystal(t, C_ORG, [(120, 170, 235), (170, 210, 250), (215, 238, 255), (245, 252, 255), (255, 255, 255)], rng)
    noise(t, D_ORG, [(150, 205, 245), (190, 225, 250), (225, 242, 255)], rng, 5)
    stamp(t, D_ORG, SWIRL, {"#": (255, 255, 255)}, 3, 3)
    bevel(t, D_ORG, (255, 255, 255), (110, 160, 215))
    return t.img


def tex_earth():
    rng, t = random.Random(505), Tex()
    noise(t, A_ORG, [(58, 52, 46), (74, 66, 58), (46, 42, 38), (96, 70, 44)], rng, 8)
    for _ in range(4):  # rough stone cracks
        x, y = rng.randrange(16), rng.randrange(16)
        for _ in range(8):
            t.put(A_ORG, x, y, (28, 25, 22))
            x = (x + rng.choice((-1, 0, 1))) % 16
            y = (y + rng.choice((0, 1))) % 16
    bevel(t, A_ORG, (120, 108, 94), (22, 20, 18))
    noise(t, B_ORG, [(24, 36, 26), (30, 46, 32), (20, 30, 22)], rng, 4)
    stamp(t, B_ORG, RUNE1, {"#": (110, 255, 130)}, 1, 2)
    stamp(t, B_ORG, RUNE2, {"#": (80, 230, 110)}, 8, 8)
    bevel(t, B_ORG, (90, 200, 100), (10, 20, 12))
    crystal(t, C_ORG, [(10, 80, 35), (25, 135, 60), (60, 200, 95), (140, 245, 160), (225, 255, 230)], rng)
    noise(t, D_ORG, [(92, 62, 38), (112, 78, 46), (74, 50, 30), (130, 92, 56)], rng, 6)
    bevel(t, D_ORG, (160, 120, 80), (45, 30, 18))
    return t.img


XMARK = [
    "#.....#",
    ".#...#.",
    "..#.#..",
    "...#...",
    "..#.#..",
    ".#...#.",
    "#.....#",
]


def tex_remove():
    rng, t = random.Random(707), Tex()
    noise(t, A_ORG, [(66, 68, 78), (80, 82, 94), (54, 56, 64), (92, 94, 106)], rng, 6)
    veins(t, A_ORG, rng, (255, 60, 70), (120, 20, 40), count=4, length=10)
    bevel(t, A_ORG, (130, 132, 146), (28, 28, 36))
    noise(t, B_ORG, [(255, 40, 60), (220, 20, 50), (255, 110, 110), (170, 10, 40)], rng, 6)
    bevel(t, B_ORG, (255, 190, 190), (90, 0, 20))
    crystal(t, C_ORG, [(70, 10, 50), (140, 20, 80), (220, 50, 110), (255, 130, 170), (255, 220, 235)], rng)
    noise(t, D_ORG, [(24, 14, 34), (34, 18, 48), (44, 24, 60)], rng, 4)
    stamp(t, D_ORG, XMARK, {"#": (255, 70, 90)}, 4, 4)
    bevel(t, D_ORG, (160, 80, 200), (10, 6, 16))
    return t.img


def tex_core():
    rng, t = random.Random(808), Tex()
    noise(t, A_ORG, [(26, 20, 20), (38, 28, 26), (50, 34, 30), (18, 14, 14)], rng, 6)
    veins(t, A_ORG, rng, (255, 160, 40), (170, 50, 10), count=4, length=9)
    bevel(t, A_ORG, (96, 64, 50), (10, 8, 8))
    noise(t, B_ORG, [(255, 230, 90), (255, 170, 30), (240, 100, 10), (255, 250, 170)], rng, 8)
    bevel(t, B_ORG, (255, 255, 200), (170, 50, 0))
    crystal(t, C_ORG, [(120, 20, 0), (210, 60, 5), (255, 130, 20), (255, 200, 70), (255, 245, 170)], rng)
    noise(t, D_ORG, [(255, 120, 10), (255, 80, 0), (210, 40, 0), (255, 180, 40)], rng, 6)
    bevel(t, D_ORG, (255, 230, 120), (120, 20, 0))
    return t.img


def tex_shark():
    rng, t = random.Random(606), Tex()
    noise(t, A_ORG, [(70, 88, 108), (78, 98, 120), (62, 78, 98), (84, 104, 126)], rng, 8)
    bevel(t, A_ORG, (110, 132, 154), (40, 52, 68))
    noise(t, B_ORG, [(236, 242, 246), (222, 232, 240), (246, 249, 252)], rng, 4)
    noise(t, C_ORG, [(18, 22, 28), (26, 30, 38), (12, 14, 18)], rng, 2)
    noise(t, D_ORG, [(54, 68, 88), (60, 76, 98), (48, 62, 80)], rng, 5)
    bevel(t, D_ORG, (96, 118, 142), (30, 40, 54))
    return t.img


# --------------------------------------------------------------------------
# Model helpers
# --------------------------------------------------------------------------
def faces(uv):
    return {f: {"uv": uv, "texture": "#0"} for f in ("north", "east", "south", "west", "up", "down")}


def box(a, b, uv, rot=None):
    el = {"from": [round(v, 3) for v in a], "to": [round(v, 3) for v in b], "faces": faces(uv)}
    if rot:
        origin, axis, angle = rot
        el["rotation"] = {"origin": list(origin), "axis": axis, "angle": angle}
    return el


def link(cy, plane, w, h, t, d, uv):
    cx = cz = 8.0
    y0, y1 = cy - h / 2, cy + h / 2
    if plane == "x":  # lies in the XY plane
        return [
            box([cx - w / 2, y0, cz - d / 2], [cx - w / 2 + t, y1, cz + d / 2], uv),
            box([cx + w / 2 - t, y0, cz - d / 2], [cx + w / 2, y1, cz + d / 2], uv),
            box([cx - w / 2 + t, y0, cz - d / 2], [cx + w / 2 - t, y0 + t, cz + d / 2], uv),
            box([cx - w / 2 + t, y1 - t, cz - d / 2], [cx + w / 2 - t, y1, cz + d / 2], uv),
        ]
    return [
        box([cx - d / 2, y0, cz - w / 2], [cx + d / 2, y1, cz - w / 2 + t], uv),
        box([cx - d / 2, y0, cz + w / 2 - t], [cx + d / 2, y1, cz + w / 2], uv),
        box([cx - d / 2, y0, cz - w / 2 + t], [cx + d / 2, y0 + t, cz + w / 2 - t], uv),
        box([cx - d / 2, y1 - t, cz - w / 2 + t], [cx + d / 2, y1, cz + w / 2 - t], uv),
    ]


def chain_body(n, pitch, h, w, t, d, top=14.0, rivets=True):
    els = []
    for i in range(n):
        cy = top - i * pitch
        plane = "x" if i % 2 == 0 else "z"
        els += link(cy, plane, w, h, t, d, UV_A)
        if rivets:  # small glowing studs on the outer face of each link
            if plane == "x":
                els.append(box([8 - 0.5, cy - 0.5, 8 - d / 2 - 0.15], [8 + 0.5, cy + 0.5, 8 + d / 2 + 0.15], UV_B))
            else:
                els.append(box([8 - d / 2 - 0.15, cy - 0.5, 8 - 0.5], [8 + d / 2 + 0.15, cy + 0.5, 8 + 0.5], UV_B))
    # top cap
    els.append(box([7.0, 15.0, 7.0], [9.0, 16.0, 9.0], UV_D))
    return els


def pend_lightning():
    return [
        box([6.8, 0.3, 6.8], [9.2, 4.3, 9.2], UV_C, ((8, 2.3, 8), "y", 45)),
        box([5.0, 1.2, 7.4], [6.4, 4.2, 8.6], UV_C, ((5.7, 2.7, 8), "z", 22.5)),
        box([9.6, 1.2, 7.4], [11.0, 4.2, 8.6], UV_C, ((10.3, 2.7, 8), "z", -22.5)),
        box([7.5, 4.3, 7.5], [8.5, 5.0, 8.5], UV_D),
    ]


def pend_fire():
    return [
        box([6.2, 0.6, 6.2], [9.8, 4.2, 9.8], UV_D, ((8, 2.4, 8), "y", 45)),
        box([5.4, 2.0, 7.2], [7.0, 3.6, 8.8], UV_B),
        box([9.0, 2.0, 7.2], [10.6, 3.6, 8.8], UV_B),
        box([7.4, -0.8, 7.4], [8.6, 0.6, 8.6], UV_B),
        box([7.0, 4.2, 7.0], [9.0, 5.0, 9.0], UV_C),
    ]


def pend_water():
    return [
        box([6.4, 0.2, 6.8], [8.4, 4.6, 8.8], UV_C, ((7.4, 2.4, 7.8), "z", 22.5)),
        box([8.0, 0.0, 7.2], [10.0, 4.0, 9.2], UV_C, ((9.0, 2.0, 8.2), "z", -22.5)),
        box([7.2, 0.8, 7.0], [8.8, 3.4, 8.6], UV_B, ((8, 2.1, 7.8), "y", 45)),
        box([7.4, -0.9, 7.4], [8.6, 0.3, 8.6], UV_D),
    ]


def pend_air():
    return [
        box([2.8, 2.0, 7.7], [7.2, 4.6, 8.3], UV_B, ((7.2, 3.3, 8), "z", -22.5)),
        box([8.8, 2.0, 7.7], [13.2, 4.6, 8.3], UV_B, ((8.8, 3.3, 8), "z", 22.5)),
        box([3.6, 0.6, 7.8], [7.0, 2.4, 8.2], UV_D, ((7.0, 1.5, 8), "z", -22.5)),
        box([9.0, 0.6, 7.8], [12.4, 2.4, 8.2], UV_D, ((9.0, 1.5, 8), "z", 22.5)),
        box([7.0, 1.0, 7.0], [9.0, 4.6, 9.0], UV_C, ((8, 2.8, 8), "y", 45)),
    ]


def pend_earth():
    return [
        box([5.8, 0.4, 5.8], [10.2, 3.8, 10.2], UV_A),
        box([6.4, 3.8, 6.4], [9.6, 4.8, 9.6], UV_D),
        box([5.0, 2.0, 7.2], [6.6, 6.2, 8.8], UV_C, ((5.8, 4.1, 8), "z", 22.5)),
        box([9.4, 2.0, 7.2], [11.0, 6.2, 8.8], UV_C, ((10.2, 4.1, 8), "z", -22.5)),
        box([7.2, 2.4, 9.4], [8.8, 6.0, 11.0], UV_C, ((8, 4.2, 10.2), "x", 22.5)),
    ]


CHAINS = {
    # id: (texture fn, chain params dict, pendant fn)
    "lightning": (tex_lightning, dict(n=4, pitch=2.7, h=4.0, w=3.4, t=0.9, d=0.9, top=14.0), pend_lightning),
    "fire": (tex_fire, dict(n=4, pitch=2.7, h=4.2, w=3.8, t=1.1, d=1.1, top=14.0), pend_fire),
    "water": (tex_water, dict(n=4, pitch=2.7, h=4.0, w=3.4, t=0.9, d=0.9, top=14.0), pend_water),
    "air": (tex_air, dict(n=4, pitch=2.7, h=4.0, w=3.0, t=0.6, d=0.7, top=14.0), pend_air),
    "earth": (tex_earth, dict(n=4, pitch=2.7, h=4.4, w=4.2, t=1.3, d=1.3, top=14.0), pend_earth),
}

DISPLAY = {
    "gui": {"rotation": [25, -35, 0], "translation": [0, 0, 0], "scale": [0.92, 0.92, 0.92]},
    "ground": {"rotation": [0, 0, 0], "translation": [0, 2, 0], "scale": [0.55, 0.55, 0.55]},
    "fixed": {"rotation": [0, 180, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
    "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 1], "scale": [0.55, 0.55, 0.55]},
    "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0, 3, 1], "scale": [0.55, 0.55, 0.55]},
    "firstperson_righthand": {"rotation": [0, -20, 0], "translation": [1, 2, 0], "scale": [0.6, 0.6, 0.6]},
    "firstperson_lefthand": {"rotation": [0, 20, 0], "translation": [-1, 2, 0], "scale": [0.6, 0.6, 0.6]},
    "head": {"rotation": [0, 0, 0], "translation": [0, 12, 0], "scale": [1, 1, 1]},
}


def chain_model(cid):
    _, params, pend = CHAINS[cid]
    elements = chain_body(**params) + pend()
    return {
        "credit": "Elemental Chains",
        "gui_light": "side",
        "textures": {"0": f"{NS}:item/{cid}_chain", "particle": f"{NS}:item/{cid}_chain"},
        "elements": elements,
        "display": DISPLAY,
    }


def seg(z0, z1, w, h_top, h_bot, cy=8.0):
    """A body segment: darker upper half + white belly (counter-shading)."""
    x0, x1 = 8 - w / 2, 8 + w / 2
    return [
        box([x0, cy, z0], [x1, cy + h_top, z1], UV_A),
        box([x0, cy - h_bot, z0], [x1, cy, z1], UV_B),
    ]


def remove_model():
    els = []
    top = link(12.6, "x", 3.6, 4.4, 1.0, 1.0, UV_A)
    del top[2]                       # open the bottom bar -> broken link
    els += top
    bottom = link(3.4, "z", 3.6, 4.4, 1.0, 1.0, UV_A)
    del bottom[3]                    # open the top bar -> broken link
    els += bottom
    # glowing break points
    els.append(box([6.6, 10.2, 7.6], [9.4, 10.9, 8.4], UV_B))
    els.append(box([7.6, 5.6, 6.6], [8.4, 6.3, 9.4], UV_B))
    # flying shards in the gap
    els.append(box([6.4, 7.4, 6.6], [7.8, 9.2, 7.8], UV_C, ((7.1, 8.3, 7.2), "z", 22.5)))
    els.append(box([8.4, 7.0, 8.2], [9.8, 8.8, 9.4], UV_C, ((9.1, 7.9, 8.8), "x", -22.5)))
    els.append(box([7.4, 8.4, 8.4], [8.4, 9.6, 9.2], UV_B, ((7.9, 9.0, 8.8), "y", 45)))
    els.append(box([7.6, 6.6, 6.4], [8.6, 7.6, 7.4], UV_B, ((8.1, 7.1, 6.9), "y", 22.5)))
    # cap with the X mark
    els.append(box([6.8, 15.0, 6.8], [9.2, 16.0, 9.2], UV_D))
    els.append(box([6.8, 0.0, 6.8], [9.2, 1.0, 9.2], UV_D))
    return {
        "credit": "Elemental Chains",
        "gui_light": "side",
        "textures": {"0": f"{NS}:item/chain_remove", "particle": f"{NS}:item/chain_remove"},
        "elements": els,
        "display": DISPLAY,
    }


def core_model():
    els = []
    # cracked molten shell: 8 corner blocks around a glowing core
    for x0 in (2.0, 9.0):
        for y0 in (2.0, 9.0):
            for z0 in (2.0, 9.0):
                els.append(box([x0, y0, z0], [x0 + 5.0, y0 + 5.0, z0 + 5.0], UV_A))
    els.append(box([4.0, 4.0, 4.0], [12.0, 12.0, 12.0], UV_B))
    # floating embers
    els.append(box([7.4, 14.0, 7.4], [8.6, 15.2, 8.6], UV_D, ((8, 14.6, 8), "y", 45)))
    els.append(box([7.4, 0.8, 7.4], [8.6, 2.0, 8.6], UV_D, ((8, 1.4, 8), "y", 45)))
    return {
        "credit": "Elemental Chains",
        "textures": {"0": f"{NS}:item/fire_core", "particle": f"{NS}:item/fire_core"},
        "elements": els,
        "display": {
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
            "gui": {"rotation": [30, 45, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
            "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5]},
            "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0, 3, 1], "scale": [0.5, 0.5, 0.5]},
            "firstperson_righthand": {"rotation": [0, -20, 0], "translation": [1, 2, 0], "scale": [0.6, 0.6, 0.6]},
        },
    }


def shark_model():
    el = []
    el += seg(12.5, 15.5, 2.4, 1.0, 1.4)   # snout (nose = +Z)
    el += seg(9.0, 12.5, 3.4, 1.6, 2.2)    # head
    el += seg(5.0, 9.0, 3.8, 1.9, 2.2)     # body
    el += seg(2.5, 5.0, 2.8, 1.4, 1.5)     # rear body
    el += seg(0.8, 2.5, 1.7, 0.9, 0.9)     # tail stalk
    # tail fin
    el.append(box([7.7, 8.2, -2.0], [8.3, 11.8, 1.2], UV_D, ((8, 9, 0.5), "x", 22.5)))
    el.append(box([7.7, 5.2, -1.2], [8.3, 8.0, 1.0], UV_D, ((8, 7, 0.5), "x", -22.5)))
    # dorsal fin
    el.append(box([7.7, 9.8, 5.4], [8.3, 13.6, 8.6], UV_D, ((8, 10, 8), "x", -22.5)))
    # pectoral fins
    el.append(box([9.8, 5.9, 6.2], [12.8, 6.5, 9.4], UV_D, ((9.8, 6.2, 8), "z", -22.5)))
    el.append(box([3.2, 5.9, 6.2], [6.2, 6.5, 9.4], UV_D, ((6.2, 6.2, 8), "z", 22.5)))
    # eyes
    el.append(box([6.0, 8.5, 10.8], [6.4, 9.2, 11.6], UV_C))
    el.append(box([9.6, 8.5, 10.8], [10.0, 9.2, 11.6], UV_C))
    # gills
    for z in (8.2, 7.6, 7.0):
        el.append(box([6.05, 7.4, z], [6.2, 8.6, z + 0.25], UV_C))
        el.append(box([9.8, 7.4, z], [9.95, 8.6, z + 0.25], UV_C))
    # teeth
    for x in (7.0, 7.7, 8.3, 9.0):
        el.append(box([x, 6.4, 13.2], [x + 0.5, 7.3, 15.0], UV_B))
    return {
        "credit": "Elemental Chains",
        "textures": {"0": f"{NS}:item/shark", "particle": f"{NS}:item/shark"},
        "elements": el,
        "display": {
            "fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
            "gui": {"rotation": [25, 135, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
        },
    }


# --------------------------------------------------------------------------
# Writers
# --------------------------------------------------------------------------
def write_json(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def make_icon():
    icon = Image.new("RGBA", (64, 64), (18, 20, 28, 255))
    order = [("lightning", (0, 0)), ("fire", (32, 0)), ("water", (0, 32)), ("earth", (32, 32))]
    for cid, (ox, oy) in order:
        tex = Image.open(os.path.join(PACK, "assets", NS, "textures", "item", f"{cid}_chain.png"))
        icon.paste(tex.crop((0, 16, 16, 32)).resize((32, 32), Image.NEAREST), (ox, oy))
    air = Image.open(os.path.join(PACK, "assets", NS, "textures", "item", "air_chain.png"))
    icon.paste(air.crop((0, 16, 16, 32)).resize((26, 26), Image.NEAREST), (19, 19))
    icon.save(os.path.join(PACK, "pack.png"))


def main():
    tex_dir = os.path.join(PACK, "assets", NS, "textures", "item")
    os.makedirs(tex_dir, exist_ok=True)
    for cid, (texfn, _, _) in CHAINS.items():
        texfn().save(os.path.join(tex_dir, f"{cid}_chain.png"))
        write_json(os.path.join(PACK, "assets", NS, "models", "item", f"{cid}_chain.json"), chain_model(cid))
        write_json(os.path.join(PACK, "assets", NS, "items", f"{cid}_chain.json"),
                   {"model": {"type": "minecraft:model", "model": f"{NS}:item/{cid}_chain"}})
    tex_shark().save(os.path.join(tex_dir, "shark.png"))
    write_json(os.path.join(PACK, "assets", NS, "models", "item", "shark.json"), shark_model())
    write_json(os.path.join(PACK, "assets", NS, "items", "shark.json"),
               {"model": {"type": "minecraft:model", "model": f"{NS}:item/shark"}})
    for name, texfn, modelfn in (("chain_remove", tex_remove, remove_model), ("fire_core", tex_core, core_model)):
        texfn().save(os.path.join(tex_dir, f"{name}.png"))
        write_json(os.path.join(PACK, "assets", NS, "models", "item", f"{name}.json"), modelfn())
        write_json(os.path.join(PACK, "assets", NS, "items", f"{name}.json"),
                   {"model": {"type": "minecraft:model", "model": f"{NS}:item/{name}"}})
    import pack_v2  # Tier II chains, special items, ability visuals, HUD font
    pack_v2.build(PACK)
    write_json(os.path.join(PACK, "pack.mcmeta"), {
        "pack": {
            "pack_format": PACK_FORMAT,
            "supported_formats": [PACK_FORMAT, 99],
            "description": "\u00a7bElemental Chains \u00a77- Tier I/II chains, soul items & HUD",
        }
    })
    make_icon()

    os.makedirs(DIST, exist_ok=True)
    zpath = os.path.join(DIST, "ElementalChains-ResourcePack.zip")
    if os.path.exists(zpath):
        os.remove(zpath)
    with zipfile.ZipFile(zpath, "w", zipfile.ZIP_DEFLATED) as z:
        for base, _, files in os.walk(PACK):
            for fn in sorted(files):
                full = os.path.join(base, fn)
                arc = os.path.relpath(full, PACK).replace(os.sep, "/")
                zi = zipfile.ZipInfo(arc, date_time=(2026, 1, 1, 0, 0, 0))
                zi.compress_type = zipfile.ZIP_DEFLATED
                with open(full, "rb") as fh:
                    z.writestr(zi, fh.read())
    print("Resource pack written:", zpath)


if __name__ == "__main__":
    main()

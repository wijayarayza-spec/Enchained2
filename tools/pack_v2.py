"""
Elemental Chains resource pack - part 2 (Tier II chains, special items, ability visuals, HUD font).
Imported by generate_resourcepack.py; reuses its texture/model helpers.
"""
import json
import math
import os
import random

from PIL import Image, ImageDraw

import generate_resourcepack as g

NS = g.NS
box, link, chain_body = g.box, g.link, g.chain_body
UV_A, UV_B, UV_C, UV_D = g.UV_A, g.UV_B, g.UV_C, g.UV_D
A_ORG, B_ORG, C_ORG, D_ORG = g.A_ORG, g.B_ORG, g.C_ORG, g.D_ORG
Tex, noise, bevel, stamp, crystal, veins = g.Tex, g.noise, g.bevel, g.stamp, g.crystal, g.veins


def write_anim(tex_dir, name, frames, frametime=3, interpolate=True):
    """Vertical strip of equally sized frames + .png.mcmeta -> animated texture."""
    w, h = frames[0].size
    strip = Image.new("RGBA", (w, h * len(frames)), (0, 0, 0, 0))
    for i, f in enumerate(frames):
        strip.paste(f, (0, i * h))
    strip.save(os.path.join(tex_dir, name + ".png"))
    g.write_json(os.path.join(tex_dir, name + ".png.mcmeta"),
                 {"animation": {"frametime": frametime, "interpolate": interpolate}})


def pulse_frames(base, regions, n=4, amp=0.28, sparks=7, seed=1):
    """Pulsing glow: brightness of the glow regions oscillates and random sparkles flicker."""
    frames = []
    for f in range(n):
        img = base.copy()
        px = img.load()
        factor = 1.0 + amp * math.sin(2 * math.pi * f / n)
        rng = random.Random(seed * 100 + f)
        for ox, oy in regions:
            for y in range(16):
                for x in range(16):
                    r, gg, b, a = px[ox + x, oy + y]
                    if a:
                        px[ox + x, oy + y] = (min(255, int(r * factor)), min(255, int(gg * factor)), min(255, int(b * factor)), a)
            for _ in range(sparks):
                px[ox + rng.randrange(1, 15), oy + rng.randrange(1, 15)] = (255, 255, 255, 255)
        frames.append(img)
    return frames


# ----------------------------------------------------------------------------
# Tier II chains
# ----------------------------------------------------------------------------
TRIM = {"lightning": (130, 235, 255), "fire": (255, 205, 70), "water": (140, 255, 255),
        "air": (255, 255, 255), "earth": (150, 255, 120)}
BASE = {"lightning": g.tex_lightning, "fire": g.tex_fire, "water": g.tex_water, "air": g.tex_air, "earth": g.tex_earth}


def t2_frames(cid):
    img = BASE[cid]()
    t = Tex()
    t.img, t.px = img, img.load()
    trim = TRIM[cid]
    dark = tuple(max(0, c // 3) for c in trim)
    # upgraded links: bright trim edging + corner rivets
    for i in range(16):
        for k in (0, 1):
            col = trim if k == 0 else tuple(int(c * 0.7) for c in trim)
            t.put(A_ORG, i, k, col)
            t.put(A_ORG, k, i, col)
        t.put(A_ORG, i, 15, dark)
        t.put(A_ORG, 15, i, dark)
    for cx, cy in ((3, 3), (12, 3), (3, 12), (12, 12)):
        t.put(A_ORG, cx, cy, (255, 255, 255))
        t.put(A_ORG, cx + 1, cy, trim)
        t.put(A_ORG, cx, cy + 1, trim)
    bevel(t, B_ORG, (255, 255, 255), tuple(c // 2 for c in trim))
    bevel(t, D_ORG, trim, dark)
    return pulse_frames(t.img, (B_ORG, C_ORG, D_ORG), seed=hash(cid) % 97)


def mk(*a, **k):
    return box(*a, **k)


def ring(cx, cy, cz, r, t, uv, rot=None):
    """Four-box flat ring in the XZ plane."""
    return [
        mk([cx - r, cy, cz - r], [cx + r, cy + t, cz - r + t], uv, rot),
        mk([cx - r, cy, cz + r - t], [cx + r, cy + t, cz + r], uv, rot),
        mk([cx - r, cy, cz - r + t], [cx - r + t, cy + t, cz + r - t], uv, rot),
        mk([cx + r - t, cy, cz - r + t], [cx + r, cy + t, cz + r - t], uv, rot),
    ]


def orn_lightning():
    e = []
    for (x, y, z, ax) in ((3.4, 12.0, 8.0, "z"), (12.6, 9.0, 8.0, "z"), (8.0, 6.5, 3.4, "x"), (8.0, 3.5, 12.6, "x")):
        e.append(mk([x - 0.8, y - 0.8, z - 0.8], [x + 0.8, y + 0.8, z + 0.8], UV_B, ((x, y, z), ax, 45)))
    for i, (y, ang) in enumerate(((13.0, 22.5), (10.0, -22.5), (7.0, 22.5))):  # zig-zag bolt plates
        e.append(mk([4.3, y - 1.4, 7.6], [4.9, y + 1.4, 8.4], UV_B, ((4.6, y, 8), "z", ang)))
        e.append(mk([11.1, y - 1.4, 7.6], [11.7, y + 1.4, 8.4], UV_B, ((11.4, y, 8), "z", -ang)))
    e += [mk([6.6, 0.0, 6.6], [9.4, 5.0, 9.4], UV_C, ((8, 2.5, 8), "y", 45)),
          mk([4.8, 1.2, 7.3], [6.4, 4.6, 8.7], UV_C, ((5.6, 2.9, 8), "z", 22.5)),
          mk([9.6, 1.2, 7.3], [11.2, 4.6, 8.7], UV_C, ((10.4, 2.9, 8), "z", -22.5)),
          mk([7.4, 5.0, 7.4], [8.6, 5.8, 8.6], UV_D)]
    return e


def orn_fire():
    e = []
    for side in (-1, 1):
        for i, (y, h, w) in enumerate(((11.0, 3.2, 1.4), (8.0, 2.6, 1.1), (5.2, 2.0, 0.9))):
            x = 8 + side * (3.5 + i * 0.2)
            e.append(mk([x - w / 2, y, 7.4], [x + w / 2, y + h, 8.6], UV_B if i % 2 == 0 else UV_D,
                        ((x, y, 8), "z", side * (12 if i % 2 else -12) * 1.875)))
    e += [mk([5.6, 15.4, 7.4], [7.0, 18.2, 8.6], UV_D, ((6.3, 15.4, 8), "z", 22.5)),   # horns
          mk([9.0, 15.4, 7.4], [10.4, 18.2, 8.6], UV_D, ((9.7, 15.4, 8), "z", -22.5)),
          mk([6.0, 0.2, 6.0], [10.0, 4.6, 10.0], UV_D, ((8, 2.4, 8), "y", 45)),
          mk([5.0, 1.6, 7.0], [7.0, 3.8, 9.0], UV_B), mk([9.0, 1.6, 7.0], [11.0, 3.8, 9.0], UV_B),
          mk([7.2, -1.8, 7.2], [8.8, 0.4, 8.8], UV_B), mk([7.0, 4.6, 7.0], [9.0, 5.8, 9.0], UV_C)]
    return e


def orn_water():
    e = [mk([7.6, 5.0, 4.2], [8.4, 8.4, 7.2], UV_A, ((8, 5.0, 7.2), "x", 22.5)),      # shark fin on the chain
         mk([7.6, 8.4, 5.2], [8.4, 10.2, 6.6], UV_A, ((8, 8.4, 6.6), "x", 22.5)),
         mk([7.6, 5.0, 8.8], [8.4, 8.4, 11.8], UV_A, ((8, 5.0, 8.8), "x", -22.5)),
         mk([7.6, 8.4, 9.4], [8.4, 10.2, 10.8], UV_A, ((8, 8.4, 9.4), "x", -22.5))]
    for (x, y, z) in ((3.6, 11.5, 8.0), (12.4, 8.5, 8.0), (3.8, 6.0, 8.0), (12.2, 13.0, 8.0)):  # droplets
        e.append(mk([x - 0.7, y - 0.9, z - 0.7], [x + 0.7, y + 0.9, z + 0.7], UV_B, ((x, y, z), "y", 45)))
    e += [mk([6.0, 0.0, 6.8], [8.2, 5.2, 9.2], UV_C, ((7.1, 2.6, 8), "z", 22.5)),
          mk([8.0, 0.0, 6.8], [10.2, 4.6, 9.2], UV_C, ((9.1, 2.3, 8), "z", -22.5)),
          mk([7.0, 0.6, 7.0], [9.0, 3.8, 9.0], UV_C, ((8, 2.2, 8), "y", 45)),
          mk([7.3, -1.2, 7.3], [8.7, 0.4, 8.7], UV_D)]
    return e


def orn_air():
    e = []
    for side in (-1, 1):
        for i, (w, h, y) in enumerate(((5.0, 0.7, 5.5), (4.0, 0.7, 4.3), (3.0, 0.7, 3.1))):
            x0 = 8 + side * 1.0
            x1 = x0 + side * w
            lo, hi = min(x0, x1), max(x0, x1)
            e.append(mk([lo, y, 7.7], [hi, y + h, 8.3], UV_B if i == 1 else UV_D, ((x0, y, 8), "z", side * -22.5 + side * 5 * i * 0)))
    e += ring(8, 9.0, 8, 2.8, 0.5, UV_B, ((8, 9.0, 8), "y", 22.5))
    e += ring(8, 5.0, 8, 2.2, 0.5, UV_D, ((8, 5.0, 8), "y", -22.5))
    e += [mk([6.8, 0.4, 6.8], [9.2, 4.6, 9.2], UV_C, ((8, 2.5, 8), "y", 45)),
          mk([7.4, 4.6, 7.4], [8.6, 5.4, 8.6], UV_A)]
    return e


def orn_earth():
    e = [mk([3.2, 10.0, 6.0], [6.2, 13.0, 9.6], UV_A), mk([9.8, 7.0, 5.8], [12.8, 10.2, 9.8], UV_A),
         mk([3.0, 4.0, 6.4], [5.6, 6.8, 9.2], UV_A), mk([10.2, 12.0, 6.6], [12.6, 14.6, 9.2], UV_A),
         mk([5.2, 11.2, 5.2], [6.0, 12.4, 6.0], UV_B), mk([10.6, 8.4, 9.6], [11.4, 9.6, 10.4], UV_B)]
    e += [mk([5.4, 0.2, 5.4], [10.6, 3.8, 10.6], UV_A), mk([6.2, 3.8, 6.2], [9.8, 4.8, 9.8], UV_D),
          mk([4.6, 1.8, 7.0], [6.4, 6.6, 9.0], UV_C, ((5.5, 4.2, 8), "z", 22.5)),
          mk([9.6, 1.8, 7.0], [11.4, 6.6, 9.0], UV_C, ((10.5, 4.2, 8), "z", -22.5)),
          mk([7.0, 2.2, 9.4], [9.0, 7.0, 11.2], UV_C, ((8, 4.6, 10.3), "x", 22.5)),
          mk([7.0, 2.2, 4.8], [9.0, 6.4, 6.6], UV_C, ((8, 4.3, 5.7), "x", -22.5))]
    return e


T2 = {
    "lightning": (dict(n=5, pitch=2.35, h=3.6, w=3.6, t=0.9, d=0.9, top=14.4), orn_lightning),
    "fire": (dict(n=5, pitch=2.35, h=3.8, w=4.0, t=1.1, d=1.1, top=14.4), orn_fire),
    "water": (dict(n=5, pitch=2.35, h=3.6, w=3.6, t=0.9, d=0.9, top=14.4), orn_water),
    "air": (dict(n=5, pitch=2.35, h=3.6, w=3.2, t=0.6, d=0.7, top=14.4), orn_air),
    "earth": (dict(n=5, pitch=2.35, h=4.0, w=4.6, t=1.4, d=1.4, top=14.4), orn_earth),
}


def chain_model_t2(cid):
    params, orn = T2[cid]
    els = chain_body(**params) + orn()
    name = f"{cid}_chain_t2"
    return {"credit": "Elemental Chains", "gui_light": "side",
            "textures": {"0": f"{NS}:item/{name}", "particle": f"{NS}:item/{name}"},
            "elements": els, "display": g.DISPLAY}


# ----------------------------------------------------------------------------
# Special items
# ----------------------------------------------------------------------------
def tex_evolve():
    rng, t = random.Random(910), Tex()
    noise(t, A_ORG, [(40, 18, 70), (54, 24, 92), (30, 12, 54), (66, 30, 110)], rng, 6)
    bevel(t, A_ORG, (255, 210, 90), (20, 8, 36))
    noise(t, B_ORG, [(255, 240, 150), (255, 210, 80), (255, 255, 220), (255, 180, 50)], rng, 6)
    bevel(t, B_ORG, (255, 255, 255), (200, 120, 20))
    crystal(t, C_ORG, [(70, 20, 130), (130, 50, 210), (190, 110, 255), (225, 170, 255), (250, 230, 255)], rng)
    noise(t, D_ORG, [(255, 190, 60), (255, 150, 20), (255, 220, 110)], rng, 5)
    bevel(t, D_ORG, (255, 250, 200), (150, 80, 0))
    return t.img


def evolve_model():
    els = [mk([4, 4, 4], [12, 12, 12], UV_C, ((8, 8, 8), "y", 45)),
           mk([4, 4, 4], [12, 12, 12], UV_C, ((8, 8, 8), "x", 45)),
           mk([4, 4, 4], [12, 12, 12], UV_C, ((8, 8, 8), "z", 45)),
           mk([6, 6, 6], [10, 10, 10], UV_B, ((8, 8, 8), "y", 22.5)),
           mk([4.5, 0.5, 4.5], [11.5, 1.5, 11.5], UV_A), mk([5.5, 1.5, 5.5], [10.5, 2.5, 10.5], UV_D)]
    for (x, y, z) in ((8, 14.4, 8), (2.4, 8, 8), (13.6, 8, 8), (8, 8, 2.4), (8, 8, 13.6)):
        els.append(mk([x - 0.7, y - 0.7, z - 0.7], [x + 0.7, y + 0.7, z + 0.7], UV_D, ((x, y, z), "y", 45)))
    return {"credit": "Elemental Chains", "gui_light": "side",
            "textures": {"0": f"{NS}:item/evolve_soul", "particle": f"{NS}:item/evolve_soul"},
            "elements": els, "display": g.DISPLAY}


def tex_book():
    rng, t = random.Random(920), Tex()
    noise(t, A_ORG, [(70, 24, 110), (88, 32, 136), (58, 18, 94), (100, 40, 150)], rng, 8)
    bevel(t, A_ORG, (255, 210, 90), (30, 8, 50))
    noise(t, B_ORG, [(244, 232, 200), (236, 222, 186), (250, 242, 218)], rng, 6)
    for y in range(2, 16, 3):
        for x in range(16):
            t.put(B_ORG, x, y, (200, 184, 150))
    bevel(t, B_ORG, (255, 250, 235), (170, 150, 110))
    crystal(t, C_ORG, [(80, 20, 120), (150, 60, 220), (200, 130, 255), (235, 190, 255), (255, 245, 255)], rng)
    noise(t, D_ORG, [(150, 152, 165), (176, 178, 192), (120, 122, 136), (200, 202, 214)], rng, 5)
    bevel(t, D_ORG, (240, 242, 255), (60, 62, 76))
    return t.img


def book_model():
    els = [mk([2, 0, 2], [14, 1, 14], UV_A),                 # bottom cover
           mk([2.6, 1, 2.6], [13.4, 3.6, 13.4], UV_B),         # pages
           mk([2, 3.6, 2], [14, 4.6, 14], UV_A),               # top cover
           mk([1.2, 0, 2], [2, 4.6, 14], UV_A),                # spine
           mk([6.4, 4.6, 6.4], [9.6, 5.6, 9.6], UV_C, ((8, 5.1, 8), "y", 45)),  # gem emblem
           mk([4.0, 4.6, 7.4], [12.0, 4.9, 8.6], UV_D),         # chain clasp (flat links across the cover)
           mk([7.4, 4.6, 4.0], [8.6, 4.9, 12.0], UV_D)]
    for z in (4.6, 6.4, 9.0, 10.8):
        els.append(mk([13.4, 3.0, z], [14.6, 4.0, z + 1.0], UV_D))   # dangling chain links on the edge
    return {"credit": "Elemental Chains", "gui_light": "side",
            "textures": {"0": f"{NS}:item/book_of_chain", "particle": f"{NS}:item/book_of_chain"},
            "elements": els,
            "display": {**g.DISPLAY, "gui": {"rotation": [35, 40, 0], "translation": [0, -1, 0], "scale": [0.95, 0.95, 0.95]}}}


# ----------------------------------------------------------------------------
# Ability visuals
# ----------------------------------------------------------------------------
def tex_shark_mouth():
    rng, t = random.Random(930), Tex()
    noise(t, A_ORG, [(70, 88, 108), (78, 98, 120), (62, 78, 98)], rng, 8)
    bevel(t, A_ORG, (120, 142, 164), (36, 46, 60))
    noise(t, B_ORG, [(246, 248, 252), (232, 238, 244), (255, 255, 255)], rng, 3)
    bevel(t, B_ORG, (255, 255, 255), (170, 180, 190))
    noise(t, C_ORG, [(70, 8, 20), (96, 12, 28), (54, 6, 14)], rng, 4)
    noise(t, D_ORG, [(200, 60, 80), (222, 90, 104), (176, 44, 64)], rng, 4)
    return t.img


def mouth_model(closed):
    els = []
    lower_y, upper_y = 0.0, (1.6 if closed else 9.0)
    tilt = None if closed else ((8, upper_y, 14), "x", -22.5)
    els += ring(8, lower_y, 8, 7.0, 1.6, UV_A)                              # lower jaw
    els.append(mk([2.0, 0.2, 2.0], [14.0, 0.6, 14.0], UV_C))                 # throat
    els.append(mk([3.0, 0.6, 3.0], [13.0, 1.0, 13.0], UV_D))                 # tongue / gums
    els += ring(8, upper_y, 8, 7.0, 1.6, UV_A) if not tilt else \
        [mk(e["from"], e["to"], UV_A, tilt) for e in ring(8, upper_y, 8, 7.0, 1.6, UV_A)]  # upper jaw (tilted when open)
    for i in range(7):
        x = 3.0 + i * 1.7
        els.append(mk([x, 1.6, 1.4], [x + 0.9, 4.4, 2.2], UV_B, ((x, 1.6, 1.8), "x", 22.5)))     # lower teeth, front
        els.append(mk([x, 1.6, 13.8], [x + 0.9, 4.4, 14.6], UV_B, ((x, 1.6, 14.2), "x", -22.5))) # lower teeth, back
        top = upper_y - 2.6 if closed else upper_y - 2.4
        els.append(mk([x + 0.4, top, 1.4], [x + 1.3, top + 2.6, 2.2], UV_B, tilt))
        els.append(mk([x + 0.4, top, 13.8], [x + 1.3, top + 2.6, 14.6], UV_B, tilt))
    for i in range(5):
        z = 3.2 + i * 2.0
        els.append(mk([1.4, 1.6, z], [2.2, 4.2, z + 0.9], UV_B, ((1.4, 1.6, z), "z", 22.5)))
        els.append(mk([13.8, 1.6, z], [14.6, 4.2, z + 0.9], UV_B, ((14.6, 1.6, z), "z", -22.5)))
    return {"credit": "Elemental Chains",
            "textures": {"0": f"{NS}:item/shark_mouth", "particle": f"{NS}:item/shark_mouth"},
            "elements": els,
            "display": {"fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
                        "gui": {"rotation": [35, 30, 0], "translation": [0, -2, 0], "scale": [0.7, 0.7, 0.7]}}}


def tex_fireball_frames():
    frames = []
    for f in range(4):
        rng = random.Random(940 + f)
        t = Tex()
        noise(t, A_ORG, [(255, 110, 20), (240, 70, 10), (255, 150, 30), (200, 40, 5)], rng, 8)
        veins(t, A_ORG, rng, (255, 230, 120), (255, 170, 40), count=3, length=8)
        noise(t, B_ORG, [(255, 245, 170), (255, 220, 90), (255, 255, 230)], rng, 6)
        noise(t, C_ORG, [(60, 40, 40), (80, 52, 48), (46, 30, 30)], rng, 4)
        noise(t, D_ORG, [(255, 160, 30), (255, 90, 10), (255, 200, 60)], rng, 8)
        for o in (A_ORG, B_ORG, C_ORG, D_ORG):
            bevel(t, o, (255, 235, 150), (130, 20, 0))
        frames.append(t.img)
    return frames


def fireball_model():
    els = [mk([3, 3, 3], [13, 13, 13], UV_A, ((8, 8, 8), "y", 45)),
           mk([3, 3, 3], [13, 13, 13], UV_A, ((8, 8, 8), "x", 45)),
           mk([3, 3, 3], [13, 13, 13], UV_A, ((8, 8, 8), "z", 45)),
           mk([5, 5, 5], [11, 11, 11], UV_B, ((8, 8, 8), "y", 22.5))]
    for (x, y, z) in ((8, 14.6, 8), (8, 1.4, 8), (14.6, 8, 8), (1.4, 8, 8), (8, 8, 14.6), (8, 8, 1.4)):
        els.append(mk([x - 1.3, y - 1.3, z - 1.3], [x + 1.3, y + 1.3, z + 1.3], UV_D, ((x, y, z), "y", 45)))
    els.append(mk([6.5, 11.5, 6.5], [9.5, 15.5, 9.5], UV_C, ((8, 13.5, 8), "y", 45)))   # smoke tuft
    return {"credit": "Elemental Chains",
            "textures": {"0": f"{NS}:item/fireball", "particle": f"{NS}:item/fireball"},
            "elements": els,
            "display": {"fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
                        "gui": {"rotation": [25, 35, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]},
                        "ground": {"rotation": [0, 0, 0], "translation": [0, 3, 0], "scale": [0.5, 0.5, 0.5]}}}


def tex_nimbus_frames():
    frames = []
    for f in range(4):
        rng = random.Random(950 + f)
        t = Tex()
        noise(t, A_ORG, [(255, 255, 255), (246, 250, 255), (236, 244, 255)], rng, 6)
        noise(t, B_ORG, [(200, 224, 250), (186, 214, 246), (214, 232, 252)], rng, 6)
        noise(t, C_ORG, [(150, 215, 255), (190, 235, 255), (120, 200, 250)], rng, 4)
        noise(t, D_ORG, [(255, 255, 255), (230, 240, 255)], rng, 3)
        for o in (A_ORG, B_ORG, C_ORG, D_ORG):
            for _ in range(5):
                t.put(o, rng.randrange(1, 15), rng.randrange(1, 15), (140, 235, 255))
        frames.append(t.img)
    return frames


def nimbus_model():
    puffs = [((1, 5, 3), (7, 9, 9), UV_A), ((5, 6, 1), (12, 11, 8), UV_A), ((8, 5, 4), (15, 9, 11), UV_A),
             ((3, 5, 8), (10, 10, 15), UV_A), ((6, 8, 5), (11, 12, 11), UV_D), ((2, 7, 6), (6, 11, 10), UV_D),
             ((9, 7, 7), (14, 11, 12), UV_D), ((4, 3, 4), (12, 6, 12), UV_B), ((6, 2.5, 6), (10, 4, 10), UV_C)]
    els = [mk(list(a), list(b), uv) for a, b, uv in puffs]
    return {"credit": "Elemental Chains", "gui_light": "front",
            "textures": {"0": f"{NS}:item/nimbus", "particle": f"{NS}:item/nimbus"},
            "elements": els,
            "display": {"fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
                        "gui": {"rotation": [25, 35, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]}}}


def tex_drill():
    rng, t = random.Random(960), Tex()
    noise(t, A_ORG, [(92, 88, 82), (108, 102, 96), (76, 72, 68), (122, 116, 108)], rng, 8)
    bevel(t, A_ORG, (170, 164, 154), (40, 36, 32))
    noise(t, B_ORG, [(150, 255, 140), (110, 230, 110), (200, 255, 190)], rng, 4)
    bevel(t, B_ORG, (230, 255, 220), (40, 120, 40))
    crystal(t, C_ORG, [(10, 80, 35), (25, 135, 60), (60, 200, 95), (140, 245, 160), (225, 255, 230)], rng)
    noise(t, D_ORG, [(120, 84, 52), (140, 98, 60), (100, 68, 42)], rng, 6)
    bevel(t, D_ORG, (180, 140, 96), (50, 34, 20))
    return t.img


def drill_model():
    """Tip points along +Z."""
    secs = [((5, 5, 0), (11, 11, 4), UV_A), ((5.6, 5.6, 4), (10.4, 10.4, 8), UV_A),
            ((6.3, 6.3, 8), (9.7, 9.7, 11), UV_A), ((7.0, 7.0, 11), (9.0, 9.0, 13.6), UV_D),
            ((7.6, 7.6, 13.6), (8.4, 8.4, 16), UV_B)]
    els = []
    for a, b, uv in secs:
        els.append(mk(list(a), list(b), uv))
        cx, cy = (a[0] + b[0]) / 2, (a[1] + b[1]) / 2
        els.append(mk(list(a), list(b), uv, ((cx, cy, 0), "z", 45)))      # rotated copy -> star cross-section (spiral look)
        els.append(mk(list(a), list(b), uv, ((cx, cy, 0), "z", 22.5)))
    for (x, y) in ((8, 11.6), (8, 4.4), (11.6, 8), (4.4, 8)):
        els.append(mk([x - 0.9, y - 0.9, 0.5], [x + 0.9, y + 0.9, 4.5], UV_C))
    return {"credit": "Elemental Chains",
            "textures": {"0": f"{NS}:item/earth_drill", "particle": f"{NS}:item/earth_drill"},
            "elements": els,
            "display": {"fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]},
                        "gui": {"rotation": [30, 135, 0], "translation": [0, 0, 0], "scale": [0.9, 0.9, 0.9]}}}


def tex_streak_frames():
    frames = []
    for f in range(4):
        rng = random.Random(970 + f)
        t = Tex()
        noise(t, A_ORG, [(60, 150, 255), (90, 190, 255)], rng, 4)
        noise(t, B_ORG, [(140, 225, 255), (190, 245, 255), (110, 205, 255)], rng, 8)
        for y in range(16):
            for x in range(16):
                if rng.random() < 0.18:
                    t.put(B_ORG, x, y, (255, 255, 255))
        noise(t, C_ORG, [(255, 255, 255), (230, 250, 255)], rng, 3)
        noise(t, D_ORG, [(255, 255, 255), (200, 240, 255)], rng, 3)
        frames.append(t.img)
    return frames


def streak_model():
    return {"credit": "Elemental Chains",
            "textures": {"0": f"{NS}:item/lightning_streak", "particle": f"{NS}:item/lightning_streak"},
            "elements": [mk([7.85, 4.5, 0], [8.15, 11.5, 16], UV_B), mk([4.5, 7.85, 0], [11.5, 8.15, 16], UV_B),
                         mk([7.7, 7.7, 0], [8.3, 8.3, 16], UV_D)],
            "display": {"fixed": {"rotation": [0, 0, 0], "translation": [0, 0, 0], "scale": [1, 1, 1]}}}


# ----------------------------------------------------------------------------
# HUD font
# ----------------------------------------------------------------------------
ICON_ORDER = ["bolt", "dash", "circle", "fireball", "shark", "bite", "push", "jump", "nimbus", "tremor", "drill"]
HUD_ASCENT_ICON = -41   # vertical offset of the icon row (tune to move the HUD up/down)
HUD_ASCENT_DIGIT = -49  # digits sit in the lower half of the icon


def _badge(bg, border):
    im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    d.rounded_rectangle([0, 0, 15, 15], radius=3, fill=bg + (255,), outline=border + (255,))
    return im, d


def draw_icon(name):
    if name == "bolt":
        im, d = _badge((12, 22, 46), (60, 160, 255))
        d.polygon([(10, 1), (4, 9), (7, 9), (5, 14), (12, 6), (8, 6)], fill=(255, 240, 120))
    elif name == "dash":
        im, d = _badge((12, 22, 46), (60, 160, 255))
        for (x0, x1, y) in ((2, 9, 4), (4, 12, 8), (2, 9, 12)):
            d.line([(x0, y), (x1, y)], fill=(90, 200, 255), width=1)
            d.line([(x0 + 1, y + 1), (x1 - 1, y + 1)], fill=(40, 120, 220))
        d.polygon([(10, 5), (14, 8), (10, 11)], fill=(255, 255, 255))
    elif name == "circle":
        im, d = _badge((40, 12, 6), (255, 140, 30))
        d.ellipse([2, 2, 13, 13], outline=(255, 150, 30), width=2)
        d.polygon([(8, 4), (5, 9), (6, 12), (10, 12), (11, 9)], fill=(255, 220, 80))
        d.polygon([(8, 7), (7, 10), (9, 10)], fill=(255, 90, 20))
    elif name == "fireball":
        im, d = _badge((40, 12, 6), (255, 140, 30))
        d.polygon([(5, 7), (1, 12), (6, 10)], fill=(255, 90, 10))
        d.polygon([(6, 10), (3, 14), (8, 12)], fill=(255, 140, 20))
        d.ellipse([5, 3, 13, 11], fill=(255, 120, 20))
        d.ellipse([7, 5, 11, 9], fill=(255, 235, 110))
    elif name == "shark":
        im, d = _badge((8, 28, 44), (60, 170, 220))
        d.polygon([(6, 6), (8, 2), (10, 6)], fill=(150, 170, 190))
        d.polygon([(1, 10), (5, 6), (11, 6), (14, 10), (9, 12), (6, 13)], fill=(150, 170, 190))
        d.polygon([(2, 10), (6, 11), (9, 12), (6, 13)], fill=(230, 240, 245))
        d.point((11, 8), fill=(10, 10, 10))
        for x in (10, 12):
            d.point((x, 10), fill=(255, 255, 255))
    elif name == "bite":
        im, d = _badge((8, 28, 44), (60, 170, 220))
        d.rectangle([2, 2, 13, 4], fill=(140, 160, 180))
        d.rectangle([2, 12, 13, 14], fill=(140, 160, 180))
        for x in (3, 6, 9, 12):
            d.polygon([(x - 1, 5), (x + 1, 5), (x, 8)], fill=(255, 255, 255))
            d.polygon([(x - 1, 11), (x + 1, 11), (x, 8)], fill=(255, 255, 255))
        d.line([(3, 8), (12, 8)], fill=(150, 20, 40))
    elif name == "push":
        im, d = _badge((24, 36, 54), (200, 230, 255))
        d.ellipse([6, 6, 9, 9], fill=(255, 255, 255))
        for k in range(8):
            a = k * math.pi / 4
            d.line([(8 + math.cos(a) * 3.2, 8 + math.sin(a) * 3.2), (8 + math.cos(a) * 6.4, 8 + math.sin(a) * 6.4)],
                   fill=(220, 240, 255), width=1)
    elif name == "jump":
        im, d = _badge((24, 36, 54), (200, 230, 255))
        d.line([(4, 12), (8, 8), (12, 12)], fill=(255, 255, 255), width=2)
        d.line([(4, 8), (8, 4), (12, 8)], fill=(140, 225, 255), width=2)
        d.arc([2, 11, 8, 15], 180, 360, fill=(200, 230, 255))
    elif name == "nimbus":
        im, d = _badge((34, 70, 120), (180, 220, 255))
        d.ellipse([2, 8, 8, 13], fill=(255, 255, 255))
        d.ellipse([5, 4, 12, 11], fill=(255, 255, 255))
        d.ellipse([8, 8, 14, 13], fill=(255, 255, 255))
        d.line([(3, 12), (13, 12)], fill=(190, 215, 245))
    elif name == "tremor":
        im, d = _badge((36, 26, 20), (150, 100, 60))
        d.rectangle([1, 10, 14, 14], fill=(110, 76, 46))
        d.line([(8, 2), (7, 6), (9, 9), (7, 14)], fill=(255, 160, 60), width=1)
        d.line([(9, 9), (12, 11)], fill=(255, 160, 60))
        for p in ((3, 8), (12, 6), (5, 5)):
            d.point(p, fill=(180, 150, 120))
    elif name == "drill":
        im, d = _badge((28, 26, 22), (140, 160, 120))
        d.polygon([(3, 4), (3, 12), (14, 8)], fill=(150, 150, 156))
        for x in (5, 7, 9, 11):
            d.line([(x, 4 + (x - 3) // 2), (x, 12 - (x - 3) // 2)], fill=(80, 80, 88))
        d.rectangle([1, 5, 3, 11], fill=(90, 200, 100))
    else:
        raise ValueError(name)
    px = im.load()
    for y in range(16):                        # guarantee glyph width 16 (an invisible pixel in the last column)
        if px[15, y][3] == 0:
            px[15, y] = (0, 0, 0, 1)
            break
    return im


def dim(im):
    out = im.copy()
    px = out.load()
    for y in range(16):
        for x in range(16):
            r, gg, b, a = px[x, y]
            if a > 1:
                lum = int((r * 0.3 + gg * 0.59 + b * 0.11) * 0.42)
                px[x, y] = (lum, lum, int(lum * 1.08), a)
    return out


DIGITS = {
    "0": ["01110", "10001", "10011", "10101", "11001", "10001", "01110"],
    "1": ["00100", "01100", "00100", "00100", "00100", "00100", "01110"],
    "2": ["01110", "10001", "00001", "00110", "01000", "10000", "11111"],
    "3": ["11110", "00001", "00001", "01110", "00001", "00001", "11110"],
    "4": ["00010", "00110", "01010", "10010", "11111", "00010", "00010"],
    "5": ["11111", "10000", "11110", "00001", "00001", "10001", "01110"],
    "6": ["00110", "01000", "10000", "11110", "10001", "10001", "01110"],
    "7": ["11111", "00001", "00010", "00100", "01000", "01000", "01000"],
    "8": ["01110", "10001", "10001", "01110", "10001", "10001", "01110"],
    "9": ["01110", "10001", "10001", "01111", "00001", "00010", "01100"],
}


def hud_assets(pack):
    font_dir = os.path.join(pack, "assets", NS, "textures", "font")
    os.makedirs(font_dir, exist_ok=True)
    n = len(ICON_ORDER)
    sheet = Image.new("RGBA", (16 * n, 32), (0, 0, 0, 0))
    for i, name in enumerate(ICON_ORDER):
        ic = draw_icon(name)
        sheet.paste(ic, (16 * i, 0))
        sheet.paste(dim(ic), (16 * i, 16))
    sheet.save(os.path.join(font_dir, "hud_icons.png"))

    dig = Image.new("RGBA", (80, 8), (0, 0, 0, 0))
    px = dig.load()
    for d, rows in DIGITS.items():
        base = int(d) * 8
        for y, row in enumerate(rows):
            for x, c in enumerate(row):
                if c == "1":
                    px[base + x, y] = (255, 255, 255, 255)
        px[base + 4, 7] = px[base + 4, 7] if px[base + 4, 7][3] else (0, 0, 0, 1)   # fixed glyph width of 5
    dig.save(os.path.join(font_dir, "hud_digits.png"))

    ready = "".join(chr(0xE000 + i) for i in range(n))
    cool = "".join(chr(0xE040 + i) for i in range(n))
    digits = "".join(chr(0xE080 + i) for i in range(10))
    adv = {}
    for k in range(9):
        adv[chr(0xE100 + k)] = 1 << k
        adv[chr(0xE110 + k)] = -(1 << k)
    g.write_json(os.path.join(pack, "assets", NS, "font", "hud.json"), {"providers": [
        {"type": "bitmap", "file": f"{NS}:font/hud_icons.png", "ascent": HUD_ASCENT_ICON, "height": 16, "chars": [ready, cool]},
        {"type": "bitmap", "file": f"{NS}:font/hud_digits.png", "ascent": HUD_ASCENT_DIGIT, "height": 8, "chars": [digits]},
        {"type": "space", "advances": adv},
    ]})


# ----------------------------------------------------------------------------
def item_def(pack, name):
    g.write_json(os.path.join(pack, "assets", NS, "items", f"{name}.json"),
                 {"model": {"type": "minecraft:model", "model": f"{NS}:item/{name}"}})


def model_out(pack, name, data):
    g.write_json(os.path.join(pack, "assets", NS, "models", "item", f"{name}.json"), data)


def build(pack):
    tex_dir = os.path.join(pack, "assets", NS, "textures", "item")
    os.makedirs(tex_dir, exist_ok=True)
    # Tier II chains: animated glowing textures + detailed models
    for cid in T2:
        name = f"{cid}_chain_t2"
        write_anim(tex_dir, name, t2_frames(cid), frametime=3)
        model_out(pack, name, chain_model_t2(cid))
        item_def(pack, name)
    # special items
    write_anim(tex_dir, "evolve_soul", pulse_frames(tex_evolve(), (B_ORG, C_ORG, D_ORG), seed=11), frametime=3)
    model_out(pack, "evolve_soul", evolve_model())
    item_def(pack, "evolve_soul")
    tex_book().save(os.path.join(tex_dir, "book_of_chain.png"))
    model_out(pack, "book_of_chain", book_model())
    item_def(pack, "book_of_chain")
    # ability visuals
    tex_shark_mouth().save(os.path.join(tex_dir, "shark_mouth.png"))
    for nm, closed in (("shark_mouth_open", False), ("shark_mouth_closed", True)):
        model_out(pack, nm, mouth_model(closed))
        item_def(pack, nm)
    write_anim(tex_dir, "fireball", tex_fireball_frames(), frametime=2)
    model_out(pack, "fireball", fireball_model())
    item_def(pack, "fireball")
    write_anim(tex_dir, "nimbus", tex_nimbus_frames(), frametime=5)
    model_out(pack, "nimbus", nimbus_model())
    item_def(pack, "nimbus")
    tex_drill().save(os.path.join(tex_dir, "earth_drill.png"))
    model_out(pack, "earth_drill", drill_model())
    item_def(pack, "earth_drill")
    write_anim(tex_dir, "lightning_streak", tex_streak_frames(), frametime=1)
    model_out(pack, "lightning_streak", streak_model())
    item_def(pack, "lightning_streak")
    hud_assets(pack)

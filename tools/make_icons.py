#!/usr/bin/env python3
"""Régénère les icônes PNG (anciens Android) et l'aperçu du logo Spectre.
Les icônes vectorielles (Android 8+) sont dans res/drawable*/ic_launcher_*.xml : garde les deux
alignés si tu modifies la forme. Usage : python3 tools/make_icons.py   (nécessite Pillow)"""
import math, os
from PIL import Image, ImageDraw, ImageChops

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "app", "src", "main", "res")
BG1, BG2 = (36, 21, 72), (10, 10, 16)
ACCENT = (155, 124, 255)
EYE = (27, 18, 54)

def bez(p0, p1, p2, p3, n=24):
    out = []
    for i in range(1, n + 1):
        t = i / n
        a = (1 - t) ** 3; b = 3 * (1 - t) ** 2 * t; c = 3 * (1 - t) * t ** 2; d = t ** 3
        out.append((a * p0[0] + b * p1[0] + c * p2[0] + d * p3[0],
                    a * p0[1] + b * p1[1] + c * p2[1] + d * p3[1]))
    return out

def ghost_points():
    pts = [(38, 54)]
    pts += bez((38, 54), (38, 42), (45, 33), (54, 33))
    pts += bez((54, 33), (63, 33), (70, 42), (70, 54))
    pts += [(70, 74), (65.5, 70), (61, 75), (57.5, 70), (54, 75), (50.5, 70), (47, 75), (42.5, 70), (38, 74)]
    return pts

def render(size, shape):
    S = size * 4
    k = S / 108.0
    sc = lambda pts: [(x * k, y * k) for x, y in pts]

    # fond : dégradé diagonal + halo
    bg = Image.new("RGB", (S, S))
    px = bg.load()
    for y in range(S):
        for x in range(S):
            t = (x + y) / (2.0 * S)
            px[x, y] = tuple(int(BG1[i] + (BG2[i] - BG1[i]) * t) for i in range(3))
    glow = Image.new("L", (S, S), 0)
    gd = ImageDraw.Draw(glow)
    for r in range(int(40 * k), 0, -2):
        a = int(90 * (1 - r / (40 * k)) ** 2)
        gd.ellipse([54 * k - r, 54 * k - r, 54 * k + r, 54 * k + r], fill=a)
    bg.paste(Image.new("RGB", (S, S), ACCENT), (0, 0), glow)

    img = bg.copy()
    d = ImageDraw.Draw(img)

    # anneau ouvert (symbole power) + trait
    cx = cy = 54 * k
    r = 31 * k
    w = max(2, int(3 * k))
    arc = []
    for i in range(0, 1281):
        a = math.radians(-70 + i / 4.0)
        arc.append((cx + r * math.cos(a), cy + r * math.sin(a)))
    d.line(arc, fill=ACCENT, width=w, joint="curve")
    for p in (arc[0], arc[-1]):
        d.ellipse([p[0] - w / 2, p[1] - w / 2, p[0] + w / 2, p[1] + w / 2], fill=ACCENT)
    d.line([(54 * k, 21.5 * k), (54 * k, 30 * k)], fill=ACCENT, width=w)
    for p in ((54 * k, 21.5 * k), (54 * k, 30 * k)):
        d.ellipse([p[0] - w / 2, p[1] - w / 2, p[0] + w / 2, p[1] + w / 2], fill=ACCENT)

    # fantôme : dégradé blanc -> lavande
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).polygon(sc(ghost_points()), fill=255)
    grad = Image.new("RGB", (S, S))
    gp = grad.load()
    for y in range(S):
        t = max(0.0, min(1.0, (y / k - 33) / 42.0))
        c = tuple(int(255 + (v - 255) * t) for v in (207, 194, 255))
        for x in range(S):
            gp[x, y] = c
    img.paste(grad, (0, 0), mask)

    # yeux
    for ex in (48.5, 59.5):
        d.ellipse([(ex - 2.8) * k, (53 - 3.6) * k, (ex + 2.8) * k, (53 + 3.6) * k], fill=EYE)

    img = img.resize((size, size), Image.LANCZOS)

    # masque de forme (icônes "legacy")
    m = Image.new("L", (size * 4, size * 4), 0)
    md = ImageDraw.Draw(m)
    if shape == "round":
        md.ellipse([0, 0, size * 4 - 1, size * 4 - 1], fill=255)
    else:
        md.rounded_rectangle([0, 0, size * 4 - 1, size * 4 - 1], radius=int(size * 4 * 0.22), fill=255)
    m = m.resize((size, size), Image.LANCZOS)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    out.paste(img, (0, 0), m)
    return out

if __name__ == "__main__":
    sizes = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
    for dpi, s in sizes.items():
        folder = os.path.join(ROOT, "mipmap-" + dpi)
        os.makedirs(folder, exist_ok=True)
        render(s, "square").save(os.path.join(folder, "ic_launcher.png"))
        render(s, "round").save(os.path.join(folder, "ic_launcher_round.png"))
    render(512, "square").save(os.path.join(ROOT, "..", "..", "..", "logo_spectre_512.png"))
    print("icônes générées")

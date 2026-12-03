"""Draws Tung Tung Tung Sahur for the mod: a log with a face, thin wooden limbs, a baseball bat.
An original drawing made for the mod; the texture it writes is
src/main/resources/assets/minerefine-hud/textures/gui/tung.png (128x176).

Drawn at 4x and scaled down so edges come out smooth. Needs Pillow.
Usage: python tools/draw_tung.py OUT.png [preview.png]
"""
import math
import random
import sys

from PIL import Image, ImageDraw

S = 4                      # supersampling
W, H = 128, 176            # final texture size
w, h = W * S, H * S

OUT = (40, 24, 12, 255)    # outline
WOOD_L = (226, 186, 132)
WOOD = (199, 152, 98)
WOOD_D = (150, 104, 60)
GRAIN = (160, 112, 66)
LIMB = (178, 128, 76)
BAT = (214, 170, 110)
BAT_D = (156, 108, 58)

img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
d = ImageDraw.Draw(img)


def P(x, y):
    return (x * S, y * S)


def thick_line(p1, p2, width, fill, outline=OUT, ow=2.5):
    """A rounded stick from p1 to p2 (final-pixel coordinates), with an outline."""
    for wid, col in ((width + 2 * ow, outline), (width, fill)):
        d.line([P(*p1), P(*p2)], fill=col, width=int(wid * S))
        r = wid * S / 2
        for (x, y) in (p1, p2):
            d.ellipse([x * S - r, y * S - r, x * S + r, y * S + r], fill=col)


# ---------------------------------------------------------------- bat (behind the body)
# Held in the raised right hand, leaning back over the shoulder.
hand = (101, 70)
tip = (118, 10)
ang = math.atan2(tip[1] - hand[1], tip[0] - hand[0])
nx, ny = -math.sin(ang), math.cos(ang)


def bat_poly(grow):
    pts = []
    steps = 24
    for side in (1, -1):
        rng = range(steps + 1) if side == 1 else range(steps, -1, -1)
        for i in rng:
            t = i / steps
            # Thin handle widening to the barrel.
            r = (2.2 + 5.8 * (t ** 1.6)) + grow
            x = hand[0] - 6 * math.cos(ang) + (tip[0] - hand[0] + 6 * math.cos(ang)) * t
            y = hand[1] - 6 * math.sin(ang) + (tip[1] - hand[1] + 6 * math.sin(ang)) * t
            pts.append(P(x + side * nx * r, y + side * ny * r))
    return pts


d.polygon(bat_poly(2.5), fill=OUT)
# Rounded barrel end.
r = (8.0 + 2.5) * S
d.ellipse([tip[0] * S - r, tip[1] * S - r, tip[0] * S + r, tip[1] * S + r], fill=OUT)
d.polygon(bat_poly(0), fill=BAT)
r = 8.0 * S
d.ellipse([tip[0] * S - r, tip[1] * S - r, tip[0] * S + r, tip[1] * S + r], fill=BAT)
# A darker side along the bat for roundness.
shade = []
for i in range(25):
    t = i / 24
    rr = 2.2 + 5.8 * (t ** 1.6)
    x = hand[0] + (tip[0] - hand[0]) * t
    y = hand[1] + (tip[1] - hand[1]) * t
    shade.append(P(x - nx * rr * 0.9, y - ny * rr * 0.9))
d.line(shade, fill=BAT_D, width=int(2.2 * S))

# ---------------------------------------------------------------- legs
thick_line((52, 140), (50, 166), 6.5, LIMB)
thick_line((76, 140), (78, 166), 6.5, LIMB)
# Feet.
for (x1, x2) in ((40, 54), (74, 88)):
    d.rounded_rectangle([P(x1 - 2.5, 161), P(x2 + 2.5, 172)], radius=5 * S, fill=OUT)
    d.rounded_rectangle([P(x1, 163.5), P(x2, 169.5)], radius=3 * S, fill=LIMB)

# ---------------------------------------------------------------- arms
thick_line((38, 78), (22, 110), 6, LIMB)        # left arm hanging
thick_line((90, 80), (104, 94), 6, LIMB)        # right upper arm
thick_line((104, 94), (101, 72), 6, LIMB)       # right forearm up to the bat
for c in ((22, 112), (101, 70)):                # hands
    rr = 6.5
    d.ellipse([P(c[0] - rr - 2.5, c[1] - rr - 2.5), P(c[0] + rr + 2.5, c[1] + rr + 2.5)], fill=OUT)
    d.ellipse([P(c[0] - rr, c[1] - rr), P(c[0] + rr, c[1] + rr)], fill=LIMB)

# ---------------------------------------------------------------- the log
bx1, bx2, by1, by2 = 34, 94, 24, 146
d.rounded_rectangle([P(bx1 - 3, by1 - 3), P(bx2 + 3, by2 + 3)], radius=16 * S, fill=OUT)
body = Image.new("RGBA", (w, h), (0, 0, 0, 0))
bd = ImageDraw.Draw(body)
# Cylinder shading: light in the middle, darker to the sides.
for x in range(bx1 * S, bx2 * S):
    t = (x - bx1 * S) / ((bx2 - bx1) * S)
    k = math.cos((t - 0.42) * math.pi * 0.95)
    k = max(0.0, k)
    col = tuple(int(WOOD_D[i] + (WOOD_L[i] - WOOD_D[i]) * k) for i in range(3)) + (255,)
    bd.line([(x, by1 * S), (x, by2 * S)], fill=col)
mask = Image.new("L", (w, h), 0)
ImageDraw.Draw(mask).rounded_rectangle([P(bx1, by1), P(bx2, by2)], radius=14 * S, fill=255)
img.paste(body, (0, 0), mask)

# Grain: wavy vertical lines and a knot.
rnd = random.Random(7)
grain = Image.new("RGBA", (w, h), (0, 0, 0, 0))
gd = ImageDraw.Draw(grain)
for gx in (40, 47, 81, 88, 63):
    pts = []
    phase = rnd.random() * 6
    for y in range(by1 + 14, by2 - 4, 2):
        pts.append(P(gx + 1.3 * math.sin(y / 9 + phase), y))
    gd.line(pts, fill=GRAIN + (150,), width=int(1.2 * S))
gd.ellipse([P(43, 118), P(53, 130)], outline=GRAIN + (200,), width=int(1.4 * S))
gd.ellipse([P(46, 122), P(50, 126)], fill=WOOD_D + (220,))
img.paste(grain, (0, 0), Image.composite(grain, Image.new("RGBA", (w, h)), mask))

# Cut top: a lighter ring end.
d.ellipse([P(bx1 + 4, by1 + 1), P(bx2 - 4, by1 + 13)], fill=(232, 198, 146), outline=WOOD_D, width=int(1.5 * S))
d.ellipse([P(bx1 + 14, by1 + 4), P(bx2 - 14, by1 + 10)], outline=(196, 152, 100), width=int(1.2 * S))
d.ellipse([P(61, 6.5 + by1 - 0.5), P(67, by1 + 8)], fill=(186, 140, 88))

# ---------------------------------------------------------------- face
# Eyebrows: thick, flat and a little stern.
d.polygon([P(39, 47), P(60, 50), P(60, 55), P(38, 52)], fill=OUT)
d.polygon([P(68, 50), P(89, 47), P(90, 52), P(68, 55)], fill=OUT)
# Eyes: big, round, wide open.
for cx in (50, 78):
    cy = 64
    d.ellipse([P(cx - 10.5, cy - 9.5), P(cx + 10.5, cy + 9.5)], fill=OUT)
    d.ellipse([P(cx - 9, cy - 8), P(cx + 9, cy + 8)], fill=(250, 250, 246))
    d.ellipse([P(cx - 4, cy - 3.5), P(cx + 4, cy + 4.5)], fill=(20, 14, 10))
    d.ellipse([P(cx - 2.2, cy - 2.2), P(cx - 0.2, cy - 0.2)], fill=(255, 255, 255))
# Nose: a small knot bump.
d.ellipse([P(61, 74), P(67, 82)], fill=WOOD_D)
d.arc([P(60, 73), P(68, 83)], 200, 340, fill=OUT, width=int(1.2 * S))
# Mouth: a wide, slightly lopsided grin.
d.chord([P(46, 82), P(82, 104)], 15, 165, fill=(70, 30, 20), outline=OUT, width=int(2 * S))
d.chord([P(54, 95), P(74, 104)], 200, 340, fill=(190, 80, 70))
d.rectangle([P(56, 93.5), P(72, 96.5)], fill=(245, 240, 230))

# ---------------------------------------------------------------- finish
out = img.resize((W, H), Image.LANCZOS)
out.save(sys.argv[1])
if len(sys.argv) > 2:
    bg = Image.new("RGBA", (W * 3 + 40, H * 3 + 40), (42, 26, 13, 255))
    big = img.resize((W * 3, H * 3), Image.LANCZOS)
    bg.alpha_composite(big, (20, 20))
    bg.save(sys.argv[2])

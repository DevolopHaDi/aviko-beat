#!/usr/bin/env python3
# Frames the Myket store screenshots (1.5.8): each raw 1080x1920 capture of
# the real Myket build (MyketStoreShotsTest) on the icon's coral-red gradient
# with one short Persian caption on top, in the app's own font (Estedad).
# Usage: frame_shots.py <raw dir> <framed dir>
import os, sys
from PIL import Image, ImageDraw, ImageFilter, ImageFont

RAW, OUT = sys.argv[1], sys.argv[2]
os.makedirs(OUT, exist_ok=True)
FONT = os.path.join(os.path.dirname(__file__), "../../app/src/main/res/font/estedad_extrabold.ttf")
W, H = 1080, 1920
TOP, BOTTOM = (0xFD, 0x53, 0x5C), (0xF3, 0x1C, 0x37)
SHOTS = [
    ("01-home-mixes.png", "میکس‌های هر روز، از آهنگ‌های خودت"),
    ("02b-now-playing-queue.png", "پخش ساده و روان"),
    ("03-lock-player.png", "کنترل از روی صفحهٔ قفل"),
]

def gradient():
    g = Image.new("RGB", (W, H))
    px = g.load()
    for y in range(H):
        for x in range(0, W):
            t = (x / W + y / H) / 2
            px[x, y] = tuple(int(a + (b - a) * t) for a, b in zip(TOP, BOTTOM))
    return g

base = gradient()
for name, caption in SHOTS:
    shot = Image.open(os.path.join(RAW, name)).convert("RGB")
    img = base.copy()
    d = ImageDraw.Draw(img)
    size = 76
    while True:
        font = ImageFont.truetype(FONT, size, layout_engine=ImageFont.Layout.RAQM)
        box = d.textbbox((0, 0), caption, font=font, direction="rtl", language="fa")
        if box[2] - box[0] <= W - 120 or size <= 40:
            break
        size -= 2
    tw = box[2] - box[0]
    d.text(((W - tw) / 2 - box[0], 120), caption, font=font, fill="white", direction="rtl", language="fa")
    # The screen, scaled, rounded, with a soft shadow.
    sw = 820
    sh = int(shot.height * sw / shot.width)
    s = shot.resize((sw, sh), Image.LANCZOS)
    x, y = (W - sw) // 2, 330
    mask = Image.new("L", (sw, sh), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, sw - 1, sh - 1), radius=56, fill=255)
    shadow = Image.new("L", (W, H), 0)
    ImageDraw.Draw(shadow).rounded_rectangle((x, y + 18, x + sw, y + sh + 18), radius=56, fill=120)
    shadow = shadow.filter(ImageFilter.GaussianBlur(28))
    img.paste((90, 0, 20), (0, 0), shadow)
    img.paste(s, (x, y), mask)
    img.save(os.path.join(OUT, name), optimize=True)
    print(name, "caption", size, "px, width", tw)

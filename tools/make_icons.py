#!/usr/bin/env python3
"""Generate the launcher icon and banner so no binaries live in git."""
import os, sys
from PIL import Image, ImageDraw
res = sys.argv[1] if len(sys.argv) > 1 else "res"
def grad(w, h, c1, c2):
    img = Image.new("RGB", (w, h))
    for y in range(h):
        t = y / max(1, h - 1)
        img.paste(tuple(int(c1[i] + (c2[i]-c1[i])*t) for i in range(3)), [0, y, w, y+1])
    return img
def spark(d, cx, cy, s):
    d.ellipse([cx-18*s, cy-18*s, cx+18*s, cy+18*s], outline=(255,255,255), width=int(5*s))
    d.line([cx-7*s, cy, cx-1*s, cy+7*s], fill=(255,255,255), width=int(5*s))
    d.line([cx-1*s, cy+7*s, cx+9*s, cy-8*s], fill=(255,255,255), width=int(5*s))
os.makedirs(os.path.join(res, "mipmap-xhdpi"), exist_ok=True)
ic = grad(96, 96, (10,20,30), (20,120,90)); spark(ImageDraw.Draw(ic), 48, 48, 1.0)
ic.save(os.path.join(res, "mipmap-xhdpi", "icon.png"))
bn = grad(320, 180, (10,20,30), (18,110,84)); spark(ImageDraw.Draw(bn), 60, 90, 1.6)
bn.save(os.path.join(res, "mipmap-xhdpi", "banner.png"))
print("icons generated")

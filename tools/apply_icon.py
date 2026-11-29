# -*- coding: utf-8 -*-
"""
جایگزینی آیکون/لوگوی الوند با تصویر منبع (مربع، ترجیحاً 1024+).
اجرا:  python tools/apply_icon.py <مسیر تصویر منبع>
خروجی‌ها:
  - drawable-nodpi/alvand_icon.png  (۴۳۲) — منبع فورگراند آیکون تطبیقی + ویجت
  - drawable-nodpi/alvand_mark.png  (1024) — لوگوی داخل اپ (Welcome/About)
  - mipmap-{mdpi..xxxhdpi}/ic_launcher.png — آیکون قدیمی لانچر (48/72/96/144/192)
"""
import sys
from PIL import Image

SRC = sys.argv[1]
ROOT = "app/src/main/res"

im = Image.open(SRC)
im = im.convert("RGBA")
side = min(im.size)
im = im.crop((
    (im.width - side) // 2,
    (im.height - side) // 2,
    (im.width + side) // 2,
    (im.height + side) // 2,
))

def save(target: str, size: int):
    out = im.resize((size, size), Image.LANCZOS)
    out.save(target, optimize=True)
    print(f"{target} -> {size}x{size}")

save(f"{ROOT}/drawable-nodpi/alvand_icon.png", 432)
save(f"{ROOT}/drawable-nodpi/alvand_mark.png", 1024)
for dpi, size in [("mdpi", 48), ("hdpi", 72), ("xhdpi", 96), ("xxhdpi", 144), ("xxxhdpi", 192)]:
    save(f"{ROOT}/mipmap-{dpi}/ic_launcher.png", size)
print("OK")

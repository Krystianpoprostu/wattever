#!/usr/bin/env python3
"""Zamienia czcionki TTF na bitmapy 1-bit dla licznika (core/src/fonts.cpp). Wymaga Pillow."""
import os
from PIL import Image, ImageDraw, ImageFont
K = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'rdzen')
FULL = ''.join(map(chr, range(32, 127))) + '°·ĄĆĘŁŃÓŚŹŻąćęłńóśźż–…'
NUM = ' 0123456789,:-+.%'
SETS = [(s, 'Bold', FULL if s <= 120 else NUM) for s in (20, 24, 28, 36, 46, 58, 72, 92, 120, 150, 190)] + [(s, 'SemiBold', FULL) for s in (20, 24, 28)]
out = ['// Wygenerowane przez tools/generate_fonts.py - nie edytowac. Barlow Semi Condensed, licencja OFL.', '#include "canvas.h"', 'namespace bm {']
idx = []
for size, w, chars in SETS:
    f = ImageFont.truetype(f'{K}/fonts/BarlowSemiCondensed-{w}.ttf', size)
    data, gl = bytearray(), []
    for c in sorted(chars):
        l, t, r, b = f.getbbox(c, anchor='ls')
        W, H = max(0, r - l), max(0, b - t)
        off = len(data)
        if W and H:
            im = Image.new('L', (W, H), 0)
            ImageDraw.Draw(im).text((-l, -t), c, 255, font=f, anchor='ls')
            px = im.load()
            for y in range(H):
                row = bytearray((W + 7) // 8)
                for x in range(W):
                    if px[x, y] > 110: row[x >> 3] |= 128 >> (x & 7)
                data += row
        gl.append(f'{{{ord(c)},{off},{W},{H},{l},{t},{round(f.getlength(c))}}}')
    n = f'{w}{size}'
    out.append(f'static const uint8_t d{n}[]={{{",".join(map(str, data))}}};')
    out.append(f'static const Glyph g{n}[]={{{",".join(gl)}}};')
    idx.append(f'{{{size},{1 if w == "Bold" else 0},{len(gl)},g{n},d{n}}}')
out.append(f'const Font FONTS[]={{{",".join(idx)}}};\nconst int NFONTS={len(idx)};\n}}')
open(f'{K}/src/fonts.cpp', 'w').write('\n'.join(out) + '\n')

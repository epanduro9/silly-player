#!/usr/bin/env python3
"""Generate the web player's PWA icons (vinyl record on plum).

The PNGs are not committed (binary); run this once after cloning:
    python3 scripts/make-icons.py
Writes web/icons/icon-{180,192,512}.png. Pure stdlib.
"""
import math, struct, zlib, pathlib

BG = (30, 27, 38)       # plum
DISC = (18, 16, 24)
GROOVE = (52, 46, 66)
LABEL = (245, 168, 196)  # pink
HOLE = (242, 237, 247)

def pixel(x, y, n):
    cx = cy = n / 2
    r = math.hypot(x - cx, y - cy) / (n / 2)
    if r > 0.92:
        return BG
    if r < 0.07:
        return HOLE
    if r < 0.34:
        return LABEL
    # grooves: alternating rings
    ring = int(r * 40) % 2
    return GROOVE if ring else DISC

def write_png(path, n):
    raw = b""
    for y in range(n):
        raw += b"\x00" + b"".join(bytes(pixel(x, y, n)) for x in range(n))
    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)
    png = (b"\x89PNG\r\n\x1a\n"
           + chunk(b"IHDR", struct.pack(">IIBBBBB", n, n, 8, 2, 0, 0, 0))
           + chunk(b"IDAT", zlib.compress(raw, 9))
           + chunk(b"IEND", b""))
    path.write_bytes(png)
    print("wrote", path, len(png), "bytes")

if __name__ == "__main__":
    out = pathlib.Path(__file__).resolve().parent.parent / "web" / "icons"
    out.mkdir(parents=True, exist_ok=True)
    for n in (180, 192, 512):
        write_png(out / f"icon-{n}.png", n)

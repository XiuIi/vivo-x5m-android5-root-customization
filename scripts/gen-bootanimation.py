#!/usr/bin/env python3
"""
Generate a bootanimation.zip with vertical stripes and a gentle wave.

Requires Pillow: pip install pillow
"""

import argparse
import math
import os
import zipfile

from PIL import Image


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--width", type=int, default=720)
    p.add_argument("--height", type=int, default=1280)
    p.add_argument("--fps", type=int, default=24)
    p.add_argument("--seconds", type=float, default=2.0)
    p.add_argument("--stripe-colors", default="5BCEFA,F5A9B8,FFFFFF,F5A9B8,5BCEFA")
    p.add_argument("--wave-amplitude", type=int, default=12)
    p.add_argument("--fade-in-seconds", type=float, default=0.8)
    p.add_argument("--out", default="bootanimation.zip")
    args = p.parse_args()

    colors = [tuple(int(c[i:i+2], 16) for i in (0, 2, 4))
              for c in args.stripe_colors.split(",")]
    w, h = args.width, args.height
    frames = max(1, int(args.fps * args.seconds))
    fade_frames = max(0, int(args.fps * args.fade_in_seconds))
    stripe_w = w // len(colors)

    tmp = args.out + ".frames"
    part0 = os.path.join(tmp, "part0")
    part1 = os.path.join(tmp, "part1")
    os.makedirs(part0, exist_ok=True)
    os.makedirs(part1, exist_ok=True)

    for i in range(frames):
        img = Image.new("RGB", (w, h))
        px = img.load()
        phase = 2 * math.pi * i / frames
        for x in range(w):
            ci = min(len(colors) - 1, x // stripe_w)
            base = colors[ci]
            if i < fade_frames:
                factor = (i + 1) / fade_frames
            else:
                factor = 1.0
            # Vertical wave offset changes slowly across the screen.
            shift = int(args.wave_amplitude * math.sin(phase + x * 0.02))
            for y in range(h):
                yy = (y + shift) % h
                # Small brightness modulation so motion is visible.
                mod = 0.92 + 0.08 * math.sin(phase + yy * 0.01)
                r = max(0, min(255, int(base[0] * factor * mod)))
                g = max(0, min(255, int(base[1] * factor * mod)))
                b = max(0, min(255, int(base[2] * factor * mod)))
                px[x, y] = (r, g, b)
        img.save(os.path.join(part0, f"{i:05d}.png"))

    # part1: one still frame, looped after part0.
    Image.open(os.path.join(part0, f"{frames-1:05d}.png")).save(
        os.path.join(part1, "00000.png")
    )

    with open(os.path.join(tmp, "desc.txt"), "w") as f:
        f.write(f"{w} {h} {args.fps}\n")
        f.write(f"p 1 0 part0\n")
        f.write("p 0 0 part1\n")

    with zipfile.ZipFile(args.out, "w") as z:
        z.write(os.path.join(tmp, "desc.txt"), "desc.txt",
                compress_type=zipfile.ZIP_STORED)
        for part in ("part0", "part1"):
            d = os.path.join(tmp, part)
            for name in sorted(os.listdir(d)):
                z.write(os.path.join(d, name), f"{part}/{name}",
                        compress_type=zipfile.ZIP_STORED)

    print(f"wrote {args.out}: {frames} frames, {w}x{h}@{args.fps}fps")


if __name__ == "__main__":
    main()

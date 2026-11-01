"""Draws app.ico (blue card with a phone and a green "received" arrow). Needs Pillow."""
import os
from PIL import Image, ImageDraw

S = 1024  # drawn large, then scaled down for each icon size
img = Image.new("RGBA", (S, S), (0, 0, 0, 0))

# Rounded square with a diagonal blue gradient (the phone app's card colours)
grad = Image.new("RGBA", (S, S))
top, bottom = (0x16, 0x77, 0xFF), (0x00, 0x40, 0xA8)
px = grad.load()
for y in range(S):
    for x in range(S):
        t = (x + y) / (2 * S)
        px[x, y] = tuple(int(a + (b - a) * t) for a, b in zip(top, bottom)) + (255,)
mask = Image.new("L", (S, S), 0)
ImageDraw.Draw(mask).rounded_rectangle((40, 40, S - 40, S - 40), radius=220, fill=255)
img.paste(grad, (0, 0), mask)

d = ImageDraw.Draw(img)
# Phone outline
d.rounded_rectangle((300, 190, 640, 830), radius=70, outline="white", width=56)
d.rounded_rectangle((420, 250, 520, 280), radius=15, fill="white")
# Green coin with a down-left "received" arrow
cx, cy, r = 690, 690, 190
d.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(0x22, 0xC5, 0x5E), outline=(0x0E, 0x11, 0x16), width=28)
w = 44
d.line((cx + 80, cy - 80, cx - 70, cy + 70), fill="white", width=w)
d.line((cx - 80, cy + 80, cx - 80, cy - 30), fill="white", width=w)
d.line((cx - 80, cy + 80, cx + 30, cy + 80), fill="white", width=w)

out = os.path.join(os.path.dirname(os.path.abspath(__file__)), "app.ico")
img.save(out, sizes=[(16, 16), (24, 24), (32, 32), (48, 48), (64, 64), (128, 128), (256, 256)])
img.resize((256, 256), Image.LANCZOS).save(out.replace(".ico", ".png"))
print(out)

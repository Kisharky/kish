"""Draws tour.webp from the screenshots that every build makes of the phone and the watch.
python docs/pictures/tour.py folder-with-the-builds-branch folder-with-the-builds-taps-branch"""
import pathlib, sys
from PIL import Image, ImageDraw, ImageFont, ImageFilter

shots, taps, here = pathlib.Path(sys.argv[1]), pathlib.Path(sys.argv[2]), pathlib.Path(__file__).parent
face = ImageFont.truetype(str(here.parent.parent / "android/shared/res/font/inter_tight_300.ttf"), 46)
W, H = 1280, 760
SCENES = [
    ("2-home", "w-1-home", ["Say \u201cHey Kish\u201d,", "or touch the watch."], (107, 107, 255)),
    ("7-call", "w-2-call", ["It listens through", "your glasses."], (240, 98, 200)),
    ("2b-home-lower", "w-5-text", ["It reads a text back.", "Your yes sends it."], (255, 106, 61)),
    ("taps/t-guide-spotify-on", "w-8-kannada", ["Your own songs and", "playlists, by name", "or by mood."], (233, 242, 124)),
    ("3-Modes", "w-10b-timer", ["Nine modes, switched", "by voice."], (156, 201, 255)),
    ("taps/t-guide-tv-buttons", "w-7-booking", ["The TV and the laptop", "listen too."], (143, 216, 190)),
    ("3-Memory", "w-15-holding", ["See, correct or delete", "what it remembers."], (232, 138, 168)),
    ("watch/p-update", "w-1-home", ["New versions pop up.", "Tap Update."], (107, 107, 255)),
]

def rounded(im, r):
    k = 3; m = Image.new("L", (im.width * k, im.height * k)); ImageDraw.Draw(m).rounded_rectangle((0, 0, m.width - 1, m.height - 1), r * k, fill=255)
    return m.resize(im.size, Image.LANCZOS)

def scene(phone, watch, lines, light):
    im = Image.new("RGB", (W, H))
    glow = Image.new("RGB", (W // 8, H // 8)); ImageDraw.Draw(glow).ellipse((62, 48, 128, 118), fill=tuple(int(c * .55) for c in light))
    im.paste(glow.filter(ImageFilter.GaussianBlur(15)).resize((W, H), Image.BICUBIC))
    d = ImageDraw.Draw(im)
    for i, l in enumerate(lines): d.text((64, H // 2 - 4 - 29 * len(lines) + i * 58), l, font=face, fill=(245, 245, 247))
    p = Image.open(taps / f"{phone[5:]}.png" if phone.startswith("taps/") else shots / f"{phone}.png").convert("RGB"); p = p.resize((304, round(304 * p.height / p.width)), Image.LANCZOS)
    x, y = 556, (H - p.height) // 2
    f = Image.new("RGB", (p.width + 14, p.height + 14), (58, 58, 64)); im.paste(f, (x - 7, y - 7), rounded(f, 45)); im.paste(p, (x, y), rounded(p, 38))
    cx, cy, r = 1072, H // 2, 128
    strap = Image.new("RGB", (132, 640), (26, 26, 30)); im.paste(strap, (cx - 66, cy - 320), rounded(strap, 30))
    ring = Image.new("RGB", (2 * r + 26, 2 * r + 26), (58, 58, 64)); im.paste(ring, (cx - r - 13, cy - r - 13), rounded(ring, r + 13))
    w = Image.open(shots / "watch" / f"{watch}.png").convert("RGB").resize((2 * r, 2 * r), Image.LANCZOS); im.paste(w, (cx - r, cy - r), rounded(w, r))
    out = im.convert("RGBA"); out.putalpha(rounded(im, 28)); return out

pages = [scene(*s) for s in SCENES]
frames, times = [], []
for i, a in enumerate(pages):
    frames.append(a); times.append(2600)
    b = pages[(i + 1) % len(pages)]
    for k in range(1, 6):
        u = k / 6; frames.append(Image.blend(a, b, u * u * (3 - 2 * u))); times.append(45)
frames[0].save(here / "tour.webp", save_all=True, append_images=frames[1:], duration=times, loop=0, quality=82, method=6)
print((here / "tour.webp").stat().st_size // 1024, "KB")
sheet = Image.new("RGB", (3 * 640, 3 * 380), (255, 255, 255))
for i, p in enumerate(pages): q = p.resize((640, 380)); sheet.paste(q, ((i % 3) * 640, (i // 3) * 380), q)
sheet.save("/tmp/tour-sheet.png")

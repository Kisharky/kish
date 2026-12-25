"""Makes the setup guide's pictures from the screens the button test photographs, with a ring around what to tap.
python docs/pictures/setup.py folder-with-the-builds-taps-branch"""
import json, pathlib, sys
from PIL import Image, ImageDraw, ImageFont

shots, here = pathlib.Path(sys.argv[1]), pathlib.Path(__file__).parent; out = here / "setup"
out.mkdir(exist_ok=True)
MAGENTA, WIDE, TALL = (240, 98, 200), 1080, 1560 # the part of the phone's screen that's kept
K = 0.5
readme = (here.parent.parent / "README.md").read_text()
for name, (x1, y1, x2, y2) in json.loads((shots / "guide.json").read_text()).items():
    if f"setup/{name.replace(' ', '-')}.webp" not in readme: continue
    im = Image.open(shots / f"t-guide-{name.replace(' ', '-')}.png").convert("RGB")
    if name == "tv buttons": x1 = WIDE - x2 # the whole row
    # From the top of the page if the button is in that part, else with the button low in the picture, as it is on the phone.
    top = 120 if y2 < 120 + TALL - 90 else min(im.height - TALL, y2 + 170 - TALL)
    im = im.crop((0, top, WIDE, top + TALL)).resize((int(WIDE * K), int(TALL * K)), Image.LANCZOS)
    s = 4; ring = Image.new("L", (im.width * s, im.height * s)); d = ImageDraw.Draw(ring)
    box = [x1 * K - 7, (y1 - top) * K - 7, x2 * K + 7, (y2 - top) * K + 7]; box = [max(4, box[0]), box[1], min(im.width - 5, box[2]), box[3]]
    d.rounded_rectangle([v * s for v in box], min(box[3] - box[1], 64) / 2 * s, outline=255, width=5 * s)
    if name != "spotify on": im.paste(Image.new("RGB", im.size, MAGENTA), (0, 0), ring.resize(im.size, Image.LANCZOS)) # nothing to tap there any more
    # A thin frame with round corners, so black screens stand out on a black page too.
    m = Image.new("L", (im.width * s, im.height * s)); ImageDraw.Draw(m).rounded_rectangle((0, 0, m.width - 1, m.height - 1), 34 * s, fill=255)
    e = Image.new("L", m.size); ImageDraw.Draw(e).rounded_rectangle((0, 0, e.width - 1, e.height - 1), 34 * s, outline=255, width=3 * s)
    im.paste(Image.new("RGB", im.size, (70, 70, 78)), (0, 0), e.resize(im.size, Image.LANCZOS))
    im = im.convert("RGBA"); im.putalpha(m.resize(im.size, Image.LANCZOS))
    f = out / f"{name.replace(' ', '-')}.webp"; im.save(f, quality=84, method=6); print(f.name, f.stat().st_size // 1024, "KB")

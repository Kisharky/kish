"""Draws banner.svg. Words become outlines, so they look the same everywhere, Kannada included.   python docs/pictures/banner.py"""
import math, pathlib
import uharfbuzz as hb
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.ttLib import TTFont

here = pathlib.Path(__file__).parent
fonts = here.parent.parent / "android/shared/res/font"
kannada = next((here.parent.parent / "android").rglob("*annada*.ttf"))
W, H, LOOP = 1280, 620, 18.0
MAGENTA, VIOLET, PAPER, SOFT, LIME = "#F062C8", "#6B6BFF", "#F5F5F7", "#A1A1A8", "#E9F27C"
cache = {}

def font(path):
    if path not in cache:
        tt = TTFont(path)
        cache[path] = (tt, tt.getGlyphSet(), hb.Font(hb.Face(path.read_bytes())), tt["head"].unitsPerEm)
    return cache[path]

def words(text, size, weight=400):
    """The outline of a line of text and its width. Kannada letters come from Noto Sans, the rest from Inter Tight."""
    runs = []
    for c in text:
        k = "\u0C80" <= c <= "\u0CFF" or c in "\u200c\u200d"
        if runs and (runs[-1][0] == k or c == " "): runs[-1][1] += c
        else: runs.append([k, c])
    out, x = [], 0.0
    for k, part in runs:
        tt, glyphs, f, em = font(kannada if k else fonts / f"inter_tight_{weight}.ttf")
        s = size / em * (0.94 if k else 1)
        b = hb.Buffer(); b.add_str(part); b.guess_segment_properties(); hb.shape(f, b)
        for g, p in zip(b.glyph_infos, b.glyph_positions):
            pen = SVGPathPen(glyphs, lambda v: f"{v:.1f}".rstrip("0").rstrip("."))
            glyphs[tt.getGlyphName(g.codepoint)].draw(TransformPen(pen, (s, 0, 0, -s, x + p.x_offset * s, -p.y_offset * s)))
            out.append(pen.getCommands()); x += p.x_advance * s
    return "".join(out), x

def text(t, x, y, size, weight=400, fill=PAPER, end=False, extra=""):
    d, w = words(t, size, weight)
    return f'<path {extra} fill="{fill}" transform="translate({x - (w if end else 0):.1f} {y})" d="{d}"/>'

talks = [
    (["ಇದು ಏನು guru?"], ["ಇದು ಬಿಸಿ ಬೇಳೆ ಬಾತ್,", "ಸ್ವಲ್ಪ spicy."]),
    (["Remind me to call", "amma at seven"], ["ಸರಿ, ಏಳು ಗಂಟೆಗೆ", "ನೆನಪಿಸ್ತೀನಿ."]),
    (["Text Ravi, I'm ten", "minutes late"], ["To Ravi: \u201cTen minutes late,", "sorry!\u201d Shall I send it?"]),
]
each = LOOP / len(talks)
LINE, LEFT, RIGHT = 392, 226, 1046

def bump(t, a, b, soft=0.35):
    """1 between a and b seconds, easing in and out."""
    up = min(1, max(0, (t - a) / soft)); down = min(1, max(0, (b - t) / soft))
    v = min(up, down); return v * v * (3 - 2 * v)

def wave(t, shift, k):
    """The app's voice line at time t: loud on the left while you talk, on the right while Kish answers."""
    s = t % each
    you, kish = bump(s, 0.5, 2.3), bump(s, 3.1, 5.2)
    pts = []
    for i in range(61):
        u = i / 60
        ends = math.sin(math.pi * u) ** 0.8
        near = you * math.exp(-((u - 0.27) / 0.2) ** 2) + kish * math.exp(-((u - 0.72) / 0.2) ** 2)
        y = ends * (3 + 46 * near) * math.sin(2 * math.pi * (k * u - t * 4 / 3) + shift) * (0.75 + 0.25 * math.sin(9 * u + 2 * math.pi * t / 3))
        pts.append((LEFT + u * (RIGHT - LEFT), LINE + y))
    return "M" + "L".join(f"{x:.0f} {y:.1f}" for x, y in pts)

STEPS = 108
def line(shift, k, color, width, opacity):
    v = ";".join(wave(LOOP * i / STEPS, shift, k) for i in range(STEPS + 1))
    return (f'<path fill="none" stroke="{color}" stroke-width="{width}" stroke-linecap="round" stroke-linejoin="round" opacity="{opacity}" d="{wave(1.4, shift, k)}">'
            f'<animate attributeName="d" dur="{LOOP}s" repeatCount="indefinite" values="{v}"/></path>')

def pct(s): return f"{100 * s / LOOP:.2f}%"
css, body = [], []
for i, (said, reply) in enumerate(talks):
    a = i * each
    for name, start, stop in (("q", a + 0.3, a + 5.6), ("a", a + 3.0, a + 5.7)):
        css.append(f"@keyframes {name}{i}{{0%,{pct(start)}{{opacity:0}}{pct(start + .4)},{pct(stop - .35)}{{opacity:1}}{pct(stop)},100%{{opacity:0}}}}"
                   f".{name}{i}{{animation:{name}{i} {LOOP}s linear infinite;opacity:0}}")
    body.append(f'<g class="q{i}">' + "".join(text(l, LEFT, LINE - 84 - (len(said) - 1 - n) * 47, 40, 300) for n, l in enumerate(said)) + "</g>")
    body.append(f'<g class="a{i}">' + "".join(text(l, RIGHT, LINE + 112 + n * 47, 40, 300, end=True) for n, l in enumerate(reply)) + "</g>")

def during(a, b, on, off):
    """Key times for something that is [on] from a to b seconds into every exchange."""
    k = []
    for i in range(len(talks)):
        s = i * each
        k += [f"{pct(s + a)}{{{off}}}", f"{pct(s + a + .35)},{pct(s + b)}{{{on}}}", f"{pct(s + b + .4)}{{{off}}}"]
    return f"0%{{{off}}}" + "".join(k) + f"100%{{{off}}}"
css.append("@keyframes you{" + during(0.4, 2.4, "opacity:1", "opacity:0") + "}.you{animation:you %ss linear infinite;opacity:0}" % LOOP)
css.append("@keyframes ring{" + during(3.0, 5.2, "opacity:1;transform:scale(1)", "opacity:0;transform:scale(.86)") + "}.ring{animation:ring %ss ease-out infinite;opacity:0;transform-origin:%dpx %dpx}" % (LOOP, RIGHT + 82, LINE))
css.append("@media (prefers-reduced-motion:reduce){*{animation:none!important}.q1,.a1,.ring{opacity:1}}")

glasses = (f'<g fill="none" stroke="{PAPER}" stroke-width="5" stroke-linejoin="round" stroke-linecap="round" transform="translate(58 {LINE - 34})">'
           '<path d="M6 8q26-9 58-3 5 1 5 8-1 34-10 43-8 8-26 7Q13 62 9 44 5 28 6 8Z"/><path d="M144 8q-26-9-58-3-5 1-5 8 1 34 10 43 8 8 26 7 20-1 24-19 4-16 3-36Z"/><path d="M69 15q6-5 12 0"/></g>'
           f'<circle cx="{58 + 14}" cy="{LINE - 21}" r="3.2" fill="{PAPER}"/><circle class="you" cx="{58 + 136}" cy="{LINE - 21}" r="5" fill="{MAGENTA}"/>')
cx = RIGHT + 82
watch = (f'<g fill="none" stroke="{PAPER}" stroke-width="5" stroke-linejoin="round"><path d="M{cx - 34} {LINE - 58}l7-44h54l7 44M{cx - 34} {LINE + 58}l7 44h54l7-44" stroke="#4A4A50"/>'
         f'<circle cx="{cx}" cy="{LINE}" r="66" fill="#000"/></g><circle class="ring" cx="{cx}" cy="{LINE}" r="66" fill="none" stroke="{MAGENTA}" stroke-width="5"/>'
         f'<circle cx="{cx}" cy="{LINE}" r="30" fill="{PAPER}"/><g transform="translate({cx - 14} {LINE - 14}) scale(1.17)"><path fill="#0A0A0B" d="M12 14c1.66 0 3-1.34 3-3V5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3zm5-3c0 2.76-2.24 5-5 5s-5-2.24-5-5H5c0 3.53 2.61 6.43 6 6.92V21h2v-3.08c3.39-.49 6-3.39 6-6.92h-2z"/></g>')

name, w = words("Kish", 178, 300)
dot, _ = words(".", 178, 300)
svg = f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" role="img" aria-label="Kish. You ask your glasses out loud, in Kannada, English or both, and the answer reaches your ear and your wrist.">
<style>{"".join(css)}</style>
<defs><clipPath id="c"><rect width="{W}" height="{H}" rx="28"/></clipPath>
<radialGradient id="v" cx=".5" cy="1.12" r=".85"><stop offset="0" stop-color="{VIOLET}" stop-opacity=".85"/><stop offset=".42" stop-color="#231C6E" stop-opacity=".8"/><stop offset="1" stop-color="#000" stop-opacity="0"/></radialGradient>
<radialGradient id="m" cx=".18" cy="1.05" r=".8"><stop offset="0" stop-color="{MAGENTA}" stop-opacity=".9"/><stop offset=".4" stop-color="#6E1A5C" stop-opacity=".8"/><stop offset="1" stop-color="#000" stop-opacity="0"/></radialGradient></defs>
<g clip-path="url(#c)"><rect width="{W}" height="{H}"/><rect width="{W}" height="{H}" fill="url(#v)"/><rect class="you" width="{W}" height="{H}" fill="url(#m)"/>
<path fill="{PAPER}" transform="translate(48 186)" d="{name}"/><path fill="{MAGENTA}" transform="translate({48 + w:.1f} 186)" d="{dot}"/>
{text("Ask out loud. Hear it in your glasses,", W - 58, 98, 33, 300, end=True)}{text("see it on your wrist.", W - 58, 140, 33, 300, end=True)}
{"".join(body)}
{line(0, 5, LIME, 2.6, .9)}{line(1.9, 4, PAPER, 3.4, 1)}
{glasses}{watch}</g></svg>'''
(here / "banner.svg").write_text(svg)
print(len(svg) // 1024, "KB")

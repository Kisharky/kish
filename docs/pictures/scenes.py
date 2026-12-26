"""Draws the scene for each thing you can ask (look, maps, text, reminder, hear, find, tv, morning, count, notes, lights, whatsapp, translate, compare, whisper, later, night, wake) and what a wrist can do (wrist).   python docs/pictures/scenes.py
Shares its lettering with banner.py. Everything moves with CSS inside the picture, because GitHub allows no scripts on a README."""
import math, pathlib, random, runpy
c = runpy.run_path(str(pathlib.Path(__file__).parent / "connects.py"))
words, text, mid, page, keys, grad = (c[k] for k in ("words", "text", "mid", "page", "keys", "grad"))
here = pathlib.Path(__file__).parent
MAGENTA, VIOLET, PAPER, SOFT, LIME, MINT, CORAL, ICE = "#F062C8", "#6B6BFF", "#F5F5F7", "#A1A1A8", "#E9F27C", "#8FD8BE", "#FF6A3D", "#9CC9FF"
W, INK = 1280, "#0A0A0B"
MIC = '<path fill="#0A0A0B" d="M12 14c1.66 0 3-1.34 3-3V5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3zm5-3c0 2.76-2.24 5-5 5s-5-2.24-5-5H5c0 3.53 2.61 6.43 6 6.92V21h2v-3.08c3.39-.49 6-3.39 6-6.92h-2z"/>'

def show(name, L, *parts): return keys(name, L, [(a, z, "opacity:1") for a, z in parts], "opacity:0")
def frames(name, L, steps, ease="linear", origin=""):
    """[steps]: (second, style)."""
    return (f"@keyframes {name}{{" + "".join(f"{100 * t / L:.2f}%{{{s}}}" for t, s in steps) + f"}}.{name}{{animation:{name} {L}s {ease} infinite" + (f";transform-origin:{origin}" if origin else "") + "}")
def still(*names): return "@media (prefers-reduced-motion:reduce){*{animation:none!important}" + ",".join("." + n for n in names) + "{opacity:1}}"
def save(name, H, label, css, inside, defs=""):
    svg = page(W, H, label, "".join(css), inside, defs); (here / f"{name}.svg").write_text(svg); print(f"{name}.svg", len(svg) // 1024, "KB")
def glow(cls, x, y, r, g): return f'<circle class="{cls}" cx="{x}" cy="{y}" r="{r}" fill="url(#{g})"/>'
GLOWS = grad("m", MAGENTA) + grad("v", VIOLET) + grad("n", MINT) + grad("l", LIME) + grad("o", CORAL) + grad("i", ICE)

def watch(x, y, r, face, cls=""):
    k = r / 96
    return (f'<g class="{cls}"><path d="M{x - 48 * k:.0f} {y - 84 * k:.0f}l{9 * k:.0f}-{66 * k:.0f}h{78 * k:.0f}l{9 * k:.0f} {66 * k:.0f}M{x - 48 * k:.0f} {y + 84 * k:.0f}l{9 * k:.0f} {66 * k:.0f}h{78 * k:.0f}l{9 * k:.0f}-{66 * k:.0f}" fill="#0C0C0E" stroke="#4A4A50" stroke-width="5" stroke-linejoin="round"/>'
            f'<circle cx="{x}" cy="{y}" r="{r}" fill="#000" stroke="{PAPER}" stroke-width="5"/>{face}</g>')
def arcs(cls, x, y, color, side=1, n=3):
    return f'<g class="{cls}" fill="none" stroke="{color}" stroke-width="6" stroke-linecap="round">' + "".join(f'<path class="arc" style="animation-delay:{i * .18:.2f}s" d="M{x + side * (14 + i * 20)} {y - 16 - i * 13}q{side * (15 + i * 8)} {16 + i * 13} 0 {32 + i * 26}"/>' for i in range(n)) + "</g>"
ARC = "@keyframes arc{0%,100%{opacity:.25}40%{opacity:1}}.arc{animation:arc 1s linear infinite}"

# ---------- look: what the glasses see, through the glasses ----------
H, L, EACH = 708, 20, 5
S, OX, OY = 7.4, 85, 83
LENS = ("M6 8q26-9 58-3 5 1 5 8-1 34-10 43-8 8-26 7Q13 62 9 44 5 28 6 8Z", "M144 8q-26-9-58-3-5 1-5 8 1 34 10 43 8 8 26 7 20-1 24-19 4-16 3-36Z")
LX, RX, CY = 362, 918, 330
random.seed(4)

def around(n, r): return [(r * math.sqrt(random.random()), 2 * math.pi * random.random()) for _ in range(n)]
rice = "".join(f'<ellipse cx="{LX + r * math.cos(a) * 1.05:.0f}" cy="{CY + r * math.sin(a) * .9:.0f}" rx="{w}" ry="{h}" fill="{f}" transform="rotate({random.randint(0, 180)} {LX + r * math.cos(a) * 1.05:.0f} {CY + r * math.sin(a) * .9:.0f})"/>'
               for f, w, h, n in (("#E08A3A", 13, 6, 34), ("#A9521C", 9, 5, 22), ("#7FB254", 9, 9, 13), ("#F4C95D", 7, 7, 20), ("#F3E3C2", 15, 7, 7)) for r, a in around(n, 98))
steam = "".join(f'<path class="steam" style="animation-delay:-{i * .7:.1f}s" d="M{x} {y}q-16-22 0-44t0-44" fill="none" stroke="#fff" stroke-width="6" stroke-linecap="round" opacity="0"/>' for i, (x, y) in enumerate(((LX - 46, 300), (LX + 6, 276), (LX + 58, 300), (RX - 18, 300), (RX + 26, 288))))
food = (f'<rect width="1280" height="690" fill="#3B1D12"/>' + "".join(f'<path d="M0 {y}H1280" stroke="#2A130B" stroke-width="5"/>' for y in range(70, 690, 96)) +
        f'<circle cx="{LX}" cy="{CY + 8}" r="176" fill="#000" opacity=".35"/><circle cx="{LX}" cy="{CY}" r="172" fill="#F2EEE6"/><circle cx="{LX}" cy="{CY}" r="134" fill="#DCD5C8"/><ellipse cx="{LX}" cy="{CY}" rx="116" ry="102" fill="#C76A24"/>{rice}'
        f'<circle cx="{RX}" cy="{CY + 8}" r="150" fill="#000" opacity=".35"/><circle cx="{RX}" cy="{CY}" r="146" fill="#C6CBD3"/><circle cx="{RX}" cy="{CY}" r="126" fill="#8D939D"/><circle cx="{RX}" cy="{CY}" r="92" fill="#E3E6EB"/><circle cx="{RX}" cy="{CY}" r="80" fill="#7B4A28"/>'
        f'<path d="M{RX - 62} {CY + 14}a64 64 0 0 1 100-66" fill="none" stroke="#E9D2B0" stroke-width="15" stroke-linecap="round"/>' + "".join(f'<circle cx="{RX + x}" cy="{CY + y}" r="{r}" fill="#E9D2B0"/>' for x, y, r in ((40, 28, 9), (22, 46, 6), (-30, 34, 7), (52, 4, 5))) + steam)

SQ, ROW, X0, Y0 = 104, 100, 690 - 4 * 104, 118
def cell(f, r): return X0 + "abcdefgh".index(f) * SQ + SQ / 2, Y0 + (8 - r) * ROW + ROW / 2
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
chess = TTFont("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"); shapes, names = chess.getGlyphSet(), chess.getBestCmap()
def piece(ch, sq, fill, line, cls=""):
    x, y = cell(sq[0], int(sq[1])); g = shapes[names[ord(ch)]]; pen = SVGPathPen(g and shapes, lambda v: str(round(v))); g.draw(pen); k = 84 / 2048
    return f'<g class="{cls}"><path fill="{fill}" stroke="{line}" stroke-width="42" paint-order="stroke" transform="translate({x - g.width * k / 2:.1f} {y + 30:.1f}) scale({k:.4f} -{k:.4f})" d="{pen.getCommands()}"/></g>'
board = "".join(f'<rect x="{X0 + f * SQ}" y="{Y0 + r * ROW - (30 if r == 0 else 0)}" width="{SQ}" height="{ROW + (30 if r == 0 else 0)}" fill="{"#C9C8FA" if (f + r) % 2 == 0 else "#5A55C8"}"/>' for f in range(8) for r in range(5))
army = "".join(piece(p, s, "#17171F", "#8E8CC9", "pawn" if s == "f7" else "") for p, s in (("♜", "a8"), ("♝", "c8"), ("♛", "d8"), ("♚", "e8"), ("♝", "f8"), ("♜", "h8"), ("♞", "c6"), ("♞", "f6"), ("♟", "a7"), ("♟", "b7"), ("♟", "c7"), ("♟", "d7"), ("♟", "f7"), ("♟", "g7"), ("♟", "h7"), ("♟", "e5")))
game = f'<rect width="1280" height="690" fill="#1B1945"/>{board}{army}' + piece("♛", "h5", "#FFFFFF", "#2A285F", "queen")

bricks = "".join(f'<rect x="{x - (y // 46 % 2) * 62}" y="{y}" width="118" height="40" rx="3" fill="{random.choice(("#22303F", "#263647", "#1F2C3A"))}"/>' for y in range(0, 506, 46) for x in range(0, 1400, 124))
car = (f'<g class="car"><path d="M700 470q-6-66 48-76l54-8q44-74 116-76h48q66 4 104 78l42 10q34 10 32 72Z" fill="{CORAL}"/><path d="M826 384q34-50 88-50h12v50ZM946 334h18q44 2 74 50h-92Z" fill="#BFE0FF"/>'
       + "".join(f'<circle cx="{x}" cy="470" r="46" fill="#111"/><circle cx="{x}" cy="470" r="22" fill="#C6CBD3"/>' for x in (800, 1050)) + '<rect x="708" y="420" width="26" height="16" rx="8" fill="#FFF3B0"/><path d="M936 392v66" stroke="#B8431F" stroke-width="5"/></g>')
street = (f'<rect width="1280" height="690" fill="#16202B"/>{bricks}<rect y="506" width="1280" height="190" fill="#3A3F47"/><path d="M0 508H1280" stroke="#737A85" stroke-width="10"/>'
          f'<rect x="{LX - 8}" y="380" width="16" height="140" fill="#8D939D"/><rect x="{LX - 150}" y="160" width="300" height="240" rx="18" fill="#F5F5F7"/><circle cx="{LX}" cy="244" r="58" fill="#D92B2B"/><circle cx="{LX}" cy="244" r="43" fill="#2458C5"/><path d="M{LX - 31} 213l62 62" stroke="#D92B2B" stroke-width="15"/>'
          + mid("Stationnement", LX, 342, 33, 600, "#16202B") + mid("interdit", LX, 378, 33, 600, "#16202B") + car)

leaf = lambda a, l, f: f'<path transform="rotate({a} {LX} 350)" d="M{LX} 350q-44-{l * .5:.0f} 0-{l}q44 {l * .5:.0f} 0 {l}Z" fill="{f}"/>'
key = lambda a, f: f'<g transform="rotate({a} {RX} 262)"><circle cx="{RX}" cy="318" r="34" fill="none" stroke="{f}" stroke-width="17"/><path d="M{RX} 352v118M{RX} 424h30M{RX} 458h38" stroke="{f}" stroke-width="17" stroke-linecap="round" fill="none"/></g>'
hall = (f'<rect width="1280" height="690" fill="#143A33"/><path d="M0 470H610" stroke="#C98B52" stroke-width="26"/><path d="M0 487H610" stroke="#8F5C31" stroke-width="8"/>'
        + "".join(leaf(a, l, f) for a, l, f in ((-62, 150, "#3F9C6B"), (60, 156, "#3F9C6B"), (-34, 190, "#58BC85"), (34, 186, "#58BC85"), (0, 212, "#7AD8A2")))
        + f'<path d="M{LX - 74} 350h148l-18 108h-112Z" fill="{CORAL}"/><rect x="{LX - 84}" y="338" width="168" height="30" rx="8" fill="#FF8A66"/>'
        f'<rect x="{RX - 70}" y="180" width="140" height="42" rx="21" fill="#C98B52"/><path d="M{RX} 214v34q0 14 14 14" fill="none" stroke="#E3E6EB" stroke-width="9" stroke-linecap="round"/><g class="swing"><circle cx="{RX}" cy="270" r="26" fill="none" stroke="#E3E6EB" stroke-width="7"/>{key(15, "#F4C95D")}{key(-17, "#C6CBD3")}</g>')

asks = [("\u201cWhat am I eating?\u201d", "Bisi bele bath, a bit spicy. With filter coffee."), ("\u201cWhat\u2019s my best move?\u201d", "Queen takes f7. That\u2019s checkmate."),
        ("\u201cWhat does the sign say?\u201d", "No parking. Is that your car?"), ("\u201cRemember where my keys are\u201d", "Got it. On the hook, next to the plant.")]
targets = [(LX, CY, 140, 128), (cell("f", 7)[0], cell("f", 7)[1], 64, 62), (LX, 282, 178, 146), (RX, 340, 120, 160)]
css = [ARC, "@keyframes steam{0%{opacity:0;transform:translateY(26px)}40%{opacity:.5}100%{opacity:0;transform:translateY(-34px)}}.steam{animation:steam 2.8s ease-out infinite}",
       f"@keyframes swing{{0%,100%{{transform:rotate(5deg)}}50%{{transform:rotate(-5deg)}}}}.swing{{animation:swing 1.8s ease-in-out infinite;transform-origin:{RX}px 246px}}"]
turn = "animation-timing-function:cubic-bezier(.75,0,.2,1)"
pan = [(0, f"transform:none")]
for k in range(4): pan += [(k * EACH + 4.55, f"transform:translateX({-k * W}px);{turn}"), (min((k + 1) * EACH + (.15 if k < 3 else 0), L), f"transform:translateX({-(k + 1) * W}px)")]
css.append(frames("pan", L, pan))
css.append(frames("glare", L, [(0, "transform:translateX(-900px)")] + [s for k in range(4) for s in ((k * EACH + 4.5, "transform:translateX(-900px)"), (min(k * EACH + 5.3, L - .02), "transform:translateX(1500px)"), (min(k * EACH + 5.32, L - .01), "transform:translateX(-900px)"))] + [(L, "transform:translateX(-900px)")]))
css.append(show("led", L, *((k * EACH + 1.2, k * EACH + 2.2) for k in range(4)))); css.append(show("ear", L, *((k * EACH + 2.2, k * EACH + 4.6) for k in range(4))))
css.append(frames("flash", L, [(0, "opacity:0")] + [s for k in range(4) for s in ((k * EACH + 1.65, "opacity:0"), (k * EACH + 1.72, "opacity:.35"), (k * EACH + 2.1, "opacity:0"))] + [(L, "opacity:0")]))
css.append(frames("queen", L, [(0, "transform:none"), (EACH + 2.7, "transform:none;animation-timing-function:cubic-bezier(.6,0,.2,1)"), (EACH + 3.5, f"transform:translate({-2 * SQ}px,{-2 * ROW}px)"), (2 * EACH + 1, f"transform:translate({-2 * SQ}px,{-2 * ROW}px)"), (2 * EACH + 1.1, "transform:none"), (L, "transform:none")]))
css.append(frames("pawn", L, [(0, "opacity:1"), (EACH + 3.2, "opacity:1"), (EACH + 3.45, "opacity:0"), (2 * EACH + 1, "opacity:0"), (2 * EACH + 1.1, "opacity:1"), (L, "opacity:1")]))
says, boxes = "", ""
for k, ((q, a), (x, y, w, h)) in enumerate(zip(asks, targets)):
    css += [show(f"q{k}", L, (k * EACH + .25, k * EACH + 4.7)), show(f"a{k}", L, (k * EACH + 2.2, k * EACH + 4.75))]
    css.append(frames(f"b{k}", L, [(0, "opacity:0;transform:scale(1.35)"), (k * EACH + .8, "opacity:0;transform:scale(1.35)"), (k * EACH + 1.35, "opacity:1;transform:scale(1)"), (k * EACH + 3.6 if k != 1 else k * EACH + 2.7, "opacity:1;transform:scale(1)"), (k * EACH + 3.9 if k != 1 else k * EACH + 2.9, "opacity:0;transform:scale(1)"), (L, "opacity:0;transform:scale(1.35)")], origin=f"{x + k * W:.0f}px {y:.0f}px"))
    css.append(f".b{k}{{opacity:0}}")
    X = x + k * W; e = min(46, w * .5)
    boxes += f'<path class="b{k}" fill="none" stroke="{LIME}" stroke-width="8" stroke-linecap="round" stroke-linejoin="round" d="' + "".join(f"M{X + sx * w:.0f} {y + sy * (h - e):.0f}V{y + sy * h:.0f}H{X + sx * (w - e):.0f}" for sx in (-1, 1) for sy in (-1, 1)) + '"/>'
    says += f'<g class="q{k}">{text(q, 129, 82, 46, 300)}</g><g class="a{k}">{text(a, 1151, 660, 42, 300, end=True)}</g>'
css.append(still("q0", "a0", "led"))
lens = f'transform="translate({OX} {OY}) scale({S})"'
defs = (GLOWS + f'<clipPath id="g"><path {lens} d="{LENS[0]}"/><path {lens} d="{LENS[1]}"/></clipPath><linearGradient id="s" x1="0" x2="1" y1="0" y2=".25"><stop offset="0" stop-color="#fff" stop-opacity="0"/><stop offset=".5" stop-color="#fff" stop-opacity=".38"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></linearGradient>'
        '<radialGradient id="edge" cx=".5" cy=".45" r=".62"><stop offset=".62" stop-color="#000" stop-opacity="0"/><stop offset="1" stop-color="#000" stop-opacity=".5"/></radialGradient>')
world = f'<g class="pan"><g id="w0">{food}</g><g transform="translate({W})">{game}</g><g transform="translate({2 * W})">{street}</g><g transform="translate({3 * W})">{hall}</g><use href="#w0" x="{4 * W}"/>{boxes}</g>'
inside = (f'<ellipse cx="640" cy="738" rx="760" ry="300" fill="url(#v)"/><g transform="translate(0 20)"><g clip-path="url(#g)">{world}<rect class="flash" width="1280" height="690" fill="#fff" opacity="0"/><path class="glare" d="M0 0h340L160 690H-180Z" fill="url(#s)"/></g>'
          f'<g fill="none" stroke="{PAPER}" stroke-width="2.1" stroke-linejoin="round" stroke-linecap="round" {lens}><path d="{LENS[0]}"/><path d="{LENS[1]}"/><path d="M69 15q6-5 12 0"/><path d="M5.6 10 1.5 11.5v6M144.4 10l4.1 1.5v6"/></g>'
          f'<circle cx="{OX + 9.6 * S:.0f}" cy="{OY + 10.4 * S:.0f}" r="13" fill="#000" stroke="{PAPER}" stroke-width="4"/><circle class="led" cx="{OX + 9.6 * S:.0f}" cy="{OY + 10.4 * S:.0f}" r="8" fill="{LIME}"/>{arcs("ear", 1190, 196, MAGENTA)}</g>{says}')
save("look", H, "The view through the glasses. Kish names a plate of bisi bele bath, finds a checkmate, reads a French no-parking sign and remembers where the keys hang.", css, inside, defs)

# ---------- maps: the map turns with you ----------
H, L, B, ST = 540, 16, 200, 46
PX, PY, PW, PH = 640, 36, 604, 468
AX, AY = PX + PW // 2, PY + 318
corner, legs = 46, [((0, 0), (0, -600)), ((0, -600), (-400, -600)), ((-400, -600), (-400, -1200))]
path = f"M0 0V{-600 + corner}Q0 -600 {-corner} -600H{-400 + corner}Q-400 -600 -400 {-600 - corner}V-1150"
def pos(s):
    """Where you are and which way you face, s pixels along the route."""
    q = math.pi / 2 * corner * .92
    parts = [("line", (0, 0), (0, -1), 600 - corner), ("turn", (-corner, -600 + corner), 0, -90, q), ("line", (-corner, -600), (-1, 0), 400 - 2 * corner), ("turn", (-400 + corner, -600 - corner), -90, 0, q), ("line", (-400, -600 - corner), (0, -1), 550 - corner)]
    face = 0
    for p in parts:
        n = p[-1]
        if s <= n or p is parts[-1]:
            if p[0] == "line": return p[1][0] + p[2][0] * min(s, n), p[1][1] + p[2][1] * min(s, n), face
            u = s / n; a0, a1 = p[2], p[3]
            if a0 == 0: th = u * math.pi / 2; return p[1][0] + corner * math.cos(th), p[1][1] - corner * math.sin(th), -90 * u
            th = u * math.pi / 2; return p[1][0] - corner * math.sin(th), p[1][1] + corner * math.cos(th), -90 + 90 * u
        s -= n
        if p[0] == "turn": face = p[3]
LEN = 600 - corner + 400 - 2 * corner + 550 - corner + 2 * math.pi / 2 * corner * .92
T0, T1 = 1.8, 12.6
def along(t):
    u = min(1, max(0, (t - T0) / (T1 - T0))); return LEN * (u + .02 * math.sin(2 * math.pi * u) * 0)
move, eat = [], []
for i in range(0, 161):
    t = i / 10; x, y, h = pos(along(t))
    if i in (0, 160) or T0 - .1 <= t <= T1 + .1: move.append((t, f"transform:translate({AX}px,{AY}px) rotate({-h:.1f}deg) translate({-x:.1f}px,{-y:.1f}px)"))
move[-1] = (15.6, move[-2][1]); move.append((16, move[0][1]))
css = [ARC, frames("map", L, move), frames("eat", L, [(0, "stroke-dashoffset:0"), (T0, "stroke-dashoffset:0"), (T1, f"stroke-dashoffset:-{LEN:.0f}"), (15.6, f"stroke-dashoffset:-{LEN:.0f}"), (16, "stroke-dashoffset:0")]),
       "@keyframes wheel{to{transform:rotate(360deg)}}.wheel{animation:wheel 9s linear infinite;transform-origin:-400px -1262px}@keyframes me{0%{r:26px;opacity:.6}100%{r:62px;opacity:0}}.me{animation:me 1.6s ease-out infinite}"]
random.seed(11); blocks = ""
for i in range(-6, 4):
    for j in range(-10, 4):
        x, y, s = i * B + ST / 2, j * B + ST / 2, B - ST
        if i <= -6: continue
        if (i, j) in ((-3, -7), (-2, -5), (1, -3), (-4, -4), (0, -7)): blocks += f'<rect x="{x}" y="{y}" width="{s}" height="{s}" rx="16" fill="#1D4A3B"/>' + "".join(f'<circle cx="{x + random.randint(24, 130)}" cy="{y + random.randint(24, 130)}" r="{random.randint(9, 16)}" fill="#2F7A5F"/>' for _ in range(6)); continue
        k = random.choice((0, 0, 1, 2)); f = random.choice(("#23232B", "#28282F", "#2C2C35"))
        blocks += {0: f'<rect x="{x}" y="{y}" width="{s}" height="{s}" rx="10" fill="{f}"/>', 1: f'<rect x="{x}" y="{y}" width="{s}" height="70" rx="8" fill="{f}"/><rect x="{x}" y="{y + 82}" width="{s}" height="{s - 82}" rx="8" fill="{f}"/>',
                   2: f'<rect x="{x}" y="{y}" width="70" height="{s}" rx="8" fill="{f}"/><rect x="{x + 82}" y="{y}" width="{s - 82}" height="{s}" rx="8" fill="{f}"/>'}[k]
sea = '<path d="M-1000 -2200H-1300V900H-980q60-420-10-800t30-900 -40-1400Z" fill="#17386B"/>'
wheel = (f'<circle cx="-400" cy="-1262" r="112" fill="#000" opacity=".45"/><g class="wheel" fill="none" stroke="{PAPER}" stroke-width="5"><circle cx="-400" cy="-1262" r="72"/>' + "".join(f'<path d="M-400 -1262L{-400 + 72 * math.cos(a):.0f} {-1262 + 72 * math.sin(a):.0f}"/>' for a in (i * math.pi / 4 for i in range(8))) +
         "".join(f'<circle cx="{-400 + 72 * math.cos(a):.0f}" cy="{-1262 + 72 * math.sin(a):.0f}" r="14" stroke="none" fill="{(MAGENTA, LIME, ICE, CORAL)[i % 4]}"/>' for i, a in enumerate(i * math.pi / 4 for i in range(8))) + f'</g><path d="M-400 -1262l-44 100M-400 -1262l44 100" stroke="{PAPER}" stroke-width="7" stroke-linecap="round"/>')
ground = (f'<g class="map"><rect x="-1300" y="-2200" width="2300" height="3100" fill="#3D3D47"/>{sea}{blocks}{wheel}<path d="{path}" fill="none" stroke="#5B5B66" stroke-width="20" stroke-linecap="round" stroke-linejoin="round"/>'
          f'<path class="eat" d="{path}" fill="none" stroke="{LIME}" stroke-width="20" stroke-linejoin="round" stroke-dasharray="{LEN:.0f} 3000"/></g>')
me = f'<circle class="me" cx="{AX}" cy="{AY}" r="30" fill="{VIOLET}"/><circle cx="{AX}" cy="{AY}" r="30" fill="{VIOLET}" stroke="{PAPER}" stroke-width="5"/><path d="M{AX} {AY - 17}l13 30-13-8-13 8Z" fill="{PAPER}"/>'
t_left, t_right = T0 + (600 - corner) / LEN * (T1 - T0), T0 + (600 - corner + 66 + 400 - 2 * corner) / LEN * (T1 - T0)
def sign(cls, d, label): return f'<g class="{cls}"><rect x="{PX + 24}" y="{PY + 24}" width="{PW - 48}" height="92" rx="26" fill="{INK}" opacity=".92"/><path d="{d}" transform="translate({PX + 72} {PY + 70})" fill="none" stroke="{LIME}" stroke-width="8" stroke-linecap="round" stroke-linejoin="round"/>{text(label, PX + 126, PY + 84, 40, 400)}</g>'
css += [show("s0", L, (2.0, t_left + .5)), show("s1", L, (t_left + .7, t_right + .5)), show("s2", L, (t_right + .7, T1)), show("s3", L, (T1 + .1, 15.8)), show("q0", L, (.2, 4.4)), show("a0", L, (1.5, 4.4)), show("q1", L, (4.8, 8.4)), show("a1", L, (6.1, 8.4)), show("q2", L, (8.8, 12.4)), show("a2", L, (10.0, 12.4)), show("a3", L, (T1 + .2, 15.8)),
        show("ear", L, (1.5, 4.4), (6.1, 8.4), (10, 12.4), (T1 + .2, 15.8)), still("q0", "a0", "s0")]
signs = sign("s0", "M20 22V2q0-16-16-16H-20M-6-28l-14 14 14 14", "Turn left") + sign("s1", "M-20 22V2q0-16 16-16H20M6-28l14 14L6 0", "Turn right") + sign("s2", "M0 24v-48M-14-10L0-24l14 14", "Straight on") + sign("s3", "M-20 0l14 14 26-28", "You\u2019re there")
def lines(cls, ls, y, size, fill=PAPER): return f'<g class="{cls}">' + "".join(text(l, 64, y + i * size * 1.2, size, 300, fill) for i, l in enumerate(ls)) + "</g>"
talk = (lines("q0", ["\u201cTake me to", "Luna Park\u201d"], 132, 60) + lines("a0", ["Google Maps is on.", "Off you go."], 382, 44, LIME) + lines("q1", ["\u201cWhat\u2019s the", "next turn?\u201d"], 132, 60) + lines("a1", ["Right, in 90 metres."], 408, 44, LIME) +
        lines("q2", ["\u201cHow long left?\u201d"], 132, 60) + lines("a2", ["Two minutes."], 408, 44, LIME) + lines("a3", ["Here we are.", "Have fun."], 132, 60, LIME))
wave = f'<g class="ear" stroke="{LIME}" stroke-width="7" stroke-linecap="round">' + "".join(f'<path class="arc" style="animation-delay:{(i * 37 % 10) / 10:.1f}s" d="M{68 + i * 17} {290 - h}v{2 * h}"/>' for i, h in enumerate((6, 13, 22, 10, 26, 15, 8, 20, 28, 12, 7, 18, 10, 5))) + "</g>"
defs = GLOWS + f'<clipPath id="p"><rect x="{PX}" y="{PY}" width="{PW}" height="{PH}" rx="30"/></clipPath>'
save("maps", H, "You ask for Luna Park. The map turns with you while Google Maps gives the turns, and Kish answers what\u2019s next and how long is left.", css, f'<ellipse cx="200" cy="560" rx="620" ry="380" fill="url(#v)"/><g clip-path="url(#p)">{ground}{me}{signs}</g>{talk}{wave}', defs)

# ---------- text: nothing leaves without your yes ----------
H, L = 500, 16
WX, WY = 1070, 236
def bubble(cls, t, y, w): return f'<g class="{cls}"><rect x="64" y="{y - 56}" width="{w}" height="86" rx="43" fill="#26262E"/>{text(t, 98, y, 38, 400)}</g>'
first, second = "I\u2019m running about ten minutes late, sorry!", "Ten minutes late, sorry!"
w1, w2 = words(first, 38)[1] + 68, words(second, 38)[1] + 68
css = [ARC, show("q0", L, (.2, 5.6)), show("q1", L, (5.8, 9.2)), show("q2", L, (9.4, 13)), show("m0", L, (1.5, 7.2)), show("k0", L, (3.8, 5.9)), show("ask", L, (9.0, 11.9)), show("idle", L, (.05, 8.9)), show("done", L, (12.0, 15.8)),
       frames("m1", L, [(0, "opacity:0;transform:none"), (7.2, "opacity:0;transform:none"), (7.6, "opacity:1;transform:none"), (12.0, "opacity:1;transform:none;animation-timing-function:cubic-bezier(.7,0,.8,.4)"), (12.9, "opacity:0;transform:translate(260px,-420px) scale(.5)"), (16, "opacity:0;transform:none")], origin="300px 300px"),
       frames("type", L, [(0, "transform:none"), (1.8, "transform:none;animation-timing-function:steps(41,end)"), (4.2, f"transform:translateX({w1 - 60:.0f}px)"), (16, f"transform:translateX({w1 - 60:.0f}px)")]),
       frames("tap", L, [(0, "opacity:0;transform:translate(60px,90px)"), (10.6, "opacity:0;transform:translate(60px,90px)"), (11.2, "opacity:1;transform:none"), (11.45, "opacity:1;transform:scale(.82)"), (11.7, "opacity:1;transform:none"), (12.1, "opacity:0;transform:translate(30px,50px)"), (16, "opacity:0;transform:translate(60px,90px)")], origin=f"{WX}px {WY + 48}px"),
       frames("ring", L, [(0, "opacity:0;transform:scale(.3)"), (11.42, "opacity:0;transform:scale(.3)"), (11.5, "opacity:.9;transform:scale(.4)"), (12.3, "opacity:0;transform:scale(1.7)"), (16, "opacity:0;transform:scale(.3)")], origin=f"{WX}px {WY + 48}px"), show("lit", L, (12, 15.8)), still("q0", "m1", "ask")]
face = (f'<g class="idle"><circle cx="{WX}" cy="{WY}" r="56" fill="{PAPER}"/><g transform="translate({WX - 26} {WY - 26}) scale(2.17)">{MIC}</g></g>'
        f'<g class="ask">{mid("Text Ravi?", WX, WY - 44, 36, 300)}{mid("Ten minutes late, sorry!", WX, WY - 8, 21, 400, SOFT)}<rect x="{WX - 80}" y="{WY + 20}" width="160" height="56" rx="28" fill="{PAPER}"/>{mid("Send", WX, WY + 58, 28, 500, INK)}</g>'
        f'<g class="done"><path d="M{WX - 42} {WY + 2}l28 30 56-62" fill="none" stroke="{MINT}" stroke-width="13" stroke-linecap="round" stroke-linejoin="round"/>{mid("Sent", WX, WY + 88, 30, 400)}</g>')
cover = f'<g clip-path="url(#line)"><g class="type"><rect x="94" y="222" width="900" height="80" fill="#26262E"/><rect x="94" y="234" width="4" height="48" fill="{MAGENTA}"/></g></g>'
inside = (f'<ellipse cx="180" cy="520" rx="640" ry="360" fill="url(#m)"/>{glow("lit", WX, WY, 260, "n")}'
          f'<g class="q0">{text("\u201cTell Ravi I\u2019m running late\u201d", 64, 118, 50, 300)}</g><g class="q1">{text("\u201cMake it shorter\u201d", 64, 118, 50, 300)}</g><g class="q2">{text("Shall I send it?", 64, 118, 50, 300, LIME)}</g>'
          f'<g class="m0"><rect x="64" y="216" width="{w1:.0f}" height="92" rx="46" fill="#26262E"/>{text(first, 98, 275, 38)}{cover}</g><g class="m1"><rect x="64" y="216" width="{w2:.0f}" height="92" rx="46" fill="{VIOLET}"/>{text(second, 98, 275, 38)}</g>'
          + watch(WX, WY, 142, face) + f'<circle class="ring" cx="{WX}" cy="{WY + 48}" r="80" fill="none" stroke="{MINT}" stroke-width="8"/><circle class="tap" cx="{WX}" cy="{WY + 48}" r="26" fill="#fff" fill-opacity=".45" stroke="#fff" stroke-width="4"/>' + text("Nothing goes out without your yes.", 64, 430, 34, 400, PAPER))
save("text", H, "Kish writes a text to Ravi, makes it shorter when asked, and sends it only after a tap on Send on the watch.", css, inside, GLOWS + f'<clipPath id="line"><rect x="64" y="216" width="{w1 - 30:.0f}" height="92" rx="46"/></clipPath>')

# ---------- reminder: the day goes by, the watch remembers ----------
H, L = 500, 14
WX, WY = 1060, 250
T_A, T_B = 3.0, 8.0
hand = lambda cls, l, w, col: f'<path class="{cls}" d="M{WX} {WY + 12}V{WY - l}" stroke="{col}" stroke-width="{w}" stroke-linecap="round"/>'
css = [frames("day", L, [(0, "opacity:1"), (T_A, "opacity:1"), (T_B, "opacity:0"), (13.6, "opacity:0"), (14, "opacity:1")]), frames("night", L, [(0, "opacity:0"), (T_A + 1.6, "opacity:0"), (T_B, "opacity:1"), (13.6, "opacity:1"), (14, "opacity:0")]),
       frames("sun", L, [(0, "transform:rotate(0deg)"), (T_A, "transform:rotate(0deg);animation-timing-function:ease-in-out"), (T_B, "transform:rotate(82deg)"), (13.7, "transform:rotate(82deg)"), (14, "transform:rotate(0deg)")], origin="520px 640px"),
       frames("moon", L, [(0, "transform:rotate(-80deg)"), (T_A + 1, "transform:rotate(-80deg);animation-timing-function:ease-in-out"), (T_B, "transform:rotate(0deg)"), (13.6, "transform:rotate(0deg)"), (14, "transform:rotate(-80deg)")], origin="520px 640px"),
       frames("hr", L, [(0, "transform:rotate(90deg)"), (T_A, "transform:rotate(90deg);animation-timing-function:ease-in-out"), (T_B, "transform:rotate(210deg)"), (13.7, "transform:rotate(210deg)"), (14, "transform:rotate(90deg)")], origin=f"{WX}px {WY}px"),
       frames("mn", L, [(0, "transform:rotate(0deg)"), (T_A, "transform:rotate(0deg);animation-timing-function:ease-in-out"), (T_B, "transform:rotate(1440deg)"), (14, "transform:rotate(1440deg)")], origin=f"{WX}px {WY}px"),
       frames("buzz", L, [(0, "transform:none")] + [(T_B + .1 + i * .07 + (1.1 if i > 9 else 0), f"transform:rotate({(4, -4)[i % 2] if i not in (0, 9, 10, 19) else 0}deg)") for i in range(20)] + [(L, "transform:none")], origin=f"{WX}px {WY}px"),
       frames("r1", L, [(0, "opacity:0;transform:scale(1)"), (T_B + .1, "opacity:0;transform:scale(1)"), (T_B + .2, "opacity:.9;transform:scale(1)"), (T_B + 1.3, "opacity:0;transform:scale(1.6)"), (T_B + 1.32, "opacity:.9;transform:scale(1)"), (T_B + 2.6, "opacity:0;transform:scale(1.6)"), (L, "opacity:0;transform:scale(1)")], origin=f"{WX}px {WY}px"),
       show("q0", L, (.2, 3.6)), show("a0", L, (1.4, 5.4)), show("face", L, (0, T_B + .1)), show("call", L, (T_B, 13.8)), show("a1", L, (T_B + .4, 13.8)), ".face{opacity:1}", still("q0", "a0", "day", "face")]
css = [x.replace("@keyframes face{0%{opacity:0}0.00%{opacity:0}2.14%", "@keyframes face{0%") if x.startswith("@keyframes face") else x for x in css]
stars = "".join(f'<circle cx="{random.randint(40, 900)}" cy="{random.randint(140, 330)}" r="{random.choice((2, 3, 4))}" fill="#fff" opacity="{random.choice((.5, .8, 1))}"/>' for _ in range(34))
ticks = "".join(f'<path d="M{WX} {WY - 128}v14" transform="rotate({i * 30} {WX} {WY})" stroke="{PAPER if i % 3 == 0 else "#55555E"}" stroke-width="6" stroke-linecap="round"/>' for i in range(12))
hills = '<path d="M0 420q180-90 360-30t340-20 300 10 280-30V500H0Z" fill="#0A1B33"/><path d="M0 460q220-60 460-20t420-20 400 10V500H0Z" fill="#050D1A"/>'
face = f'<g class="face">{ticks}{hand("hr", 66, 11, PAPER)}{hand("mn", 104, 7, MAGENTA)}<circle cx="{WX}" cy="{WY}" r="10" fill="{PAPER}"/></g><g class="call">{mid("7:00", WX, WY - 62, 32, 400, SOFT)}{mid("Call amma", WX, WY + 2, 47, 300)}<rect x="{WX - 62}" y="{WY + 34}" width="124" height="52" rx="26" fill="{PAPER}"/>{mid("Done", WX, WY + 69, 26, 500, INK)}</g>'
inside = (f'<rect width="{W}" height="{H}" fill="#0B1230"/><rect class="night" width="{W}" height="{H}" fill="url(#dusk)"/><g class="night">{stars}</g><rect class="day" width="{W}" height="{H}" fill="url(#noon)"/><g class="sun"><circle cx="520" cy="250" r="120" fill="#FFE08A" opacity=".3"/><circle cx="520" cy="250" r="60" fill="#FFD45C"/></g>'
          f'<g class="moon"><circle cx="560" cy="222" r="50" fill="#F5F0DC"/><circle cx="544" cy="210" r="9" fill="#D8D1B4"/><circle cx="576" cy="238" r="12" fill="#D8D1B4"/></g>{hills}<rect width="{W}" height="{H}" fill="url(#shade)"/>'
          f'<g class="q0">{text("\u201cRemind me to call amma at seven\u201d", 64, 104, 50, 300)}</g><g class="a0">{text("Okay, at seven.", 64, 170, 42, 300, LIME)}</g><g class="a1">{text("It\u2019s seven. Time to call amma.", 64, 104, 50, 300, LIME)}</g>'
          f'<circle class="r1" cx="{WX}" cy="{WY}" r="150" fill="none" stroke="{MAGENTA}" stroke-width="8"/>' + watch(WX, WY, 146, face, "buzz"))
defs = (GLOWS + '<linearGradient id="noon" x1="0" x2="0" y1="0" y2="1"><stop offset="0" stop-color="#1F5FB8"/><stop offset="1" stop-color="#7DB6EA"/></linearGradient><linearGradient id="dusk" x1="0" x2="0" y1="0" y2="1"><stop offset="0" stop-color="#090B26"/><stop offset=".7" stop-color="#4A2368"/><stop offset="1" stop-color="#C5517A"/></linearGradient>'
        '<linearGradient id="shade" x1="0" x2="0" y1="0" y2="1"><stop offset="0" stop-color="#000" stop-opacity=".45"/><stop offset=".45" stop-color="#000" stop-opacity="0"/></linearGradient>')
save("reminder", H, "You ask to be reminded at seven. The sun goes down, and at seven the watch buzzes: call amma.", css, inside, defs)

# ---------- hear: hold while they talk, let go for the meaning ----------
H, L = 500, 15
WX, WY, R = 1060, 236, 142
round_ = 2 * math.pi * 124
css = [ARC, show("q0", L, (.4, 5.4)), show("a0", L, (6.0, 14.6)), show("a1", L, (8.6, 14.6)), show("ear", L, (6.0, 8.2), (8.6, 11.2)), show("them", L, (.6, 5.2)), show("lab", L, (.3, 5.4)), show("lab2", L, (5.9, 14.6)),
       frames("fill", L, [(0, f"stroke-dashoffset:{round_:.0f};opacity:1"), (.5, f"stroke-dashoffset:{round_:.0f};opacity:1"), (5.2, "stroke-dashoffset:0;opacity:1"), (5.7, "stroke-dashoffset:0;opacity:0"), (15, f"stroke-dashoffset:{round_:.0f};opacity:0")]),
       frames("press", L, [(0, "transform:none"), (.35, "transform:none"), (.55, "transform:scale(.86)"), (5.2, "transform:scale(.86)"), (5.5, "transform:scale(1.06)"), (5.8, "transform:none"), (15, "transform:none")], origin=f"{WX}px {WY}px"),
       frames("hot", L, [(0, "opacity:0"), (.35, "opacity:0"), (.55, "opacity:1"), (5.2, "opacity:1"), (5.6, "opacity:0"), (15, "opacity:0")]), still("q0", "a0", "them")]
face = (f'<circle class="fill" cx="{WX}" cy="{WY}" r="124" fill="none" stroke="{MAGENTA}" stroke-width="13" stroke-linecap="round" stroke-dasharray="{round_:.0f}" transform="rotate(-90 {WX} {WY})"/>'
        f'<g class="press"><circle cx="{WX}" cy="{WY}" r="66" fill="{PAPER}"/><circle class="hot" cx="{WX}" cy="{WY}" r="66" fill="{MAGENTA}"/><g transform="translate({WX - 31} {WY - 31}) scale(2.6)">{MIC}</g></g>')
talkbars = "".join(f'<path class="arc" style="animation-delay:{(i * 7 % 11) / 11:.2f}s;animation-duration:{.6 + i % 4 * .13:.2f}s" d="M{70 + i * 21} {262 - h}v{2 * h}"/>' for i, h in enumerate(int(8 + 38 * abs(math.sin(i * .9) * math.cos(i * .37))) for i in range(36)))
inside = (f'<ellipse cx="200" cy="540" rx="680" ry="360" fill="url(#o)"/>{glow("hot", WX, WY, 270, "m")}'
          f'<g class="q0">{text("\u201c¿Me ayudas con la maleta,", 64, 112, 50, 300)}{text("por favor?\u201d", 64, 172, 50, 300)}</g><g class="them" stroke="{PAPER}" stroke-width="9" stroke-linecap="round">{talkbars}</g>'
          f'<g class="a0">{text("They\u2019d like a hand", 64, 112, 50, 300, LIME)}{text("with their suitcase.", 64, 172, 50, 300, LIME)}</g><g class="a1">{text("You could say:", 64, 284, 36, 300)}{text("\u201cClaro, sin problema.\u201d", 64, 338, 50, 300)}</g>'
          f'<g class="lab">{text("Hold the button while they talk", 64, 430, 34, 400)}</g><g class="lab2">{text("Let go, and hear what they meant", 64, 430, 34, 400)}</g>' + watch(WX, WY, R, face))
save("hear", H, "Someone asks for something in Spanish while you hold the button on the watch. When you let go, Kish tells you what they meant and suggests a reply.", css, inside, GLOWS)

# ---------- find: it looks, you finish ----------
H, L = 500, 14
A0, A1 = (130, 330), (720, 330)
arc = f"M{A0[0]} {A0[1]}Q425 90 {A1[0]} {A1[1]}"
css = [show("q0", L, (.2, 6.2)), show("a0", L, (6.4, 13.8)), frames("trail", L, [(0, "stroke-dashoffset:700"), (.8, "stroke-dashoffset:700;animation-timing-function:ease-in-out"), (6.2, "stroke-dashoffset:0"), (13.7, "stroke-dashoffset:0"), (14, "stroke-dashoffset:700")]),
       frames("list", L, [(0, "transform:none"), (1.2, "transform:none;animation-timing-function:cubic-bezier(.3,0,.2,1)"), (4.6, "transform:translateY(-588px)"), (13.7, "transform:translateY(-588px)"), (14, "transform:none")]),
       frames("pick", L, [(0, "opacity:0"), (4.8, "opacity:0"), (5.2, "opacity:1"), (13.7, "opacity:1"), (14, "opacity:0")]), frames("btn", L, [(0, "opacity:0;transform:translateY(40px)"), (6.2, "opacity:0;transform:translateY(40px)"), (6.7, "opacity:1;transform:none"), (13.7, "opacity:1;transform:none"), (14, "opacity:0;transform:translateY(40px)")]),
       show("pin", L, (6.0, 13.8)), still("q0", "pick")]
QX = 900
rows = [("4:40", "1 stop"), ("5:05", "2h 00"), ("5:20", "1 stop"), ("5:55", "1 stop"), ("6:10", "2h 10"), ("6:20", "1 stop"), ("6:35", "1 stop"), ("7:00", "1h 55"), ("7:40", "2h 05"), ("8:10", "1 stop"), ("8:45", "2h 05"), ("9:15", "1 stop")]
cards = ""
for i, (at, how) in enumerate(rows):
    y = 84 + i * 84
    cards += f'<rect x="{QX + 18}" y="{y}" width="264" height="74" rx="20" fill="#1C1C22"/>' + (f'<rect class="pick" x="{QX + 18}" y="{y}" width="264" height="74" rx="20" fill="{VIOLET}"/>' if at == "7:00" else "") + text(at, QX + 38, y + 49, 34, 400) + text(how, QX + 262, y + 48, 25, 400, PAPER, end=True)
plane = '<path d="M34 0q0 5-8 5H8L-8 26h-9l7-21h-14l-7 9h-7l4-14-4-14h7l7 9h14l-7-21h9L8-5h18q8 0 8 5Z" fill="#F5F5F7"/>'
inside = (f'<ellipse cx="300" cy="560" rx="700" ry="340" fill="url(#i)" opacity=".7"/><g class="q0">{text("\u201cFind me the 7 am to Mumbai\u201d", 64, 104, 50, 300)}</g><g class="a0">{text("Found it. The page is on your phone.", 64, 104, 46, 300, LIME)}</g>'
          f'<path d="{arc}" fill="none" stroke="#4A5A6E" stroke-width="5" stroke-dasharray="3 16" stroke-linecap="round"/><path class="trail" d="{arc}" fill="none" stroke="{ICE}" stroke-width="6" stroke-dasharray="700 700"/><circle cx="{A0[0]}" cy="{A0[1]}" r="13" fill="{PAPER}"/><circle cx="{A1[0]}" cy="{A1[1]}" r="13" fill="{PAPER}"/><circle class="pin" cx="{A1[0]}" cy="{A1[1]}" r="26" fill="none" stroke="{LIME}" stroke-width="6"/>'
          f'{mid("Bengaluru", A0[0] + 14, A0[1] + 54, 30, 400)}{mid("Mumbai", A1[0], A1[1] + 54, 30, 400)}<g><animateMotion dur="{L}s" repeatCount="indefinite" rotate="auto" path="{arc}" keyPoints="0;0;1;1" keyTimes="0;.057;.443;1" calcMode="spline" keySplines="0 0 1 1;.42 0 .58 1;0 0 1 1"/>{plane}</g>{text("Paying is up to you. Kish never does.", 64, 456, 34, 400)}'
          f'<g clip-path="url(#ph)"><rect x="{QX}" y="30" width="300" height="600" fill="#0C0C0E"/><g class="list">{cards}</g><rect x="{QX}" y="30" width="300" height="46" fill="#0C0C0E"/><g class="btn"><rect x="{QX}" y="392" width="300" height="110" fill="#0C0C0E"/><rect x="{QX + 18}" y="406" width="264" height="66" rx="33" fill="{PAPER}"/>{mid("Continue", QX + 150, 449, 30, 500, INK)}</g></g>'
          f'<path d="M{QX} 520V74q0-44 44-44h212q44 0 44 44V520" fill="none" stroke="{PAPER}" stroke-width="6"/><rect x="{QX + 112}" y="46" width="76" height="14" rx="7" fill="#2A2A30"/>')
save("find", H, "Kish looks through flights to Mumbai, picks the one at seven and leaves the page on your phone for you to finish.", css, inside, GLOWS + f'<clipPath id="ph"><path d="M{QX} 520V74q0-44 44-44h212q44 0 44 44V520Z"/></clipPath>')

# ---------- tv: the big screen listens ----------
H, L = 500, 15
TX, TY, TW, TH = 640, 48, 576, 344
MX, MY = TX + TW // 2, TY + TH // 2
css = [ARC, show("q0", L, (.2, 6.6)), show("q1", L, (7.0, 10.6)), show("q2", L, (11, 14.7)),
       frames("on", L, [(0, "transform:scale(0,.01)"), (1.7, "transform:scale(0,.01)"), (2.0, "transform:scale(1,.012)"), (2.3, "transform:none"), (13.0, "transform:none"), (13.25, "transform:scale(1,.012)"), (13.5, "transform:scale(0,.01)"), (15, "transform:scale(0,.01)")], "ease-out", f"{MX}px {MY}px"),
       frames("play", L, [(0, "opacity:1;transform:none"), (3.0, "opacity:1;transform:none"), (3.5, "opacity:0;transform:scale(1.7)"), (15, "opacity:0;transform:scale(1.7)")], origin=f"{MX}px {MY}px"),
       frames("vol", L, [(0, "transform:none"), (8.0, "transform:none;animation-timing-function:steps(6,end)"), (9.4, "transform:scaleX(.35)"), (15, "transform:scaleX(.35)")], origin=f"{MX - 130}px 0"), show("vbar", L, (7.7, 10.4)),
       frames("bar", L, [(0, "transform:scaleX(0)"), (3.2, "transform:scaleX(0)"), (13, "transform:scaleX(.72)"), (15, "transform:scaleX(0)")], origin=f"{TX}px 0"),
       frames("far", L, [(0, "transform:none"), (3, "transform:none"), (13, "transform:translateX(-60px)"), (15, "transform:none")]), frames("near", L, [(0, "transform:none"), (3, "transform:none"), (13, "transform:translateX(-230px)"), (15, "transform:none")]),
       frames("rkt", L, [(0, "transform:translate(-80px,460px)"), (3.2, "transform:translate(-80px,460px);animation-timing-function:cubic-bezier(.3,0,.8,.6)"), (9.6, "transform:translate(330px,-330px)"), (15, "transform:translate(330px,-330px)")]),
       show("lit", L, (2, 13.2)), "@keyframes flame{50%{transform:scaleY(.6)}}.flame{animation:flame .18s linear infinite;transform-origin:0 46px}", still("q0")]
film = (f'<g clip-path="url(#sc)"><g class="on"><rect x="{TX}" y="{TY}" width="{TW}" height="{TH}" fill="url(#sky)"/>' + "".join(f'<circle cx="{random.randint(TX, TX + TW)}" cy="{random.randint(TY, TY + 220)}" r="{random.choice((2, 3))}" fill="#fff" opacity=".8"/>' for _ in range(28)) +
        f'<circle cx="{TX + 440}" cy="{TY + 110}" r="52" fill="#FFE3B0"/><g class="far"><path d="M{TX - 20} {TY + TH}V270l90-70 70 60 110-110 120 120 80-60 130 90 160-50V{TY + TH}Z" fill="#4B2A78"/></g><g class="near"><path d="M{TX - 20} {TY + TH}v-60q120-60 260-10t300-20 340 30V{TY + TH}Z" fill="#1C0F38"/></g>'
        f'<g class="rkt"><g transform="translate({TX + 220} {TY + 200}) rotate(35)"><path class="flame" d="M-13 46q13 62 26 0Z" fill="{LIME}"/><path d="M0-62q34 40 22 108h-44Q-34-22 0-62Z" fill="{PAPER}"/><circle cy="-6" r="11" fill="{VIOLET}"/><path d="M-22 18l-20 34 20-6ZM22 18l20 34-20-6Z" fill="{CORAL}"/></g></g>'
        f'<rect x="{TX}" y="{TY + TH - 10}" width="{TW}" height="10" fill="#000" opacity=".4"/><rect class="bar" x="{TX}" y="{TY + TH - 10}" width="{TW}" height="10" fill="{MAGENTA}"/>'
        f'<g class="play"><circle cx="{MX}" cy="{MY}" r="58" fill="#000" opacity=".55"/><path d="M{MX - 18} {MY - 30}l50 30-50 30Z" fill="{PAPER}"/></g>'
        f'<g class="vbar"><rect x="{MX - 210}" y="{TY + 30}" width="380" height="66" rx="33" fill="#000" opacity=".72"/><path d="M{MX - 184} {TY + 55}h12l15-12v40l-15-12h-12Z" fill="{PAPER}"/><rect x="{MX - 130}" y="{TY + 57}" width="260" height="12" rx="6" fill="#55555E"/><rect class="vol" x="{MX - 130}" y="{TY + 57}" width="260" height="12" rx="6" fill="{PAPER}"/></g></g></g>')
inside = (f'<ellipse cx="180" cy="540" rx="640" ry="340" fill="url(#v)"/>{glow("lit", MX, MY, 470, "m")}<rect x="{TX - 12}" y="{TY - 12}" width="{TW + 24}" height="{TH + 24}" rx="16" fill="#000" stroke="{PAPER}" stroke-width="6"/>{film}<path d="M{MX - 90} 440h180M{MX - 40} 408v30M{MX + 40} 408v30" stroke="{PAPER}" stroke-width="7" stroke-linecap="round"/>'
          f'{lines("q0", ["\u201cPlay the trailer", "on the TV\u201d"], 128, 54)}{lines("q1", ["\u201cVolume kammi", "maadi\u201d"], 128, 54)}{lines("q2", ["\u201cTurn off the TV\u201d"], 128, 54)}' + text("Your Wi-Fi, your TV, your voice.", 64, 430, 34, 400))
defs = GLOWS + f'<clipPath id="sc"><rect x="{TX}" y="{TY}" width="{TW}" height="{TH}" rx="6"/></clipPath><linearGradient id="sky" x1="0" x2="0" y1="0" y2="1"><stop offset="0" stop-color="#150B3A"/><stop offset=".65" stop-color="#8A2F7E"/><stop offset="1" stop-color="#FF8A5C"/></linearGradient>'
save("tv", H, "You say play the trailer on the TV, turn it down in Kannada, and turn the TV off.", css, inside, defs)

# ---------- morning: the day in one breath, and an answer that waits for your yes ----------
H, L = 540, 16
CX, CW = 700, 516
def card(cls, y, h, inner, stroke="#33333C"): return f'<g class="{cls}"><rect x="{CX}" y="{y}" width="{CW}" height="{h}" rx="30" fill="#17171C" stroke="{stroke}" stroke-width="3"/>{inner}</g>'
def drop(cls, a, z): return frames(cls, L, [(0, "opacity:0;transform:translateY(-40px)"), (a, "opacity:0;transform:translateY(-40px);animation-timing-function:cubic-bezier(.2,.8,.2,1)"), (a + .6, "opacity:1;transform:none"), (z, "opacity:1;transform:none"), (z + .4, "opacity:0;transform:translateY(30px)"), (L, "opacity:0;transform:translateY(-40px)")])
rays = "".join(f'<path d="M{CX + 82} 58v-18" transform="rotate({i * 45} {CX + 82} 104)" stroke="#FFD45C" stroke-width="9" stroke-linecap="round"/>' for i in range(8))
weather = f'<g class="rays">{rays}</g><circle cx="{CX + 82}" cy="104" r="28" fill="#FFD45C"/>{text("24° and sunny", CX + 164, 100, 38, 300)}{text("Leave the umbrella", CX + 164, 138, 25, 400, SOFT)}'
hours = "".join(f'<path d="M{CX + 36 + i * 56} 282v26" stroke="#44444E" stroke-width="4" stroke-linecap="round"/>' for i in range(9))
diary = f'{text("Dentist", CX + 36, 246, 38, 300)}{text("3:00 pm", CX + CW - 36, 246, 30, 400, SOFT, end=True)}{hours}<rect class="slot" x="{CX + 36 + 5 * 56}" y="276" width="96" height="38" rx="12" fill="{MAGENTA}"/><path class="nowline" d="M{CX + 36} 268v54" stroke="{LIME}" stroke-width="6" stroke-linecap="round"/>'
EX, EY = CX + 36, 392
post = f'<rect x="{EX}" y="{EY}" width="96" height="70" rx="10" fill="{PAPER}"/><path class="flap" d="M{EX} {EY + 6}l48 38 48-38" fill="{PAPER}" stroke="#9A9AA4" stroke-width="5" stroke-linejoin="round"/>{text("Dana", CX + 164, 420, 38, 300)}{text("Does Friday work for you?", CX + 164, 458, 25, 400, SOFT)}'
reply = (f'{text("Email to Dana?", CX + 36, 212, 40, 300)}{text("“Friday works for me.”", CX + 36, 264, 32, 400, SOFT)}<rect class="press" x="{CX + 36}" y="298" width="{CW - 72}" height="70" rx="35" fill="{PAPER}"/><g class="send">{mid("Send", CX + CW / 2, 344, 32, 500, INK)}</g><g class="sent">{mid("Sent, after your yes", CX + CW / 2, 344, 32, 500, "#0F3B2C")}</g>')
css = [ARC, drop("w0", 1.4, 8.6), drop("w1", 2.6, 8.7), drop("w2", 3.8, 8.8), drop("w3", 10.0, 15.2), show("q0", L, (.2, 8.6)), show("a0", L, (1.4, 8.6)), show("a1", L, (2.6, 8.6)), show("a2", L, (3.8, 8.6)), show("q1", L, (9.0, 11.6)), show("q2", L, (11.8, 15.4)), show("send", L, (9.8, 12.9)), show("sent", L, (13.0, 15.6)),
       show("ear", L, (1.4, 6.4), (10.2, 11.6)), "@keyframes rays{to{transform:rotate(360deg)}}.rays{animation:rays 14s linear infinite;transform-origin:" + f"{CX + 82}px 104px" + "}",
       frames("nowline", L, [(0, "transform:none"), (3.0, "transform:none;animation-timing-function:ease-in-out"), (5.2, "transform:translateX(250px)"), (L, "transform:translateX(250px)")]),
       frames("slot", L, [(0, "opacity:.45"), (4.9, "opacity:.45"), (5.3, "opacity:1"), (L, "opacity:1")]),
       frames("press", L, [(0, f"fill:{PAPER}"), (12.9, f"fill:{PAPER}"), (13.1, f"fill:{MINT}"), (L, f"fill:{MINT}")]), still("q0", "a0", "a1", "a2", "w0", "w1", "w2")]
said = (f'<g class="q0">{text("“Good morning”", 64, 118, 58, 300)}</g><g class="a0">{text("24 degrees and sunny.", 64, 270, 38, 300, LIME)}</g><g class="a1">{text("The dentist is at three.", 64, 326, 38, 300, LIME)}</g><g class="a2">{text("Dana asks if Friday works.", 64, 382, 38, 300, LIME)}</g>'
        f'<g class="q1">{text("“Tell her yes”", 64, 118, 58, 300)}</g><g class="q2">{text("“Yes, send it”", 64, 118, 58, 300)}</g>')
wave = f'<g class="ear" stroke="{LIME}" stroke-width="7" stroke-linecap="round">' + "".join(f'<path class="arc" style="animation-delay:{(i * 37 % 10) / 10:.1f}s" d="M{68 + i * 17} {186 - h}v{2 * h}"/>' for i, h in enumerate((6, 13, 22, 10, 26, 15, 8, 20, 28, 12, 7, 18, 10, 5))) + "</g>"
save("morning", H, "You say good morning. Kish tells you the weather, the dentist at three and that Dana wrote. You say tell her yes, see the email, and it goes only after your yes.", css,
     f'<ellipse cx="180" cy="560" rx="640" ry="380" fill="url(#o)"/>{card("w0", 36, 136, weather)}{card("w1", 192, 150, diary)}{card("w2", 362, 130, post)}{card("w3", 150, 246, reply, MINT)}{said}{wave}{text("It asks before anything goes out.", 64, 486, 32, 400, PAPER)}', GLOWS)

# ---------- count: a shelf, counted by looking ----------
H, L = 560, 14
SX, BW, BH, GX, GY = 700, 104, 92, 22, 46
spots = [(SX + 24 + i * (BW + GX), 62 + j * (BH + GY)) for j in range(3) for i in range(4)]
BOX = ("#C98B52", "#B87A43", "#D29A63")
shelf = "".join(f'<path d="M{SX - 10} {62 + j * (BH + GY) + BH + 8}h552" stroke="#5B5B66" stroke-width="14" stroke-linecap="round"/>' for j in range(3)) + f'<path d="M{SX - 2} 34v412M{SX + 534} 34v412" stroke="#44444E" stroke-width="12" stroke-linecap="round"/>'
boxes = "".join(f'<rect x="{x}" y="{y}" width="{BW}" height="{BH}" rx="8" fill="{BOX[(i * 7) % 3]}"/><path d="M{x + BW / 2} {y}v{BH}" stroke="#8F5C31" stroke-width="10" opacity=".55"/><rect x="{x + 12}" y="{y + BH - 34}" width="44" height="24" rx="3" fill="{PAPER}"/><path d="M{x + 18} {y + BH - 28}v12M{x + 25} {y + BH - 28}v12M{x + 30} {y + BH - 28}v12M{x + 38} {y + BH - 28}v12M{x + 43} {y + BH - 28}v12M{x + 49} {y + BH - 28}v12" stroke="{INK}" stroke-width="2.6"/>' for i, (x, y) in enumerate(spots))
T = lambda i: 2.0 + i * .22
marks = "".join(f'<g class="n{i}"><circle cx="{x + BW / 2}" cy="{y + 36}" r="29" fill="{LIME}"/>{mid(str(i + 1), x + BW / 2, y + 47, 31, 500, INK)}</g>' for i, (x, y) in enumerate(spots))
css = [ARC, show("q0", L, (.2, 5.4)), show("a0", L, (T(12) + .2, 5.4 + 1.6)), show("q1", L, (7.4, 13.6)), show("a1", L, (8.8, 13.6)), show("ear", L, (T(12) + .2, 7.0), (8.8, 10.4)), show("twelve", L, (5.4, 8.9)), show("fourteen", L, (8.9, 13.6)), frames("flash", L, [(0, "opacity:0"), (1.55, "opacity:0"), (1.62, "opacity:.55"), (1.95, "opacity:0"), (L, "opacity:0")]),
       frames("row", L, [(0, "opacity:0;transform:translate(420px,-250px) scale(.7)"), (5.0, "opacity:0;transform:translate(420px,-250px) scale(.7);animation-timing-function:cubic-bezier(.2,.8,.2,1)"), (5.8, "opacity:1;transform:none"), (13.6, "opacity:1;transform:none"), (L, "opacity:0;transform:translate(420px,-250px) scale(.7)")], origin="300px 420px"),
       frames("scan", L, [(0, "opacity:0;transform:none"), (1.7, "opacity:0;transform:none"), (1.9, "opacity:.9;transform:none"), (T(12), "opacity:.9;transform:translateY(400px)"), (T(12) + .2, "opacity:0;transform:translateY(400px)"), (L, "opacity:0;transform:none")]), still("q0", "a0", "row", "twelve")]
for i in range(12): css.append(frames(f"n{i}", L, [(0, "opacity:0;transform:scale(.2)"), (T(i), "opacity:0;transform:scale(.2);animation-timing-function:cubic-bezier(.2,1.6,.4,1)"), (T(i) + .25, "opacity:1;transform:none"), (13.4, "opacity:1;transform:none"), (13.8, "opacity:0;transform:scale(.6)"), (L, "opacity:0;transform:scale(.2)")], origin=f"{spots[i][0] + BW / 2:.0f}px {spots[i][1] + 36:.0f}px")); css.append(f".n{i}{{opacity:0}}")
RY = 372
sheet = (f'<rect x="64" y="{RY}" width="560" height="132" rx="16" fill="#101B16" stroke="#2E7D5B" stroke-width="3"/><path d="M64 {RY + 50}h560M334 {RY}v132M452 {RY}v132" stroke="#2E7D5B" stroke-width="3"/>{text("Item", 88, RY + 35, 25, 500, MINT)}{text("Count", 356, RY + 35, 25, 500, MINT)}{text("Code", 476, RY + 35, 25, 500, MINT)}'
         f'<g class="row">{text("Cable ties", 88, RY + 104, 33, 400)}<g class="twelve">{text("12", 356, RY + 104, 33, 400)}</g><g class="fourteen">{text("14", 356, RY + 104, 33, 500, LIME)}</g>{text("CT-200", 476, RY + 104, 33, 400)}</g>')
said = f'<g class="q0">{text("“Count these”", 64, 118, 58, 300)}</g><g class="a0">{text("Twelve boxes of cable ties.", 64, 288, 40, 300, LIME)}</g><g class="q1">{text("“Make it fourteen”", 64, 118, 58, 300)}</g><g class="a1">{text("Okay, fourteen.", 64, 288, 40, 300, LIME)}</g>'
wave = f'<g class="ear" stroke="{LIME}" stroke-width="7" stroke-linecap="round">' + "".join(f'<path class="arc" style="animation-delay:{(i * 37 % 10) / 10:.1f}s" d="M{68 + i * 17} {196 - h}v{2 * h}"/>' for i, h in enumerate((6, 13, 22, 10, 26, 15, 8, 20, 28, 12, 7, 18, 10, 5))) + "</g>"
save("count", H, "You look at a shelf and say count these. Every box gets its number, the row lands in a sheet, and make it fourteen corrects it.", css,
     f'<ellipse cx="960" cy="600" rx="640" ry="330" fill="url(#n)"/>{shelf}{boxes}<path class="scan" d="M{SX - 6} 48h546" stroke="{LIME}" stroke-width="7" stroke-linecap="round" opacity="0"/>{marks}<rect class="flash" x="{SX - 10}" y="24" width="556" height="430" rx="20" fill="#fff" opacity="0"/>{said}{wave}{sheet}', GLOWS)

# ---------- notes: someone talks, a page fills up, and what matters is left ----------
H, L = 560, 16
NX, NY, NW, NH = 700, 34, 516, 474
random.seed(12)
def scribble(y, w, seed):
    r = random.Random(seed); x, d = NX + 96, f"M{NX + 96} {y}"
    while x < NX + 96 + w:
        step = r.randint(16, 30); d += f"q{step / 4:.0f} {-r.randint(8, 24)} {step / 2:.0f} {r.randint(-2, 3)}t{step / 2:.0f} 0"; x += step
        if r.random() < .22: x += 16; d += f"M{x} {y}"
    return d
rows = [(118 + i * 46, w) for i, w in enumerate((330, 372, 300, 356, 340, 200, 220, 180))]
S0, S1 = 2.0, 8.0
lines_ = "".join(f'<path class="s{i}" d="{scribble(NY + y - 34, w, i)}" pathLength="100" fill="none" stroke="#9FB4FF" stroke-width="5" stroke-linecap="round" stroke-linejoin="round" stroke-dasharray="100 100"/>' for i, (y, w) in enumerate(rows))
paper = (f'<rect x="{NX}" y="{NY}" width="{NW}" height="{NH}" rx="26" fill="#17171C" stroke="#33333C" stroke-width="3"/>' + '<g class="scr">' + "".join(f'<path d="M{NX + 30} {NY + 104 + i * 46}h{NW - 60}" stroke="#26262E" stroke-width="3"/>' for i in range(8)) + "</g>"
         + f'<path d="M{NX + 74} {NY + 20}v{NH - 40}" stroke="{MAGENTA}" stroke-width="3" opacity=".5"/>' + "".join(f'<circle cx="{NX + 38}" cy="{NY + 66 + i * 86}" r="9" fill="#050507" stroke="#44444E" stroke-width="3"/>' for i in range(5)))
box = lambda y: f'<rect x="{NX + 98}" y="{y - 25}" width="28" height="28" rx="8" fill="none" stroke="{LIME}" stroke-width="4"/>'
neat = (f'<g class="n0">{text("Friday stocktake", NX + 98, NY + 74, 42, 400)}{text("12 minutes, 2:05 pm", NX + 98, NY + 112, 25, 400, SOFT)}</g>'
        f'<g class="n1">{text("For you", NX + 98, NY + 176, 25, 500, LIME)}{box(NY + 226)}{text("Aisle four by Thursday", NX + 146, NY + 226, 32, 400)}{box(NY + 276)}{text("Tell Priya about the keys", NX + 146, NY + 276, 32, 400)}</g>'
        f'<g class="n2">{text("Worth keeping", NX + 98, NY + 342, 25, 500, "#9FB4FF")}{text("Friday at nine", NX + 98, NY + 390, 32, 400)}{text("Every word, too", NX + 98, NY + 434, 25, 400, SOFT)}</g>')
PX_, PY_ = NX + 330, NY + 322
shot_ = (f'<g class="ph"><rect x="{PX_}" y="{PY_}" width="164" height="126" rx="10" fill="{PAPER}"/><rect x="{PX_ + 9}" y="{PY_ + 9}" width="146" height="94" rx="5" fill="#DDE6F5"/>'
         f'<path d="M{PX_ + 24} {PY_ + 32}h62M{PX_ + 24} {PY_ + 50}h88M{PX_ + 24} {PY_ + 68}h48" stroke="{VIOLET}" stroke-width="6" stroke-linecap="round"/><path d="M{PX_ + 104} {PY_ + 82}l12 10 22-30" fill="none" stroke="#2E9E6B" stroke-width="7" stroke-linecap="round" stroke-linejoin="round"/>{mid("Photo 1", PX_ + 82, PY_ + 120, 16, 500, "#44444E")}</g>')
css = [ARC, show("q0", L, (.2, 7.9)), show("a0", L, (1.1, 1.9)), show("talk", L, (S0, S1)), show("q1", L, (8.2, 15.6)), show("a1", L, (9.2, 15.6)), show("scr", L, (0, 9.4)),
       frames("tick", L, [(0, "transform:none"), (9.2, "transform:none")] + [(9.2 + .3, "transform:none"), (L, "transform:none")])]
for i in range(8):
    a = S0 + i * (S1 - S0) / 8
    css.append(frames(f"s{i}", L, [(0, "stroke-dashoffset:100;opacity:1"), (a, "stroke-dashoffset:100;opacity:1"), (a + .72, "stroke-dashoffset:0;opacity:1"), (8.6 + i * .06, "stroke-dashoffset:0;opacity:1"), (9.2 + i * .06, "stroke-dashoffset:0;opacity:0"), (L, "stroke-dashoffset:100;opacity:0")]))
for i in range(3): css.append(frames(f"n{i}", L, [(0, "opacity:0;transform:translateY(18px)"), (9.5 + i * .55, "opacity:0;transform:translateY(18px);animation-timing-function:cubic-bezier(.2,.8,.2,1)"), (10.0 + i * .55, "opacity:1;transform:none"), (15.4, "opacity:1;transform:none"), (15.8, "opacity:0;transform:none"), (L, "opacity:0;transform:translateY(18px)")]))
css.append(".scr{opacity:1}@media (prefers-reduced-motion:reduce){*{animation:none!important}.q0,.q1,.n0,.n1,.n2,.a1{opacity:1}.q0,.scr,.talk{opacity:0}}")
bubble_ = lambda cls, t, y, w: f'<g class="{cls}"><rect x="64" y="{y - 46}" width="{w}" height="70" rx="35" fill="#26262E"/>{text(t, 96, y, 32, 400, SOFT)}</g>'
css += [show("b0", L, (2.2, 7.8)), show("b1", L, (4.0, 7.8)), show("b2", L, (5.4, 7.8)), frames("ph", L, [(0, "opacity:0;transform:scale(1.5) rotate(6deg)"), (6.1, "opacity:0;transform:scale(1.5) rotate(6deg);animation-timing-function:cubic-bezier(.2,.9,.3,1)"), (6.6, "opacity:1;transform:rotate(-2deg)"), (15.4, "opacity:1;transform:rotate(-2deg)"), (15.8, "opacity:0;transform:rotate(-2deg)"), (L, "opacity:0;transform:scale(1.5) rotate(6deg)")], origin=f"{PX_ + 82}px {PY_ + 63}px"),
        frames("snap", L, [(0, "opacity:0"), (5.95, "opacity:0"), (6.02, "opacity:.5"), (6.35, "opacity:0"), (L, "opacity:0")])]
said = (f'<g class="q0">{text("“Make notes”", 64, 112, 58, 300)}</g>{bubble_("b0", "The stocktake is on Friday at nine…", 212, words("The stocktake is on Friday at nine…", 32)[1] + 64)}{bubble_("b1", "…count aisle four by Thursday…", 300, words("…count aisle four by Thursday…", 32)[1] + 64)}<g class="b2">{text("“Take this photo”", 64, 392, 40, 300)}</g>'
        f'<g class="q1">{text("“Finish the notes”", 64, 112, 58, 300)}</g><g class="a1">{text("Finished after 12 minutes.", 64, 270, 38, 300, LIME)}{text("I’ll tell you when it’s ready.", 64, 322, 38, 300, LIME)}</g>')
wave = f'<g class="a1" stroke="{LIME}" stroke-width="7" stroke-linecap="round">' + "".join(f'<path class="arc" style="animation-delay:{(i * 37 % 10) / 10:.1f}s" d="M{68 + i * 17} {190 - h}v{2 * h}"/>' for i, h in enumerate((6, 13, 22, 10, 26, 15, 8, 20, 28, 12, 7, 18, 10, 5))) + "</g>"
save("notes", H, "You say make notes. Someone talks, and a page fills with writing. You say take this photo, and it lands on the page. You say finish the notes, and what is left is a title, two things for you to do, a date worth keeping and the photo.", css,
     f'<ellipse cx="200" cy="590" rx="660" ry="340" fill="url(#i)" opacity=".6"/>{paper}<g class="scr">{lines_}</g>{neat}{shot_}<rect class="snap" x="{NX}" y="{NY}" width="{NW}" height="{NH}" rx="26" fill="#fff" opacity="0"/>{said}{wave}{text("The photo lands where you said it.", 64, 500, 30, 400, PAPER)}', GLOWS)

# ---------- lights: the room does what you say, and the cat notices ----------
H, L = 560, 14
X, Y, RW, RH = 700, 34, 516, 474
DIM, OFF, ON = 2.0, 8.2, 13.3
LX, LY = X + 418, Y + 262 # the lamp
sky = "".join(f'<circle cx="{X + x}" cy="{Y + y}" r="{r}" fill="#fff"/>' for x, y, r in ((70, 84, 2.5), (112, 66, 2), (92, 148, 2), (170, 160, 2.5), (60, 178, 2), (196, 74, 2)))
window = (f'<rect x="{X + 40}" y="{Y + 48}" width="190" height="168" rx="10" fill="#10183A"/>{sky}<path d="M{X + 168} {Y + 84}a30 30 0 1 0 20 50 26 26 0 0 1-20-50Z" fill="#F3EFD6"/>'
          f'<path d="M{X + 135} {Y + 48}v168M{X + 40} {Y + 132}h190" stroke="#D9C6A5" stroke-width="7"/><rect x="{X + 40}" y="{Y + 48}" width="190" height="168" rx="10" fill="none" stroke="#D9C6A5" stroke-width="11"/>')
bed = (f'<rect x="{X - 20}" y="{Y + 268}" width="46" height="170" rx="14" fill="#7A4A2A"/><rect x="{X}" y="{Y + 350}" width="330" height="74" fill="#EDE6DA"/><rect x="{X + 30}" y="{Y + 318}" width="104" height="46" rx="20" fill="#FFFFFF"/>'
       f'<path d="M{X + 110} {Y + 352}q30-18 70-14h140q24 0 24 26v66h-234Z" fill="{VIOLET}"/><path d="M{X + 110} {Y + 384}h234" stroke="#8B8BFF" stroke-width="6"/><path d="M{X + 332} {Y + 430}v22" stroke="#7A4A2A" stroke-width="12"/>')
cat = (f'<path d="M{X + 318} {Y + 336}q34 2 30-32-2-14-12-10" fill="none" stroke="#24202B" stroke-width="13" stroke-linecap="round"/><path d="M{X + 206} {Y + 342}q-4-46 52-48 66-2 70 48Z" fill="#24202B"/>'
       f'<path d="M{X + 188} {Y + 318}q-6-26 0-46l20 14h22l20-14q6 20 0 46-8 24-31 24t-31-24Z" fill="#24202B"/>')
eyes = f'<g class="eyes" fill="{LIME}"><ellipse cx="{X + 206}" cy="{Y + 310}" rx="7" ry="9"/><ellipse cx="{X + 232}" cy="{Y + 310}" rx="7" ry="9"/><path d="M{X + 206} {Y + 303}v14M{X + 232} {Y + 303}v14" stroke="{INK}" stroke-width="3.5" stroke-linecap="round"/></g>'
naps = f'<path class="naps" d="M{X + 199} {Y + 310}q7 6 14 0M{X + 225} {Y + 310}q7 6 14 0" fill="none" stroke="#8A8296" stroke-width="3.5" stroke-linecap="round"/>'
table = f'<rect x="{X + 364}" y="{Y + 352}" width="112" height="16" rx="6" fill="#8F5C31"/><path d="M{X + 380} {Y + 366}v86M{X + 460} {Y + 366}v86" stroke="#7A4A2A" stroke-width="11"/><path d="M{LX} {Y + 352}v-60M{LX - 26} {Y + 350}h52" stroke="#D9C6A5" stroke-width="9" stroke-linecap="round"/>'
shade = f'<path d="M{LX - 28} {LY - 40}h56l22 72h-100Z" fill="#7C6A4E"/><path class="shade" d="M{LX - 28} {LY - 40}h56l22 72h-100Z" fill="#FFE3A0"/>'
hang = f'<path d="M{X + 316} {Y}v44" stroke="#3B3340" stroke-width="6"/><path d="M{X + 266} {Y + 88}q4-44 50-44t50 44Z" fill="#E9E1D2"/><path class="bulb" d="M{X + 292} {Y + 88}q24 26 48 0Z" fill="#FFF3C9"/>'
room = (f'<rect x="{X}" y="{Y}" width="{RW}" height="{RH}" fill="#8E6A72"/><rect x="{X}" y="{Y + 430}" width="{RW}" height="60" fill="#5C3F33"/>{window}{table}{shade}{bed}{cat}{naps}{hang}'
        f'<rect class="night" x="{X}" y="{Y}" width="{RW}" height="{RH}" fill="#070918"/><circle class="top" cx="{X + 316}" cy="{Y + 110}" r="330" fill="url(#warm)"/><circle class="near" cx="{LX}" cy="{LY}" r="230" fill="url(#warm)"/>'
        f'<path class="moon" d="M{X + 48} {Y + 210}h176l96 262h-250Z" fill="#9FB4FF" opacity=".0"/>{eyes}')
def level(name, *steps):
    k = []
    for t, v in steps: k += [(t, f"opacity:{k[-1][1].split(':')[1] if k else v}"), (t + .35, f"opacity:{v}")]
    return frames(name, L, [(0, k[0][1])] + k[1:] + [(L, k[0][1])])
css = [ARC, show("q0", L, (.2, 6.2)), show("a0", L, (DIM + .2, 6.2)), show("q1", L, (6.6, 13.2)), show("a1", L, (OFF + .2, 13.2)), show("ear", L, (DIM + .2, DIM + 2.4), (OFF + .2, OFF + 2.2)),
       level("near", (0, .95), (DIM, .3), (OFF, 0), (ON, .95)), level("shade", (0, 1), (DIM, .45), (OFF, 0), (ON, 1)), level("top", (0, .5), (OFF, 0), (ON, .5)), level("bulb", (0, 1), (OFF, .12), (ON, 1)),
       level("night", (0, .12), (DIM, .3), (OFF, .8), (ON, .12)), level("moon", (0, 0), (OFF + .5, .16), (ON, 0)), level("naps", (0, 1), (OFF, 0), (ON, 1)),
       frames("eyes", L, [(0, "opacity:0;transform:scaleY(.1)"), (9.1, "opacity:0;transform:scaleY(.1)"), (9.2, "opacity:1;transform:scaleY(.1)"), (9.5, "opacity:1;transform:none"), (10.9, "opacity:1;transform:none"), (11.0, "opacity:1;transform:scaleY(.1)"), (11.15, "opacity:1;transform:none"), (12.6, "opacity:1;transform:none"), (12.8, "opacity:0;transform:scaleY(.1)"), (L, "opacity:0;transform:scaleY(.1)")], origin=f"{X + 219}px {Y + 310}px"),
       "@media (prefers-reduced-motion:reduce){*{animation:none!important}.q0,.a0{opacity:1}.eyes,.moon{opacity:0}.near{opacity:.4}.night{opacity:.3}}"]
two = lambda cls, a, b: f'<g class="{cls}">{text(a, 64, 104, 54, 300)}{text(b, 64, 166, 54, 300)}</g>'
said = f'{two("q0", "\u201cDim the lamp", "to 30 percent\u201d")}<g class="a0">{text("Bedroom lamp at 30 percent.", 64, 340, 38, 300, LIME)}</g>{two("q1", "\u201cTurn off the", "bedroom light\u201d")}<g class="a1">{text("Bedroom light off.", 64, 340, 38, 300, LIME)}</g>'
wave = f'<g class="ear" stroke="{LIME}" stroke-width="7" stroke-linecap="round">' + "".join(f'<path class="arc" style="animation-delay:{(i * 37 % 10) / 10:.1f}s" d="M{68 + i * 17} {250 - h}v{2 * h}"/>' for i, h in enumerate((6, 13, 22, 10, 26, 15, 8, 20, 28, 12, 7, 18, 10, 5))) + "</g>"
save("lights", H, "You say dim the lamp to 30 percent, and the lamp in a bedroom goes down. You say turn off the bedroom light, the room goes dark, and the cat on the bed opens its eyes.", css,
     f'<ellipse cx="200" cy="600" rx="660" ry="330" fill="url(#o)" opacity=".55"/><g clip-path="url(#room)">{room}</g><rect x="{X}" y="{Y}" width="{RW}" height="{RH}" rx="26" fill="none" stroke="#33333C" stroke-width="3"/>{said}{wave}{text("Over your own Wi-Fi, from the phone.", 64, 500, 32, 400, PAPER)}',
     GLOWS + f'<clipPath id="room"><rect x="{X}" y="{Y}" width="{RW}" height="{RH}" rx="26"/></clipPath><radialGradient id="warm"><stop offset="0" stop-color="#FFD98A" stop-opacity=".85"/><stop offset=".45" stop-color="#FFB95C" stop-opacity=".32"/><stop offset="1" stop-color="#FFB95C" stop-opacity="0"/></radialGradient>')

# ---------- wrist: a twist says yes, a flick turns the page ----------
H, L = 560, 16
AX, AY, AR = 300, 204, 130
BX, BY, BR = 740, 236, 82
PX, PY, PW, PH = 880, 92, 340, 212 # the laptop's screen
twist = [(0, 0), (2.0, 0), (2.2, 26), (2.45, -20), (2.7, 26), (2.95, -20), (3.2, 0), (L, 0)]
FL = (9.4, 11.3, 13.2)
flick = [(0, 0)] + [p for f in FL for p in ((f, 0), (f + .14, -30), (f + .34, 6), (f + .5, 0))] + [(L, 0)]
ring = 2 * math.pi * (AR - 11)
yes = (f'<g class="ask">{mid("Text Ravi?", AX, AY - 36, 34, 300)}{mid("Ten minutes late, sorry!", AX, AY + 4, 20, 400, SOFT)}<rect x="{AX - 78}" y="{AY + 28}" width="156" height="54" rx="27" fill="{PAPER}"/>{mid("Send", AX, AY + 64, 26, 500, INK)}</g>'
       f'<g class="wait"><circle class="ring" cx="{AX}" cy="{AY}" r="{AR - 11}" fill="none" stroke="{MINT}" stroke-width="9" stroke-linecap="round" stroke-dasharray="{ring:.0f} {ring:.0f}" transform="rotate(-90 {AX} {AY})"/>{mid("Sending", AX, AY - 44, 28, 300)}{mid("Tap to stop", AX, AY + 72, 23, 400, SOFT)}</g>'
       + "".join(f'<g class="c{i}">{mid(str(3 - i), AX, AY + 32, 76, 300, MINT)}</g>' for i in range(3))
       + f'<g class="done"><path d="M{AX - 34} {AY - 12}l24 26 46-52" fill="none" stroke="{MINT}" stroke-width="11" stroke-linecap="round" stroke-linejoin="round"/>{mid("Sent", AX, AY + 66, 32, 300)}</g>')
nextface = f'<path d="M{BX - 24} {BY}h46M{BX + 4} {BY - 20}l20 20-20 20" fill="none" stroke="{PAPER}" stroke-width="8" stroke-linecap="round" stroke-linejoin="round"/>{mid("Slides", BX, BY + 52, 19, 400, SOFT)}'
bars = lambda x: "".join(f'<rect x="{x + 40 + i * 54}" y="{PY + PH - 30 - h}" width="34" height="{h}" rx="6" fill="{c_}"/>' for i, (h, c_) in enumerate(((44, "#5A55C8"), (66, "#5A55C8"), (58, "#5A55C8"), (92, "#5A55C8"), (112, MAGENTA))))
van = lambda x: f'<path d="M{x + 60} {PY + 152}v-62h118v62ZM{x + 184} {PY + 152}v-44h40l30 26v18Z" fill="{CORAL}"/><circle cx="{x + 98}" cy="{PY + 156}" r="16" fill="#17171F" stroke="#fff" stroke-width="5"/><circle cx="{x + 218}" cy="{PY + 156}" r="16" fill="#17171F" stroke="#fff" stroke-width="5"/><path d="M{x + 36} {PY + 178}h260" stroke="#C6CBD3" stroke-width="5" stroke-linecap="round"/>'
def slide(i, title, art): x = PX + i * PW; return f'<rect x="{x}" y="{PY}" width="{PW}" height="{PH}" fill="#F5F5F7"/>{text(title, x + 32, PY + 46, 28, 500, "#17171F")}{art(x)}'
tick_ = lambda x: f'<circle cx="{x + PW / 2}" cy="{PY + 122}" r="46" fill="{MINT}"/><path d="M{x + PW / 2 - 21} {PY + 123}l15 16 28-32" fill="none" stroke="#0F3B2C" stroke-width="9" stroke-linecap="round" stroke-linejoin="round"/>'
clock = lambda x: f'<circle cx="{x + PW / 2}" cy="{PY + 124}" r="52" fill="none" stroke="{VIOLET}" stroke-width="10"/><path d="M{x + PW / 2} {PY + 94}v32l22 14" fill="none" stroke="{VIOLET}" stroke-width="9" stroke-linecap="round" stroke-linejoin="round"/>'
deck = slide(0, "Orders this week", bars) + slide(1, "Two vans, not three", van) + slide(2, "Done by four", clock) + slide(3, "Questions?", tick_)
laptop = f'<rect x="{PX - 12}" y="{PY - 12}" width="{PW + 24}" height="{PH + 24}" rx="16" fill="#0C0C0E" stroke="#6A6A74" stroke-width="5"/><g clip-path="url(#scr)"><g class="deck">{deck}</g></g><path d="M{PX - 46} {PY + PH + 18}h{PW + 92}l-14 24h-{PW + 64}Z" fill="#2A2A32" stroke="#6A6A74" stroke-width="5" stroke-linejoin="round"/>'
css = [frames("tw", L, [(t, f"transform:rotate({a}deg)") for t, a in twist], "ease-in-out", f"{AX}px {AY}px"), frames("fl", L, [(t, f"transform:rotate({a}deg)") for t, a in flick], "ease-out", f"{BX}px {BY}px"),
       show("ask", L, (.1, 3.5)), show("wait", L, (3.3, 6.4)), *(show(f"c{i}", L, (3.35 + i * .98, 4.4 + i * .98)) for i in range(3)), show("done", L, (6.2, 15.7)),
       frames("ring", L, [(0, "stroke-dashoffset:0"), (3.4, "stroke-dashoffset:0"), (6.3, f"stroke-dashoffset:{ring:.0f}"), (L, f"stroke-dashoffset:{ring:.0f}")]),
       frames("deck", L, [(0, "transform:none")] + [p for i, f in enumerate(FL) for p in ((f + .15, f"transform:translateX(-{i * PW}px);animation-timing-function:cubic-bezier(.3,.7,.2,1)"), (f + .7, f"transform:translateX(-{(i + 1) * PW}px)"))] + [(15.4, f"transform:translateX(-{3 * PW}px);animation-timing-function:ease-in-out"), (L, "transform:none")]),
       show("ga", L, (.1, 7.9)), show("gb", L, (8.1, 15.8)), keys("na", L, [(.1, 7.9, "opacity:1")], "opacity:.5"), keys("nb", L, [(8.1, 15.8, "opacity:1")], "opacity:.5"),
       "@media (prefers-reduced-motion:reduce){*{animation:none!important}.ask,.na,.nb,.ga,.gb{opacity:1}}"]
save("wrist", H, "On the left, a text waits on the watch: the wrist twists twice, three seconds count down and it is sent. On the right, a flick of the wrist brings the next slide on a laptop.", css,
     f'{glow("ga", AX, AY, 280, "n")}{glow("gb", 1000, 250, 360, "v")}{watch(AX, AY, AR, yes, "tw")}{laptop}{watch(BX, BY, BR, nextface, "fl")}'
     f'<g class="na">{mid("Twist twice for yes", AX, 460, 40, 300)}{mid("three seconds to change your mind", AX, 502, 25, 400, SOFT)}</g><g class="nb">{mid("Flick for the next slide", 966, 460, 40, 300)}{mid("on the laptop it\u2019s paired with", 966, 502, 25, 400, SOFT)}</g>',
     GLOWS + f'<clipPath id="scr"><rect x="{PX}" y="{PY}" width="{PW}" height="{PH}" rx="6"/></clipPath>')

# ---------- whatsapp: heard in the ear, answered with a sentence ----------
H, L = 540, 15
CX, CY, CW, CH = 730, 30, 470, 480
def pop(cls, a, z): return frames(cls, L, [(0, "opacity:0;transform:translateY(26px) scale(.9)"), (a, "opacity:0;transform:translateY(26px) scale(.9);animation-timing-function:cubic-bezier(.2,1.3,.4,1)"), (a + .35, "opacity:1;transform:none"), (z, "opacity:1;transform:none"), (z + .3, "opacity:0;transform:none"), (L, "opacity:0;transform:translateY(26px) scale(.9)")], origin=f"{CX + CW / 2}px {CY + CH / 2}px")
def note_(cls, t, y, right=False, fill="#26262E", ink=PAPER):
    w = words(t, 32, 400)[1] + 60; x = CX + CW - 28 - w if right else CX + 28
    return f'<g class="{cls}"><rect x="{x:.0f}" y="{y - 46}" width="{w:.0f}" height="70" rx="30" fill="{fill}"/>{text(t, x + 30, y, 32, 400, ink)}</g>'
mine_ = words("I\u2019m on my way", 32, 400)[1] + 60
chat_ = (f'<rect x="{CX}" y="{CY}" width="{CW}" height="{CH}" rx="40" fill="#101015" stroke="#33333C" stroke-width="3"/><circle cx="{CX + 62}" cy="{CY + 62}" r="28" fill="{CORAL}"/>{mid("P", CX + 62, CY + 73, 30, 500, INK)}{text("Priya", CX + 108, CY + 72, 34, 400)}'
         f'<path d="M{CX} {CY + 112}h{CW}" stroke="#26262E" stroke-width="3"/>{note_("m0", "I\u2019m running late", CY + 188)}{note_("m1", "Start without me", CY + 272)}'
         f'<g class="wait_"><rect x="{CX + CW - 28 - mine_:.0f}" y="{CY + 340}" width="{mine_:.0f}" height="70" rx="30" fill="none" stroke="{MINT}" stroke-width="4" stroke-dasharray="12 10"/>{text("I\u2019m on my way", CX + CW + 2 - mine_, CY + 386, 32, 400, MINT)}</g>'
         f'{note_("sent_", "I\u2019m on my way", CY + 386, True, MINT, "#0F3B2C")}<g class="tick_"><path d="M{CX + CW - 76} {CY + 438}l10 10 20-22M{CX + CW - 56} {CY + 446}l3 3 20-22" fill="none" stroke="#9CC9FF" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"/></g>')
css = [ARC, pop("m0", .5, 14.2), pop("m1", 1.3, 14.2), show("h0", L, (2.2, 6.4)), show("ear", L, (2.2, 5.2), (8.4, 9.8)), show("q0", L, (6.6, 10.0)), show("a0", L, (8.4, 10.0)), show("q1", L, (10.2, 14.4)), show("wait_", L, (8.2, 10.9)), pop("sent_", 10.8, 14.2), show("tick_", L, (11.6, 14.4)),
       "@media (prefers-reduced-motion:reduce){*{animation:none!important}.m0,.m1,.sent_,.tick_,.h0{opacity:1}}"]
said = (f'<g class="h0">{text("Priya says:", 64, 300, 40, 300, LIME)}{text("I\u2019m running late.", 64, 352, 40, 300, LIME)}{text("Start without me.", 64, 404, 40, 300, LIME)}</g>'
        f'<g class="q0">{text("\u201cTell her I\u2019m", 64, 112, 58, 300)}{text("on my way\u201d", 64, 176, 58, 300)}</g><g class="a0">{text("Shall I send it?", 64, 352, 40, 300, LIME)}</g><g class="q1">{text("\u201cYes\u201d", 64, 112, 58, 300)}</g>')
wave = f'<g class="ear" stroke="{LIME}" stroke-width="7" stroke-linecap="round">' + "".join(f'<path class="arc" style="animation-delay:{(i * 37 % 10) / 10:.1f}s" d="M{68 + i * 17} {232 - h}v{2 * h}"/>' for i, h in enumerate((6, 13, 22, 10, 26, 15, 8, 20, 28, 12, 7, 18, 10, 5))) + "</g>"
save("whatsapp", H, "Two messages from Priya arrive and are read in your ear. You say tell her I'm on my way, the answer waits in the chat, and it goes after your yes.", css,
     f'<ellipse cx="200" cy="590" rx="660" ry="340" fill="url(#n)" opacity=".7"/>{chat_}{said}{wave}{text("Nothing goes without your yes.", 64, 486, 32, 400, PAPER)}', GLOWS)

# ---------- translate: two people, two languages, one conversation ----------
H, L = 560, 14
TX, YX, FY = 200, 1080, 250
def head(x, shirt, skin, hair, more=""): return (f'<path d="M{x - 118} {FY + 210}q6-92 118-96 112 4 118 96Z" fill="{shirt}"/><rect x="{x - 24}" y="{FY + 62}" width="48" height="64" rx="20" fill="{skin}"/><circle cx="{x}" cy="{FY}" r="84" fill="{skin}"/>{hair}{more}')
eyes_ = lambda x: f'<circle cx="{x - 30}" cy="{FY + 4}" r="7" fill="{INK}"/><circle cx="{x + 30}" cy="{FY + 4}" r="7" fill="{INK}"/>'
them = head(TX, CORAL, "#C98B62", f'<path d="M{TX - 88} {FY + 6}q-10-104 88-106 98 2 88 106-14-46-50-56-60 26-108 6-12 18-18 50Z" fill="#2B2024"/>', eyes_(TX) + f'<path class="talkA" d="M{TX - 20} {FY + 40}q20 18 40 0q-20 6-40 0Z" fill="{INK}"/>')
you = head(YX, VIOLET, "#A9693F", f'<path d="M{YX - 86} {FY - 8}q0-92 86-92 86 0 86 92-20-40-86-42-66 2-86 42Z" fill="#17131A"/>', eyes_(YX) + f'<g fill="none" stroke="{INK}" stroke-width="8"><rect x="{YX - 62}" y="{FY - 18}" width="54" height="42" rx="16"/><rect x="{YX + 8}" y="{FY - 18}" width="54" height="42" rx="16"/><path d="M{YX - 8} {FY - 4}h16"/></g><path class="talkB" d="M{YX - 20} {FY + 44}q20 18 40 0q-20 6-40 0Z" fill="{INK}"/>')
phone_ = f'<rect x="584" y="330" width="112" height="196" rx="24" fill="#0C0C0E" stroke="{PAPER}" stroke-width="5"/>{mid("Kish", 636, 438, 32, 300)}<circle cx="672" cy="436" r="3.4" fill="{MAGENTA}"/>'
bars_ = lambda cls, x, y, color, n=16: f'<g class="{cls}" stroke="{color}" stroke-width="7" stroke-linecap="round">' + "".join(f'<path class="arc" style="animation-delay:{(i * 37 % 10) / 10:.1f}s" d="M{x + i * 17} {y - h}v{2 * h}"/>' for i, h in enumerate((8, 15, 24, 11, 28, 17, 9, 22, 30, 13, 8, 20, 11, 25, 14, 7)[:n])) + "</g>"
css = [ARC, show("a0", L, (.3, 6.6)), show("a1", L, (1.7, 6.6)), show("a2", L, (1.7, 5.6)), show("wa", L, (.3, 5.0)), show("wb", L, (1.7, 5.6)), show("b0", L, (7.0, 13.6)), show("b1", L, (8.4, 13.6)), show("b2", L, (8.4, 12.8)), show("wc", L, (7.0, 11.6)), show("wd", L, (8.4, 12.8)),
       "@keyframes mouth{0%,100%{transform:scaleY(.5)}50%{transform:scaleY(1.7)}}", f".talkA,.talkB{{transform-box:fill-box;transform-origin:center}}", keys("ga", L, [(.1, 6.7, "opacity:1")], "opacity:0"), keys("gb", L, [(6.9, 13.8, "opacity:1")], "opacity:0"),
       frames("talkA", L, [p for t in range(0, 24) for p in ((t * .2, "transform:scaleY(.6)"), (t * .2 + .1, "transform:scaleY(2)"))] + [(5.0, "transform:none"), (L, "transform:none")]),
       frames("talkB", L, [(0, "transform:none"), (7.0, "transform:none")] + [p for t in range(0, 22) for p in ((7.0 + t * .2 + .02, "transform:scaleY(.6)"), (7.0 + t * .2 + .1, "transform:scaleY(2)"))] + [(11.6, "transform:none"), (L, "transform:none")]),
       "@media (prefers-reduced-motion:reduce){*{animation:none!important}.a0,.a1,.ga{opacity:1}}"]
save("translate", H, "Someone asks in Spanish where the station is, and you hear it in English through your glasses. You answer in English, and the phone says it in Spanish.", css,
     f'{glow("ga", TX, FY + 20, 300, "o")}{glow("gb", YX, FY + 20, 300, "v")}{them}{you}{phone_}'
     f'<g class="a0">{mid("\u201c\u00bfD\u00f3nde est\u00e1 la estaci\u00f3n?\u201d", 640, 92, 44, 300, "#FFB59C")}</g>{bars_("wa", 330, 168, CORAL)}<g class="a1">{mid("Where is the station?", 640, 262, 44, 300, LIME)}</g>{bars_("wb", 700, 168, LIME)}'
     f'<g class="b0">{mid("\u201cTwo streets down, on the left.\u201d", 640, 92, 44, 300)}</g>{bars_("wc", 700, 168, "#A8A8FF")}<g class="b1">{mid("Dos calles m\u00e1s abajo, a la izquierda.", 640, 262, 40, 300, "#9CC9FF")}</g>{arcs("wd", 700, 400, ICE)}{arcs("wd", 580, 400, ICE, -1)}'
     f'<g class="a2">{mid("in your ear", 640, 304, 25, 400, SOFT)}</g><g class="b2">{mid("out loud, from the phone", 640, 304, 25, 400, SOFT)}</g>', GLOWS)

# ---------- compare: a sample, the next piece, and what's different ----------
H, L = 620, 14
def polo(cls, x, y, shirt, collar, print_y, extra=""):
    """A polo shirt, 300 wide."""
    return (f'<g class="{cls}" transform="translate({x} {y})"><path d="M92 22 14 62-18 158l56 20 14-34v196q98 22 196 0V144l14 34 56-20-32-96-78-40q-20 34-58 34T92 22Z" fill="{shirt}"/><path d="M92 22q22 48 58 48t58-48l-16-10q-14 32-42 32t-42-32Z" fill="{collar}"/>'
            f'<path d="M150 70v72" stroke="{INK}" stroke-opacity=".35" stroke-width="16"/>' + "".join(f'<circle cx="150" cy="{88 + i * 22}" r="4" fill="{PAPER}"/>' for i in range(3)) + f'<g transform="translate(196 {print_y})"><circle r="19" fill="{CORAL}"/><path d="M-10 7 0-10 10 7Z" fill="{PAPER}"/></g>{extra}</g>')
tag = lambda cls, x, y, t, w: f'<g class="{cls}"><rect x="{x}" y="{y}" width="{w}" height="54" rx="27" fill="{LIME}"/>{mid(t, x + w / 2, y + 37, 28, 500, INK)}</g>'
ring = lambda cls, x, y, r: f'<circle class="{cls}" cx="{x}" cy="{y}" r="{r}" fill="none" stroke="{LIME}" stroke-width="6" stroke-dasharray="{2 * math.pi * r:.0f}" transform="rotate(-90 {x} {y})"/>'
draw = lambda cls, r, a: frames(cls, L, [(0, f"stroke-dashoffset:{2 * math.pi * r:.0f}"), (a, f"stroke-dashoffset:{2 * math.pi * r:.0f}"), (a + .7, "stroke-dashoffset:0"), (13.4, "stroke-dashoffset:0;opacity:1"), (13.8, "stroke-dashoffset:0;opacity:0"), (L, f"stroke-dashoffset:{2 * math.pi * r:.0f};opacity:0")])
css = [show("s0", L, (.2, 13.6)), show("q0", L, (.3, 3.4)), show("t0", L, (1.6, 13.6)), show("q1", L, (4.0, 7.2)), show("s1", L, (3.8, 13.6)), draw("r1", 44, 5.6), draw("r2", 40, 6.4), show("a0", L, (7.2, 10.4)), show("q2", L, (10.6, 13.6)),
       frames("doc", L, [(0, "opacity:0;transform:translateY(60px)"), (11.2, "opacity:0;transform:translateY(60px);animation-timing-function:cubic-bezier(.2,.9,.2,1)"), (11.8, "opacity:1;transform:none"), (13.5, "opacity:1;transform:none"), (13.8, "opacity:0;transform:none"), (L, "opacity:0;transform:translateY(60px)")]),
       still("s0", "s1", "t0", "r1", "r2", "a0")]
PX1, PX2, PY1 = 470, 880, 130
page_ = (f'<g class="doc"><rect x="690" y="210" width="260" height="336" rx="14" fill="#F5F5F7"/>{text("Quality check", 716, 256, 27, 500, "#17171F")}<g transform="translate(716 274) scale(.3)">{polo("", 20, 0, "#23346B", "#F5F5F7", 150)}{polo("", 400, 0, "#23346B", "#F5F5F7", 236)}</g>'
         + "".join(f'<path d="M716 {410 + i * 26}h{w}" stroke="#B9B9C6" stroke-width="8" stroke-linecap="round"/>' for i, w in enumerate((200, 168, 188, 120))) + "</g>")
save("compare", H, "You look at a polo and say save this as R26-003. Later you look at another one and say compare this with R26-003. Kish rings the print that sits too low and a loose thread, and makes a report.", css,
     f'<ellipse cx="860" cy="640" rx="700" ry="330" fill="url(#v)" opacity=".75"/>{polo("s0", PX1, PY1, "#23346B", "#F5F5F7", 150)}{tag("t0", PX1 + 58, 520, "R26-003", 184)}{polo("s1", PX2, PY1, "#23346B", "#F5F5F7", 236, f"""<path d="M240 338q14 18 4 34t12 28" fill="none" stroke="{PAPER}" stroke-width="4" stroke-linecap="round"/>""")}'
     f'{ring("r1", PX2 + 196, PY1 + 236, 44)}{ring("r2", PX2 + 246, PY1 + 368, 40)}'
     f'<g class="q0">{text("\u201cSave this", 64, 120, 58, 300)}{text("as R26-003\u201d", 64, 186, 58, 300)}</g><g class="q1">{text("\u201cCompare this", 64, 120, 58, 300)}{text("with R26-003\u201d", 64, 186, 58, 300)}</g>'
     f'<g class="a0">{text("The print sits", 64, 300, 42, 300, LIME)}{text("lower, and a thread", 64, 352, 42, 300, LIME)}{text("is loose at the hem.", 64, 404, 42, 300, LIME)}{text("Measure the chest by hand.", 64, 470, 30, 400, PAPER)}</g>'
     f'<g class="q2">{text("\u201cMake the", 64, 120, 58, 300)}{text("quality report\u201d", 64, 186, 58, 300)}</g>{page_}', GLOWS)

# ---------- whisper: they talk, and a hint comes in your ear ----------
H, L = 560, 14
FY = 262
boss = head(980, "#3A3A48", "#D9A27C", f'<path d="M892 {FY - 2}q-4-96 88-98 92 2 88 98-8-34-34-44-54 14-108 0-26 10-34 44Z" fill="#6A4A35"/>', eyes_(980) + f'<path class="talk" d="M958 {FY + 42}q22 14 44 0" fill="none" stroke="{INK}" stroke-width="7" stroke-linecap="round"/>')
ear_ = (f'<g><path d="M228 {FY - 58}q74-60 132 6 40 54 2 118-26 36-30 74-10 62-70 54-46-8-44-56" fill="#A9693F" stroke="{INK}" stroke-opacity=".25" stroke-width="6"/><path d="M262 {FY - 14}q36-44 70-8 24 36-4 70-24 22-22 50" fill="none" stroke="{INK}" stroke-opacity=".4" stroke-width="9" stroke-linecap="round"/>'
        f'<path d="M-10 {FY - 40}H236q34 0 50 26" fill="none" stroke="#17171C" stroke-width="30" stroke-linecap="round"/><path d="M-10 {FY - 40}H236q34 0 50 26" fill="none" stroke="#33333C" stroke-width="6" stroke-linecap="round"/></g>')
hint = lambda cls, a, b: f'<g class="{cls}">{text(a, 446, 356, 46, 300, LIME)}{text(b, 446, 414, 46, 300, LIME)}</g>'
css = [ARC, show("b0", L, (.4, 5.4)), show("h0", L, (3.0, 6.6)), show("b1", L, (7.2, 12.4)), show("h1", L, (9.8, 13.6)), show("w", L, (2.8, 6.4), (9.6, 13.4)), f".talk{{transform-box:fill-box;transform-origin:center}}",
       frames("talk", L, [p for s in (.4, 7.2) for t in range(0, 22) for p in ((s + t * .2, "transform:scaleY(.6)"), (s + t * .2 + .1, "transform:scaleY(2)"))] + [(12.6, "transform:none"), (L, "transform:none")]), still("b0", "h0", "w")]
save("whisper", H, "In a meeting someone asks when the jackets arrive, and a quiet hint in your ear says you told Sam Thursday. Then they ask how many were ordered, and the hint says three hundred, from Monday's notes.", css,
     f'<ellipse cx="240" cy="600" rx="620" ry="330" fill="url(#m)" opacity=".7"/>{boss}{ear_}<g class="b0">{text("\u201cWhen do the", 446, 118, 54, 300)}{text("jackets arrive?\u201d", 446, 180, 54, 300)}</g><g class="b1">{text("\u201cHow many did", 446, 118, 54, 300)}{text("we order?\u201d", 446, 180, 54, 300)}</g>'
     f'<g class="w">{arcs("", 352, 330, LIME)}</g>{hint("h0", "You told Sam", "Thursday.")}{hint("h1", "300, from Monday\u2019s", "notes.")}{text("Only you hear it.", 446, 500, 30, 400, SOFT)}', GLOWS)

# ---------- later: asked in passing, done while you live your day ----------
H, L = 560, 13
sun = frames("sun", L, [(0, "transform:translate(0,0);opacity:0"), (2.6, "transform:translate(0,0);opacity:1"), (4.2, "transform:translate(230px,-150px)"), (5.8, "transform:translate(470px,-190px)"), (7.4, "transform:translate(700px,-140px)"), (8.6, "transform:translate(860px,10px);opacity:1"), (8.9, "transform:translate(880px,60px);opacity:0"), (L, "transform:translate(880px,60px);opacity:0")])
steps_ = [("Searching suppliers", 3.0), ("Reading 14 websites", 4.4), ("Comparing prices", 5.8), ("Checking reviews", 7.2)]
css = [show("q0", L, (.3, 2.8)), sun, *(show(f"p{i}", L, (t, 8.8)) for i, (_, t) in enumerate(steps_)), show("done", L, (9.2, 12.6)), show("sky", L, (2.4, 9.0)),
       frames("buzz", L, [(0, "transform:none"), (9.0, "transform:none")] + [p for i in range(6) for p in ((9.05 + i * .12, "transform:rotate(-4deg)"), (9.11 + i * .12, "transform:rotate(4deg)"))] + [(9.9, "transform:none"), (L, "transform:none")], origin="1010px 300px"), still("q0", "done")]
face_ = f'<g class="done">{mid("Three look", 1010, 270, 32, 300)}{mid("good. Tap", 1010, 310, 32, 300)}{mid("to read.", 1010, 350, 32, 300)}</g><g class="sky">{mid("Working", 1010, 312, 30, 300, SOFT)}</g>'
save("later", H, "You ask Kish to find the best polo suppliers and tell you later. The sun crosses the sky while Hermes searches, reads and compares. Then the watch buzzes: three look good.", css,
     f'<ellipse cx="640" cy="640" rx="820" ry="300" fill="url(#o)" opacity=".7"/><g class="sun"><circle cx="150" cy="440" r="60" fill="url(#l)"/><circle cx="150" cy="440" r="30" fill="{LIME}"/></g>'
     f'<g class="q0">{text("\u201cFind the best polo", 64, 130, 60, 300)}{text("suppliers and tell", 64, 200, 60, 300)}{text("me later.\u201d", 64, 270, 60, 300)}</g>' + "".join(f'<g class="p{i}">{text(t, 104, 300 + i * 56, 36, 300)}<circle cx="78" cy="{288 + i * 56}" r="7" fill="{MINT}"/></g>' for i, (t, _) in enumerate(steps_)) +
     f'<g class="done">{text("A while later,", 64, 130, 60, 300)}{text("your watch buzzes.", 64, 200, 60, 300)}</g><g class="buzz">{watch(1010, 300, 128, face_)}</g>', GLOWS)

# ---------- night: the day in five sentences ----------
H, L = 560, 13
random.seed(11)
stars = "".join(f'<circle class="arc" style="animation-delay:{random.random():.2f}s;animation-duration:{2 + random.random() * 3:.1f}s" cx="{random.randint(560, 1260)}" cy="{random.randint(24, 380)}" r="{random.choice((2, 2.5, 3.5))}" fill="{PAPER}"/>' for _ in range(46))
hill = '<path d="M0 560V500q180-90 380-40t420-10 480-10V560Z" fill="#111118"/>' + "".join(f'<path d="M{x} {y}h{w}v120h-{w}Z" fill="#1B1B25"/>' + "".join(f'<rect class="lamp{(i + j) % 4}" x="{x + 14 + j * 28}" y="{y + 16 + i * 30}" width="14" height="16" fill="{LIME}"/>' for i in range(2) for j in range(int(w // 30))) for x, y, w in ((700, 420, 96), (830, 392, 126), (980, 430, 90), (1100, 404, 124)))
says_ = [("a0", 2.0, 5.0, ("The jackets came in, and", "you packed 14 orders.")), ("a1", 5.2, 8.0, ("Still open: email the", "supplier, by Thursday.")), ("a2", 8.2, 11.0, ("Tomorrow starts with", "the dentist, at nine.")), ("a3", 11.2, 12.8, ("Sleep well!",))]
css = [ARC, "@keyframes tw{0%,100%{opacity:.2}50%{opacity:1}}.arc{animation:tw 3s ease-in-out infinite}", show("q0", L, (.2, 12.8)), *(show(k, L, (a, z)) for k, a, z, _ in says_), *(frames(f"lamp{i}", L, [(0, "opacity:.9"), (4 + i * 2, "opacity:.9"), (4.2 + i * 2, "opacity:.08"), (12.6, "opacity:.08"), (L, "opacity:.9")]) for i in range(4)), still("q0", "a1")]
save("night", H, "You say good night. Kish tells you what today was about, what's still open and what comes first tomorrow, while the lights in the houses go out one by one.", css,
     f'<ellipse cx="980" cy="150" rx="520" ry="330" fill="url(#v)" opacity=".8"/>{stars}<path d="M1090 84a78 78 0 1 0 66 118 62 62 0 0 1-66-118Z" fill="{PAPER}"/>{hill}<g class="q0">{text("\u201cGood night.\u201d", 64, 130, 72, 300)}</g>' + "".join(f'<g class="{k}">' + "".join(text(t, 64, 250 + i * 58, 46, 300, LIME) for i, t in enumerate(ts)) + "</g>" for k, _, _, ts in says_), GLOWS)

# ---------- wake: what it lets pass, and what it answers to ----------
H, L = 520, 12
random.seed(21)
def talk_(cls, y, color, n=46, x0=64, seed=1):
    r = random.Random(seed); hs = [max(5, 46 * abs(math.sin(i * .55 + seed)) * (.45 + .55 * r.random()) * math.sin(math.pi * (i + 1) / (n + 1))) for i in range(n)]
    return f'<g class="{cls}" stroke="{color}" stroke-width="8" stroke-linecap="round">' + "".join(f'<path d="M{x0 + i * 15} {y - h:.0f}v{2 * h:.0f}"/>' for i, h in enumerate(hs)) + "</g>"
turns = [("n0", .2, 2.6, "\u201cHey Krish!\u201d", 3), ("n1", 2.9, 5.3, "\u201cOkay, cash is fine.\u201d", 7), ("n2", 5.6, 11.6, "\u201cHey Kish\u201d", 5)]
wipe = lambda cls, a: frames(cls, L, [(0, "clip-path:inset(-20% 100% -20% 0)"), (a, "clip-path:inset(-20% 100% -20% 0)"), (a + 1.1, "clip-path:inset(-20% -2% -20% 0)"), (L, "clip-path:inset(-20% -2% -20% 0)")])
css = [*(show(c, L, (a, z)) for c, a, z, _, _ in turns), *(wipe("w" + c, a) for c, a, _, _, _ in turns), show("no0", L, (1.5, 2.6)), show("no1", L, (4.2, 5.3)), show("yes", L, (6.9, 11.6)), show("idle", L, (0, 6.9), (11.7, 12)),
       "@keyframes pulse{0%{transform:scale(1);opacity:.9}100%{transform:scale(1.55);opacity:0}}.pulse{animation:pulse 1.4s ease-out infinite;transform-origin:1040px 250px}", show("p", L, (6.9, 11.6)), still("n2", "yes", "wn2")]
lens_ = lambda c: f'<g fill="none" stroke="{c}" stroke-width="12" stroke-linecap="round"><rect x="926" y="206" width="98" height="80" rx="32"/><rect x="1056" y="206" width="98" height="80" rx="32"/><path d="M1024 236q16-14 32 0M926 230l-22-12M1154 230l22-12"/></g>'
save("wake", H, "Someone says Hey Krish and okay, cash is fine, and the glasses stay quiet. Then you say Hey Kish, and they light up: listening.", css,
     f'<ellipse class="p" cx="1040" cy="250" rx="420" ry="300" fill="url(#l)" opacity=".5"/><ellipse cx="300" cy="560" rx="640" ry="260" fill="url(#v)" opacity=".6"/>'
     + "".join(f'<g class="{c}">{text(t, 64, 130, 70, 300)}<g class="w{c}">{talk_("", 262, LIME if c == "n2" else "#6B6B76", seed=s)}</g></g>' for c, _, _, t, s in turns)
     + f'<g class="no0">{text("Not its name. It stays quiet.", 64, 420, 40, 300, SOFT)}</g><g class="no1">{text("Not its name either.", 64, 420, 40, 300, SOFT)}</g><g class="yes">{text("Yes?", 64, 424, 56, 300, LIME)}</g>'
     f'<g class="idle">{lens_("#4A4A55")}</g><g class="yes">{lens_(LIME)}</g><g class="p"><circle class="pulse" cx="1040" cy="250" r="170" fill="none" stroke="{LIME}" stroke-width="4"/></g>', GLOWS)

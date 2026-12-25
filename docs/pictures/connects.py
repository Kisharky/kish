"""Draws how-it-works.svg and watch.svg. Shares its lettering with banner.py.   python docs/pictures/connects.py"""
import math, pathlib, runpy
b = runpy.run_path(str(pathlib.Path(__file__).parent / "banner.py"))
words, text = b["words"], b["text"]
here = pathlib.Path(__file__).parent
MAGENTA, VIOLET, PAPER, SOFT, LIME, MINT, CORAL, ICE = "#F062C8", "#6B6BFF", "#F5F5F7", "#A1A1A8", "#E9F27C", "#8FD8BE", "#FF6A3D", "#9CC9FF"

def mid(t, x, y, size, weight=400, fill=PAPER):
    d, w = words(t, size, weight); return f'<path fill="{fill}" transform="translate({x - w / 2:.1f} {y})" d="{d}"/>'

def page(w, h, label, css, inside, defs=""):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {w} {h}" role="img" aria-label="{label}"><style>{css}</style><defs><clipPath id="c"><rect width="{w}" height="{h}" rx="28"/></clipPath>{defs}</defs>'
            f'<g clip-path="url(#c)"><rect width="{w}" height="{h}"/>{inside}</g></svg>')

def keys(name, loop, parts, off, extra=""):
    """[parts]: (from, to, style) in seconds; [off] the rest of the time."""
    p = lambda s: f"{100 * s / loop:.2f}%"
    k = [f"0%{{{off}}}"]
    for a, z, on in parts: k += [f"{p(a)}{{{off}}}", f"{p(a + .3)},{p(z - .3)}{{{on}}}", f"{p(z)}{{{off}}}"]
    return f"@keyframes {name}{{{''.join(k)}100%{{{off}}}}}.{name}{{animation:{name} {loop}s linear infinite;{off}{extra}}}"

# ---------- how it works: one question on its way ----------
W, H, L = 1280, 720, 16
G, P, A, T = (150, 330), (520, 330), (980, 250), (520, 610)  # glasses, phone, Hermes, watch
legs = [(0.4, 2.2, "Your voice"), (2.2, 4.4, "The question, in one lasting chat"), (4.4, 8.4, "Hermes thinks, searches, remembers"), (8.4, 10.6, "The answer comes back"), (10.6, 15.2, "In your ear and on your wrist")]
css = [keys(f"s{i}", L, [(a, z, "opacity:1")], "opacity:0") for i, (a, z, _) in enumerate(legs)]
road = {"gp": f"M{G[0] + 92} {G[1]}H{P[0] - 78}", "pa": f"M{P[0] + 78} {P[1]}C{P[0] + 210} {P[1]} {A[0] - 260} {A[1]} {A[0] - 128} {A[1]}", "pt": f"M{P[0]} {P[1] + 128}V{T[1] - 74}"}
roads = "".join(f'<path d="{d}" fill="none" stroke="#3A3A42" stroke-width="3"/>' for d in road.values())
def pulse(d, a, z, color, back=False):
    s, e = a / L, z / L
    pts, kt = ("1;1;0;0", f"0;{s:.4f};{e:.4f};1") if back else ("0;0;1;1", f"0;{s:.4f};{e:.4f};1")
    dots = "".join(f'<circle r="{r}" fill="{color}" opacity="0"><animateMotion dur="{L}s" repeatCount="indefinite" path="{d}" calcMode="linear" keyPoints="{pts}" keyTimes="0;{min(s + g, .99):.4f};{min(e + g, .995):.4f};1"/>'
                   f'<animate attributeName="opacity" dur="{L}s" repeatCount="indefinite" calcMode="discrete" values="0;{o};0" keyTimes="0;{min(s + g, .99):.4f};{min(e + g, .995):.4f}"/></circle>' for r, g, o in ((9, 0, 1), (7, .006, .6), (5, .012, .35)))
    return dots
flows = (pulse(road["gp"], .6, 2.2, MAGENTA) + pulse(road["pa"], 2.4, 4.4, MAGENTA) + pulse(road["pa"], 8.4, 10.4, VIOLET, True) +
         pulse(road["gp"], 10.7, 12.2, VIOLET, True) + pulse(road["pt"], 10.7, 12.2, VIOLET))
def lamp(cls, x, y, r, color): return f'<circle class="{cls}" cx="{x}" cy="{y}" r="{r}" fill="url(#{color})"/>'
css += [keys("lg", L, [(.2, 2.4, "opacity:1"), (12, 15.4, "opacity:1")], "opacity:0"), keys("lp", L, [(2, 4.6, "opacity:1"), (10.2, 12.4, "opacity:1")], "opacity:0"),
        keys("la", L, [(4.2, 8.8, "opacity:1")], "opacity:0"), keys("lt", L, [(12, 15.4, "opacity:1")], "opacity:0"),
        *(keys(f"t{i}", L, [(4.6 + i * .9, 8.6, "opacity:1")], "opacity:.32") for i in range(3)),
        "@media (prefers-reduced-motion:reduce){*{animation:none!important}.t0,.t1,.t2{opacity:1}.s4{opacity:1}}"]
def grad(i, c): return f'<radialGradient id="{i}"><stop offset="0" stop-color="{c}" stop-opacity=".75"/><stop offset="1" stop-color="{c}" stop-opacity="0"/></radialGradient>'
glasses = (f'<g fill="none" stroke="{PAPER}" stroke-width="5" stroke-linejoin="round" stroke-linecap="round" transform="translate({G[0] - 75} {G[1] - 34})"><path fill="#000" d="M6 8q26-9 58-3 5 1 5 8-1 34-10 43-8 8-26 7Q13 62 9 44 5 28 6 8Z"/>'
           '<path fill="#000" d="M144 8q-26-9-58-3-5 1-5 8 1 34 10 43 8 8 26 7 20-1 24-19 4-16 3-36Z"/><path d="M69 15q6-5 12 0"/></g>')
phone = (f'<rect x="{P[0] - 62}" y="{P[1] - 122}" width="124" height="244" rx="24" fill="#000" stroke="{PAPER}" stroke-width="5"/>' + mid("Kish", P[0] - 4, P[1] + 12, 36, 300) + f'<circle cx="{P[0] + 34}" cy="{P[1] + 10}" r="3.6" fill="{MAGENTA}"/>')
watch = (f'<path d="M{T[0] - 30} {T[1] - 46}l5-26h50l5 26M{T[0] - 30} {T[1] + 46}l5 26h50l5-26" fill="none" stroke="#4A4A50" stroke-width="5" stroke-linejoin="round"/><circle cx="{T[0]}" cy="{T[1]}" r="52" fill="#000" stroke="{PAPER}" stroke-width="5"/>'
         f'<path d="M{T[0] - 16} {T[1] + 1}l11 11 21-23" fill="none" stroke="{PAPER}" stroke-width="5" stroke-linecap="round" stroke-linejoin="round"/>')
hermes = f'<circle cx="{A[0]}" cy="{A[1]}" r="122" fill="#0B0B12" stroke="{PAPER}" stroke-width="5"/>' + mid("Hermes", A[0], A[1] - 4, 44, 300) + mid("your own agent", A[0], A[1] + 32, 24, 400, SOFT)
tools = ""
for i, (name, x, y) in enumerate((("The web", 806, 468), ("Its memory", 980, 512), ("Earlier chats", 1150, 468))):
    _, w = words(name, 24, 400)
    tools += f'<g class="t{i}"><path d="M{A[0] + (x - A[0]) * .42:.0f} {A[1] + 118 - abs(x - A[0]) * .2:.0f}L{x} {y - 26}" stroke="{MINT}" stroke-width="3" fill="none"/><rect x="{x - w / 2 - 22:.0f}" y="{y - 26}" width="{w + 44:.0f}" height="52" rx="26" fill="#10201C" stroke="{MINT}" stroke-width="2.5"/>{mid(name, x, y + 8, 24)}</g>'
says = "".join(f'<g class="s{i}">{text(t, 64, 96, 46, 300)}</g>' for i, (_, _, t) in enumerate(legs))
labels = mid("Your glasses", G[0], G[1] + 84, 26, 400, SOFT) + text("Your phone", P[0] + 82, P[1] + 112, 26, 400, SOFT) + text("Your watch", T[0] + 82, T[1] + 9, 26, 400, SOFT)
side = "".join(text(t, W - 60, 598 + i * 34, 25, 400, SOFT, end=True) for i, t in enumerate(("The phone also runs the TV and laptop,", "keeps your reminders, and calls or", "texts people after your yes.")))
defs = grad("m", MAGENTA) + grad("v", VIOLET) + grad("n", MINT)
inside = (lamp("lg", *G, 190, "m") + lamp("lp", *P, 220, "m") + lamp("la", *A, 270, "n") + lamp("lt", *T, 170, "v") + roads + flows + tools + glasses + phone + watch + hermes + labels + says + side)
(here / "how-it-works.svg").write_text(page(W, H, "How a question travels: from the glasses to the phone, to your own Hermes Agent, which can use the web, its memory and earlier chats, and back to your ear and your watch.", "".join(css), inside, defs))

# ---------- the watch: four ways to start ----------
W, H, L = 1280, 560, 16
ways = [("Hold", "while someone talks", MAGENTA), ("Shake twice", "wrist only, no touch", LIME), ("Knock-knock", "opens Kish and listens", ICE), ("Tap Send", "after reading it", MINT)]
css, inside = [], ""
defs = grad("m", MAGENTA) + grad("l", LIME) + grad("i", ICE) + grad("n", MINT)
for i, (name, how, color) in enumerate(ways):
    x, y, a = 190 + i * 300, 218, i * 4
    css.append(keys(f"g{i}", L, [(a + .2, a + 3.9, "opacity:1")], "opacity:0"))
    css.append(keys(f"n{i}", L, [(a + .2, a + 3.9, "opacity:1")], "opacity:.5"))
    p = lambda s: f"{100 * (a + s) / L:.2f}%"
    move = {0: f"{p(.6)}{{transform:none}}{p(.9)},{p(3)}{{transform:scale(.95)}}{p(3.3)}{{transform:none}}",
            1: "".join(f"{p(.6 + k * .16)}{{transform:rotate({(0, 11, -11)[0 if k in (0, 8) else 1 + k % 2]}deg)}}" for k in range(9)),
            2: "".join(f"{p(.6 + k * .3)}{{transform:translateY({0 if k % 2 == 0 else 20}px)}}" for k in range(5)),
            3: f"{p(.9)}{{transform:none}}{p(1.05)}{{transform:scale(.96)}}{p(1.3)}{{transform:none}}"}[i]
    css.append(f"@keyframes w{i}{{0%{{transform:none}}{move}100%{{transform:none}}}}.w{i}{{animation:w{i} {L}s linear infinite;transform-origin:{x}px {y}px}}")
    face = {0: f'<g class="g0"><circle cx="{x}" cy="{y}" r="44" fill="{MAGENTA}"/></g>', 1: "", 2: "", 3: ""}[i]
    if i < 3:
        dot = f'<circle cx="{x}" cy="{y}" r="38" fill="{PAPER}"/>{face}<g transform="translate({x - 17} {y - 17}) scale(1.42)"><path fill="#0A0A0B" d="M12 14c1.66 0 3-1.34 3-3V5c0-1.66-1.34-3-3-3S9 3.34 9 5v6c0 1.66 1.34 3 3 3zm5-3c0 2.76-2.24 5-5 5s-5-2.24-5-5H5c0 3.53 2.61 6.43 6 6.92V21h2v-3.08c3.39-.49 6-3.39 6-6.92h-2z"/></g>'
    else:
        dot = mid("Text Ravi?", x, y - 30, 23, 300) + mid("Ten minutes late, sorry!", x, y - 2, 14, 400, SOFT) + f'<rect x="{x - 58}" y="{y + 16}" width="116" height="40" rx="20" fill="{PAPER}"/>' + mid("Send", x, y + 43, 20, 500, "#0A0A0B") + f'<g class="g3"><rect x="{x - 58}" y="{y + 16}" width="116" height="40" rx="20" fill="{MINT}"/>' + mid("Sent", x, y + 43, 20, 500, "#0A0A0B") + "</g>"
    inside += (f'<circle class="g{i}" cx="{x}" cy="{y}" r="190" fill="url(#{"mlin"[i]})"/><g class="w{i}"><path d="M{x - 48} {y - 84}l9-66h78l9 66M{x - 48} {y + 84}l9 66h78l9-66" fill="#0C0C0E" stroke="#4A4A50" stroke-width="5" stroke-linejoin="round"/>'
               f'<circle cx="{x}" cy="{y}" r="96" fill="#000" stroke="{PAPER}" stroke-width="5"/>{dot}</g><g class="n{i}">{mid(name, x, 450, 36, 300)}{mid(how, x, 488, 23, 400, SOFT)}</g>')
css.append("@media (prefers-reduced-motion:reduce){*{animation:none!important}.n0,.n1,.n2,.n3{opacity:1}}")
(here / "watch.svg").write_text(page(W, H, "Four ways to use Kish on the watch: hold the microphone button while someone talks, shake your wrist twice, make a knock-knock gesture to open it, or tap Send after reading a text.", "".join(css), inside, defs))
for f in ("how-it-works.svg", "watch.svg"): print(f, (here / f).stat().st_size // 1024, "KB")

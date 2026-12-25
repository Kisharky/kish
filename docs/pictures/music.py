"""Draws music.svg: music that makes way while you talk. Shares its lettering with banner.py.   python docs/pictures/music.py"""
import math, pathlib, random, runpy
b = runpy.run_path(str(pathlib.Path(__file__).parent / "banner.py"))
text = b["text"]
here = pathlib.Path(__file__).parent
MAGENTA, VIOLET, PAPER, SOFT, LIME, ICE = "#F062C8", "#6B6BFF", "#F5F5F7", "#A1A1A8", "#E9F27C", "#9CC9FF"
W, H, L, LINE = 1280, 480, 18, 246

def p(s): return f"{100 * s / L:.2f}%"
def shown(name, a, z, soft=.35): return (f"@keyframes {name}{{0%,{p(a)}{{opacity:0}}{p(a + soft)},{p(z - soft)}{{opacity:1}}{p(z)},100%{{opacity:0}}}}"
                                         f".{name}{{animation:{name} {L}s linear infinite;opacity:0}}")
# (you say it, from, until), (Kish answers, from, until)
said = [("\u201cPlay something calm for studying\u201d", .3, 4.6), ("\u201cHow long is left on my timer?\u201d", 6.0, 10.6), ("\u201cNext song\u201d", 12.6, 16.8)]
heard = [("Playing Kesariya and 1 more.", 2.0, 5.2), ("4 minutes 20 seconds left.", 8.2, 11.4), ("Next one.", 14.0, 17.2)]
# How loud the music is over the loop: it starts, makes way for the question, comes back, and dips between two songs.
level = [(0, .03), (2.2, .03), (3.0, 1), (5.7, 1), (6.1, .03), (11.3, .03), (12.0, 1), (12.5, 1), (12.8, .03), (14.2, .03), (14.8, 1), (17.3, 1), (17.8, .03), (18, .03)]
css = [f"@keyframes lvl{{{''.join(f'{p(t)}{{transform:scaleY({v})}}' for t, v in level)}}}.lvl{{animation:lvl {L}s ease-in-out infinite;transform-origin:0 {LINE}px}}",
       "@keyframes beat{0%{transform:scaleY(1)}100%{transform:scaleY(.34)}}.beat{animation:beat 1s ease-in-out infinite alternate}",
       f"@keyframes one{{0%,{p(13.2)}{{opacity:1}}{p(13.6)},{p(17.8)}{{opacity:0}}100%{{opacity:1}}}}.one{{animation:one {L}s linear infinite}}",
       f"@keyframes two{{0%,{p(13.2)}{{opacity:0}}{p(13.6)},{p(17.8)}{{opacity:1}}100%{{opacity:0}}}}.two{{animation:two {L}s linear infinite;opacity:0}}", shown("talk", 5.8, 11.4, .6)]
random.seed(7); bars = []
N, X0, X1 = 58, 64, 1216
for i in range(N):
    u = i / (N - 1); x = X0 + u * (X1 - X0 - 9)
    tall = 20 + 74 * (0.35 + 0.65 * abs(math.sin(5.3 * u * math.pi) * math.cos(2.1 * u * math.pi + .4))) * (0.75 + .25 * random.random())
    bars.append(f'<rect class="beat" style="animation-duration:{.52 + random.random() * .7:.2f}s;animation-delay:-{random.random() * 2:.2f}s;transform-origin:0 {LINE}px" x="{x:.1f}" y="{LINE - tall:.1f}" width="9" height="{2 * tall:.1f}" rx="4.5"/>')
body = ""
for i, (t, a, z) in enumerate(said): css.append(shown(f"q{i}", a, z)); body += text(t, 64, 98, 44, 300, extra=f'class="q{i}"')
for i, (t, a, z) in enumerate(heard): css.append(shown(f"a{i}", a, z)); body += text(t, W - 64, 420, 40, 300, end=True, extra=f'class="a{i}"')
css.append(f".lvl,.one,.two,.talk,{','.join(f'.q{i},.a{i}' for i in range(3))}{{animation-delay:-2.6s!important}}") # it opens with the music playing
css.append("@media (prefers-reduced-motion:reduce){*{animation:none!important}.q1,.a1,.one{opacity:1}.lvl{transform:scaleY(.35)}}")
row = "".join(bars)
svg = f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {W} {H}" role="img" aria-label="Music plays, goes quiet while you ask how long is left on your timer and hear the answer, comes back by itself, and skips when you say next song.">
<style>{"".join(css)}</style><defs><clipPath id="c"><rect width="{W}" height="{H}" rx="28"/></clipPath>
<radialGradient id="v" cx=".5" cy="1.15" r=".8"><stop offset="0" stop-color="{VIOLET}" stop-opacity=".8"/><stop offset=".45" stop-color="#231C6E" stop-opacity=".7"/><stop offset="1" stop-color="#000" stop-opacity="0"/></radialGradient>
<radialGradient id="m" cx=".14" cy="-.05" r=".75"><stop offset="0" stop-color="{MAGENTA}" stop-opacity=".85"/><stop offset=".42" stop-color="#6E1A5C" stop-opacity=".7"/><stop offset="1" stop-color="#000" stop-opacity="0"/></radialGradient></defs>
<g clip-path="url(#c)"><rect width="{W}" height="{H}"/><rect width="{W}" height="{H}" fill="url(#v)"/><rect class="talk" width="{W}" height="{H}" fill="url(#m)"/>
<g class="lvl"><g class="one" fill="{LIME}">{row}</g><g class="two" fill="{ICE}">{row}</g></g>{body}</g></svg>'''
(here / "music.svg").write_text(svg); print("music.svg", len(svg) // 1024, "KB")

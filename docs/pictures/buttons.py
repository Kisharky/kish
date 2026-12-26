"""Draws the row of moving buttons at the top of the README (go/*.svg).   python docs/pictures/buttons.py"""
import math, pathlib, runpy
b = runpy.run_path(str(pathlib.Path(__file__).parent / "banner.py"))
words = b["words"]
here = pathlib.Path(__file__).parent / "go"; here.mkdir(exist_ok=True)
MAGENTA, VIOLET, PAPER, LIME, MINT, CORAL, ICE = "#F062C8", "#6B6BFF", "#F5F5F7", "#E9F27C", "#8FD8BE", "#FF6A3D", "#9CC9FF"

def spin(name, steps, seconds, origin="80px 58px", ease="ease-in-out"): return f"@keyframes {name}{{{steps}}}.{name}{{animation:{name} {seconds}s {ease} infinite;transform-origin:{origin}}}"
def button(name, label, color, css, art):
    d, w = words(label, 23, 500)
    (here / f"{name}.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 160 142" role="img" aria-label="{label}"><style>{css}@media (prefers-reduced-motion:reduce){{*{{animation:none!important}}}}</style><defs><radialGradient id="g" cx=".5" cy=".38" r=".62"><stop offset="0" stop-color="{color}" stop-opacity=".5"/><stop offset="1" stop-color="{color}" stop-opacity="0"/></radialGradient></defs>'
        f'<rect x="1.5" y="1.5" width="157" height="139" rx="30" fill="#000"/><rect x="1.5" y="1.5" width="157" height="139" rx="30" fill="url(#g)" stroke="#3A3A42" stroke-width="3"/><g fill="none" stroke="{color}" stroke-width="6" stroke-linecap="round" stroke-linejoin="round">{art}</g><path fill="{PAPER}" transform="translate({80 - w / 2:.1f} 121)" d="{d}"/></svg>')

button("ask", "Try asking", MAGENTA, "@keyframes w{0%,100%{opacity:.15}45%{opacity:1}}.w{animation:w 1.5s linear infinite}",
       f'<path fill="{MAGENTA}" d="M80 32a9 9 0 0 1 9 9v13a9 9 0 0 1-18 0V41a9 9 0 0 1 9-9Z"/><path d="M61 54a19 19 0 0 0 38 0M80 73v10"/><path class="w" d="M50 42q-8 12 0 25M110 42q8 12 0 25"/><path class="w" style="animation-delay:.3s" d="M37 34q-13 20 0 41M123 34q13 20 0 41"/>')
button("setup", "Set it up", LIME, spin("drop", "0%{transform:translateY(-20px);opacity:0}30%,70%{transform:none;opacity:1}100%{transform:translateY(10px);opacity:0}", 2),
       '<rect x="56" y="22" width="48" height="70" rx="11"/><path class="drop" d="M80 36v28M69 55l11 11 11-11"/>')
button("music", "Music", ICE, "@keyframes b{0%{transform:scaleY(1)}100%{transform:scaleY(.25)}}.b{animation:b .7s ease-in-out infinite alternate;transform-origin:0 58px}",
       "".join(f'<path class="b" style="animation-duration:{d}s;animation-delay:-{i * .27:.2f}s" stroke-width="9" d="M{48 + i * 16} {58 - h}v{2 * h}"/>' for i, (h, d) in enumerate(((14, .62), (27, .5), (20, .74), (30, .57), (16, .68)))))
button("watch", "The watch", CORAL, spin("sh", "0%,55%,100%{transform:none}60%,70%,80%{transform:rotate(16deg)}65%,75%,85%{transform:rotate(-16deg)}", 2.6, ease="linear") + "@keyframes tick{to{transform:rotate(360deg)}}.tick{animation:tick 5s linear infinite;transform-origin:80px 58px}",
       '<g class="sh"><path d="M68 34l3-15h18l3 15M68 82l3 15h18l3-15"/><circle cx="80" cy="58" r="25"/><path class="tick" d="M80 58V44"/><path d="M80 58h8"/></g>')
button("hermes", "Hermes", MINT, "@keyframes o{to{transform:rotate(360deg)}}.o{animation:o 4s linear infinite;transform-origin:80px 58px}.p{animation:o 6.5s linear infinite reverse;transform-origin:80px 58px}@keyframes pl{50%{transform:scale(1.2)}}.pl{animation:pl 1.6s ease-in-out infinite;transform-origin:80px 58px}",
       f'<circle class="pl" cx="80" cy="58" r="12" fill="{MINT}"/><circle cx="80" cy="58" r="33" stroke-width="3" opacity=".45"/><g class="o" stroke="none" fill="{MINT}"><circle cx="113" cy="58" r="7"/><circle cx="51.5" cy="41.5" r="5"/></g><g class="p" stroke="none" fill="{PAPER}"><circle cx="80" cy="91" r="5"/></g>')
button("fix", "Fix it", VIOLET, spin("tw", "0%,15%{transform:rotate(0)}40%,60%{transform:rotate(-48deg)}85%,100%{transform:rotate(0)}", 2.4),
       '<path class="tw" d="M101 35a18 18 0 0 0-25 22L54 79a8 8 0 0 0 11 11l22-22a18 18 0 0 0 23-24L99 55l-9-2-2-9Z"/>')
button("private", "Privacy", PAPER, spin("sk", "0%,20%{transform:translateY(-11px)}40%,90%{transform:none}100%{transform:translateY(-11px)}", 2.6),
       f'<path class="sk" d="M66 54V44a14 14 0 0 1 28 0v10"/><rect x="56" y="54" width="48" height="36" rx="9" fill="{PAPER}"/><path stroke="#000" d="M80 67v9"/>')
print(sum(f.stat().st_size for f in here.glob("*.svg")) // 1024, "KB for", len(list(here.glob("*.svg"))), "buttons")

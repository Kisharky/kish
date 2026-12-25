"""Draws get-kish.svg: point a phone's camera at it to download the newest Kish.   pip install segno; python docs/pictures/get_kish.py [owner/repo]"""
import pathlib, sys
import segno
repo = sys.argv[1] if len(sys.argv) > 1 else "Kisharky/kish"
grid = [list(r) for r in segno.make(f"https://github.com/{repo}/releases/latest/download/Kish.apk", error="m").matrix]
n, edge = len(grid), 4
dots = "".join(f"M{x + edge} {y + edge}h1v1h-1z" for y in range(n) for x in range(n) if grid[y][x])
s = n + 2 * edge
(pathlib.Path(__file__).parent / "get-kish.svg").write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {s} {s}" role="img" aria-label="QR code that downloads Kish for the phone"><rect width="{s}" height="{s}" rx="3.2" fill="#FFFFFF"/><path fill="#0A0A0B" shape-rendering="crispEdges" d="{dots}"/></svg>')

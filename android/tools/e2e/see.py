"""Tells watch.sh what is on the simulated watch's screen. Android's own tool takes seconds each time and gives up on a page with a running
timer; uiautomator2 does neither.
see.py serial port"""
import http.server, sys
import uiautomator2

eyes = None

class See(http.server.BaseHTTPRequestHandler):
    def do_GET(self):
        global eyes
        words = b""
        for _ in range(2):
            try:
                eyes = eyes or uiautomator2.connect(sys.argv[1])
                words = eyes.dump_hierarchy().encode(); break
            except Exception as e:
                eyes = None; print(repr(e)[:300], flush=True)
        self.send_response(200); self.send_header("Content-Length", str(len(words))); self.end_headers(); self.wfile.write(words)
    def log_message(self, *a): pass

http.server.HTTPServer(("127.0.0.1", int(sys.argv[2])), See).serve_forever()

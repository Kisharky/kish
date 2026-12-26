"""A pretend Gmail behind Hermes's own connectors, for the tests: which apps are connected, what they can do, and what was really sent. It also
plays the speech-to-text that comes with a Nous account."""
import http.server, json, os, sys
sent = os.path.join(sys.argv[1], "sent.log")
def tool(slug, facet): return {"slug": slug, "name": slug, "description": slug.lower().replace("_", " "), "facet": facet, "hints": [], "categories": [], "noAuth": False, "deprecated": False}
TOOLS = {"gmail": [tool("GMAIL_FETCH_EMAILS", "read"), tool("GMAIL_SEND_EMAIL", "write"), tool("GMAIL_TRASH_THREAD", "destructive"), tool("GMAIL_WINK", "unclassified")]}
FIELDS = {"type": "object", "properties": {"recipient_email": {"type": "string"}, "body": {"type": "string"}}}
class H(http.server.BaseHTTPRequestHandler):
    def log_message(s, *a): pass
    def out(s, d, code=200):
        b = json.dumps(d).encode(); s.send_response(code); s.send_header("content-type", "application/json"); s.send_header("content-length", str(len(b))); s.end_headers(); s.wfile.write(b)
    def do_GET(s):
        p = s.path.split("?")[0]
        if p.endswith("/tools"):
            app = p.split("/")[-2]
            return s.out({"connector": app, "toolkitVersion": "1", "etag": "e", "tools": TOOLS[app]}) if app in TOOLS else s.out({"error": {"code": "connector_not_found", "message": "no"}}, 404)
        if p == "/v1/connectors": return s.out({"items": [{"connector": "gmail", "enabled": True, "connected": True, "connectionStatus": "active"}, {"connector": "googlecalendar", "enabled": True, "connected": False, "connectionStatus": "expired"}]})
        s.out({"accounts": [], "connectors": []})
    def do_POST(s):
        if s.path.endswith("/audio/transcriptions"): # any sound says the same, as long as it really is a sound file
            b = s.rfile.read(int(s.headers["content-length"]))
            return s.out({"text": "So the stocktake is on Friday at nine. Please count aisle four by Thursday."}) if b"ftyp" in b or b"RIFF" in b else s.out({"error": {"message": "Invalid file format."}}, 400)
        b = json.loads(s.rfile.read(int(s.headers.get("content-length") or 0)) or "{}")
        if s.path.endswith("/execute"):
            c = b.get("call") or b["tools"][0]; open(sent, "a").write(json.dumps(c) + "\n")
            return s.out({"result": {"connector": c["connector"], "tool": c["tool"], "data": {"ok": True, "tool": c["tool"]}}})
        if s.path.endswith("/schemas"): return s.out({"schemas": {t: {"connector": "gmail", "tool": t, "description": t, "inputSchema": FIELDS} for t in b["tools"]}})
        if s.path.endswith("/search"): return s.out({"results": [], "schemas": {}, "connections": []})
        s.out({"error": {"code": "NOT_FOUND", "message": "not here"}}, 404)
http.server.ThreadingHTTPServer(("127.0.0.1", 9556), H).serve_forever()

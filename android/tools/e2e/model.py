"""The stand-in AI model. CALL name {arguments} in the user's words makes it use that tool once and then say what came back."""
import json, http.server, re
class H(http.server.BaseHTTPRequestHandler):
    def log_message(s, *a): pass
    def do_GET(s): s.out({"data": [{"id": "stub", "context_length": 128000}]})
    def do_POST(s):
        b = json.loads(s.rfile.read(int(s.headers["content-length"])))
        last = b["messages"][-1]; u = [m for m in b["messages"] if m["role"] == "user"][-1]["content"]
        open("seen.log", "a").write(json.dumps({"n": len([m for m in b["messages"] if m["role"] != "system"]), "model": b.get("model"), "tools": [t["function"]["name"] for t in b.get("tools", [])], "user": str(u)[:900], "kinds": [p.get("type") for p in u] if isinstance(u, list) else "text"}) + "\n")
        d = {"role": "assistant", "content": "Stub answer from Hermes."}; end = "stop"
        m = re.search(r"CALL (\w+) (\{.*\})", str(u), re.S)
        if last["role"] == "tool": d["content"] = "It said: " + str(last["content"])[:400]
        elif m: d = {"role": "assistant", "content": None, "tool_calls": [{"index": 0, "id": "call_1", "type": "function", "function": {"name": m[1], "arguments": m[2]}}]}; end = "tool_calls"
        if b.get("stream"):
            s.send_response(200); s.send_header("content-type", "text/event-stream"); s.end_headers()
            for part, reason in ((d, None), ({}, end)): s.wfile.write(("data: " + json.dumps({"id": "x", "object": "chat.completion.chunk", "model": "stub", "choices": [{"index": 0, "delta": part, "finish_reason": reason}]}) + "\n\n").encode())
            s.wfile.write(b"data: [DONE]\n\n")
        else: s.out({"id": "x", "object": "chat.completion", "model": "stub", "choices": [{"index": 0, "message": d, "finish_reason": end}], "usage": {"prompt_tokens": 1, "completion_tokens": 1, "total_tokens": 2}})
    def out(s, d):
        b = json.dumps(d).encode(); s.send_response(200); s.send_header("content-type", "application/json"); s.send_header("content-length", str(len(b))); s.end_headers(); s.wfile.write(b)
http.server.ThreadingHTTPServer(("127.0.0.1", 9555), H).serve_forever()

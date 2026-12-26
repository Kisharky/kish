"""Everything Kish talks to, in miniature, for taps.py: Hermes with its sign-in page and the apps connected in it, Spotify with its consent
page, a TV that shows a pairing code, a Windows laptop, a light and Home Assistant. They run on this computer; the emulator reaches them at 10.0.2.2."""
import asyncio, base64, hashlib, hmac, json, os, secrets, socket, subprocess, threading, time
from urllib.parse import parse_qs, urlencode
from aiohttp import web
from aiortc import RTCConfiguration, RTCPeerConnection, RTCSessionDescription
from aiortc.mediastreams import AudioStreamTrack
from OpenSSL import SSL

log = []          # (time, what), everything the apps asked for
def note(*what): log.append((time.time(), " ".join(map(str, what)))); print("stand-in:", *what, flush=True)
def seen(text, since=0): return any(text in w and t >= since for t, w in log)

PAGE = "<!doctype html><meta name=viewport content='width=device-width'><body style='font:28px sans-serif;padding:40px'><h1>{0}</h1><p><a href='{1}'>{2}</a></p><p><a href='{3}'>Refuse</a></p>"

# ---------- Hermes ----------

memories = {f"memory:{i}": t for i, t in enumerate(["Likes strong filter coffee", "Plays cricket on weekends", "The user lives in Melbourne", "Learning chess openings",
                                                     "Drives a hatchback", "Prefers short answers", "Mother speaks Kannada"])}
chats, asked, photos = [], [], []
kinds = {}        # each chat's tools
refuse_calls = False
line = None       # the open call: (data channel, replies)
released = []

async def signin(request):
    q = request.query
    back = q["redirect_uri"]
    note("sign-in page")
    return web.Response(content_type="text/html", text=PAGE.format("Stand-in Hermes", back + "?" + urlencode({"code": "hermes-code", "state": q["state"]}), "Sign in now", back + "?" + urlencode({"error": "access_denied", "state": q["state"]})))

async def token(request):
    b = await request.json()
    note("hermes token", b.get("code") or "refresh")
    return web.json_response({"access_token": "a", "refresh_token": "r", "expires_at": int(time.time()) + 86400, "provider": "standin"})

async def graph(request):
    return web.json_response({"nodes": [{"id": i, "kind": "memory"} for i in memories], "memory": [{"title": m[:20], "body": m} for m in memories.values()]})

async def node(request):
    b = await request.json()
    note("memory", request.method, b["id"], b.get("content", ""))
    if request.method == "DELETE": memories.pop(b["id"], None)
    else: memories[b["id"]] = b["content"]
    return web.json_response({"ok": True})

async def options(request):
    return web.json_response({"providers": [{"slug": "openai", "name": "OpenAI", "models": [f"openai/gpt-6.{i}" for i in range(12)]}, {"slug": "nous", "name": "Nous", "models": [{"id": "hermes-5"}, {"id": "hermes-5-mini"}]}]})

# ---------- the user's apps in Hermes ----------

connected = [("gmail", True), ("googlecalendar", True)]
config = {}                # what Kish put in Hermes's settings
done_in_apps = []          # what really happened in an app
in_apps, elsewhere = [], [] # what was asked in the apps' chat, and in all others
waiting = {}               # prompt id -> what is done after a yes
def app_turn(q):
    """What the apps' chat does with a question: (answer, None), or (answer after a yes, the action that waits)."""
    if "Good morning" in q: return "The dentist is at 3 pm, and Dana wants to know if Friday works.", None
    if "Priya" in q or "Do it again with this change" in q: return "Sent to Priya.", ("connectors__gmail__SEND_EMAIL", {"recipient_email": "priya@example.com", "subject": "Late", "body": "I'm running " + ("ten minutes late." if "change" in q else "late.")})
    if "delete" in q.lower() or "cancel" in q.lower(): return "The dentist is off your calendar.", ("connectors__googlecalendar__DELETE_EVENT", {"calendar_id": "primary", "event_id": "ev77dentist"})
    if "The notes they mean are these" in q: return "The notes are in a new Google Doc.", None
    if "Kish stocktake" in q: return "Added the rows to Kish stocktake.", ("connectors__googlesheets__VALUES_APPEND", {"spreadsheetId": "sheet12345", "values": json.loads(q.split("plain text and numbers: ")[1].split("]].")[0] + "]]")})
    if "Dana" in q: return "Dana asks if Friday works.", None
    return "You have the dentist at 3 pm.", None

async def settings(request):
    if request.method == "PUT":
        b = await request.json(); config.setdefault("approvals", {}).setdefault("tools", {}).update(b["config"]["approvals"]["tools"]); note("settings changed")
        return web.json_response({"ok": True})
    return web.json_response(config)

def answer(q):
    if "Save this to your memory" in q:
        memories[f"memory:{len(memories) + 50}"] = q.split("tool: ")[-1].strip(); return "Saved."
    if "vegetarian" in q: return "Yes, that's vegetarian." if "The attached photo" in q else "PHOTO"
    if "Remind me to stretch" in q: return f"Okay.\nREMIND: {time.strftime('%Y-%m-%d %H:%M', time.localtime(time.time() + 3600))} | stretch"
    if "send a text message" in q or "Rewrite this text" in q: return '{"to": "Amma", "text": "I will be late."}'
    if "They want music" in q: return "PLAY: Kesariya - Pritam | Naatu Naatu - Rahul Sipligunj"
    if "Stocktake. Count" in q: return 'Sure: {"items": [{"what": "Cable ties 200 mm", "count": 12, "code": "CT-200"}], "unsure": ""}'
    if "took this photo for their notes" in q: return "A whiteboard: aisle 4, 120 boxes."
    if "These are notes of a conversation" in q: return 'Here: {"title": "Friday stocktake", "summary": "The stocktake is on Friday at nine.", "tasks": ["Count aisle four by Thursday"], "facts": ["Friday, 9 am"], "unclear": ""}'
    if "You whisper hints into the user's ear" in q: return "Aisle four is yours, by Thursday."
    if q.startswith("[From") is False and "[Just said:]" in q: return "-"
    if "keeps this as an approved sample" in q: return "A navy polo shirt with a white collar and a small chest print."
    if "two pictures side by side" in q: return '{"same": false, "says": "The chest print sits lower than on the sample.", "differences": ["Chest print about a hand lower, fairly sure"], "by_hand": ["Chest width", "Sleeve length"]}'
    if "Answer only from these notes" in q: return "In Friday stocktake, today: it starts at nine."
    if "The user says good night" in q: return "Today was about the stocktake. Sleep well!"
    if "asked to be roasted" in q: return "That shirt has been to more meetings than you."
    if "what the user has: a fridge" in q: return "Eggs, spinach and rice: make egg fried rice. Do you want it step by step?"
    if "Their morning brief, spoken" in q: return "Good morning! 24 degrees and sunny."
    if "anything new from Dana" in q: return "APPS"
    if "Automatic note" in q: return "Keys on the kitchen table."
    if "hearing Rajkumar tonight" in q: return "Sure.\nPLAY: Rajkumar"
    if "skip the song for me" in q: return "Sure.\nMUSIC: next"
    return f"Stand-in answer {len(asked)}."

replying = set()
async def slowly(q):
    if "to be done in the background" not in q: return answer(q)
    await asyncio.sleep(40); return "Two suppliers look good.\n\nTiruppur Knits: from 300 pieces, answers within a day.\nSource: their own site."

heard = [] # the recordings that were to be written down
async def transcribe(request):
    b = await request.json(); heard.append(base64.b64decode(b["data_url"].split(",", 1)[1])); note("written down", b["mime_type"], len(heard[-1]))
    return web.json_response({"ok": True, "transcript": "So the stocktake is on Friday at nine. Please count aisle four by Thursday.", "provider": "standin"})

async def chat(request):
    ws = web.WebSocketResponse(max_msg_size=0); await ws.prepare(request)
    async for m in ws:
        q = json.loads(m.data); p = q.get("params", {}); r = {}
        async def tell(kind, payload, **more): await ws.send_str(json.dumps({"jsonrpc": "2.0", "method": "event", "params": {"type": kind, **more, "payload": payload}}))
        if q["method"] in ("session.create", "session.resume"):
            id = p.get("session_id") or p.get("title") or f"h{len(chats)}"; kinds.setdefault(id, p.get("toolsets") or ["web", "memory", "session_search"])
            chats.append(q["method"]); r = {"session_id": id, "info": {"launch_request": {"toolsets": kinds[id]}}, "revision": 1, "execution_generation": 1}
        if q["method"] == "connectors.list": r = {"available": True, "connectors": [{"connector": c, "enabled": True, "connected": on, "connection_status": "active" if on else "expired"} for c, on in connected]}
        if q["method"] == "connectors.tools": r = {"tools": [{"slug": f"{p['slug'].upper()}_LOOK", "facet": "read"}, {"slug": f"{p['slug'].upper()}_WINK", "facet": "write"}]}
        if q["method"] == "approval.respond":
            await ws.send_str(json.dumps({"jsonrpc": "2.0", "id": q["id"], "result": {"status": "resolved", "prompt_id": p["prompt_id"]}}))
            who, what, then = waiting.pop(p["prompt_id"])
            if p["choice"] == "once": done_in_apps.append(what); note("app did", json.dumps(what))
            await tell("message.complete", {"text": then if p["choice"] == "once" else "Okay, not done."}, admission_id=who); continue
        if q["method"] == "prompt.submit" and "connections" in kinds.get(p["session_id"], []):
            text = p.get("api_text") or p["text"]; in_apps.append(text); who = f"a{len(in_apps)}-apps"; note("asked in the apps", p["text"][:90])
            await ws.send_str(json.dumps({"jsonrpc": "2.0", "id": q["id"], "result": {"admission_id": who}}))
            said, what = app_turn(text.split("]\n\n")[-1] if "Kish stocktake" not in text else text)
            await tell("tool.complete", {"result": json.dumps({"items": [{"id": "ev77dentist", "summary": "Dentist", "start": {"dateTime": "2026-12-28T15:00:00"}}, {"id": "sheet12345", "name": "Kish stocktake"}]})}, admission_id=who)
            if what is None: await tell("message.complete", {"text": said}, admission_id=who); continue
            await tell("tool.start", {"name": "tool_call", "args": {"calls": [{"name": what[0], "arguments": what[1]}]}}, admission_id=who)
            waiting[f"p{len(in_apps)}"] = (who, what, said)
            await tell("approval.request", {"kind": "approval", "prompt_id": f"p{len(in_apps)}", "execution_generation": 1, "command": f"{what[0]} {json.dumps(what[1])}", "choices": ["once", "deny"]}, admission_id=who); continue
        if q["method"] == "image.attach_bytes": photos.append(base64.b64decode(p["content_base64"])); r = {"path": "/tmp/p.jpg", "mime": "image/jpeg"}
        if q["method"] == "prompt.submit":
            text = p.get("api_text") or p["text"]; asked.append(text); elsewhere.append(text + str(p.get("voice_context"))); r = {"admission_id": f"a{len(asked)}"}
            note("asked", p["text"][:90].replace("\n", " "), json.dumps(p.get("model_override", {})))
        await ws.send_str(json.dumps({"jsonrpc": "2.0", "id": q["id"], "result": r}))
        if "admission_id" in r:
            async def reply(r=r, q=asked[-1]): # on the side, so that the line stays alive meanwhile
                try: await ws.send_str(json.dumps({"jsonrpc": "2.0", "method": "event", "params": {"type": "message.complete", **r, "payload": {"text": await slowly(q)}}}))
                except Exception as e: note("the phone hung up first", repr(e))
            replying.add(t := asyncio.create_task(reply())); t.add_done_callback(replying.discard)
    return ws

async def session(request):
    global line
    body = await request.json()
    if refuse_calls: note("call refused"); return web.json_response({"detail": {"message": "The voice line is full right now."}}, status=503)
    pc = RTCPeerConnection(RTCConfiguration(iceServers=[])); pc.addTrack(AudioStreamTrack())
    async def drain(t):
        try:
            while True: await t.recv()
        except Exception: pass
    pc.on("track", lambda t: asyncio.ensure_future(drain(t)))
    @pc.on("datachannel")
    def on_channel(ch):
        global line
        replies = asyncio.Queue(); ch.on("message", lambda m: replies.put_nowait(json.loads(m))); line = (ch, replies)
    await pc.setRemoteDescription(RTCSessionDescription(body["sdp"], "offer")); await pc.setLocalDescription(await pc.createAnswer())
    note("call opened")
    return web.json_response({"ok": True, "transport": {"sdp": pc.localDescription.sdp}, "protocol": "frameless_bidi", "greeting": "", "release_id": f"call-{len(released) + 1}"})

async def release(request): released.append(1); note("call released"); return web.json_response({"ok": True})

turn = 0
async def say(text):
    """Speaks [text] into the open call the way the voice line reports it, and returns what Kish answers."""
    global turn
    turn += 1
    ch, replies = line
    while not replies.empty(): replies.get_nowait()
    ch.send(json.dumps({"type": "input_transcript.added", "item": {"text": text}}))
    ch.send(json.dumps({"type": "delegation.created", "item": {"type": "delegation", "target": "client", "id": f"t{turn}"}}))
    said, end = "", time.time() + 60
    while time.time() < end:
        try: m = await asyncio.wait_for(replies.get(), 2 if said else 60)
        except asyncio.TimeoutError: break
        if m.get("delegation_item_id") == f"t{turn}": said += m["content"][0]["text"]
    if ch.readyState == "open": ch.send(json.dumps({"type": "output_transcript.added", "item": {"text": said}}))
    note("call:", text, "->", said)
    return said

# ---------- Spotify ----------

challenge = ""
def song(id, name, *by): return {"uri": f"spotify:track:{id}", "name": name, "artists": [{"name": b} for b in by], "album": {"uri": "spotify:album:b"}}
KESARIYA, NAATU = song("k", "Kesariya", "Pritam", "Arijit Singh"), song("n", "Naatu Naatu", "Rahul Sipligunj")

async def consent(request):
    global challenge
    q = request.query; challenge = q["code_challenge"]; back = q["redirect_uri"]
    note("spotify consent", q["client_id"], back)
    if back.split("//")[1].split(":")[0] != "127.0.0.1" or not back.endswith("/spotify/callback"): return web.Response(text="INVALID_CLIENT: Invalid redirect URI", status=400)
    return web.Response(content_type="text/html", text=PAGE.format("Stand-in Spotify", back + "?" + urlencode({"code": "sp-code", "state": q["state"]}), "Agree now", back + "?" + urlencode({"error": "access_denied", "state": q["state"]})))

async def spotify_token(request):
    f = {k: v[0] for k, v in parse_qs((await request.read()).decode()).items()}
    ok = f.get("code") == "sp-code" and base64.urlsafe_b64encode(hashlib.sha256(f.get("code_verifier", "").encode()).digest()).decode().rstrip("=") == challenge
    note("spotify token", ok)
    return web.json_response({"access_token": "sp", "refresh_token": "spr", "expires_in": 3600}) if ok else web.json_response({"error": "invalid_grant", "error_description": "wrong code"}, status=400)

async def music(request):
    q, body = request.query, json.loads(await request.text() or "{}")
    if request.headers.get("authorization") != "Bearer sp": return web.json_response({"error": {"status": 401, "message": "no"}}, status=401)
    note("spotify", request.method, request.path, q.get("uri") or q.get("uris") or q.get("q") or q.get("state") or "", body.get("context_uri", ""), body.get("offset", {}).get("uri", ""))
    if request.path == "/v1/search":
        lists = [{"uri": "spotify:playlist:l", "name": "Lofi Beats"}] if "lofi" in q["q"].lower() else [None]
        return web.json_response({"tracks": {"items": [NAATU if "naatu" in q["q"].lower() else KESARIYA]}, "artists": {"items": []}, "playlists": {"items": lists}, "albums": {"items": []}})
    if request.path == "/v1/me/player/devices": return web.json_response({"devices": [{"id": "phone", "name": "A phone", "type": "Smartphone", "is_active": True, "is_restricted": False}]})
    if request.path == "/v1/me/player" and request.method == "GET": return web.json_response({"item": KESARIYA, "is_playing": True, "timestamp": 0})
    if request.path == "/v1/me/player/play" and not body: return web.json_response({"error": {"status": 403, "message": "Player command failed: Restriction violated", "reason": "UNKNOWN"}}, status=403)
    if request.path == "/v1/me/tracks": return web.json_response({"items": [{"track": NAATU}]})
    if request.path == "/v1/me/playlists": return web.json_response({"items": [{"uri": "spotify:playlist:g", "name": "Gym"}]} if request.method == "GET" else {"uri": "spotify:playlist:p", "name": body["name"]})
    return web.Response(status=204)

# ---------- a Google TV ----------

tv_code = None
def varint(n):
    out = b""
    while True:
        b, n = n & 127, n >> 7
        out += bytes([b | 128 if n else b])
        if not n: return out
def field(num, v):
    if isinstance(v, int): return varint(num << 3) + varint(v)
    v = v.encode() if isinstance(v, str) else v
    return varint(num << 3 | 2) + varint(len(v)) + v
def fields(data):
    out, i = [], 0
    def number():
        nonlocal i
        n = shift = 0
        while True:
            b = data[i]; i += 1; n |= (b & 127) << shift; shift += 7
            if not b & 128: return n
    while i < len(data):
        key = number()
        if key & 7 == 0: out.append((key >> 3, number()))
        else: n = number(); out.append((key >> 3, data[i:i + n])); i += n
    return out
def tv_read(c):
    n = shift = 0
    while True:
        b = c.recv(1)[0]; n |= (b & 127) << shift; shift += 7
        if not b & 128: break
    data = b""
    while len(data) < n: data += c.recv(n - len(data))
    return fields(data)
def tv_send(c, m): c.sendall(varint(len(m)) + m)

def tv_pairing(c):
    global tv_code
    reply = lambda num, body=b"": tv_send(c, field(1, 2) + field(2, 200) + field(num, body))
    assert tv_read(c)[-1][0] == 10; reply(11)
    assert tv_read(c)[-1][0] == 20; reply(20)
    assert tv_read(c)[-1][0] == 30; reply(31)
    mod = lambda cert: (lambda n: n.to_bytes((n.bit_length() + 7) // 8, "big"))(cert.get_pubkey().to_cryptography_key().public_numbers().n)
    nonce = secrets.token_bytes(2)
    secret = hashlib.sha256(mod(c.get_peer_certificate()) + b"\1\0\1" + mod(c.get_certificate()) + b"\1\0\1" + nonce).digest()
    tv_code = f"{secret[0]:02X}{nonce.hex().upper()}"; note("tv shows a code")
    got = tv_read(c)[-1]
    ok = got[0] == 40 and dict(fields(got[1]))[1] == secret
    note("tv paired", ok)
    if ok: reply(41, field(1, secret))
    else: tv_send(c, field(1, 2) + field(2, 402))

def tv_remote(c):
    tv_send(c, field(1, field(1, 622) + field(2, field(1, "Stand-in TV"))))
    while True:
        for num, v in tv_read(c):
            if num == 1: tv_send(c, field(2, field(1, 622)))
            if num == 2: tv_send(c, field(40, field(1, 1))); tv_send(c, field(8, field(1, 7)))
            if num == 9: note("tv ping answered")
            if num == 10: note("tv key", dict(fields(v))[1])
            if num == 90: note("tv link", dict(fields(v))[1].decode())

def tls(port, serve, keys):
    ctx = SSL.Context(SSL.TLS_SERVER_METHOD); ctx.use_privatekey_file(keys + ".key"); ctx.use_certificate_file(keys + ".crt")
    ctx.set_verify(SSL.VERIFY_PEER | SSL.VERIFY_FAIL_IF_NO_PEER_CERT, lambda *a: True)
    s = socket.create_server(("0.0.0.0", port))
    def one(raw):
        c = SSL.Connection(ctx, raw); c.set_accept_state()
        try: c.do_handshake(); serve(c)
        except Exception as e: note("tv connection over:", port, type(e).__name__)
        finally: raw.close()
    while True: threading.Thread(target=one, args=(s.accept()[0],), daemon=True).start()

# ---------- Kish for PC ----------

PC_CODE = "ABCDEFGHJKLMNPQR"
def laptop():
    s = socket.create_server(("0.0.0.0", 8795))
    sign = lambda t: hmac.new(PC_CODE.encode(), t.encode(), hashlib.sha256).hexdigest()
    while True:
        c, _ = s.accept(); c.settimeout(10)
        f = c.makefile("rw", newline="\n")
        try:
            ch = secrets.token_hex(16); f.write(f"KISH {ch}\n"); f.flush()
            sig, _, body = f.readline().rstrip("\n").partition(" ")
            if sig == sign(ch + body):
                note("pc", body); a = json.dumps({"name": "TEST-PC", "screens": 2}); f.write(f"{sign('reply' + ch + a)} {a}\n"); f.flush()
            else: note("pc: wrong code")
        except Exception as e: note("pc:", type(e).__name__)
        finally: f.close(); c.close() # both, or the phone keeps waiting

# ---------- a WiZ light, and Home Assistant ----------

def light():
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.bind(("0.0.0.0", 38899))
    while True:
        b, a = s.recvfrom(2000); o = json.loads(b)
        if o["method"] != "getPilot": note("light", json.dumps(o["params"]))
        s.sendto(json.dumps({"method": o["method"], "env": "pro", "result": {"mac": "a8bb50aabbcc", "state": True} if o["method"] == "getPilot" else {"success": True}}).encode(), a)

async def home(request):
    if request.headers.get("authorization") != "Bearer home-token": return web.json_response({"message": "no"}, status=401)
    if request.method == "GET": return web.json_response([{"entity_id": "switch.coffee", "state": "off", "attributes": {"friendly_name": "Coffee machine"}}, {"entity_id": "sensor.x", "state": "1"}])
    note("home", request.path, await request.text()); return web.json_response([])

# ----------

loop = asyncio.new_event_loop()
def start(folder):
    keys = os.path.join(folder, "tv")
    subprocess.run(["openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-keyout", keys + ".key", "-out", keys + ".crt", "-days", "30", "-subj", "/CN=tv"], check=True, capture_output=True)
    for f, a in ((tls, (6467, tv_pairing, keys)), (tls, (6466, tv_remote, keys)), (laptop, ()), (light, ())): threading.Thread(target=f, args=a, daemon=True).start()
    ok = lambda o: (lambda r: _json(o))
    async def _json(o): return web.json_response(o)
    async def up():
        app = web.Application(client_max_size=60_000_000)
        app.add_routes([web.get("/api/status", ok({"ok": True})), web.get("/auth/native/authorize", signin), web.post("/auth/native/token", token), web.post("/auth/native/refresh", token),
            web.post("/api/auth/ws-ticket", ok({"ticket": "t"})), web.get("/api/ws", chat), web.get("/api/learning/graph", graph), web.route("*", "/api/learning/node", node),
            web.get("/api/audio/voice-live/status", ok({"engines": {"gpt-live": {"available": True, "model": "gpt-live-1"}}})), web.get("/api/model/info", ok({"model": "openai/gpt-6.2-sol", "provider": "nous"})),
            web.get("/api/model/options", options), web.post("/api/audio/voice-live/session", session), web.post("/api/audio/voice-live/release", release), web.post("/api/audio/transcribe", transcribe),
            web.route("*", "/api/config", settings), web.get("/api/states", home), web.post("/api/services/{rest:.*}", home),
            web.get("/authorize", consent), web.post("/api/token", spotify_token), web.route("*", "/v1/{rest:.*}", music)])
        run = web.AppRunner(app); await run.setup(); await web.TCPSite(run, "0.0.0.0", 9130).start(); note("up")
    def forever(): asyncio.set_event_loop(loop); loop.run_until_complete(up()); loop.run_forever()
    threading.Thread(target=forever, daemon=True).start(); time.sleep(1)
def call(text): return asyncio.run_coroutine_threadsafe(say(text), loop).result(90)

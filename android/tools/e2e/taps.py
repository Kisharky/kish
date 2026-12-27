"""Presses every button of Kish on a simulated phone, one after the other, and checks that each does what it says. Signs in to Hermes and to
Spotify through the phone's own browser, pairs a TV and a laptop, and checks that music really pauses, skips and makes way for a call.
At the end it goes through every page once more and reports any button it never pressed.
Usage: taps.py out kish.apk   (stand-ins for the outside world are in standins.py)"""
import hashlib, json, os, re, socket, struct, subprocess, sys, threading, time, traceback, zipfile, io
import xml.etree.ElementTree as ET
import standins as S

out, apk = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
PKG, HOST = "app.hermesglasses", "http://10.0.2.2:9130"
results, pressed = [], set()

# ---------- the phone ----------

ONLY = (re.findall(r"taps: ([a-z_ ]+)", os.environ.get("STEPS", "")) or [""])[0].split() # "taps: notes quality" in a commit's message on "try": only the first run and those steps
def adb(*a, timeout=90, raw=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=timeout).stdout
    return r if raw else r.decode("utf8", "replace")
def sh(cmd, timeout=90): return adb("shell", cmd, timeout=timeout)
def shot(name): open(f"{out}/t-{re.sub('[^a-z0-9]+', '-', name.lower())[:60]}.png", "wb").write(adb("exec-out", "screencap", "-p", raw=True))
def logs(): return adb("logcat", "-d", "-s", "HermesGlasses:I").splitlines()
def mark(): return len(logs())
def logged(what, since, secs=15):
    end = time.time() + secs
    while True:
        if any(re.search(what, l) for l in logs()[since:]): return True
        if time.time() > end: return False
        time.sleep(0.7)
def phase(): return next((l.split("phase: ")[1].strip() for l in reversed(logs()) if "phase: " in l), "Off")
def reaches(p, secs=30):
    end = time.time() + secs
    while phase() not in p.split("|"):
        if time.time() > end: return False
        time.sleep(0.7)
    return True
def pref(name):
    x = sh(f"run-as {PKG} cat shared_prefs/settings.xml")
    m = re.search(rf'name="{name}"(?: value="([^"]*)"|>([^<]*)<)', x)
    return (m[1] or m[2] or "") if m else ""
def front(): return "".join(re.findall(r"(?:topResumedActivity|mResumedActivity|ResumedActivity)[^\n]*", sh("dumpsys activity activities"))[:1])
def in_kish(): return PKG in front()
def start(*extra): sh(f"am start -W -n {PKG}/.MainActivity " + " ".join(extra)); time.sleep(1.5)

class Node:
    def __init__(s, e):
        s.text, s.desc, s.inner = e.get("text") or "", e.get("content-desc") or "", [] # inner: the words inside a button
        s.label = " ".join((s.text or s.desc).split())
        s.x1, s.y1, s.x2, s.y2 = map(int, re.findall(r"-?\d+", e.get("bounds")))
        s.cx, s.cy = (s.x1 + s.x2) // 2, (s.y1 + s.y2) // 2
        s.click, s.check, s.on, s.enabled, s.edit = (e.get("clickable") == "true", e.get("checkable") == "true", e.get("checked") == "true", e.get("enabled") == "true", "EditText" in (e.get("class") or ""))
        s.focus, s.keyboard, s.button = e.get("focused") == "true", "inputmethod" in (e.get("package") or ""), None # button: the one these words are in
    def names(s): return [x.lower() for x in (s.label, *s.inner, *(s.button.names() if s.button else ())) if x]

eyes, keys = None, None # keys: where the phone's keyboard begins, while it's on the screen
def picture():
    """What's on the screen, as Android describes it. Android's own tool takes seconds each time, uiautomator2 a fraction of one."""
    global eyes
    try:
        if eyes is None:
            import uiautomator2; eyes = uiautomator2.connect()
        return eyes.dump_hierarchy()
    except Exception as e:
        print("reading the screen the slow way:", repr(e)[:200], flush=True); eyes = None
        sh("rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml >/dev/null 2>&1")
        return adb("exec-out", "cat", "/sdcard/u.xml")

def screen():
    global keys
    for _ in range(6):
        x = picture()
        if x.startswith("<?xml"):
            try: root = ET.fromstring(x.encode())
            except ET.ParseError: continue
            nodes = []
            def walk(e, button):
                n = Node(e) if e.tag == "node" else None
                if n:
                    if n.click or n.check: button = n
                    elif button:
                        n.enabled, n.button = button.enabled, button # words inside a greyed-out button
                        if n.label: button.inner.append(n.label)
                    nodes.append(n)
                for c in e: walk(c, button)
            walk(root, None)
            keys = min((n.y1 for n in nodes if n.keyboard and n.y2 > n.y1), default=None)
            return [n for n in nodes if not n.keyboard]
        time.sleep(0.7)
    raise Exception("the screen couldn't be read")

def match(label, n): # "Save" is exactly that; "Paired with*" is how it begins; "/.../" is a pattern
    if label.startswith("/"): return re.search(label.strip("/"), n.label, re.I) is not None
    want, have = label.lower(), n.label.lower()
    return have.startswith(want[:-1]) if want.endswith("*") else have == want or (n.desc and n.desc.lower() == want)
def find(label, nodes=None, nth=0):
    all = [n for n in (nodes or screen()) if match(label, n)]
    all.sort(key=lambda n: (not (n.click or n.check), n.y1))
    return all[nth] if len(all) > nth else None
def sees(label, secs=10):
    end = time.time() + secs
    while True:
        n = find(label)
        if n or time.time() > end: return n
        time.sleep(0.5)

TOP, LOW = 130, 2040 # what isn't under the clock or the tab bar
def low(): return min(LOW, keys - 10) if keys else LOW
def trace(*what): # on a partial run: every touch, with the time, next to the app's own log
    if ONLY: print(time.strftime("%H:%M:%S", time.gmtime()) + f".{int(time.time() * 1000) % 1000:03d}", *what, flush=True)
def swipe(y1, y2, ms=450, x=540): trace("swipe", y1, y2); sh(f"input swipe {x} {y1} {x} {y2} {ms}"); time.sleep(0.4)
def places(): return [(n.label, n.y1) for n in screen()]
def scroll(y1, y2, ms=450, x=540):
    """Scrolls, and says whether anything moved. What Android tells about the screen can be a moment old, so it looks again before saying no."""
    before = places()
    for _ in range(2):
        swipe(y1, y2, ms, x)
        for _ in range(3):
            if places() != before: return True
            time.sleep(0.4)
    return False
def to_top():
    # Along the edge, where there's nothing to press: a slow machine sometimes sends no way in between, and that counts as a tap where it began.
    for _ in range(4): swipe(700, 1900, 200, EDGE)
    still = 0
    for _ in range(30):
        still = 0 if scroll(700, 1900, 200, EDGE) else still + 1
        if still == 2: break # one flick can get lost on a slow machine
EDGE = 1056
def look(label, nth=0):
    """Scrolls until it's in clear view."""
    for go in range(2):
        for _ in range(45): # Devices is a long page
            n = find(label, screen(), nth); end = low()
            if n and TOP < n.cy < end: return n
            if n and n.cy >= end: moved = scroll(end - 240, end - 640)
            elif n and n.cy <= TOP: moved = scroll(end - 640, end - 240)
            else: moved = scroll(end - 240, end - 940)
            if not moved:
                n = find(label, screen(), nth)
                if n: return n # nothing more to scroll: a first-run page, which has no tab bar
                break
        to_top()
    raise Exception(f'no "{label}" on this page')
def has(label):
    try: return look(label)
    except Exception: return None
def wait_look(label, secs):
    end = time.time() + secs
    while True:
        try: return look(label)
        except Exception:
            if time.time() > end: return None
def touch(n): trace("touch", n.cx, n.cy, n.names()[:2]); sh(f"input tap {n.cx} {n.cy}"); time.sleep(0.6)
def tap(label, nth=0):
    n = look(label, nth); typing = keys
    if not n.enabled: raise Exception(f'"{label}" is greyed out')
    pressed.update(n.names()); touch(n)
    if typing and in_kish() and keyboard(): stays.append(label)
    return n
spots = {}
def guide(name, what):
    """A picture for the setup guide on the repository's front page, and where in it the button is. docs/pictures/setup.py makes them ready."""
    n = look(what) if isinstance(what, str) else what; n = n.button or n
    shot("guide " + name); spots[name] = [n.x1, n.y1, n.x2, n.y2]; open(f"{out}/guide.json", "w").write(json.dumps(spots))
def switch(label):
    """The switch in the same row as [label], away from the tab bar: in a tall row it's a good deal lower than the words."""
    row = look(label)
    if row.cy > 1500 and scroll(1500, 1000): row = look(label)
    near = [n for n in screen() if n.check]
    if not near: raise Exception(f'no switch by "{label}"')
    s = min(near, key=lambda n: abs(n.cy - row.cy)); pressed.add("switch: " + label.lower()); return s
hidden, lost, stays, silent, wrong = [], [], [], [], [] # what went wrong with the keyboard, for the end
def keyboard():
    """Where the phone's keyboard begins, if it's on the screen."""
    screen()
    if keys: return keys
    m = re.search(r"ype=ime[^\n]{0,40}rame=\[\d+,(\d+)\]\[\d+,(\d+)\][^\n]{0,40}isible=true", sh("dumpsys window displays"))
    return int(m[1]) if m and int(m[2]) > int(m[1]) else None
def typing_in(): return next((x for x in screen() if x.edit and x.focus), None)
def field(label, text):
    """Types into the field whose name or example is [label], with the phone's own keyboard on the screen, and leaves it there as people do."""
    n = look(label); edits = [e for e in screen() if e.edit]
    e = min(edits, key=lambda e: abs(e.cy - n.cy)) if edits else n
    touch(e)
    for _ in range(8):
        if keyboard(): break
        time.sleep(0.4)
    else: silent.append(label)
    now = typing_in()
    if not now or not 100 < now.cy < (keyboard() or 2300): hidden.append(f"{label}: {now and now.cy} of {keyboard()}"); shot("hidden " + label)
    time.sleep(0.4) # the tap still has to put the cursor somewhere, or it jumps there after the move to the end
    for _ in range(3):
        sh("input keyevent KEYCODE_MOVE_END; input keyevent " + " ".join(["KEYCODE_DEL"] * (len(e.text) + 3)))
        time.sleep(0.3); left = typing_in()
        if not left or not left.text or left.text == label: break
    if text.strip(): sh(f"input text '{text.replace(' ', '%s')}'")
    time.sleep(0.8); now = typing_in()
    if now and text.strip() and set(now.text) != {"\u2022"} and now.text.lower() != text.lower(): wrong.append(f"{text} became {now.text}")
def put_away():
    """The phone's Back puts the keyboard away and does nothing else."""
    if not keyboard(): return
    was = [e.text for e in screen() if e.edit]
    sh("input keyevent KEYCODE_BACK"); time.sleep(0.8)
    if keyboard() or [e.text for e in screen() if e.edit and e.text in was] == []: lost.append(was)
def tab(name):
    put_away()
    n = next((n for n in screen() if n.desc.lower() == name.lower() and n.cy > 2080), None)
    if n: touch(n); time.sleep(1)
    else: start()
    pressed.add("tab: " + name.lower())
def allow(times=1, patience=8):
    """Android's own questions, up to [times]. On a slow machine they take a while to come, and there may be fewer."""
    done = home = 0
    for _ in range(25):
        here = in_kish() # which has buttons called Allow too
        n = None if here else next((x for x in screen() if x.click and x.label.lower() in ("while using the app", "allow", "only this time")), None)
        if n:
            touch(n); done += 1; home = 0; time.sleep(1)
            if done >= times: break
            continue
        home = home + 1 if here else 0
        if home >= (3 if done else patience): break # back in Kish: that was all
        time.sleep(0.5)
    return done
def browser(what, secs=150):
    """A link on the page in the browser."""
    end = time.time() + secs
    while time.time() < end:
        nodes = screen()
        skip = next((n for n in nodes if n.click and n.label.lower() in ("accept & continue", "no thanks", "use without an account", "got it", "not now", "no, thanks")), None)
        if skip: touch(skip); continue
        n = next((n for n in nodes if n.label == what and n.cy > 0), None)
        if n:
            time.sleep(0.5); touch(n)
            for _ in range(12): # a page that has only just loaded sometimes misses the tap
                time.sleep(1)
                if not any(x.label == what for x in screen()): return
            continue
        time.sleep(1)
    raise Exception(f'the browser never showed "{what}", or did nothing with it')

# ---------- results ----------

def check(name, ok, detail=""):
    results.append(bool(ok)); line = f"{'PASS' if ok else 'FAIL'} {name}" + (f" [{str(detail)[:220]}]" if detail and not ok else "")
    print(line, flush=True); open(f"{out}/taps.txt", "a").write(line + "\n")
    if not ok: shot("fail " + name)
    return ok
BEGAN = time.time()
def step(run):
    """Whatever goes wrong in one step, the next ones still get their turn."""
    name = run.__doc__
    if ONLY and run.__name__ not in ONLY and run.__name__ not in ("welcome", "hermes_signin", "glasses_step", "talking", "small_things", "music_control"): return
    print(f"-- {name} ({(time.time() - BEGAN) / 60:.1f} min)", flush=True)
    if time.time() - BEGAN > 62 * 60: check(name, False, "no time left"); return
    try: run()
    except Exception as e:
        check(name, False, e); print(traceback.format_exc()[-700:], flush=True)
        for _ in range(3):
            if in_kish(): break
            sh("input keyevent KEYCODE_BACK"); time.sleep(1)
        start()

# ---------- a watch, for questions in writing ----------

class Wrist:
    def __init__(s):
        sh(f"am start -n {PKG}/.TestWatchActivity"); time.sleep(2); adb("forward", "tcp:8796", "tcp:8796")
        s.c = socket.create_connection(("127.0.0.1", 8796)); s.state, s.n, s.version, s.parts, s.about = {}, 0, 1, {}, None
        threading.Thread(target=s.read, daemon=True).start(); s.send("Hello"); time.sleep(1.5)
    def read(s):
        f = s.c.makefile("rb")
        try:
            while True:
                path = f.read(struct.unpack(">H", f.read(2))[0]).decode(); body = f.read(struct.unpack(">I", f.read(4))[0])
                if path == "/kish/state": s.state = json.loads(body); s.n += 1
                elif path.startswith("/kish/update/"): # a newer version for the watch, in pieces
                    code, i, count, sha = path[len("/kish/update/"):].split("/"); s.about = (int(code), int(count), sha); s.parts[int(i)] = body
        except Exception: pass
    def send(s, act, id="", text=""):
        b = json.dumps({"act": act, "id": id, "text": text, "version": s.version}).encode(); p = b"/kish/do"
        s.c.sendall(struct.pack(">H", len(p)) + p + struct.pack(">I", len(b)) + b)
    def card(s): return (s.state.get("cards") or [{}])[0]
    def ask(s, text, secs=60, act="Ask"):
        """What Kish answers, in writing."""
        old = s.card().get("id"); s.send("Hello"); s.send(act, text=text); end = time.time() + secs
        while time.time() < end:
            time.sleep(0.4)
            if s.card().get("id") not in (None, old): time.sleep(0.4); return s.card()
        return {"text": "(no answer) " + s.state.get("note", "")}
def said(name, card, want):
    check(name, re.search(want, card.get("text", "")) is not None, card.get("text"))

# ---------- getting ready ----------

S.start(out)
adb("root"); time.sleep(4); adb("wait-for-device")
for c in ("settings put global window_animation_scale 0", "settings put global transition_animation_scale 0", "settings put global animator_duration_scale 0", "settings put system accelerometer_rotation 0",
          "wm density 480", # as narrow as a Galaxy phone: 360 dp instead of a Pixel's 411
          "settings put secure show_ime_with_hard_keyboard 1", "settings put global hide_error_dialogs 1", "svc power stayon true", "settings put system screen_off_timeout 1800000",
          "echo 'chrome --disable-fre --no-default-browser-check --no-first-run --disable-features=LocalNetworkAccessChecks' > /data/local/tmp/chrome-command-line; chmod 644 /data/local/tmp/chrome-command-line",
          "am set-debug-app --persistent com.android.chrome", f"pm uninstall {PKG}",
          "dumpsys battery unplug; dumpsys battery set level 90; cmd power set-mode 1"): sh(c) # in battery saver the pictures stand still
for n in screen(): # the simulated phone's own launcher sometimes hangs while it starts
    if n.click and n.label == "Close app": touch(n)
print("browsers:", sh("cmd package query-activities --brief -a android.intent.action.VIEW -c android.intent.category.BROWSABLE -d http://10.0.2.2/ | grep /"))
print(adb("install", "-r", apk, timeout=180))
for name, number in (("Amma", "5550001"), ("Kiran Kumar", "5550002")):
    sh("content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s:x --bind account_name:s:x")
    raw = re.findall(r"_id=(\d+)", sh("content query --uri content://com.android.contacts/raw_contacts --projection _id"))[-1]
    sh(f"content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:{raw} --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'{name}'")
    sh(f"content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:{raw} --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:{number} --bind data2:i:2")
subprocess.run("ffmpeg -v error -y -f lavfi -i 'sine=frequency=330:duration=20' -ac 2 /tmp/music.ogg; ffmpeg -v error -y -f lavfi -i 'smptebars=size=1080x1440' -frames:v 1 /tmp/photo.png;"
               "ffmpeg -v error -y -f lavfi -i 'testsrc2=size=504x896:rate=24:duration=20' -c:v libx265 -x265-params log-level=error -tag:v hvc1 -pix_fmt yuv420p /tmp/feed.mp4", shell=True)
adb("logcat", "-c")

# ---------- the first run ----------

def welcome():
    "first run: welcome and name"
    start(); time.sleep(1); guide("welcome", "Get started")
    tap("Get started"); check("Get started opens the name page", sees("What should Kish call you?"))
    tap("Back"); check("the arrow goes back", sees("Get started")); tap("Get started")
    check("Continue waits for a name", not look("Continue").enabled)
    field("Your first name", "Asha"); shot("keyboard"); print("keyboard from", keyboard(), [l.strip()[:200] for l in sh("dumpsys window displays | grep -i 'type=ime'").splitlines()][:2])
    put_away(); check("the phone's Back puts the keyboard away and stays on the page", not lost and sees("What should Kish call you?", 2), lost)
    guide("name", "Continue"); tap("Continue"); check("Continue opens the sign-in page", sees("Connect your Hermes."))
    sh("input keyevent KEYCODE_BACK"); check("the phone's Back goes back one page", sees("What should Kish call you?")); tap("Continue")
step(welcome)

def hermes_signin():
    "signing in to Hermes in the browser"
    field("Your Hermes address", "my-agent"); put_away(); guide("address", "Sign in")
    field("my-agent", "nobody.invalid"); tap("Sign in"); check("a wrong address can be cancelled", sees("Cancel", 8)); tap("Cancel"); check("Cancel stops waiting", sees("Sign in", 6))
    field("nobody.invalid", HOST); tap("Sign in"); time.sleep(3)
    check("the browser opens", not in_kish(), front()); shot("browser"); browser("Refuse"); time.sleep(2); start()
    check("a refused sign-in is explained", sees("/turned down/", 8))
    tap("Sign in"); time.sleep(2); browser("Sign in now"); browser("Back to the app", 20); time.sleep(3)
    check("Back to the app returns to Kish", in_kish(), front()); check("signed in", sees("You're connected.", 15))
    guide("signed in", "Continue"); tap("Continue")
step(hermes_signin)

def glasses_step():
    "first run: the glasses page"
    if not sees("Now, your glasses.", 4): tap("Continue")
    tap("Help with Developer Mode"); time.sleep(3); check("the help opens the guide", not in_kish(), front()); start()
    guide("glasses", "Connect glasses"); tap("Connect glasses"); n = sees("/^Don.t allow$/", 12)
    if n:
        touch(n); check("saying no to Nearby devices is explained", sees("/Allow Nearby devices so/", 6)); tap("Connect glasses"); allow()
    check("without Meta's app it says so", sees("/Meta AI app isn't on this phone|Meta didn't|Meta couldn't/", 15)); check("the old warning is gone", not find("/Allow Nearby devices so/"))
    time.sleep(1); shot("connect glasses"); print("after Connect glasses:", front(), [n.label for n in screen()][:12])
    if not in_kish(): sh("input keyevent KEYCODE_BACK"); start()
    tap("Skip, use the phone for now"); check("last page", sees("You're all set.")); guide("done", "Start using Kish"); tap("Start using Kish"); check("Home greets by name", sees("/Asha/", 10))
    n = find("/Meta AI app isn't on this phone|Meta didn't|Meta couldn't/")
    if n: touch(n)
    check("a warning can be closed", n and not find(n.label), n)
step(glasses_step)
start()
if not sees("Talk to Kish", 5): # the rest can still be tried without the browser's sign-in
    for p in ("BLUETOOTH_CONNECT", "BLUETOOTH_SCAN"): sh(f"pm grant {PKG} android.permission.{p}")
    start("--es", "preview", HOST)

# ---------- Home ----------

def home_cards():
    "Home: tiles and Back"
    for label, title in (("Change mode", "Modes"), ("/^Not on|Using the phone mic/", "Devices")):
        tap(label); check(f"{title.strip('/')} opens from Home", sees(title, 6)); sh("input keyevent KEYCODE_BACK"); time.sleep(0.8)
        check("Back returns to Home", in_kish() and sees("Talk to Kish", 10), front())
    for t, title in (("Modes", "Modes"), ("Memory", "/things Kish knows/"), ("Devices", "Devices"), ("AI", "AI"), ("Home", "Talk to Kish")):
        tab(t); check(f"tab {t}", sees(title, 6))
    time.sleep(1); shot("home")
step(home_cards)

def a_warning():
    "Home: a warning on top"
    tab("Home"); to_top(); S.refuse_calls = True; tap("Talk to Kish"); allow(2); n = sees("/couldn't|didn't|right now|problem/", 40); check("a warning shows", n); S.refuse_calls = False; shot("warning")
    t = next((x for x in screen() if x.label == "Talk to Kish"), None); check("the button to talk is still there, in sight", t and TOP < t.cy < LOW, t and (t.y1, t.y2))
    for scale in ("1.3", "1.0"):
        sh(f"settings put system font_scale {scale}"); time.sleep(2); t = next((x for x in screen() if x.label == "Talk to Kish"), None)
        check(f"also with text at {scale}", t and TOP < t.cy < LOW, t and (t.y1, t.y2)); shot(f"warning text {scale}")
    n = sees("/couldn't|didn't|right now|problem/", 5)
    if n: touch(n); check("the warning can be closed", not find(n.label))
step(a_warning)

def talking():
    "Home: Talk and Stop"
    tab("Home"); to_top(); m = mark(); tap("Talk to Kish"); allow(2, 1)
    check("Talk connects", reaches("Talking", 45), phase()) # and asks at once: after 25 quiet seconds the call ends, and pictures can take that long here
    r = S.call("What's the capital of Karnataka?"); check("an answer comes back during the call", r.startswith("Stand-in answer"), r)
    check("a second call isn't offered during one", sees("Stop", 5)); shot("talking")
    tap("Stop"); check("Stop ends the call", logged("phase: Ending", m) and reaches("Off|Ready", 20), phase())
    S.refuse_calls = True; tap("Talk to Kish"); n = sees("/couldn't|didn't|right now|problem/", 30); check("a call that fails says why, in sight", n and n.y1 < 800, n and n.label)
    shot("call failed"); S.refuse_calls = False
    if n: touch(n); check("the message can be dismissed", not find(n.label))
step(talking)

# ---------- Modes ----------

def modes():
    "Modes: every one"
    tab("Modes"); to_top()
    for label, name in (("Translator", "Translator"), ("Game", "Games"), ("Cooking", "Cooking"), ("Interview practice", "Interview"), ("Workout", "Fitness"), ("Tour guide", "Tour"), ("Coding", "Coding"), ("Focus", "Focus"), ("Assistant", "Assistant")):
        n = look(f"/^{label}\\b/"); pressed.update(n.names()); touch(n); time.sleep(0.5); check(f"mode {label}", pref("mode") == name, pref("mode"))
    to_top(); tap("Current mode"); check("pressing the current mode changes nothing", pref("mode") == "Assistant", pref("mode"))
step(modes)

# ---------- Memory ----------

def memory():
    "Memory: name, saving, searching, correcting, forgetting"
    tab("Memory"); to_top()
    check("Save waits for a change", not look("Save").enabled); field(pref("name") or "Your first name", "Guru"); tap("Save"); check("the name is saved", pref("name") == "Guru", pref("name"))
    field("I prefer dark roast coffee", "I cycle to work"); tap("Remember"); check("Remember saves", sees("Done.*", 20)); check("Hermes got it", any("cycle to work" in m for m in S.memories.values()), S.memories)
    tap("Refresh"); time.sleep(2); check("the list shows it", look("/cycle to work/"))
    field("Search memories", "cricket"); check("search narrows the list", look("/cricket/") and not find("/cycle to work/")); field("cricket", "zzz"); check("no match says so", sees("No match.")); field("zzz", "chess")
    tap("Edit this"); check("editing opens", sees("Cancel")); tap("Cancel"); check("Cancel leaves it", sees("Edit this"))
    tap("Edit this"); field("Learning chess openings", "Learning chess endings"); tap("Save", nth=1 if len([n for n in screen() if match("Save", n)]) > 1 else 0); time.sleep(2)
    check("a correction reaches Hermes", "Learning chess endings" in S.memories.values(), S.memories)
    tap("Forget this"); check("forgetting asks first", sees("Keep it")); tap("Keep it"); check("Keep it keeps it", "Learning chess endings" in S.memories.values() and sees("Forget this"))
    tap("Forget this"); tap("Forget it"); time.sleep(2); check("Forget it forgets it", "Learning chess endings" not in S.memories.values(), S.memories)
    field("chess", " ")
step(memory)

# ---------- Devices ----------

subprocess.run("ffmpeg -v error -y -f lavfi -i \"aevalsrc='0.4*sin(2*PI*220*t)*(0.6+0.4*sin(2*PI*3*t))':s=16000:d=12\" -ac 1 -f s16le /tmp/boss.raw", shell=True)
subprocess.run("ffmpeg -v error -y -f lavfi -i \"aevalsrc='0.4*sin(2*PI*220*t)*(0.6+0.4*sin(2*PI*3*t))*lt(mod(t,5),3.6)':s=16000:d=75\" -ac 1 -f s16le /tmp/talk.raw", shell=True) # like someone who pauses now and then
subprocess.run("espeak-ng -v en-gb -s 150 -w /tmp/k.wav 'hey kish'; ffmpeg -v error -y -i /tmp/k.wav -af adelay=600,apad=whole_dur=3 -ar 16000 -ac 1 -f s16le /tmp/wake.raw; cat /tmp/wake.raw /tmp/wake.raw /tmp/wake.raw /tmp/wake.raw /tmp/wake.raw /tmp/wake.raw > /tmp/five.raw", shell=True)
for f in ("music.ogg", "photo.png", "feed.mp4", "boss.raw", "talk.raw", "wake.raw", "five.raw"): adb("push", f"/tmp/{f}", "/data/local/tmp/"); sh(f"run-as {PKG} mkdir -p files; run-as {PKG} cp /data/local/tmp/{f} files/")

def listening():
    "Devices: hands-free"
    tab("Devices"); to_top()
    touch(switch("Hands-free")); allow(1) if not in_kish() else None; check("hands-free on: rests without glasses", reaches("Resting", 25), phase()); guide("hands-free", switch("Hands-free"))
    touch(switch("Wait with the glasses' mic")); check("waiting with the phone's mic", pref("ear") == "Phone" and reaches("Waiting", 40), phase())
    for label, name in (("Hey Hermes", "Hermes"), ("Hey Computer", "Computer"), ("Hey Jarvis", "Jarvis"), ("Hey Kish", "Kish")):
        m = mark(); tap(label); check(f"wake phrase {label}", pref("phrase") == name and logged("phase: Waiting", m, 25), pref("phrase"))
    guide("with my glasses", "Turn on with my glasses"); to_top(); touch(switch("Hands-free")); time.sleep(2); check("hands-free is off", pref("wake") == "false", pref("wake")); m = mark()
    start("--es", "glasses", "OakleyMeta"); check("glasses that connect turn it on", logged("the glasses are here: hands-free on", m, 10) and reaches("Waiting", 40) and pref("wake") == "true", (phase(), pref("wake")))
    tab("Devices"); to_top(); touch(switch("Hands-free")); time.sleep(2); m = mark(); start("--es", "glasses", "none"); time.sleep(2); start("--es", "glasses", "OakleyMeta"); check("a moment without Bluetooth doesn't count", not logged("hands-free on", m, 5) and pref("wake") == "false", pref("wake"))
    start("--es", "glasses", "none"); time.sleep(10); tab("Devices"); to_top(); touch(switch("Turn on with my glasses")); time.sleep(1); m = mark(); start("--es", "glasses", "OakleyMeta"); check("and not when that's switched off", not logged("hands-free on", m, 5) and pref("wake") == "false", pref("wake"))
    start("--es", "glasses", "none"); time.sleep(10); tab("Devices"); to_top(); touch(switch("Turn on with my glasses")); time.sleep(1); touch(switch("Hands-free")); check("by hand it still works", reaches("Waiting", 40), phase()); to_top()
    guide("teach", "Teach it your voice"); tap("Teach it your voice"); check("teaching starts", look("/^Say \"Hey Kish\" the way/")); m = mark(); start("--es", "hear", "five.raw"); check("five times is enough", logged("learnt the user's voice from 5 tries", m, 60)); check("and nothing woke meanwhile", not logged("phase: Connecting", m, 1)); check("the page says so", look("/^Kish knows your voice/")); shot("teach")
    m = mark(); start("--es", "hear", "wake.raw"); check("that voice wakes it", logged("wake: your voice", m, 30) and reaches("Talking", 45), phase()); check("with a sound at once", logged("sound: woke", m, 1)); tab("Home"); tap("Stop"); check("and it waits again", reaches("Waiting", 40), phase()); check("and a sound when it stops", logged("sound: gone", m, 1))
    tab("Devices"); to_top(); tap("Teach it again"); tap("Cancel"); check("cancelling keeps what it knew", look("Teach it again")); tap("Forget my voice"); check("forgetting asks nothing and is done", look("Teach it your voice"))
    sh("cmd statusbar expand-notifications"); time.sleep(1.5); shot("notification"); n = next((x for x in screen() if x.label == "Talk"), None)
    if not n:
        k = next((x for x in screen() if "Say \"Hey Kish\"" in x.label), None)
        if k: sh(f"input swipe {k.cx} {k.cy} {k.cx} {k.cy + 400} 300"); time.sleep(1); n = next((x for x in screen() if x.label == "Talk"), None)
    check("the notification has Talk", n)
    if n:
        touch(n); sh("cmd statusbar collapse"); check("Talk in the notification connects", reaches("Talking", 45), phase())
        sh("cmd statusbar expand-notifications"); time.sleep(1.5); h = next((x for x in screen() if x.label == "Hang up"), None); check("then it has Hang up", h)
        if h: touch(h)
        sh("cmd statusbar collapse"); check("Hang up goes back to waiting", reaches("Waiting", 40), phase())
        sh("cmd statusbar expand-notifications"); time.sleep(1.5); o = next((x for x in screen() if x.label == "Turn off"), None); check("and Turn off", o)
        if o: touch(o)
        sh("cmd statusbar collapse"); check("Turn off turns hands-free off", reaches("Off", 15) and pref("wake") == "false", (phase(), pref("wake")))
        start(); tab("Devices"); to_top(); check("the switch shows it's off", not switch("Hands-free").on); touch(switch("Hands-free")); check("and it can be switched on again", reaches("Waiting", 40), phase())
    touch(switch("Hands-free")); check("hands-free off stops the microphone", reaches("Off|Ready", 15) and pref("wake") == "false", phase())
    touch(switch("Wait with the glasses' mic")); check("back to the glasses' mic", pref("ear") == "Glasses", pref("ear"))
    tab("Home"); to_top(); check("Home says it isn't listening", sees("Not listening", 5)); shot("home-off")
    tap("Turn on \"Hey Kish\""); check("Home turns it on: rests without glasses", reaches("Resting", 25) and pref("wake") == "true", phase()); time.sleep(1); shot("home-resting")
    tap("Use the phone's mic"); check("Home switches to the phone's mic", pref("ear") == "Phone" and reaches("Waiting", 40), phase()); time.sleep(1); shot("home-waiting")
    # On a short phone the brain makes way for the button that turns hands-free on, and is back once Kish listens.
    tap("/brain has identified/"); check("the brain opens Memory", sees("/things Kish knows/", 6)); sh("input keyevent KEYCODE_BACK"); time.sleep(0.8)
    tab("Devices"); to_top(); touch(switch("Hands-free")); check("off again", reaches("Off|Ready", 15), phase()); touch(switch("Wait with the glasses' mic")); check("the glasses' mic again", pref("ear") == "Glasses", pref("ear"))
    guide("keep running", "Let Kish keep running"); tap("Let Kish keep running"); check("Android asks about running in the background", sees("/background/", 6)); allow(); time.sleep(1.5)
    check("the question goes away once allowed", in_kish() and not find("Let Kish keep running"))
step(listening)

def no_restart():
    "turning and resizing the phone (as folding does)"
    tab("Devices"); m = mark()
    for c in ("settings put system user_rotation 1", "settings put system user_rotation 0", "wm size 1080x1500", "wm size reset", "cmd uimode night yes", "cmd uimode night no"): sh(c); time.sleep(1.5)
    check("Kish isn't started again", not logged("screen opened", m, 1)); check("still on Devices", look("Hands-free"))
step(no_restart)

def setup_check():
    "Devices: the setup check"
    tab("Devices"); to_top(); tap("Check everything"); check("it says what to fix", sees("/^\\d to fix$/", 60)); shot("setup check"); guide("check", "Check again"); to_top()
    check("Hermes and the voice are fine", look("/^Hermes, Voice, Microphone/")); check("no glasses is explained", look("/Put them on/"))
    check("music and maps need the phone's setting", look("/switch on Appear on top/")); tap("Open the setting"); time.sleep(1.5); check("its button opens that", not in_kish(), front()); sh("input keyevent KEYCODE_BACK"); time.sleep(1.5)
    if not in_kish(): start(); tab("Devices")
    to_top(); check("it looks again by itself afterwards", sees("/^\\d to fix$/", 60)); check("the apps are found too", look("/^Hermes, .*Your apps/"))
    tap("Turn it on"); check("Hands-free can be switched on from there", pref("wake") == "true" and reaches("Resting|Waiting", 30), (pref("wake"), phase())); touch(switch("Hands-free")); check("and off again", reaches("Off|Ready", 15), phase())
    to_top(); tap("Check again"); to_top(); check("Check again looks once more", sees("/^\\d to fix$/", 60))
step(setup_check)

def your_apps():
    "Devices: the apps connected in Hermes"
    tab("Devices"); check("Hermes was told to ask first", any(v == "ask" and "send_" in k for k, v in S.config.get("approvals", {}).get("tools", {}).items()) and "connectors__gmail__*WINK" in S.config["approvals"]["tools"], S.config)
    check("reading isn't in that", not any("LOOK" in k for k in S.config["approvals"]["tools"])); tap("Find my apps"); check("they're listed", sees("2 connected", 15)); guide("apps", "Connectors")
    tap("Connectors"); time.sleep(3); check("Connectors opens the page in the browser", not in_kish(), front()); start()
step(your_apps)

def small_things():
    "Devices: watch, phone, calls and texts, songs, updates"
    tab("Devices"); to_top()
    tap("Send a test to the watch"); check("no watch is explained", sees("I can't find Kish on a watch*", 25))
    guide("on top", "Open the phone setting"); tap("Open the phone setting"); time.sleep(1.5); check("the phone's setting opens", not in_kish(), front()); sh(f"appops set {PKG} SYSTEM_ALERT_WINDOW allow"); sh("input keyevent KEYCODE_BACK"); time.sleep(1.5)
    if not in_kish(): start()
    check("Kish notices it was allowed", look("Allowed"))
    tap("Allow the next turn"); time.sleep(1.5); check("the phone's setting for the next turn opens", not in_kish(), front()); sh(f"cmd notification allow_listener {PKG}/app.hermesglasses.MapsReader"); sh("input keyevent KEYCODE_BACK"); time.sleep(1.5)
    if not in_kish(): start(); tab("Devices")
    check("Kish notices the next turn is allowed", look("Next turn: allowed"))
    m = mark(); sh("su shell cmd notification post -t '200 m' turn 'Turn left onto Chapel St'"); check("Kish reads the next turn", logged("directions: title 5", m, 10)); sh("cmd notification disallow_listener app.hermesglasses/app.hermesglasses.MapsReader")
    guide("calls", "Allow"); tap("Allow"); n = allow(3); check("calls and texts are asked for", n >= 2, n); time.sleep(1); check("calls and texts allowed", not find("Allow"))
    field("AudD token", "test123"); tap("Save"); check("the token is saved", sees("Token saved")); tap("Remove"); check("the token is removed", sees("AudD token"))
    tap("Check for updates"); check("looking for updates answers", sees("/up to date|update ready|couldn't check/", 25))
    if find("Later"): tap("Later"); check("Later closes the pop-up", not sees("Later", 1))
step(small_things)

def laptop():
    "Devices: the laptop"
    tab("Devices"); field("Address", "192.168.1.30"); field("Code", "ABCD-EFGH-JKLM-NPQR"); put_away(); guide("laptop", "Pair")
    field("Address", "10.0.2.2"); field("Code", "AAAA-BBBB-CCCC-DDDD"); tap("Pair"); check("a wrong code is explained", sees("/didn't accept the code/", 20))
    field("Code", "abcd-efgh-jklm-npqr"); tap("Pair"); check("pairs with the laptop", sees("Paired with TEST-PC, 2 screens.", 20))
    tap("Forget this laptop"); check("forgetting asks first", sees("Sure? Tap again")); tap("Sure? Tap again"); check("the laptop is forgotten", pref("pc") == "" and not find("Forget this laptop"), pref("pc"))
    field("Address", "10.0.2.2"); field("Code", S.PC_CODE); tap("Pair"); check("pairs again", sees("Paired with TEST-PC*", 20))
    field("Code", S.PC_CODE); tap("Pair again"); check("and again over the old one", sees("Paired with TEST-PC*", 20))
step(laptop)

def tv():
    "Devices: the TV"
    tab("Devices"); look("Android / Google TV")
    for n in range(1, 5): tap(f"HDMI {n}"); check(f"console on HDMI {n}", pref("console") == str(n), pref("console"))
    tap("HDMI 4"); check("tapping it again clears it", pref("console") == "0", pref("console"))
    field("TV's IP address*", "192.168.1.20"); put_away(); guide("tv", "Pair with TV")
    field("TV's IP address*", "10.0.2.2"); tap("Pair with TV"); check("the TV shows its code", sees("Type the 6-character code*", 25)); tap("Cancel"); check("Cancel puts the page back", sees("Pair with TV"))
    tap("Pair with TV"); sees("Type the 6-character code*", 25); field("Code on the TV", "zzzzzz"); tap("Confirm"); check("a wrong code is explained", sees("/numbers and the letters A to F|doesn't match/", 10))
    tap("Pair with TV"); sees("Type the 6-character code*", 25); field("Code on the TV", S.tv_code); tap("Confirm"); check("pairs with the TV", sees("Paired. The phone now*", 15))
    for label, key in (("Power", 26), ("Home", 3), ("Play or pause", 85), ("Volume down", 25), ("Volume up", 24)):
        t = time.time(); n = look(label); pressed.add("tv: " + label.lower()); touch(n)
        for _ in range(30):
            if S.seen(f"tv key {key}", t): break
            time.sleep(0.4)
        check(f"TV button {label}", S.seen(f"tv key {key}", t), [w for a, w in S.log[-4:]])
    guide("tv buttons", "Volume up"); field("TV's IP address*", "10.0.2.2"); put_away(); scroll(1500, 1100)
    touch(max((x for x in screen() if match("Pair again", x)), key=lambda x: x.cy)) # the lower one: the laptop has one too
    check("pairing again shows a new code", sees("Type the 6-character code*", 25)); tap("Cancel"); check("Cancel keeps the old pairing", look("Pair again"))
step(tv)

# ---------- AI ----------

def ai():
    "AI: models and languages"
    tab("AI"); to_top(); check("the voice model shows", sees("gpt-live-1", 15))
    tap("OpenAI"); check("its models show", look("gpt-6.3")); field("Search models", "6.11"); tap("gpt-6.11"); field("6.11", "6.1"); check("a model is chosen", pref("model") == "openai|openai/gpt-6.11", pref("model"))
    tap("Nous"); tap("hermes-5"); check("a model of another account", pref("model") == "nous|hermes-5", pref("model")); tap("Same as Hermes"); check("back to Hermes's own", pref("model") == "", pref("model"))
    for label, name in (("English", "English"), ("Kannada", "Kannada"), ("Hindi + English", "Hinglish"), ("Whatever I speak", "Match"), ("Bengaluru mix (Kannada + English)", "Bengaluru")):
        tap(label); check(f"language {label}", pref("language") == name, pref("language"))
step(ai)

# ---------- what is said and played ----------

wrist = None
def playing(what, since, secs=12): return logged(f"player: {what}", since, secs)
def volume(): return int(re.findall(r"volume is (\d+)", sh("cmd media_session volume --stream 3 --get") + " volume is -1")[0])

def music_control():
    "music without Spotify: pause, next, louder"
    global wrist
    start(); sh(f"am start -n {PKG}/.MockGlassesActivity"); logged("mock photo", 0, 40); start(); wrist = Wrist()
    m = mark(); sh(f"am start -n {PKG}/.TestPlayerActivity"); check("the music plays", playing("started", m)); start()
    m = mark(); said("asked to pause", wrist.ask("pause the music"), "Paused"); check("it pauses", playing("pause", m))
    m = mark(); said("asked to resume", wrist.ask("resume the music"), "Okay"); check("it resumes", playing("play", m))
    m = mark(); said("asked for the next song", wrist.ask("play next"), "Next one"); check("it skips", playing("next", m))
    m = mark(); said("asked for the song before", wrist.ask("previous song"), "Going back"); check("it goes back", playing("previous", m))
    m = mark(); said("Hermes can skip too", wrist.ask("skip the song for me, will you"), "Sure"); check("Hermes's skip arrives", playing("next", m))
    v = volume(); wrist.ask("turn it up a bit"); w = volume(); check("louder", w > v, f"{v} {w}"); wrist.ask("turn it down"); check("quieter", volume() < w, volume())
    said("Spotify's own things say it isn't connected", wrist.ask("like this song"), "once Spotify is connected")
step(music_control)

def music_and_calls():
    "music makes way for a call"
    tab("Home"); to_top(); m = mark(); tap("Talk to Kish"); reaches("Talking", 45); check("music stops when a call starts", playing("made way", m))
    r = S.call("next song"); check("next, said in a call", r == "Next one.", r); check("music is back after it, one song on", playing("back", m, 25) and playing("next", m, 10)); reaches("Off|Ready", 20)
    m = mark(); tap("Talk to Kish"); reaches("Talking", 45); playing("made way", m); r = S.call("pause the music"); check("pause, said in a call", r == "Paused.", r); reaches("Off|Ready", 40)
    check("a paused song stays paused after the call", not playing("back", m, 5))
step(music_and_calls)

def song_without_spotify():
    "a song without Spotify connected, in loose Kannada"
    sh(f"appops set {PKG} SYSTEM_ALERT_WINDOW allow"); said("any Kannada song", wrist.ask("Spotify ಅಲ್ಲಿ ಕನ್ನಡ song ಹಾಕು ಯಾವ್ದಾದ್ರು"), "Here's ಕನ್ನಡ song"); time.sleep(4)
    said("Hermes can start one too", wrist.ask("I feel like hearing Rajkumar tonight"), "Here's Rajkumar"); time.sleep(4); start()
step(song_without_spotify)

def spotify():
    "Devices: Spotify, through the browser"
    start("--es", "spotifyserver", HOST); tab("Devices"); to_top()
    guide("spotify address", "Copy the address"); tap("Copy the address"); check("the address is copied", sees("Copied http://127.0.0.1:43827/spotify/callback"))
    check("Connect waits for a Client ID", not look("Connect Spotify").enabled); field("Client ID", "0123456789ABCDEF0123456789abcdef"); put_away(); guide("spotify id", "Connect Spotify")
    tap("Connect Spotify"); time.sleep(3); check("Spotify's page opens", not in_kish(), front()); start(); check("Kish waits", sees("Waiting for Spotify", 6)); tap("Cancel"); check("Cancel stops it", sees("Connect Spotify", 6))
    tap("Connect Spotify"); time.sleep(2); browser("Refuse"); time.sleep(1); start(); check("a refusal is explained", sees("/turned down/", 8))
    # As people really do it: look at something else in Kish, turn the phone, and only then agree in the browser.
    tap("Connect Spotify"); time.sleep(3); start(); tab("Home"); sh("settings put system user_rotation 1"); time.sleep(1); sh("settings put system user_rotation 0"); time.sleep(1)
    sh("am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n com.android.chrome/com.google.android.apps.chrome.Main"); time.sleep(2)
    browser("Agree now"); browser("Back to the app", 20); time.sleep(3); check("Back to the app returns to Kish", in_kish(), front())
    tab("Devices"); check("Spotify is connected", look("Disconnect")); guide("spotify on", "Disconnect"); check("only Kish could use the code", S.seen("spotify token True"), S.log[-5:])
step(spotify)

def spotify_plays():
    "Spotify: plays what was asked"
    def plays(name, words, want, *asked):
        t = time.time(); c = wrist.ask(words); said(name, c, want)
        for a in asked:
            for _ in range(30):
                if S.seen(a, t): break
                time.sleep(0.4)
            check(f"{name}: {a}", S.seen(a, t), [w for x, w in S.log if x >= t])
    plays("a song", "play Kesariya", "Playing Kesariya by Pritam", "PUT /v1/me/player/play  spotify:album:b spotify:track:k")
    plays("a playlist of theirs, shuffled", "shuffle my gym playlist", "Playing Gym", "/v1/me/player/shuffle true", "PUT /v1/me/player/play  spotify:playlist:g")
    plays("a kind of music", "play some lofi", "Playing Lofi Beats", "spotify:playlist:l")
    plays("any Kannada song, in loose Kannada", "Spotify ಅಲ್ಲಿ ಕನ್ನಡ song ಹಾಕು ಯಾವ್ದಾದ್ರು", "Playing ", "kannada songs", "PUT /v1/me/player/play")
    plays("a mood", "play something calm for studying", "Playing Kesariya.*1 more", "PUT /v1/me/player/play", "/v1/me/player/queue spotify:track:n")
    plays("just music, with nothing to resume", "play some music", "Okay", "GET /v1/me/tracks", "PUT /v1/me/player/play  spotify:album:b spotify:track:n")
    plays("queue", "queue Naatu Naatu", "is next", "/v1/me/player/queue spotify:track:n"); plays("like", "like this song", "Saved Kesariya", "PUT /v1/me/library spotify:track:k")
    plays("what's playing", "what's playing", "That's Kesariya by Pritam"); plays("add to a playlist", "add this song to gym", "Added Kesariya to Gym", "POST /v1/playlists/g/items")
    said("which playlist", wrist.ask("add this to my playlist"), "Which playlist")
    tab("Devices"); tap("Disconnect"); check("disconnecting asks first", sees("Sure? Tap again")); tap("Sure? Tap again"); check("disconnected", look("Connect Spotify"))
step(spotify_plays)

def other_requests():
    "timers, calls, texts, photos and videos"
    said("a timer in Kannada", wrist.ask("ಐದು ನಿಮಿಷ ಟೈಮರ್ ಹಾಕು"), "Timer set for 5 minutes"); said("time left on it", wrist.ask("how much time is left on my timer"), r"4 minutes \d+ seconds? left")
    wrist.send("CancelTimers"); time.sleep(1.5); said("no timer after cancelling", wrist.ask("how long is left on my timer"), "no timers")
    said("an ambulance", wrist.ask("call an ambulance"), "can't make emergency calls. Dial 112")
    for words, who in (("ಅಮ್ಮಂಗೆ ಫೋನ್ ಮಾಡು", "Amma"), ("ammange call maadu", "Amma"), ("ಕಿರಣ್‌ಗೆ ಕಾಲ್ ಮಾಡು", "Kiran Kumar")):
        c = wrist.ask(words); a = c.get("ask") or {}; check(f"{words} asks before calling {who}", a.get("kind") == "Call" and a.get("to") == who, c); wrist.send("No", a.get("id", "")); time.sleep(1)
    check("nobody was called", "555000" not in sh("dumpsys telecom"))
    c = wrist.ask("ಅಮ್ಮಂಗೆ ಮೆಸೇಜ್ ಕಳಿಸು, ಲೇಟ್ ಆಗುತ್ತೆ ಅಂತ"); a = c.get("ask") or {}; check("a text asks first", a.get("kind") == "Text" and a.get("to") == "Amma" and a.get("words") == "I will be late.", c)
    old = a.get("id"); wrist.send("Change", old, "make it shorter")
    for _ in range(40):
        time.sleep(0.4); a = wrist.card().get("ask") or {}
        if a.get("id") not in (None, old): break
    check("Change asks again", a.get("id") not in (None, old), wrist.card()); wrist.send("Yes", a.get("id", "")); time.sleep(3)
    check("Send sends it, once", sh("content query --uri content://sms/sent --projection address:body").count("I will be late.") == 1, sh("content query --uri content://sms --projection address:body:type"))
    said("WhatsApp is honest", wrist.ask("whatsapp amma that I'm late"), "tap Allow WhatsApp")
    n = len(S.photos); said("a question that needs eyes takes a photo", wrist.ask("is this vegetarian?"), "Yes, that's vegetarian"); check("one photo was taken", len(S.photos) == n + 1, len(S.photos))
    n = len(S.photos); c = wrist.ask("", act="Look"); check("the eye button on the watch takes a photo", len(S.photos) == n + 1 and c.get("photo"), c)
    wrist.send("Mode", text="Cooking"); time.sleep(1.5); check("a mode picked on the watch", pref("mode") == "Cooking", pref("mode")); wrist.send("Mode", text="Assistant"); time.sleep(1)
    said("a trailer", wrist.ask("play the KGF trailer"), "Here's the kgf trailer on YouTube"); time.sleep(4); a = sh("dumpsys activity activities"); check("a video page opens", "youtube.com/" in a and not in_kish(), front()); start()
    MAPS = "com.google.android.apps.maps"
    for p in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "POST_NOTIFICATIONS"): sh(f"pm grant {MAPS} android.permission.{p}")
    adb("emu", "geo", "fix", "144.9671", "-37.8183"); sh("cmd notification allow_listener app.hermesglasses/app.hermesglasses.MapsReader"); m = mark()
    said("directions", wrist.ask("take me to Luna Park St Kilda"), "Taking you to luna park st kilda"); time.sleep(5); check("a map opens", MAPS in front(), front())
    end = time.time() + 120 # Google Maps' own questions, the first time
    while time.time() < end and not logged("directions seen: .* = Guide", m, 1):
        adb("emu", "geo", "fix", "144.9671", "-37.8183")
        for word in ("SKIP", "Got it", "Dismiss", "Close app", "Wait"):
            if find(word): touch(find(word)); time.sleep(2); break
    shot("map"); check("Google Maps guides, and Kish reads it", logged("directions seen: .* = Guide", m, 1)); print("\n".join([l[:900] for l in logs()[m:] if "directions" in l][:4]), flush=True)
    said("the next turn", wrist.ask("what's the next turn?"), r"\d+ min, .*arriving"); said("how long left", wrist.ask("how long left?"), r"\d+ min"); said("stopping", wrist.ask("stop navigation"), "the directions are off")
    time.sleep(3); check("Google Maps really stops", not [l for l in sh("dumpsys notification").splitlines() if "NotificationRecord(" in l and f"pkg={MAPS}" in l]); start()
step(other_requests)

def in_your_apps():
    "email and calendar: reading, and asking before anything changes"
    said("tomorrow", wrist.ask("What's on tomorrow?"), "dentist at 3 pm"); said("the same in Kannada", wrist.ask("ನಾಳೆ ಏನಿದೆ?"), "dentist at 3 pm")
    said("the main chat passes it on", wrist.ask("Is there anything new from Dana"), "Dana asks if Friday works")
    c = wrist.ask("Email Priya that I'm running late"); a = c.get("ask") or {}
    check("an email asks first, with its exact words", a.get("title") == "Email to priya@example.com?" and a.get("verb") == "Send" and "Subject: Late" in a.get("words", "") and "I'm running late." in a["words"], c); check("nothing was sent yet", not S.done_in_apps, S.done_in_apps)
    old = a.get("id"); wrist.send("Change", old, "say ten minutes")
    for _ in range(60):
        time.sleep(0.4); a = wrist.card().get("ask") or {}
        if a.get("id") not in (None, old): break
    check("Change asks again with the new words", "ten minutes late" in a.get("words", ""), wrist.card()); check("still nothing sent", not S.done_in_apps, S.done_in_apps)
    n = wrist.card().get("id"); wrist.send("Yes", a.get("id", ""))
    for _ in range(40):
        time.sleep(0.4)
        if wrist.card().get("id") != n: break
    check("Send sends exactly that, once", [d[1]["body"] for d in S.done_in_apps] == ["I'm running ten minutes late."], S.done_in_apps); said("and says so", wrist.card(), "Sent to Priya")
    c = wrist.ask("Cancel my dentist appointment"); a = c.get("ask") or {}; check("deleting names the event", a.get("title") == "Delete Dentist, Mon 28 Dec, 3:00 pm?" and a.get("verb") == "Delete", c); wrist.send("No", a.get("id", "")); time.sleep(1.5); check("Cancel leaves it", len(S.done_in_apps) == 1, S.done_in_apps)
    wrist.ask("Cancel my dentist appointment") # left waiting: the next question has to get through all the same
    said("good morning", wrist.ask("Good morning"), "24 degrees and sunny. The dentist is at 3 pm"); check("nothing from the apps reaches the chat that can use the web", not any("dentist" in q.lower() and "cancel my dentist" not in q.lower() or "Friday works" in q for q in S.elsewhere), [q[-300:] for q in S.elsewhere if "dentist" in q.lower()][:2])
    tab("Home"); to_top(); n = len(S.done_in_apps); tap("Talk to Kish"); reaches("Talking", 45); r = S.call("Email Priya that I'm running late"); check("by voice it's read out first", r.startswith("Email to priya@example.com. Subject: Late") and r.endswith("Shall I send it?") and len(S.done_in_apps) == n, r)
    r = S.call("Yes, send it"); check("and goes after a spoken yes", r == "Sent to Priya." and len(S.done_in_apps) == n + 1, (r, S.done_in_apps[n:]))
    r = S.call("Email Priya that I'm running late"); r = S.call("No"); check("a spoken no stops it", r == "Okay, I won't." and len(S.done_in_apps) == n + 1, (r, S.done_in_apps[n:]))
    if find("Stop"): touch(find("Stop"))
    reaches("Off|Ready", 40)
step(in_your_apps)

def stocktake():
    "a stocktake by looking"
    said("count these", wrist.ask("Count these"), "12 × Cable ties 200 mm. Logged. Code CT-200"); said("a correction", wrist.ask("Make it 14"), "14 × Cable ties"); said("ಎಣಿಸು counts too", wrist.ask("ಇದನ್ನ ಎಣಿಸು"), "12 × Cable ties"); said("undo", wrist.ask("Undo"), "Removed Cable ties")
    tab("Memory"); to_top(); check("the list is in Memory", look("Counted by looking") and look("14")); shot("stocktake"); guide("stock", "Share as a file"); tap("Share as a file"); time.sleep(2); check("sharing opens the phone's own list of apps", not in_kish() or sees("/Stocktake|Share the stocktake/", 3), front()); sh("input keyevent KEYCODE_BACK"); time.sleep(1); start()
    c = wrist.ask("Put the stocktake in my Google Sheet"); a = c.get("ask") or {}; check("the sheet asks first and shows the rows", "Kish stocktake" in a.get("words", "") and "Cable ties 200 mm, 14, CT-200" in a["words"], c); n = len(S.done_in_apps); wrist.send("Yes", a.get("id", "")); time.sleep(3); check("then they're added", len(S.done_in_apps) == n + 1, S.done_in_apps[-1:])
    said("sharing by voice", wrist.ask("Share the stocktake"), "It's on your phone"); check("leaves a notification", "Share the stocktake" in sh("dumpsys notification --noredact"))
    tab("Memory"); to_top(); tap("Remove this line"); check("a line can be removed", sees("/^Look at a shelf or a label/", 6)); wrist.ask("Count these"); time.sleep(1); tap("Start over"); check("starting over asks first", sees("Sure? Tap again")); tap("Sure? Tap again"); check("the list is empty", look("/^Look at a shelf or a label/"))
step(stocktake)

def quality():
    "quality checks against a sample"
    said("nothing to compare with yet", wrist.ask("Compare this with the sample"), "There's no sample yet"); said("a sample is saved", wrist.ask("Save this as R twenty six double oh three"), r"^Saved as R26-003\. A navy polo shirt"); said("another one isn't guessed", wrist.ask("Compare this with R99-001"), "I don't have a sample called R99-001. I have R26-003")
    c = wrist.ask("Compare this with R26-003"); check("the difference is told", c.get("text") == "The chest print sits lower than on the sample. Check by hand: Chest width, Sleeve length.", c); said("ಕನ್ನಡ counts too", wrist.ask("ಇದನ್ನ R26 003 ಜೊತೆ ಕಂಪೇರ್ ಮಾಡು"), "^The chest print sits lower")
    said("the report by voice", wrist.ask("Make the quality report"), "The report is on your phone, with 2 pieces"); check("leaves a notification", "Your quality report is ready" in sh("dumpsys notification --noredact"))
    tab("Memory"); to_top(); guide("quality", "Compare with the approved sample"); tap("R26-003: different"); check("the check opens", look("Chest print about a hand lower, fairly sure") and look("Sleeve length")); shot("quality"); tap("Report for the supplier"); time.sleep(3); check("it can be sent anywhere", not in_kish() or sees("/Send the report/", 3), front())
    d = adb("exec-out", f"cat /data/data/{PKG}/cache/share/Quality*.docx", raw=True); open(f"{out}/quality.docx", "wb").write(d)
    try: z = zipfile.ZipFile(io.BytesIO(d)); t = z.read("word/document.xml").decode(); check("with both photos and what's different", {"word/media/photo1.jpg", "word/media/photo2.jpg"} <= set(z.namelist()) and "Chest print about a hand lower" in t and "Still to check by hand" in t, z.namelist())
    except Exception as e: check("with both photos and what's different", False, repr(e))
    sh("input keyevent KEYCODE_BACK"); time.sleep(1); start(); tab("Memory"); to_top(); look("Compare with the approved sample")
    for _ in range(2):
        to_top()
        if not has("Delete the check"): to_top(); tap("R26-003: different")
        tap("Delete the check"); check("deleting asks first", sees("Sure? Tap again")); tap("Sure? Tap again"); time.sleep(1.5)
    to_top(); tap("R26-003"); tap("Delete the sample"); tap("Sure? Tap again"); time.sleep(1); to_top(); check("the sample is gone", look("Quality checks"))
step(quality)

def errands():
    "work in the background, and the fun ones"
    said("nothing yet", wrist.ask("What did you find?"), "Stand-in answer"); t = time.time(); c = wrist.ask("Find the best polo suppliers and tell me later"); check("it doesn't keep you waiting", c.get("text") == "I'm on it. I'll tell you when it's done." and time.time() - t < 7, (c, time.time() - t))
    said("asked too early", wrist.ask("What did you find?"), "still looking into it"); tab("Memory"); to_top(); check("Memory shows it", look("Find the best polo suppliers") and look("Hermes is working on it")); shot("background")
    for _ in range(60):
        if "Two suppliers look good" in wrist.card().get("text", ""): break
        time.sleep(1)
    check("the watch gets the result", "Two suppliers look good" in wrist.card().get("text", ""), wrist.card()); check("so does the phone", "Two suppliers look good" in sh("dumpsys notification --noredact")); said("asked for it again", wrist.ask("What did you find?"), "^Two suppliers look good")
    time.sleep(8); tap("Find the best polo suppliers"); check("all of it is there", look("/Tiruppur Knits/")); tap("Delete"); tap("Sure? Tap again"); time.sleep(1); to_top(); check("and can go", look("Background jobs")); pressed.add("never mind")
    said("good night", wrist.ask("Good night"), "Today was about the stocktake. Sleep well!"); said("roast me", wrist.ask("Roast me"), "more meetings than you"); check("with a photo", "The attached photo" in S.asked[-1], S.asked[-1][:200]); said("what to cook", wrist.ask("What can I cook with this?"), "egg fried rice")
step(errands)

def notes():
    "notes of what people say"
    said("no notes yet", wrist.ask("Read me the notes"), "There are no notes yet"); said("nothing to finish", wrist.ask("Finish the notes"), "Kish isn't making notes")
    start(); tab("Memory"); to_top(); guide("notes", "Make notes"); tap("Make notes"); check("the page says so", sees("/^Making notes, /", 10)); check("the microphone is on without hands-free", reaches("Waiting", 20), phase())
    m = mark(); start("--es", "hear", "boss.raw"); tab("Home"); check("Home says that something is heard", sees("Hearing you", 10)); to_top(); check("Home shows that notes are being made", sees("Making notes", 6)); shot("notes home"); check("the watch knows", (wrist.state.get("notes") or 0) > 0, wrist.state.get("notes"))
    check("so does the notification", "Making notes" in sh("dumpsys notification --noredact")); said("asked whether it still does", wrist.ask("Are you still making notes?"), "Yes, since"); time.sleep(12)
    m = mark(); wrist.send("Photo"); check("a photo goes into the notes, after the first page", logged("notes: photo 1 after page 1", m, 90)); check("and the microphone goes on", reaches("Waiting", 20), phase()); check("Home counts it", sees("/1 photo/", 8)); time.sleep(8)
    old = wrist.card().get("id"); tap("Finish"); check("Home is itself again", not find("Making notes")); check("the microphone is off again", reaches("Off|Ready", 15), phase())
    for _ in range(60):
        if len(S.heard) > 1: break
        time.sleep(1)
    check("Hermes got the sound", S.seen("written down audio/mp4")); f = f"{out}/notes.m4a"; open(f, "wb").write(S.heard[0] if S.heard else b"")
    about = subprocess.run(f"ffprobe -v error -show_entries format=duration -of csv=p=0 {f}; ffmpeg -hide_banner -i {f} -af volumedetect -f null - 2>&1 | grep -o 'max_volume: .*'", shell=True, capture_output=True, text=True).stdout.split()
    check("a whole sound file, and not silence", len(about) > 2 and float(about[0]) > 10 and float(about[2]) > -20, about)
    for _ in range(30):
        if "Friday" in wrist.card().get("asked", ""): break
        time.sleep(1)
    c = wrist.card(); check("the watch gets the notes", c.get("id") != old and c.get("asked") == "Notes: Friday stocktake" and "Count aisle four by Thursday" in c.get("text", ""), c); check("so does the phone", "Your notes: Friday stocktake" in sh("dumpsys notification --noredact"))
    said("read out", wrist.ask("Read me the notes"), "The stocktake is on Friday at nine. For you: Count aisle four by Thursday."); said("what did my boss say", wrist.ask("What did my boss say?"), "The stocktake is on Friday")
    n = len(S.in_apps); wrist.ask("Put the notes in a Google Doc"); check("the apps get the notes themselves", len(S.in_apps) > n and "Please count aisle four by Thursday" in S.in_apps[-1], S.in_apps[-1:]); wrist.ask("What is a stocktake?"); check("the main chat knows about them, once", sum("Count aisle four" in q for q in S.asked) == 1, len(S.asked))
    said("what was promised", wrist.ask("What have I promised this week?"), r"^1 thing from your notes in the last seven days\. From Friday stocktake: Count aisle four by Thursday"); n = len(S.asked); said("who said what", wrist.ask("What did they say about the stocktake?"), "^In Friday stocktake, today"); check("only from the notes", "Please count aisle four by Thursday" in S.asked[-1] and len(S.asked) == n + 1, S.asked[-1][-300:])
    c = wrist.ask("Show me the whiteboard from today"); check("a photo from the notes is found", c.get("text", "").startswith("Here it is, from Friday stocktake") and "aisle 4, 120 boxes" in c["text"], c); check("and shown on the phone", "A whiteboard" in c.get("text", "") and "Photos you asked for" in sh("dumpsys notification --noredact"))
    tab("Memory"); to_top(); tap("Friday stocktake"); check("they open", look("Count aisle four by Thursday") and look("Worth keeping")); shot("notes"); check("the photo is there, with what is on it", look("Photo 1: A whiteboard: aisle 4, 120 boxes.")); tap("Every word"); check("with every word", look("/^So the stocktake is on Friday/")); tap("Less")
    tap("Listen"); check("the sound can be played", sees("Stop", 8)); tap("Stop"); check("and stopped", sees("Listen", 6)); tap("Document"); time.sleep(3); check("the document can be sent anywhere", not in_kish() or sees("/Send the document/", 3), front())
    d = adb("exec-out", f"cat /data/data/{PKG}/cache/share/Friday*.docx", raw=True); open(f"{out}/notes.docx", "wb").write(d)
    try: z = zipfile.ZipFile(io.BytesIO(d)); t = z.read("word/document.xml").decode(); check("and has the photo between the words", "word/media/photo1.jpg" in z.namelist() and t.index("So the stocktake") < t.index('r:embed="photo1"') < t.rindex("So the stocktake"), z.namelist())
    except Exception as e: check("and has the photo between the words", False, repr(e))
    sh("input keyevent KEYCODE_BACK"); time.sleep(1); start(); tab("Memory"); to_top(); look("Friday stocktake")
    if not find("Share"): tap("Friday stocktake") if not look("Share") else None
    tap("Share"); time.sleep(2); check("sharing opens the phone's own list", not in_kish() or sees("/Share the notes/", 3), front()); sh("input keyevent KEYCODE_BACK"); time.sleep(1); start()
    wrist.send("Notes"); time.sleep(8); check("the watch's button starts them", (wrist.state.get("notes") or 0) > 0, wrist.state.get("notes")); wrist.send("Notes"); time.sleep(3); check("and finishes them", wrist.state.get("notes") == 0, wrist.state.get("notes"))
    for _ in range(40):
        if len(S.heard) > 2: break
        time.sleep(1)
    check("those are written down too", len(S.heard) == 3, len(S.heard)); time.sleep(4)
    wrist.send("Notes"); time.sleep(.5); wrist.send("Notes"); time.sleep(8); check("a moment is nothing", len(S.heard) == 3 and wrist.state.get("notes") == 0, (len(S.heard), wrist.state.get("notes")))
    tab("Memory"); to_top()
    for title, what in (("Notes · 1", "one of them is gone"), ("Notes", "they're gone")):
        if not find("Delete"): tap("Friday stocktake")
        tap("Delete"); check("deleting asks first", sees("Sure? Tap again")); tap("Sure? Tap again"); time.sleep(1); to_top(); check(what, look(title))
    pressed.add("try again"); pressed.add("earlier notes")
step(notes)

def whisper():
    "whispered hints"
    said("never in a real interview", wrist.ask("Whisper in my job interview"), "^I stay quiet in a real interview"); said("nothing to stop", wrist.ask("Stop whispering"), "I'm not whispering")
    said("it starts with the notes", wrist.ask("Whisper about the stocktake"), "^Okay, I'll whisper when"); check("notes are being made", reaches("Waiting", 20) and (wrist.state.get("notes") or 0) > 0, phase()); start("--es", "hear", "talk.raw"); tab("Home"); to_top(); check("Home says so", sees("Whispering", 6) and sees("/About the stocktake|Aisle four is yours/", 3))
    for _ in range(110):
        if "Aisle four is yours" in wrist.card().get("text", ""): break
        time.sleep(1)
    check("the hint gets to the watch", wrist.card().get("text") == "Aisle four is yours, by Thursday." and wrist.card().get("asked") == "Whisper", wrist.card()); check("and to Home", sees("Aisle four is yours, by Thursday.", 5)); shot("whisper")
    q = next((x for x in S.asked if "You whisper hints" in x), ""); check("Hermes knows what it's about and what was said", 'in their words: "the stocktake"' in q and "The stocktake is on Friday" not in q.split("Just said")[0].split("notes:")[0] and "Please count aisle four" in q.split("Just said")[1], q[-600:])
    time.sleep(20); check("the same isn't said twice", sum(c.get("asked") == "Whisper" for c in wrist.state.get("cards") or []) == 1); tap("Hush"); check("hush keeps the notes going", not sees("Whispering", 2) and sees("Making notes", 3))
    said("whispering again", wrist.ask("ವಿಸ್ಪರ್ ಮಾಡು"), "^Okay, I'll whisper"); said("the end of it is the end of the notes", wrist.ask("Stop whispering"), "^Finished after"); tab("Memory"); to_top()
    for _ in range(40):
        if "Friday" in wrist.card().get("asked", ""): break
        time.sleep(1)
    tap("Notes with whispered hints"); check("the button starts both", sees("/^Making notes, /", 10) and look("Stop whispering")); tap("Stop whispering"); check("and stops the hints only", look("Notes with whispered hints") and look("/^Making notes, /")); tap("Finish the notes"); time.sleep(12); to_top()
    for _ in range(4):
        to_top()
        if not has("Friday stocktake"): break
        tap("Friday stocktake"); tap("Delete"); tap("Sure? Tap again"); time.sleep(2)
    to_top()
    check("the notes are gone", look("Notes"))
step(whisper)

def whatsapp():
    "WhatsApp, in miniature"
    def post(chat, text, who=None): sh(f"am broadcast -n {PKG}/.TestChat --es chat '{chat}' --es text '{text}'" + (f" --es who '{who}'" if who else "")); time.sleep(1.2)
    said("it says what to allow", wrist.ask("Read my WhatsApp"), "tap Allow WhatsApp")
    start(); tab("Devices"); to_top(); guide("whatsapp", "Allow WhatsApp"); tap("Allow WhatsApp"); time.sleep(1.5); check("the phone's own setting opens", not in_kish(), front())
    sh(f"cmd notification allow_listener {PKG}/{PKG}.WhatsAppReader"); sh("input keyevent KEYCODE_BACK"); time.sleep(1.5)
    if not in_kish(): start()
    tab("Devices"); check("Kish notices", look("Read new ones out by itself")); shot("whatsapp")
    for l, v in (("Only when I ask", "Off"), ("From groups too", "Everyone"), ("From people", "People")): tap(l); time.sleep(.5); check(l, pref("aloud") == v, pref("aloud"))
    said("nothing yet", wrist.ask("Any new messages?"), "^No new WhatsApp messages")
    m = mark(); post("Priya", "I am running late"); post("Priya", "Start without me 😊"); check("messages arrive", logged("whatsapp: 1 new", m, 10)); check("not read out without glasses", not logged("whatsapp: read out", m, 5))
    said("read when asked", wrist.ask("Read my WhatsApp"), r"^Priya says: I am running late\. Start without me\.$"); said("only once", wrist.ask("ವಾಟ್ಸಾಪ್ ಓದು"), "Nothing new on WhatsApp")
    m = mark(); c = wrist.ask("Tell her I'm on my way"); a = c.get("ask") or {}; check("the answer is shown first", c.get("text") == 'WhatsApp to Priya: "I\'m on my way." Shall I send it?' and a.get("title") == "WhatsApp Priya?", c); check("and not sent yet", not logged("pretend whatsapp got", m, 3))
    wrist.send("No", a.get("id", "")); time.sleep(2); check("a no sends nothing", not logged("pretend whatsapp got", m, 2))
    c = wrist.ask("Reply that I'll be there at six"); a = c.get("ask") or {}; wrist.send("Yes", a.get("id", "")); check("a yes sends exactly that", logged("pretend whatsapp got: .I'll be there at six.. for Priya", m, 10)); wrist.send("Yes", a.get("id", "")); time.sleep(2); check("and only once", sum("pretend whatsapp got" in l for l in logs()[m:]) == 1)
    post("Cricket team", "Ground is wet", "Arjun"); post("Cricket team", "Still on at two", "Sam"); said("a group, with who said it", wrist.ask("ಮೆಸೇಜ್ ಬಂದಿದ್ಯಾ?"), r"^In Cricket team, Arjun: Ground is wet\. Sam: Still on at two\.$")
    said("what one person said", wrist.ask("What did Priya say?"), "^Priya, at .*Start without me"); n = len(S.asked); wrist.ask("What did Zoe say?"); check("someone who didn't write is a question for Hermes", len(S.asked) + len(S.in_apps) > n, len(S.asked))
    check("what others write stays out of the main chat", not any("Start without me" in q or "Ground is wet" in q for q in S.asked)); sh(f"am broadcast -n {PKG}/.TestChat --es chat Priya --ez gone true")
    tab("Modes"); look("Talk with anyone"); guide("translate", "Start translating"); shot("translate"); tap("Spanish"); tap("Start translating"); tab("Home"); to_top(); check("Home shows the translation", sees("Translating", 8)); shot("translating"); check("the watch knows", wrist.state.get("translating") == "Spanish and English", wrist.state.get("translating"))
    if find("Stop"): tap("Stop")
    check("and it ends", not sees("Translating", 1) or not time.sleep(6) and not find("Translating")); reaches("Off|Ready|Waiting|Resting", 15); wrist.send("Translate"); time.sleep(4); wrist.send("Translate"); time.sleep(3); check("the watch's button starts and stops it", not wrist.state.get("translating"), wrist.state.get("translating"))
    pressed.update(x.lower() for x in ("Any language", "Kannada", "Hindi", "Mandarin", "Vietnamese", "Greek", "Italian", "Arabic", "Tamil", "French", "Stop translating"))
step(whatsapp)

def slides():
    "slides on the laptop"
    for words, to in (("Next slide", "Next"), ("ಹಿಂದಿನ ಸ್ಲೈಡ್", "Back"), ("Start the presentation", "Start"), ("End the slideshow", "End")):
        t = time.time(); wrist.ask(words); check(f"{words}: {to}", S.seen(f'"to":"{to}"', t), [w for a, w in S.log if a >= t][:3])
    t = time.time(); wrist.send("Slide", text="Next"); time.sleep(1.5); check("the watch's button moves them too", S.seen('"to":"Next"', t)); check("the watch knows there's a laptop", wrist.state.get("laptop") is True, wrist.state.get("laptop"))
step(slides)

def lights():
    "Devices: lights and plugs"
    said("no lights yet", wrist.ask("Turn off the bedroom light"), "No lights or plugs are set up"); start("--es", "lights", "10.0.2.2"); tab("Devices"); tap("Find my lights"); check("a light on the Wi-Fi is found", sees("Found 1.*", 20)); guide("lights", "Find my lights")
    tap("Rename"); field("Light 1", "Bedroom lamp"); tap("Name it"); check("it has its new name", look("Bedroom lamp"))
    for words, want in (("Turn off the bedroom light", '"state": false'), ("ಲೈಟ್ ಆನ್ ಮಾಡು", '"state": true'), ("Dim the bedroom lamp to 30 percent", '"dimming": 30')):
        t = time.time(); c = wrist.ask(words); check(words, S.seen(want, t), (c.get("text"), [w for a, w in S.log if a >= t]))
    tab("Devices"); tap("Use Home Assistant"); field("Home Assistant address", "10.0.2.2:9130"); field("Access token", "wrong"); tap("Connect Home Assistant"); check("a wrong token is explained", sees("/didn't accept the token/", 15)); field("Access token", "home-token"); tap("Connect Home Assistant"); check("Home Assistant connects", sees("/has 1 lights and plugs/", 15))
    t = time.time(); said("a plug by its own name", wrist.ask("Turn on the coffee machine"), "Coffee machine on"); check("it's told", S.seen("switch.coffee", t)); tab("Devices"); tap("Forget these lights"); check("forgetting asks first", sees("Sure? Tap again")); tap("Sure? Tap again"); check("they're gone", look("None yet"))
step(lights)

def after_a_restart():
    "the phone restarts"
    m = mark(); sh(f"am broadcast -a android.intent.action.BOOT_COMPLETED -n {PKG}/.StartedReceiver"); check("Kish notices", logged("the phone restarted", m, 15)); n = sh("dumpsys notification --noredact"); check("a notification says what to do", "Tap once to wake Kish" in n)
    start(); time.sleep(2); check("it goes away once Kish is open", "Tap once to wake Kish" not in sh("dumpsys notification --noredact"))
step(after_a_restart)

def seen_and_reminders():
    "Memory: reminders and what was seen"
    wrist.ask("Remind me to stretch"); tab("Memory"); to_top(); check("the reminder is listed", look("stretch")); tap("Delete reminder"); check("it can be deleted", sees("None set.*", 5))
    touch(switch("Remember as I go")); check("remembering starts and sees something", wait_look("Keys on the kitchen table.", 60)); touch(switch("Remember as I go")); time.sleep(1); check("and stops", not switch("Remember as I go").on)
    n = look("Keys on the kitchen table."); x = min((x for x in screen() if match("Forget this", x)), key=lambda x: abs(x.cy - n.cy)); touch(x); time.sleep(1)
    check("one thing seen can be forgotten", not find("Keys on the kitchen table.")); wrist.ask("remember where I put my keys"); time.sleep(1)
    tap("Clear all"); check("clearing asks first", sees("Sure? Tap again")); tap("Sure? Tap again"); check("everything seen is cleared", look("Or say *"))
step(seen_and_reminders)

def camera():
    "Devices: glasses camera, with simulated glasses"
    tab("Devices"); to_top(); guide("camera", "Allow camera"); tap("Test photo"); check("Test photo shows the photo", sees("/^(Took a|Latest) photo \\(/", 60)); check("and the picture itself", look("Latest glasses photo")); tap("Allow camera"); time.sleep(2); print("after Allow camera:", front()); shot("allow camera")
    if not in_kish(): sh("input keyevent KEYCODE_BACK"); start()
step(camera)

def watch_card():
    "Devices: the watch card, once there is a watch"
    tab("Devices"); to_top(); wrist.send("Hello"); time.sleep(1)
    touch(switch("Talk button always ready")); time.sleep(0.6); off = pref("watch"); touch(switch("Talk button always ready")); time.sleep(0.6)
    check("the watch's talk button can be switched off and on again", off == "false" and pref("watch") == "true", (off, pref("watch")))
    tap("Send a test to the watch"); check("the test arrives", sees("Sent. Your watch should buzz.", 15))
    if not check("a newer version is offered for the watch", wait_look("/^Update the watch to/", 5)): return
    tap("/^Update the watch to/")
    for _ in range(180):
        if wrist.about and len(wrist.parts) == wrist.about[1]: break
        time.sleep(1)
    check("the whole update reaches the watch undamaged", wrist.about and hashlib.sha256(b"".join(wrist.parts[i] for i in sorted(wrist.parts))).hexdigest() == wrist.about[2], (wrist.about, len(wrist.parts)))
    if wrist.about: wrist.version = wrist.about[0]; wrist.send("Hello"); time.sleep(2); check("and isn't offered again", not find("/^Updat(e|ing) the watch/"))
step(watch_card)

def leaving():
    "Devices: Reconnect and Sign out"
    tab("Devices"); t = time.time(); tap("Reconnect"); time.sleep(2); check("Reconnect connects", sees("Connected", 15)); tap("Sign out"); check("signing out asks first", sees("Sure? Tap again")); time.sleep(5); check("and forgets it was asked", sees("Sign out"))
step(leaving)

# ---------- anything left? ----------

def nothing_missed():
    "no button was missed"
    known = pressed | {"tab: " + t for t in ("home", "modes", "memory", "devices", "ai")}
    for t in ("Home", "Modes", "Memory", "Devices", "AI"):
        tab(t); to_top(); missed, first = [], True
        for _ in range(45):
            nodes = screen(); texts = [n for n in nodes if n.label and not n.check]
            for n in nodes:
                if n.cy <= (TOP if first else 600) or n.cy >= LOW or not (n.click or n.check) or n.edit: continue # further up it was seen before, with all its words
                names = n.names() + ["tv: " + x for x in n.names()]
                if n.check: names = ["switch: " + x.label.lower() for x in texts if x.x1 < n.x1 and abs(x.cy - n.cy) < 260] # the words in its row
                if any(x in known for x in names) or any(x.startswith(k) or k.startswith(x) for x in names for k in known if len(k) > 5 and len(x) > 5): continue
                if names and names[0] not in missed or not names: missed.append(names[0] if names else f"something at {n.cx},{n.cy}")
            first = False
            if not scroll(1700, 1000): break
        check(f"every button on {t} was pressed", not missed, missed)
step(nothing_missed)

def really_leaving():
    "signing out"
    tab("Devices"); tap("Sign out"); tap("Sure? Tap again"); check("signed out", sees("Connect your Hermes.", 10))
    tap("Sign in"); time.sleep(2); browser("Sign in now"); browser("Back to the app", 20); check("signing in again goes straight to Home", sees("Talk to Kish", 20))
step(really_leaving)

check("the keyboard opens for every field", not silent, silent); check("no field hides behind it", not hidden, hidden); check("Back only puts it away", not lost, lost)
check("buttons put it away", not stays, stays); check("what's typed stays as typed", not wrong, wrong)

crash = "\n".join(re.findall(rf"(?:Process: {PKG}|>>> {PKG})[\s\S]{{0,2500}}", adb("logcat", "-b", "crash", "-d")))
open(f"{out}/taps-crash.txt", "w").write(crash); check("no crashes", not crash, crash[:300])
hung = [l for l in adb("logcat", "-b", "events", "-d").splitlines() if "am_anr" in l and PKG in l]; check("Kish never hung", not hung, hung)
open(f"{out}/taps-app.log", "w").write("\n".join(logs()[-600:])); open(f"{out}/taps-standins.log", "w").write("\n".join(f"{t:.1f} {w}" for t, w in S.log))
if ONLY and not all(results): print("\n".join(logs()[-260:]))
line = f"{sum(results)} of {len(results)} checks passed. " + ("ALL PASSED" if all(results) else "SOMETHING FAILED")
print(line); open(f"{out}/taps.txt", "a").write(line + "\n")
os._exit(0 if all(results) else 1)

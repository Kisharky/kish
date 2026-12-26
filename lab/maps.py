import subprocess, time, re, xml.etree.ElementTree as ET
def adb(*a, t=60):
    try: return subprocess.run(["adb", *a], capture_output=True, text=True, timeout=t).stdout
    except subprocess.TimeoutExpired: return "TIMEOUT"
def sh(c, t=60): return adb("shell", c, t=t)
def ui():
    sh("uiautomator dump /sdcard/u.xml"); x = sh("cat /sdcard/u.xml")
    try: return [(n.get("text") or n.get("content-desc") or "", [int(v) for v in re.findall(r"\d+", n.get("bounds"))]) for n in ET.fromstring(x[x.index("<?xml"):]).iter("node")]
    except Exception as e: return []
def tap(*words):
    for w in words:
        for t, b in ui():
            if re.fullmatch(w, t, re.I): sh(f"input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}"); print("tapped", t, flush=True); time.sleep(3); return True
    return False
def note(pkg):
    d = sh("dumpsys notification --noredact")
    for m in re.finditer(r"  NotificationRecord\(.*?(?=\n  NotificationRecord\(|\n  \n|\Z)", d, re.S):
        if pkg in m.group(0)[:300]: print(m.group(0)[:3500], flush=True)
P = "app.hermesglasses"
print(adb("install", "-g", "apks/emulator.apk", t=200)); sh(f"am start -n {P}/.MainActivity"); time.sleep(8)
print("ALLOW", sh(f"cmd notification allow_listener {P}/{P}.MapsReader")); time.sleep(4)
d = sh("dumpsys notification"); i = d.find("Notification listeners"); print(d[i:i + 3500], flush=True)
adb("logcat", "-c"); print("POST", sh("cmd notification post -t '200 m' turn 'Turn left onto Chapel St'")); time.sleep(5)
print("KISH LOG\n", adb("logcat", "-d", "-s", "HermesGlasses:V", "AndroidRuntime:E", "NotificationListenerService:V", "NotificationListeners:V", "ManagedServices:V"), flush=True)
note("com.android.shell")
print("=== MAPS"); M = "com.google.android.apps.maps"; print(re.findall(r"versionName=\S+", sh(f"dumpsys package {M}"))[:2])
for p in ("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "POST_NOTIFICATIONS"): sh(f"pm grant {M} android.permission.{p}")
adb("emu", "geo", "fix", "144.9671", "-37.8183"); sh("settings put secure location_mode 3")
adb("logcat", "-c"); sh(f"am start -a android.intent.action.VIEW -d 'google.navigation:q=Luna+Park+St+Kilda&mode=d' {M}"); time.sleep(12)
for k in range(16):
    adb("emu", "geo", "fix", "144.9671", str(-37.8183 - k * 0.0004))
    texts = [t for t, _ in ui() if t][:25]; print(k, texts, flush=True)
    tap("skip", "got it", "accept.*", "ok", "start", "not now", "no thanks", "while using the app", "continue", "dismiss", "close") or time.sleep(4)
    if k in (6, 10, 15): note(M)
print("KISH LOG\n", adb("logcat", "-d", "-s", "HermesGlasses:V", "AndroidRuntime:E"), flush=True)

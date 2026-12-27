#!/usr/bin/env bash
# Kish on a simulated watch next to a simulated phone: talk, answers, photo, send a text, open a page, quiet questions, alerts.
# watch.sh out phone.apk watch.apk   (the phone is already running as emulator-5554)
out=$1; mkdir -p "$out"; here=$(cd "$(dirname "$0")" && pwd); pkg=app.hermesglasses; ok=0
P="adb -s emulator-5554"; W="adb -s emulator-5560"
say() { echo "$*" | tee -a "$out/results.txt"; }
pass() { say "PASS $1"; }; fail() { say "FAIL $1"; ok=1; }
shot() { $W exec-out screencap -p > "$out/w-$(echo "$1" | tr -cs 'A-Za-z0-9\n' - | sed 's/-$//').png"; }
image="system-images;android-34;android-wear;x86_64"
tools="$ANDROID_HOME/cmdline-tools/latest/bin"
yes | "$tools/sdkmanager" --install "$image" >/dev/null 2>&1 || say "FAIL no watch image"
echo no | "$tools/avdmanager" create avd -n watch -k "$image" -d wearos_large_round --force >/dev/null 2>&1 || "$tools/avdmanager" list device -c
printf "hw.gyroscope=yes\nhw.accelerometer=yes\n" >> ~/.android/avd/watch.avd/config.ini
nohup "$ANDROID_HOME/emulator/emulator" -avd watch -port 5560 -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -memory 2048 > "$out/watch-emulator.log" 2>&1 &
for _ in $(seq 150); do [ "$($W shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 2; done
# Android freezes apps that left the screen. A real message from the phone wakes them; this test's plain connection can't.
$W shell settings put global cached_apps_freezer disabled
[ "$($W shell getprop sys.boot_completed | tr -d '\r')" = 1 ] && pass "watch started" || { fail "the watch didn't start"; tail -20 "$out/watch-emulator.log"; }
$W shell settings put global device_provisioned 1; $W shell settings put secure user_setup_complete 1; $W shell svc power stayon true
$W shell wm size; $W shell wm density

nohup python3 "$here/voice.py" "$out/results.txt" watch > "$out/voice.log" 2>&1 &
$P install -r "$2" >/dev/null || exit 1
for p in READ_CONTACTS CALL_PHONE SEND_SMS RECORD_AUDIO BLUETOOTH_CONNECT BLUETOOTH_SCAN POST_NOTIFICATIONS; do $P shell pm grant $pkg android.permission.$p; done
$P shell content insert --uri content://com.android.contacts/raw_contacts --bind account_type:s:x --bind account_name:s:x
raw=$($P shell content query --uri content://com.android.contacts/raw_contacts --projection _id | tail -1 | sed 's/.*_id=\([0-9]*\).*/\1/')
$P shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$raw --bind mimetype:s:vnd.android.cursor.item/name --bind data1:s:'Ravi Landlord'"
$P shell "content insert --uri content://com.android.contacts/data --bind raw_contact_id:i:$raw --bind mimetype:s:vnd.android.cursor.item/phone_v2 --bind data1:s:5551234 --bind data2:i:2"
ffmpeg -v error -y -f lavfi -i "testsrc2=size=504x896:rate=24:duration=20" -c:v libx265 -x265-params log-level=error -tag:v hvc1 -pix_fmt yuv420p /tmp/feed.mp4
ffmpeg -v error -y -f lavfi -i "smptebars=size=1080x1440" -frames:v 1 /tmp/photo.png
$P shell am start -W -n $pkg/.MainActivity --es preview http://10.0.2.2:9130 >/dev/null; sleep 3
for f in feed.mp4 photo.png; do $P push /tmp/$f /data/local/tmp/ >/dev/null; $P shell "run-as $pkg cp /data/local/tmp/$f files/"; done
$P shell am start -n $pkg/.MockGlassesActivity >/dev/null; sleep 20
$P shell am start -n $pkg/.TestWatchActivity >/dev/null; sleep 3
$P shell am start -W -n $pkg/.MainActivity --es preview http://10.0.2.2:9130 >/dev/null
adb -s emulator-5554 forward tcp:8796 tcp:8796
logs() { $P logcat -d -s HermesGlasses:I; }
waitlog() { for _ in $(seq "$2"); do logs | grep -q "$1" && return 0; sleep 1; done; return 1; }
$P shell input keyevent KEYCODE_HOME; $P shell am start -W -n $pkg/.MainActivity >/dev/null; waitlog "phase: Ready" 20 && pass "phone stays ready for the watch" || fail "phone not ready for the watch"
espeak-ng -v en-gb -s 150 -w /tmp/a.wav "What time does the shop close today, and is it open tomorrow as well"; ffmpeg -v error -y -i /tmp/a.wav -ar 16000 -ac 1 -f s16le /tmp/words.raw
ffmpeg -v error -y -f lavfi -i "aevalsrc=0.5*sin(2*PI*(900*t-400*cos(2*PI*0.4*t)/(2*PI*0.4))):s=16000:d=6" -ac 1 -f s16le /tmp/siren.raw
for f in words.raw siren.raw; do $P push /tmp/$f /data/local/tmp/ >/dev/null; $P shell "run-as $pkg cp /data/local/tmp/$f files/"; done
sound() { $P shell input keyevent KEYCODE_WAKEUP; $P shell wm dismiss-keyguard; $P shell am start -n $pkg/.TestWatchActivity --es hear $1 >/dev/null; sleep 1; $P shell input keyevent KEYCODE_HOME; $P shell input keyevent KEYCODE_SLEEP; }
$P shell input keyevent KEYCODE_HOME; $P shell input keyevent KEYCODE_SLEEP; sleep 5
$P shell dumpsys power | grep -q "PARTIAL_WAKE_LOCK.*hermesglasses" && fail "keeps the phone awake while ready" || pass "the phone sleeps while ready"

$W install -r "$3" >/dev/null && pass "watch app installs" || fail "watch app doesn't install"
$W shell pm grant $pkg android.permission.POST_NOTIFICATIONS
nohup python3 "$here/see.py" emulator-5560 8799 > "$out/see.log" 2>&1 &
ui() { curl -s -m 60 http://127.0.0.1:8799/ | grep . || { $W shell "rm -f /sdcard/u.xml; uiautomator dump /sdcard/u.xml >/dev/null 2>&1"; $W exec-out cat /sdcard/u.xml 2>/dev/null; }; }
sees() { for _ in $(seq "${3:-20}"); do ui | grep -qF "$1" && { pass "$2"; return 0; }; sleep 1; done; fail "$2"; shot "missing $2"; return 1; }
at() { ui | python3 -c "import re,sys
m=re.search(r'<node[^>]*(?:text|content-desc)=\"'+re.escape(sys.argv[1])+r'\"[^>]*bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"',sys.stdin.read())
print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else None" "$1"; }
tap() { for _ in $(seq 16); do xy=$(at "$1"); [ -n "$xy" ] && [ "$xy" != None ] && { y=${xy#* }; [ "$y" -lt "${2:-400}" ] && { $W shell input tap $xy; return 0; }; }; $W shell input swipe 227 320 227 200 300; sleep 1; done; fail "no button $1"; shot "no-$1"; }
top() { $W shell input swipe 227 120 227 400 150; $W shell input swipe 227 120 227 400 150; sleep 1; }
infront() { $W shell dumpsys activity activities | grep -m1 "ResumedActivity" | grep -q "$pkg.watch.MainActivity"; }
# The front page, from wherever the last check left the watch.
home() { for _ in 1 2 3 4 5; do infront || { $W shell am start -W -n $pkg/$pkg.watch.MainActivity >/dev/null; sleep 3; }; [ "$(at Talk)" != None ] && ui | grep -q 'content-desc="Talk"' && break; ui | grep -q "$pkg" && { $W shell input keyevent KEYCODE_BACK; sleep 2; }; done; top; }
# A button on the watch, and whether it reached the phone.  press label action what-it-shows
press() { n=$(logs | grep -c "watch button: $2"); tap "$1"; for _ in $(seq 12); do [ "$(logs | grep -c "watch button: $2")" -gt "$n" ] && { pass "$3"; return; }; sleep 1; done; fail "$3"; shot "press-$2"; }
typing() { sleep 3; shot "$2"; infront && fail "$1" || { pass "$1"; $W shell input keyevent KEYCODE_BACK; sleep 2; }; }
$W logcat -c
$W shell am start -n $pkg/$pkg.watch.TestPhoneActivity >/dev/null; sleep 2
$W shell am start -W -n $pkg/$pkg.watch.MainActivity >/dev/null; sleep 4
# A simulated watch sometimes starts without a network. Then nothing after this could work.
for _ in 1 2 3 4 5; do
  waitlog "watch button: Hello" 15 && break
  say "no hello yet: $($W shell ip -4 addr show 2>&1 | grep -o "inet [0-9./]*" | tr '\n' ' ') $($P shell cat /proc/net/tcp6 /proc/net/tcp 2>/dev/null | grep -c ":225C 0")"
  $W shell am force-stop $pkg; $W shell svc wifi disable; sleep 3; $W shell svc wifi enable; $W shell cmd connectivity airplane-mode enable; sleep 3; $W shell cmd connectivity airplane-mode disable; $W shell svc data enable; sleep 12
  $W shell am start -n $pkg/$pkg.watch.TestPhoneActivity >/dev/null; sleep 2; $W shell am start -W -n $pkg/$pkg.watch.MainActivity >/dev/null
done
waitlog "watch button: Hello" 5 && pass "the watch says hello" || { fail "no hello from the watch"; shot no-hello; say "SOMETHING FAILED"; exit 0; }
sees "Hold to listen, tap to talk" "front page is ready"; shot 1-home
if [ -z "$ONLY_UPDATES" ]; then # what follows can be left out while working on updates, see kish.yml
$W shell input swipe 227 350 227 80 300; sleep 1; shot 1b-lower; top
$W shell input swipe 227 230 227 60 200; sleep 1; top; waitlog "watch button: Talk" 2 && fail "scrolling over the microphone starts a call" || pass "scrolling over the microphone isn't a press"
tap Talk
waitlog "phase: Talking" 60 && pass "talk button starts a call with the phone's screen off" || fail "talk button"
shot 2-call
sees "Fake answer 1" "the answer is on the wrist" 30; shot 3-answer
for _ in $(seq 40); do grep -q "photo question" "$out/results.txt" && break; sleep 1; done
sleep 3; shot 4-photo; sees "What the glasses saw" "the photo is on the wrist" 10
sees "Text Ravi Landlord?" "a text waits for a yes on the wrist" 50; shot 5-text
[ -z "$($P shell content query --uri content://sms/sent --projection body | grep 'two days late')" ] && pass "nothing is sent before the yes" || fail "sent too early"
tap Send; sleep 3; shot 6-sent
$P shell content query --uri content://sms/sent --projection address:body | grep -q "5551234.*rent will be two days late" && pass "Send on the watch sends the text" || fail "text not sent"
sees "Open on phone" "a booking can be opened from the wrist" 40; shot 7-booking
tap "Stop talking"; for _ in $(seq 30); do grep -q "Stop on the watch ends" "$out/results.txt" && break; sleep 1; done
for _ in $(seq 40); do [ "$(logs | grep -o "phase: [A-Za-z]*" | tail -1)" = "phase: Ready" ] && break; sleep 1; done; $W shell input keyevent KEYCODE_BACK; sleep 1; top
sound words.raw
xy=$(at Talk); $W shell input swipe $xy $xy 9000 & sleep 4; shot 15-holding; wait %% 2>/dev/null || sleep 6
for _ in $(seq 40); do grep -q "^HELD" "$out/results.txt" && break; sleep 1; done; shot 16-held-answer
sees "WHAT TIME DOES THE SHOP CLOSE" "the answer after holding is on the wrist" 10
$W shell input keyevent KEYCODE_BACK; for _ in $(seq 40); do [ "$(logs | grep -o "phase: [A-Za-z]*" | tail -1)" = "phase: Ready" ] && break; sleep 1; done; sound siren.raw
# Turns the simulated wrist back and forth.  wrist how-often
wrist() { python3 - "$1" <<'P'
import os, socket, sys, time
s = socket.create_connection(("127.0.0.1", 5560)); time.sleep(0.5); s.recv(9999)
p = os.path.expanduser("~/.emulator_console_auth_token")
s.sendall(("auth " + open(p).read().strip() + "\n").encode()); time.sleep(0.5)
s.sendall(b"sensor status\n"); time.sleep(0.5); print([l for l in s.recv(9999).decode().splitlines() if "gyro" in l])
# Waits for each answer: a busy emulator would otherwise skip some turns.
s.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1); s.settimeout(2); began = time.time(); took = []
def turn(v):
    s.sendall(f"sensor set gyroscope {v}:0:0\n".encode())
    try: s.recv(9999)
    except TimeoutError: pass
    took.append(round(time.time() - began, 2))
for i in range(int(sys.argv[1])): turn(9 if i % 2 else -9); time.sleep(0.13)
turn(0); print("turned at", took)
P
}
mine() { $W logcat -d -s KishWatch:I | grep -c "$1"; }
# Twists twice, and again if the simulated wrist didn't move: while the picture stands still, the emulator passes its sensors on only once
# a second, so eight turns arrive as one. (Measured: whenever the turns arrived, Kish felt them.)
twist() { local n; n=$(mine "yes in three seconds"); for _ in $(seq 14); do wrist 8; for _ in 1 2 3 4; do [ "$(mine "yes in three seconds")" -gt "$n" ] && return 0; sleep 0.5; done; sleep 2; done; return 1; }
wrist 8; { waitlog "watch button: Listen" 6 || { wrist 8; waitlog "watch button: Listen" 6; } || { wrist 8; waitlog "watch button: Listen" 8; }; } && pass "two shakes start listening" || fail "shaking does nothing"
sleep 3; shot 17-listening
for _ in $(seq 45); do grep -q "names a sound" "$out/results.txt" && break; sleep 1; done; shot 18-sound
sees "WHAT WAS THAT SOUND?" "the sound is named on the wrist" 10
$W shell input keyevent KEYCODE_HOME; sleep 30; waitlog "phase: Ready" 5
before=$(logs | grep -c "watch button: Listen")
$W shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $pkg/$pkg.watch.MainActivity >/dev/null; sleep 4; shot 19-opened
[ "$(logs | grep -c "watch button: Listen")" -gt "$before" ] && pass "opening Kish with a knock-knock starts listening" || fail "opening doesn't listen"
sleep 14; shot 20-nothing-heard
fi
quiet() { $W shell "am start -n $pkg/$pkg.watch.TestPhoneActivity --es ask '$1'" >/dev/null; }
if [ -z "$ONLY_UPDATES" ]; then
quiet "ಕನ್ನಡ dalli helu"; sees "ನಮಸ್ಕಾರ" "a quiet question is answered in Kannada" 30; shot 8-kannada
quiet "Call Ravi"; sees "Call Ravi Landlord?" "a call waits for a yes" 20; shot 9-call-ravi; tap Cancel; sleep 2; shot 9b-cancelled
$P shell dumpsys telecom | grep -q "tel:5551234\|5551234" && fail "called anyway" || pass "Cancel means no call"
# The buttons nothing above has pressed.
home; tap "Earlier answers"; sleep 1; shot 9f-earlier; ui | grep -q "Earlier answers" && fail "earlier answers can be opened" || pass "earlier answers can be opened"
home; press "What am I looking at?" Look "the eye button asks what you see"; sees "What the glasses saw" "and its photo comes to the wrist" 40
tap "Ask more"; typing "Ask more opens the keyboard" 9c-ask-more
home; tap "Ask quietly"; typing "the keyboard button opens the keyboard" 9d-keyboard
home; tap "Mode: Assistant"; sees "Translator" "the modes open" 8; press Cooking Mode "a mode can be picked"
home; tap "Mode: Cooking"; press Assistant Mode "and changed back"
quiet "Set a timer for five minutes"; sees "Timer set for 5 minutes" "a longer timer" 15; home; press Cancel CancelTimers "a timer can be cancelled"
quiet "Tell me when my taxi shows up"; sleep 3; home; press "Stop watching" StopWatching "watching can be stopped"
home; press "Make notes" Notes "notes can be started from the watch"; home; sees "Making notes" "and it says so" 8; shot 9n-notes; press "Finish the notes" Notes "and finished"
home; press "Check for updates" LookForUpdate "it looks for updates when asked"
home; tap "Listen on opening: on"; sees "Listen on opening: off" "listening on opening can be switched off" 6; tap "Listen on opening: off"; sees "Listen on opening: on" "and on again" 6
home; press Talk Talk "talk once more"; waitlog "phase: Talking" 5; sleep 6; press Stop Stop "Stop ends the call"; for _ in $(seq 30); do [ "$(logs | grep -o "phase: [A-Za-z]*" | tail -1)" = "phase: Ready" ] && break; sleep 1; done
quiet "Text the landlord that rent is two days late"; sees "Text Ravi Landlord?" "a text to change" 20; tap Change; typing "Change opens the keyboard" 9e-change; tap Cancel
# A yes from the wrist: twisted twice while the text is on the screen, with three seconds to stop it.
texts() { $P shell content query --uri content://sms/sent --projection body | grep -c "Row:"; }; had=$(texts); listened=$(logs | grep -c "watch button: Listen")
quiet "Text the landlord that rent is two days late"; sees "Or twist your wrist twice" "a short text can be agreed to from the wrist" 25; shot 9j-twist; sleep 2
# "Tap to stop" is where "Send" was. Reading the screen would take most of the three seconds, so this taps there straight away.
send=$(at Send); twist && pass "twisting twice starts it" || fail "the twist did nothing"
$W shell input tap $send; shot 9k-agreeing; sleep 5; [ "$(mine stopped)" = 1 ] && pass "a tap stops it" || fail "the tap didn't stop it"
[ "$(texts)" = "$had" ] && pass "stopped in time, nothing is sent" || fail "sent although it was stopped"
[ "$(mine "yes in three seconds")" = 1 ] || fail "one twist started $(mine "yes in three seconds") times"
sleep 1; twist; sleep 1; shot 9l-agreeing; sleep 6; [ "$(texts)" = "$((had + 1))" ] && pass "twisting twice sends it, once" || { fail "the twist didn't send it"; shot 9l-not-sent; }
[ "$(logs | grep -c "watch button: Listen")" = "$listened" ] && pass "and it didn't start listening instead" || fail "the twist also started listening"
# Slides, with a laptop paired.
$P shell am start -W -n $pkg/.MainActivity --es pc 10.0.2.2 >/dev/null; $P shell input keyevent KEYCODE_HOME; home; tap Slides; sees "Or flick your wrist once for the next one" "the slides open" 8; shot 9m-slides
press Next Slide "a slide from the button"; n=$(logs | grep -c "watch button: Slide"); sleep 2; for _ in $(seq 8); do wrist 2; sleep 3; [ "$(logs | grep -c "watch button: Slide")" -gt "$n" ] && break; done; [ "$(logs | grep -c "watch button: Slide")" = "$((n + 1))" ] && pass "one flick is one slide" || fail "a flick gave $(($(logs | grep -c "watch button: Slide") - n)) slides"
press Back Slide "and back"; $W shell input keyevent KEYCODE_BACK; sleep 1
# The tile, and the buttons in a notification while Kish is closed.
$W shell input keyevent KEYCODE_HOME; sleep 2; n=$(logs | grep -c "watch button: Talk"); $W shell am start -n $pkg/$pkg.watch.MainActivity --ez talk true >/dev/null; sleep 6
[ "$(logs | grep -c "watch button: Talk")" -gt "$n" ] && pass "the tile starts a call" || fail "the tile starts a call"; press Stop Stop "and Stop ends that one too"
for _ in $(seq 30); do [ "$(logs | grep -o "phase: [A-Za-z]*" | tail -1)" = "phase: Ready" ] && break; sleep 1; done
$W shell input keyevent KEYCODE_HOME; sleep 2; quiet "Text the landlord that rent is two days late"; for s in $(seq 20); do $W shell dumpsys notification --noredact | grep -q "Text Ravi Landlord?" && break; sleep 1; done
[ "$s" -lt 20 ] && pass "a text that waits for a yes comes to the watch as a notification, after $s s" || { fail "no notification about the text"; logs | tail -15; $W logcat -d | grep -i "froz\|freez\|hermesglasses" | tail -40 | cut -c1-200; }
card() { say "card $1: $($W shell dumpsys notification --noredact | sed -n '/Notification List/,/^  *$/p' | grep -c "Text Ravi Landlord?") on the list, $($W logcat -d -b events | grep "notification_cancel\|notification_canceled" | grep hermesglasses | tail -2 | cut -c1-230 | tr '\n' ' ')"; }
card "at once"; sleep 7; shot 9g-notified; card "after 7 s" # it slides in first, and a swipe right then would throw it away
# A slow watch sometimes misses the swipe, or takes a while before its list can be read.
for _ in 1 2 3 4 5 6; do
  $W shell input swipe 227 430 227 90 200
  for _ in 1 2 3; do sleep 2; xy=$(at "Text Ravi Landlord?"); [ -n "$xy" ] && [ "$xy" != None ] && break 2; done
  card "after a swipe"; shot 9h-swiped; $W shell input keyevent KEYCODE_HOME; sleep 2
done; shot 9h-notifications
tap "Text Ravi Landlord?"; sleep 2; shot 9i-notification; press Cancel No "Cancel in a notification reaches the phone"; $W shell input keyevent KEYCODE_HOME; sleep 1; home
quiet "Set a timer for twenty seconds"; sees "Timer set for 20 seconds" "timer from the watch" 15; $W shell input keyevent KEYCODE_BACK; sleep 1; shot 10-home-timer
$W shell input swipe 227 350 227 80 300; sleep 1; shot 10b-timer
$W shell input keyevent KEYCODE_HOME; sleep 22
$W shell dumpsys notification --noredact | grep -q "timer has finished" && pass "the wrist buzzes when Kish isn't open" || fail "no alert on the watch"; shot 11-alert
$P shell cmd time_zone_detector set_auto_detection_enabled false >/dev/null 2>&1; $P shell setprop persist.sys.timezone "$(cat /etc/timezone 2>/dev/null || echo Etc/UTC)"; $P shell am broadcast -a android.intent.action.TIMEZONE_CHANGED >/dev/null 2>&1
$W shell am start -n $pkg/$pkg.watch.MainActivity >/dev/null; sleep 2; quiet "Remind me to stretch in a minute"; sees "Reminder:" "a reminder shows its exact time" 25; shot 10c-reminder
waitlog "reminders: 1 set" 5 && pass "asks again until the phone really has the reminder" || fail "the reminder isn't on the phone"
$P shell dumpsys alarm | grep -A3 "hermesglasses.RING" | grep -q . && pass "Android's alarm clock has it" || fail "no alarm set"
$W shell input keyevent KEYCODE_HOME; waitlog "reminder rings" 110 && pass "the reminder rings on time" || fail "the reminder didn't ring"; sleep 4
$P shell dumpsys notification --noredact | grep -q "stretch" && pass "reminder on the phone" || fail "no reminder on the phone"
$W shell dumpsys notification --noredact | grep -q "stretch" && pass "reminder on the wrist" || fail "no reminder on the watch"; shot 11b-reminder
$W shell am broadcast -a com.google.android.wearable.app.DEBUG_SURFACE --es operation add-tile --ecn component $pkg/$pkg.watch.TalkTile; sleep 4
$W shell am broadcast -a com.google.android.wearable.app.DEBUG_SYSUI --es operation show-tile --ei index 0; sleep 6; shot 12-tile
fi
# A newer version, fetched by the phone and installed by the watch itself.
code() { $1 shell dumpsys package $pkg | grep -m1 -o "versionCode=[0-9]*" | cut -d= -f2; }
next=$(python3 -c "import json,sys; print(json.load(open(sys.argv[1]))['code'])" "$(dirname "$3")/next/version.json")
mkdir -p /tmp/srv/latest/download /tmp/srv/download/kish-$next; cp "$(dirname "$3")"/next/* /tmp/srv/download/kish-$next/; cp "$(dirname "$3")/next/version.json" /tmp/srv/latest/download/
nohup python3 -m http.server 9140 -d /tmp/srv > "$out/server.log" 2>&1 &
$W shell input keyevent KEYCODE_BACK; $W shell input keyevent KEYCODE_HOME; sleep 2
$W shell appops set $pkg REQUEST_INSTALL_PACKAGES allow
$W shell am start -W -n $pkg/$pkg.watch.MainActivity >/dev/null; sleep 4; $W shell input keyevent KEYCODE_BACK; sleep 1; $W shell am start -W -n $pkg/$pkg.watch.MainActivity >/dev/null; sleep 2 # away from the last answer
$P shell input keyevent KEYCODE_WAKEUP; $P shell wm dismiss-keyguard; $P shell am start -n $pkg/.MainActivity --es updates http://10.0.2.2:9140/ >/dev/null
sees "Update ready" "a new version pops up on the watch" 40; sleep 4; shot 21-update; $P exec-out screencap -p > "$out/p-update.png"
tap Update 420; sleep 2; shot 22-updating
for _ in $(seq 90); do [ "$(code "$W")" = "$next" ] && break; sleep 1; done
[ "$(code "$W")" = "$next" ] && pass "Update on the watch installs the new version" || { fail "the watch is still $(code "$W"), not $next"; shot 23-not-updated; }
$W shell am start -n $pkg/$pkg.watch.TestPhoneActivity >/dev/null; sleep 3; $W shell am start -W -n $pkg/$pkg.watch.MainActivity >/dev/null; sleep 8; shot 24-after-update
ui | grep -q "Update ready" && fail "still offers the version it has" || pass "the new version doesn't offer itself again"
$P shell am start -n $pkg/.MainActivity --ez install true >/dev/null; sleep 6; $P exec-out screencap -p > "$out/p-allow.png"
$P shell appops set $pkg REQUEST_INSTALL_PACKAGES allow; $P shell input keyevent KEYCODE_HOME; sleep 1
$P shell am start -n $pkg/.MainActivity --es updates http://10.0.2.2:9140/ >/dev/null; sleep 4; $P shell am start -n $pkg/.MainActivity --ez install true >/dev/null
for _ in $(seq 90); do [ "$(code "$P")" = "$next" ] && break; sleep 1; done; sleep 4
[ "$(code "$P")" = "$next" ] && pass "Update on the phone installs the new version" || { fail "the phone is still $(code "$P"), not $next"; $P exec-out screencap -p > "$out/p-not-updated.png"; }
$P shell dumpsys notification --noredact | grep -q "Kish is updated to" && pass "says it's updated" || fail "no word after the update"
$P shell am start -W -n $pkg/.TestWatchActivity >/dev/null; $P shell am start -W -n $pkg/.MainActivity --es preview http://10.0.2.2:9130 >/dev/null; sleep 5; $P exec-out screencap -p > "$out/p-after.png"
$W shell am force-stop $pkg; $W shell wm size 432x432; sleep 3 # the 40 mm watch
$W shell am start -n $pkg/$pkg.watch.TestPhoneActivity >/dev/null; sleep 2; $W shell am start -W -n $pkg/$pkg.watch.MainActivity >/dev/null; sleep 4; shot 13-small-home
$W shell input swipe 216 330 216 60 300; $W shell input swipe 216 330 216 60 300; $W shell input swipe 216 330 216 60 300; sleep 1; shot 13b-small-end
quiet "Text the landlord that rent is late"; sees "Text Ravi Landlord?" "fits the 40 mm watch" 20; shot 14-small-text; tap Cancel 400
for d in "$P" "$W"; do $d logcat -b crash -d | grep -A25 "Process: $pkg\|>>> $pkg"; done > "$out/crash.txt"
[ -s "$out/crash.txt" ] && fail "an app crashed" || pass "no crashes on either"
logs | tail -150 > "$out/app.log"; $W logcat -d | grep -i "hermesglasses\|TileService" | tail -60 >> "$out/app.log"
[ $ok = 0 ] && ! grep -q "^FAIL" "$out/results.txt" && say "ALL PASSED" || say "SOMETHING FAILED"
exit 0

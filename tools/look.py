"""Walks through the app on an emulator and takes pictures. All the data here is made up.

usage: look.py OLD.apk NEW.apk OUT_DIR
"""
import math
import os
import re
import sqlite3
import struct
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

from PIL import Image

OLD, NEW, OUT = sys.argv[1:4]
PKG = "ci.aidibi.cap"
count = 0


def adb(*a, check=False, raw=False):
    r = subprocess.run(["adb", *a], capture_output=True, timeout=120)
    if check and r.returncode:
        raise RuntimeError(r.stderr.decode()[:500])
    if raw:
        return r.stdout
    return r.stdout.decode(errors="replace") + (r.stderr.decode(errors="replace") if a[0] == "install" else "")


def sh(cmd):
    return adb("shell", cmd)


def shot(name):
    global count
    count += 1
    png = f"/tmp/{count}.png"
    open(png, "wb").write(adb("exec-out", "screencap", "-p", raw=True))
    im = Image.open(png).convert("RGB")
    im.resize((im.width // 2, im.height // 2), Image.LANCZOS).save(f"{OUT}/{count:02d}-{name}.jpg", quality=80)
    crashes(name)


seen = set()


def crashes(where):
    for line in adb("logcat", "-d", "-b", "crash", "-v", "raw").splitlines():
        if line not in seen and ("Exception" in line or "Error" in line or PKG in line):
            seen.add(line)
            print(f"CRASH at {where}: {line[:200]}")


def nodes():
    for _ in range(3):
        sh("uiautomator dump /sdcard/u.xml")
        x = adb("exec-out", "cat", "/sdcard/u.xml")
        if x.startswith("<?xml"):
            return [n.attrib for n in ET.fromstring(x).iter("node")]
        time.sleep(1)
    return []


def box(n):
    return [int(v) for v in re.findall(r"-?\d+", n["bounds"])]


def find(text, exact=False):
    for n in nodes():
        for t in (n.get("text", ""), n.get("content-desc", "")):
            t = t.replace("\u2068", "").replace("\u2069", "").replace("\u200e", "").replace("\u200f", "")
            if t == text or (not exact and text in t):
                return n
    return None


def tap(text, exact=False, hold=False, at=(0.5, 0.5)):
    for _ in range(9):
        n = find(text, exact)
        if n:
            l, t, r, b = box(n)
            if b - t > 20 and b < 2330:
                x, y = l + (r - l) * at[0], t + (b - t) * at[1]
                sh(f"input swipe {x} {y} {x} {y} 900" if hold else f"input tap {x} {y}")
                time.sleep(1.5)
                return True
        sh("input swipe 540 1700 540 900 300")
        time.sleep(0.8)
    print(f"NOT FOUND: {text}")
    return False


def scroll(name, most=8):
    """The whole screen, picture by picture."""
    last = None
    for i in range(most):
        now = [(n["text"], n["bounds"]) for n in nodes()]
        if now == last:
            return
        last = now
        shot(f"{name}-{i + 1}")
        sh("input swipe 540 1500 540 500 700") # above the bar at the bottom
        time.sleep(1.2)


def start(screen, extras="", wait=4):
    print(sh(f"am start -S -n {PKG}/.{screen} {extras}" if screen == "MainActivity" else f"am start -f 0x10008000 -n {PKG}/.{screen} {extras}").strip())
    time.sleep(wait)


def back():
    sh("input keyevent 4")
    time.sleep(1.5)


def clock(stamp):
    sh("settings put global auto_time 0")
    print("date", sh(f"date {stamp}").strip())
    sh("am broadcast -a android.intent.action.TIME_SET")


def db(work):
    """Changes the app's database from here, the app being stopped."""
    sh(f"am force-stop {PKG}")
    path = f"/data/data/{PKG}/databases/cap.db"
    for end in ("", "-wal", "-shm", "-journal"):
        subprocess.run(["rm", "-f", "/tmp/cap.db" + end])
        adb("pull", path + end, "/tmp/cap.db" + end)
    c = sqlite3.connect("/tmp/cap.db")
    out = work(c)
    c.commit()
    c.execute("PRAGMA wal_checkpoint(TRUNCATE)")
    c.execute("PRAGMA journal_mode=DELETE")
    c.close()
    owner = sh(f"stat -c %u:%g /data/data/{PKG}").strip()
    sh(f"rm -f {path}-wal {path}-shm {path}-journal")
    adb("push", "/tmp/cap.db", path)
    sh(f"chown {owner} {path}; chmod 660 {path}; restorecon {path}")
    return out


def yesterday(c):
    print("schema", c.execute("PRAGMA user_version").fetchone())
    d = "2026-12-22"
    c.execute("DELETE FROM days")
    c.execute("INSERT INTO days(date,practice_sec,spoken_sec,words,pauses,done_steps,lesson_id,mission_used) VALUES(?,2400,300,420,12,'LESSON,MON_JOUR,LISTEN,TALK,RACONTE,REVIEW,MISSION',1,1)", (d,))
    for i in range(1, 9):
        c.execute("INSERT OR REPLACE INTO cards VALUES(?,?,?)", (f"l1-{i:02d}", 1 if i % 2 else 2, "2026-12-23" if i % 2 else "2026-12-25"))
    for i, (fr, ar) in enumerate([("Demain, on commence le remblai au PK 12.", "غداً نبدأ الردم عند الكيلومتر 12."), ("Les essais de compactage sont conformes.", "اختبارات الدمك مطابقة.")]):
        c.execute("INSERT OR REPLACE INTO extra_chunks VALUES(?,?,?,'TALK',NULL)", (f"mj-{d}-{i}", fr, ar))
        c.execute("INSERT OR REPLACE INTO cards VALUES(?,1,?)", (f"mj-{d}-{i}", "2026-12-23"))
    c.execute("INSERT INTO sessions(id,date,kind,scenario_id,started,ended,active_sec) VALUES(1,?,'TALK','laboratoire-essais',1,NULL,610)", (d,))
    talk = [(0, "Bonjour, vous avez les résultats des essais ?", "صباح الخير، هل لديك نتائج الاختبارات؟"), (1, "Oui, le compactage est bon, on fait chaque 20 mètres", ""),
            (0, "Très bien. Et la teneur en eau ?", "جيد جداً. ونسبة الرطوبة؟"), (1, "Elle est conforme, je envoyer le rapport demain", "")]
    for me, fr, ar in talk:
        c.execute("INSERT INTO turns(session_id,from_me,fr,ar,unclear) VALUES(1,?,?,?,?)", (me, fr, ar, "chaque" if me else ""))
    c.execute("INSERT INTO raconte VALUES(?,?,'')", (d, "Aujourd'hui je visite le chantier avec le chef et on a fait les essais."))
    print("scenarios used:", c.execute("SELECT scenario_id FROM sessions").fetchall())


def after(c):
    print("schema", c.execute("PRAGMA user_version").fetchone())
    for t in ("days", "cards", "extra_chunks", "sessions", "turns", "raconte", "tries", "bad_answers", "listen_day"):
        print(t, c.execute(f"SELECT COUNT(*) FROM {t}").fetchone()[0], c.execute(f"SELECT * FROM {t} LIMIT 3").fetchall())


def tries(c):
    d = "2026-12-23"
    rows = [("lesson", 101, "Je travaille ici.", "Je travaille ici", 1, "ok", "", ""),
            ("monjour", 0, "Je vous envoie les profils en long.", "Je vous ai envoyé les profils longs", 1, "error", "Je vous envoie les profils en long.", "قلتَ «أرسلتُ لكم» والمطلوب «أرسل لكم». والمصطلح الثابت هو profil en long."),
            ("monjour", 0, "Les ouvrages d'art sont finis.", "Les ouvrages de Man sont finis", 1, "check", "", "قد يكون الهاتف سمع كلمة مكان أخرى.")]
    for k, l, t, h, f, v, b, w in rows:
        c.execute("INSERT INTO tries(date,ts,kind,lesson_id,target_fr,heard_fr,verdict,better_fr,why_ar) VALUES(?,1,?,?,?,?,?,?,?)", (d, k, l, t, h, v, b, w))


def tone():
    """A quiet hum in place of the night voice."""
    n = 24000 * 8
    data = b"".join(struct.pack("<h", int(2000 * math.sin(i / 20))) for i in range(n))
    open("/tmp/today.wav", "wb").write(b"RIFF" + struct.pack("<I", 36 + len(data)) + b"WAVEfmt " + struct.pack("<IHHIIHH", 16, 1, 1, 24000, 48000, 2, 16) + b"data" + struct.pack("<I", len(data)) + data)
    sh(f"mkdir -p /data/data/{PKG}/files/night")
    adb("push", "/tmp/today.wav", f"/data/data/{PKG}/files/night/today.wav")
    owner = sh(f"stat -c %u:%g /data/data/{PKG}").strip()
    sh(f"chown -R {owner} /data/data/{PKG}/files; restorecon -R /data/data/{PKG}/files")


def step(name, work):
    print(f"== {name}")
    try:
        work()
    except Exception as e:
        print(f"FAILED {name}: {e!r}")
    crashes(name)


adb("root")
time.sleep(3)
adb("wait-for-device")
sh("setprop persist.sys.timezone Africa/Abidjan")
sh("settings put system screen_off_timeout 1800000; svc power stayon true; wm dismiss-keyguard; settings put global window_animation_scale 0; settings put global transition_animation_scale 0")
clock("122222502026.00")


def old():
    print(adb("install", "-g", OLD))
    start("MainActivity", wait=8)
    shot("old-first")
    db(yesterday)
    start("MainActivity", wait=6)
    shot("old-day")
    sh(f"am force-stop {PKG}")


def update():
    clock("122308302026.00")
    print(adb("install", "-r", "-g", NEW))
    time.sleep(3)
    start("MainActivity", wait=8)
    scroll("home")
    print(sh(f"dumpsys alarm | grep -A6 'RTC_WAKEUP.*{PKG}' | head -60"))


def lesson():
    start("LessonActivity", "--ei lesson 101")
    scroll("lesson101", 12)
    start("LessonActivity", "--ei lesson 109 --ez review true")
    scroll("lesson109-again", 12)
    back()
    back()


def words():
    start("LessonActivity", "--ei lesson 1 --ez review true")
    tap("J'ai besoin du fichier", at=(0.4, 0.5))
    shot("word")
    tap("J'ai besoin du fichier", at=(0.8, 0.5), hold=True)
    shot("word-held")
    back()
    start("ListenActivity")
    tap("لماذا هكذا")
    shot("why")
    sh("input swipe 540 1900 540 700 500")
    time.sleep(1)
    shot("why-2")
    back()
    back()


def lists():
    start("LessonsActivity")
    scroll("lessons", 6)
    back()
    start("DayActivity", "--es shownDay 2026-12-22")
    scroll("day22", 6)
    back()
    start("MonJourActivity")
    scroll("monjour", 3)
    back()
    start("ListenActivity")
    scroll("listen", 3)
    back()
    start("ReviewActivity")
    scroll("review", 2)
    back()
    start("SettingsActivity")
    scroll("settings", 5)
    back()


def tabs():
    start("MainActivity")
    for name in ("المفردات", "التقدم", "التقدّم"):
        if find(name, True):
            tap(name, True)
            scroll("tab-" + ("lexicon" if name == "المفردات" else "progress"), 4)


def judged():
    db(tries)
    start("DayActivity", "--es shownDay 2026-12-23")
    scroll("day23", 4)
    back()


def night():
    start("NightActivity")
    shot("night")
    tap("ابدأ")
    time.sleep(3)
    shot("night-no-key")
    tone()
    start("NightActivity")
    tap("15", True)
    tap("ابدأ")
    time.sleep(4)
    shot("night-playing")
    print(sh(f"dumpsys activity services {PKG} | grep -E 'isForeground|foregroundId|types' "))
    print(sh("dumpsys media.audio_flinger | grep -c -i 'active.*yes'"))
    sh("svc power stayon false; input keyevent 26")
    time.sleep(40)
    print("screen", sh("dumpsys power | grep mWakefulness="))
    print(sh(f"dumpsys power | grep -i -A12 'Wake Locks' | head -16"))
    print("players", sh("dumpsys audio | grep -A12 'players:' | grep -i 'started' | head"))
    sh("input keyevent 224; svc power stayon true; wm dismiss-keyguard; cmd statusbar expand-notifications")
    time.sleep(2)
    shot("night-notification")
    sh("cmd statusbar collapse")
    start("NightActivity")
    tap("إيقاف")
    time.sleep(2)
    shot("night-stopped")
    print("left over", sh(f"dumpsys activity services {PKG} | grep -c ServiceRecord"))
    back()


def evening():
    def done(c):
        c.execute("DELETE FROM days WHERE date='2026-12-23'")
        c.execute("INSERT INTO days(date,practice_sec,done_steps,lesson_id) VALUES('2026-12-23',900,'LESSON,MON_JOUR,TALK,RACONTE,REVIEW',101)")
    db(done)
    start("MainActivity", wait=5)
    scroll("home-evening")
    sh("input keyevent 3")
    clock("122312592026.40")
    time.sleep(45)
    print("noon", sh("date"), sh(f"dumpsys notification --noredact | grep -E 'android.title=|android.text=|android.bigText=' | head -12"))
    sh("cmd statusbar expand-notifications")
    time.sleep(2)
    shot("noon")
    sh("cmd statusbar collapse")
    clock("122320292026.40")
    time.sleep(45)
    print("evening", sh("date"), sh(f"dumpsys notification --noredact | grep -E 'android.title=|android.text=|android.bigText=' | head -12"))
    sh("cmd statusbar expand-notifications")
    time.sleep(2)
    shot("evening")
    sh("cmd statusbar collapse")


def dark():
    sh("cmd uimode night yes")
    start("LessonActivity", "--ei lesson 105 --ez review true")
    scroll("dark-lesson105", 4)
    back()
    start("MainActivity")
    shot("dark-home")
    sh("cmd uimode night no")


for name, work in [("old", old), ("update", update), ("check", lambda: db(after)), ("lesson", lesson), ("words", words), ("lists", lists), ("tabs", tabs),
                   ("judged", judged), ("night", night), ("evening", evening), ("dark", dark), ("end", lambda: db(after))]:
    step(name, work)
print("pictures", count)

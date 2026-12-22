"""Installs the app on an emulator and takes a picture of the settings and the clock."""
import glob, os, re, subprocess, sys, time
apk, out = glob.glob(sys.argv[1] + "/Klokko-*.apk")[0], sys.argv[2]
os.makedirs(out, exist_ok=True)
APP = "io.github.vkardin.klokko"
def adb(*a): return subprocess.run(["adb", *a], capture_output=True, encoding="utf-8", errors="replace").stdout
def shot(name): open(f"{out}/{name}.png", "wb").write(subprocess.run(["adb", "exec-out", "screencap", "-p"], capture_output=True).stdout)
def tap(text):
    for i in range(8):
        adb("shell", "uiautomator", "dump", "/sdcard/ui.xml")
        for n in re.findall(r"<node [^>]*>", adb("shell", "cat", "/sdcard/ui.xml")):
            if f'text="{text}' in n:
                x1, y1, x2, y2 = map(int, re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n).groups())
                if y2 < 2250:
                    adb("shell", "input", "tap", str((x1 + x2) // 2), str((y1 + y2) // 2)); time.sleep(3)
                    return True
        adb("shell", "input", "swipe", "500", "1700", "500", "1000", "300"); time.sleep(1)
    print("not found:", text, flush=True)
adb("install", "-r", "-g", apk)
adb("shell", "cmd", "locale", "set-app-locales", APP, "--locales", "ru")
adb("shell", "am", "start", "-W", "-n", APP + "/.SettingsActivity"); time.sleep(10)
shot("1-home")
adb("shell", "input", "swipe", "500", "1700", "500", "500", "300"); time.sleep(2); shot("2-menu")
for i, name in enumerate(sys.argv[3:] or ["Доступы", "Циферблаты", "Страницы", "Виджеты и", "Ночной"]):
    adb("shell", "am", "force-stop", APP); adb("shell", "am", "start", "-W", "-n", APP + "/.SettingsActivity"); time.sleep(5)
    if tap(name): shot(f"{i + 3}-section")
adb("shell", "am", "start", "-W", "-n", APP + "/.StandbyActivity"); time.sleep(8); shot("9-clock")
log = adb("logcat", "-d", "-b", "crash")
open(out + "/crash.txt", "w").write(log)
sys.exit(1 if APP in log else 0)

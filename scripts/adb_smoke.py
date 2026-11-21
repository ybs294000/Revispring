"""Physical-tap smoke test on an emulator; never clears or uninstalls user data.

Install the debug APK first. Requires adb and a booted, explicitly selected emulator.
Uses the optional in-app science sample. Checks process-death resume and all 3 types.
"""
import argparse
import os
from pathlib import Path
import re
import shutil
import subprocess
import time
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("--serial", required=True)
parser.add_argument("--app-id", default="com.studyapp.android")
parser.add_argument("--adb", default=shutil.which("adb"))
parser.add_argument("--capture-dir", type=Path)
args = parser.parse_args()
if not args.adb:
    sdk = os.environ.get("ANDROID_HOME")
    args.adb = str(Path(sdk) / "platform-tools" / ("adb.exe" if os.name == "nt" else "adb")) if sdk else None
if not args.adb:
    parser.error("Set ANDROID_HOME or pass --adb")

def adb(*words):
    return subprocess.run([args.adb, "-s", args.serial, *words], check=True, capture_output=True, text=True, encoding="utf-8", timeout=35).stdout

if adb("shell", "getprop", "ro.kernel.qemu").strip() != "1":
    raise SystemExit("This smoke test is restricted to emulators.")

def tree():
    for attempt in range(5):
        try:
            adb("shell", "uiautomator", "dump", "/sdcard/studyapp-smoke.xml")
            return ET.fromstring(adb("shell", "cat", "/sdcard/studyapp-smoke.xml"))
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired, ET.ParseError):
            if attempt == 4: raise
            time.sleep(1)

def find(label, timeout=20):
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        root = tree()
        for node in root.iter("node"):
            if node.get("text") == label:
                return node
        time.sleep(0.2)
    raise AssertionError(f"Screen did not show {label!r}")

def tap(label):
    node = find(label)
    left, top, right, bottom = map(int, re.findall(r"\d+", node.get("bounds", "")))
    adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))

def capture(name):
    if args.capture_dir:
        args.capture_dir.mkdir(parents=True, exist_ok=True)
        adb("shell", "screencap", "-p", "/sdcard/studyapp-smoke.png")
        adb("pull", "/sdcard/studyapp-smoke.png", str(args.capture_dir / name))

adb("shell", "am", "start", "-f", "0x10008000", "-n", f"{args.app_id}/com.studyapp.android.MainActivity")
deadline = time.monotonic() + 30
while True:
    root = tree()
    labels = {n.get("text") for n in root.iter("node")}
    if "Try a sample quiz" in labels:
        tap("Try a sample quiz")
        break
    if "A little curiosity" in labels:
        break
    if time.monotonic() > deadline:
        raise AssertionError("Library did not finish loading")
    time.sleep(0.5)
tap("A little curiosity")
tap("Everyday science")
tap("Start quiz")
find("Mars")
capture("quiz.png")
tap("Mars")
time.sleep(0.5)
adb("shell", "am", "force-stop", args.app_id)
adb("shell", "am", "start", "-f", "0x10008000", "-n", f"{args.app_id}/com.studyapp.android.MainActivity")
tap("History")
tap("Everyday science")
find("Mars")
root = tree()
parents = {child: parent for parent in root.iter() for child in parent}
mars = next(n for n in root.iter("node") if n.get("text") == "Mars")
node = mars
selected = False
while node is not None:
    selected = selected or node.get("selected") == "true" or node.get("checked") == "true"
    node = parents.get(node)
assert selected, "Selected answer was lost across process restart"
print("PASS: physical selection persisted across process death", flush=True)
tap("Next")
tap("Solar")
tap("Wind")
tap("Next")
tap("False")
tap("Finish quiz")
tap("Confirm")
find("Quiz complete")
find("3 / 3 points")
capture("result.png")
print("PASS: physical taps completed single/multiple/true-false quiz with 3/3 points", flush=True)

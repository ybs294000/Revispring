"""Run maths or image-reader UI acceptance cases with opt-in captures on an existing test emulator.

Build debug + debugAndroidTest first. Regular Gradle tests do not write screenshots.
This explicit run verifies its JUnit summary and pulls fresh images before any uninstall.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import struct
import subprocess
from datetime import datetime, timezone

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser()
parser.add_argument("--serial", required=True)
parser.add_argument("--adb", type=Path)
parser.add_argument("--suite", choices=("maths", "images"), default="maths")
args = parser.parse_args()
sdk = Path(os.environ.get("ANDROID_SDK_ROOT") or os.environ.get("ANDROID_HOME") or str(Path(os.environ.get("LOCALAPPDATA", str(Path.home()))) / "Android/Sdk"))
adb = str(args.adb or sdk / "platform-tools" / ("adb.exe" if os.name == "nt" else "adb"))
package = "com.studyapp.android.debug"

def command(*parts, timeout=120):
    result = subprocess.run([adb, "-s", args.serial, *map(str, parts)], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout, check=True)
    return result.stdout.decode("utf-8", errors="replace")

assert command("shell", "getprop", "ro.kernel.qemu").strip() == "1" or command("shell", "getprop", "ro.boot.qemu").strip() == "1", "This fixture runner only operates on emulators."
sdk_level = int(command("shell", "getprop", "ro.build.version.sdk").strip())
apk = root / "app/build/outputs/apk/debug/app-debug.apk"
test_apk = root / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
assert apk.is_file() and test_apk.is_file(), "Build :app:assembleDebug :app:assembleDebugAndroidTest first."
run_id = datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S%f")
device_name = re.sub(r"[^A-Za-z0-9_.-]", "_", args.serial)
output = root / "artifacts/verification" / ("rich-math-manual" if args.suite == "maths" else "image-inspection-manual") / f"{run_id}-{device_name}"
output.mkdir(parents=True)
device_output = f"/sdcard/Android/media/{package}/additional_test_output/rich-{run_id}"
command("install", "-r", apk)
command("install", "-r", test_apk)
command("shell", "input", "keyevent", "KEYCODE_WAKEUP")
command("shell", "wm", "dismiss-keyguard")
command("shell", "mkdir", "-p", device_output)
command("shell", "chmod", "777", device_output)
test_class = "com.studyapp.android.RichMathFlowTest" if args.suite == "maths" else "com.studyapp.android.ImageStudyFlowTest"
capture_flag = "captureRichScreenshots" if args.suite == "maths" else "captureImageScreenshots"
expected_tests = 2 if args.suite == "maths" else 1
result = command("shell", "am", "instrument", "-w", "-r", "-e", "class", test_class, "-e", capture_flag, "true", "-e", "additionalTestOutputDir", device_output, package + ".test/androidx.test.runner.AndroidJUnitRunner", timeout=300)
(output / "instrumentation.log").write_text(result, encoding="utf-8")
assert re.search(r"OK\s*\(" + str(expected_tests) + r" tests?\)", result) and "FAILURES!!!" not in result, f"Visual acceptance cases failed; inspect {output / 'instrumentation.log'}"
names = ["image-inspector-large-landscape.png"] if args.suite == "images" else ["rich-maths-sky-light.png"]
if args.suite == "maths" and sdk_level >= 37:
    names += ["rich-maths-forest-dark.png", "rich-card-large-landscape.png"]
images = {}
for name in names:
    path = output / name
    command("pull", device_output + "/" + name, path)
    data = path.read_bytes()
    assert len(data) > 1000 and data.startswith(b"\x89PNG\r\n\x1a\n"), f"Missing/corrupt capture: {name}"
    width, height = struct.unpack_from(">II", data, 16)
    assert width > 100 and height > 100
    images[name] = {"width": width, "height": height, "sha256": hashlib.sha256(data).hexdigest()}
receipt = {"serial": args.serial, "sdk": sdk_level, "tests": expected_tests, "suite": args.suite, "apkSha256": hashlib.sha256(apk.read_bytes()).hexdigest(), "captures": images}
(output / "receipt.json").write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8")
print(f"PASS: {expected_tests} UI acceptance cases, {len(images)} fresh verified captures; {output}")

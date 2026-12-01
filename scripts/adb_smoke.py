"""Physical-tap smoke test on an emulator; never clears or uninstalls user data.

Requires adb, an installed APK and a booted, explicitly selected emulator.
Uses the optional in-app science sample. Checks process-death resume and all 3 types.
"""
import argparse
import json
import tempfile
import os
from pathlib import Path
import re
import shutil
import shlex
import subprocess
import time
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("--serial", required=True)
parser.add_argument("--expected-format-version", type=int, default=6, help="Shipping backup format; use 3 for the preserved public 1.2 APK")
parser.add_argument("--app-id", default="com.studyapp.android")
parser.add_argument("--adb", default=shutil.which("adb"))
parser.add_argument("--capture-dir", type=Path)
parser.add_argument("--workspace", action="store_true", help="Also exercise flashcard authoring and durable focus sessions")
parser.add_argument("--documents", action="store_true", help="Exercise system Downloads-provider JSON export and import; requires --workspace")
parser.add_argument("--timer-alert", action="store_true", help="API33+: verify a real one-minute notification after background process kill; requires --documents")
parser.add_argument("--from-stage", choices=["quiz", "workspace", "focus", "documents", "timer"], default="quiz", help="Resume after previously verified stages in an interrupted emulator run")
args = parser.parse_args()
if args.timer_alert and not args.documents:
    parser.error("--timer-alert requires --documents")
if args.documents and not args.workspace:
    parser.error("--documents requires --workspace")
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
            dumped = adb("shell", "uiautomator", "dump", "/sdcard/studyapp-smoke.xml")
            if "dumped to:" not in dumped.lower():
                raise RuntimeError("No fresh UI hierarchy was returned")
            return ET.fromstring(adb("shell", "cat", "/sdcard/studyapp-smoke.xml"))
        except (subprocess.CalledProcessError, subprocess.TimeoutExpired, ET.ParseError, RuntimeError):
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

def scroll_to(label):
    for _ in range(12):
        if any(n.get("text") == label for n in tree().iter("node")):
            return
        size = adb("shell", "wm", "size")
        width, height = map(int, re.findall(r"(\d+)x(\d+)", size)[-1])
        adb("shell", "input", "swipe", str(width // 2), str(height * 3 // 4), str(width // 2), str(height // 3), "300")
    raise AssertionError(f"Could not scroll to {label}")


def open_sample_subject():
    # A cold emulator can drop an initial touch while its window settles.
    # Retry real coordinates only when the library is still the active page.
    for attempt in range(3):
        tap("A little curiosity")
        try:
            find("Choose what you want to study.", timeout=5)
            return
        except AssertionError:
            if not any(n.get("text") == "Your library" for n in tree().iter("node")):
                raise
    raise AssertionError("Subject did not open after physical taps")

def capture(name):
    if args.capture_dir:
        args.capture_dir.mkdir(parents=True, exist_ok=True)
        adb("shell", "screencap", "-p", "/sdcard/studyapp-smoke.png")
        adb("pull", "/sdcard/studyapp-smoke.png", str(args.capture_dir / name))

if args.from_stage == "quiz":
    adb("shell", "am", "start", "-W", "-f", "0x10008000", "-n", f"{args.app_id}/com.studyapp.android.MainActivity")
    deadline = time.monotonic() + 30
    while True:
        root = tree()
        labels = {n.get("text") for n in root.iter("node")}
        if "Dismiss welcome" in labels:
            tap("Dismiss welcome")
            continue
        if "Try a sample quiz" in labels:
            tap("Try a sample quiz")
            break
        if "A little curiosity" in labels:
            break
        if time.monotonic() > deadline:
            raise AssertionError("Library did not finish loading")
        time.sleep(0.5)
    open_sample_subject()
    scroll_to("Everyday science")
    tap("Everyday science")
    scroll_to("Start quiz")
    tap("Start quiz")
    find("Mars")
    capture("quiz.png")
    tap("Mars")
    time.sleep(0.5)
    adb("shell", "am", "force-stop", args.app_id)
    adb("shell", "am", "start", "-W", "-f", "0x10008000", "-n", f"{args.app_id}/com.studyapp.android.MainActivity")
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

if args.workspace:
    def restart():
        adb("shell", "am", "force-stop", args.app_id)
        adb("shell", "am", "start", "-W", "-f", "0x10008000", "-n", f"{args.app_id}/com.studyapp.android.MainActivity")

    def enter(label, value, replace=False):
        root = tree()
        field = next((n for n in root.iter("node") if n.get("class") == "android.widget.EditText" and any(c.get("text") == label for c in n.iter("node"))), None)
        assert field is not None, f"Editable field missing: {label}"
        left, top, right, bottom = map(int, re.findall(r"\d+", field.get("bounds", "")))
        adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
        if replace:
            adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
            adb("shell", "input", "keyevent", *(["67"] * 100))
        adb("shell", "input", "text", value.replace(" ", "%s"))
        adb("shell", "input", "keyevent", "4")
        time.sleep(0.4)

    if args.from_stage in ("quiz", "workspace"):
        restart()
        open_sample_subject()
        tap("Flashcards")
        tap("New deck")
        deck_name = f"Smoke deck {int(time.time())}"
        enter("Name", deck_name)
        tap("Save")
        tap("Add card")
        enter("Front", "Where is DNA stored?")
        enter("Back", "Cell nucleus")
        scroll_to("Save")
        tap("Save")
        tap("Review due")
        tap("Reveal answer")
        find("Cell nucleus")
        scroll_to("Good · 1 day(s)")
        tap("Good · 1 day(s)")
        find("Session complete")
        restart()
        open_sample_subject()
        tap("Flashcards")
        scroll_to(deck_name)
        tap(deck_name)
        find("1 cards · 0 due")
        print("PASS: physical flashcard authoring/reveal/rating persisted across process death", flush=True)
    if args.from_stage in ("quiz", "workspace", "focus"):
        restart()
        tap("Today")
        tap("Start study session")
        # API26 can open the IME after the initial dialog layout. Let it settle
        # before using coordinates; otherwise a moving button can become a key.
        time.sleep(2)
        ime = adb("shell", "dumpsys", "input_method")
        if re.search(r"\bmInputShown=true\b", ime):
            adb("shell", "input", "keyevent", "4")
            time.sleep(1)
        # Confirm the dialog has finished resizing before a physical touch.
        for _ in range(5):
            before=find("Start").get("bounds")
            time.sleep(.4)
            after=find("Start").get("bounds")
            if before==after:
                break
        tap("Start")
        find("Time to focus")
        tap("Pause")
        find("Resume")
        restart()
        tap("Today")
        tap("Open timer")
        find("Resume")
        tap("Resume")
        tap("Finish session")
        tap("Confirm")
        find("Session complete")
        find("Focus time recorded")
        print("PASS: physical focus timer pause/process-death/resume/finish", flush=True)

if args.documents:
    def tap_native(predicate, last=False):
        nodes = [n for n in tree().iter("node") if predicate(n)]
        assert nodes, "Native document-picker control missing"
        n = nodes[-1] if last else nodes[0]
        left, top, right, bottom = map(int, re.findall(r"\d+", n.get("bounds", "")))
        adb("shell", "input", "tap", str((left + right) // 2), str((top + bottom) // 2))
        time.sleep(0.5)

    def downloads():
        tap_native(lambda n: n.get("content-desc", "").lower() in ("show roots", "open navigation drawer"))
        tap_native(lambda n: n.get("text") == "Downloads", last=True)

    def export_document():
        scroll_to("Export JSON backup")
        tap("Export JSON backup")
        time.sleep(1)
        downloads()
        filename = f"studyapp-smoke-{time.time_ns()}.json"
        tap_native(lambda n: n.get("class") == "android.widget.EditText")
        adb("shell", "input", "keyevent", "KEYCODE_MOVE_END")
        adb("shell", "input", "keyevent", *(["67"] * 100))
        adb("shell", "input", "text", filename)
        adb("shell", "input", "keyevent", "4")
        tap_native(lambda n: n.get("text", "").lower() == "save")
        # Verify the actual provider output; a short-lived snackbar can disappear
        # while accessibility services settle on slower emulators.
        deadline = time.monotonic() + 25
        while time.monotonic() < deadline:
            try:
                pack = json.loads(adb("shell", "cat", f"/sdcard/Download/{filename}"))
                return pack, filename
            except (subprocess.CalledProcessError, json.JSONDecodeError):
                time.sleep(0.3)
        raise AssertionError("Provider did not produce a complete JSON backup")

    if args.from_stage != "timer":
        restart()
        tap("Settings")
        pack, filename = export_document()
        assert pack["format"] == "studyapp" and pack["version"] == args.expected_format_version
        assert pack["quizzes"] and pack["decks"] and pack["sessions"]
        scroll_to("Import JSON backup / study pack")
        tap("Import JSON backup / study pack")
        time.sleep(1)
        downloads()
        tap(filename)
        find("Import study data?")
        tap("Import")
        find("Import complete")
        print(f"PASS: system Downloads provider exported valid v{args.expected_format_version} JSON and re-imported the identical backup", flush=True)

if args.timer_alert:
    sdk = int(adb("shell", "getprop", "ro.build.version.sdk").strip())
    assert sdk >= 33, "This notification-shell probe requires API33+; API26 has instrumented worker coverage."
    adb("shell", "pm", "grant", args.app_id, "android.permission.POST_NOTIFICATIONS")
    adb("shell", "appops", "set", args.app_id, "SCHEDULE_EXACT_ALARM", "allow")
    restart()
    tap("Settings")
    scroll_to("Timer-completion notifications")
    switch_tree = tree()
    switches = [n for n in switch_tree.iter("node") if n.get("content-desc") == "Timer-completion notifications"]
    assert len(switches) == 1
    parents = {child: parent for parent in switch_tree.iter() for child in parent}
    switch = switches[0]
    while switch is not None and switch.get("checkable") != "true":
        switch = parents.get(switch)
    assert switch is not None, "Timer switch has no checkable ancestor"
    if switch.get("checked") != "true":
        tap_native(lambda n: n.get("content-desc") == "Timer-completion notifications")
    scroll_to("Precise timer alerts are allowed.")
    scroll_to("Time · 19:00")
    tap("Time · 19:00")
    enter("Quiet start hour (0–23)", "0", replace=True)
    enter("Quiet end hour (0–23)", "0", replace=True)
    tap("Save")
    before = set(adb("shell", "cmd", "notification", "list").splitlines())
    restart()
    tap("Today")
    tap("Start study session")
    timer_goal = f"Timer proof {int(time.time())}"
    enter("Session goal (optional)", timer_goal)
    enter("Minutes (0 = stopwatch, up to 480)", "1", replace=True)
    tap("Start")
    find("Time to focus")
    adb("shell", "input", "keyevent", "3")
    # Home transition can briefly leave the activity foreground; wait until
    # am kill can actually remove the background process without force-stop.
    kill_deadline = time.monotonic() + 10
    while True:
        adb("shell", "am", "kill", args.app_id)
        time.sleep(0.25)
        alive = any(line.split()[-1] == args.app_id for line in adb("shell", "ps", "-A").splitlines() if line.split())
        if not alive or time.monotonic() >= kill_deadline:
            break
        time.sleep(0.5)
    assert not alive, "Background process was not killed"
    print("PASS: one-minute timer persisted; background process killed without force-stop", flush=True)
    deadline = time.monotonic() + 180
    delivered = None
    while time.monotonic() < deadline:
        keys = set(adb("shell", "cmd", "notification", "list").splitlines()) - before
        delivered = next((key.strip() for key in keys if f"|{args.app_id}|" in key and "timer:" in key), None)
        if delivered:
            break
        time.sleep(2)
    assert delivered, "No timer completion notification within the smoke-test window"
    detail = adb("shell", "cmd", "notification", "get", shlex.quote(delivered))
    assert "Focus session complete" in detail
    adb("shell", "cmd", "statusbar", "expand-notifications")
    tap(timer_goal)
    find("Session complete")
    find(timer_goal)
    tap("Back")
    find("Your plan")
    print("PASS: real timer completion delivered after process death; notification opened the saved session", flush=True)

    # Permission revocation kills the target process, so this belongs in the
    # external harness. An expired fixture avoids another real-minute wait.
    adb("shell", "pm", "revoke", args.app_id, "android.permission.POST_NOTIFICATIONS")
    assert re.search(r"android.permission.POST_NOTIFICATIONS: granted=false", adb("shell", "dumpsys", "package", args.app_id))
    fixture_id = f"denied-{time.time_ns()}"
    started = int(adb("shell", "date", "+%s").strip()) * 1000 - 61000
    fixture = {"format": "studyapp", "version": 3, "sessions": [{"id": fixture_id, "goal": "Permission probe", "targetMinutes": 1, "startedAt": started, "runningSince": started}]}
    fixture_name = f"{fixture_id}.json"
    with tempfile.NamedTemporaryFile(mode="w", suffix=".json", encoding="utf-8", delete=False) as file:
        json.dump(fixture, file)
        temp_path = Path(file.name)
    try:
        adb("push", str(temp_path), f"/sdcard/Download/{fixture_name}")
    finally:
        temp_path.unlink()
    adb("shell", "am", "start", "-W", "-f", "0x10008000", "-n", f"{args.app_id}/com.studyapp.android.MainActivity")
    tap("Settings")
    scroll_to("Import JSON backup / study pack")
    tap("Import JSON backup / study pack")
    time.sleep(1)
    downloads()
    tap(fixture_name)
    find("Import study data?")
    tap("Import")
    find("Import complete")
    restored, _ = export_document()
    consumed = next(s for s in restored["sessions"] if s["id"] == fixture_id)
    assert consumed["completionHandled"] and consumed["timerCompletedAt"] == started + 60000
    assert not any(f"|{args.app_id}|" in key and fixture_id in key for key in adb("shell", "cmd", "notification", "list").splitlines())
    adb("shell", "pm", "grant", args.app_id, "android.permission.POST_NOTIFICATIONS")
    for _ in range(10):
        assert not any(f"|{args.app_id}|" in key and fixture_id in key for key in adb("shell", "cmd", "notification", "list").splitlines()), "Denied completion replayed after permission grant"
        time.sleep(0.2)
    print("PASS: real Android permission denial consumed the due completion without posting or replay after regrant", flush=True)

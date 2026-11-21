"""Fail on missing/empty per-device JUnit reports, even if Gradle returned success."""
import argparse
from pathlib import Path
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("--expected-devices", type=int, default=1)
parser.add_argument("--min-device-tests", type=int, default=1)
parser.add_argument("--min-engine-tests", type=int, default=1)
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]

def check(path, minimum):
    suite = ET.parse(path).getroot()
    count = int(suite.get("tests", "0"))
    assert count >= minimum, f"Missing tests in {path}: {count} < {minimum}"
    for field in ("failures", "errors", "skipped"):
        assert int(suite.get(field, "0")) == 0, f"{field} in {path}"
    return count

engine = list((root / "engine/build/test-results/test").glob("TEST-*.xml"))
assert engine, "Missing engine test reports"
engine_count = sum(check(path, 1) for path in engine)
assert engine_count >= args.min_engine_tests, "Engine test count below expected minimum"
devices = list((root / "app/build/outputs/androidTest-results/connected/debug").glob("TEST-*.xml"))
assert len(devices) >= args.expected_devices, "Missing device test reports"
for path in devices:
    print(f"PASS {path.name}: {check(path, args.min_device_tests)} tests")
print(f"PASS engine: {engine_count} tests")

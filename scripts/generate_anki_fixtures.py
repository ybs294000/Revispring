"""Generate independent APKG compatibility fixtures using the official Anki Python backend.

Run in the isolated compatibility environment; this is not an Android runtime dependency.
All collections live in temporary directories under the chosen output folder.
"""
import argparse
import hashlib
import io
import json
import struct
import tempfile
import wave
import zipfile
import zlib
from pathlib import Path
from importlib.metadata import version

from anki.collection import Collection
from anki.import_export_pb2 import ExportAnkiPackageOptions, ImportAnkiPackageOptions, ImportAnkiPackageRequest

parser = argparse.ArgumentParser()
parser.add_argument("--output", type=Path, default=Path("artifacts/anki-fixtures"))
parser.add_argument("--write-test-resources", action="store_true", help="Refresh tracked metadata/native-decompression test fixtures after successful Anki round trips")
args = parser.parse_args()
assert tuple(int(part) for part in version("anki").split(".")) == (26, 9, 4), "Use the pinned independent Anki fixture generator version"
args.output.mkdir(parents=True, exist_ok=True)

def png():
    def chunk(kind, data):
        return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xffffffff)
    pixels = b"".join(b"\0" + bytes([30, 100, 190]) * 32 for _ in range(32))
    return b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", 32, 32, 8, 2, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(pixels)) + chunk(b"IEND", b"")

def wav():
    out = io.BytesIO()
    with wave.open(out, "wb") as file:
        file.setnchannels(1); file.setsampwidth(2); file.setframerate(8000)
        file.writeframes(b"\0\0" * 1600)
    return out.getvalue()

with tempfile.TemporaryDirectory(dir=args.output, prefix="source-") as temp:
    col = Collection(str(Path(temp) / "collection.anki2"))
    try:
        media = {
            "diagram 100%.png": png(),
            "diagram.svg": b'<svg xmlns="http://www.w3.org/2000/svg" width="100" height="60"><rect width="100" height="60" fill="#d8e7ff"/><circle cx="50" cy="30" r="20" fill="#1a5db7"/></svg>',
            "pronunciation.wav": wav(),
        }
        media = {col.media.write_data(name, data): data for name, data in media.items()}
        png_name = next(name for name in media if name.endswith(".png"))
        print("Normalized media names:", list(media), flush=True)
        notes = []
        def add(model, deck, values):
            note = col.new_note(col.models.by_name(model))
            for field, value in values.items(): note[field] = value
            note.tags = ["revispring-fixture", "unicode-कोशिका"]
            col.add_note(note, col.decks.id(deck))
            notes.append({"id": note.id, "guid": note.guid, "model": model, "deck": deck, "fields": dict(values)})
        add("Basic", "Science::Physics", {"Front": r'Calculate \(\frac{1}{2}\) and inspect ' + '<img src="' + png_name + '" alt="Blue square">', "Back": r'\[\int_0^1 x^2\,dx=\frac13\]<table><tr><td>Mass</td><td>\(m\)</td></tr></table>'})
        add("Basic", "Science::Chemistry", {"Front": r'\(\ce{H2 + O2 -> H2O}\)<img src="diagram.svg">', "Back": "Balance the equation."})
        add("Basic", "Languages::English", {"Front": "Listen: [sound:pronunciation.wav]", "Back": "A silent test audio file."})
        add("Basic", "Safety", {"Front": '<b>Safe text</b><script>window.untrustedExecuted=true</script><img src="https://invalid.example/remote.png" onerror="alert(1)">', "Back": "No user script should execute and no remote image should load."})
        add("Basic (and reversed card)", "Science::Biology", {"Front": "DNA", "Back": "Deoxyribonucleic acid"})
        add("Cloze", "Science::Biology", {"Text": r'The {{c1::mitochondrion::organelle}} makes {{c2::ATP}}. Nested {{c3::outer {{c4::inner}}}}. \(E=mc^2\)', "Back Extra": "Cloze extra information."})
        add("Basic (optional reversed card)", "Science::Biology", {"Front": "One way", "Back": "Answer", "Add Reverse": ""})
        add("Basic (optional reversed card)", "Science::Biology", {"Front": "Two ways", "Back": "Reverse answer", "Add Reverse": "yes"})
        first = col.get_card(col.find_cards("")[0])
        first.type = 2; first.queue = 2; first.due = col.sched.today + 7
        first.ivl = 7; first.factor = 2500; first.reps = 12; first.lapses = 1
        col.update_card(first)
        expected_cards = col.card_count()
        assert expected_cards == 13, expected_cards
        paths = []
        for legacy in (False, True):
            for scheduling in (False, True):
                name = f"{'legacy' if legacy else 'modern'}-{'scheduled' if scheduling else 'content'}.apkg"
                path = args.output / name
                count = col.export_anki_package(out_path=str(path.resolve()), options=ExportAnkiPackageOptions(with_scheduling=scheduling, with_deck_configs=True, with_media=True, legacy=legacy), limit=None)
                paths.append(path)
                print(f"GENERATED {name}: {count} exported notes, {expected_cards} cards", flush=True)
        manifest = {"generator": "official anki 26.9.4", "notes": notes, "cardCount": expected_cards, "noteCount": len(notes), "media": {name: {"bytes": len(data), "sha256": hashlib.sha256(data).hexdigest()} for name, data in media.items()}, "files": {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in paths}}
        (args.output / "expected.json").write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    finally:
        col.close()

for path in paths:
    with tempfile.TemporaryDirectory(dir=args.output, prefix="roundtrip-") as temp:
        col = Collection(str(Path(temp) / "collection.anki2"))
        try:
            col.import_anki_package(ImportAnkiPackageRequest(package_path=str(path.resolve()), options=ImportAnkiPackageOptions(with_scheduling=True, with_deck_configs=True)))
            assert col.card_count() == expected_cards
            assert col.note_count() == len(notes)
            for name, data in media.items():
                assert (Path(col.media.dir()) / name).read_bytes() == data
            print(f"ANKI ROUNDTRIP PASS {path.name}: {expected_cards} cards, {len(notes)} notes, {len(media)} media", flush=True)
        finally:
            col.close()

print("Independent Anki fixtures and source-to-Anki round trips verified.", flush=True)

if args.write_test_resources:
    import zstandard
    root = Path(__file__).resolve().parents[1]
    engine = root / "engine/src/test/resources/anki"
    android = root / "app/src/androidTest/assets/anki"
    engine.mkdir(parents=True, exist_ok=True)
    android.mkdir(parents=True, exist_ok=True)
    for kind in ("modern", "legacy"):
        with zipfile.ZipFile(args.output / f"{kind}-scheduled.apkg") as package:
            (engine / f"{kind}-meta.bin").write_bytes(package.read("meta"))
            media_index = package.read("media")
            if kind == "modern":
                (android / "modern-media.zst").write_bytes(media_index)
                (android / "modern-collection.zst").write_bytes(package.read("collection.anki21b"))
                with zstandard.ZstdDecompressor().stream_reader(io.BytesIO(media_index)) as reader:
                    media_index = reader.read(1024 * 1024)
                (engine / "modern-media.bin").write_bytes(media_index)
            else:
                (engine / "legacy-media.json").write_bytes(media_index)
    print("Refreshed tracked independent metadata and Android decompression fixtures.", flush=True)

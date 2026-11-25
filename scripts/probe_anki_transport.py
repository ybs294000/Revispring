"""Independent format probe, not an app round trip or an Anki runtime dependency.

Use the isolated environment from docs/ANKI_COMPATIBILITY.md. Only generated fixtures
and a disposable collection are opened; no user's Anki profile is accessed.
"""
import argparse
import hashlib
from importlib.metadata import version
import json
from pathlib import Path
import tempfile
import zipfile

import zstandard
from anki.collection import Collection
from anki.import_export_pb2 import ImportAnkiPackageOptions, ImportAnkiPackageRequest


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--fixtures", type=Path, default=Path("artifacts/anki-fixtures"))
    parser.add_argument("--output", type=Path, default=Path("artifacts/anki-fixtures/transport-probe.json"))
    args = parser.parse_args()
    assert tuple(map(int, version("anki").split("."))) == (26, 9, 4), "Use the pinned independent Anki version"
    expected = json.loads((args.fixtures / "expected.json").read_text(encoding="utf-8"))
    with zipfile.ZipFile(args.fixtures / "legacy-content.apkg") as source:
        database = source.read("collection.anki21")
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=args.output.parent, prefix="transport-probe-") as directory:
        directory = Path(directory)
        package = directory / "schema11-current.apkg"
        # Preserve the independent modern media index/compressed bytes. Change only
        # its database payload to the independently exported legacy-schema database.
        with zipfile.ZipFile(args.fixtures / "modern-content.apkg") as source, zipfile.ZipFile(package, "w", compression=zipfile.ZIP_STORED) as target:
            for name in source.namelist():
                target.writestr(name, zstandard.ZstdCompressor().compress(database) if name == "collection.anki21b" else source.read(name))
        collection = Collection(str(directory / "collection.anki2"))
        try:
            collection.import_anki_package(ImportAnkiPackageRequest(
                package_path=str(package.resolve()),
                options=ImportAnkiPackageOptions(with_scheduling=True, with_deck_configs=True),
            ))
            assert collection.note_count() == expected["noteCount"]
            assert collection.card_count() == expected["cardCount"]
            for name, metadata in expected["media"].items():
                data = (Path(collection.media.dir()) / name).read_bytes()
                assert len(data) == metadata["bytes"]
                assert hashlib.sha256(data).hexdigest() == metadata["sha256"]
            receipt = dict(anki=version("anki"), databaseSchema=11, transport="current-compressed",
                           notes=collection.note_count(), cards=collection.card_count(), exactMedia=len(expected["media"]),
                           packageSha256=hashlib.sha256(package.read_bytes()).hexdigest(),
                           limitation="Independent repack probe; no Revispring-generated database or app adapter is tested.")
            args.output.write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8")
            print(f"PASS: schema11 in current compressed transport; {receipt['cards']} cards, {receipt['notes']} notes, {receipt['exactMedia']} exact media")
        finally:
            collection.close()


if __name__ == "__main__":
    main()

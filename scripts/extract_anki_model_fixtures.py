"""Extract small model-format fixtures from our independently Anki-generated packages."""
import argparse
import base64
import json
from pathlib import Path
import sqlite3
import tempfile
import zipfile

import zstandard


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--fixtures", type=Path, default=Path("artifacts/anki-fixtures"))
    parser.add_argument("--output", type=Path, default=Path("engine/src/test/resources/anki/model-formats.json"))
    parser.add_argument("--write-android-database-fixture", action="store_true")
    parser.add_argument("--write-android-package-fixtures", action="store_true")
    args = parser.parse_args()
    if args.write_android_package_fixtures:
        import shutil
        for kind in ("legacy", "modern"):
            for schedule in ("content", "scheduled"):
                path = Path(f"app/src/androidTest/assets/anki/{kind}-{schedule}.apkg")
                path.parent.mkdir(parents=True, exist_ok=True)
                shutil.copy2(args.fixtures / path.name, path)
    if args.write_android_database_fixture:
        for kind in ("legacy", "modern"):
            with zipfile.ZipFile(args.fixtures / f"{kind}-scheduled.apkg") as source:
                data = source.read("collection.anki21" if kind == "legacy" else "collection.anki21b")
            target = Path(f"app/src/androidTest/assets/anki/{kind}-collection.zst")
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(zstandard.ZstdCompressor().compress(data) if kind == "legacy" else data)
    with tempfile.TemporaryDirectory(prefix="anki-model-fixtures-") as temporary:
        def database(kind):
            with zipfile.ZipFile(args.fixtures / f"{kind}-content.apkg") as package:
                data = package.read("collection.anki21" if kind == "legacy" else "collection.anki21b")
                if kind == "modern":
                    data = zstandard.ZstdDecompressor().decompress(data, max_output_size=32 * 1024 * 1024)
            path = Path(temporary) / f"{kind}.sqlite"
            path.write_bytes(data)
            return sqlite3.connect(path)
        legacy, modern = database("legacy"), database("modern")
        try:
            used = {row[0] for row in modern.execute("SELECT DISTINCT mid FROM notes NOT INDEXED")}
            old = json.loads(legacy.execute("SELECT models FROM col").fetchone()[0])
            normalized = []
            for model_id, name, config in modern.execute("SELECT id,name COLLATE BINARY,config FROM notetypes NOT INDEXED"):
                if model_id not in used:
                    continue
                fields = [dict(ordinal=ordinal, name=name) for ordinal, name in modern.execute("SELECT ord,name COLLATE BINARY FROM fields NOT INDEXED WHERE ntid=? ORDER BY ord", (model_id,))]
                templates = [dict(ordinal=ordinal, name=name, config=base64.b64encode(config).decode("ascii")) for ordinal, name, config in modern.execute("SELECT ord,name COLLATE BINARY,config FROM templates NOT INDEXED WHERE ntid=? ORDER BY ord", (model_id,))]
                normalized.append(dict(id=str(model_id), name=name, config=base64.b64encode(config).decode("ascii"), fields=fields, templates=templates))
            result = dict(generator="Official Anki 26.9.4 export fixtures; extractor ships no runtime Anki code", legacy={k: v for k, v in old.items() if int(k) in used}, normalized=normalized)
            assert len(result["legacy"]) == len(normalized) == len(used)
            args.output.parent.mkdir(parents=True, exist_ok=True)
            args.output.write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
            print(f"Extracted {len(used)} independently exported legacy/current model pairs")
        finally:
            legacy.close()
            modern.close()


if __name__ == "__main__":
    main()

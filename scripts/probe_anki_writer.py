"""Test a newly constructed interchange DB with independent Anki, never a user profile.

This format probe is development tooling only; the Android writer is verified separately.
"""
import hashlib
import json
from pathlib import Path
import sqlite3
import tempfile
import zipfile

import zstandard
from anki.collection import Collection
from anki import import_export_pb2 as protocol


def main():
    root = Path("artifacts/compat-tools")
    root.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=root, prefix="writer-probe-") as directory:
        directory = Path(directory)
        database = directory / "source.sqlite"
        db = sqlite3.connect(database)
        columns = {
            "col": "id integer primary key,crt integer not null,mod integer not null,scm integer not null,ver integer not null,dty integer not null,usn integer not null,ls integer not null,conf text not null,models text not null,decks text not null,dconf text not null,tags text not null",
            "notes": "id integer primary key,guid text not null,mid integer not null,mod integer not null,usn integer not null,tags text not null,flds text not null,sfld integer not null,csum integer not null,flags integer not null,data text not null",
            "cards": "id integer primary key,nid integer not null,did integer not null,ord integer not null,mod integer not null,usn integer not null,type integer not null,queue integer not null,due integer not null,ivl integer not null,factor integer not null,reps integer not null,lapses integer not null,left integer not null,odue integer not null,odid integer not null,flags integer not null,data text not null",
            "revlog": "id integer primary key,cid integer not null,usn integer not null,ease integer not null,ivl integer not null,lastIvl integer not null,factor integer not null,time integer not null,type integer not null",
            "graves": "usn integer not null,oid integer not null,type integer not null",
        }
        for table, definition in columns.items():
            db.execute(f"CREATE TABLE {table} ({definition})")
        base = 1795600000000
        models = {}
        for index, (name, kind, fields, question, answer) in enumerate([
            ("Revispring Basic", 0, ["Front", "Back"], "{{Front}}", "{{FrontSide}}<hr id=answer>{{Back}}"),
            ("Revispring Cloze", 1, ["Text", "Back Extra"], "{{cloze:Text}}", "{{cloze:Text}}<br>{{Back Extra}}"),
        ]):
            identifier = base + index + 1
            models[str(identifier)] = dict(id=identifier, name=name, type=kind, mod=0, usn=-1, sortf=0, did=None,
                flds=[dict(name=field, ord=ordinal, sticky=False, rtl=False, font="Arial", size=20) for ordinal, field in enumerate(fields)],
                tmpls=[dict(name="Card", ord=0, qfmt=question, afmt=answer, bqfmt="", bafmt="", did=None)],
                css=".card { font-family: Arial; font-size: 20px; }", latexPre="", latexPost="", latexsvg=False,
                req=[] if kind else [[0, "any", [0]]])
        decks = {"1": dict(id=1, name="Default", desc="", mod=0, usn=-1, dyn=0, conf=1, collapsed=True, browserCollapsed=False,
                           newToday=[0, 0], revToday=[0, 0], lrnToday=[0, 0], timeToday=[0, 0], extendNew=0, extendRev=0),
                 str(base+10): dict(id=base+10, name="Revispring::Cells", desc="", mod=0, usn=-1, dyn=0, conf=1, collapsed=True, browserCollapsed=False,
                           newToday=[0, 0], revToday=[0, 0], lrnToday=[0, 0], timeToday=[0, 0], extendNew=0, extendRev=0)}
        options = {"1": dict(id=1, name="Default", mod=0, usn=-1, maxTaken=60, timer=0, autoplay=True, replayq=True,
            new=dict(delays=[1, 10], ints=[1, 4, 7], initialFactor=2500, perDay=20, order=1, bury=True),
            rev=dict(perDay=200, ease4=1.3, fuzz=0.05, ivlFct=1.0, maxIvl=36500, bury=True),
            lapse=dict(delays=[10], mult=0.0, minInt=1, leechFails=8, leechAction=0))}
        db.execute("INSERT INTO col VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)", (1, base//1000, base, base, 11, 0, 0, 0, "{}", json.dumps(models), json.dumps(decks), json.dumps(options), "{}"))
        with zipfile.ZipFile("artifacts/anki-fixtures/legacy-content.apkg") as source:
            index = json.loads(source.read("media"))
            key = next(key for key, name in index.items() if name.endswith(".png"))
            image = source.read(key)
        media = {"diagram.png": image}
        records = [(base+20, "revispring-basic-probe", base+1, [r"Compute \(\frac12\)<img src='diagram.png'>", "Answer"], [0]),
                   (base+21, "revispring-cloze-probe", base+2, ["{{c1::Cell}} makes {{c2::ATP}}", "Extra"], [0, 1])]
        card = base+30
        for note_id, guid, model_id, fields, ordinals in records:
            checksum = int(hashlib.sha1(fields[0].encode()).hexdigest()[:8], 16)
            db.execute("INSERT INTO notes VALUES(?,?,?,?,?,?,?,?,?,?,?)", (note_id, guid, model_id, 0, -1, " probe ", "\x1f".join(fields), fields[0], checksum, 0, ""))
            for ordinal in ordinals:
                db.execute("INSERT INTO cards VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)", (card, note_id, base+10, ordinal, 0, -1, 0, 0, ordinal+1, 0, 0, 0, 0, 0, 0, 0, 0, ""))
                card += 1
        db.commit()
        assert db.execute("PRAGMA quick_check").fetchone()[0] == "ok"
        db.close()
        receipts = []
        for version in [1, 2, 3]:
            package = directory / f"writer-v{version}.apkg"
            with zipfile.ZipFile(package, "w", compression=zipfile.ZIP_STORED) as target:
                target.writestr("meta", protocol.PackageMetadata(version=version).SerializeToString())
                payload = database.read_bytes()
                target.writestr({1: "collection.anki2", 2: "collection.anki21", 3: "collection.anki21b"}[version], zstandard.ZstdCompressor().compress(payload) if version == 3 else payload)
                if version == 3:
                    index = protocol.MediaEntries()
                    for ordinal, (name, data) in enumerate(media.items()):
                        index.entries.add(name=name, size=len(data), sha1=hashlib.sha1(data).digest())
                        target.writestr(str(ordinal), zstandard.ZstdCompressor().compress(data))
                    target.writestr("media", zstandard.ZstdCompressor().compress(index.SerializeToString()))
                else:
                    target.writestr("media", json.dumps({str(i): name for i, name in enumerate(media)}))
                    for ordinal, data in enumerate(media.values()):
                        target.writestr(str(ordinal), data)
            profile = directory / f"profile-{version}"
            profile.mkdir()
            collection = Collection(str(profile / "collection.anki2"))
            try:
                collection.import_anki_package(protocol.ImportAnkiPackageRequest(package_path=str(package.resolve()), options=protocol.ImportAnkiPackageOptions(with_scheduling=True, with_deck_configs=True)))
                assert collection.note_count() == 2 and collection.card_count() == 3
                assert (Path(collection.media.dir()) / "diagram.png").read_bytes() == image
                receipts.append(dict(version=version, notes=2, cards=3, exactMedia=1))
                print(f"PASS independently imported newly constructed schema11 package v{version}: 2 notes,3 cards,1 exact image", flush=True)
            finally:
                collection.close()
        (root / "writer-probe.json").write_text(json.dumps(receipts, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main()

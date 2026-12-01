"""Import actual Android-written APKGs into independent disposable Anki profiles."""
import argparse
import hashlib
import html
import json
from pathlib import Path
import re
import subprocess
import tempfile
import zipfile
from anki.collection import Collection
from anki import import_export_pb2 as protocol


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--adb')
    parser.add_argument('--source-dir', type=Path)
    parser.add_argument('--expect-paused-progress', action='store_true')
    parser.add_argument('--serial', required=True)
    parser.add_argument('--output-root', type=Path, default=Path('artifacts/verification/anki-android-export'))
    args = parser.parse_args()
    root = args.output_root / args.serial
    root.mkdir(parents=True, exist_ok=True)
    expected = json.loads(Path('artifacts/anki-fixtures/expected.json').read_text(encoding='utf-8'))
    receipts = []
    for transport in ['legacy', 'modern', 'progress']:
        package = root / f'{transport}.apkg'
        if args.source_dir:
            data = (args.source_dir / f'anki-{transport}.apkg').read_bytes()
        else:
            if not args.adb: parser.error('--adb or --source-dir is required')
            data = subprocess.run([args.adb, '-s', args.serial, 'exec-out', 'run-as', 'com.studyapp.android.debug', 'cat', f'files/compat-outputs/{transport}.apkg'], check=True, stdout=subprocess.PIPE).stdout
        assert data.startswith(b'PK'), 'No actual Android package output'
        package.write_bytes(data)
        with tempfile.TemporaryDirectory(dir=root, prefix='profile-') as temp:
            collection = Collection(str(Path(temp) / 'collection.anki2'))
            try:
                collection.import_anki_package(protocol.ImportAnkiPackageRequest(package_path=str(package.resolve()), options=protocol.ImportAnkiPackageOptions(with_scheduling=True, with_deck_configs=True)))
                assert collection.note_count() == 8, f'{transport}: note count {collection.note_count()}'
                assert collection.card_count() == 13, f'{transport}: card count {collection.card_count()}'
                reviewed = [tuple(row) for row in collection.db.all('select ivl,factor,reps,lapses from cards where type=2')]
                assert reviewed == [(9, 2300, 6, 1)] if transport == 'progress' else reviewed == [], f'Progress export did not match explicit choice: {reviewed!r}'
                if transport == 'progress' and args.expect_paused_progress:
                    assert collection.db.scalar('select count(*) from cards where queue=-1') == 1, 'Explicit pause did not export as suspended'
                guids = set(collection.db.list('select guid from notes'))
                assert guids == {note['guid'] for note in expected['notes']}, 'Original Anki identities changed'
                for original in expected['notes']:
                    nid = collection.db.scalar('select id from notes where guid=?', original['guid'])
                    note = collection.get_note(nid)
                    assert set(note.keys()) == set(original['fields']), 'Original field names changed'
                    count = collection.db.scalar('select count(*) from cards where nid=?', nid)
                    expected_count = 4 if original['model'] == 'Cloze' else (2 if original['model'] == 'Basic (and reversed card)' or original['fields'].get('Add Reverse') else 1)
                    assert count == expected_count, 'Original template/cloze card count changed'
                    for name, value in original['fields'].items():
                        if '<' not in value and '[sound:' not in value:
                            assert html.unescape(note[name]) == value, f'Literal/math/cloze field changed: {original["model"]} {name}: {note[name]!r} != {value!r}'
                with zipfile.ZipFile('artifacts/anki-fixtures/legacy-content.apkg') as source:
                    index = json.loads(source.read('media'))
                    originals = [source.read(key) for key, name in index.items() if name.endswith(('.png', '.svg'))]
                actual_media = [p.read_bytes() for p in Path(collection.media.dir()).iterdir() if p.is_file() and not p.name.startswith('_')]
                assert {hashlib.sha256(b).hexdigest() for b in actual_media} == {hashlib.sha256(b).hexdigest() for b in originals}
                for cid in collection.db.list('select id from cards'):
                    card = collection.get_card(cid)
                    for rendered_html in [card.question(), card.answer()]:
                        assert 'appassets.androidplatform' not in rendered_html
                        assert not re.search(r'<script\b|\son\w+\s*=', rendered_html, re.I), 'Executable imported source'
                        assert 'RVANKIMATH' not in rendered_html and 'data-tex=' not in rendered_html
                receipts.append(dict(transport=transport, notes=8, cards=13, exactMedia=2, guids=sorted(guids), sha256=hashlib.sha256(data).hexdigest(), bytes=len(data)))
                print(f'PASS {args.serial} {transport}: 8 notes, 13 rendered cards, 2 exact images', flush=True)
            finally:
                collection.close()
    (root / 'receipt.json').write_text(json.dumps(receipts, indent=2) + '\n', encoding='utf-8')

if __name__ == '__main__':
    main()

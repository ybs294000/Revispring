"""Exercise the installed release APK's modern APKG writer via actual Android SAF.

Requires the science sample and official fixture imported by the other release probes.
Never clears/uninstalls data; restricted to explicitly named disposable emulators.
"""
import argparse, hashlib, json, os, re, subprocess, tempfile, time, zipfile
from pathlib import Path
import xml.etree.ElementTree as ET

p=argparse.ArgumentParser()
p.add_argument('--serial',required=True,choices=['emulator-5554','emulator-5556'])
p.add_argument('--apk',required=True,type=Path)
p.add_argument('--output',required=True,type=Path)
p.add_argument('--subject',default='A little curiosity')
a=p.parse_args();a.output.mkdir(parents=True,exist_ok=True)
adb=Path(os.environ.get('ANDROID_HOME') or Path(os.environ['LOCALAPPDATA'])/'Android/Sdk')/'platform-tools/adb.exe'
def run(*args):return subprocess.check_output([str(adb),'-s',a.serial,*args],timeout=45).decode('utf-8',errors='replace')
assert run('shell','getprop','ro.kernel.qemu').strip()=='1'
expected_name={'emulator-5554':'studyapp_api26','emulator-5556':'studyapp_api37'}[a.serial]
assert run('emu','avd','name').splitlines()[0].strip()==expected_name
package='com.studyapp.android'
remote=run('shell','pm','path',package).strip().removeprefix('package:')
with tempfile.TemporaryDirectory(dir=a.output) as temporary:
    installed=Path(temporary)/'installed.apk';run('pull',remote,str(installed))
    installed_hash=hashlib.sha256(installed.read_bytes()).hexdigest()
    assert installed_hash==hashlib.sha256(a.apk.read_bytes()).hexdigest(),'Installed release bytes differ'

def tree():
    for attempt in range(4):
        try:
            assert 'dumped to:' in run('shell','uiautomator','dump','/sdcard/revispring-release-export.xml').lower()
            return ET.fromstring(run('shell','cat','/sdcard/revispring-release-export.xml'))
        except (AssertionError,ET.ParseError,subprocess.SubprocessError):
            if attempt==3:raise
            time.sleep(.5)
def touch(node):
    x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
    assert x2>x1 and y2>y1
    run('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2))
def find(label,scroll=False):
    for attempt in range(12 if scroll else 2):
        found=[n for n in tree().iter('node') if (n.get('text','').casefold()==label.casefold() or n.get('content-desc','').casefold()==label.casefold()) and n.get('enabled')=='true']
        if found:return found[-1]
        if scroll:
            w,h=map(int,re.findall(r'(\d+)x(\d+)',run('shell','wm','size'))[-1]);run('shell','input','swipe',str(w//2),str(h*3//4),str(w//2),str(h//3),'300')
        else:time.sleep(.5)
    raise AssertionError('Control unavailable: '+label)
def tap(label,scroll=False):touch(find(label,scroll))
run('shell','am','force-stop',package)
run('shell','am','start','-W','-f','0x10008000','-n',package+'/com.studyapp.android.MainActivity')
tap(a.subject,True);tap('Flashcards');tap('Physics',True)
tap('Manage',True);tap('Export Anki package');tap('Choose destination',True)
time.sleep(.5)
roots=[n for n in tree().iter('node') if n.get('content-desc','').lower() in ('show roots','open navigation drawer','show navigation drawer')]
if roots:touch(roots[0]);tap('Downloads')
fields=[n for n in tree().iter('node') if n.get('resource-id','')=='android:id/edit_text' or n.get('class','')=='android.widget.EditText']
assert fields,'No system filename field'
touch(fields[-1]);filename=f'revispring-release-{time.time_ns()}.apkg'
run('shell','input','keyevent','KEYCODE_MOVE_END');run('shell','input','keyevent',*(['67']*len(fields[-1].get('text','Physics.apkg'))));run('shell','input','text',filename);time.sleep(.5);run('shell','input','keyevent','4');time.sleep(.5)
tap('Save')
output=a.output/'modern.apkg';deadline=time.monotonic()+45
while time.monotonic()<deadline:
    try:
        run('pull','/sdcard/Download/'+filename,str(output))
        with zipfile.ZipFile(output) as archive:
            assert archive.testzip() is None and 'collection.anki21b' in archive.namelist()
        break
    except (subprocess.SubprocessError,zipfile.BadZipFile,AssertionError):time.sleep(.5)
else:raise AssertionError('No complete compressed package from Android SAF')

from anki.collection import Collection
from anki import import_export_pb2 as protocol
expected=json.loads(Path('artifacts/anki-fixtures/expected.json').read_text(encoding='utf-8'))['notes'][0]
with tempfile.TemporaryDirectory(dir=a.output,prefix='independent-anki-') as temporary:
    collection=Collection(str(Path(temporary)/'collection.anki2'))
    try:
        collection.import_anki_package(protocol.ImportAnkiPackageRequest(package_path=str(output.resolve()),options=protocol.ImportAnkiPackageOptions()))
        assert collection.note_count()==1 and collection.card_count()==1
        assert collection.db.scalar('select guid from notes')==expected['guid']
        note=collection.get_note(collection.db.scalar('select id from notes'))
        assert r'\frac' in note['Front'] and r'\int' in note['Back']
        with zipfile.ZipFile('artifacts/anki-fixtures/legacy-content.apkg') as original:
            index=json.loads(original.read('media'));png=next(original.read(key) for key,name in index.items() if name.endswith('.png'))
        media=[f.read_bytes() for f in Path(collection.media.dir()).iterdir() if f.is_file() and not f.name.startswith('_')]
        assert {hashlib.sha256(b).hexdigest() for b in media}=={hashlib.sha256(png).hexdigest()}
    finally:collection.close()
(a.output/'receipt.json').write_text(json.dumps(dict(serial=a.serial,installedApkSha256=installed_hash,modernPackageSha256=hashlib.sha256(output.read_bytes()).hexdigest(),systemPicker=True,independentAnki=True,notes=1,cards=1,originalGuid=True,exactPng=True),indent=2),encoding='utf-8')
print('PASS: exact minified APK exported compressed APKG via SAF; independent Anki preserved GUID, maths and exact PNG',flush=True)

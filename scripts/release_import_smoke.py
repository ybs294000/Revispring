"""Physical SAF import check of an installed APK on a disposable emulator; no data clears."""
import argparse, subprocess, os, re, time, json, hashlib, tempfile
from pathlib import Path
import xml.etree.ElementTree as ET
p=argparse.ArgumentParser()
p.add_argument('--serial',required=True);p.add_argument('--app-id',default='com.studyapp.android')
p.add_argument('--file',type=Path,required=True);p.add_argument('--kind',choices=['anki','markdown'],required=True)
p.add_argument('--output',type=Path,required=True)
p.add_argument('--subject',default='A little curiosity')
p.add_argument('--create-subject',action='store_true')
a=p.parse_args();a.output.mkdir(parents=True,exist_ok=True)
adb=Path(os.environ.get('ANDROID_HOME') or Path(os.environ['LOCALAPPDATA'])/'Android/Sdk')/'platform-tools/adb.exe'
def run(*args):return subprocess.check_output([str(adb),'-s',a.serial,*args],timeout=45).decode('utf-8',errors='replace')
assert run('shell','getprop','ro.kernel.qemu').strip()=='1','Emulator only'
remote=run('shell','pm','path',a.app_id).strip().removeprefix('package:')
assert re.fullmatch(r'/data/app/[^\s]+/base\.apk',remote),'Unexpected installed package path'
with tempfile.TemporaryDirectory(dir=a.output) as temporary:
 installed=Path(temporary)/'installed.apk';run('pull',remote,str(installed));installed_hash=hashlib.sha256(installed.read_bytes()).hexdigest()
assert a.file.is_file()
name='Revispring-import-'+str(time.time_ns())+a.file.suffix
run('push',str(a.file),'/sdcard/Download/'+name)
def tree():
 for attempt in range(4):
  try:
   value=run('shell','uiautomator','dump','/sdcard/revispring-release-import.xml')
   assert 'dumped to:' in value.lower()
   return ET.fromstring(run('shell','cat','/sdcard/revispring-release-import.xml'))
  except (AssertionError,ET.ParseError,subprocess.SubprocessError):
   if attempt==3:raise
   time.sleep(1)
def labels():return {n.get('text','') for n in tree().iter('node')}
def tap(label,desc=False,scroll=False,last=False):
 for attempt in range(7 if scroll else 1):
  found=[n for n in tree().iter('node') if n.get('content-desc' if desc else 'text','').casefold()==label.casefold() and n.get('enabled')=='true']
  if found:
   n=found[-1] if last else found[0];x1,y1,x2,y2=map(int,re.findall(r'\d+',n.get('bounds')))
   if x2>x1 and y2>y1:
    run('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2));return
  if scroll:
   size=run('shell','wm','size');w,h=map(int,re.findall(r'(\d+)x(\d+)',size)[-1]);run('shell','input','swipe',str(w//2),str(h*3//4),str(w//2),str(h//3),'300')
 raise AssertionError('Control unavailable: '+label)
def wait(label):
 end=time.monotonic()+45
 while time.monotonic()<end:
  if label in labels():return
  time.sleep(.5)
 raise AssertionError('Missing: '+label)
run('shell','am','force-stop',a.app_id)
run('shell','am','start','-W','-f','0x10008000','-n',a.app_id+'/com.studyapp.android.MainActivity')
if a.create_subject:
 tap('New subject',scroll=True)
 fields=[n for n in tree().iter('node') if n.get('class')=='android.widget.EditText'];assert len(fields)==1
 n=fields[0];x1,y1,x2,y2=map(int,re.findall(r'\d+',n.get('bounds')));run('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2));run('shell','input','text',a.subject.replace(' ','%s'));time.sleep(.5);run('shell','input','keyevent','4');time.sleep(.5);tap('Save');time.sleep(.5)
tap(a.subject,scroll=True)
tap('Flashcards' if a.kind=='anki' else 'Notes')
tap('Import Anki package' if a.kind=='anki' else 'Import Markdown bundle',scroll=True)
if a.kind=='anki':tap('Choose .apkg file')
time.sleep(.7)
roots=[n.get('content-desc','') for n in tree().iter('node') if n.get('content-desc','').lower() in ('show roots','open navigation drawer','show navigation drawer')]
if roots:tap(roots[0],desc=True);tap('Downloads',last=True)
tap(name,scroll=True)
wait('Import study data?')
preview=labels();assert any('verified images included' in label for label in preview),preview
if a.kind=='markdown':assert any('2 notes/sheets' in label for label in preview),preview
button='Import with warnings' if 'Import with warnings' in preview else 'Import'
tap(button);wait('Import complete')
if a.kind=='markdown':tap('Cells',scroll=True);wait('Recall')
(a.output/'receipt.json').write_text(json.dumps({'device':a.serial,'appId':a.app_id,'installedApkSha256':installed_hash,'kind':a.kind,'input':str(a.file),'systemPicker':True,'preview':sorted(preview),'importComplete':True},indent=2),encoding='utf-8')
(a.output/'final-ui.xml').write_text(ET.tostring(tree(),encoding='unicode'),encoding='utf-8')
print('PASS: installed APK imported '+a.kind+' through the real system picker, preview and commit',flush=True)

"""Export through Android SAF and optionally compare pre-upgrade authored/history data.
Restricted to the two named disposable emulators; never clears/uninstalls a library.
"""
import argparse,hashlib,json,os,re,subprocess,time
from pathlib import Path
import xml.etree.ElementTree as ET
p=argparse.ArgumentParser();p.add_argument('--serial',required=True,choices=['emulator-5554','emulator-5556']);p.add_argument('--version',required=True,type=int,choices=[5,6]);p.add_argument('--output',required=True,type=Path);p.add_argument('--compare',type=Path);a=p.parse_args();a.output.mkdir(parents=True,exist_ok=True)
adb=Path(os.environ.get('ANDROID_HOME') or Path(os.environ['LOCALAPPDATA'])/'Android/Sdk')/'platform-tools/adb.exe'
def run(*args):return subprocess.check_output([str(adb),'-s',a.serial,*args],timeout=45).decode('utf-8',errors='replace')
assert run('shell','getprop','ro.kernel.qemu').strip()=='1'
assert run('emu','avd','name').splitlines()[0].strip()=={'emulator-5554':'studyapp_api26','emulator-5556':'studyapp_api37'}[a.serial]
def tree():
    for attempt in range(4):
        try:
            assert 'dumped to:' in run('shell','uiautomator','dump','/sdcard/revispring-release-backup.xml').lower()
            return ET.fromstring(run('shell','cat','/sdcard/revispring-release-backup.xml'))
        except (AssertionError,ET.ParseError,subprocess.SubprocessError):
            if attempt==3:raise
            time.sleep(.5)
def touch(node):
    x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')));assert x2>x1 and y2>y1
    run('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2))
def tap(label,scroll=False):
    for attempt in range(20 if scroll else 3):
        found=[n for n in tree().iter('node') if (n.get('text','').casefold()==label.casefold() or n.get('content-desc','').casefold()==label.casefold()) and n.get('enabled')=='true']
        if found:touch(found[-1]);return
        if scroll:
            w,h=map(int,re.findall(r'(\d+)x(\d+)',run('shell','wm','size'))[-1]);run('shell','input','swipe',str(w//2),str(h*3//4),str(w//2),str(h//3),'300')
        else:time.sleep(.5)
    raise AssertionError('Control unavailable: '+label)
package='com.studyapp.android'
run('shell','am','force-stop',package);run('shell','am','start','-W','-f','0x10008000','-n',package+'/com.studyapp.android.MainActivity')
tap('Settings');tap('Export JSON backup',True);time.sleep(.5)
roots=[n for n in tree().iter('node') if n.get('content-desc','').lower() in ('show roots','open navigation drawer','show navigation drawer')]
if roots:touch(roots[0]);tap('Downloads')
fields=[n for n in tree().iter('node') if n.get('class')=='android.widget.EditText'];assert fields
filename=f'revispring-upgrade-{time.time_ns()}.json';touch(fields[-1]);run('shell','input','keyevent','KEYCODE_MOVE_END');run('shell','input','keyevent',*(['67']*120));run('shell','input','text',filename);run('shell','input','keyevent','4');tap('Save')
backup=a.output/'backup.json';deadline=time.monotonic()+45
while time.monotonic()<deadline:
    try:
        run('pull','/sdcard/Download/'+filename,str(backup));pack=json.loads(backup.read_text(encoding='utf-8'))
        assert pack['format']=='studyapp' and pack['version']==a.version
        break
    except (subprocess.SubprocessError,json.JSONDecodeError,AssertionError):time.sleep(.5)
else:raise AssertionError('No complete exported backup')
assert pack['subjects'],'Upgrade probe needs existing sample content'
compared=[]
if a.compare:
    old=json.loads(a.compare.read_text(encoding='utf-8'))
    # New defaulted fields may be added; every previously serialized value must survive.
    def unchanged(before,after,path):
        if isinstance(before,dict):
            assert isinstance(after,dict) and before.keys()<=after.keys(),'Missing fields at '+path
            for key,value in before.items():unchanged(value,after[key],path+'.'+key)
        elif isinstance(before,list):
            assert isinstance(after,list) and len(before)==len(after),'Changed list at '+path
            for index,(left,right) in enumerate(zip(before,after)):unchanged(left,right,path+f'[{index}]')
        else:assert before==after,'Changed value at '+path
    def ordered(records):
        if records and isinstance(records[0],dict):
            key=next((candidate for candidate in ['id','questionId','itemId'] if all(candidate in item for item in records)),None)
            if key:return sorted(records,key=lambda item:item[key])
            if all('scope' in item for item in records):return sorted(records,key=lambda item:json.dumps(item['scope'],sort_keys=True))
        return records
    for field in ['subjects','chapters','quizzes','decks','notes','qaBanks','attempts','reviews','reviewLogs','learningStates','learningEvents','sessions','plans','ankiArchives','recallPolicies']:
        before=old.get(field,[]);after=pack.get(field,[])
        unchanged(ordered(before),ordered(after),field)
        compared.append(field)
    if old.get('preferences') is not None:
        unchanged(old['preferences'],pack.get('preferences'),'preferences');compared.append('preferences')
receipt=dict(serial=a.serial,formatVersion=a.version,systemPicker=True,sha256=hashlib.sha256(backup.read_bytes()).hexdigest(),counts={k:len(pack.get(k,[])) for k in ['subjects','quizzes','decks','notes','attempts','sessions']},unchangedFields=compared)
(a.output/'receipt.json').write_text(json.dumps(receipt,indent=2),encoding='utf-8');print(json.dumps(receipt,indent=2),flush=True)

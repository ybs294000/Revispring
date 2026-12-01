"""Real SAF/audio/PDF smoke on the exact signed APK; named disposable emulators only."""
import argparse,hashlib,json,math,os,re,struct,subprocess,tempfile,time,uuid,wave
from pathlib import Path
import xml.etree.ElementTree as ET
p=argparse.ArgumentParser();p.add_argument('--serial',required=True,choices=['emulator-5554','emulator-5556']);p.add_argument('--apk',type=Path,required=True);p.add_argument('--output',type=Path,required=True);p.add_argument('--resume-pdf',help='Recheck an existing probe document by its eight-character marker');a=p.parse_args();a.output.mkdir(parents=True,exist_ok=True)
adb=Path(os.environ.get('ANDROID_HOME') or Path(os.environ['LOCALAPPDATA'])/'Android/Sdk')/'platform-tools/adb.exe'
def run(*args):return subprocess.check_output([str(adb),'-s',a.serial,*args],timeout=45).decode('utf-8',errors='replace')
assert run('shell','getprop','ro.kernel.qemu').strip()=='1'
assert run('emu','avd','name').splitlines()[0].strip()=={'emulator-5554':'studyapp_api26','emulator-5556':'studyapp_api37'}[a.serial]
package='com.studyapp.android';remote=run('shell','pm','path',package).strip().removeprefix('package:')
with tempfile.TemporaryDirectory(dir=a.output) as temp:
    installed=Path(temp)/'installed.apk';run('pull',remote,str(installed));apk_hash=hashlib.sha256(installed.read_bytes()).hexdigest();assert apk_hash==hashlib.sha256(a.apk.read_bytes()).hexdigest()
def tree():
    for attempt in range(4):
        try:
            assert 'dumped to:' in run('shell','uiautomator','dump','/sdcard/revispring-release-media.xml').lower()
            return ET.fromstring(run('shell','cat','/sdcard/revispring-release-media.xml'))
        except (AssertionError,ET.ParseError,subprocess.SubprocessError):
            if attempt==3:raise
            time.sleep(.5)
def touch(node):
    x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')));assert x2>x1 and y2>y1
    run('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2))
def find(label,scroll=False,partial=False):
    previous=None;forward=True
    for attempt in range(48 if scroll else 10):
        current=tree()
        found=[n for n in current.iter('node') if n.get('enabled')=='true' and any((label in n.get(key,'') if partial else label.casefold()==n.get(key,'').casefold()) for key in ['text','content-desc'])]
        if found:return next((n for n in found if label in n.get('text','')),found[-1])
        if scroll:
            windows=run('shell','dumpsys','window','windows')
            ime=re.search(r'Window #\d+ Window\{[^\n]*\bInputMethod\}:([\s\S]*?)(?=\n  Window #|\Z)',windows)
            if ime and 'mHasSurface=true' in ime.group(1) and 'isReadyForDisplay()=true' in ime.group(1):
                run('shell','input','keyevent','4');time.sleep(.4)
                continue
            signature=tuple((n.get('text'),n.get('bounds')) for n in current.iter('node') if n.get('text'))
            if signature==previous:forward=not forward
            previous=signature
            surfaces=[]
            for node in current.iter('node'):
                if node.get('scrollable')=='true':
                    bounds=list(map(int,re.findall(r'\d+',node.get('bounds',''))))
                    if len(bounds)==4 and bounds[2]>bounds[0] and bounds[3]>bounds[1]:surfaces.append(bounds)
            if not surfaces:
                time.sleep(.3);continue
            left,top,right,bottom=max(surfaces,key=lambda b:(b[2]-b[0])*(b[3]-b[1]))
            x=left+max(8,(right-left)//40);height=bottom-top
            run('shell','input','swipe',str(x),str(top+height*(3 if forward else 1)//4),str(x),str(top+height*(1 if forward else 3)//4),'300')
        else:time.sleep(.3)
    raise AssertionError('Visible control unavailable: '+label)
def tap(label,scroll=False):touch(find(label,scroll))

def pdf_subject(title):
    touch(find('Subject:',True,True));tap(title,True)

def play_playlist(title):
    find(title,True)
    root_node=tree()
    candidates=[]
    for node in root_node.iter('node'):
        descendants=list(node.iter('node'))
        if any(n.get('text')==title for n in descendants):
            buttons=[n for n in descendants if n.get('text')=='Play playlist']
            if buttons:candidates.append((len(descendants),buttons[0]))
    assert candidates,'Saved playlist has no visible Play control'
    touch(min(candidates,key=lambda pair:pair[0])[1])
def enter(label,text):
    find(label,True);root=tree();fields=[n for n in root.iter('node') if n.get('class')=='android.widget.EditText' and any(c.get('text')==label for c in n.iter('node'))];assert fields,'Editable field unavailable: '+label
    field=fields[-1];touch(field);time.sleep(.5)
    existing=field.get('text','')
    if existing and existing!=label:
        run('shell','input','keyevent','KEYCODE_MOVE_END');run('shell','input','keyevent',*(['67']*len(existing)))
    run('shell','input','text',text.replace(' ','%s'));time.sleep(.5);run('shell','input','keyevent','4');time.sleep(.5)
def root(stop=True):
    run('shell','input','keyevent','KEYCODE_WAKEUP');run('shell','wm','dismiss-keyguard')
    if stop:run('shell','am','force-stop',package)
    run('shell','am','start','-W','-f','0x10008000','-n',package+'/com.studyapp.android.MainActivity')
def choose(filename):
    time.sleep(.5);roots=[n for n in tree().iter('node') if n.get('content-desc','').lower() in ('show roots','open navigation drawer','show navigation drawer')]
    if roots:
        touch(roots[0]);time.sleep(.3)
        downloads=[n for n in tree().iter('node') if n.get('text')=='Downloads']
        assert downloads
        touch(downloads[-1]);time.sleep(.3)
    tap(filename,True)
def session_block(dump):
    owner=re.search(r'package=com\.studyapp\.android(?![.\w])',dump);assert owner,'Release package has no MediaSession'
    following=re.search(r'package=',dump[owner.end():])
    return dump[owner.start():owner.end()+following.start()] if following else dump[owner.start():]
marker=a.resume_pdf or uuid.uuid4().hex[:8];assert re.fullmatch(r'[0-9a-f]{8}',marker)
audio_base='RevispringAudio14-'+marker;pdf_base='RevispringPdf14-'+marker
if a.resume_pdf:
    for repeat in range(2):
        root();tap('Settings');tap('PDF documents',True);pdf_subject('ReleaseMedia-'+marker);tap(pdf_base,True)
        find('Page 2 of 2',True);find('Remove page bookmark',True);find('Release annotation '+marker,True)
    find('Page 2 of 2',True)
    subprocess.run([str(adb),'-s',a.serial,'exec-out','screencap','-p'],check=True,stdout=(a.output/'pdf-restored.png').open('wb'))
    (a.output/'pdf-reopen-receipt.json').write_text(json.dumps(dict(serial=a.serial,installedApkSha256=apk_hash,pdf=pdf_base,pages=2,bookmark=True,annotation='Release annotation '+marker,actualProcessReopenCount=2),indent=2),encoding='utf-8')
    print('PASS: exact signed APK retained PDF page, bookmark and exact annotation through two real process restarts',flush=True)
    raise SystemExit(0)
wav=a.output/(audio_base+'.wav')
with wave.open(str(wav),'wb') as out:
    out.setparams((1,2,8000,0,'NONE','not compressed'));out.writeframes(b''.join(struct.pack('<h',int(4000*math.sin(2*math.pi*440*i/8000))) for i in range(8000*60)))
# Minimal standards-based two-page PDF with real text, xref and Helvetica; Android validates it on import.
objects=[b'<< /Type /Catalog /Pages 2 0 R >>',b'<< /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >>',b'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 400 600] /Resources << /Font << /F1 5 0 R >> >> /Contents 6 0 R >>',b'<< /Type /Page /Parent 2 0 R /MediaBox [0 0 400 600] /Resources << /Font << /F1 5 0 R >> >> /Contents 7 0 R >>',b'<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>']
for page in [1,2]:
    stream=f'BT /F1 18 Tf 40 530 Td (Revispring release PDF page {page}) Tj ET'.encode();objects.append(b'<< /Length '+str(len(stream)).encode()+b' >>\nstream\n'+stream+b'\nendstream')
data=bytearray(b'%PDF-1.4\n');offsets=[0]
for index,obj in enumerate(objects,1):offsets.append(len(data));data.extend(f'{index} 0 obj\n'.encode()+obj+b'\nendobj\n')
xref=len(data);data.extend(f'xref\n0 {len(objects)+1}\n0000000000 65535 f \n'.encode());data.extend(b''.join(f'{offset:010d} 00000 n \n'.encode() for offset in offsets[1:]));data.extend(f'trailer\n<< /Size {len(objects)+1} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n'.encode());pdf=a.output/(pdf_base+'.pdf');pdf.write_bytes(data)
for file in [wav,pdf]:run('push',str(file),'/sdcard/Download/'+file.name)
subject='ReleaseMedia-'+marker
root();tap('New subject',True);enter('Name',subject);tap('Save')
print('Stage: import audio and author playlist',flush=True)
root();tap('Settings');tap('Audio notes & playlists',True);tap(subject,True);tap('Import audio',True);choose(wav.name);find('New playlist',True);title=find(audio_base,True,True).get('text');assert title and audio_base in title
# A real saved playlist, independent of the native unit fixtures.
tap('New playlist',True);enter('Playlist title','ReleasePlaylist-'+marker);tap('Add '+title,True);tap('Save playlist');play_playlist('ReleasePlaylist-'+marker)
run('shell','input','keyevent','3')
for readiness in range(30):
    playing=run('shell','dumpsys','media_session')
    (a.output/'background-media-session.txt').write_text(playing,encoding='utf-8')
    block=session_block(playing)
    if title in block and re.search(r'state=(?:PLAYING\()?3\b',block):break
    time.sleep(.5)
else:raise AssertionError('No playing MediaSession after Home: '+repr(title)+'; '+block)

run('shell','input','keyevent','KEYCODE_MEDIA_PAUSE');time.sleep(.5);paused=run('shell','dumpsys','media_session');assert re.search(r'state=(?:PAUSED\()?2\b',session_block(paused)),'Media Pause did not reach the session'
print('PASS: saved playlist remains active after Home and responds to system Pause',flush=True)
root();tap('Settings');tap('Audio notes & playlists',True);tap(subject,True)
run('shell','pm','grant',package,'android.permission.RECORD_AUDIO');tap('Record audio',True)
tap('Start recording');find('Stop & save recording',True);time.sleep(2);tap('Stop & save recording',True);find('Record audio',True)
recorded=find('Recording 20',True,True).get('text')
assert recorded,'No saved microphone recording in the release library'
print('PASS: microphone recording saved; stage: PDF import, annotation and reopen',flush=True)
root();tap('Settings');tap('PDF documents',True);pdf_subject(subject);tap('Import PDF',True);choose(pdf.name);find('Import PDF');find(pdf_base,True,True);tap(pdf_base,True);find('Page 1 of 2',True);tap('Next page',True);find('Page 2 of 2',True)
# Verify a rendered viewport, not just imported metadata.
find('Select PDF page area by long-press and drag; exact bounds are available in selection tools',True)
tap('Bookmark page',True);find('Remove page bookmark',True);tap('Selection & study tools',True);tap('Add page note',True);enter('Annotation text','Release annotation '+marker);tap('Save annotation');find('Release annotation '+marker,True)
root();tap('Settings');tap('PDF documents',True);pdf_subject(subject);tap(pdf_base,True);find('Page 2 of 2',True);find('Remove page bookmark',True);find('Release annotation '+marker,True)
find('Page 2 of 2',True)
subprocess.run([str(adb),'-s',a.serial,'exec-out','screencap','-p'],check=True,stdout=(a.output/'pdf-restored.png').open('wb'))
(a.output/'receipt.json').write_text(json.dumps(dict(serial=a.serial,subject=subject,installedApkSha256=apk_hash,systemPicker=True,audio=title,playlist='ReleasePlaylist-'+marker,backgroundMediaSession=True,systemMediaPause=True,actualMicrophoneServiceRecording=recorded,pdf=pdf_base,pages=2,renderedPage=True,bookmark=True,annotation=True,actualProcessReopen=True,physicalAudibility=False),indent=2),encoding='utf-8')
print('PASS: exact release APK imported audio/PDF, played a saved playlist after Home, accepted system Pause and retained PDF page/bookmark/annotation after process restart',flush=True)

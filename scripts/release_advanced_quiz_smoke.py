"""Physical eight-type study and immutable review checks on a named emulator's exact APK."""
import argparse,hashlib,json,os,re,subprocess,tempfile,time,uuid
from datetime import date,timedelta
from pathlib import Path
import xml.etree.ElementTree as ET
p=argparse.ArgumentParser();p.add_argument('--serial',required=True,choices=['emulator-5554','emulator-5556']);p.add_argument('--apk',required=True,type=Path);p.add_argument('--output',required=True,type=Path);p.add_argument('--from-stage',choices=['quiz','exam'],default='quiz');a=p.parse_args();a.output.mkdir(parents=True,exist_ok=True)
adb=Path(os.environ.get('ANDROID_HOME') or Path(os.environ['LOCALAPPDATA'])/'Android/Sdk')/'platform-tools/adb.exe'
package='com.studyapp.android'
def run(*words):return subprocess.check_output([str(adb),'-s',a.serial,*words],timeout=45).decode('utf-8',errors='replace')
assert run('shell','getprop','ro.kernel.qemu').strip()=='1'
assert run('emu','avd','name').splitlines()[0].strip()=={'emulator-5554':'studyapp_api26','emulator-5556':'studyapp_api37'}[a.serial]
remote=run('shell','pm','path',package).strip().removeprefix('package:')
assert re.fullmatch(r'/data/app/[^\s]+/base\.apk',remote)
with tempfile.TemporaryDirectory(dir=a.output) as temporary:
    installed=Path(temporary)/'installed.apk';run('pull',remote,str(installed));apk_hash=hashlib.sha256(installed.read_bytes()).hexdigest();assert apk_hash==hashlib.sha256(a.apk.read_bytes()).hexdigest()
def tree():
    for attempt in range(4):
        try:
            if 'dumped to:' not in run('shell','uiautomator','dump','/sdcard/revispring-eight-types.xml').lower():
                raise RuntimeError('No fresh UI hierarchy returned during window transition')
            result=ET.fromstring(run('shell','cat','/sdcard/revispring-eight-types.xml'))
            assert not any(n.get('resource-id') in ('android:id/aerr_wait','android:id/aerr_close') for n in result.iter('node')),'Android error dialog blocks the probe'
            return result
        except (ET.ParseError,subprocess.SubprocessError,RuntimeError):
            if attempt==3:raise
            time.sleep(.5)
def hide_keyboard():
    shown=bool(re.search(r'\bmInputShown=true\b',run('shell','dumpsys','input_method')))
    if not shown:
        windows=run('shell','dumpsys','window','windows')
        ime=re.search(r'Window #\d+ Window\{[^\n]*\bInputMethod\}:([\s\S]*?)(?=\n  Window #|\Z)',windows)
        shown=bool(ime and 'mHasSurface=true' in ime.group(1) and 'isReadyForDisplay()=true' in ime.group(1))
    if shown:
        run('shell','input','keyevent','4');time.sleep(.5)
def find(label,scroll=True,partial=False):
    previous=None;forward=True
    for attempt in range(36 if scroll else 12):
        root=tree()
        for n in root.iter('node'):
            if n.get('enabled')!='true':continue
            values=[n.get('text',''),n.get('content-desc','')]
            if any(label in value if partial else label==value for value in values):
                bounds=list(map(int,re.findall(r'\d+',n.get('bounds',''))))
                if len(bounds)==4 and bounds[2]>bounds[0] and bounds[3]>bounds[1]:return n
        if scroll:
            hide_keyboard()
            signature=tuple((n.get('text'),n.get('bounds')) for n in root.iter('node') if n.get('text'))
            if signature==previous:forward=not forward
            previous=signature
            surfaces=[]
            for node in root.iter('node'):
                if node.get('scrollable')=='true':
                    bounds=list(map(int,re.findall(r'\d+',node.get('bounds',''))))
                    if len(bounds)==4 and bounds[2]>bounds[0] and bounds[3]>bounds[1]:surfaces.append(bounds)
            if not surfaces:
                time.sleep(.3);continue
            left,top,right,bottom=max(surfaces,key=lambda b:(b[2]-b[0])*(b[3]-b[1]))
            x=left+max(8,(right-left)//40);height=bottom-top
            run('shell','input','swipe',str(x),str(top+height*(3 if forward else 1)//4),str(x),str(top+height*(1 if forward else 3)//4),'300')
        else:time.sleep(.3)
    (a.output/'failed-window.xml').write_text(ET.tostring(tree(),encoding='unicode'),encoding='utf-8')
    raise AssertionError('Visible control unavailable: '+label)
def touch(node):
    left,top,right,bottom=map(int,re.findall(r'\d+',node.get('bounds')))
    run('shell','input','tap',str((left+right)//2),str((top+bottom)//2));time.sleep(.2)
def tap(label):
    previous=None
    for attempt in range(12):
        find(label);root=tree();parents={child:parent for parent in root.iter('node') for child in parent}
        targets=[]
        for node in root.iter('node'):
            if label not in (node.get('text'),node.get('content-desc')):continue
            owner=node
            while owner.get('clickable')!='true' and owner in parents:owner=parents[owner]
            if owner.get('clickable')=='true' and owner.get('enabled')=='true':
                bounds=list(map(int,re.findall(r'\d+',owner.get('bounds',''))))
                if len(bounds)==4 and bounds[2]>bounds[0] and bounds[3]>bounds[1]:targets.append(owner)
        if targets:
            current=targets[0];bounds=current.get('bounds')
            if bounds==previous:touch(current);return
            previous=bounds
        else:previous=None
        time.sleep(.3)
    raise AssertionError('Enabled control bounds did not settle: '+label)

def enter(label,value):
    find(label);fields=[n for n in tree().iter('node') if n.get('class')=='android.widget.EditText' and any(c.get('text')==label for c in n.iter('node'))]
    assert fields,'Missing editable field: '+label
    field=fields[-1];touch(field);time.sleep(.5);existing=field.get('text','')
    if existing and existing!=label:
        assert len(existing)<4096;run('shell','input','keyevent','KEYCODE_MOVE_END');run('shell','input','keyevent',*(['67']*len(existing)))
    run('shell','input','text',value.replace(' ','%s'));time.sleep(.6);hide_keyboard()
def restart():
    run('shell','input','keyevent','KEYCODE_WAKEUP');run('shell','wm','dismiss-keyguard');run('shell','am','force-stop',package);run('shell','am','start','-W','-f','0x10008000','-n',package+'/com.studyapp.android.MainActivity')
def ordering_position(label):
    for attempt in range(8):
        find(label);root=tree();parents={child:parent for parent in root.iter('node') for child in parent}
        nodes=[n for n in root.iter('node') if n.get('text')==label]
        for target in nodes:
            owner=target
            while owner in parents:
                owner=parents[owner]
                positions=[int(m.group(1)) for n in owner.iter('node') if (m:=re.fullmatch(r'Position (\d+)',n.get('text','')))]
                if len(positions)==1:return positions[0]
        # Bring a clipped position heading back into the visible scroll viewport.
        surfaces=[list(map(int,re.findall(r'\d+',n.get('bounds','')))) for n in root.iter('node') if n.get('scrollable')=='true']
        assert surfaces,'No ordering scroll viewport'
        left,top,right,bottom=max(surfaces,key=lambda b:(b[2]-b[0])*(b[3]-b[1]));x=left+max(8,(right-left)//40);height=bottom-top
        run('shell','input','swipe',str(x),str(top+height//3),str(x),str(top+height//3+height//5),'300')
    raise AssertionError('No visible position belongs to '+label)

def arrange_sample_order():
    labels=['Try to answer','Reveal and compare','Rate your recall'];moves=0
    # Ordering questions are always scrambled, independently of choice shuffling.
    # Exercise a real move even when this random initial order is already correct.
    if ordering_position(labels[0])==1:
        tap('Move item 1 later');assert ordering_position(labels[0])==2;moves+=1
    for expected,label in enumerate(labels,1):
        for attempt in range(6):
            current=ordering_position(label)
            if current==expected:break
            delta=-1 if current>expected else 1
            tap(f'Move item {current} '+('earlier' if delta<0 else 'later'))
            assert ordering_position(label)==current+delta,'Ordering move did not update the selected item'
            moves+=1
        else:raise AssertionError('Could not arrange '+label)
    assert [ordering_position(label) for label in labels]==[1,2,3]
    tap('Order confirmed' if moves else 'Use this order')
    print('PASS: actual ordering move controls arranged all three displayed items',flush=True)

def capture(name):
    with (a.output/name).open('wb') as destination:subprocess.run([str(adb),'-s',a.serial,'exec-out','screencap','-p'],check=True,stdout=destination)
if a.from_stage=='quiz':
    restart();tap('Settings');tap('Getting started & examples');tap('Add sample study library');tap('Add examples');find('Ready to study')
    # Content visibility after restart, rather than a transient snackbar, proves publication.
    restart();tap('Explore Revispring');tap('Try every question type');tap('Start quiz')
    find('Answer before revealing');capture('eight-types-quiz.png');tap('Answer before revealing');tap('Next')
    tap('Imported notes');tap('Saved quizzes');tap('Next');tap('True');tap('Next')
    enter('Numerical response','900');tap('Next');enter('Missing word','reveal');tap('Next')
    tap('Match 1: Choose answer');tap('Read a reference');tap('Match 2: Choose answer');tap('Recall a prompt');tap('Next')
    arrange_sample_order();tap('Next')
    enter('Written response','Choose a small topic and recall before looking. Compare the answer and review tomorrow.');tap('Finish quiz');tap('Confirm')
    find('87.5% · Pending self-assessment');find('7 / 8 points')
    print('PASS: all eight physical question flows; seven objective answers correct and written response pending',flush=True)
    tap('Assess written response');enter('Self-assessment percent (0–100)','100');enter('Assessment note (optional)','Compared against the saved rubric');tap('Save assessment');find('100.0% · Passes threshold with self-assessment')
    restart();tap('History');tap('Try every question type');find('100.0% · Passes threshold with self-assessment');tap('View original completion result');find('87.5% · Pending self-assessment');find('7 / 8 points');capture('original-eight-type-result.png')
    (a.output/'receipt.json').write_text(json.dumps(dict(serial=a.serial,installedApkSha256=apk_hash,questionTypes=['SINGLE','MULTIPLE','TRUE_FALSE','NUMERICAL','FILL_BLANKS','MATCHING','ORDERING','DESCRIPTIVE'],objectiveCorrect=7,originalPercent=87.5,originalWrittenPending=True,selfAssessedPercent=100.0,savedSelfAssessmentAfterActualProcessRestart=True,originalCompletionUnchanged=True,physicalInput=True),indent=2),encoding='utf-8')
    print('PASS: self-assessment survives an actual process restart; original completion remains unchanged',flush=True)

# A second exact-artifact flow covers actual exam persistence and bounded plan deduplication.
def open_exam_plan(title):
    previous=None
    for attempt in range(12):
        find(title);root=tree();parents={child:parent for parent in root.iter('node') for child in parent}
        anchors=[n for n in root.iter('node') if n.get('text')==title]
        assert len(anchors)==1,'The synthetic exam title is not unique'
        anchor=list(map(int,re.findall(r'\d+',anchors[0].get('bounds',''))));targets=[]
        for node in root.iter('node'):
            if node.get('text')!='Build study plan':continue
            owner=node
            while owner.get('clickable')!='true' and owner in parents:owner=parents[owner]
            bounds=list(map(int,re.findall(r'\d+',owner.get('bounds',''))))
            if owner.get('enabled')=='true' and len(bounds)==4 and bounds[1]>=anchor[3] and bounds[2]>bounds[0] and bounds[3]>bounds[1]:targets.append((bounds[1],owner))
        if targets:
            owner=min(targets,key=lambda item:item[0])[1];identity=(anchors[0].get('bounds'),owner.get('bounds'))
            if identity==previous:touch(owner);return
            previous=identity;time.sleep(.3);continue
        previous=None
        surfaces=[list(map(int,re.findall(r'\d+',n.get('bounds','')))) for n in root.iter('node') if n.get('scrollable')=='true']
        assert surfaces,'No exam list viewport'
        left,top,right,bottom=max(surfaces,key=lambda b:(b[2]-b[0])*(b[3]-b[1]));x=left+max(8,(right-left)//40);height=bottom-top
        run('shell','input','swipe',str(x),str(top+height*3//4),str(x),str(top+height*3//4-height//5),'300')
    raise AssertionError('No stable plan action follows the exact saved exam title')
marker=uuid.uuid4().hex[:8];exam_title='Release exam '+marker;exam_date=(date.today()+timedelta(days=7)).isoformat()
restart();tap('Settings');tap('Exams & syllabus');tap('New exam');enter('Exam title',exam_title);enter('Exam date (YYYY-MM-DD)',exam_date)
tap('Add syllabus topic');enter('Topic 1','Cell transport');enter('Estimated minutes','120');tap('Save exam');find(exam_title);find('0/1 topics complete · 120 estimated minutes remaining')
restart();tap('Settings');tap('Exams & syllabus');find(exam_title);open_exam_plan(exam_title);enter('Minutes available per day (1–480)','60');tap('Generate proposal')
summary=find('minutes planned',partial=True).get('text','');values=re.search(r'(\d+) new tasks · (\d+) minutes planned · (\d+) minutes do not fit',summary);assert values,'No actual plan summary'
tasks,minutes,unscheduled=map(int,values.groups());assert 1<=tasks<=7 and minutes==120 and unscheduled==0,(tasks,minutes,unscheduled)
capture('exam-plan.png');tap('Add proposed tasks');find(exam_title)
restart();tap('Settings');tap('Exams & syllabus');find(exam_title);open_exam_plan(exam_title);hide_keyboard();tap('Generate proposal');find('0 new tasks · 0 minutes planned · 0 minutes do not fit')
(a.output/'examination-receipt.json').write_text(json.dumps(dict(serial=a.serial,installedApkSha256=apk_hash,examTitle=exam_title,examDate=exam_date,syllabusMinutes=120,actualProcessRestartsAfterSave=2,reviewedPlanTasks=tasks,plannedMinutes=minutes,unscheduledMinutes=unscheduled,duplicateProposedTasks=0,physicalInput=True),indent=2),encoding='utf-8')
print('PASS: exact signed APK saved an exam/syllabus, persisted its reviewed plan and proposed no duplicate tasks after restart',flush=True)

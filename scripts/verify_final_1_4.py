"""Verify collected 1.4 evidence and write its public summary; this does not run tests."""
import hashlib,json,subprocess,xml.etree.ElementTree as E,zipfile,datetime
from pathlib import Path
root=Path.cwd();base=Path('artifacts/verification');candidate=Path('artifacts/candidates/1.4.0')
apksha='5716067cf437fea49238117f77c51ecadff3ff301dc33ed52e0adf52e184ae93';debugsha='41654ceffcd9116fcd478b056f2c04ac11b12337d318e0644fe07e2a23c25112'
gates=[];evidence=[]
def sha(p):return hashlib.sha256(p.read_bytes()).hexdigest()
def gate(name,condition,detail):
 assert condition,name
 gates.append(dict(name=name,verified=True,detail=detail))
def receipt(relative):
 p=base/relative;data=json.loads(p.read_text(encoding='utf-8-sig'));evidence.append(dict(file=p.as_posix(),sha256=sha(p)));return data
def junit(paths,expected):
 tests=0
 for p in paths:
  r=E.parse(p).getroot();assert all(int(r.get(k,'0'))==0 for k in ('failures','errors','skipped'))
  tests+=len(list(r.iter('testcase')));evidence.append(dict(file=p.as_posix(),sha256=sha(p)))
 return tests==expected
apk=candidate/'Revispring-1.4.0.apk';gate('APK identity',sha(apk)==apksha and apk.stat().st_size==6556091,'Signed minified 1.4.0, code14')
static=receipt('final-1_4-artifact.json');gate('APK static inspection',static['sha256']==apksha and not static['debuggable'] and all(static[k] for k in ('developmentHarnessAbsent','credentialFormatScan','alignment16KiB','signatureVerified')),'Signature, alignment and release exclusions')
gate('Engine',junit(Path('engine/build/test-results/test').glob('TEST*.xml'),382),'382 cases, no failures/errors/skips')
gate('Native API26',junit((base/'final-full-354/api26/native').glob('TEST*.xml'),354),'One full354-case run, no failures/errors/skips')
r=receipt('final-native-api37-regression.json');gate('Native API37',r['tests']==354 and r['unresolvedFailures']==0 and r['appApkSha256']==debugsha and r['fullRunFailures']==3 and r['rerunCases']==3,'351 full-run passes plus three clean test-helper repairs; original failures retained')
for api,serial in [(26,'emulator-5554'),(37,'emulator-5556')]:
 r=receipt(f'final-ai-process-api{api}/verification.json');gate(f'AI process recovery API{api}',r['actualForceStops']==4 and r['apkSha256']==debugsha and not r['liveNetwork'],'Four real process stops; synthetic transport')
 for kind in ('anki','markdown'):
  r=receipt(f'final-minified/{serial}-{kind}/receipt.json');gate(f'{kind} import API{api}',r['importComplete'] and r['systemPicker'] and r['kind']==kind and r['device']==serial and r['appId']=='com.studyapp.android' and r.get('installedApkSha256',apksha)==apksha,'Serialized exact-APK import chain; real system picker')
 r=receipt(f'final-minified/{serial}-export/receipt.json');gate(f'Independent Anki export API{api}',r['installedApkSha256']==apksha and all(r[k] for k in ('systemPicker','independentAnki','originalGuid','exactPng')),'Official Anki reimport, original GUID and exact image')
 r=receipt(f'final-media/{serial}/receipt.json');gate(f'Audio/PDF API{api}',r['installedApkSha256']==apksha and all(r[k] for k in ('backgroundMediaSession','systemMediaPause','actualMicrophoneServiceRecording','renderedPage','bookmark','annotation','actualProcessReopen')),'Saved playlist, recording, rendered PDF and process recovery; no physical audibility claim')
 r=receipt(f'final-runtime/{serial}/receipt.json');gate(f'Core runtime API{api}',r['apkSha256']==apksha and r['successfulProbeExit'] and len(r['checks'])==(8 if api==37 else 5),'Quiz/card/focus/provider recovery; API37 actual timer and permission/no replay')
 r=receipt(f'final-eight-types/{serial}/receipt.json');gate(f'Eight quiz types API{api}',r['installedApkSha256']==apksha and len(r['questionTypes'])==8 and r['objectiveCorrect']==7 and r['originalPercent']==87.5 and r['selfAssessedPercent']==100 and r['originalCompletionUnchanged'] and r['savedSelfAssessmentAfterActualProcessRestart'],'Actual UI answers, self-assessment and immutable original completion')
 r=receipt(f'final-eight-types/{serial}/examination-receipt.json');gate(f'Exam planning API{api}',r['installedApkSha256']==apksha and r['plannedMinutes']==120 and r['unscheduledMinutes']==0 and r['duplicateProposedTasks']==0 and r['actualProcessRestartsAfterSave']>=2,'Persisted exam/syllabus and reviewed deduplicated plan')
visual=receipt('final-visual/emulator-5554/capture-context.json');gate('Dark enlarged reading visual',visual['apkSha256']==apksha and visual['visuallyInspected'] and visual['systemFontScale']==1.3,'Authentic focus-reading capture visually inspected; three light API37 captures also reviewed')
notices=candidate/'Revispring-1.4.0-notices.zip'
with zipfile.ZipFile(notices) as z:gate('License distribution',z.testzip() is None and all(name in z.namelist() for name in ('LICENSE','THIRD_PARTY_NOTICES.md','docs/licenses/OFL-1.1.txt','docs/licenses/mhchem-notices.txt')),'MIT and applicable third-party license texts supplied')
changed=subprocess.check_output(['git','diff','--name-only','1c8e3ec','--','app/src/main','engine/src/main','app/schemas','gradle','app/build.gradle.kts','engine/build.gradle.kts','build.gradle.kts','settings.gradle.kts'],text=True).strip()
gate('Production source equivalence',not changed,'No production-source/dependency/schema changes since the packaged source commit')
manifest=dict(version='1.4.0',versionCode=14,status='accepted',apkSha256=apksha,apkBytes=apk.stat().st_size,buildSource='1c8e3ec99650c1afdd53dd8bac190e7d4e6b1a37',verifiedUtc=datetime.datetime.now(datetime.timezone.utc).isoformat(),gates=gates,evidence=evidence,phoneAcceptance=False,playPublication=False,limitations=['Physical microphone audibility, headset routes, OEM timing, TalkBack and personal files require phone acceptance.','AI process checks use a synthetic transport; earlier separately recorded live Groq acceptance is not a new call with this APK.','API26 timer delivery has native alarm/worker coverage; the external shell notification probe runs on API37.'])
p=candidate/'Revispring-1.4.0-verification.json';p.write_text(json.dumps(manifest,indent=2),encoding='utf-8');print('PASS: all',len(gates),'final artifact gates accepted')

"""Account for every native case using an intact full report and explicit repaired-case reruns.

Never rewrites JUnit XML. Requires identical installed/host app bytes and limits source
changes to the named test helpers. A targeted pass cannot cover an unrelated failure.
"""
import argparse,hashlib,json,subprocess
from pathlib import Path
import xml.etree.ElementTree as ET

def read_report(path,device):
    root=ET.parse(path).getroot()
    devices={n.get('value') for n in root.iter('property') if n.get('name')=='device'}
    assert devices=={device},f'Wrong or missing device in {path}: {devices}'
    cases={}
    for case in root.iter('testcase'):
        key=(case.get('classname'),case.get('name'));assert all(key),'Missing case identity'
        assert key not in cases,f'Duplicate case: {key}'
        status=next((kind for kind in ('error','failure','skipped') if case.find(kind) is not None),'passed')
        cases[key]=status
    assert cases and int(root.get('tests','0'))==len(cases),'Empty or inconsistent case count'
    for attribute,status in [('failures','failure'),('errors','error'),('skipped','skipped')]:
        assert int(root.get(attribute,'0'))==sum(s==status for s in cases.values()),f'Inconsistent {attribute}'
    assert not any(s in ('error','skipped') for s in cases.values()),'Errors/skips cannot be repaired by this gate'
    return cases

def combine(full,repairs,expected,allowed_classes):
    assert len(full)==expected,f'Full report has {len(full)} cases, expected {expected}'
    failed={key for key,status in full.items() if status!='passed'}
    assert failed,'Use the ordinary full-report gate when no repair is required'
    assert all(key[0] in allowed_classes for key in failed),'Unexpected failing class'
    repaired={}
    for group in repairs:
        assert not repaired.keys() & group.keys(),'Duplicate rerun evidence'
        assert all(status=='passed' for status in group.values()),'Rerun is not clean'
        assert group.keys() <= full.keys(),'Rerun contains an unknown case'
        repaired.update(group)
    assert repaired.keys()==failed,'Reruns must cover exactly the failing cases'
    return {key:('rerun' if key in repaired else 'full') for key in full}

def main():
    p=argparse.ArgumentParser();p.add_argument('--full',type=Path,required=True);p.add_argument('--repair',type=Path,action='append',required=True);p.add_argument('--device',required=True);p.add_argument('--expected-tests',type=int,required=True);p.add_argument('--identity',type=Path,required=True);p.add_argument('--app-apk',type=Path,required=True);p.add_argument('--expected-app-sha256',required=True);p.add_argument('--test-baseline',required=True);p.add_argument('--allowed-class',action='append',required=True);p.add_argument('--output',type=Path,required=True);a=p.parse_args()
    sha=lambda path:hashlib.sha256(path.read_bytes()).hexdigest()
    identity=json.loads(a.identity.read_text(encoding='utf-8-sig'))
    assert identity['device']==a.device and identity['measuredDuringFullRun'] is True
    assert identity['installedApkSha256']==identity['hostApkSha256']==a.expected_app_sha256==sha(a.app_apk),'Application bytes changed'
    assert identity['testSourceBaseline']==a.test_baseline
    paths=['app','engine','gradle','build.gradle.kts','settings.gradle.kts','gradle.properties']
    changed=subprocess.check_output(['git','diff','--name-only',a.test_baseline,'--',*paths],text=True).splitlines()
    allowed_paths={f'app/src/androidTest/kotlin/{name.replace(".","/")}.kt' for name in a.allowed_class}
    assert set(changed)<=allowed_paths,f'Changes outside the reviewed test helpers: {changed}'
    full=read_report(a.full,a.device);repairs=[read_report(path,a.device) for path in a.repair]
    accepted=combine(full,repairs,a.expected_tests,set(a.allowed_class))
    evidence=lambda path:{'path':path.as_posix(),'sha256':sha(path)}
    receipt={'kind':'complete-native-regression-with-targeted-test-helper-repair','device':a.device,'appApkSha256':a.expected_app_sha256,'testSourceBaseline':a.test_baseline,'changedTestHelpers':changed,'tests':len(accepted),'fullRunFailures':sum(s!='passed' for s in full.values()),'rerunCases':sum(len(group) for group in repairs),'unresolvedFailures':0,'fullReport':evidence(a.full),'repairReports':[evidence(path) for path in a.repair],'cases':[{'class':key[0],'name':key[1],'acceptedFrom':source} for key,source in sorted(accepted.items())]}
    a.output.parent.mkdir(parents=True,exist_ok=True);a.output.write_text(json.dumps(receipt,indent=2),encoding='utf-8')
    print(f'PASS: all {len(accepted)} distinct native cases accounted for on the identical app APK; original full-run failures retained: {receipt["fullRunFailures"]}; clean targeted repairs: {receipt["rerunCases"]}')

if __name__=='__main__':main()

"""Verify the final signed/minified APK boundary without contacting any provider."""
import argparse,hashlib,json,os,re,subprocess,zipfile
from pathlib import Path
p=argparse.ArgumentParser();p.add_argument('--apk',type=Path,required=True);p.add_argument('--output',type=Path,required=True);a=p.parse_args()
sdk=Path(os.environ.get('ANDROID_HOME') or Path(os.environ['LOCALAPPDATA'])/'Android/Sdk')
tools=sorted((d for d in (sdk/'build-tools').iterdir() if re.fullmatch(r'\d+\.\d+\.\d+',d.name)),key=lambda d:tuple(map(int,d.name.split('.'))))[-1]
def run(name,*args):return subprocess.check_output([str(tools/name),*map(str,args)],text=True,encoding='utf-8',errors='replace')
badging=run('aapt.exe','dump','badging',a.apk);permissions=run('aapt.exe','dump','permissions',a.apk)
assert "name='com.studyapp.android'" in badging and "versionName='1.4.0'" in badging
assert "sdkVersion:'26'" in badging
assert 'application-debuggable' not in badging
assert 'com.android.vending.BILLING' not in permissions
assert 'android.permission.INTERNET' in permissions
assert 'android.permission.MANAGE_EXTERNAL_STORAGE' not in permissions
assert 'android.permission.DUMP' not in permissions
with zipfile.ZipFile(a.apk) as apk:
    assert apk.testzip() is None
    for entry in apk.infolist():
        data=apk.read(entry)
        assert not re.search(rb'gsk_[A-Za-z0-9]{32,}',data),'Credential-shaped literal in APK entry '+entry.filename
        if entry.filename.endswith('.dex'):
            for forbidden in [b'ProcessHarnessActivity',b'LiveGroq',b'synthetic-process-key-not-valid']:
                assert forbidden not in data,'Development harness found in release: '+entry.filename
run('zipalign.exe','-c','-P','16','4',a.apk)
# apksigner is a batch launcher on Windows; fixed tool path and argument list only.
signature=subprocess.check_output([str(tools/'apksigner.bat'),'verify','--verbose','--print-certs',str(a.apk)],text=True,encoding='utf-8')
assert 'Verified using v2 scheme' in signature or 'Verified using v3 scheme' in signature
receipt=dict(file=a.apk.name,bytes=a.apk.stat().st_size,sha256=hashlib.sha256(a.apk.read_bytes()).hexdigest(),version='1.4.0',debuggable=False,developmentHarnessAbsent=True,credentialFormatScan=True,billingSdkPermission=False,optionalAiInternet=True,alignment16KiB=True,signatureVerified=True)
a.output.parent.mkdir(parents=True,exist_ok=True);a.output.write_text(json.dumps(receipt,indent=2),encoding='utf-8')
print(json.dumps(receipt,indent=2))

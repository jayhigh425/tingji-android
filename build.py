"""Assemble offline Android APKs with the Android SDK and JDK. No Gradle or downloads."""
from pathlib import Path
import os,sys,subprocess,zipfile,shutil,secrets
b=Path(__file__).resolve().parent
os.chdir(b)
g=b/'gen';g.mkdir(exist_ok=True)
jdk=Path(os.environ['JAVA_HOME'])/'bin'
build=Path(os.environ['BUILD_TOOLS'])
android=Path(os.environ['ANDROID_JAR'])
test='--test' in sys.argv
qa=test or '--qa' in sys.argv
dest=g/('tests' if test else 'qa' if qa else 'app')
if dest.exists():
 assert dest.parent.resolve()==g.resolve() and dest.name in ('tests','app','qa')
 shutil.rmtree(dest)
dest.mkdir()
classes=dest/'classes';classes.mkdir()
dex=dest/'dex';dex.mkdir()
generated=dest/'generated';generated.mkdir()
def go(*args,**kw):
 subprocess.run(list(map(str,args)),check=True,**kw)
def java(*args):
 go(jdk/'java.exe','-Dfile.encoding=UTF-8',*args)
aapt=build/'aapt2.exe'
args=[]
if not test:
 go(aapt,'compile','--dir','res','-o',dest/'res.zip')
 assets=dest/'assets';assets.mkdir()
 for name in ['hr','policy']:
  for ext in ('pcm','json','peaks'):
   f=b/'assets'/(name+'.'+ext)
   shutil.copyfile(f,assets/f.name)
 args=['-A',assets,'-0','pcm','-0','peaks','--java',generated,'--custom-package','cn.studyloop.listen',dest/'res.zip']
 if qa:
  shutil.copyfile('tests/assets/probe.mp3',assets/'probe.mp3')
manifest=Path('tests/AndroidManifest.xml' if test else 'AndroidManifest.xml')
if qa:
 xml=manifest.read_text(encoding='utf8').replace('package="cn.studyloop.listen"','package="cn.studyloop.listen.qa"').replace('targetPackage="cn.studyloop.listen"','targetPackage="cn.studyloop.listen.qa"').replace('name=".MainActivity"','name="cn.studyloop.listen.MainActivity"').replace('name=".StudyService"','name="cn.studyloop.listen.StudyService"').replace('label="听记"','label="听记验证版"')
 manifest=dest/'AndroidManifest.xml'
 manifest.write_text(xml,encoding='utf8')
go(aapt,'link','-I',android,'--manifest',manifest,'-o',dest/'base.apk','--min-sdk-version','26','--target-sdk-version','36',*args)
classpath=[str(android)]
if test:classpath+=[str(g/'qa'/'classes')]
go(jdk/'javac.exe','-J-Duser.language=en','-Xlint:-options','-encoding','UTF-8','--release','8','-cp',os.pathsep.join(classpath),'-d',classes,*Path('tests' if test else 'src').rglob('*.java'),*generated.rglob('*.java'))
go(jdk/'jar.exe','cf',dest/'java.jar','-C',classes,'.')
java('-cp',build/'lib/d8.jar','com.android.tools.r8.D8','--release','--lib',android,'--min-api','26','--output',dex,*(['--classpath',g/'qa'/'java.jar'] if test else []),dest/'java.jar')
with zipfile.ZipFile(dest/'base.apk','a') as z:
 for f in dex.glob('*.dex'):z.write(f,f.name)
go(build/'zipalign.exe','-f','-P','16','4',dest/'base.apk',dest/'aligned.apk')
# This private, per-project signing key stays under gen and never goes into a deliverable.
key=g/'tingji.p12'; secret=g/'tingji-key.dpapi'
def dpapi(prog):
 return subprocess.check_output(['pwsh.exe','-NoProfile','-NonInteractive','-Command',prog],text=True).strip()
if not secret.exists() and not key.exists():
 os.environ['SIGN_PASSWORD']=secrets.token_urlsafe(32)
 secret.write_text(dpapi('ConvertFrom-SecureString (ConvertTo-SecureString $env:SIGN_PASSWORD -AsPlainText -Force)'),encoding='ascii')
else:
 os.environ['SIGN_PASSWORD']=dpapi(r'[System.Net.NetworkCredential]::new("",(ConvertTo-SecureString (Get-Content -Raw -LiteralPath ".\gen\tingji-key.dpapi"))).Password')
if not key.exists():
 go(jdk/'keytool.exe','-genkeypair','-alias','tingji','-dname','CN=Tingji Offline Study','-keyalg','RSA','-keysize','3072','-validity','10950','-keystore',key,'-storetype','PKCS12','-storepass:env','SIGN_PASSWORD')
apk=dest/('check.apk' if test else 'Tingji.apk')
signer=build/'lib/apksigner.jar'
java('-jar',signer,'sign','--ks',key,'--ks-pass','env:SIGN_PASSWORD','--v4-signing-enabled','false','--out',apk,dest/'aligned.apk')
java('-jar',signer,'verify','--verbose',apk)
go(build/'zipalign.exe','-c','-P','16','4',apk)
print('APK',apk,apk.stat().st_size)

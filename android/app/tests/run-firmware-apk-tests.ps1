param([string]$JdkPath=$env:JAVA_HOME)
$ErrorActionPreference='Stop'
$project=Split-Path $PSScriptRoot -Parent
$workspace=Split-Path (Split-Path $project -Parent) -Parent
if(!$JdkPath){$JdkPath=(Get-ChildItem (Join-Path $workspace 'tools/jdk') -Directory | Select-Object -First 1).FullName}
$python=Join-Path $workspace 'tools/espressif-c5-v01/python_env/idf5.5_py3.10_env/Scripts/python.exe'
if(!(Test-Path -LiteralPath $python)){$python=(Get-Command python -ErrorAction Stop).Source}
$fixture=Join-Path $project ('build/firmware-apk-fixture-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Force $fixture | Out-Null
# Synthetic valid ESP images, not distributable firmware. Never deploy these APKs.
@"
import importlib.util, pathlib, sys, json, xml.etree.ElementTree as ET
root=pathlib.Path(sys.argv[1]);out=pathlib.Path(sys.argv[2])
spec=importlib.util.spec_from_file_location('fixtures',root/'esp/tests/test_firmware_package.py')
f=importlib.util.module_from_spec(spec);spec.loader.exec_module(f)
builds={}
version=ET.parse(root/'android/app/AndroidManifest.xml').getroot().get('{http://schemas.android.com/apk/res/android}versionName')
for profile in f.m.PROFILES:
 p=out/profile;p.mkdir();f.FirmwareTests().fixture(p,profile);builds[profile]=p
 image=bytearray((p/'RT3_CAN_bridge.bin').read_bytes());image[48:80]=version.encode('ascii').ljust(32,b'\0')
 checksum=0xef
 for value in image[32:288]:checksum^=value
 image[303]=checksum;(p/'RT3_CAN_bridge.bin').write_bytes(image)
 description=json.loads((p/'project_description.json').read_text());description['project_version']=version
 (p/'project_description.json').write_text(json.dumps(description))
f.m.bundle(builds,out/'bundle')
"@ | & $python - $workspace $fixture
if($LASTEXITCODE -ne 0){throw 'Synthetic firmware fixture failed'}
$bundle=Join-Path $fixture 'bundle'
& (Join-Path $PSScriptRoot 'run-firmware-build-tests.ps1') -FirmwareBundleDirectory $bundle
$key=Join-Path $fixture 'fixture-only.p12'
& "$JdkPath/bin/keytool.exe" -genkeypair -keystore $key -storepass android -keypass android -alias firmware-fixture -dname 'CN=Firmware Test Only' -keyalg RSA -validity 1
if($LASTEXITCODE -ne 0){throw 'Test-only key generation failed'}
$names=@('CANORAMA_KEYSTORE','CANORAMA_KEY_ALIAS','CANORAMA_STORE_PASSWORD','CANORAMA_KEY_PASSWORD')
$before=@{};foreach($name in $names){$before[$name]=[Environment]::GetEnvironmentVariable($name,'Process')}
try {
 $env:CANORAMA_KEYSTORE=$key;$env:CANORAMA_KEY_ALIAS='firmware-fixture';$env:CANORAMA_STORE_PASSWORD='android';$env:CANORAMA_KEY_PASSWORD='android'
 $artifacts=Join-Path $fixture 'apk'
 & (Join-Path $project 'build.ps1') -Release -BuildOnly -JdkPath $JdkPath -FirmwareBundleDirectory $bundle -BuildDirectory $artifacts
 . (Join-Path $project 'release-metadata.ps1')
 $version=Get-CanoramaReleaseVersion (Join-Path $project 'AndroidManifest.xml')
 $apk=Join-Path $artifacts ('canorama-'+$version.VersionName+'.apk')
 & $python (Join-Path $workspace 'esp/package-firmware.py') --verify-apk $apk --bundle-dir $bundle --expected-version $version.VersionName
 if($LASTEXITCODE -ne 0){throw 'Release firmware assets differ'}
 # Reuse the release staging directory to prove dev strips stale bundled firmware.
 & (Join-Path $project 'build.ps1') -BuildOnly -JdkPath $JdkPath -BuildDirectory $artifacts
 @"
import pathlib,sys,zipfile
apk=pathlib.Path(sys.argv[1])
with zipfile.ZipFile(apk) as z:
 assert not any(n.startswith('assets/firmware/') for n in z.namelist()), 'Development APK leaked firmware'
print('PASS release exact embedded assets; dev APK contains no firmware, including after release staging reuse')
"@ | & $python - (Join-Path $artifacts 'c4-vts-simulation.apk')
 if($LASTEXITCODE -ne 0){throw 'Development APK leaked firmware'}
 Write-Output "FIXTURE ONLY: synthetic images and test APKs in $fixture; never distribute or install."
} finally {foreach($name in $names){[Environment]::SetEnvironmentVariable($name,$before[$name],'Process')}}

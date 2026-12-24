"""Exact portable Java compile/archive and no protected audience."""
from pathlib import Path
import json,shutil,subprocess,sys,tempfile
from zipfile import ZipFile
from xml.etree import ElementTree as ET
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/"scripts"))
from build import build,java_compiler


def run(candidate):
    with tempfile.TemporaryDirectory() as temp:
        root=Path(temp)
        a,h1=build(candidate,root/"a","portable");b,h2=build(candidate,root/"b","portable")
        assert h1==h2 and a.read_bytes()==b.read_bytes()
        with ZipFile(a) as z:assert b"Project Nayuki" in z.read("META-INF/LICENSE-NAYUKI.txt")
        main=["java","-cp",str(a),"lfc.android.PortableMain"]
        info=json.loads(subprocess.check_output([*main,"test"],text=True,timeout=10))
        assert info=={"service":"LFC-Android","version":"0.1.0-dev.28","foundation_version":"0.1.0-dev.18","profile":"test","audience":"public-only","authenticated":False,"network":"disabled"}
        assert subprocess.run([*main,"production"],capture_output=True,timeout=10).returncode==2
        classes=root/"test-classes";classes.mkdir()
        subprocess.run([*java_compiler(),"-source","8","-target","8","-Xlint:all,-options","-Werror","-cp",str(a),
            "-d",str(classes),str(ROOT/"tests/MobileShellTest.java")],check=True,timeout=30)
        import os
        subprocess.run(["java","-cp",str(a)+os.pathsep+str(classes),"lfc.android.MobileShellTest"],check=True,timeout=5)
        manifest=ET.parse(ROOT/"src/main/AndroidManifest.xml").getroot()
        android="{http://schemas.android.com/apk/res/android}"
        assert [p.get(android+"name") for p in manifest.findall("uses-permission")]==["android.permission.INTERNET","android.permission.CAMERA"]
        assert any(p.get(android+"name")=="android.hardware.camera.any" and p.get(android+"required")=="false" for p in manifest.findall("uses-feature"))
        app=manifest.find("application")
        assert app.get(android+"allowBackup")=="false" and app.get(android+"usesCleartextTraffic")=="false"
        protected={a.get(android+"name"):a.get(android+"exported") for a in app.findall("activity")};assert protected[".AttendeeActivity"]==protected[".StaffActivity"]==protected[".LocalStaffActivity"]=="false"
        assert manifest.get(android+"versionCode")=="28"
        bad=root/"bad";shutil.copytree(candidate,bad)
        pin=json.loads((ROOT/"config/foundation-pin.json").read_text())
        with (bad/pin["artifacts"][1]["name"]).open("ab") as stream:stream.write(b"tampered")
        try:build(bad,root/"invalid","portable")
        except ValueError:pass
        else:raise AssertionError("Tamper not rejected")
    print("Portable Java exact compile/archive, diagnostics, manifest, invalid profile and tamper denial passed. APK not verified.")
    return 0


if __name__=="__main__":raise SystemExit(run(Path(sys.argv[1]).absolute()))

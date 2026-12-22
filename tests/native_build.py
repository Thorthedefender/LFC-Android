"""Actual clean, reproducible unsigned APK and fixture APK, no device simulation."""
from pathlib import Path
import json,subprocess,sys,tempfile
from zipfile import ZipFile
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/"scripts"))
from build import build

def run(candidate,sdk):
    tools=sdk/"build-tools/35.0.0"
    with tempfile.TemporaryDirectory() as d:
        root=Path(d)
        a,h=build(candidate,root/"a","apk",sdk,"35.0.0")
        b,h2=build(candidate,root/"b","apk",sdk,"35.0.0")
        assert h==h2 and a.read_bytes()==b.read_bytes()
        subprocess.run([str(tools/"zipalign"),"-c","4",str(a)],check=True,timeout=15)
        output=subprocess.check_output([str(tools/"aapt2"),"dump","badging",str(a)],text=True,timeout=15)
        assert "package: name='lfc.android'" in output and "minSdkVersion:'26'" in output
        assert "targetSdkVersion:'35'" in output and "android.permission.INTERNET" in output
        with ZipFile(a) as archive:
            assert archive.read("classes.dex").startswith(b"dex\n")
            assert not any(n.startswith("META-INF/") for n in archive.namelist())
        cert,key=root/"cert.pem",root/"key.pem"
        subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-sha256","-nodes","-keyout",str(key),"-out",str(cert),"-days","1","-subj","/CN=synthetic-android","-addext","subjectAltName=IP:127.0.0.1"],check=True,capture_output=True,timeout=20)
        config=root/"feed.json"
        config.write_text(json.dumps({"staff_origin":"https://127.0.0.1:18081","website_origin":"https://127.0.0.1:18082","org_id":"12345678-1234-4321-1234-123456789abc","event_id":"12345678-1234-4321-1234-123456789abd","test_ca_file":str(cert)}))
        c,h3=build(candidate,root/"fixture","apk",sdk,"35.0.0",config)
        assert h3!=h
        subprocess.run([str(tools/"zipalign"),"-c","4",str(c)],check=True,timeout=15)
        print("Actual default unsigned APK reproducibility, DEX, manifest, alignment, and distinct fixture APK verified. No install/device claim.")
if __name__=="__main__":run(Path(sys.argv[1]),Path(sys.argv[2]))

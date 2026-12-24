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
        assert "package: name='lfc.android'" in output and "versionCode='29'" in output and "minSdkVersion:'26'" in output
        assert "targetSdkVersion:'35'" in output and "android.permission.INTERNET" in output and "android.permission.CAMERA" in output
        with ZipFile(a) as archive:
            assert b"LocalAttendeeSetup" in archive.read("classes.dex") and b"loginLocalAttendee" in archive.read("classes.dex") and b"issueLocalRecovery" in archive.read("classes.dex") and b"recoverLocalAttendee" in archive.read("classes.dex") and b"AttendeeRecoveryDisplay" in archive.read("classes.dex") and b"localStaffRecoveryRequest" in archive.read("classes.dex") and b"issueRecovery" in archive.read("classes.dex") and b"BenchProfilePicker" in archive.read("classes.dex") and b"RuntimeBench" in archive.read("classes.dex") and b"AttendeeSections" in archive.read("classes.dex") and b"finishOrder" in archive.read("classes.dex") and b"StaffShifts" in archive.read("classes.dex")
            assert archive.read("classes.dex").startswith(b"dex\n") and b"Project Nayuki" in archive.read("assets/third-party-qr-license.txt") and b"Apache License" in archive.read("assets/third-party-zxing-license.txt")
            assert not any(n.startswith("META-INF/") for n in archive.namelist())
        cert,key=root/"cert.pem",root/"key.pem"
        subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-sha256","-nodes","-keyout",str(key),"-out",str(cert),"-days","1","-subj","/CN=synthetic-android","-addext","subjectAltName=IP:127.0.0.1"],check=True,capture_output=True,timeout=20)
        config=root/"feed.json"
        config.write_text(json.dumps({"staff_origin":"https://127.0.0.1:18081","website_origin":"https://127.0.0.1:18082","org_id":"12345678-1234-4321-1234-123456789abc","event_id":"12345678-1234-4321-1234-123456789abd","test_ca_file":str(cert)}))
        c,h3=build(candidate,root/"fixture","apk",sdk,"35.0.0",config)
        assert h3!=h
        subprocess.run([str(tools/"zipalign"),"-c","4",str(c)],check=True,timeout=15)
        attendee=root/"attendee.json"
        raw={"reg_origin":"https://127.0.0.1:18083","org_id":"12345678-1234-4321-1234-123456789abc","event_id":"12345678-1234-4321-1234-123456789abd","test_ca_file":str(cert)}
        import base64,time
        raw.update(badge_public_key=base64.b64encode(bytes(range(32))).decode(),fixture_epoch=1800000000,fixture_created_epoch_ms=time.time_ns()//1000000)
        attendee.write_text(json.dumps(raw))
        fixture,h4=build(candidate,root/"attendee","apk",sdk,"35.0.0",config,attendee)
        assert h4!=h3 and h4!=h
        subprocess.run([str(tools/"zipalign"),"-c","4",str(fixture)],check=True,timeout=15)
        manifest=subprocess.check_output([str(tools/"aapt2"),"dump","xmltree","--file","AndroidManifest.xml",str(fixture)],text=True,timeout=15)
        assert ".AttendeeActivity" in manifest and "android:exported" in manifest
        with ZipFile(fixture) as archive:
            dex=archive.read("classes.dex");assert b"AttendeeActivity" in dex and b"https://127.0.0.1:18083" in dex
            assert b"PRIVATE KEY" not in dex and b"BadgeDisplay" in dex and b"AndroidBadgeKey" in dex
        for i,invalid in enumerate(({**raw,"proof":"not-accepted"},{**raw,"reg_origin":"https://example.invalid:18083"},{**raw,"test_ca_file":str(key)},{**raw,"badge_public_key":"private-not-valid"})):
            attendee.write_text(json.dumps(invalid))
            try:build(candidate,root/("bad"+str(i)),"apk",sdk,"35.0.0",None,attendee)
            except ValueError:pass
            else:raise AssertionError("Unsafe attendee fixture accepted")
        staff=root/"staff.json"
        staff_raw={"console_origin":"https://127.0.0.1:18084","offline_origin":"https://127.0.0.1:18085","org_id":raw["org_id"],
                   "event_id":raw["event_id"],"test_ca_file":str(cert),"fixture_epoch":1800000000,"fixture_created_epoch_ms":time.time_ns()//1000000}
        staff.write_text(json.dumps(staff_raw))
        apk,staffhash=build(candidate,root/"staff","apk",sdk,"35.0.0",None,None,staff)
        assert staffhash not in (h,h3,h4)
        subprocess.run([str(tools/"zipalign"),"-c","4",str(apk)],check=True,timeout=15)
        with ZipFile(apk) as archive:
            dex=archive.read("classes.dex");assert b"StaffCamera" in dex and b"CameraCredential" in dex and b"StaffActivity" in dex and b"StaffDeviceStore" in dex and b"https://127.0.0.1:18084" in dex
        manifest=subprocess.check_output([str(tools/"aapt2"),"dump","xmltree","--file","AndroidManifest.xml",str(apk)],text=True,timeout=15)
        assert ".StaffActivity" in manifest and "android:exported" in manifest and "android.permission.CAMERA" in manifest and "android.hardware.camera.any" in manifest
        staff.write_text(json.dumps({**staff_raw,"staff_proof":"prohibited"}))
        try:build(candidate,root/"bad-staff","apk",sdk,"35.0.0",None,None,staff)
        except ValueError:pass
        else:raise AssertionError("Staff proof embedded in fixture accepted")
        print("Actual default unsigned APK reproducibility, DEX, manifest, alignment, attendee and staff protected fixture builds and unsafe fixture denial. No install/device claim.")
if __name__=="__main__":run(Path(sys.argv[1]),Path(sys.argv[2]))

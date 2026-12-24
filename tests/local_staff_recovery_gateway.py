"""Actual portable native Staff recovery through exact reviewed Foundation relay."""
from pathlib import Path
from subprocess import run,check_output,Popen,PIPE
from hashlib import sha256
from tempfile import TemporaryDirectory
from zipfile import ZipFile
from time import monotonic
import json,sys,select

ROOT=Path(__file__).resolve().parents[1]


def check(candidate,foundation,staff,jar,enabled):
    pin=json.loads((ROOT/"config/local-staff-recovery-pin.json").read_text())
    assert check_output(["git","-C",str(foundation),"rev-parse","HEAD"],text=True).strip()==pin["foundation_host_commit"]
    assert not check_output(["git","-C",str(foundation),"status","--porcelain"],text=True).strip()
    assert sha256((foundation/pin["foundation_gateway_source"]).read_bytes()).hexdigest()==pin["foundation_gateway_sha256"]
    assert sha256(staff.read_bytes()).hexdigest()==pin["staff_sha256"]
    with ZipFile(staff) as archive:
        assert sha256(archive.read("staff_system/identity/local-recovery-v1.json")).hexdigest()==pin["staff_recovery_contract_sha256"]
    sys.path.insert(0,str(foundation/"tests"))
    from native_staff_recovery_integration import fixture
    with TemporaryDirectory(prefix="lfc-android-staff-recovery-") as d:
        root=Path(d);classes=root/"classes";classes.mkdir()
        run(["java","-m","jdk.compiler/com.sun.tools.javac.Main","-Xlint:all","-Werror","-cp",str(jar),"-d",str(classes),
             str(ROOT/"tests/LocalStaffRecoveryProbe.java")],check=True,timeout=40)
        with fixture(candidate,staff,enabled) as state:
            info=root/"connection.json";info.write_text(json.dumps({"origin":state.origin,"pin":state.pin}))
            proc=Popen(["java","-cp",str(jar)+":"+str(classes),"lfc.android.api.LocalStaffRecoveryProbe",str(info),
                        "enabled" if enabled else "disabled"],stdin=PIPE,stdout=PIPE,stderr=PIPE,text=True,bufsize=1)
            deadline=monotonic()+90;outcome=None
            try:
                while monotonic()<deadline:
                    ready=select.select([proc.stdout],[],[],2)[0]
                    if ready:
                        line=proc.stdout.readline().strip()
                        if line=="ADVANCE":
                            state.advance();proc.stdin.write(f"{state.account.clock()} {state.otp()}\n");proc.stdin.flush()
                        elif line.startswith("PORTABLE_STAFF_RECOVERY_"):outcome=line;break
                        elif not line and proc.poll() is not None:break
                        else:raise AssertionError("Unexpected probe output")
                    elif proc.poll() is not None:break
                assert proc.wait(timeout=10)==0,proc.stderr.read()
                assert outcome==("PORTABLE_STAFF_RECOVERY_PASSED" if enabled else "PORTABLE_STAFF_RECOVERY_DISABLED")
            finally:
                if proc.poll() is None:proc.terminate();proc.wait(timeout=10)
            print(outcome)


if __name__=="__main__":
    if len(sys.argv)==5:
        for mode in ("disabled","enabled"):
            run([sys.executable,str(Path(__file__).resolve()),*sys.argv[1:5],mode],check=True,timeout=140)
    else:
        assert sys.argv[5] in ("disabled","enabled")
        check(*(Path(p).resolve() for p in sys.argv[1:5]),sys.argv[5]=="enabled")

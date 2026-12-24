"""Actual reviewed host + Staff36 local-account portable Android test."""
from pathlib import Path
from hashlib import sha256
from tempfile import TemporaryDirectory
from subprocess import run,check_output,Popen,PIPE
from zipfile import ZipFile
import json,os,sys,select,secrets

ROOT=Path(__file__).resolve().parents[1]
PASSWORD="Synthetic-only portable Staff passphrase"


def main(candidate,foundation,cohort,jar,enabled):
    pin=json.loads((ROOT/"config/local-staff-account-pin.json").read_text())
    assert check_output(["git","-C",str(foundation),"rev-parse","HEAD"],text=True).strip()==pin["foundation_host_commit"]
    assert not check_output(["git","-C",str(foundation),"status","--porcelain"],text=True).strip()
    assert sha256((foundation/pin["foundation_gateway_source"]).read_bytes()).hexdigest()==pin["foundation_gateway_sha256"]
    providers={"lfc-staff-system-0.1.0-dev.36.pyz":pin["staff_sha256"],
               "lfc-reg-system-0.1.0-dev.30.pyz":"ef6d6b39f4c373c7c136a0007e4793b250b05b004c7a6f4354f1e22eb406c91d",
               "lfc-website-0.1.0-dev.34.pyz":"46f3aa879bdd9c77c3fe83d38a244b6f7bd677a1fc155e6f40d360871fa97a0f"}
    for name,digest in providers.items():assert sha256((cohort/name).read_bytes()).hexdigest()==digest
    with ZipFile(cohort/"lfc-staff-system-0.1.0-dev.36.pyz") as z:
        assert sha256(z.read("staff_system/identity/local-credentials-v1.json")).hexdigest()==pin["credential_contract_sha256"]
    sys.path[:0]=[str(foundation/"scripts"),*(str(cohort/n) for n in providers)]
    from native_bench.providers import build_providers
    with TemporaryDirectory(prefix="lfc-native-local-staff-") as directory:
        root=Path(directory);classes=root/"classes";classes.mkdir()
        run(["java","-m","jdk.compiler/com.sun.tools.javac.Main","-Xlint:all","-Werror","-cp",str(jar),"-d",str(classes),
             str(ROOT/"tests/LocalStaffAccountProbe.java"),str(ROOT/"tests/LocalAttendeeAccountProbe.java"),str(ROOT/"tests/AccountGatewayProbe.java")],check=True,timeout=40)
        fixture=root/"fixture";fixture.mkdir(mode=0o700)
        with build_providers(fixture,candidate,900,account_binding=("127.0.0.1",("127.0.0.1",),900,True),
            round2_hr=True,hr_identity=True,attendance=True,wake_cohort=True,department_cohort=True,role_cohort=True,
            local_attendee=enabled,local_staff=enabled,staff_self_test=True) as state:
            gateway=state["gateway"];assert gateway.local_staff_available()==enabled
            config=root/"connection.json";config.write_text(json.dumps({"origin":gateway.origin,"pin":gateway.fingerprint}))
            cp=os.pathsep.join((str(jar),str(classes)))
            # Existing native attendee account and old pairing stay independent.
            run(["java","-cp",cp,"lfc.android.api.LocalAttendeeAccountProbe",str(config),*([] if enabled else ["disabled"])],check=True,timeout=120)
            from native_bench.pairing_qr import matrix
            staff_actor=next(actor for client,actor in gateway._server.dispatch.links if client=="android-staff")
            for n,kind in enumerate(("manual","long","qr")):
                fields={"origin":gateway.origin,"fingerprint":gateway.fingerprint,"org":state["org"],"event":state["event"],"staff_actor":staff_actor}
                for label,client in (("attendee","android-attendee"),("staff","android-staff")):
                    if kind=="qr":fields[label+"_qr"]=["".join("1" if dark else "0" for dark in row) for row in matrix(gateway.qr(client))]
                    else:fields[label+"_code"]=gateway.code(client,manual=kind=="manual")
                witness=root/f"pair-{n}.json"
                with os.fdopen(os.open(witness,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600),"w") as out:json.dump(fields,out)
                run(["java","-cp",cp,"lfc.android.AccountGatewayProbe",str(witness)],check=True,timeout=50)
            cmd=["java","-cp",cp,"lfc.android.api.LocalStaffAccountProbe",str(config)]
            if not enabled:
                result=run([*cmd,"disabled"],input="1800000000 123456\n",text=True,capture_output=True,check=True,timeout=20)
                assert result.stdout.strip()=="ABSENT_DENIED"
            else:
                from staff_system.identity.local_mfa import otp
                from lfc_foundation.security import SecretValue
                training=state["staff_training"];clock=training.clock
                seed,other=secrets.token_bytes(32),secrets.token_bytes(32)
                def value(s):return otp(s,clock()//30)
                for handle,key,role in (("test-portable-volunteer",seed,"volunteer"),("test-portable-desk",other,"registration-desk")):
                    training.enroll(handle,SecretValue(PASSWORD.encode()),SecretValue(key),SecretValue(value(key).encode()),role)
                def send(proc,key,advance=True):
                    if advance:clock.advance()
                    proc.stdin.write(f"{clock()} {value(key)}\n");proc.stdin.flush()
                def expect(proc,line):
                    assert select.select([proc.stdout],[],[],30)[0],f"Timed out waiting for {line}"
                    actual=proc.stdout.readline().strip();assert actual==line,(line,actual)
                with Popen(cmd,stdin=PIPE,stdout=PIPE,text=True,bufsize=1) as proc:
                    try:
                        send(proc,seed);expect(proc,"READY_ROTATE")
                        send(proc,seed);expect(proc,"READY_RELOGIN")
                        send(proc,seed);expect(proc,"READY_DESK")
                        send(proc,other);expect(proc,"PORTABLE_STAFF_PASSED")
                        assert proc.wait(timeout=15)==0
                    finally:
                        if proc.poll() is None:proc.kill();proc.wait()
            assert not (fixture/"proofs").exists()
    print("Actual reviewed Android Staff local account and paired/attendee client regressions passed:",enabled)


if __name__=="__main__":
    if len(sys.argv)==5:
        for mode in ("disabled","enabled"):
            run([sys.executable,str(Path(__file__).resolve()),*sys.argv[1:5],mode],check=True,timeout=240)
    else:
        assert len(sys.argv)==6 and sys.argv[5] in ("disabled","enabled")
        main(*(Path(v).resolve() for v in sys.argv[1:5]),enabled=sys.argv[5]=="enabled")

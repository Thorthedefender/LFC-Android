"""Run Android portable native account client against exact reviewed host source and Reg30."""
from pathlib import Path
from hashlib import sha256
from tempfile import TemporaryDirectory
from subprocess import run,check_output
from zipfile import ZipFile
import json,sys,os

ROOT=Path(__file__).resolve().parents[1]


def main(candidate,foundation,cohort,jar,enabled):
    pin=json.loads((ROOT/"config/local-attendee-account-pin.json").read_text())
    assert sha256((foundation/pin["foundation_gateway_source"]).read_bytes()).hexdigest()==pin["foundation_gateway_sha256"]
    assert check_output(["git","-C",str(foundation),"rev-parse","HEAD^{tree}"],text=True).strip()=="0a838c642aa201ed90a46501b427e197ff6039b6"
    assert not check_output(["git","-C",str(foundation),"status","--porcelain"],text=True).strip()
    providers={"lfc-staff-system-0.1.0-dev.36.pyz":"ceddd640162f17752171c68ce95f3a22144e5e0de970d3ea9ebc67448a005b30",
                "lfc-reg-system-0.1.0-dev.30.pyz":pin["reg_sha256"],
                "lfc-website-0.1.0-dev.33.pyz":"62baf37cc935ab7b1e94ee419c6adc1b67f7872eb823a8aace52e19f03666b45"}
    for name,digest in providers.items():assert sha256((cohort/name).read_bytes()).hexdigest()==digest
    with ZipFile(cohort/"lfc-reg-system-0.1.0-dev.30.pyz") as archive:
        assert sha256(archive.read("reg_system/identity/local-credentials-v1.json")).hexdigest()==pin["reg_credential_contract_sha256"]
    sys.path[:0]=[str(foundation/"scripts"),*(str(cohort/n) for n in providers)]
    from native_bench.providers import build_providers
    with TemporaryDirectory(prefix="lfc-native-local-attendee-") as d:
        root=Path(d);classes=root/"classes";classes.mkdir()
        run(["java","-m","jdk.compiler/com.sun.tools.javac.Main","-Xlint:all","-Werror","-cp",str(jar),"-d",str(classes),
             str(ROOT/"tests/LocalAttendeeAccountProbe.java"),str(ROOT/"tests/AccountGatewayProbe.java")],check=True,timeout=40)
        fixture=root/("enabled" if enabled else "disabled");fixture.mkdir(mode=0o700)
        with build_providers(fixture,candidate,900,account_binding=("127.0.0.1",("127.0.0.1",),900,True),
            round2_hr=True,hr_identity=True,attendance=True,wake_cohort=True,department_cohort=True,role_cohort=True,
            local_attendee=enabled) as state:
            gateway=state["gateway"];assert gateway.local_attendee_available()==enabled
            info=root/"public-connection.json"
            info.write_text(json.dumps({"origin":gateway.origin,"pin":gateway.fingerprint}))
            run(["java","-cp",str(jar)+":"+str(classes),"lfc.android.api.LocalAttendeeAccountProbe",str(info),
                 *(["disabled"] if not enabled else [])],check=True,timeout=120)
            # Existing one-address pairing routes must still work with the
            # refactored transport, both with and without the new account lane.
            from native_bench.pairing_qr import matrix
            staff_actor=next(actor for client,actor in gateway._server.dispatch.links if client=="android-staff")
            for n,kind in enumerate(("manual","long","qr")):
                config={"origin":gateway.origin,"fingerprint":gateway.fingerprint,"org":state["org"],"event":state["event"],"staff_actor":staff_actor}
                for label,client in (("attendee","android-attendee"),("staff","android-staff")):
                    if kind=="qr":
                        config[label+"_qr"]=["".join("1" if dark else "0" for dark in row) for row in matrix(gateway.qr(client))]
                    else:config[label+"_code"]=gateway.code(client,manual=kind=="manual")
                witness=root/f"pair-{n}.json"
                with os.fdopen(os.open(witness,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600),"w") as f:json.dump(config,f)
                run(["java","-cp",str(jar)+":"+str(classes),"lfc.android.AccountGatewayProbe",str(witness)],check=True,timeout=50)
            assert not (fixture/"proofs").exists()
    print("Actual exact reviewed host-source/Reg30 native attendee client integration passed; physical Android acceptance pending.")


if __name__=="__main__":
    if len(sys.argv)==5:
        # Each independently verified Foundation import is a fresh process.
        for mode in ("disabled","enabled"):
            run([sys.executable,str(Path(__file__).resolve()),*sys.argv[1:5],mode],check=True,timeout=240)
    else:
        assert len(sys.argv)==6 and sys.argv[5] in ("disabled","enabled")
        main(*(Path(v).resolve() for v in sys.argv[1:5]),enabled=sys.argv[5]=="enabled")

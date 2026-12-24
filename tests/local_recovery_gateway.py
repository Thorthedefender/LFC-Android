"""Cross-repository actual Java recovery through exact host source and Reg32."""
from pathlib import Path
from subprocess import run,check_output
from hashlib import sha256
from tempfile import TemporaryDirectory
from zipfile import ZipFile
import json,sys
ROOT=Path(__file__).resolve().parents[1]


def check(candidate,foundation,reg,jar,enabled):
    pin=json.loads((ROOT/"config/local-attendee-recovery-pin.json").read_text())
    assert check_output(["git","-C",str(foundation),"rev-parse","HEAD"],text=True).strip()==pin["foundation_host_commit"]
    assert not check_output(["git","-C",str(foundation),"status","--porcelain"],text=True).strip()
    assert sha256((foundation/pin["foundation_gateway_source"]).read_bytes()).hexdigest()==pin["foundation_gateway_sha256"]
    assert sha256(reg.read_bytes()).hexdigest()==pin["reg_sha256"]
    with ZipFile(reg) as archive:
        assert sha256(archive.read("reg_system/identity/local-recovery-v1.json")).hexdigest()==pin["reg_recovery_contract_sha256"]
    sys.path.insert(0,str(foundation/"tests"))
    from native_attendee_recovery_integration import fixture
    with TemporaryDirectory(prefix="lfc-android-recovery-") as tmp:
        root=Path(tmp);classes=root/"classes";classes.mkdir()
        run(["java","-m","jdk.compiler/com.sun.tools.javac.Main","-Xlint:all","-Werror","-cp",str(jar),"-d",str(classes),
             str(ROOT/"tests/LocalRecoveryProbe.java")],check=True,timeout=40)
        with fixture(candidate,reg,enabled) as state:
            config={"origin":state.origin,"pin":state.pin}
            if enabled:
                # Seed a prior profile through the authoritative owning TEST
                # account APIs, not a mock registration response.
                from lfc_foundation.data import StoreConfig,LocalStore
                from lfc_foundation.security import SecretValue
                from lfc_foundation.values import new_id
                from reg_system.identity import AttendeeAuthority
                from reg_system.identity.local_credentials import LocalAttendeeCredentials
                from reg_system.domain import EventScope
                with LocalStore(StoreConfig(state.store,"LFC-Reg-System","test")) as store:
                    local=LocalAttendeeCredentials(store,clock=state.account.clock)
                    secret=SecretValue(b"Synthetic Android recovery original 43!")
                    local.create("test-android-recovery",secret)
                    login=local.login("test-android-recovery",secret,"android-attendee")
                    token=login.token
                    authority=AttendeeAuthority(store,local.trust("android-attendee"),local.introspector("android-attendee"),clock=state.account.clock)
                    session=authority.open_session(token,"android-attendee")
                    attendee=new_id()
                    assert authority.create_profile(session.secret,token,"android-attendee",EventScope(state.org,state.event),attendee,
                        "Synthetic native recovery visitor","2028-03-01T00:00:00.000Z","2026-12-24T06:00:00.000Z")=="created"
                    local.logout(token,"android-attendee")
                    config["attendee_id"]=attendee
            info=root/"connection.json";info.write_text(json.dumps(config))
            run(["java","-cp",str(jar)+":"+str(classes),"lfc.android.api.LocalRecoveryProbe",str(info),
                 "enabled" if enabled else "disabled"],check=True,timeout=120)


if __name__=="__main__":
    if len(sys.argv)==5:
        for enabled in ("disabled","enabled"):
            run([sys.executable,str(Path(__file__).resolve()),*sys.argv[1:5],enabled],check=True,timeout=150)
    else:
        assert len(sys.argv)==6 and sys.argv[5] in ("disabled","enabled")
        check(*(Path(v).resolve() for v in sys.argv[1:5]),sys.argv[5]=="enabled")

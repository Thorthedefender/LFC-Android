"""Exact unsigned runtime cohort review for Android33; legacy mobile build pin preserved.
This is a source/portable fixture, not fresh admission, actual update or signing.
"""
from hashlib import sha256
import json
from pathlib import Path
import sys
from zipfile import ZipFile
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/"scripts"))
from consume_pin import parse_pin,verify_pin

def digest(raw):return sha256(raw).hexdigest()

def verified_runtime(legacy,foundation,staff,reg,website):
    config=ROOT/"config"
    mobile=parse_pin((config/"foundation-pin.json").read_bytes(),"LFC-Android")
    assert mobile["version"]=="0.1.0-dev.18"
    verify_pin(legacy,mobile)
    core=foundation/"lfc-foundation-0.1.0-dev.67.pyz"
    shared=foundation/"lfc-foundation-0.1.0-dev.67-shared.zip"
    for path,sha in (
        (core,"967a9e3f124624b5443c53bf340d78466d84ddbe54ef5f1ab305d8401a449182"),
        (shared,"3c66093bbc6309ba718c45244a0329d6dedfd8f950f4e986644c0e727864b0bf"),
        (staff,"0e4cfb314d310ad5e6e52b0e04557eda8ccbe1b15f429c9d4304c8c968d3f46d"),
        (reg,"d0095ec4c7f4df51ca08b091d5d7ef7d62978a9d4a54127f5c5da9557a105137"),
        (website,"10f51910ffdd23e88b61317bc8de37735267268269072a32d3766ccb2d9b6ad9")):
        assert path.is_file() and not path.is_symlink() and digest(path.read_bytes())==sha
    with ZipFile(shared) as z,ZipFile(legacy/mobile["artifacts"][1]["name"]) as old:
        assert z.read("native/android/lfc/presentation/PublicView.java")==old.read("native/android/lfc/presentation/PublicView.java")
        for member in ("lfc/bench/BenchProfile.java","lfc/update/NativeOffer.java","lfc/update/NativeOfferSource.java","lfc/update/NativeStage.java"):
            assert z.read("native/android/"+member)==(ROOT/"src/main/java"/member).read_bytes()
        registry=json.loads(z.read("registry/consumer-compatibility.json"))
        assert registry["provider_version"]=="0.1.0-dev.67"
        for name in ("local-attendee-account-pin.json","local-staff-account-pin.json","local-attendee-recovery-pin.json","local-staff-recovery-pin.json"):
            pin=json.loads((config/name).read_bytes())
            assert digest(z.read(pin["foundation_gateway_source"]))==pin["foundation_gateway_sha256"]
    for package,rows in (
        (staff,[("staff_system/console/android-console-v1.json","staff-android-console-v1.json"),("staff_system/offline/android-gateway-v1.json","staff-android-gateway-v1.json"),("staff_system/program/public-program-v1.json","staff-public-program-v1.json")]),
        (reg,[("reg_system/desk/android-desk-v1.json","reg-android-desk-v1.json"),("reg_system/offline/android-offline-v1.json","reg-android-offline-v1.json"),("reg_system/webapi/android-registration-v1.json","reg-android-registration-v1.json")]),
        (website,[("website/integration/public-content-v1.json","website-public-content-v1.json")])):
        with ZipFile(package) as z:
            for member,local in rows:assert z.read(member)==(config/local).read_bytes()
    for package,module,files,prefix in (
        (staff,"staff_system",("local-staff-account-pin.json","local-staff-recovery-pin.json"),"staff"),
        (reg,"reg_system",("local-attendee-account-pin.json","local-attendee-recovery-pin.json"),"reg")):
        with ZipFile(package) as z:
            for name,kind,field in zip(files,("credentials","recovery"),(("credential_contract_sha256" if prefix=="staff" else "reg_credential_contract_sha256"),prefix+"_recovery_contract_sha256"),strict=True):
                pin=json.loads((config/name).read_bytes())
                assert digest(z.read(module+"/identity/local-"+kind+"-v1.json"))==pin[field]
    with ZipFile(staff) as st,ZipFile(reg) as rg:
        reference=st.read("staff_system/integration/event-reference-v1.json")
        assert reference==rg.read("reg_system/integration/event-reference-v1.json")
    print("Exact Foundation67 host, legacy mobile source parity, Staff40/Reg36/Website42 contracts and historical gateway source pins verified.",flush=True)
    return core.read_bytes()

if __name__=="__main__":
    legacy,foundation,staff,reg,website,*classes=(Path(p).resolve(strict=True) for p in sys.argv[1:])
    core=verified_runtime(legacy,foundation,staff,reg,website)
    if classes:
        assert len(classes)==1
        from attendee_api import run_suite
        raise SystemExit(run_suite(legacy,staff,reg,cart_classes=classes[0],reconnect=True,runtime_core=core))

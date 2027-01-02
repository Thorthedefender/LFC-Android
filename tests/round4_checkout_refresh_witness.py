"""Same-session Android order review backed by exact current TEST providers."""
from pathlib import Path
from hashlib import sha256
import json,sys
from round4_cart_removal_witness import verify,ROOT
from attendee_api import run_suite

STAFF_TREE="a4b62364a6a45abc3ecdfb6df69da8470fbabdc3"
REG_TREE="eb5837444b464f6c3501ec54061603f939e21557"

def main(staff,reg,foundation,classes):
    print("Verified source blobs:",verify(staff,STAFF_TREE),verify(reg,REG_TREE),flush=True)
    for source,pinfile,member,local in (
        (staff,"staff-public-pin.json","staff_system/program/public-program-v1.json","staff-public-program-v1.json"),
        (reg,"reg-android-pin.json","reg_system/webapi/android-registration-v1.json","reg-android-registration-v1.json")):
        pin=json.loads((ROOT/"config"/pinfile).read_bytes())
        raw=(source/"src"/member).read_bytes()
        assert sha256(raw).hexdigest()==pin["contract_sha256"] and raw==(ROOT/"config"/local).read_bytes()
    pin=json.loads((reg/"src/reg_system/integration/staff-provider-pin.json").read_bytes())
    raw=(staff/"src/staff_system/integration/event-reference-v1.json").read_bytes()
    assert sha256(raw).hexdigest()==pin["contract_sha256"] and raw==(reg/"src/reg_system/integration/event-reference-v1.json").read_bytes()
    return run_suite(foundation,staff/"src",reg/"src",cart_classes=classes,refresh_review=True)

if __name__=="__main__":
    raise SystemExit(main(*(Path(arg).resolve(strict=True) for arg in sys.argv[1:])))

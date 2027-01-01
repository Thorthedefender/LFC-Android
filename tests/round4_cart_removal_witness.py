"""Exact current Staff/Reg source with locally compiled portable Android flow."""
from hashlib import sha1,sha256
from pathlib import Path
import json,subprocess,sys
ROOT=Path(__file__).resolve().parents[1]
STAFF_TREE="3db588375aab041b623961fa4f4b3530c061cbd0"
REG_TREE="c8788ee61c25e0f7645018a9b9a5dd0b86c76c68"

def verify(root,tree):
    def git(*args):return subprocess.check_output(["git","-C",str(root),*args])
    assert git("rev-parse","HEAD^{tree}").decode().strip()==tree and not git("status","--porcelain")
    expected=set()
    for entry in filter(None,git("ls-tree","-rz","HEAD","src").split(b"\0")):
        meta,name=entry.split(b"\t",1);mode,kind,digest=meta.decode().split()
        name=name.decode();p=root/name
        assert mode=="100644" and kind=="blob" and p.is_file() and not p.is_symlink()
        data=p.read_bytes()
        assert sha1(b"blob "+str(len(data)).encode()+b"\0"+data).hexdigest()==digest
        expected.add(name)
    assert expected=={str(p.relative_to(root)) for p in (root/"src").rglob("*") if not p.is_dir() or p.is_symlink()}
    return len(expected)

def main(staff,reg,foundation,classes,*,reconnect=False):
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
    from attendee_api import run_suite
    return run_suite(foundation,staff/"src",reg/"src",cart_classes=classes,reconnect=reconnect)

if __name__=="__main__":
    from argparse import ArgumentParser
    parser=ArgumentParser(description=__doc__)
    for name in ("staff","reg","foundation","classes"):parser.add_argument(name,type=Path)
    parser.add_argument("--reconnect",action="store_true")
    args=parser.parse_args()
    raise SystemExit(main(*(getattr(args,name).resolve(strict=True) for name in ("staff","reg","foundation","classes")),reconnect=args.reconnect))

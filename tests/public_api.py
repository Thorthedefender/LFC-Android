"""Actual independently pinned Staff public TLS and compiled portable Java client."""
from pathlib import Path
from hashlib import sha256
from zipfile import ZipFile
from threading import Thread
import json,subprocess,tempfile,sys,os

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/"scripts"))
from build import build,java_compiler
from consume_pin import parse_pin,verify_pin


def run(candidate,staff_package):
    pin=json.loads((ROOT/"config/staff-public-pin.json").read_text())
    assert sha256(staff_package.read_bytes()).hexdigest()==pin["artifact_sha256"]
    with ZipFile(staff_package) as archive:
        raw=archive.read("staff_system/program/public-program-v1.json")
        assert sha256(raw).hexdigest()==pin["contract_sha256"] and raw==(ROOT/"config/staff-public-program-v1.json").read_bytes()
    foundation=parse_pin((ROOT/"config/foundation-pin.json").read_bytes(),"LFC-Android")
    artifacts=verify_pin(candidate.absolute(),foundation)
    with tempfile.TemporaryDirectory() as temp:
        root=Path(temp);jar=root/"foundation.pyz";jar.write_bytes(artifacts[foundation["artifacts"][0]["name"]])
        sys.path.insert(0,str(jar));sys.path.insert(0,str(staff_package))
        from lfc_foundation.config import Config
        from lfc_foundation.data import LocalStore,StoreConfig
        from lfc_foundation.identity import TrustPolicy,SyntheticAuthority
        from lfc_foundation.security import TlsServerPolicy
        from lfc_foundation.values import new_id
        from staff_system.domain import EventScope,StaffRepository,migrate
        from staff_system.identity import StaffAuthority,seed_test_operator
        from staff_system.identity.directory import ADMIN_ACTIONS
        from staff_system.program import Programs,PublicProgramProvider,PublicProgramServer
        from staff_system.vendors import Vendors
        staff_root=root/"staff"
        with LocalStore(StoreConfig(staff_root,"LFC-Staff-System","test")) as store:
            migrate(store);repo=StaffRepository(store)
            org,con,venue,event=[new_id() for _ in range(4)]
            scope=EventScope(org,event)
            repo.create_organization(org,"Synthetic org");repo.create_convention(org,con,"Synthetic con");repo.create_venue(org,venue,"Synthetic venue")
            repo.create_edition(scope,con,venue,"Synthetic event","2027-01-01T00:00:00.000Z","2027-01-02T00:00:00.000Z")
            repo.transition(scope,0,"published")
            trust=TrustPolicy("https://staff.synthetic.invalid","lfc-staff-api","staff",staff_acr="urn:lfc:test:mfa")
            issuer=SyntheticAuthority(Config(profile="test"),trust,clock=lambda:1000)
            auth=StaffAuthority(store,trust,issuer,clock=lambda:1000)
            tokens=[]
            for _ in range(2):
                subject=new_id();seed_test_operator(store,trust,scope,subject,new_id(),2000)
                tokens.append(issuer.issue(subject," ".join(ADMIN_ACTIONS)).access)
            program=Programs(auth);room,app,item=new_id(),new_id(),new_id()
            assert program.room(tokens[0],scope,room,"Synthetic room",20)=="created"
            assert program.apply(tokens[1],scope,app,"Synthetic public panel","Fixture description",60)=="pending"
            assert program.review(tokens[0],scope,app,True)=="approved"
            assert program.schedule(tokens[0],scope,item,app,room,"2027-01-01T09:00:00.000Z","2027-01-01T10:00:00.000Z")=="scheduled"
            assert program.publish(tokens[0],scope,item,0)=="published"
            vendors=Vendors(auth);pool,application=new_id(),new_id()
            assert vendors.pool(tokens[0],scope,pool,"Synthetic booths",1,0)=="created"
            assert vendors.apply(tokens[1],scope,application,pool,"Synthetic artist","artist",1)=="pending"
            assert vendors.review(tokens[0],scope,application,True)=="approved"
            assert vendors.publish(tokens[0],scope,application)=="published"

            cert,key=root/"cert.pem",root/"key.pem"
            subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-sha256","-nodes","-keyout",str(key),"-out",str(cert),"-days","1","-subj","/CN=synthetic-mobile","-addext","subjectAltName=IP:127.0.0.1","-addext","basicConstraints=critical,CA:TRUE"],check=True,capture_output=True,timeout=20)
            binary,_=build(candidate,root/"portable","portable")
            classes=root/"tests";classes.mkdir()
            subprocess.run([*java_compiler(),"-source","8","-target","8","-Xlint:all,-options","-Werror","-cp",str(binary),"-d",str(classes),str(ROOT/"tests/PublicApiTest.java")],check=True,timeout=30)
            with PublicProgramServer(PublicProgramProvider(staff_root,profile="test"),TlsServerPolicy(cert,key),profile="test") as server:
                thread=Thread(target=server.serve_forever,daemon=True);thread.start()
                try:
                    subprocess.run(["java","-cp",str(binary)+os.pathsep+str(classes),"lfc.android.PublicApiTest",f"https://127.0.0.1:{server.server_port}",event,str(cert)],check=True,timeout=20)
                finally:server.shutdown();thread.join(3)
    print("Actual Java public schedule over pinned Staff TLS, certificate rejection and malformed value denial passed.")
    return 0


if __name__=="__main__":raise SystemExit(run(Path(sys.argv[1]).absolute(),Path(sys.argv[2]).absolute()))

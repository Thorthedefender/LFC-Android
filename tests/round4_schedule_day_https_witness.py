"""Exact current Staff source, real public TLS and Android schedule selection."""
from pathlib import Path
from hashlib import sha1
from threading import Thread
import subprocess,tempfile,sys

STAFF_TREE="d91e3b70f186f911009e51e4e953cf78f83a1afd"
def run(staff,foundation,classes):
    assert subprocess.check_output(["git","-C",str(staff),"rev-parse","HEAD^{tree}"],text=True).strip()==STAFF_TREE
    assert not subprocess.check_output(["git","-C",str(staff),"status","--porcelain"],text=True)
    for entry in subprocess.check_output(["git","-C",str(staff),"ls-tree","-r",STAFF_TREE,"src"],text=True).splitlines():
        meta,name=entry.split("\t",1);mode,kind,digest=meta.split()
        assert kind=="blob" and mode in ("100644","100755")
        raw=(staff/name).read_bytes()
        assert sha1(b"blob "+str(len(raw)).encode()+b"\0"+raw).hexdigest()==digest
    sys.path.insert(0,str(staff/"src"))
    from staff_system.bootstrap import verified_foundation
    with verified_foundation(foundation),tempfile.TemporaryDirectory() as temp:
        root=Path(temp)
        from lfc_foundation.config import Config
        from lfc_foundation.data import LocalStore,StoreConfig
        from lfc_foundation.identity import TrustPolicy,SyntheticAuthority
        from lfc_foundation.security import TlsServerPolicy
        from lfc_foundation.values import new_id
        from staff_system.domain import EventScope,StaffRepository,migrate
        from staff_system.identity import StaffAuthority,seed_test_operator
        from staff_system.identity.directory import ADMIN_ACTIONS
        from staff_system.program import Programs,PublicProgramProvider,PublicProgramServer
        staff_root=root/"staff"
        with LocalStore(StoreConfig(staff_root,"LFC-Staff-System","test")) as store:
            migrate(store);repo=StaffRepository(store)
            org,con,venue,event=[new_id() for _ in range(4)]
            scope=EventScope(org,event)
            repo.create_organization(org,"Synthetic org");repo.create_convention(org,con,"Synthetic con");repo.create_venue(org,venue,"Synthetic venue")
            repo.create_edition(scope,con,venue,"Synthetic event","2027-01-01T00:00:00.000Z","2027-01-03T00:00:00.000Z")
            repo.transition(scope,0,"published")
            trust=TrustPolicy("https://staff.synthetic.invalid","lfc-staff-api","staff",staff_acr="urn:lfc:test:mfa")
            issuer=SyntheticAuthority(Config(profile="test"),trust,clock=lambda:1000)
            auth=StaffAuthority(store,trust,issuer,clock=lambda:1000)
            tokens=[]
            for _ in range(2):
                subject=new_id();seed_test_operator(store,trust,scope,subject,new_id(),2000)
                tokens.append(issuer.issue(subject," ".join(ADMIN_ACTIONS)).access)
            program=Programs(auth);room,app,item=new_id(),new_id(),new_id()
            assert program.room(tokens[0],scope,room,"Hall A",20)=="created"
            assert program.apply(tokens[1],scope,app,"Late panel","Fixture description",60)=="pending"
            assert program.review(tokens[0],scope,app,True)=="approved"
            assert program.schedule(tokens[0],scope,item,app,room,"2027-01-02T05:30:00.000Z","2027-01-02T06:30:00.000Z")=="scheduled"
            assert program.publish(tokens[0],scope,item,0)=="published"
            room,app,item=new_id(),new_id(),new_id()
            assert program.room(tokens[0],scope,room,"Hall B",20)=="created"
            assert program.apply(tokens[1],scope,app,"Morning panel","Fixture",60)=="pending"
            assert program.review(tokens[0],scope,app,True)=="approved"
            assert program.schedule(tokens[0],scope,item,app,room,"2027-01-02T15:00:00.000Z","2027-01-02T16:00:00.000Z")=="scheduled"
            assert program.publish(tokens[0],scope,item,0)=="published"
            cert,key=root/"cert.pem",root/"key.pem"
            subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-sha256","-nodes","-keyout",str(key),"-out",str(cert),"-days","1","-subj","/CN=synthetic-mobile","-addext","subjectAltName=IP:127.0.0.1","-addext","basicConstraints=critical,CA:TRUE"],check=True,capture_output=True,timeout=20)
            with PublicProgramServer(PublicProgramProvider(staff_root,profile="test"),TlsServerPolicy(cert,key),profile="test") as server:
                thread=Thread(target=server.serve_forever,daemon=True);thread.start()
                try:
                    subprocess.run(["java","-cp",str(classes),"lfc.android.Round4ScheduleDayHttpsTest",f"https://127.0.0.1:{server.server_port}",org,event,str(cert)],check=True,timeout=20)
                finally:server.shutdown();thread.join(3)
    print("Actual Staff public schedule navigation passed.")
    return 0


if __name__=="__main__":raise SystemExit(run(Path(sys.argv[1]).resolve(),Path(sys.argv[2]).resolve(),sys.argv[3]))

"""Exact current Staff source, real public TLS and Android vendor directory."""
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
        from staff_system.program import PublicProgramProvider,PublicProgramServer
        from staff_system.vendors import Vendors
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
                subject,actor=new_id(),new_id();seed_test_operator(store,trust,scope,subject,actor,2000)
                tokens.append(issuer.issue(subject," ".join(ADMIN_ACTIONS)).access)
            vendors=Vendors(auth);pool=new_id()
            assert vendors.pool(tokens[0],scope,pool,"Fixture hall",20,0)=="created"
            published=[]
            for name,kind,state in (("Éclair Works","artist","published"),("ÉCLAIR WORKS","dealer","published"),
                                    ("Pending vendor","dealer","pending"),("Hidden allocated","artist","allocated")):
                app=new_id();assert vendors.apply(tokens[1],scope,app,pool,name,kind,1)=="pending"
                if state!="pending":assert vendors.review(tokens[0],scope,app,True)=="approved"
                if state=="published":
                    assert vendors.publish(tokens[0],scope,app)=="published";published.append(app)
            other=EventScope(org,new_id())
            repo.create_edition(other,con,venue,"Other event","2027-01-01T00:00:00.000Z","2027-01-03T00:00:00.000Z")
            repo.transition(other,0,"published")
            other_tokens=[]
            for _ in range(2):
                subject,actor=new_id(),new_id();seed_test_operator(store,trust,other,subject,actor,2000)
                other_tokens.append(issuer.issue(subject," ".join(ADMIN_ACTIONS)).access)
            opool,other_app=new_id(),new_id()
            assert vendors.pool(other_tokens[0],other,opool,"Other hall",20,0)=="created"
            assert vendors.apply(other_tokens[1],other,other_app,opool,"Other event","artist",1)=="pending"
            assert vendors.review(other_tokens[0],other,other_app,True)=="approved"
            assert vendors.publish(other_tokens[0],other,other_app)=="published"
            cert,key=root/"cert.pem",root/"key.pem"
            subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-sha256","-nodes","-keyout",str(key),"-out",str(cert),"-days","1","-subj","/CN=synthetic-mobile","-addext","subjectAltName=IP:127.0.0.1","-addext","basicConstraints=critical,CA:TRUE"],check=True,capture_output=True,timeout=20)
            with PublicProgramServer(PublicProgramProvider(staff_root,profile="test"),TlsServerPolicy(cert,key),profile="test") as server:
                thread=Thread(target=server.serve_forever,daemon=True);thread.start()
                try:
                    cmd=["java","-cp",str(classes),"lfc.android.Round4VendorDirectoryHttpsTest",f"https://127.0.0.1:{server.server_port}",org,event,str(cert)]
                    subprocess.run(cmd+["current"],check=True,timeout=20)
                    for item in published:assert vendors.cancel(tokens[0],scope,item)=="cancelled"
                    subprocess.run(cmd+["empty"],check=True,timeout=20)
                    assert repo.transition(scope,1,"closed")=="updated"
                    subprocess.run(cmd+["closed"],check=True,timeout=20)
                finally:server.shutdown();thread.join(3)
    print("Actual Staff public vendor publication, filtering, withdrawal, and closure passed.")
    return 0


if __name__=="__main__":raise SystemExit(run(Path(sys.argv[1]).resolve(),Path(sys.argv[2]).resolve(),sys.argv[3]))

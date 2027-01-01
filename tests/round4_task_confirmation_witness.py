"""Current exact Staff source, real HTTPS, disposable synthetic task review.
No physical Android device, native SDK build or live service changes.
"""
from pathlib import Path
from tempfile import TemporaryDirectory
from threading import Thread
import subprocess,sys
from round4_workboard_provider_witness import verify_source

STAFF_TREE="8daa1e4eea8bafbddad181c6fb74e1ee102e9c21"

def main(staff,foundation,classes):
    count=verify_source(staff,STAFF_TREE)
    sys.path.insert(0,str(staff/"src"))
    from staff_system.bootstrap import verified_foundation
    failures=[]
    with verified_foundation(foundation),TemporaryDirectory() as tmp:
        from lfc_foundation.config import Config
        from lfc_foundation.data import LocalStore,StoreConfig
        from lfc_foundation.identity import TrustPolicy,SyntheticAuthority
        from lfc_foundation.security import TlsServerPolicy
        from lfc_foundation.values import new_id
        from staff_system.domain import EventScope,StaffRepository,migrate
        from staff_system.identity import StaffAuthority,seed_test_operator
        from staff_system.identity.directory import ADMIN_ACTIONS
        from staff_system.identity.native_staff import STAFF_ANDROID
        from staff_system.console import ConsoleProvider,ConsoleServer
        from staff_system.logistics.workboard import Workboard
        root=Path(tmp);cert,key,der=root/"ca.pem",root/"key.pem",root/"ca.der"
        subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-sha256","-nodes",
                        "-keyout",str(key),"-out",str(cert),"-days","1","-subj","/CN=synthetic-task-review",
                        "-addext","subjectAltName=IP:127.0.0.1","-addext","basicConstraints=critical,CA:TRUE"],
                       check=True,capture_output=True,timeout=20)
        subprocess.run(["openssl","x509","-in",str(cert),"-outform","DER","-out",str(der)],check=True)
        for mode in ("exact","changed-title","limited","stale-revision","expired","expiry-during-read"):
            dbroot=root/mode
            cfg=StoreConfig(dbroot,"LFC-Staff-System","test")
            trust=TrustPolicy("https://staff.synthetic.invalid",STAFF_ANDROID,"staff",staff_acr="urn:lfc:test:mfa")
            clock=lambda:1000
            issuer=SyntheticAuthority(Config(profile="test"),trust,clock=clock)
            org,con,venue,event,dept,subject,actor,task=[new_id() for _ in range(8)]
            scope=EventScope(org,event)
            with LocalStore(cfg) as store:
                migrate(store);repo=StaffRepository(store)
                repo.create_organization(org,"Synthetic organization");repo.create_convention(org,con,"Synthetic convention");repo.create_venue(org,venue,"Synthetic venue")
                repo.create_edition(scope,con,venue,"Synthetic event","2027-01-01T00:00:00.000Z","2027-01-02T00:00:00.000Z")
                repo.create_department(scope,dept,"Synthetic team")
                member=seed_test_operator(store,trust,scope,subject,actor,2000)
                token=issuer.issue(subject," ".join(ADMIN_ACTIONS)).access
                auth=StaffAuthority(store,trust,issuer,clock=clock)
                assert Workboard(auth).create_task(token,scope,task,dept,member,"Synthetic task")=="assigned"
            proof=root/(mode+".proof")
            proof.write_text(token);proof.chmod(0o600)
            provider=ConsoleProvider(dbroot,trust,issuer,profile="test",clock=clock)
            original=provider.invoke;reads=[];writes=[]
            def observed(token_arg,reg,org_arg,event_arg,command,body):
                result=original(token_arg,reg,org_arg,event_arg,command,body)
                if command=="task-advance":writes.append(command)
                if command=="operations-dashboard":
                    reads.append(command)
                    if len(reads)==1 and mode in ("changed-title","limited","stale-revision"):
                        with LocalStore(cfg) as store:
                            if mode=="stale-revision":
                                auth=StaffAuthority(store,trust,issuer,clock=clock)
                                assert Workboard(auth).advance(token,scope,task,0,"in-progress")=="in-progress"
                            else:
                                with store.transaction() as db:
                                    if mode=="changed-title":
                                        db.execute("UPDATE logistics_tasks SET title='Changed synthetic task' WHERE id=?",(task,))
                                    else:
                                        for _ in range(101):
                                            db.execute("INSERT INTO logistics_tasks VALUES(?,?,?,?,?,?,?,0)",(new_id(),org,event,dept,member,"History fixture","completed"))
                return result
            provider.invoke=observed
            with ConsoleServer(provider,TlsServerPolicy(cert,key),profile="test") as server:
                thread=Thread(target=server.serve_forever,daemon=True);thread.start()
                try:
                    proc=subprocess.run(["java","-cp",str(classes),"lfc.android.Round4TaskConfirmationTest",
                                         f"https://127.0.0.1:{server.server_port}",org,event,str(der),str(proof),task,mode],
                                        check=False,timeout=20)
                finally:server.shutdown();thread.join(3)
            expected_writes=1 if mode=="exact" else 0
            with LocalStore(cfg) as store:
                state,rev=store.connection.execute("SELECT state,revision FROM logistics_tasks WHERE id=?",(task,)).fetchone()
                history=store.connection.execute("SELECT count(*) FROM logistics_task_history WHERE task_id=?",(task,)).fetchone()[0]
            expected=("in-progress",1,1) if mode in ("exact","stale-revision") else ("assigned",0,0)
            if proc.returncode or len(writes)!=expected_writes or len(reads)!=(1 if mode=="expired" else 2) or (state,rev,history)!=expected:
                failures.append(mode)
                print("FAIL owning confirmation:",mode,"reads:",len(reads),"writes:",len(writes))
            else:print("PASS owning confirmation:",mode,"reads:",len(reads),"writes:",len(writes))
    print("Verified exact Staff source blobs:",count)
    if failures:raise SystemExit("Confirmation failed: "+", ".join(failures))

if __name__=="__main__":main(*(Path(x).resolve(strict=True) for x in sys.argv[1:]))

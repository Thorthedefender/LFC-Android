"""Actual Android native staff paired-proof test fixture with independent Staff and Reg packages."""
from pathlib import Path
import base64
from hashlib import sha256
from zipfile import ZipFile
from threading import Thread
import json,subprocess,tempfile,sys,os
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/"scripts"))
from build import build,java_compiler
from consume_pin import parse_pin,verify_pin

def run(candidate,staff,reg,interactive=False):
    for package,name in ((staff,"staff"),(reg,"reg")):
        pin=json.loads((ROOT/"config"/(name+"-android-staff-pin.json")).read_text())
        assert sha256(package.read_bytes()).hexdigest()==pin["artifact_sha256"]
        with ZipFile(package) as z:
            for filename,ref in pin["contracts"].items():
                raw=z.read(ref["path"]);assert sha256(raw).hexdigest()==ref["sha256"] and raw==(ROOT/"config"/filename).read_bytes()
    foundation=parse_pin((ROOT/"config/foundation-pin.json").read_bytes(),"LFC-Android")
    artifacts=verify_pin(candidate,foundation)
    with tempfile.TemporaryDirectory(prefix="lfc-android-staff-") as tmp:
        from contextlib import ExitStack
        from time import monotonic,time_ns
        root=Path(tmp);foundation_file=root/"foundation.pyz";foundation_file.write_bytes(artifacts[foundation["artifacts"][0]["name"]])
        sys.path[:0]=[str(foundation_file),str(staff),str(reg)]
        from lfc_foundation.config import Config
        from lfc_foundation.data import LocalStore,StoreConfig
        from lfc_foundation.identity import SyntheticAuthority,TrustPolicy,SubjectBinding
        from lfc_foundation.permissions import Grant
        from lfc_foundation.security import TlsClientPolicy,TlsServerPolicy,SecretValue
        from lfc_foundation.values import new_id
        from staff_system.domain import EventScope as StaffScope,StaffRepository,migrate as staff_migrate
        from staff_system.identity import seed_test_operator,StaffAuthority
        from staff_system.operations.shifts import Shifts
        from staff_system.program import Programs
        from staff_system.vendors import Vendors
        from staff_system.logistics.workboard import Workboard
        from staff_system.logistics.inventory import Inventory
        from staff_system.identity.directory import ADMIN_ACTIONS
        from staff_system.integration import EventReferenceProvider,ServiceDirectory,ReferenceServer
        from staff_system.integration.desk_client import RegDeskClient
        from staff_system.console import ConsoleProvider,ConsoleServer
        from staff_system.offline import RegOfflineClient
        from staff_system.offline.gateway import OfflineGateway
        from staff_system.offline.gateway_server import OfflineGatewayServer
        from reg_system.domain import EventScope,RegRepository,migrate
        from reg_system.catalog import CatalogAdmin,CatalogStaffDirectory,CatalogSales
        from reg_system.orders import Orders
        from reg_system.integration import StaffEventClient
        from reg_system.desk import DeskProvider,DeskServer
        from reg_system.offline.transport import OfflineProvider,OfflineServer
        from reg_system.payments import SyntheticRail,Settlement,Checkout
        from reg_system.badges import Badges
        from reg_system.badges.credential import BadgeCredential
        from reg_system.identity import AttendeeAuthority
        from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
        now=1800000000;started=monotonic();wall=time_ns()//1000000
        clock=lambda:now+int(monotonic()-started) if interactive else now
        org,con,venue,event,subject,actor,staff_subject,staff_actor,other_subject,other_actor=[new_id() for _ in range(10)]
        scope=EventScope(org,event);staffscope=StaffScope(org,event);staffroot=root/"staff";regroot=root/"reg"
        staff_trust=TrustPolicy("https://staff.synthetic.invalid","lfc-staff-android-api","staff",staff_acr="urn:lfc:test:mfa")
        reg_trust=TrustPolicy(staff_trust.issuer,"lfc-reg-android-staff-api","staff",staff_acr=staff_trust.staff_acr)
        staff_issuer=SyntheticAuthority(Config(profile="test"),staff_trust,clock=clock)
        reg_issuer=SyntheticAuthority(Config(profile="test"),reg_trust,clock=clock)
        legacy_trust=TrustPolicy(staff_trust.issuer,"lfc-staff-api","staff",staff_acr=staff_trust.staff_acr)
        legacy_issuer=SyntheticAuthority(Config(profile="test"),legacy_trust,clock=clock)
        staffproof=staff_issuer.issue(staff_subject," ".join(ADMIN_ACTIONS)).access
        otherstaff=staff_issuer.issue(other_subject," ".join(ADMIN_ACTIONS)).access
        limitedstaff=staff_issuer.issue(staff_subject,"staff.shift.read").access
        legacy=legacy_issuer.issue(staff_subject," ".join(ADMIN_ACTIONS)).access
        actions=("reg.catalog.manage","reg.badge.checkin","reg.badge.reprint","reg.attendee.lookup")
        regproof=reg_issuer.issue(staff_subject," ".join(actions)).access
        otherreg=reg_issuer.issue(other_subject," ".join(actions)).access
        with LocalStore(StoreConfig(staffroot,"LFC-Staff-System","test")) as store:
            staff_migrate(store);r=StaffRepository(store)
            r.create_organization(org,"Synthetic org");r.create_convention(org,con,"Synthetic con");r.create_venue(org,venue,"Synthetic venue")
            r.create_edition(staffscope,con,venue,"Synthetic event","2027-01-01T00:00:00.000Z","2027-12-01T00:00:00.000Z");r.transition(staffscope,0,"published")
            seed_test_operator(store,staff_trust,staffscope,staff_subject,staff_actor,now+1000)
            seed_test_operator(store,staff_trust,staffscope,other_subject,other_actor,now+1000)
            department=new_id();r.create_department(staffscope,department,"Synthetic Operations")
            shift=new_id()
            assert Shifts(StaffAuthority(store,staff_trust,staff_issuer,clock=clock)).create(staffproof,staffscope,shift,department,"Synthetic shift","2027-01-01T09:00:00.000Z","2027-01-01T11:00:00.000Z",2)=="created"
            auth=StaffAuthority(store,staff_trust,staff_issuer,clock=clock)
            program=Programs(auth);room,app,item=new_id(),new_id(),new_id()
            assert program.room(staffproof,staffscope,room,"Synthetic room",40)=="created"
            assert program.apply(otherstaff,staffscope,app,"Synthetic panel","Fixture only",60)=="pending"
            assert program.review(staffproof,staffscope,app,True)=="approved"
            assert program.schedule(staffproof,staffscope,item,app,room,"2027-01-01T09:00:00.000Z","2027-01-01T10:00:00.000Z")=="scheduled"
            assert program.publish(staffproof,staffscope,item,0)=="published"
            vendors=Vendors(auth);pool,app=new_id(),new_id()
            assert vendors.pool(staffproof,staffscope,pool,"Synthetic pool",2,0)=="created"
            assert vendors.apply(otherstaff,staffscope,app,pool,"Synthetic artist","artist",1)=="pending"
            assert vendors.review(staffproof,staffscope,app,True)=="approved"
            assert vendors.publish(staffproof,staffscope,app)=="published"
            members={actor:member for actor,member in store.connection.execute("SELECT actor_id,id FROM staff_memberships WHERE org_id=? AND edition_id=?",(org,event))}
            board=Workboard(auth);task,other_task,notice,item=[new_id() for _ in range(4)]
            assert board.create_task(staffproof,staffscope,task,department,members[staff_actor],"Synthetic assigned task")=="assigned"
            assert board.create_task(staffproof,staffscope,other_task,department,members[other_actor],"Synthetic other task")=="assigned"
            assert board.announce(staffproof,staffscope,notice,"Synthetic notice","Current test notice")=="published"
            assert Inventory(auth).create(staffproof,staffscope,item,department,"Synthetic radio",2)=="created"


        class Directory:
            def resolve(self,issuer,subject):
                m={staff_subject:staff_actor,other_subject:other_actor}
                return SubjectBinding(m[subject],"staff",True) if issuer==reg_trust.issuer and subject in m else None
        grants=tuple(Grant(a,"staff",org,event,x,"allow",now+1000) for a in (staff_actor,other_actor) for x in actions)
        service_trust=TrustPolicy("https://service.synthetic.invalid","lfc-staff-api","service")
        service_issuer=SyntheticAuthority(Config(profile="test"),service_trust,clock=clock)
        service_proof=service_issuer.issue(subject,"staff.event.reference").access
        cert,key=root/"cert.pem",root/"key.pem"
        subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-sha256","-nodes","-keyout",str(key),"-out",str(cert),"-days","1","-subj","/CN=lfc-synthetic-staff","-addext","subjectAltName=IP:127.0.0.1","-addext","basicConstraints=critical,CA:TRUE"],check=True,capture_output=True,timeout=20)
        key.chmod(0o600);tls=TlsServerPolicy(cert,key);client_tls=TlsClientPolicy(ca_file=cert)
        with ExitStack() as cleanup:
            def serve(server):
                cleanup.enter_context(server);thread=Thread(target=server.serve_forever,daemon=True);thread.start()
                def stop():server.shutdown();thread.join(3)
                cleanup.callback(stop);return f"https://127.0.0.1:{server.server_port}"
            reference=serve(ReferenceServer(EventReferenceProvider(staffroot,service_trust,service_issuer,ServiceDirectory(service_trust.issuer,subject,actor),(Grant(actor,"service",org,event,"staff.event.reference","allow",now+500),),profile="test",clock=clock),tls,profile="test"))
            staff_client=StaffEventClient(reference,lambda:SecretValue(service_proof.encode()),client_tls,profile="test")
            signing=Ed25519PrivateKey.generate();rail=SyntheticRail(root/"rail",SecretValue(signing.private_bytes_raw()),profile="test")
            badge_key=Ed25519PrivateKey.generate();credential=BadgeCredential(SecretValue(badge_key.private_bytes_raw()),badge_key.public_key().public_bytes_raw(),profile="test")
            with LocalStore(StoreConfig(regroot,"LFC-Reg-System","test")) as store:
                migrate(store);repo=RegRepository(store);repo.refresh_event(scope,staff_client,"2027-01-01T00:00:00.000Z")
                admin=CatalogAdmin(store,reg_trust,reg_issuer,CatalogStaffDirectory(reg_trust.issuer,staff_subject,staff_actor),(Grant(staff_actor,"staff",org,event,"reg.catalog.manage","allow",now+500),),clock=clock)
                pool,tier=new_id(),new_id()
                assert admin.pool(regproof,scope,pool,"Synthetic pool",5)=="created"
                assert admin.tier(regproof,scope,tier,pool,"Synthetic weekend pass",1000,"2027-01-01T00:00:00.000Z","2027-12-01T00:00:00.000Z","verified-attendee")=="created"
                admin.fee_policy(regproof,scope,1,0,0)
                buyer_trust=TrustPolicy("https://attendee.synthetic.invalid","lfc-reg-api","attendee")
                buyer_issuer=SyntheticAuthority(Config(profile="test"),buyer_trust,clock=clock)
                class BuyerProof:
                    def inspect(self,token):
                        claims=buyer_issuer.inspect(token);claims["lfc_account_verified"]=True;return claims
                buyer=AttendeeAuthority(store,buyer_trust,BuyerProof(),clock=clock)
                token=buyer_issuer.issue(new_id(),"reg.attendee.read-self reg.order.read-self").access
                buyer_actor=buyer.onboard(token);session=buyer.open_session(token,"website-attendee")
                attendee_id=new_id();repo.create_profile(scope,attendee_id,buyer_actor,"Synthetic attendee","2027-12-01T00:00:00.000Z","2027-01-01T00:00:00.000Z")
                hold,cart,order,payment=[new_id() for _ in range(4)]
                assert CatalogSales(store,buyer,staff_client,clock=clock).reserve(session.secret,token,session.client,scope,hold,tier,2)["status"]=="held"
                orders=Orders(store,buyer,staff_client,clock=clock)
                orders.create_cart(session.secret,token,session.client,scope,cart);orders.add(session.secret,token,session.client,scope,cart,hold)
                assert orders.checkout(session.secret,token,session.client,scope,cart,order)["state"]=="pending"
                assert Checkout(store,buyer,Settlement(store,signing.public_key().public_bytes_raw(),profile="test"),rail,staff_client,clock=clock).pay(session.secret,token,session.client,scope,order,payment)["state"]=="captured"
                badges=Badges(store,buyer,None,staff_client,credential,clock=clock)
                one,two=(badges.issue(session.secret,token,session.client,scope,order,hold,i)["credential"] for i in (1,2))
            class StaffProof:
                def inspect(self,token):return (legacy_issuer if token==legacy else staff_issuer).inspect(token)
            sp=StaffProof()
            desk=serve(DeskServer(DeskProvider(regroot,reg_trust,reg_issuer,Directory(),grants,staff_client,credential,rail,signing.public_key().public_bytes_raw(),profile="test",clock=clock),tls,profile="test"))
            offline_key=Ed25519PrivateKey.generate()
            regoffline=serve(OfflineServer(OfflineProvider(regroot,reg_trust,reg_issuer,Directory(),grants,staff_client,credential,SecretValue(offline_key.private_bytes_raw()),profile="test",clock=clock),tls,profile="test"))
            console=serve(ConsoleServer(ConsoleProvider(staffroot,staff_trust,sp,profile="test",clock=clock,reg_trust=reg_trust,reg_introspector=reg_issuer,reg_client=RegDeskClient(desk,client_tls,profile="test",api_version="1.2.0",native=True)),tls,profile="test"))
            gateway=serve(OfflineGatewayServer(OfflineGateway(staffroot,staff_trust,sp,reg_trust,reg_issuer,RegOfflineClient(regoffline,client_tls,profile="test",native=True),offline_key.public_key().public_bytes_raw(),profile="test",clock=clock),tls,profile="test"))
            paths=[]
            for i,value in enumerate((staffproof,regproof,otherstaff,otherreg,legacy,one,two)):
                p=root/f"private-{i}";fd=os.open(p,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
                with os.fdopen(fd,"w") as f:f.write(value)
                paths.append(str(p))
            if interactive:
                cfg=root/"android-staff-fixture.json";cfg.write_text(json.dumps({"console_origin":console,"offline_origin":gateway,"org_id":org,"event_id":event,"test_ca_file":str(cert),"fixture_epoch":now,"fixture_created_epoch_ms":wall}))
                print("SYNTHETIC ONLY; public test config:",cfg,flush=True)
                print("Separate private staff and Reg proof paths:",*paths[:2],flush=True)
                print("Private synthetic credential files:",*paths[-2:],flush=True)
                print("Press Enter to remove disposable fixture; no LAN/public exposure.",flush=True)
                try:input()
                except (EOFError,KeyboardInterrupt):pass
                return 0
            binary,_=build(candidate,root/"portable","portable")
            classes=root/"classes";classes.mkdir()
            subprocess.run([*java_compiler(),"-source","8","-target","8","-Xlint:all,-options","-Werror","-cp",str(binary),"-d",str(classes),str(ROOT/"tests/StaffApiTest.java")],check=True,timeout=30)
            queue=root/"device";queue.mkdir(mode=0o700)
            restricted=root/"restricted-staff";restricted.write_text(limitedstaff);restricted.chmod(0o600)
            subprocess.run(["java","-cp",str(binary)+os.pathsep+str(classes),"lfc.android.StaffApiTest",console,gateway,org,event,str(cert),*paths,str(queue),attendee_id,base64.b64encode(badge_key.public_key().public_bytes_raw()).decode(),str(restricted)],check=True,timeout=90)
    return 0

if __name__=="__main__":
    from argparse import ArgumentParser
    p=ArgumentParser(description=__doc__)
    for name in ("candidate","staff","reg"):p.add_argument(name,type=Path)
    p.add_argument("--serve",action="store_true")
    a=p.parse_args();raise SystemExit(run(a.candidate.absolute(),a.staff.absolute(),a.reg.absolute(),a.serve))

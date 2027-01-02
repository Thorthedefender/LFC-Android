"""Actual native-attendee Reg TLS fixture; no real issuer or funds."""
from pathlib import Path
from hashlib import sha256
from zipfile import ZipFile
from threading import Thread
import json,subprocess,tempfile,sys,os
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/"scripts"))
from build import build,java_compiler
from consume_pin import parse_pin,verify_pin


def run(candidate,staff,reg,interactive=False):
    for package,pinfile,contract,local in (
        (staff,"staff-public-pin.json","staff_system/program/public-program-v1.json","staff-public-program-v1.json"),
        (reg,"reg-android-pin.json","reg_system/webapi/android-registration-v1.json","reg-android-registration-v1.json")):
        pin=json.loads((ROOT/"config"/pinfile).read_text())
        assert sha256(package.read_bytes()).hexdigest()==pin["artifact_sha256"]
        with ZipFile(package) as z:
            raw=z.read(contract)
            assert sha256(raw).hexdigest()==pin["contract_sha256"] and raw==(ROOT/"config"/local).read_bytes()
    return run_suite(candidate,staff,reg,interactive=interactive)


def run_suite(candidate,staff,reg,*,interactive=False,cart_classes=None,reconnect=False,refresh_review=False,expire_review=False):
    """Fixture only; caller independently verifies exact owning source or packages."""
    foundation=parse_pin((ROOT/"config/foundation-pin.json").read_bytes(),"LFC-Android")
    artifacts=verify_pin(candidate,foundation)
    with tempfile.TemporaryDirectory(prefix="lfc-android-attendee-") as tmp:
        from contextlib import ExitStack
        root=Path(tmp);foundation_file=root/"foundation.pyz";foundation_file.write_bytes(artifacts[foundation["artifacts"][0]["name"]])
        sys.path[:0]=[str(foundation_file),str(staff),str(reg)]
        from lfc_foundation.config import Config
        from lfc_foundation.data import LocalStore,StoreConfig
        from lfc_foundation.identity import SyntheticAuthority,TrustPolicy
        from lfc_foundation.permissions import Grant
        from lfc_foundation.security import TlsClientPolicy,TlsServerPolicy,SecretValue
        from lfc_foundation.values import new_id
        from staff_system.domain import EventScope as StaffScope,StaffRepository,migrate as staff_migrate
        from staff_system.integration import EventReferenceProvider,ServiceDirectory,ReferenceServer
        from reg_system.domain import EventScope,RegRepository,migrate
        from reg_system.catalog import CatalogAdmin,CatalogStaffDirectory
        from reg_system.integration import StaffEventClient
        from reg_system.webapi import RegistrationProvider,RegistrationServer
        from reg_system.identity.session import ANDROID_CLIENT,ANDROID_AUDIENCE
        from reg_system.payments import SyntheticRail
        from reg_system.badges.credential import BadgeCredential
        from cryptography.hazmat.primitives.asymmetric.ed25519 import Ed25519PrivateKey
        now=1800000000
        from time import monotonic,time_ns
        started=monotonic();wall_epoch_ms=time_ns()//1000000
        fixture_offset=[0]
        clock=lambda:now+int(monotonic()-started) if interactive else now+fixture_offset[0]
        org,con,venue,event,subject,actor=[new_id() for _ in range(6)]
        scope=EventScope(org,event)
        staffroot=root/"staff";regroot=root/"reg"
        with LocalStore(StoreConfig(staffroot,"LFC-Staff-System","test")) as store:
            staff_migrate(store);r=StaffRepository(store)
            r.create_organization(org,"Synthetic org");r.create_convention(org,con,"Synthetic con");r.create_venue(org,venue,"Synthetic venue")
            r.create_edition(StaffScope(org,event),con,venue,"Synthetic event","2027-01-01T00:00:00.000Z","2027-12-01T00:00:00.000Z")
            r.transition(StaffScope(org,event),0,"published")
        service_trust=TrustPolicy("https://service.synthetic.invalid","lfc-staff-api","service")
        service_issuer=SyntheticAuthority(Config(profile="test"),service_trust,clock=clock)
        service_proof=service_issuer.issue(subject,"staff.event.reference").access
        cert,key=root/"cert.pem",root/"key.pem"
        subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-sha256","-nodes","-keyout",str(key),"-out",str(cert),"-days","1","-subj","/CN=lfc-synthetic-android","-addext","subjectAltName=IP:127.0.0.1","-addext","basicConstraints=critical,CA:TRUE"],check=True,capture_output=True,timeout=20)
        key.chmod(0o600)
        with ExitStack() as cleanup:
            tls=TlsServerPolicy(cert,key)
            def serve(server):
                cleanup.enter_context(server)
                thread=Thread(target=server.serve_forever,daemon=True);thread.start()
                def stop():server.shutdown();thread.join(3)
                cleanup.callback(stop)
                return f"https://127.0.0.1:{server.server_port}"
            reference=serve(ReferenceServer(EventReferenceProvider(staffroot,service_trust,service_issuer,ServiceDirectory(service_trust.issuer,subject,actor),(Grant(actor,"service",org,event,"staff.event.reference","allow",now+500),),profile="test",clock=clock),tls,profile="test"))
            staff_client=StaffEventClient(reference,lambda:SecretValue(service_proof.encode()),TlsClientPolicy(ca_file=cert),profile="test")
            staff_trust=TrustPolicy("https://staff.synthetic.invalid","lfc-reg-api","staff",staff_acr="urn:lfc:test:mfa")
            staff_issuer=SyntheticAuthority(Config(profile="test"),staff_trust,clock=clock)
            admin_subject,admin_actor=new_id(),new_id()
            admin_token=staff_issuer.issue(admin_subject,"reg.catalog.manage").access
            with LocalStore(StoreConfig(regroot,"LFC-Reg-System","test")) as store:
                migrate(store);RegRepository(store).refresh_event(scope,staff_client,"2027-01-01T00:00:00.000Z")
                admin=CatalogAdmin(store,staff_trust,staff_issuer,CatalogStaffDirectory(staff_trust.issuer,admin_subject,admin_actor),(Grant(admin_actor,"staff",org,event,"reg.catalog.manage","allow",now+500),),clock=clock)
                pool,tier=new_id(),new_id()
                assert admin.pool(admin_token,scope,pool,"Synthetic pool",5)=="created"
                assert admin.tier(admin_token,scope,tier,pool,"Synthetic weekend pass",1000,"2027-01-01T00:00:00.000Z","2027-12-01T00:00:00.000Z","verified-attendee")=="created"
                admin.fee_policy(admin_token,scope,1,0,0)
                if expire_review:
                    from datetime import datetime,timezone
                    short=new_id()
                    end=datetime.fromtimestamp(now+2,tz=timezone.utc).isoformat(timespec="milliseconds").replace("+00:00","Z")
                    assert admin.tier(admin_token,scope,short,pool,"Short synthetic tier",1000,"2027-01-01T00:00:00.000Z",end,"verified-attendee")=="created"
            attendee_trust=TrustPolicy("https://attendee.synthetic.invalid",ANDROID_AUDIENCE,"attendee")
            web_trust=TrustPolicy(attendee_trust.issuer,"lfc-reg-api","attendee")
            issuer=SyntheticAuthority(Config(profile="test"),attendee_trust,clock=clock)
            web_issuer=SyntheticAuthority(Config(profile="test"),web_trust,clock=clock)
            scope_text="reg.attendee.read-self reg.order.read-self"
            a,b=new_id(),new_id();proof=issuer.issue(a,scope_text).access;other=issuer.issue(b,scope_text).access;web=web_issuer.issue(a,scope_text).access
            class Introspector:
                def inspect(self,token):
                    value=(web_issuer if token==web else issuer).inspect(token);value["lfc_account_verified"]=True
                    return value
            signing=Ed25519PrivateKey.generate();rail=SyntheticRail(root/"rail",SecretValue(signing.private_bytes_raw()),profile="test")
            badge=Ed25519PrivateKey.generate();credential=BadgeCredential(SecretValue(badge.private_bytes_raw()),badge.public_key().public_bytes_raw(),profile="test")
            provider=RegistrationProvider(regroot,attendee_trust,Introspector(),staff_client,profile="test",clock=clock,rail=rail,settlement_key=signing.public_key().public_bytes_raw(),badge_credential=credential,client=ANDROID_CLIENT)
            if cart_classes is not None and not refresh_review and not expire_review:
                from unittest.mock import patch
                original=provider.invoke
                lost=set()
                def lost_reply(token,org,event,command,body):
                    result=original(token,org,event,command,body)
                    if result[0]==200 and command in ("cart-remove","checkout") and command not in lost:
                        assert result[1].get("state")==("removed" if command=="cart-remove" else "pending")
                        lost.add(command)
                        return 503,{"code":"UNAVAILABLE"}
                    return result
                cleanup.enter_context(patch.object(provider,"invoke",side_effect=lost_reply))
            if refresh_review:
                from unittest.mock import patch
                original=provider.invoke
                observation={"order":None,"cancelled":False,"receipts":0,"checkouts":0,"payments":0}
                def review_reply(token,org,event,command,body):
                    if command=="history" and observation["order"] and not observation["cancelled"]:
                        from reg_system.identity import AttendeeAuthority
                        from reg_system.orders import Orders
                        with LocalStore(StoreConfig(regroot,"LFC-Reg-System","test")) as store:
                            authority=AttendeeAuthority(store,attendee_trust,Introspector(),clock=clock)
                            second=authority.open_session(token,ANDROID_CLIENT)
                            assert Orders(store,authority,None,clock=clock).cancel_pending(second.secret,token,ANDROID_CLIENT,scope,observation["order"])=="cancelled"
                            authority.close_session(second.secret,token,ANDROID_CLIENT)
                        observation["cancelled"]=True
                    result=original(token,org,event,command,body)
                    if command=="checkout" and result[0]==200:
                        observation["checkouts"]+=1
                        observation["order"]=body["order_id"]
                    if command=="test-payment":observation["payments"]+=1
                    if command=="receipt" and result[0]==200:
                        observation["receipts"]+=1
                        if observation["receipts"]==1:
                            return 200,dict(result[1],total_minor=result[1]["total_minor"]+1)
                        if observation["receipts"]==2:return 503,{"code":"UNAVAILABLE"}
                    return result
                cleanup.enter_context(patch.object(provider,"invoke",side_effect=review_reply))
            if expire_review:
                from unittest.mock import patch
                original=provider.invoke
                expiry_observation={"checkouts":0,"expired":0,"payments":0}
                def expiry_reply(token,org,event,command,body):
                    if command=="checkout":
                        expiry_observation["checkouts"]+=1
                        if expiry_observation["checkouts"]==1:fixture_offset[0]=2
                    if command=="test-payment":expiry_observation["payments"]+=1
                    result=original(token,org,event,command,body)
                    if command=="reserve" and result[0]==200 and result[1].get("status")=="expired":
                        expiry_observation["expired"]+=1
                        if expiry_observation["expired"]==1:return 200,dict(result[1],total_minor=result[1]["total_minor"]+1)
                    return result
                cleanup.enter_context(patch.object(provider,"invoke",side_effect=expiry_reply))
            origin=serve(RegistrationServer(provider,tls,profile="test"))
            paths=[]
            for index,secret in enumerate((proof,other,web)):
                p=root/f"proof-{index}"
                fd=os.open(p,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
                with os.fdopen(fd,"w") as output:output.write(secret)
                paths.append(str(p))
            pub=root/"badge-public.bin";pub.write_bytes(badge.public_key().public_bytes_raw())
            if interactive:
                from base64 import b64encode
                config=root/"android-attendee-fixture.json"
                config.write_text(json.dumps({"reg_origin":origin,"org_id":org,"event_id":event,"test_ca_file":str(cert),"badge_public_key":b64encode(pub.read_bytes()).decode(),"fixture_epoch":now,"fixture_created_epoch_ms":wall_epoch_ms}))
                print("SYNTHETIC TEST ONLY. Short-lived fixture; no production data.",flush=True)
                print("Build configuration (public CA and scoped IDs):",config,flush=True)
                print("Private synthetic attendee proof file:",paths[0],flush=True)
                print("Use the explicit --test-attendee build option with this config. Physical device connection requires approved local bench transport; do not expose this service to LAN/public.",flush=True)
                print("Press Enter to stop and remove the disposable fixture.",flush=True)
                try:input()
                except (EOFError,KeyboardInterrupt):pass
                return 0
            if expire_review:
                subprocess.run(["java","-cp",str(cart_classes),"lfc.android.Round4ReservationExpiryTest",origin,org,event,str(cert),paths[0]],check=True,timeout=40)
                assert expiry_observation=={"checkouts":3,"expired":2,"payments":0},expiry_observation
                with LocalStore(StoreConfig(regroot,"LFC-Reg-System","test")) as store:
                    assert store.connection.execute("SELECT count(*) FROM reg_orders").fetchone()==(1,)
                    assert store.connection.execute("SELECT count(*) FROM ticket_holds").fetchone()==(2,)
                    assert store.connection.execute("SELECT count(*) FROM payment_intents").fetchone()==(0,)
                return 0
            if refresh_review:
                subprocess.run(["java","-cp",str(cart_classes),"lfc.android.Round4CheckoutRefreshTest",origin,org,event,str(cert),paths[0]],check=True,timeout=40)
                assert observation["order"] and observation["cancelled"] and observation["receipts"]==4 and observation["checkouts"]==1 and observation["payments"]==0
                with LocalStore(StoreConfig(regroot,"LFC-Reg-System","test")) as store:
                    assert store.connection.execute("SELECT count(*) FROM reg_orders").fetchone()==(1,)
                    assert store.connection.execute("SELECT count(*) FROM ticket_holds").fetchone()==(2,)
                    assert store.connection.execute("SELECT count(*) FROM payment_intents").fetchone()==(0,)
                return 0
            if cart_classes is not None and reconnect:
                from datetime import datetime,timezone
                expiry=datetime.fromtimestamp(now+300,tz=timezone.utc).isoformat(timespec="milliseconds").replace("+00:00","Z")
                for phase,offset in (("reserve",0),("before-expiry",299),("after-expiry",300),("after-removal",300),("after-checkout",300)):
                    fixture_offset[0]=offset
                    subprocess.run(["java","-cp",str(cart_classes),"lfc.android.Round4ReservationReconnectTest",origin,org,event,str(cert),paths[0],phase,expiry],check=True,timeout=40)
                with LocalStore(StoreConfig(regroot,"LFC-Reg-System","test")) as store:
                    assert store.connection.execute("SELECT count(*) FROM ticket_holds").fetchone()==(3,)
                    assert store.connection.execute("SELECT count(*) FROM ticket_holds WHERE state='released'").fetchone()==(1,)
                    assert store.connection.execute("SELECT count(*) FROM reg_orders WHERE state='pending'").fetchone()==(1,)
                    assert store.connection.execute("SELECT count(*) FROM reg_orders").fetchone()==(1,)
                    assert store.connection.execute("SELECT count(*) FROM payment_intents").fetchone()==(0,)
                assert lost=={"cart-remove","checkout"}
                return 0
            if cart_classes is not None:
                subprocess.run(["java","-cp",str(cart_classes),"lfc.android.Round4CartRemovalTest",origin,org,event,str(cert),paths[0]],check=True,timeout=40)
                with LocalStore(StoreConfig(regroot,"LFC-Reg-System","test")) as store:
                    assert store.connection.execute("SELECT count(*) FROM ticket_holds WHERE state='released'").fetchone()==(1,)
                    assert store.connection.execute("SELECT count(*) FROM reg_orders WHERE state='pending'").fetchone()==(1,)
                    assert store.connection.execute("SELECT count(*) FROM reg_orders").fetchone()==(1,)
                    assert store.connection.execute("SELECT count(*) FROM payment_intents").fetchone()==(0,)
                return 0
            binary,_=build(candidate,root/"portable","portable")
            classes=root/"classes";classes.mkdir()
            subprocess.run([*java_compiler(),"-source","8","-target","8","-Xlint:all,-options","-Werror","-cp",str(binary),"-d",str(classes),str(ROOT/"tests/AttendeeApiTest.java")],check=True,timeout=30)
            pgm=root/"signed-badge.pgm";raw=root/"signed-badge-token"
            # Temporary credential artifact only, mode 0600 inside private fixture directory.
            for private in (pgm,raw):
                fd=os.open(private,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600);os.close(fd)
            subprocess.run(["java","-cp",str(binary)+os.pathsep+str(classes),"lfc.android.AttendeeApiTest",origin,org,event,str(cert),*paths,str(pub),str(pgm),str(raw)],check=True,timeout=40)
            from decode_qr import verify
            verify(pgm,raw)
            # Independent Reg Ed25519 verification of the exact decoded credential.
            assert credential.verify(raw.read_text())["event_id"]==event
            print("Independent ZBar pixel decode equals authoritative signed credential; no credential printed.")
    return 0


if __name__=="__main__":
    from argparse import ArgumentParser
    parser=ArgumentParser(description=__doc__)
    for key in ("candidate","staff","reg"):parser.add_argument(key,type=Path)
    parser.add_argument("--serve",action="store_true",help="Run isolated interactive synthetic fixture; no device/network changes")
    a=parser.parse_args()
    raise SystemExit(run(a.candidate.absolute(),a.staff.absolute(),a.reg.absolute(),a.serve))

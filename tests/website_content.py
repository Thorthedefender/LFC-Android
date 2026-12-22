"""Compile Java and read actual independently pinned Website public HTTPS content."""
from pathlib import Path
from hashlib import sha256
from zipfile import ZipFile
from threading import Thread
import json,subprocess,tempfile,sys,os
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/"scripts"))
from build import build,java_compiler

def run(candidate,staff_package,web_package):
    pin=json.loads((ROOT/"config/website-public-pin.json").read_text())
    assert sha256(web_package.read_bytes()).hexdigest()==pin["artifact_sha256"]
    staff_pin=json.loads((ROOT/"config/staff-public-pin.json").read_text())
    assert sha256(staff_package.read_bytes()).hexdigest()==staff_pin["artifact_sha256"]
    with ZipFile(web_package) as z:
        raw=z.read("website/integration/public-content-v1.json")
        assert raw==(ROOT/"config/website-public-content-v1.json").read_bytes() and sha256(raw).hexdigest()==pin["contract_sha256"]
    sys.path.insert(0,str(web_package));sys.path.insert(0,str(staff_package))
    from website.bootstrap import verified_foundation
    with verified_foundation(candidate) as (_,assets), tempfile.TemporaryDirectory() as d:
        from lfc_foundation.config import Config
        from lfc_foundation.data import LocalStore,StoreConfig
        from lfc_foundation.identity import TrustPolicy,SyntheticAuthority
        from lfc_foundation.security import TlsServerPolicy,TlsClientPolicy,SecretValue
        from lfc_foundation.values import new_id
        from staff_system.domain import EventScope,StaffRepository,migrate as staff_migrate
        from staff_system.identity import StaffAuthority,Invitations,seed_test_operator
        from staff_system.identity.directory import ADMIN_ACTIONS
        from staff_system.integration.website_grants import WebsiteGrantProvider
        from staff_system.integration.website_grants_server import WebsiteGrantServer
        from staff_system.program import PublicProgramProvider,PublicProgramServer
        from website.editorial import migrate
        from website.editorial.authority import EditorialAuthority,StaffGrantClient,Scope
        from website.editorial.service import Editorial
        from website.media.service import Media
        from PIL import Image
        from io import BytesIO
        from website.integration.staff import PublicStaffClient
        from website.runtime import WebsiteRuntime
        from website.http_server import LocalServer
        root=Path(d);sr=root/"staff";wr=root/"web"
        with LocalStore(StoreConfig(sr,"LFC-Staff-System","test")) as staff, LocalStore(StoreConfig(wr,"LFC-Website","test")) as webstore:
            staff_migrate(staff);migrate(webstore);repo=StaffRepository(staff)
            org,con,venue,event,other=[new_id() for _ in range(5)]
            scope=EventScope(org,event);ws=Scope(org,event)
            repo.create_organization(org,"Synthetic org");repo.create_convention(org,con,"Synthetic con");repo.create_venue(org,venue,"Synthetic venue")
            for e in (event,other):repo.create_edition(EventScope(org,e),con,venue,"Synthetic event","2027-01-01T00:00:00.000Z","2027-01-02T00:00:00.000Z")
            repo.transition(scope,0,"published")
            clock=lambda:1000;issuer="https://staff.synthetic.invalid"
            st=TrustPolicy(issuer,"lfc-staff-api","staff",staff_acr="urn:lfc:test:mfa")
            wt=TrustPolicy(issuer,"lfc-website-api","staff",staff_acr="urn:lfc:test:mfa")
            si=SyntheticAuthority(Config(profile="test"),st,clock=clock);wi=SyntheticAuthority(Config(profile="test"),wt,clock=clock)
            inv=Invitations(StaffAuthority(staff,st,si,clock=clock));admins=[]
            for _ in range(2):
                subject=new_id();seed_test_operator(staff,st,scope,subject,new_id(),2000);admins.append(si.issue(subject," ".join(ADMIN_ACTIONS)).access)
            def invite(role):
                subject=new_id();req=inv.request(admins[0],scope,subject,role,1800)
                assert inv.approve(admins[1],scope,req)=="approved"
                gift=inv.issue(admins[0],scope,req);actions="website.content.edit website.content.publish"
                s=si.issue(subject,actions).access;w=wi.issue(subject,actions).access
                assert inv.accept(gift.secret,s)=="accepted";return SecretValue(s.encode()),SecretValue(w.encode())
            editor=invite("editor");publisher=invite("publisher")
            cert,key=root/"cert.pem",root/"key.pem"
            subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-sha256","-nodes","-keyout",str(key),"-out",str(cert),"-days","1","-subj","/CN=synthetic-content","-addext","subjectAltName=IP:127.0.0.1","-addext","basicConstraints=critical,CA:TRUE"],check=True,capture_output=True,timeout=20)
            tls=TlsServerPolicy(cert,key);client_tls=TlsClientPolicy(ca_file=cert)
            def url(s):return f"https://127.0.0.1:{s.server_port}"
            with WebsiteGrantServer(WebsiteGrantProvider(sr,st,si,profile="test",clock=clock),tls,profile="test") as grants, PublicProgramServer(PublicProgramProvider(sr,profile="test"),tls,profile="test") as public:
                threads=[Thread(target=s.serve_forever,daemon=True) for s in (grants,public)]
                for t in threads:t.start()
                try:
                    auth=EditorialAuthority(wt,wi,StaffGrantClient(url(grants),client_tls,profile="test"),clock=clock)
                    ed=Editorial(webstore,auth);page=new_id()
                    assert ed.draft(*editor,ws,page,"venue-travel",0,"Synthetic venue travel","Test directions")=="drafted"
                    assert ed.publish(*publisher,ws,page,1,published=True)=="published"
                    assert ed.draft(*editor,ws,new_id(),"news-unpublished",0,"Private draft","NOT PUBLIC")=="drafted"
                    for slug,title in (("emergency-test","Synthetic emergency"),("news-test","Synthetic news")):
                        q=new_id();assert ed.draft(*editor,ws,q,slug,0,title,"Public fixture notice")=="drafted"
                        assert ed.publish(*publisher,ws,q,1,published=True)=="published"
                    media=Media(webstore,auth);asset=new_id()
                    assert media.create(*editor,ws,asset,"Synthetic map","Demo floor plan","Synthetic fixture","owned-by-lfc","Fixture")=="created"
                    image=BytesIO();Image.new("RGB",(16,16),(100,200,10)).save(image,format="PNG")
                    assert media.upload(*editor,ws,asset,image.getvalue(),"image/png")=="uploaded"
                    assert media.publication(*publisher,ws,asset,1,True)=="published"
                    runtime=WebsiteRuntime(Config(profile="test"));runtime.start()
                    try:
                        staff_public=PublicStaffClient(url(public),client_tls,profile="test",scopes=(ws,))
                        with LocalServer(0,runtime,tls,assets,wr,staff_public=staff_public) as web:
                            th=Thread(target=web.serve_forever,daemon=True);th.start()
                            try:
                                binary,_=build(candidate,root/"portable","portable");classes=root/"classes";classes.mkdir()
                                subprocess.run([*java_compiler(),"-source","8","-target","8","-Xlint:all,-options","-Werror","-cp",str(binary),"-d",str(classes),str(ROOT/"tests/WebsiteContentTest.java")],check=True,timeout=30)
                                subprocess.run(["java","-cp",str(binary)+os.pathsep+str(classes),"lfc.android.WebsiteContentTest",url(web),org,event,str(cert),other],check=True,timeout=20)
                            finally:web.shutdown();th.join(3)
                    finally:runtime.stop()
                finally:
                    for s in (grants,public):s.shutdown()
                    for t in threads:t.join(3)
    print("Actual independently pinned Website TLS content, draft isolation and certificate denial passed.")
    return 0

if __name__=="__main__":raise SystemExit(run(*(Path(s).absolute() for s in sys.argv[1:])))

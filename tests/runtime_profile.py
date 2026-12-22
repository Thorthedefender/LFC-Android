"""Test signed LAN profile consumer and pre-transport expiry; no private LAN listener."""
from datetime import datetime,timezone,timedelta
from ipaddress import IPv4Address
from pathlib import Path
from tempfile import TemporaryDirectory
from time import time
import os,sys,subprocess
from cryptography import x509
from cryptography.hazmat.primitives import hashes,serialization
from cryptography.hazmat.primitives.asymmetric import rsa,ec
from cryptography.x509.oid import NameOID
ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/"scripts"))
from build import build,java_compiler

def run(candidate,foundation_profile_source):
    sys.path.insert(0,str(foundation_profile_source))
    from lfc_foundation.ecosystem.lan_profile import issue
    from lfc_foundation.config import Config
    from lfc_foundation.values import new_id
    now=int(time());when=datetime.fromtimestamp(now,timezone.utc)
    key=rsa.generate_private_key(public_exponent=65537,key_size=2048)
    name=x509.Name([x509.NameAttribute(NameOID.COMMON_NAME,"LFC Android synthetic profile")])
    cert=x509.CertificateBuilder().issuer_name(name).subject_name(name).public_key(key.public_key()).serial_number(x509.random_serial_number()).not_valid_before(when-timedelta(seconds=5)).not_valid_after(when+timedelta(hours=1)).add_extension(x509.BasicConstraints(ca=True,path_length=0),critical=True).add_extension(x509.SubjectAlternativeName([x509.IPAddress(IPv4Address("192.168.1.25"))]),critical=False).sign(key,hashes.SHA256()).public_bytes(serialization.Encoding.DER)
    args=dict(audience="attendee-staff-android",org=new_id(),event=new_id(),device=new_id(),ports={p:17000+i for i,p in enumerate(("port_attendee","port_console","port_offline","port_staff_public","port_website_public"))},fixture_epoch=1800000000,issued_epoch=now,expires_epoch=now+900,certificate_der=cert,key=key,badge_public_key=b"a"*32)
    raw,fp=issue(Config(profile="test"),**args)
    update={"port_update":17100,"update_channel":"development-test","update_host_platform":"linux-armv7-cpython313","update_host_key_id":"1"*64,"update_manifest_sha256":"2"*64,"update_release_id":new_id(),"update_public_point":ec.generate_private_key(ec.SECP256R1()).public_key().public_bytes(serialization.Encoding.X962,serialization.PublicFormat.UncompressedPoint).hex(),"update_sequence":1}
    v2,_=issue(Config(profile="test"),**args,update=update)
    with TemporaryDirectory(prefix="lfc-runtime-profile-") as temp:
        root=Path(temp);profile=root/"profile.json";profile.write_bytes(raw)
        jar,_=build(candidate,root/"jar","portable")
        classes=root/"classes";classes.mkdir()
        subprocess.run([*java_compiler(),"-source","8","-target","8","-Xlint:all,-options","-Werror","-cp",str(jar),"-d",str(classes),str(ROOT/"tests/BenchSessionTest.java")],check=True,timeout=40)
        for payload in (raw,v2):
            profile.write_bytes(payload)
            subprocess.run(["java","-cp",str(jar)+os.pathsep+str(classes),"lfc.android.BenchSessionTest",str(profile),fp,str(now)],check=True,timeout=15)
if __name__=="__main__":run(Path(sys.argv[1]).absolute(),Path(sys.argv[2]).absolute())

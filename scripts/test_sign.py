"""Ephemeral developer signing only. Never use for production release or key retention."""
from argparse import ArgumentParser
from hashlib import sha256
from pathlib import Path
import os,re,secrets,subprocess,tempfile

def sign(artifact,out,sdk):
    artifact=artifact.absolute();out=out.absolute();tools=sdk.absolute()/"build-tools/35.0.0"
    if not artifact.name.endswith("-unsigned.apk") or out.exists() or out.suffix!=".apk":raise ValueError("Explicit unsigned input/new output required")
    subprocess.run([str(tools/"zipalign"),"-c","4",str(artifact)],check=True,timeout=15)
    # No existing user key is read. The ephemeral key/password are not logged or retained.
    with tempfile.TemporaryDirectory(prefix="lfc-android-test-sign-") as d:
        root=Path(d);env={**os.environ,"LFC_DEV_SIGN_PASSWORD":secrets.token_urlsafe(24)}
        key=root/"test.p12"
        subprocess.run(["keytool","-genkeypair","-alias","lfc-test-only","-keyalg","RSA","-keysize","2048","-validity","90",
            "-storetype","PKCS12","-keystore",str(key),"-storepass:env","LFC_DEV_SIGN_PASSWORD","-keypass:env","LFC_DEV_SIGN_PASSWORD",
            "-dname","CN=LFC Disposable Development Test,O=Louisiana Furry Convention Test"],env=env,check=True,capture_output=True,timeout=30)
        key.chmod(0o600)
        target=root/"signed.apk"
        subprocess.run([str(tools/"apksigner"),"sign","--ks",str(key),"--ks-key-alias","lfc-test-only","--ks-pass","env:LFC_DEV_SIGN_PASSWORD",
            "--key-pass","env:LFC_DEV_SIGN_PASSWORD","--min-sdk-version","26","--v1-signing-enabled","false","--v2-signing-enabled","true",
            "--v3-signing-enabled","true","--v4-signing-enabled","false","--out",str(target),str(artifact)],env=env,check=True,capture_output=True,timeout=30)
        verification=subprocess.check_output([str(tools/"apksigner"),"verify","--verbose","--print-certs",str(target)],text=True,timeout=30)
        if "Verified using v2 scheme (APK Signature Scheme v2): true" not in verification or "LFC Disposable Development Test" not in verification:raise ValueError("Development signature verification failed")
        fingerprint=re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})",verification)
        if not fingerprint:raise ValueError("Missing signer fingerprint")
        subprocess.run([str(tools/"zipalign"),"-c","4",str(target)],check=True,timeout=15)
        out.parent.mkdir(parents=True,exist_ok=True)
        with out.open("xb") as file:file.write(target.read_bytes())
        # Retain only public certificate fingerprint and hashes.
        print("APK SHA-256:",sha256(out.read_bytes()).hexdigest())
        print("Test signer SHA-256:",fingerprint.group(1))
        print("Disposable test signature verified; not official release. Key destroyed after sign.")
        return fingerprint.group(1)
if __name__=="__main__":
    p=ArgumentParser(description=__doc__);p.add_argument("--unsigned",type=Path,required=True);p.add_argument("--output",type=Path,required=True);p.add_argument("--android-sdk",type=Path,required=True)
    a=p.parse_args();sign(a.unsigned,a.output,a.android_sdk)

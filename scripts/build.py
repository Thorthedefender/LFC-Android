"""Build deterministic portable Java archive, or unsigned Android SDK APK."""
import argparse
import base64
import json
import re
import hashlib
from io import BytesIO
from pathlib import Path
import os
import shutil
import subprocess
import tempfile
from zipfile import ZipFile,ZipInfo,ZIP_STORED
from xml.etree import ElementTree as ET
from consume_pin import parse_pin,verify_pin
from update_fixture import java_source
from update_source_pin import verify_update_sources
from bench_source_pin import verify_bench_source
from local_staff_source_pin import verify_local_staff_pin
from local_recovery_source_pin import verify_local_recovery_pin

ROOT=Path(__file__).resolve().parents[1]


def jar_classes(directory,target,notice=None,decoder_notice=None):
    with ZipFile(target,"x") as archive:
        for path in sorted(directory.rglob("*.class")):
            info=ZipInfo(path.relative_to(directory).as_posix(),(1980,1,1,0,0,0))
            info.compress_type=ZIP_STORED;info.create_system=3;info.external_attr=0o100644<<16
            archive.writestr(info,path.read_bytes())
        if notice is not None:
            info=ZipInfo("META-INF/LICENSE-NAYUKI.txt",(1980,1,1,0,0,0));info.compress_type=ZIP_STORED;info.create_system=3;info.external_attr=0o100644<<16
            archive.writestr(info,notice)
        if decoder_notice is not None:
            info=ZipInfo("META-INF/LICENSE-ZXING.txt",(1980,1,1,0,0,0));info.compress_type=ZIP_STORED;info.create_system=3;info.external_attr=0o100644<<16
            archive.writestr(info,decoder_notice)


def java_compiler():
    javac=shutil.which("javac")
    if javac:return [javac]
    java=shutil.which("java")
    if not java:raise ValueError("JDK unavailable")
    return [java,"-m","jdk.compiler/com.sun.tools.javac.Main"]


def artifact_name(root,mode):
    """Keep the compile-only candidate label aligned with its exact source identity."""
    version="0.1.0-dev.33"
    manifest=ET.parse(root/"src/main/AndroidManifest.xml").getroot()
    android="{http://schemas.android.com/apk/res/android}"
    config=(root/"src/main/java/lfc/android/AppConfig.java").read_text()
    if (manifest.tag!="manifest" or manifest.get("package")!="lfc.android"
            or manifest.get(android+"versionCode")!="33" or manifest.get(android+"versionName")!=version
            or re.findall(r'public static final String VERSION="([^"]+)";',config)!=[version]):
        raise ValueError("Ordinary Android candidate identity mismatch")
    if mode=="apk":return f"lfc-android-{version}-unsigned.apk"
    if mode=="portable":return f"lfc-android-portable-{version}.jar"
    raise ValueError("Unknown Android build mode")


def build(candidate,out,mode,android_sdk=None,build_tools=None,test_feed=None,test_attendee=None,test_staff=None,decoder_jar=None,test_update=None):
    name=artifact_name(ROOT,mode)
    pin=parse_pin((ROOT/"config/foundation-pin.json").read_bytes(),"LFC-Android")
    artifacts=verify_pin(candidate.absolute(),pin)
    verify_update_sources(ROOT)
    verify_bench_source(ROOT)
    local=json.loads((ROOT/"config/local-attendee-account-pin.json").read_text())
    if (local!={"schema_version":1,"profile":"synthetic-test","foundation_host_commit":"e43742e063360dc45482af28379d110452851fca",
               "foundation_gateway_source":"scripts/native_bench/local_attendee_gateway.py","foundation_gateway_sha256":"446ed987efa37e2dd2a3785d70e488084b3c6d6f670ec5efd0a65392b011fe8d",
               "reg_version":"0.1.0-dev.31","reg_commit":"98fc31446c0d009ccd09214dfa4c2d4bb597bbbc","reg_sha256":"e66a2da3dbc8cfa0880ad54db241789b1c080fdbee873f660ab1cc1a0231d147",
               "reg_credential_contract_sha256":"b3509f68aae94a8aab9e35b6a2bea8812116c63bc160090b0b2ec1d16d206873","client":"android-attendee",
               "prefix":"/connection/v1/android-attendee/local-account/","max_fixture_seconds":900,"persistent_bearer":False,"production_authorized":False}):
        raise ValueError("Exact reviewed native attendee account gateway contract required")
    verify_local_staff_pin(ROOT)
    verify_local_recovery_pin(ROOT)
    out=out.absolute();out.mkdir(parents=True,exist_ok=True)
    target=out/name
    if target.exists():raise ValueError("Use empty output directory")
    with tempfile.TemporaryDirectory(prefix="lfc-android-build-") as temp:
        work=Path(temp);upstream=work/"lfc/presentation/PublicView.java";upstream.parent.mkdir(parents=True)
        with ZipFile(BytesIO(artifacts[pin["artifacts"][1]["name"]])) as archive:
            upstream.write_bytes(archive.read("native/android/lfc/presentation/PublicView.java"))
        classes=work/"classes";classes.mkdir()
        qrpin=json.loads((ROOT/"config/qr-pin.json").read_text())
        qrroot=ROOT/"src/third_party/java/io/nayuki/qrcodegen"
        qrfiles=sorted(qrroot.glob("*.java"))
        if {p.name for p in qrfiles}!=set(qrpin["files"]) or any(hashlib.sha256(p.read_bytes()).hexdigest()!=qrpin["files"][p.name] for p in qrfiles):raise ValueError("QR encoder pin mismatch")
        decoder_pin=json.loads((ROOT/"config/camera-decoder-pin.json").read_text())
        decoder_path=decoder_jar or (Path(os.environ["LFC_ZXING_CORE_JAR"]) if "LFC_ZXING_CORE_JAR" in os.environ else None)
        if decoder_path is None:raise ValueError("Explicit verified ZXing core 3.5.3 JAR required")
        encoded=Path(decoder_path).read_bytes()
        if hashlib.sha256(encoded).hexdigest()!=decoder_pin["sha256"]:raise ValueError("Decoder artifact pin mismatch")
        decoder_notice=(ROOT/"third_party/zxing/LICENSE.txt").read_bytes()
        if hashlib.sha256(decoder_notice).hexdigest()!=decoder_pin["license_sha256"]:raise ValueError("Decoder license pin mismatch")
        with ZipFile(BytesIO(encoded)) as decoder:
            for item in decoder.infolist():
                if not re.fullmatch(r"com/google/zxing/[A-Za-z0-9_$/]+\.class",item.filename):continue
                if item.file_size>262144:raise ValueError("Invalid decoder class")
                dest=classes/item.filename;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(decoder.read(item))
        notice=(qrroot/"QrCode.java").read_bytes().split(b"*/",1)[0]+b"*/\n"
        if mode=="portable":
            subprocess.run([*java_compiler(),"-source","8","-target","8","-Xlint:none","-d",str(classes),*(str(p) for p in qrfiles)],check=True,timeout=120)
        sources=[str(upstream),str(ROOT/"src/main/java/lfc/android/AppConfig.java"),str(ROOT/"src/main/java/lfc/android/PublicApplication.java"),str(ROOT/"src/main/java/lfc/android/MobileShell.java"),str(ROOT/"src/main/java/lfc/android/ScheduleContent.java"),str(ROOT/"src/main/java/lfc/android/ScheduleSearchFold.java"),str(ROOT/"src/main/java/lfc/android/EditorialContent.java"),str(ROOT/"src/main/java/lfc/android/PublicFeed.java"),str(ROOT/"src/main/java/lfc/android/NoticeInbox.java"),str(ROOT/"src/main/java/lfc/android/GalleryContent.java")]
        sources.extend(str(p) for p in sorted((ROOT/"src/main/java/lfc/android/api").glob("*.java")))
        sources.extend(str(p) for p in sorted((ROOT/"src/main/java/lfc/update").glob("*.java")))
        sources.append(str(ROOT/"src/main/java/lfc/bench/BenchProfile.java"))
        if mode=="portable":
            if test_update is not None:raise ValueError("Portable update requires runtime fixture")
            sources.append(str(ROOT/"src/portable/java/lfc/android/PortableMain.java"))
            subprocess.run([*java_compiler(),"-source","8","-target","8","-Xlint:all,-options","-Werror","-cp",str(classes),"-d",str(classes),*sources],check=True,timeout=120)
            jar_classes(classes,target,notice,decoder_notice)
        else:
            if android_sdk is None or build_tools is None:raise ValueError("Explicit Android SDK and build-tools version required")
            android_jar=android_sdk.resolve()/"platforms/android-35/android.jar"
            tools=android_sdk.resolve()/"build-tools"/build_tools
            def tool(name):
                for suffix in ("",".exe",".bat"):
                    p=tools/(name+suffix)
                    if p.is_file():return str(p)
                raise ValueError("Required Android SDK build tool unavailable: "+name)
            if not android_jar.is_file() or not (tools/"core-lambda-stubs.jar").is_file():raise ValueError("Exact Android API 35 and lambda stub unavailable")
            subprocess.run([*java_compiler(),"-source","8","-target","8","-bootclasspath",os.pathsep.join((str(tools/"core-lambda-stubs.jar"),str(android_jar))),"-d",str(classes),*(str(p) for p in qrfiles)],check=True,timeout=120)
            sources.extend(str(ROOT/"src/main/java/lfc/android"/name) for name in ("MainActivity.java","RuntimeBench.java","BenchProfilePicker.java","AccountSetup.java","LocalAttendeeSetup.java","LocalStaffActivity.java","PairingScanActivity.java"))
            update_config=work/"FixtureUpdateConfig.java";update_config.write_text(java_source(test_update,"lfc.android","attendee-staff-android"));sources.append(str(update_config))
            config=work/"FixtureFeedConfig.java"
            args=None
            if test_feed is not None:
                raw=json.loads(test_feed.read_text())
                if set(raw)!={"staff_origin","website_origin","org_id","event_id","test_ca_file"}:raise ValueError("Invalid test feed fields")
                for k in ("staff_origin","website_origin"):
                    if not re.fullmatch(r"https://127\.0\.0\.1:[0-9]{1,5}",raw[k]) or not 1<=int(raw[k].rsplit(":",1)[1])<=65535:raise ValueError("Loopback TLS only")
                for k in ("org_id","event_id"):
                    if not re.fullmatch(r"[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}",raw[k]):raise ValueError("Invalid event")
                cert=Path(raw["test_ca_file"]).read_bytes()
                if not 1<=len(cert)<=16000 or b"PRIVATE KEY" in cert:raise ValueError("Only public test CA certificate")
                args=[raw["staff_origin"],raw["website_origin"],raw["org_id"],raw["event_id"],base64.b64encode(cert).decode()]
            expression="null" if args is None else "new PublicFeed("+",".join(json.dumps(a) for a in args)+")"
            config.write_text("package lfc.android; final class FixtureFeedConfig { static PublicFeed open() throws Exception { return "+expression+"; } }")
            sources.append(str(config))
            sources.extend(str(ROOT/"src/main/java/lfc/android"/name) for name in ("AttendeeActivity.java","AttendeeRecoveryDisplay.java","AttendeeSections.java","AttendeeWalletView.java","AndroidBadgeKey.java"))
            attendee_config=work/"FixtureAttendeeConfig.java"
            attendee_args=None;badge_args=None
            if test_attendee is not None:
                raw=json.loads(test_attendee.read_text())
                required={"reg_origin","org_id","event_id","test_ca_file"}
                badge_fields={"badge_public_key","fixture_epoch","fixture_created_epoch_ms"}
                if set(raw) not in (required,required|badge_fields):raise ValueError("Invalid attendee fixture fields")
                if badge_fields<=set(raw):
                    import binascii
                    try:key=base64.b64decode(raw["badge_public_key"],validate=True)
                    except (ValueError,TypeError,binascii.Error):raise ValueError("Invalid badge public key")
                    if len(key)!=32 or type(raw["fixture_epoch"]) is not int or type(raw["fixture_created_epoch_ms"]) is not int or not 1<=raw["fixture_epoch"]<=4102444800 or not 1<=raw["fixture_created_epoch_ms"]<=4102444800000:raise ValueError("Invalid badge fixture time/key")
                    badge_args=[raw["org_id"],raw["event_id"],raw["badge_public_key"],raw["fixture_epoch"],raw["fixture_created_epoch_ms"]]
                if not isinstance(raw["reg_origin"],str) or not re.fullmatch(r"https://127\.0\.0\.1:[0-9]{1,5}",raw["reg_origin"]) or not 1<=int(raw["reg_origin"].rsplit(":",1)[1])<=65535:raise ValueError("Loopback TLS only")
                for k in ("org_id","event_id"):
                    if not isinstance(raw[k],str) or not re.fullmatch(r"[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}",raw[k]):raise ValueError("Invalid event")
                cert=Path(raw["test_ca_file"]).read_bytes()
                # Strict public single certificate PEM; never embed a secret, extra material or private key.
                if not 1<=len(cert)<=16000 or not re.fullmatch(rb"-----BEGIN CERTIFICATE-----\r?\n[A-Za-z0-9+/=\r\n]+-----END CERTIFICATE-----\r?\n?",cert):raise ValueError("Only public test CA certificate")
                attendee_args=[raw["reg_origin"],raw["org_id"],raw["event_id"],base64.b64encode(cert).decode()]
            attendee_expression="null" if attendee_args is None else "new lfc.android.api.AttendeeClient("+",".join(json.dumps(a) for a in attendee_args)+")"
            badge_expression="return null;"
            if badge_args is not None:
                org,event,key,epoch,wall=badge_args
                badge_expression=("long delta=System.currentTimeMillis()-"+str(wall)+"L;if(delta<0||delta>900000L)throw new IllegalStateException();"
                    "final long base="+str(epoch)+"L+delta/1000L;final long start=android.os.SystemClock.elapsedRealtime();"
                    "return new lfc.android.api.BadgeDisplay("+json.dumps(org)+","+json.dumps(event)+",java.util.Base64.getDecoder().decode("+json.dumps(key)+"),"
                    "new java.util.function.LongSupplier(){public long getAsLong(){return base+(android.os.SystemClock.elapsedRealtime()-start)/1000L;}});")
            attendee_config.write_text("package lfc.android; final class FixtureAttendeeConfig { static boolean enabled(){return "+str(attendee_args is not None).lower()+";} static boolean badgeEnabled(){return "+str(badge_args is not None).lower()+";} static lfc.android.api.AttendeeClient open() throws Exception {return "+attendee_expression+";} static lfc.android.api.BadgeDisplay badge() throws Exception {"+badge_expression+"} }")
            sources.append(str(attendee_config))
            sources.extend(str(ROOT/"src/main/java/lfc/android"/name) for name in ("StaffActivity.java","StaffDeviceStore.java","StaffCamera.java","StaffDeskView.java","StaffOperationsView.java","StaffOperationsContent.java","StaffWorkboardView.java","WorkboardContent.java"))
            native_staff_config=work/"FixtureStaffConfig.java"
            staff_args=None
            if test_staff is not None:
                raw=json.loads(test_staff.read_text())
                if set(raw)!={"console_origin","offline_origin","org_id","event_id","test_ca_file","fixture_epoch","fixture_created_epoch_ms"}:raise ValueError("Invalid staff fixture fields")
                for k in ("console_origin","offline_origin"):
                    if not isinstance(raw[k],str) or not re.fullmatch(r"https://127\.0\.0\.1:[0-9]{1,5}",raw[k]) or not 1<=int(raw[k].rsplit(":",1)[1])<=65535:raise ValueError("Loopback staff TLS only")
                for k in ("org_id","event_id"):
                    if not isinstance(raw[k],str) or not re.fullmatch(r"[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}",raw[k]):raise ValueError("Invalid staff event")
                cert=Path(raw["test_ca_file"]).read_bytes()
                if not 1<=len(cert)<=16000 or not re.fullmatch(rb"-----BEGIN CERTIFICATE-----\r?\n[A-Za-z0-9+/=\r\n]+-----END CERTIFICATE-----\r?\n?",cert):raise ValueError("Only public test CA certificate")
                if type(raw["fixture_epoch"]) is not int or type(raw["fixture_created_epoch_ms"]) is not int or not 1<=raw["fixture_epoch"]<=4102444800 or not 1<=raw["fixture_created_epoch_ms"]<=4102444800000:raise ValueError("Invalid staff fixture clock")
                staff_args=[raw["console_origin"],raw["offline_origin"],raw["org_id"],raw["event_id"],base64.b64encode(cert).decode()]
                epoch=raw["fixture_epoch"];wall=raw["fixture_created_epoch_ms"]
            staff_expr="null" if staff_args is None else "new lfc.android.api.StaffClient("+",".join(json.dumps(a) for a in staff_args)+")"
            staff_clock="return null;" if staff_args is None else ("long delta=System.currentTimeMillis()-"+str(wall)+"L;if(delta<0||delta>900000L)throw new IllegalStateException();"
                "final long base="+str(epoch)+"L+delta/1000L;final long start=android.os.SystemClock.elapsedRealtime();return new java.util.function.LongSupplier(){public long getAsLong(){return base+(android.os.SystemClock.elapsedRealtime()-start)/1000L;}};")
            native_staff_config.write_text("package lfc.android; final class FixtureStaffConfig {static boolean enabled(){return "+str(staff_args is not None).lower()+";} static lfc.android.api.StaffClient open() throws Exception {return "+staff_expr+";} static java.util.function.LongSupplier clock(){"+staff_clock+"} }")
            sources.append(str(native_staff_config))
            subprocess.run([*java_compiler(),"-source","8","-target","8","-bootclasspath",os.pathsep.join((str(tools/"core-lambda-stubs.jar"),str(android_jar))),"-cp",str(classes),"-d",str(classes),*sources],check=True,timeout=120)
            compiled=work/"classes.jar";jar_classes(classes,compiled)
            dex=work/"dex";dex.mkdir()
            subprocess.run([tool("d8"),"--min-api","26","--lib",str(android_jar),"--output",str(dex),str(compiled)],check=True,timeout=120)
            resources=work/"resources.apk"
            manifest=work/"AndroidManifest.xml";manifest_raw=(ROOT/"src/main/AndroidManifest.xml").read_text()
            # Camera permission is requested only after an explicit staff camera or ordinary pairing scan action.
            manifest.write_text(manifest_raw)
            subprocess.run([tool("aapt2"),"link","-o",str(resources),"-I",str(android_jar),"--manifest",str(manifest)],check=True,timeout=120)
            unaligned=work/"unaligned.apk"
            with ZipFile(resources) as src,ZipFile(unaligned,"x") as dst:
                for info in sorted(src.infolist(),key=lambda item:item.filename):
                    normalized=ZipInfo(info.filename,(1980,1,1,0,0,0));normalized.compress_type=info.compress_type
                    dst.writestr(normalized,src.read(info))
                notice_info=ZipInfo("assets/third-party-qr-license.txt",(1980,1,1,0,0,0));notice_info.compress_type=ZIP_STORED
                dst.writestr(notice_info,notice)
                zxing_info=ZipInfo("assets/third-party-zxing-license.txt",(1980,1,1,0,0,0));zxing_info.compress_type=ZIP_STORED;dst.writestr(zxing_info,decoder_notice)
                for path in sorted(dex.glob("classes*.dex")):
                    info=ZipInfo(path.name,(1980,1,1,0,0,0));info.compress_type=ZIP_STORED
                    dst.writestr(info,path.read_bytes())
            subprocess.run([tool("zipalign"),"-f","4",str(unaligned),str(target)],check=True,timeout=120)
            with ZipFile(target) as archive:
                if not {"AndroidManifest.xml","classes.dex"}<=set(archive.namelist()):raise ValueError("Incomplete unsigned APK")
    digest=hashlib.sha256(target.read_bytes()).hexdigest();print(digest,target)
    return target,digest


if __name__=="__main__":
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--candidate",required=True,type=Path);p.add_argument("--output-dir",required=True,type=Path)
    p.add_argument("--mode",choices=("portable","apk"),required=True)
    p.add_argument("--android-sdk",type=Path);p.add_argument("--build-tools");p.add_argument("--test-feed",type=Path);p.add_argument("--test-attendee",type=Path);p.add_argument("--test-staff",type=Path);p.add_argument("--decoder-jar",type=Path);p.add_argument("--test-update-config",type=Path)
    a=p.parse_args();build(a.candidate,a.output_dir,a.mode,a.android_sdk,a.build_tools,a.test_feed,a.test_attendee,a.test_staff,a.decoder_jar,a.test_update_config)

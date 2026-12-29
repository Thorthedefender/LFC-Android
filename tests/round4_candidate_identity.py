"""Compile-free release identity assertions; no APK, external dependency or signing."""
from pathlib import Path
from tempfile import TemporaryDirectory
import shutil
import sys
import unittest

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/"scripts"))
from build import artifact_name

class CandidateIdentity(unittest.TestCase):
    def test_new_version_matches_all_public_names(self):
        self.assertEqual(artifact_name(ROOT,"apk"),"lfc-android-0.1.0-dev.30-unsigned.apk")
        self.assertEqual(artifact_name(ROOT,"portable"),"lfc-android-portable-0.1.0-dev.30.jar")

    def test_refuses_mismatched_version_code_or_name(self):
        for old,new in [('versionCode="30"','versionCode="29"'),('versionName="0.1.0-dev.30"','versionName="0.1.0-dev.29"'),('package="lfc.android"','package="lfc.owner.android"')]:
            with self.subTest(old=old), TemporaryDirectory() as folder:
                root=Path(folder)
                path=root/"src/main/AndroidManifest.xml";path.parent.mkdir(parents=True)
                path.write_text((ROOT/"src/main/AndroidManifest.xml").read_text().replace(old,new))
                cfg=root/"src/main/java/lfc/android/AppConfig.java";cfg.parent.mkdir(parents=True)
                shutil.copyfile(ROOT/"src/main/java/lfc/android/AppConfig.java",cfg)
                with self.assertRaises(ValueError):artifact_name(root,"apk")

    def test_refuses_mismatched_portable_config(self):
        with TemporaryDirectory() as folder:
            root=Path(folder)
            path=root/"src/main/AndroidManifest.xml";path.parent.mkdir(parents=True)
            shutil.copyfile(ROOT/"src/main/AndroidManifest.xml",path)
            cfg=root/"src/main/java/lfc/android/AppConfig.java";cfg.parent.mkdir(parents=True)
            cfg.write_text((ROOT/"src/main/java/lfc/android/AppConfig.java").read_text().replace("0.1.0-dev.30","0.1.0-dev.29"))
            with self.assertRaises(ValueError):artifact_name(root,"portable")

    def test_refuses_unknown_build_mode(self):
        with self.assertRaises(ValueError):artifact_name(ROOT,"other")

if __name__=="__main__":unittest.main(verbosity=2)

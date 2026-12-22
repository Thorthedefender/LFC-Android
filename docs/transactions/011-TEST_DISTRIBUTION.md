# 011 — Development APK signing and target handoff (eligible portion)
Actual native APK dev.7 built, reproducible unsigned hash f44a3708434dc2f9cc34ebd4ad28cb249945b20005e8aa05f596064aaed8515b. Isolated disposable developer key (RSA 2048 from JDK keytool, never a production key) signs with official API35 build-tools apksigner, verifies v2 signature, public cert fingerprint, and package ZIP alignment. Test signer is intentionally destroyed after the run; a different test signature cannot update an installed previous signed build. Do not install over other apps with the same package identity. If an isolated manual tester chooses to remove a previous development install, that clears local test preferences; back up anything needed and never uninstall a real product automatically.

Run:
```sh
python scripts/test_sign.py --unsigned /path/to/lfc-android-0.1.0-dev.7-unsigned.apk --output /path/to/lfc-android-0.1.0-dev.7-test.apk --android-sdk /path/to/android-sdk
```
Development signature is only for isolated testing. Actual target install, rotation/foldable/accessibility, network/offline recovery, battery/performance and signing/keystore/update policy for official release require device access and owner decisions. Protected attendee and staff audiences not approved; no live payments, notification transport or enrollment. No Actions. Rollback: keep unsigned reviewed source artifact and re-run disposable signing for manual test; do not silently downgrade install or wipe user content.

Observed isolated dev.7 signature verification: signed APK SHA-256 662e84155495ab2082ee0a9430f48bf7b57156df776dc5da93f0da4fdf67b957; disposable public signer certificate SHA-256 2da697243aee98ed5d5f796b01611b4aaa164f52fe89e7a2f82a36d560944362. Artifact retained outside source repository; repeat signing generates a distinct key and artifact.

# LFC-Android

LFC native Android application, **Both attendee and staff experiences approved for development by Thor on 2026-12-22**; dev.7 handoff remains public-only. Development 0.1.0-dev.12 adds bounded test staff Camera2 QR decoding to the separate synthetic staff operations screen, encrypted pending admission queue and protected attendee registration/wallet; default APK remains public-only without fixture configuration. Native SDK Activity compiles using standard Android controls; the independently testable Java core consumes the exact Foundation dev.18 portable public view. Protected Java account and checkout core connects only to explicitly pinned synthetic Reg endpoint; no production issuer or live network. Default APK only requests INTERNET for scoped TLS. CAMERA permission is declared only in explicitly configured staff fixture builds and is requested only through the public staff-camera button before protected sign-in.

```sh
export LFC_ZXING_CORE_JAR=/path/to/verified/core-3.5.3.jar
python scripts/build.py --candidate /path/to/foundation-candidate --output-dir dist/portable --mode portable
python tests/smoke.py /path/to/foundation-candidate
```

Portable tests use installed JDK21 compiler in Java 8 source/target mode (not Android platform API validation). Build an **unsigned** native development APK with provisioned Android API 35 platform and appropriate SDK build-tools:

```sh
python scripts/build.py --candidate /path/to/foundation-candidate --output-dir dist/android --mode apk --android-sdk /path/to/android-sdk --build-tools 35.0.0
```

API 35/min API 26 are provisional development settings, not final distribution policy. For emulator/device smoke and installation, use an approved nonproduction test signing key through standard Android apksigner, never production credentials. Previous dev.7 SDK APK compilation and disposable signing were verified; target installation not verified. Re-provision verified SDK tooling as required. Do not claim APK verification from the portable archive.

- [Scope plan](docs/BUILD_SCOPE_PLAN.md)
- [001 scaffold evidence](docs/transactions/001-ANDROID_SCAFFOLD.md)
- [002 navigation/lifecycle evidence](docs/transactions/002-MOBILE_PRESENTATION.md)
- [003 public API evidence](docs/transactions/003-PUBLIC_API.md)
- [004 public content and cache](docs/transactions/004-PUBLIC_CONTENT_CACHE.md)

Portable public navigation and font/width lifecycle checks, native layout source with responsive row/stack, OS text/button semantics, saved public route on rotation. Actual rotation/foldable/accessibility remains target device gate. Actual bounded typed Java public schedule client against exact pinned Staff provider TLS (portable runtime executed), strict event selection and no redirects/untrusted certificates. Test with isolated pinned Foundation and Staff dev.18 using python tests/public_api.py. Protected native test modes and AndroidKeyStore adapters now implemented; physical device, camera/native input, production issuer, and offline enrollment policy remain outstanding. Actual published public vendor and schedule TLS, bounded durable public cache with explicit offline/not-current and expiry, corruption and scope denial. Native Activity explicit public fixture connection, current editorial maps/notices and actual SDK build verified; real device UX remains an acceptance gate. Protected modes 005/006/008/009/010 are now in approved development scope and require separate owning backend authorization. No GitHub Actions without prior approval.

- [004.01 public editorial content](docs/transactions/004.01-PUBLIC_CONTENT.md): verified Website pages, media alt text/attribution, and exact event binding. Native Activity has explicit fixture-only feed configuration; default build stays disconnected. No private account access.

- [004.02 actual SDK build evidence](docs/transactions/004.02-NATIVE_BUILD.md): official API 35/build-tools 35.0.0 toolchain, actual unsigned APK assembly and structural validation. Use `python tests/native_build.py /path/to/foundation-candidate /path/to/android-sdk`. See `config/android-toolchain-test.json` for development input hashes. No installation or release signing is claimed.

- [004.03 public maps/media](docs/transactions/004.03-PUBLIC_MEDIA.md) uses current approved normalized Website PNG and metadata; real Java TLS plus actual SDK build.
- [007 public in-app notices](docs/transactions/007-PUBLIC_NOTICES.md) has local optional news preference and read tracking, no push or protected mode. Remaining attendee/staff functions are approved for development; real notification transport still requires policy.

- [011 disposable test APK signing](docs/transactions/011-TEST_DISTRIBUTION.md): actual SDK output and official apksigner v2 verification using a newly generated disposable key; no official signature, device installation or update claim. Protected implementation and real notification delivery remain outstanding.

- [011.01 current provider compatibility](docs/transactions/011.01-FINAL_COMPATIBILITY.md): exact Staff dev.18 and Website dev.15 public contracts and actual TLS revalidation. Runtime dev.7 unchanged.

- [000.01 owner scope amendment](docs/transactions/000.01-OWNER_AUDIENCE.md): separate attendee and staff test modes; real issuer, policy, signing and target acceptance remain gates.

- [005.01 native attendee transport core](docs/transactions/005.01-ATTENDEE_CORE.md): actual Java workflow against independently pinned Reg dev.17 and Staff dev.18 TLS; session in memory only, synthetic checkout, no card input. Native UI follows in 005.02; OS secure storage and real issuer still pending.

- [005.02 native attendee workflow](docs/transactions/005.02-ATTENDEE_NATIVE_SCREEN.md): fixture-only native screen, shared account and order workflow, reviewed synthetic confirmation and stable retry IDs. Actual API35 build and TLS workflow tests; physical screen/device and production issuer remain gated. For a short-lived isolated interactive setup, run `python tests/attendee_api.py candidate staff-dev19.pyz reg-dev19.pyz --serve`; it prints separate public configuration and private proof file paths, not credentials. Use `--test-attendee` with the public configuration, never the proof file. No LAN/public exposure.

- [006.01 receipt, signed QR and encrypted advisory badge](docs/transactions/006.01-ATTENDEE_WALLET.md): pinned Reg dev.18 native receipt scope, signed badge JCA verification and exact QR pixel decode; temporary AndroidKeyStore AES-GCM advisory cache within active attendee screen, no persistent/offline admission. Physical device and real offline policy remain separate gates.

- [008.01–010.01 protected staff operations and queue](docs/transactions/008.01-STAFF_NATIVE_ADMISSION.md): actual paired Staff/Reg native MFA proof, scoped shifts and registration check-in, explicit device enrollment, encrypted pending cache and exact acknowledgement reconciliation. Dedicated test fixture: `python tests/staff_api.py candidate staff-dev19.pyz reg-dev19.pyz --serve`; build with `--test-staff` public config (proofs remain separate). Scanner input accepts decoded credential from test or external keyboard scanner; on-device camera decoding is added in 009.02; physical camera acceptance remains separate. No real enrollment or funds.

Current Android dev.11 uses Staff dev.19 and Reg dev.19 for both attendee and staff test fixtures; the prior public program and attendee receipt contract bytes are identical. Website dev.15 public editorial pin retained.

- [009.02 staff camera](docs/transactions/009.02-STAFF_CAMERA.md): actual Camera2 in-process preview and bounded grayscale QR decoder, optional local permission only before protected sign-in; no images saved, no auto check-in. Decoded signed-shaped text fills masked input and requires an explicit online/queue decision; Reg remains authoritative. ZXing core 3.5.3 transitional decoder, exact SHA-256 and Apache license/notice in `config/camera-decoder-pin.json` and `third_party/zxing/LICENSE.txt`; obtain the exact verified public JAR and pass `--decoder-jar` or `LFC_ZXING_CORE_JAR`. Actual rendered Reg credential decoding including padded/rotated frames and paired Staff/Reg integration validated; physical camera/foldable acceptance pending.

- [011.01 local release evidence](docs/transactions/011.01-ANDROID_TEST_RELEASE.md): dev.12 exact unsigned SDK APK and separately disposable v2/v3-signed test APK verified. Final current Staff/Reg dev.20 compatibility tests passed under explicit cohort test fixture pins with unchanged native contracts. Physical camera, device/Keystore, approved local network and official signer continuity remain separate gates; no install or rollout.

**011.02 — signed native Android offer check, dev.13:** attendee/staff app includes exact Foundation dev.27 independently pinned P-256 verifier and fixed test metadata source, separately from existing Foundation dev.18 runtime/provider pins. Public update check runs on resume when explicitly configured, and manually on request; default has no configured channel, no installer, no stale/unsigned offer. [011.02 evidence](docs/transactions/011.02-NATIVE_SIGNED_OFFER.md).

**011.03 — explicit private Android test APK staging, dev.14:** exact Foundation dev.28 source pin; separate Stage signed test APK control, no automatic artifact download after resume. Fresh signed fixed-lane receipt, exact digest/size/structure into private immutable fixture directory, no-op/repeat without download, wrong/tampered bytes denied. No installer or official signing. [011.03 evidence](docs/transactions/011.03-ANDROID_TEST_STAGE.md).

**011.04 — native runtime connection workspace, dev.15:** the default APK now exposes attendee registration/tickets and staff operations/check-in modes as clear separate workspaces, with an explicit private bench connection-status and profile import/disconnect control. Users import a signed public test profile, independently enter the physical Pi's SHA-256 CA fingerprint, and verify the strict audience, private IPv4 SAN, ports, expiry and device/event scope. No rebuild for each fixture address; no OS CA installation or proof persistence. The previous loopback build fixtures remain available for isolated tests. Runtime private clients accept only verified in-memory profile objects, stop sending when lifetime/clock invalidates or user disconnects, and existing pending encrypted staff queues remain separate. Camera permission is requested only after an explicit verified staff camera action. No production identity, real payments, public network or OS installation. [011.04 evidence](docs/transactions/011.04-RUNTIME_NATIVE_BENCH.md).

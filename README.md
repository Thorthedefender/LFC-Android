# LFC-Android

LFC native Android application, **public-only development** until Thor confirms the protected attendee/staff audience. Development 0.1.0-dev.1 (Transaction 001 portable/scaffold increment). Native SDK Activity uses standard Android controls; the independently testable Java core consumes the exact Foundation dev.18 portable public view. No account, private data, permission request, live network or staff operation.

```sh
python scripts/build.py --candidate /path/to/foundation-candidate --output-dir dist/portable --mode portable
python tests/smoke.py /path/to/foundation-candidate
```

Portable tests use installed JDK21 compiler in Java 8 source/target mode (not Android platform API validation). Build an **unsigned** native development APK with provisioned Android API 35 platform and appropriate SDK build-tools:

```sh
python scripts/build.py --candidate /path/to/foundation-candidate --output-dir dist/android --mode apk --android-sdk /path/to/android-sdk --build-tools 35.0.0
```

API 35/min API 26 are provisional development settings, not final distribution policy. For emulator/device smoke and installation, use an approved nonproduction test signing key through standard Android apksigner, never production credentials. SDK/platform/build-tools, target APK compilation, signing and device installation are not available in the current environment. Do not claim APK verification from the portable archive.

- [Scope plan](docs/BUILD_SCOPE_PLAN.md)
- [001 scaffold evidence](docs/transactions/001-ANDROID_SCAFFOLD.md)

Next 002 responsive native presentation framework/navigation. Protected client modes require owner audience decision and owning backend authorization. No GitHub Actions without prior approval.

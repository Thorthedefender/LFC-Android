# Android 001 — Native SDK scaffold and portable verification

LFC-owned Java application core and public-only native Activity source. Exact Foundation dev.18 candidate artifacts plus shared native public presentation source are verified independently before compilation. Portable Java archive uses normalized class entries; native SDK adapter uses explicit Android platform, aapt2, D8 and zipalign to assemble unsigned APK. Android OS SDK/ABI and language compiler are necessary external platform capabilities, not an external application framework.

Manifest disables cleartext and backup; no requested permissions, network, protected account or staff route. Status does not claim connectivity. Native Activity renders development-only public content with native OS widgets and clears portable view lifecycle on suspension/close. Accessibility heading guarded by platform version.

`python tests/smoke.py /path/to/foundation-candidate` validates actual Java compilation/runtime, deterministic archive byte identity, public-only diagnostics, manifest, invalid config and tampered candidate rejection. Current JDK runtime compiler lacks Java 8 release API metadata; source/target compilation validates syntax/class generation on JDK21 and does not validate Android APIs. Android SDK/build-tools, actual unsigned APK reproducibility, test signing, physical/emulator installation, rotation/foldable and accessibility remain open target acceptance gates. No fake APK or production signing.

Rollback: retain source/previous verified portable artifact. No persistent user data or schema. Final audience and product approval Thor's.

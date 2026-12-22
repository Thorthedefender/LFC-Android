# Android 002 — Public-only mobile shell

Portable LFC-owned MobileShell composes exact pinned Foundation PublicView. Home/schedule only, no protected routes, no network connectivity claim. Compact/wide layout considers font scale; suspension clears active presented route and connectivity while preserving the previous non-sensitive public navigation choice for rotation. Resume/close reviewed in portable tests.

Native SDK Activity uses standard OS controls, responsive stacked/wide navigation sizes, touch target minimum, heading and polite status accessibility APIs guarded by minSdk, saved public route on configuration recreation. No third-party GUI framework or credentials. Actual native view compilation, rotation/foldable screen rendering, TalkBack/keyboard and device acceptance remain unverified until Android SDK/emulator/device available.

`python tests/smoke.py /path/to/candidate` actual portable compile/archive, exact Foundation pin, Java test for width/font scale, save/suspend/resume/close and no protected destinations. Reproducible portable archive (not a target APK). No Actions, production signing, deployment or audience decision made.

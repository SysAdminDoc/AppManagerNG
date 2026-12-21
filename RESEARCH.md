<!-- SPDX-License-Identifier: GPL-3.0-or-later OR CC-BY-SA-4.0 -->
# Research — AppManagerNG
Date: 2026-12-21 — replaces all prior research.

## Executive Summary
AppManagerNG (`SysAdminDoc/AppManagerNG`, GPL-3.0-or-later, Java + Android Views, `minSdk 23`, `targetSdk 36`, `compileSdk 37`, latest published release `v0.10.0` / `versionCode 36` on `2026-12-06`, `main` at `745af97ea` on `2026-12-18`) is a hardened, offline-first continuation of `MuntashirAkon/AppManager` (`v4.1.1`, last commit `dc4154f4c` on `2026-11-03`). Since the `2026-11-14` research pass, AppManagerNG shipped three major releases (`v0.8.0`–`v0.10.0`), lifted `minSdk` from 21 to 23 (`2026-12-18`), landed Dhizuku support, signer pins, LAN sync, notification filtering, community language files, isolated sandbox installs, and Android 15+ Recent starts (`Verified`). Its strongest advantage over single-purpose competitors is combining deep inspection, backup/restore, component/tracker blocking, installer hardening, and rootless privilege paths in one reproducible, offline-default codebase. The highest-value direction now is stabilizing the post-`v0.10.0` bug cluster (109 open fork issues including six reproducible crashes/hangs), closing six Gradle `9.9.1` security advisories via `9.9.4`, fixing the broken Linux verification build (`PR #182`), and keeping pace with Android 17 QPR2 (`REASON_MEMORY_LIMITER`) and OEM shell lockouts (ColorOS 17, HyperOS 4.0).

Top opportunities in priority order:
1. **Upgrade Gradle wrapper to `9.9.4`** to close six high/critical advisories affecting `9.9.1`, including `GHSA-7f7r-77ff-fr6f` (transitive snapshot verification bypass) and `GHSA-35pj-rg5r-8rpv` (daemon registry race) (`Verified`).
2. **Restore Linux/CI dependency verification (`PR #182`)** by adding the missing `aapt2-9.3.3-15703166-linux.jar` SHA-256 to `gradle/verification-metadata.xml` (`Verified`).
3. **Eliminate the four active post-`v0.10.0` crashes** (`#148` `:audio_player` WorkManager crash on `SCREEN_ON`, `#179` Shizuku `NetworkPolicyManager.getUidPolicy()` `SecurityException`, `#132` Zstandard backup crash + stuck notification, `#128` null `Uri.getLastPathSegment()`) (`Verified`).
4. **Fix high-visibility functional bugs on `v0.10.0`** (`#134` Debloater single-category empty list, `#126` No-root Force Stop back loop and process-death restore, `#173` App Usage infinite spinner, `#174`/`#175` Running Apps empty No-root menu and hidden PPID/SELinux, `#129` icon switch hijacking shortcuts, `#137` Privacy Dashboard intent, `#141` App Info net policy history gap, `#156` Checksum OID duplicates and broken Haraka) (`Verified`).
5. **Unblock Android 17 OEM rootless paths** — ColorOS 17 ADB/Shizuku failure without "Disable system optimization" (`#180`), HyperOS 4.0 / ColorOS 17 rejecting both `uninstall` and `disable-user` while allowing `Suspend` (`samolego/Canta #423`, `#419`), and `Dhizuku-API 2.8.0` bind timeouts (`wxxsfxyzm/InstallerX-Revived #971`) (`Verified`).
6. **Land quick-sync main-list loading (`PR #181`)** and **No-root silent self-updates (`#178`)** via `SessionParams.setAppPackageName()` (`Verified`).
7. **Support Android 17 QPR2 `REASON_MEMORY_LIMITER` (`17`)** in `AppInfoFragment.getExitReasonLabel()` and prepare for the `AGP 9.5.3` -> `9.6.0` (Kotlin `2.5.0`) transition (`Verified`).

## Product Map
- **Core workflows:**
  - Package inventory, deep inspection (App Info, components, permissions, AppOps, signatures, DEX/tracker/library scanner, Recent starts, Exit history, Inside the APK) across Root, ADB/Wireless ADB, Shizuku, Dhizuku, and No-root modes (`Verified`).
  - Privilege-aware mutations with rollback/history: freeze/suspend/hide, component/tracker IFW blocking, runtime permission & AppOps control, per-app internet blocking (`connectivity` chain), batch operations, profiles, and Debloater (`Verified`).
  - Encrypted/compressed app backup & restore (AES, RSA, OpenPGP, ECC; gzip, bzip2, zstd), cross-tool backup converters, and settings snapshots (`Verified`).
  - Hardened APK/bundle installer (`.apk`, `.apks`, `.xapk`, `.apkm`, `.zip`), signer pins, LAN Local Sync, isolated sandbox installs, plus built-in File Manager, Code Editor, Terminal, Logcat, Toast/Notification History, Notification Filter, and Labs Settings Editor (`Verified`).
- **User personas:** Rooted Android power users migrating off upstream App Manager; rootless privacy-focused users on Shizuku/Wireless ADB/Dhizuku; OEM-restricted users on Samsung One UI, OPPO/OnePlus ColorOS/OxygenOS, Xiaomi HyperOS, and Huawei EMUI; non-English power users relying on offline community language packs (`Verified`).
- **Platforms and distribution:** Android 6.0+ (`minSdk 23`, `targetSdk 36`, `compileSdk 37`), two flavors (`floss` default with zero network calls; `full` with opt-in online integrations). Distribution is GitHub Releases / direct sideload only (owner standing rule excludes Google Play, F-Droid, Developer Verification registration, and Wear OS) (`Verified`).
- **Key integrations and data flows:** Local privileged server (`libserver`/`server` over loopback with UID/token verification), `libsu` (`6.0.0`), `libadb-android` (`3.1.1`), `Shizuku-API` (`13.1.5`), `Dhizuku-API` (`2.7.0`), SAF document trees, Room DB (schema 15), WorkManager (`2.11.2`), Exodus/LibChecker/UAD-ng bundled offline definitions (`Verified`).

## Competitive Landscape
- **MuntashirAkon/AppManager (`v4.1.1`, 10,027★, last commit `2026-11-03`):** Upstream foundation with broad features and an active `Actions` refactor on `master`. *Learn:* upstream issue `#2085` (Play-UID root install session for Android 17 installer attribution) and `#2084` (disable tab animations for TV/VR/vestibular comfort). *Avoid:* leaving Android 16/17 bugs and `minSdk 21` security ceilings unpatched on slow release cycles (`Verified`).
- **1zumiii/AppOpsNext (`v1.8.0` on `2026-12-21`, 263★):** Fast-moving Android 15+ AppOps manager entering stable maintenance. *Learn:* showing AppOps for declared permissions even before first runtime recording (`#39`), space-for-underscore AppOps search (`v1.7.2`), and SHA-256 + certificate-verified updates (`v1.8.0`). *Avoid:* narrowing scope to AppOps-only or adding mandatory online update checks to `floss` (`Verified`).
- **trinadhthatakula/Thor (`v1.99.0` on `2026-12-18`, 722★):** GPL-3.0 app manager, freezer, and installer with Root/Shizuku/Dhizuku/WADB modes. *Learn:* preferred installer selection with per-install override (`v1.98.3`), cross-profile freezing, and tracking SAF double-extension export bugs (`#679`). *Avoid:* coupling work modes tightly to Play-distributed variants (`Verified`).
- **wxxsfxyzm/InstallerX-Revived (`26.12.4c51e23` on `2026-12-15`, 8,145★):** Leading OSS Android installer. *Learn:* deferring dialog backgrounding until biometric auth completes (`#960`) and explicitly guarding against Dhizuku profile-owner install hangs (`#971`). *Avoid:* Jetpack Compose rewrite (`Verified`).
- **lihenggui/blocker (`v3.0.7108` on `2026-12-20`, 2,572★):** Component and SDK controller. *Learn:* bounding DEX SDK scanner memory with a fixed 2 MiB negative-membership Bloom filter and lazy Pass-2 verification (`#1759`) to prevent OOM on large APKs. *Avoid:* requiring a separate companion extension APK (`Verified`).
- **samolego/Canta (`v4.1.0`, 8,724★) & UAD-ng (`v1.3.1`, 10,859★):** Rootless debloaters backed by UAD lists. *Learn:* Canta `#423` (`2026-12-20 EST`) and `#419` (`2026-12-18 EST`) prove HyperOS 4.0 and OxygenOS/ColorOS on Android 17 reject both `pm uninstall --user` and `pm disable-user` for shell (`UID 2000`) while `Suspend` still works. *Avoid:* treating debloat safety as static without OEM/build qualification (`Verified`).
- **d4rken-org/sdmaid-se (`v2.3.0-rc0` on `2026-12-11`, 8,758★) & d4rken-org/porter (`v0.8.2-rc0`, 457★):** System cleaner and maintained Shizuku-compatible broker. *Learn:* SD Maid SE `#2942` confirms Android 17 Settings hides the "Clear cache" button from accessibility services, requiring an ADB path when available; Porter's Shizuku-API compatibility mode confirms NG must judge Shizuku by binder readiness rather than official package version. *Avoid:* IAP paywalls for core automation (`Verified`).
- **rushiranpise/Shizuku-Next (`v14.0.47-next` on `2026-12-19`, 4,111★) & RikkaApps/Shizuku (`v13.6.0`, 37,451★, stagnant since `2025-06-18`):** Official Shizuku is stalled; users split across `Shizuku-Next` (active successor to `thedjchi/Shizuku`), `Porter`, and `kirizuku`. *Learn:* `Shizuku-Next` connects on ColorOS 17 over TCP even without "Disable system optimization" (fork `#180`) and tracks Advanced Protection graying out accessibility toggles (`Shizuku-Next #319`). *Avoid:* hard-coding one third-party fork recommendation without maintainer approval (`Verified`).
- **AhmetCanArslan/ShizuWall (`v4.7.2` on `2026-11-21`, 2,686★):** GPL-3.0 firewall using Android's OEM deny chain plus a new local VPN mode (`v4.7.2`), Wi-Fi-only / mobile-data-only toggles, and a lightweight built-in ADB client. *Learn:* lightweight built-in wireless ADB UX and per-transport blocking ergonomics. *Avoid:* occupying Android's sole VPN slot inside a general package manager (`Verified`).
- **mirfatif/PermissionManagerX (`v1.36-pro` on `2026-12-15`, 834★):** Permission/AppOps specialist. *Learn:* Android 17 ADB pairing fixes (`v1.35-pro`) and direct ADB-dialog shortcuts to enable Developer Options, USB Debugging, and Wireless Debugging (`v1.36-pro`). *Avoid:* closed Pro splits (`Verified`).
- **NeoApplications/Neo-Backup (`8.4.0-1` on `2026-11-27`, 3,989★) & Hamza417/Inure (`build107.3.4` on `2026-12-17`, 2,047★):** Active backup and all-in-one rivals. *Learn:* Neo-Backup's per-restore password override and hanging-shell fixes; Inure's direct lightweight usage loading (`build107.3.3`) and full-split VirusTotal uploads (`build107.3.4`). *Avoid:* Inure's trial/unlocker paywall and heavy visual chrome (`Verified`).
- **Commercial / closed-source (AppDash `v3.17` on `2026-10-31`, Swift Backup):** Paywalled value centers on cloud/SFTP/WebDAV/S3 backup targets, permission-change diffs across app versions, Android 15+ archive/unarchive tied to backups, and rootless Shizuku Wi-Fi backup. *Learn:* permission-change visibility across updates (already on NG's roadmap with `arXiv:2605.27667` silent-grant tracking) and rootless Wi-Fi backup. *Avoid:* proprietary cloud SDKs in `floss` (`Verified`).
- **Adjacent tools (ImranR98/Obtainium `v1.7.6`, zacharee/Tweaker, LibChecker `2.5.5.1`, LocalSend `v1.19.1`, KernelSU `v3.3.2`):** Obtainium `v1.7.6` (`2026-12-18`) reads real APK versions and warns on TV installs; `zacharee/Tweaker` (`1,809★`) models OEM-gated `Settings` catalogs with safe bounds (referenced in fork `#176`); `awesome-shizuku` (`11,371★`) documents the broader Shizuku ecosystem (`Verified`).

## Reported Issues
`SysAdminDoc/AppManagerNG` has **109 open issues**, **2 open PRs** (`#181`, `#182`, both `2026-12-21` by `yashikada`), and **4 discussions** (`#4`, `#5`, `#29`, `#58`). Approximately 95 of the 109 open issues were filed by one power tester (`antiframe`), mixing crisp bug reports with stack traces alongside broad feature proposals (`Verified`).

**Open bugs worth fixing (traced to code):**
- **`PR #182` (Linux build failure):** `gradle/verification-metadata.xml:3034-3041` lacks `aapt2-9.3.3-15703166-linux.jar`, breaking Linux builds and `.github/workflows/pr-check.yml` (`Verified`).
- **`#148` (Crash on `SCREEN_ON` during background audio):** `AppManager.java:95` registers `AutoFreezeOnLockReceiver` outside `PackageEventSync.isMainProcess(this)`, so `:audio_player` (`AndroidManifest.xml:1699`) calls `WorkManager.getInstance()` in `AutoFreezeOnLockReceiver.java:46` where WorkManager is uninitialized (`Verified`).
- **`#179` (Crash in Shizuku mode on `getUidPolicy`):** `compat/NetworkPolicyManagerCompat.java:93-99` catches only `RemoteException`, letting `SecurityException` (missing `MANAGE_NETWORK_POLICY`) crash `AppInfoViewModel.java:458` and `AppInfoFragment.java:757` (`Verified`).
- **`#132` (Silent crash on Zstandard backup + stuck notification):** `app/build.gradle:374` ships `zstd-jni:1.5.7-11@aar` with no `app/proguard-rules.pro` rules and `TarUtils.java:321,338` does not isolate native/linkage errors from `BatchOpsService` notification cleanup (`Verified`; device repro needed for exact JNI stack — `Needs live validation`).
- **`#128` (`NullPointerException` on `Uri.getLastPathSegment()`):** Unchecked `Uri.getLastPathSegment()` calls in `AudioPlayerViewModel.java:140,157`, `DocumentFileUtils.java:40`, `InstallSessionDetails.java:79`, and `StorageUtils.java:96` (`Verified`).
- **`#180` (ColorOS 17 ADB/Shizuku connect failure):** Fails when "Disable system optimization" (formerly "Disable permission monitoring") is off, while `Shizuku-Next` connects over TCP; traces to `servermanager/LocalServerManager.java` / `shizuku/ShizukuBridge.java` (`Needs live validation` on ColorOS 17).
- **`#134` (Debloater empty list on single filter):** `debloat/DebloaterViewModel.java:448-480` applies both List and Removal bitmasks whenever any flag is non-zero (`Verified`).
- **`#126` (Four App Details bugs):** No-root Force Stop back loop (`AppInfoFragment.java:2284-2289` + `NoRootAccessibilityService`), empty `...` screen after process kill (`AppDetailsActivity`), Providers/Services Root-only filter mismatch (`AppDetailsComponentsFragment`), non-selectable revert dialog text (`Verified`).
- **`#174`, `#175` (Running Apps No-root overflow & metadata):** `RunningAppsAdapter.java:290-330` can inflate an empty `PopupMenu` in No-root; `item_running_app.xml:100,124` sets `selinux_context` and `memory_usage` `visibility="gone"`, and `RunningAppsAdapter.java:262` drops `ppid` from displayed text (`Verified`).
- **`#173` (App Usage infinite spinner):** `usage/AppUsageDetailsDialog.java:64-66,151` depends on `view.postDelayed(mFinishLoadingRunnable, 300)` to dismiss its default loader (`Verified`).
- **`#129` (Icon change hijacks home shortcuts to File Manager):** `LauncherIconAliasPlan.java` and `AndroidManifest.xml` launcher alias transitions (`Verified`).
- **`#137` ("Open in Privacy Dashboard" fails on Android 14):** `AppDetailsPermissionsFragment.java:468-475` sets `package:` data URI on `ACTION_REVIEW_PERMISSION_USAGE` and displays a misleading "requires Android 12+" fallback toast (`Verified`).
- **`#141` (App Info net policy missing from Operation History, by `zputnyq`):** `AppInfoFragment.java:797-808` calls `setNetPolicyWithImage` without recording an `OperationHistoryManager` entry (`Verified`).
- **`#156` (Checksum OID duplicates, broken Haraka, silent paste):** `fm/dialogs/ChecksumsDialogFragment.java:101-116,154-175` exposes raw BouncyCastle OID aliases and fixed-block Haraka digests and ignores null clipboard parses (`Verified`).
- **`#149` (EUPL-1.2 misdetected as GPL-3.0):** `details/info/LicenseDetector.java:95-160` lacks EUPL signatures and falls through to `"gnu general public license"` (`Verified`).
- **`#143`, `#157`, `#158` (Editor/FM/Audio/Hex polish bugs):** Dark-theme invisible-char contrast and JSON syntax highlighting (`#143`), `.ogg` playback and Hex Viewer horizontal scrollbar (`#157`), legacy `FmActivity` icon and archive "Analyze" label (`#158`) (`Verified`).

**Feature requests with real demand:** `PR #181` (quick-sync main list before display), `#178` (No-root silent self-updates via `setAppPackageName`), `#149` (license file viewer/export), `#176` (curated OEM-aware Settings catalog extending Labs Settings Editor), `#86`/`#109` + upstream `#2085` (reliable Play Store installer attribution on Android 17), upstream `#2084` (disable tab animations), `#121` (7z support — already in `ROADMAP.md:1293`), `#70` (automated list refresh — already in `ROADMAP.md:1299`).

**Stale, already-handled, or non-actionable reports:** `#147` (user support question on Uber Driver audio ducking, answered `2026-12-18`); `#30` (F-Droid listing — out of scope under standing no-stores rule); `#44`, `#46` (owner-blocked in `Roadmap_Blocked.md`); `#62`, `#101`, `#102`, `#103`, `#107` (core bugs fixed in `v0.10.0`, only small UX follow-ups remain); `#22`, `#26`, `#27`, `#31`, `#32`, `#39`, `#48`, `#120`, `#124` (core features shipped in `v0.8.0`–`v0.10.0`, follow-ups tracked in `ROADMAP.md` or waiting on device checks); scope-creeping requests (`#71`, `#72`, `#77`, `#84`, `#113`, `#114`, `#115`, `#142`, `#164`, `#166`) belong in Rejected Ideas (`Verified`).

## Security, Privacy, and Reliability
- **Gradle `9.9.1` advisories (P1):** Six repository advisories published `2026-11-19` and `2026-12-10` affect `<= 9.9.1` (`GHSA-586q-8676-p43g` critical Kotlin DSL accessor injection, `GHSA-882j-w269-vr32` high `includeModule` regex filter, `GHSA-7f7r-77ff-fr6f` high dependency verification skipping transitive snapshots, `GHSA-35pj-rg5r-8rpv` high daemon registry creation race, `GHSA-99wf-vhq9-wm2x` high TestKit temp dir, `GHSA-4mf6-7pm2-6wm8` high SFTP host-key check). AppManagerNG does not use `includeModule` or Kotlin DSL (`Verified`), but `GHSA-7f7r-77ff-fr6f` and `GHSA-35pj-rg5r-8rpv` directly affect verified local/CI builds. All six are patched in Gradle `9.9.4` (`2026-12-10`) (`Verified`).
- **OSV runtime dependency scan (`2026-12-21`):** Zero known runtime CVEs across `guava 33.7.2-android`, `bouncycastle 1.86`, `gson 2.14.0`, `zstd-jni 1.5.7-11`, `protobuf 3.25.5`, `room 2.8.5`, `work 2.11.2`, `webkit 1.15.0`, `core 1.19.1`, `material 1.14.0`, `sora-editor 0.24.6`, and `smali 3.0.9`. Only test-only `org.json:20251224` matches `GHSA-ghc9-756g-vrcv` (fixed in `20260719`; latest `20261213`, already on `ROADMAP.md:590`) (`Verified`).
- **AGP built-in Kotlin CVE (`CVE-2026-53914`):** `AGP 9.5.3` still bundles `kotlin-gradle-plugin:2.2.10` (`Verified` via Google Maven POM), so the host-only suppression in `config/owasp-suppressions.xml:83-85` remains required. `AGP 9.6.0-rc01` moves to `kotlin-gradle-plugin:2.5.0`, which will allow dropping the suppression once `9.6.0` is stable (`Verified`).
- **Multi-process and privilege-boundary guardrails:** Secondary processes (`:audio_player`, `:thumbnails` in `AndroidManifest.xml:1699,1947`) still execute main-process startup hooks in `AppManager.java:95-110` (`#148`). Privileged binder calls such as `NetworkPolicyManagerCompat.getUidPolicy()` lack `SecurityException` guards for reduced-capability Shizuku/ADB sessions (`#179`).
- **Android 17 platform hardening & OEM shifts:** Android 17 QPR2 (`API 37.2`) adds `ApplicationExitInfo.REASON_MEMORY_LIMITER` (`17`) (`developer.android.com/about/versions/17/behavior-changes-all`); Android 17 Advanced Protection grays out non-Accessibility-Tool services (`Shizuku-Next #319`) and Settings hides "Clear cache" from accessibility services (`sdmaid-se #2942`); HyperOS 4.0 and ColorOS 17 block both shell `uninstall` and `disable-user` on system apps (`Canta #423`, `#419`). Academic work (`arXiv:2605.27667`, 19.3M APKs) confirms 17% of multi-version apps silently gain permissions within granted groups, reinforcing existing `ROADMAP.md:583` (`Verified`).

## Architecture Assessment
- **New `minSdk 24` dependency wall:** Lifting `minSdk` to 23 (`2026-12-18`) unlocked `guava 33.7.2-android`, `material 1.14.0`, `room 2.8.5`, `work 2.11.2`, and `core 1.19.1`, but Google Maven AAR inspection on `2026-12-21` shows `androidx.core:1.20.0`, `androidx.work:2.12.0`, `androidx.biometric:1.4.0`, and `androidx.webkit:1.18.0` have all raised `minSdk` to **24** (only `androidx.window:1.5.1` stays at 23) (`Verified`). Keep `minSdk 23` until a security trigger or `docs/policy/` review justifies moving to 24.
- **AGP 10 Variant API readiness:** `AGP 9.4` introduced `android.newDsl.optOut` ahead of AGP 10 making the new Variant API mandatory (`developer.android.com/build/releases/agp-9-4-0-release-notes`). `AGP 9.5` also introduced experimental `testOptions.backupTests` (`agp-9-5-0-release-notes`), worth tracking for future device-level backup verification (`Verified`).
- **Process-boundary & verification hygiene:** `AppManager.onCreate()` should centralize all main-process-only initialization under `PackageEventSync.isMainProcess(this)`. Dependency-update tooling should record both Windows and Linux SHA-256 checksums for OS-classified artifacts (`aapt2`) so `.github/workflows/pr-check.yml` (`ubuntu-latest`) never breaks when AGP bumps (`Verified`).
- **Refactor & performance candidates:** `details/info/AppInfoFragment.java` (~3,578 lines even after the `2026-12-18` controller split) remains the densest UI hotspot; `scanner/` / `dex/DexClasses.java` can adopt bounded Bloom-filter tracking (`lihenggui/blocker #1759`) to cap memory on large multi-DEX APKs; `db/utils/AppDb.java` + `main/MainViewModel.java` benefit from delta quick-sync (`PR #181`) (`Verified`).
- **Test & documentation gaps:** 1,249 main Java files, 892 unit test files, and only 10 instrumented `androidTest` files (`Verified`). `CLAUDE.md` still needs its JDK note aligned with the `2026-12-06` finding (release gate tests run on Android Studio JBR while other stages run on Temurin 21), and `docs/policy/minsdk-21-ceiling.md` should eventually note the new `minSdk 24` AndroidX boundary (`Verified`).

## Rejected Ideas
- **Offline C/C++/Python compilers and Socratic tutor in Code Editor** (fork `#77`): Far outside a package manager's mission; adds huge native toolchains and maintenance burden.
- **Programmable auto-clicker / UI stress-testing tool** (fork `#166`): Duplicates dedicated automation apps and increases AccessibilityService abuse/policy surface.
- **Cell tower / IMSI-catcher monitor & 2G/3G/4G radio switcher** (fork `#142`): Unrelated baseband/telephony domain with high OEM fragility.
- **Fake Wi-Fi state spoofing & Screen-off casting / virtual second display** (fork `#114`, `#115`): Specialized Xposed/display-projection utilities outside package management.
- **Bluetooth HID Android TV remote & button remapper overlay** (fork `#84`): Unrelated input-device peripheral tool.
- **Optional Home Screen Launcher mode** (fork `#72`): High UX and reliability surface with no package-management necessity.
- **Built-in FTP/WebDAV/SFTP/SMB file servers and network storage clients** (fork `#164`): Adds network daemons and credential storage conflicting with the offline-first `floss` model (SAF document providers already cover external storage).
- **Local VPN-based non-root firewall** (fork `#113`, `ShizuWall v4.7.2`): Occupies Android's single VPN slot and duplicates dedicated firewalls (NetGuard, RethinkDNS, ShizuWall); NG's privileged `connectivity` chain firewall avoids VPN conflict.
- **On-the-fly APK cloner / bytecode repacker** (fork `#71`): Breaks upstream signatures and conflicts with NG's verification and signer-pinning trust model.
- **On-device LLM / Gemma / BERT runtime** (fork `#46`, `Roadmap_Blocked.md`): Tens to thousands of MB of native dependencies for capabilities already served offline by Related words search; also `arXiv:2612.17683v1` highlights LLM reliability limits in Android security analysis.
- **Jetpack Compose rewrite** (`LibChecker #2299`, `InstallerX-Revived`): Explicitly contradicts `CLAUDE.md` and `CONTRIBUTING.md` (Java + Android Views).
- **Google Play / F-Droid / Wear OS / Android Developer Verification items** (fork `#30`, vault rule): Explicitly excluded by owner standing rule (`2026-08-31`).

## Sources

### Repo & Issue Trackers
- https://github.com/SysAdminDoc/AppManagerNG
- https://github.com/SysAdminDoc/AppManagerNG/issues/180
- https://github.com/SysAdminDoc/AppManagerNG/issues/179
- https://github.com/SysAdminDoc/AppManagerNG/issues/178
- https://github.com/SysAdminDoc/AppManagerNG/issues/176
- https://github.com/SysAdminDoc/AppManagerNG/issues/175
- https://github.com/SysAdminDoc/AppManagerNG/issues/174
- https://github.com/SysAdminDoc/AppManagerNG/issues/173
- https://github.com/SysAdminDoc/AppManagerNG/issues/158
- https://github.com/SysAdminDoc/AppManagerNG/issues/157
- https://github.com/SysAdminDoc/AppManagerNG/issues/156
- https://github.com/SysAdminDoc/AppManagerNG/issues/149
- https://github.com/SysAdminDoc/AppManagerNG/issues/148
- https://github.com/SysAdminDoc/AppManagerNG/issues/143
- https://github.com/SysAdminDoc/AppManagerNG/issues/141
- https://github.com/SysAdminDoc/AppManagerNG/issues/137
- https://github.com/SysAdminDoc/AppManagerNG/issues/134
- https://github.com/SysAdminDoc/AppManagerNG/issues/132
- https://github.com/SysAdminDoc/AppManagerNG/issues/129
- https://github.com/SysAdminDoc/AppManagerNG/issues/128
- https://github.com/SysAdminDoc/AppManagerNG/issues/126
- https://github.com/SysAdminDoc/AppManagerNG/pull/181
- https://github.com/SysAdminDoc/AppManagerNG/pull/182
- https://github.com/MuntashirAkon/AppManager
- https://github.com/MuntashirAkon/AppManager/issues/2084
- https://github.com/MuntashirAkon/AppManager/issues/2085
- https://github.com/MuntashirAkon/AppManager/issues/2088

### OSS & Commercial Competitors
- https://github.com/1zumiii/AppOpsNext
- https://github.com/1zumiii/AppOpsNext/issues/39
- https://github.com/trinadhthatakula/Thor
- https://github.com/trinadhthatakula/Thor/issues/679
- https://github.com/wxxsfxyzm/InstallerX-Revived
- https://github.com/wxxsfxyzm/InstallerX-Revived/issues/971
- https://github.com/lihenggui/blocker
- https://github.com/lihenggui/blocker/pull/1759
- https://github.com/samolego/Canta
- https://github.com/samolego/Canta/issues/419
- https://github.com/samolego/Canta/issues/423
- https://github.com/d4rken-org/sdmaid-se
- https://github.com/d4rken-org/sdmaid-se/pull/2942
- https://github.com/d4rken-org/porter
- https://github.com/rushiranpise/Shizuku-Next
- https://github.com/rushiranpise/Shizuku-Next/issues/319
- https://github.com/RikkaApps/Shizuku
- https://github.com/thedjchi/Shizuku
- https://github.com/iamr0s/Dhizuku
- https://github.com/iamr0s/Dhizuku-API
- https://github.com/AhmetCanArslan/ShizuWall
- https://github.com/mirfatif/PermissionManagerX
- https://github.com/NeoApplications/Neo-Backup
- https://github.com/Hamza417/Inure
- https://github.com/LibChecker/LibChecker
- https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation
- https://github.com/ImranR98/Obtainium
- https://github.com/zacharee/Tweaker
- https://github.com/localsend/localsend
- https://github.com/tiann/KernelSU
- https://appdash.app/changelog/
- https://swiftbackup.app/

### Awesome-Lists & Ecosystem
- https://github.com/timschneeb/awesome-shizuku
- https://github.com/awesome-android-root/awesome-android-root
- https://github.com/ashishb/android-security-awesome

### Platform APIs, Toolchain & Dependencies
- https://developer.android.com/about/versions/17/behavior-changes-all
- https://developer.android.com/about/versions/17/behavior-changes-17
- https://developer.android.com/about/versions/17/qpr2/overview
- https://developer.android.com/build/releases/agp-9-4-0-release-notes
- https://developer.android.com/build/releases/agp-9-5-0-release-notes
- https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/maven-metadata.xml
- https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/9.5.3/gradle-9.5.3.pom
- https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/9.6.0-rc01/gradle-9.6.0-rc01.pom
- https://github.com/gradle/gradle/releases/tag/v9.9.4
- https://github.com/luben/zstd-jni
- https://github.com/stleary/JSON-java
- https://github.com/dependency-check/DependencyCheck
- https://github.com/robolectric/robolectric

### Security Advisories & Academic Research
- https://github.com/gradle/gradle/security/advisories/GHSA-586q-8676-p43g
- https://github.com/gradle/gradle/security/advisories/GHSA-882j-w269-vr32
- https://github.com/gradle/gradle/security/advisories/GHSA-7f7r-77ff-fr6f
- https://github.com/gradle/gradle/security/advisories/GHSA-35pj-rg5r-8rpv
- https://github.com/gradle/gradle/security/advisories/GHSA-99wf-vhq9-wm2x
- https://github.com/gradle/gradle/security/advisories/GHSA-4mf6-7pm2-6wm8
- https://api.osv.dev/v1/querybatch
- https://arxiv.org/abs/2605.27667
- https://arxiv.org/abs/2612.17683v1

## Open Questions
1. **ColorOS 17 exact blocked step (`#180`):** Without an OPPO/OnePlus ColorOS 17 device trace, it is not yet verified whether ColorOS 17 blocks `app_process` exec, `/data/local/tmp` execution, or the loopback binder handoff when "Disable system optimization" is off.
2. **Zstandard backup native stack (`#132`):** The reporter did not attach a native crash log; device repro on a release-shrunk build is needed to confirm whether `#132` is an R8 JNI stripping bug, a `zstd-jni 1.5.7-11` native bug fixed in `1.6.0-2`, or an OOM/stream issue.
3. **Shizuku fork recommendation on Android 17:** Official `RikkaApps/Shizuku` remains on `v13.6.0`; whether AppManagerNG's copy should name `Porter`, `Shizuku-Next`, or stay provider-neutral remains an owner decision (carried from prior pass).
4. **Long-term `minSdk 24` floor policy:** With `androidx.core 1.20.0`, `work 2.12.0`, `biometric 1.4.0`, and `webkit 1.18.0` now requiring API 24, the owner needs to decide what trigger (CVE vs. Android 18 APIs) should eventually move `minSdk` from 23 to 24.

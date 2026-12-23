<!-- SPDX-License-Identifier: GPL-3.0-or-later OR CC-BY-SA-4.0 -->
# Research — AppManagerNG
Date: 2026-12-22 — replaces all prior research.

Labels: **Verified** means the source or the code was read. **Likely** means one good source and no reproduction. **Assumption** means a judgment call. **Needs live validation** means it has to be tried on a phone. Nothing in this pass ran on a device. Reddit was only partly readable, XDA wasn't readable at all, and papers were read as abstracts. Dates are US Eastern. Code paths are relative to `app/src/main/java/io/github/muntashirakon/AppManager/` unless they start with a module name, and line numbers match `aae7ccebe`.

## Executive Summary
AppManagerNG (Java and Android Views, `minSdk 23`, `targetSdk 36`, `compileSdk 37`) is an offline-first continuation of `MuntashirAkon/AppManager`. Its latest release is v0.10.0 of 2026-12-06, and `main` is 72 commits past it at `aae7ccebe`. No rival found here combines its inspection depth, backup, component blocking, installer checks and choice of root, ADB, Shizuku, Dhizuku or no-root access (Likely). The features exist, but reading the code showed that several of them lose data or do nothing: a profile can wipe an app before backing it up, a partial restore can erase private data, and "Auto-freeze on screen lock" has never frozen anything (all Verified in code). Fixing what the app already promises is worth more right now than any new screen. After that come Android 17's removal change, Android 18's package visibility change, and clear wording about what each access mode can do.

Top opportunities, in order:
1. **Stop four ways to lose app data** in profiles, partial restores and ADB-data backups (Verified in code, Needs live validation for the ADB-data prompts).
2. **Remove system apps through the package service on Android 17**, because the `pm` command now refuses shell callers and NG's batch and debloater use that command (Verified, 5 separate reports, plus 3 about packages ColorOS protects).
3. **Protect each app's last good backup**, and count scheduled backups in "Keep last N" (Verified).
4. **Say what an `am://` link will do**, and never let one turn off backup checks (Verified).
5. **Make four dead features work**: auto-freeze on screen lock, scheduled backups after a snapshot import, receivers blocked with Intent Firewall alone, and the App functions chip (Verified).
6. **Tell people what their access mode can't do**, in component blocking, permissions, the log viewer, Running apps and the first-run cards (Verified).
7. **Guard against lockouts**: skip the keyboard, launcher and accessibility apps in use, and correct four debloat entries (Verified).
8. **Alert every time a removed or disabled app comes back** (Verified gap, 5 separate reports).
9. **Show running jobs in one screen with Stop** (#133), since no batch job, profile or scheduled backup can be stopped today (Verified).
10. **Get ready for Android 18**, whose Beta 2 came out on 2026-12-17: removed system apps vanish from NG's list and background services get memory limits (Verified in docs, Needs live validation).

## Product Map
- **Core workflows** ("exists in code"; Security, Privacy, and Reliability lists the parts that fail)
  - Inspect any app: App Info, components, permissions, app ops, signatures, trackers and libraries, exit history, files inside the APK.
  - Change it: freeze, suspend, hide, block components and trackers, set permissions and app ops, cut internet access, in batches or profiles, with history and undo.
  - Back up and restore: encrypted archives, converters for other tools' formats, schedules, retention, settings snapshots.
  - Install: APK and split bundles, signer pins, sandbox installs, Local Sync between phones.
  - Side tools: file manager, editor, terminal, log viewer, toast and notification history, notification filter, settings editor.
- **Personas:** rooted users coming from upstream; privacy-minded users without root on Shizuku, wireless debugging or Dhizuku; owners of Samsung, Xiaomi, OPPO and OnePlus phones that restrict shell access; people who read the app in another language through community language packs.
- **Platforms and distribution:** Android 6.0 and later. `floss` makes no network calls, `full` adds opt-in online features. GitHub Releases only. v0.10.0's APKs had 2,369 downloads (`full`) and 1,023 (`floss`) on 2026-12-22 (Verified).
- **Integrations and data flows:** a privileged server on loopback with caller UID and token checks; libsu 6.0.0, libadb-android 3.1.1, Shizuku API 13.1.5, Dhizuku API 2.7.0; storage through SAF; Room schema 15; WorkManager 2.11.2; bundled Exodus, LibChecker and UAD-ng definitions, with 4,801 debloat entries (Verified).

## Competitive Landscape
Stars and releases were read on 2026-12-22.
- **[AppManager](https://github.com/MuntashirAkon/AppManager)** (10,033 stars, v4.1.1, last commit 2026-11-03). Does well: the broad base NG builds on. Learn: nothing is waiting, no fix there is missing here. Avoid: long gaps between releases.
- **[Blocker](https://github.com/lihenggui/blocker)** (2,574, v3.0.7108). Does well: traces who wakes an app, and warns before blocking a sync service. Learn: Intent Firewall alone doesn't stop implicit broadcasts, which they fixed on 2026-11-25. Avoid: features that need Xposed.
- **[SD Maid SE](https://github.com/d4rken-org/sdmaid-se)** (8,781, v2.3.0-rc0). Does well: skips an app when it can't tell whether it's safe. Learn: its guard for enabled accessibility services and the current keyboard. Avoid: charging for scheduling.
- **[Canta](https://github.com/samolego/Canta)** (8,750, v4.1.0) and **[UAD-ng](https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation)** (10,867, v1.3.1). Do well: a debloat list people know. Learn: their trackers hold the clearest Android 17 removal reports. Avoid: trusting a "Success" that isn't checked.
- **[ShizuWall](https://github.com/AhmetCanArslan/ShizuWall)** (2,688, v4.7.2). Does well: per-app network control without a VPN. Learn: mobile-data-only blocking through the metered chain, shipped in v4.7 on 2026-11-06. Avoid: mixing in modes that need a VPN.
- **[Neo Backup](https://github.com/NeoApplications/Neo-Backup)** (3,993, 8.4.0-1). Does well: a long, clear request backlog. Learn: schedule conditions and skipping unchanged apps. Avoid: retention by count alone, which its own users report can leave no data.
- **[VD-Backup](https://github.com/VD171/VD-Backup)** (141, v1.29). Does well: restore test, dry run and a retention floor. Learn: all three. Avoid: a web page that runs as root.
- **[Jiumi](https://github.com/ybblab/Jiumi)** (3,404 since 2026-11-13, v0.9.4). Does well: tells you when an app turned itself back on. Learn: alerts for drift, not only for removals. Avoid: promising to win against the phone maker.
- **[InstallerX Revived](https://github.com/wxxsfxyzm/InstallerX-Revived)** (8,169, 26.12.4c51e23 prerelease). Does well: installer polish. Learn: a request there to keep the old APK on update. Avoid: a Compose rewrite.
- **[Hail](https://github.com/aistra0528/Hail)** (7,869, v1.11.0) and **[anubis](https://github.com/sogonov/anubis)** (1,253). Do well: quick freeze by tag, and freeze groups tied to VPN state. Learn: the VPN condition for auto-freeze. Avoid: one freeze method for every app.
- **[OwnDroid](https://github.com/BinTianqi/OwnDroid)** (1,580, v8.4.1). Does well: full device-owner policy. Learn: keeping an "Always deny" permission locked in Dhizuku mode. Avoid: policies with no undo.
- **[NOIR](https://github.com/Verlintas/NOIR)** (3,982). Does well: prints an undo command beside each change. Learn: undo everything since a chosen moment. Avoid: needing a computer.
- **[AppDash](https://appdash.app/)** (paid, v3.17 of 2026-10-31). Does well: plain sentences for disable, suspend and hide. Learn: restricting battery use for a whole selection. Avoid: closing everything but the Apps tab after 7 days.
- **[Swift Backup](https://www.swiftbackup.app/faq)** (paid tier). Does well: a table of what works without root, with Shizuku and with root. Learn: that table. Avoid: a Google sign-in for premium.
- **[ADB AppControl](https://adbappcontrol.com/en/mobile)** (paid tier). Does well: its mobile app removes system apps on Android 17 since v1.5.0. Learn: the package service route. Avoid: charging for all batch work.

No paid tool found here has a well-liked feature NG lacks. Payment mostly buys batch work, schedules and clear wording (Assumption from their feature and price pages).

## Reported Issues
On 2026-12-22 the repository had 109 open issues, no open pull requests (#181 and #182 closed that day) and 5 discussions. Reading every open thread against the code gave: 19 fixed on `main` and waiting for a release, 42 partly done, 19 not covered and worth doing, 7 already on the roadmap, 22 rejected (Verified).

**Fixed on `main`, waiting for a release or the reporter's answer:** #120, #126, #128, #129, #132, #134, #137, #138, #141, #147, #148, #156, #168, #173, #174, #175, #178, #179, #180. The ColorOS 17 fix for #180 Needs live validation.

**Open bugs, traced:**
- **#144**, a file that isn't UTF-8 is damaged on save: `editor/CodeEditorViewModel.java:296`, `:379-393`. The rest of the issue is feature requests.
- **#101**, saved component rules can't be deleted, so Remove then Apply blocks everything again: `details/AppDetailsViewModel.java:1805-1830`.
- **#124**, a sandbox install loops after picking the isolated user, and the sandbox is deleted on switching (comment of 2026-12-07). Needs live validation.
- **#22**, Local Sync stops whenever Android's installer covers the screen, and nothing blocks a second tap (comment of 2026-11-22): `sync/lan/LanSyncActivity.java:344-357`.
- **#62**, Launch stays active for activities another app can't start: `details/AppDetailsViewModel.java:2191-2196`.
- **#74**, replacing an app with a differently signed copy deletes its data: `apk/installer/PackageInstallerActivity.java`.
- **#31, #66**, main screens clip at the largest font size, and some states show only as color.
- **#170, #171, #172**, duplicate favorites, a faint current folder in the path bar, and Properties that can only stamp the current time.
- **#143, #149, #157, #158**, editor contrast, EUPL detection, `.ogg` playback and file manager labels. Fixes are written and not on `main` yet.

**Requests with real demand:**
- **#133**, one screen for running and waiting jobs. Matches the missing Stop found in the code audit.
- **#152, #103**, one grouped permission view per app.
- **#15** (closed, but a comment of 2026-11-24 asks for more), an "Only while I'm using it" rule for watched permissions.
- **#169**, a trash folder. The same request in Material Files has 47 reactions.
- **#125**, history for installs and removals done outside NG. **#136, #151**, libraries by ABI and Android versions beside API levels.
- Upstream: a crash list for every app (upstream #163, 3 votes), leaving apps out of App usage (upstream #1689, 1 vote), and handling missing apps on list import (upstream #122, 8 reactions, 2020).

**Not actionable here:**
- **#147** was a support question, answered on 2026-12-18.
- **#44, #46, #70, #121** need a maintainer decision.
- **#154** needs a second phone and a USB host cable.
- **#30** asks for a store listing, which this project doesn't do.
- The other 21 rejected requests are under Rejected Ideas.

**What people complain about elsewhere** (separate people, counted across Stack Exchange, the GrapheneOS forum, Lemmy, Hacker News, a few Reddit threads and two debloater trackers): removing the wrong thing broke something, 9; removal or disabling refused on Android 17, 8; app data wouldn't move to a new phone or the restore came back empty, 8; restricted apps keep running, 6; removed apps come back, 5; "what is Shizuku?", 4; notifications that can't be switched off, 3. These are floors, not totals.

## Security, Privacy, and Reliability
**Data loss (Verified in code):**
- A profile with Clear data and Backup clears first: `profiles/struct/AppsBaseProfile.java:279-284`, `:329-359`.
- Restoring only external files, OBB or media clears private data: `backup/RestoreOp.java:725-742`, `:859-872`.
- An ADB-data backup that was refused or came back empty is saved as good: `backup/BackupOp.java:510-541`, `backup/VerifyOp.java:206-238`.
- Restoring an ADB-data backup wipes the app before Android agrees to restore: `backup/RestoreOp.java:739-750`, `:960-986`.
- The shared preferences editor can overwrite a file it couldn't read.
- Retention has no floor, so an APK-only backup can push out the last one with data: `backup/BackupRetentionPolicy.java:178-213`.

**Promised, but not working (Verified in code):**
- Auto-freeze on screen lock never freezes anything.
- After a snapshot import, scheduled backups show as on and don't run.
- A receiver blocked with Intent Firewall alone still gets implicit broadcasts, because Android matches the rule against a component name those broadcasts don't carry: `rules/compontents/ComponentsBlocker.java:343-364`.
- The App functions chip can't match how apps declare them.
- One refused start turns a routine off for good.
- Alerts for a failed scheduled backup are silent.

**Security and privacy:**
- The confirmation for an `am://` link says "Backup/restore" even for a restore that overwrites data, and a link can turn off backup checks. CVE-2026-136409 (Obtainium before 1.7.5, published 2026-11-24) is a close precedent: a crafted deep link was trusted too far (Verified).
- Other apps can draw over NG's install and link prompts. TapTrap (USENIX Security 2025) showed the same class of attack with animations (Verified in code and paper page).
- Support info shares the last 120 log lines of the whole phone, not only NG's (Verified).
- A notification rule's quiet copy can hide one-time codes on Android 15 and later (Likely, Needs live validation).
- A Google ADB maintainer floated binding ADB to Wi-Fi only after CVE-2026-0073. That would cut off on-device ADB. It's a comment in a bug thread, not a plan (Verified as a comment).

**Dependencies:**
- 160 of the 1,225 components in `gradle/verification-metadata.xml` ship in the app, and none has a known advisory. The hits are build and test tools only, such as `org.json` (GHSA-ghc9-756g-vrcv, unbounded number parsing, fixed in 20260719). The low-severity jadx file override (GHSA-hvp5-5x4f-33fq) needs resource parsing, which NG skips (Verified).
- zstd-jni 1.6.0-3 (2026-12-21) adds bounds checks, overflow guards and a double-close fix over NG's 1.5.7-11, and NG feeds it archives from strangers. smali 3.0.10 hardens dex parsing (Verified in commits).
- AGP 9.5.3 still bundles Kotlin 2.2.10, so the CVE-2026-53914 suppression in `config/owasp-suppressions.xml` stays. AGP 9.6.0-rc01 moves to 2.5.0 (Verified in the POMs).

**Research that bears on NG (abstracts only):**
- Of 2,244,575 apps with several versions on file, 17 percent gained permissions without asking (arXiv 2605.27667). The roadmap already has an item for showing that.
- Of 120 checks of how Android guards calls between components, 97 had gaps (arXiv 2610.13597), which supports treating every `am://` link as hostile.
- A study of 61,500 abandoned companion apps for smart devices found old libraries and web domains that attackers could take over (arXiv 2609.14798). Finder's last-update filter already finds apps like that.

**Missing guardrails and recovery:**
- No Stop for batch jobs, profiles or scheduled backups. Jobs lost to a killed process leave no trace.
- Unfinished backup folders are never cleaned up, and a damaged backup can't be deleted in the app.
- Pausing an app for backup lifts a suspension the user had set.
- When a policy's encryption can't be used, a scheduled backup is written unencrypted and only the log says so: `batchops/struct/BatchBackupOptions.java:123-128`.
- A failed operation leaves almost nothing in support info.

**Checked and sound:** the privileged server's caller checks, the importers' path and XML handling, the other exported entry points, database migrations, and crash report cleaning.

## Architecture Assessment
- **Module boundaries:** background services and the notification listener run in the main process, so Android 18's memory limits would count them together (Verified). Measure before splitting anything.
- **The next `minSdk` wall is 24.** `androidx.core` 1.20.0, `work` 2.12.0, `biometric` 1.4.0 and `webkit` 1.18.0 all declare it (Verified in the AARs). Nothing in this pass forces the move.
- **AGP 10 makes the new Variant API mandatory.** AGP 9.4 added a per-module opt-out for the move. AGP 9.5 can test backup and restore on connected devices, which suits an app that ships its own backup rules (Verified).
- **Unmaintained libraries:** sun-security-android (last commit 2021-05-22), the apksig fork (2023-05-01), AndroidFastScroll (2023-08-10), time-duration-picker (2024-02-26), speed-dial (2024-04-04) and the jadx fork (2025-08-25). sun-security goes first, because certificates can be made with Bouncy Castle, already in the app.
- **Refactor candidates:** `details/info/AppInfoFragment.java` (3,662 lines), `details/AppDetailsViewModel.java` (3,229), `apk/installer/PackageInstallerActivity.java` (2,119) and `backup/RestoreOp.java` (1,302). Split a restore planner out of the last one first, since a restore test needs it. `batchops/BatchOpsManager.java:1155` and `debloat/RootlessDebloat.java:147` should share one removal path.
- **Extension points:** `am://` links, the Tasker plugin and a signed broadcast. Apart from the compiler plugins in #77, no open issue asks for third-party plugins, so no plugin system is planned.
- **Test gaps:** 895 unit test files and 10 on-device ones (Verified). No test covers the order of clear, backup and restore in `AppsBaseProfile`, an empty archive in `VerifyOp`, the clear call in `RestoreOp`, schedules in `SnapshotBundle`, or `AutomationUriActivity` at all. Of 149 screens, 53 are named in no unit test and ten main ones are never opened by any test.
- **Documentation gaps:** the bundled manual describes colors and tabs that are gone, some in-app help describes an older app, and the README screenshots show v0.6.23.
- **Translations:** Russian covers 81 percent of 5,031 strings and no other language passes 26 percent, so reword the English help before translating more.

## Rejected Ideas
Already rejected, still right:
- **Compilers and a tutor in the editor** (#77): far from managing apps. Its crash list is on the roadmap.
- **Auto-clicker** (#166): invites accessibility abuse.
- **Cell tower monitor and radio switcher** (#142): a telephony tool.
- **Fake Wi-Fi state, screen-off casting** (#114, #115): needs Xposed or display tools.
- **TV remote and button remapper** (#84): an input tool.
- **Launcher mode** (#72): a second product to maintain.
- **File servers and network storage** (#164): network daemons and stored passwords don't fit an offline app.
- **Local VPN firewall** (#113, netguard.me): takes Android's only VPN slot.
- **APK cloner** (#71): breaks signatures the app exists to check.
- **Language model bundled in the app** (#46): very large native code for search that already works offline. Whether to support a model the user brings is a separate question, still with the maintainer.
- **Store listings, developer verification, Wear OS** (#30): standing project rule.
- **Compose rewrite** (InstallerX Revived uses it): `CONTRIBUTING.md` keeps Java and Views.

New in this pass:
- **Printable audit report** (#59): checksums, pins and Share report answer the same question.
- **Second offline manual** (#67): it would go stale like the first.
- **Screen text copier, contrast filter, clipboard history** (#68, #123, #116): other kinds of app, one reporter.
- **Blocking intent routes to the internet** (#69): large and speculative. Component blocking covers named components.
- **Hardware diagnostics** (#73): About the device covers the useful part.
- **Version on the splash screen** (#83): it's gone before anyone can read it, and support info can carry the same line.
- **TV recent-apps switcher** (#112): launcher territory.
- **Parity data in backups** (#131): bigger archives and a new library, when verification already finds damage.
- **Keyboard switcher** (#167): not app management. Its copy and paste buttons are on the roadmap.
- **Share-sheet cleaner** (Blocker PR #1739): no NG user asked, and Blocker has no screen for it yet.
- **Overnight wakeup report** (volt): 23 stars and quiet since 2026-06-11, so demand is a guess.
- **Forcing off greyed-out notification switches** (Stack Exchange 256811): three requests, and no proof that a shell command can turn off a locked switch.
- **Google's public APK log** (Android binary transparency): no lookup by package, so one search downloads about 180 MB.
- **Restoring KeyStore keys** (VD-Backup): too risky. NG names the affected apps instead.
- **Crowd safety votes** (unicanta): needs telemetry.
- **Work-profile cloning** (Stack Exchange 265385): needs a profile-owner role NG doesn't have.
- **Bluetooth pairing backup** (Swift Backup's roadmap): they turned it down too.
- **Duplicate finder and media compression** (SD Maid SE's FAQ): storage cleaning.
- **Desktop companion** (ADB AppControl): its mobile app now does more on Android 17 than the desktop one.
- **"Revoke all except necessary"** (GrapheneOS forum 20596): "necessary" can't be judged safely, and batch revoke exists.

## Sources

### Repository and upstream
- https://github.com/SysAdminDoc/AppManagerNG
- https://github.com/SysAdminDoc/AppManagerNG/issues
- https://github.com/SysAdminDoc/AppManagerNG/discussions
- https://github.com/SysAdminDoc/AppManagerNG/pull/181
- https://github.com/SysAdminDoc/AppManagerNG/pull/182
- https://github.com/MuntashirAkon/AppManager
- https://github.com/MuntashirAkon/AppManager/issues/122
- https://github.com/MuntashirAkon/AppManager/issues/163
- https://github.com/MuntashirAkon/AppManager/issues/1689
- https://github.com/MuntashirAkon/AppManager/issues/2080

### Open-source competitors
- https://github.com/lihenggui/blocker
- https://github.com/lihenggui/blocker/issues/1050
- https://github.com/lihenggui/blocker/issues/1654
- https://github.com/lihenggui/blocker/pull/1731
- https://github.com/lihenggui/blocker/pull/1739
- https://github.com/d4rken-org/sdmaid-se
- https://github.com/d4rken-org/sdmaid-se/pull/2915
- https://github.com/d4rken-org/sdmaid-se/pull/2935
- https://github.com/samolego/Canta
- https://github.com/samolego/Canta/issues/217
- https://github.com/samolego/Canta/issues/355
- https://github.com/samolego/Canta/issues/390
- https://github.com/samolego/Canta/issues/414
- https://github.com/samolego/Canta/issues/419
- https://github.com/samolego/Canta/issues/423
- https://github.com/samolego/Canta/pull/408
- https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation
- https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation/issues/1436
- https://github.com/Universal-Debloater-Alliance/universal-android-debloater-next-generation/pull/1565
- https://github.com/AhmetCanArslan/ShizuWall
- https://github.com/AhmetCanArslan/ShizuWall/releases
- https://github.com/NeoApplications/Neo-Backup
- https://github.com/NeoApplications/Neo-Backup/issues/195
- https://github.com/NeoApplications/Neo-Backup/issues/241
- https://github.com/NeoApplications/Neo-Backup/issues/792
- https://github.com/VD171/VD-Backup
- https://github.com/VD171/VD-Backup/issues/54
- https://github.com/ybblab/Jiumi
- https://github.com/ybblab/Jiumi/issues/47
- https://github.com/wxxsfxyzm/InstallerX-Revived
- https://github.com/wxxsfxyzm/InstallerX-Revived/issues/880
- https://github.com/aistra0528/Hail
- https://github.com/aistra0528/Hail/issues/352
- https://github.com/sogonov/anubis
- https://github.com/BinTianqi/OwnDroid
- https://github.com/Verlintas/NOIR
- https://github.com/henry-97/MineApp

### Commercial tools
- https://appdash.app/
- https://appdash.app/changelog/
- https://appdash.app/features/tune-up/
- https://www.swiftbackup.app/faq
- https://www.swiftbackup.app/roadmap
- https://adbappcontrol.com/en/mobile
- https://adbappcontrol.com/en/mobile/changelog.txt
- https://adbappcontrol.com/en/mobile/buy
- https://adbappcontrol.com/en/pc/buy
- https://sdmse.darken.eu/faq
- https://netguard.me/
- https://www.packagedisabler.com/
- https://www.macrodroid.com/
- https://tasker.joaoapps.com/changes/changes6.7.html

### Adjacent projects
- https://github.com/zhanghai/MaterialFiles
- https://github.com/zhanghai/MaterialFiles/issues/276
- https://github.com/ImranR98/Obtainium
- https://github.com/ImranR98/Obtainium/issues/2934
- https://github.com/lebiggg/volt
- https://github.com/303562915/unicanta
- https://github.com/AssoEchap/stalkerware-indicators
- https://kopia.io/docs/advanced/consistency/
- https://raw.githubusercontent.com/restic/restic/master/doc/060_forget.rst
- https://raw.githubusercontent.com/restic/restic/master/doc/045_working_with_repos.rst
- https://raw.githubusercontent.com/borgbackup/borg/1.4-maint/docs/usage/check.rst.inc
- https://docs.brew.sh/Brew-Bundle-and-Brewfile
- https://nix.dev/manual/nix/2.34/command-ref/new-cli/nix3-profile-rollback
- https://dnf5.readthedocs.io/en/latest/commands/history.8.html

### Awesome lists
- https://github.com/timschneeb/awesome-shizuku
- https://github.com/awesome-android-root/awesome-android-root
- https://github.com/ashishb/android-security-awesome

### Community
- https://android.stackexchange.com/questions/246766
- https://android.stackexchange.com/questions/248722
- https://android.stackexchange.com/questions/253267
- https://android.stackexchange.com/questions/253427
- https://android.stackexchange.com/questions/256364
- https://android.stackexchange.com/questions/256444
- https://android.stackexchange.com/questions/256811
- https://android.stackexchange.com/questions/258214
- https://android.stackexchange.com/questions/258711
- https://android.stackexchange.com/questions/263518
- https://android.stackexchange.com/questions/265385
- https://discuss.grapheneos.org/d/20596
- https://discuss.grapheneos.org/d/28363
- https://discuss.grapheneos.org/d/40664
- https://discuss.grapheneos.org/d/41532
- https://lemmy.ml/post/56605263
- https://news.ycombinator.com/item?id=24290437

### Standards and platform APIs
- https://developer.android.com/about/versions/17/behavior-changes-all
- https://developer.android.com/about/versions/17/qpr2/release-notes
- https://developer.android.com/about/versions/18/behavior-changes-all
- https://developer.android.com/about/versions/18/release-notes
- https://developer.android.com/ai/appfunctions
- https://developer.android.com/privacy-and-security/risks/tapjacking
- https://developer.android.com/develop/background-work/services/fgs/restrictions-bg-start
- https://developer.android.com/identity/data/autobackup
- https://developer.android.com/reference/android/app/ApplicationExitInfo
- https://developer.android.com/reference/android/app/admin/DevicePolicyManager
- https://developer.android.com/reference/android/app/usage/StorageStats
- https://developers.google.com/android/binary_transparency/google_apk/log_details
- https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/master/services/core/java/com/android/server/firewall/IntentFirewall.java
- https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/core/java/com/android/server/pm/PackageManagerShellCommand.java
- https://android.googlesource.com/platform/frameworks/base/+/refs/heads/android17-release/services/core/java/com/android/server/pm/PackageInstallerService.java

### Academic and engineering
- https://arxiv.org/abs/2605.27667v1
- https://arxiv.org/abs/2609.14798v1
- https://arxiv.org/abs/2610.13597v2
- https://arxiv.org/abs/2611.00594v1
- https://arxiv.org/abs/2611.35481v1
- https://taptrap.click/
- https://kitsumed.github.io/blog/posts/android-may-soon-restrict-on-device-adb/

### Dependency changelogs
- https://developer.android.com/build/releases/agp-9-4-0-release-notes
- https://developer.android.com/build/releases/agp-9-5-0-release-notes
- https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/9.5.3/gradle-9.5.3.pom
- https://dl.google.com/dl/android/maven2/com/android/tools/build/gradle/9.6.0-rc01/gradle-9.6.0-rc01.pom
- https://dl.google.com/dl/android/maven2/androidx/core/core/maven-metadata.xml
- https://github.com/luben/zstd-jni
- https://github.com/google/smali/commit/9d68a0ad2
- https://github.com/MuntashirAkon/libadb-android/commit/d95889f6c

### Security advisories
- https://nvd.nist.gov/vuln/detail/CVE-2026-136409
- https://github.com/advisories/GHSA-ghc9-756g-vrcv
- https://github.com/advisories/GHSA-hvp5-5x4f-33fq

## Open Questions
1. **#180:** which step does ColorOS 17 block when "Disable system optimization" is off? The fix on `main` is untested on such a phone, and the answer decides whether more work is needed.
2. **Android 18 and root:** does the package visibility change also hide removed system apps from root (UID 0)? Only an API 38 image can answer it, and it decides whether that item covers one mode or all of them.
3. **Which Shizuku build should NG recommend?** The official one hasn't had a commit since 2025-06-18. Recommend: stay neutral and check for a working binder, because Porter and Shizuku-Next both answer to it.
4. **What should trigger `minSdk 24`?** Recommend: a security fix that ships only in an API 24 library, because nothing needs the move today.

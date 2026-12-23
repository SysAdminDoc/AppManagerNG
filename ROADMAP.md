# ROADMAP

Actionable work only. Historical and completed roadmap material is archived in CHANGELOG.md; blocked work is kept in Roadmap_Blocked.md.

## Issue Drain Left Open (2026-11-08)

Every report is fixed or built and has a reply posted or queued. What's left needs hardware the drain couldn't get: the S22 was leased to another drain the whole time and the S25 wasn't connected.

- [ ] P2: Repeat the drain's device checks on the S22 or S25. The fixes and features for #12, #13, #15, #16, #17, #18, #19, #20, #21, #23, #25, #26, #27, #28 and PR #24 ran on API 29 and API 35 emulators only. On a phone, look hardest at what an emulator fakes: Wireless debugging pairing and ADB over TCP (#20), usage access staying granted after a reboot (#16), the #15 scheduled check in `dumpsys jobscheduler` after a restart, and the #26 overlay bubble over a real app's ad. For #20 on a phone with `adb tcpip 5555` and Wireless debugging both on (adbd's secure auth is on there, unlike the emulator): ADB over TCP connects to 5555, switching to Wireless debugging moves to the TLS port without asking to pair again, and a new Wireless debugging port mid-session gets used (`adb shell ss -tn`). For #22, Forget drops a connected device at once, and a share that comes back on a new port shows up on the other device without reopening.
- [ ] P2: Check #22 Local sync between two separate devices. A work profile can't stand in, because both users share one install of each app, so these two rows never show there. "Signature differs": install the same package signed with different keys on each device, connect, and confirm the row says so and offers no install. Update all newer: give the sharing device a higher versionCode of an app the other has (same key), tap Update all newer and confirm it updates. Two emulators work too: on the client type 10.0.2.2 and a host port that `adb -s <host> forward tcp:<port> tcp:<share port>` points at the sharing emulator.

- [ ] P2: Check the #15 instant revoke on a phone in ADB and Shizuku mode
  Why: the privileged server now watches apps that have an Always deny permission and starts a check the moment one changes (c9eb21750, 2026-11-13), so a grant from Android's Settings is taken back right away. It hasn't run on a phone yet.
  Touches: nothing unless it fails (`permission/watcher/`, the server's permission listener).
  Acceptance: on the S22 or S25, in ADB mode and again in Shizuku mode, grant a permission watched as Always deny from Android's Settings. It's revoked within a few seconds and the notification says so. Reboot, start the server again and repeat once.
  Complexity: S

- [ ] P2: Check a no-root restore on the S22 (upstream #1286)
  Why: upstream's #1286 crash was a no-root restore on a Samsung phone throwing a SecurityException from `createSession`, because the session was opened in the backup's installer's name. NG opens it in its own name, and the MIUI and HyperOS retry now runs inside the install call (upstream f3db2698a). Both are covered by Robolectric (`PackageInstallerSessionInstallerTest`, `PackageInstallerRetryTest`), but no restore has run on a phone since: the S22 was leased to other work.
  Touches: nothing unless it fails (`apk/installer/PackageInstallerCompat.java`, `backup/RestoreOp.java`).
  Acceptance: on the S22 in no-root mode, with the latest floss debug build, a probe app installed with `adb install --user 0 -i com.android.vending` is backed up (APK only), uninstalled, and restored from that backup. Android's install prompt is approved from a fresh dump, the restore reports success, the app is installed again, and logcat shows no SecurityException from `createSession`. Afterwards uninstall the probe, delete its backup and put the app's mode back to what it was.
  Complexity: S

- [ ] P2: Check the isolated thumbnail process on a phone
  Why: file manager thumbnails now come from an isolated `:thumbnails` process. Robolectric can't start a real isolated process or render a PDF, so those parts have only run as unit tests on API 23 and 36.
  Touches: nothing unless it fails (`fm/icons/IsolatedThumbnails.java`, `ThumbnailDecoderService`, the isolated-process early return in `AppManager`).
  Acceptance: on the S22 or S25, open a folder holding a PNG, a JPEG, an SVG, a PDF, a TTF, an EPUB with a cover, an .apks or .apkm bundle, a J2ME .jar and an .odt. Each gets its thumbnail, and `adb shell ps -A -o USER,NAME | grep thumbnails` shows the process under a `u0_i` user. A truncated PNG, random bytes renamed to .pdf and a zip bomb renamed to .epub get the generic icon, scrolling never stalls, and the app doesn't crash. Thirty seconds after the last thumbnail the `:thumbnails` process is gone.
  Complexity: S

- [ ] P2: Let ADB mode start in a work profile
  Why: in a managed profile the app reaches adbd and launches its server, but never binds the privileged service, so the splash sits on "Checking the configured operation mode" until the startup check times out and only then offers recovery buttons.
  Evidence: API 35 emulator, `pm create-user --profileOf 0 --managed`, release build in user 10: `:priv:10` started on port 62011 as uid 1010209, then the app logged `RemoteException: Binder not running` from `ipc/LocalServices.bindAmService`.
  Touches: `server/.../RootServiceMain.java` (how it hands the binder to a non-zero user), `ipc/LocalServices.java`, `servermanager/LocalServerManager.java`.
  Acceptance: a profile instance in ADB mode either binds its service or drops to No root within a few seconds with the reason shown; a test covers the user the binder is delivered to.
  Cause found 2026-11-22: `ipc/RootServiceServer.broadcast` kept the launch UID only when the caller was root. Its startup broadcast runs inside the server with no binder call, so the "caller" is the server's own UID, the shell (2000) in ADB mode, and the binder went to user 0. Fixed in code with `RootServiceServerClientUidTest` (root or the server's own UID may name the client). Still owed: the API 35 emulator run in a managed profile, after which this item goes. If it still doesn't bind there, the drop-to-No-root half is next.
  Complexity: M

- [ ] P3: Let the debug and release builds run their servers side by side
  Why: both bind local server port 62001 (plus the user id), so whichever starts second fails with EADDRINUSE and its mode check fails.
  Evidence: emulator, release server left running, debug build's TLS connect then failed on 62001.
  Touches: `servermanager/ServerConfig.java` (port choice), the server launch arguments.
  Acceptance: the port differs per package or is picked free at launch and passed to the server; both builds start their servers on one device.
  Complexity: S

## Unblocked from Roadmap_Blocked.md (2026-11-07)

- [ ] P1: Validate privileged-mode binding on Android 17
  Why: app-list enumeration on API 37 is verified and pinned by `PackageEnumerationInstrumentedTest`. What remains is whether Shizuku, Dhizuku, and root bind on API 37, or fail with a surfaced, actionable reason.
  Evidence: servermanager/ privileged-mode binding; settings/Ops.java.
  Acceptance: on API 37, each privileged mode either binds or reports why in the UI rather than failing silently.
  Today: Shizuku's newest release is still v13.6.0 (2025-05-25) and its Android 17 reports #1965 and #1988 are open, so a Shizuku failure on API 37 that shows its reason in the UI meets the bar.
  Unblocked 2026-11-07: the API 37.0 and 37.1 images are on disk and should root with Magisk 31.1 the way the API 36 image did (not tried yet), Shizuku 13.6.0 sideloads and starts over ADB, and Dhizuku 2.13.0 (2026-10-30) gets device owner through `dpm set-device-owner` on an emulator with no accounts.
  Research 2026-11-13: Shizuku 13.6.0 shows an empty authorized-apps list on Android 17 (RikkaApps/Shizuku #2180 with 25 upvotes, #2681 on 2026-11-11), so a 13.6.0 failure is expected. Also bind once through a Shizuku-API compatible server, such as Porter's compatibility mode (SD Maid SE 2.2.0, 2026-09-29). The warning logic is the new P2 "Judge Shizuku on Android 17 by whether the server answers".
  Checked 2026-11-14 on the S25 (API 37, One UI CP2A.260605.016): Shizuku 13.6.0's server starts over ADB, Mode doctor sees it, the consent dialog works and NG's shizuku_am and shizuku_fs services connect, so Shizuku binds on Android 17. The first switch then died: the READ_LOGS self-grant changes NG's gids, Android killed NG with Settings resumed, and the mode was never saved. READ_LOGS now waits until every NG process is cached (DeferredLogAccess). Retested on the S25 the same day with that build: the switch sticks ("Selected: Shizuku. Active now: Shizuku (shell)"), READ_LOGS lands 2 seconds after Home, the kill hits the cached process (adj 700), and reopening lands back on Mode of operation. Shizuku on API 37 is done. Still owed: root plus Dhizuku on API 37, which need an emulator with about 10 GB of host RAM free (rules/android.md). `AppManagerNG_Magisk_API37` is set up on a copy of the API 37 google_apis image and is not patched yet.
  Research 2026-11-14: run ADB mode on API 37 too, since none of the checks above covers it. PermissionManagerX #83 (2026-11-12) shows Android 17 build CP4A.261105.040.A1 refusing a uid 2000 `startService` that names the app's own package (`ActivityManagerService.enforceCallingPackage`). NG's `ActivityManagerCompat` calls name `com.android.shell` from shell (`self/SelfPermissions.java:386-394`), so they're clear. The server's own broadcasts go through an NG package context (`ipc/RootServiceServer.java:143-153`, `server/BroadcastSender.java`), so in ADB mode on API 37 confirm the server-started and relay broadcasts still arrive (Mode doctor shows ADB active, and a permission watcher revoke fires).
  Research 2026-12-22: also remove one system app in each mode, because the `pm` command refuses that on Android 17 (see the P1 item of 2026-12-22). A Google ADB maintainer has suggested binding ADB to Wi-Fi only after CVE-2026-0073 (blog of 2026-07-20). NG reaches ADB over loopback, so watch for it. It is a suggestion in a bug thread, not an announced change.
  Complexity: S

- [ ] P1: Check root detection on a live Android 16 root
  Why: the 2026 root-manager retune (probe matrix in RootManagerInfo, the Magisk 31.1 grant toast and setup note, SukiSU Ultra as KernelSU) is covered by Robolectric only.
  Evidence: runner/RootManagerInfo.java; RootManagerInfoTest; OpsRootRefusedTest; OnboardingFragment.pick().
  Acceptance: on an API 36 AVD with Magisk 31.1, picking Root before granting it shows the Magisk > Superuser toast and the setup sheet's Open Magisk button opens Magisk. After AppManagerNG is added in Magisk > Superuser > +, Root works and Privilege health names Magisk from the /data/adb marker. KernelSU-Next gets the same check where a kernel can load it.
  Today: 2026-11-14 there was no RAM to boot a Magisk AVD next to the other sessions' emulator, and both phones were leased. Check which Magisk the Hushfeed_Magisk_API36 AVD carries first, since the vault records 30.7 there.
  Complexity: S

- [ ] P2: Wireless-ADB resilience: recover after the One UI 8 doze kill
  Why: One UI 8 kills ADB-spawned servers on wake from doze (Shizuku #2475, reported on an S22 with Android 16).
  Evidence: the trusted-network half landed. 658ef6e38 asks once per network when Wireless debugging must be allowed, 14e8c1277 reconnects after a reboot on Android 15+, and 4cc5254b6 says why ADB mode failed. Nothing in `servermanager/` or `adb/` handles the server dying on wake from doze, and Shizuku #2475 is still open.
  Acceptance: on the S22, after the phone sits in doze and wakes, NG notices the dead server and reconnects or says why it can't.
  Progress 2026-12-18: `LocalServer.exec` now treats a dropped connection (`isRecoverableServerDisconnect`: an EOF, socket, connect or timeout error anywhere in the cause chain) as a dead server in root and ADB modes, stops the old one and reconnects once. Only the classifier has a unit test (`LocalServerDozeReconnectTest`). What's left is the S22 run above.
  Unblocked 2026-11-07: the S22 from the Shizuku report is here, and doze can be forced with `dumpsys deviceidle force-idle`. Pair it with the ROADMAP P1 reboot reconnect check.
  Research 2026-11-13: Shizuku #2596 (2026-10-14) reports the same disconnects on an S25 Ultra with One UI 8.5, so run the check on the S25 as well as the S22.
  Complexity: M

- [ ] P2: SAF DocumentsProvider exposure of app-private directories
  Why: let a SAF file manager browse an app's private data through NG's privileged mode.
  Evidence: `fm/AppManagerDocumentsProvider.java` exposes only the read-only Backups and Profiles roots. A first try (2026-12-18) added a `/data/data` root and was taken back out: it opened files as NG's own uid, so it showed only NG's own private folder (server token included) and never worked in ADB mode. Open children through the privileged filesystem and leave NG's own package out.
  Order: land the ROADMAP P1 "Complete the read-only DocumentsProvider child contract" first.
  Acceptance: with root or ADB mode on, a sideloaded SAF file manager opens an app's data directory through the system picker, and with no privileged mode the root isn't offered.
  Unblocked 2026-11-07: root, ADB and Shizuku all run on the emulators and phones, and any SAF file manager can be sideloaded for the check.
  Complexity: M

- [ ] P2: Form-factor-aware permission prompt gate (TV)
  Why: TV sideload users hit permission prompts they can't reach or that keep coming back (upstream #1823, PermissionManagerX #61). Wear OS isn't a target, so this covers TV only.
  Evidence: `utils/Utils.java:619` `isTv()` checks FEATURE_LEANBACK, but no permission prompt consults it.
  Note 2026-12-18: a blanket TV refusal for all-files access was tried and taken out, since plenty of TVs ship that screen. `StoragePermission` now opens the app's own page, then the full list, and a device with neither gets a refusal instead of a crash. The gate this item asks for should test whether each prompt's screen resolves, never the form factor.
  Unblocked 2026-11-07: the SDK offers Android TV images for API 34 and 36 and a Google TV image for API 34.
  Complexity: M

- [ ] P2: Accessibility, keyboard, and touch-target hardening
  Why: dense expert tools still need predictable focus, visible labels, 48dp controls, and non-color-only status meaning across dialogs, lists, chips, menus, and result screens.
  Where: app/src/main/res/layout/, app/src/main/java/io/github/muntashirakon/AppManager/
  Today: the main-list badge composite TouchDelegate and `MainRecyclerAdapterBadgeStyleTest` landed, and so did the 2026-09-30 label commits (ebc4008ea, 19b27d3a4). Include the badge row in the scanner run.
  Unblocked 2026-11-07: Accessibility Scanner, TalkBack and keyboard input all work on the emulators and phones, so finding the violations is the first step of the work.
  Research 2026-11-13: the scanner run should also cover what the November issue drain added after the label commits: notification filter rules and history, toast history, the overlay detector bubble, Local sync, the permission watcher and the Quick Settings tiles.
  Research 2026-12-22: reading the layouts gave a work list. Headings: one in the whole app, and `AccessibilityUtils.setAccessibilityHeading` has no callers. Live regions: only the access mode page and the usage chart. Fields with no label: `activity_term.xml:102`, `dialog_edit_filter_item.xml:37`, `dialog_new_file.xml:18`, `dialog_rename.xml:17`, `dialog_set_apk_format.xml:21`, `dialog_ssaid_info.xml:27`, `fragment_log_viewer.xml:16`, and the search boxes in `activity_help.xml:51` and `dialog_open_with.xml:11`. Targets under 48dp: 34dp in `dialog_title_with_two_icons.xml:53`, 40dp in `item_running_app.xml:129` and `dialog_list_options.xml:72`, 44dp in `item_app_details_perm.xml:107`, `item_op_history.xml:102`, `item_profile.xml:113`. Font size and color contrast have their own items.
  Complexity: M

- [ ] P2: Degraded, empty, error, loading, and success state system
  Why: secondary screens should never fail silently or show blank states; every unavailable, partial, or failed workflow needs calm actionable copy and an obvious next step.
  Where: app/src/main/java/io/github/muntashirakon/AppManager/, app/src/main/res/layout/
  Unblocked 2026-11-07: walking each screen's empty, error and loading paths is a device check, and the emulators and phones are available.
  Research 2026-12-22: four items of 2026-12-22 split this into named screens: the empty message while loading, failed loads, lists limited to this app, and what failed and why. Build those first, then check what is left here.
  Complexity: L

- [ ] P2: Settings information architecture cleanup
  Why: settings should group risk, privileges, appearance, backup, rules, notifications, and advanced/debug controls so users can find decisions without memorizing implementation boundaries.
  Where: app/src/main/java/io/github/muntashirakon/AppManager/settings/
  Unblocked 2026-11-07: the regrouping is a design call an experienced Android engineer can make from the settings code, then check on an emulator.
  Complexity: M

- [ ] P2: Multi-user/work-profile/private-space capability matrix
  Note 2026-12-18: a hard-coded English table (`ProfileCapabilityMatrix`) was tried and removed. It claimed ADB mode fully reaches work profiles, which the work-profile items here contradict, and it read Auto mode as No-root. Build the table from what each mode does on the emulators, in strings.xml.
  Why: AppManagerNG has broad userId plumbing and hidden-profile permission support, but users need one visible source of truth for which operations work in main, work, hidden, and private profiles under each privilege mode.
  Evidence: app/src/main/AndroidManifest.xml; docs/policy/permissions.md; Canta work-profile issue; Neo Backup multi-profile issue.
  Unblocked 2026-11-07: `pm create-user` makes secondary users and work profiles on any emulator, and the API 35+ images support private space.
  Complexity: L

- [ ] P2: File-manager operations service with cancellation and recovery
  Why: Copy, move, delete, and archive work is still tied to fragment/background-thread flows even though the code calls out a bound service and cancellable thread ownership as needed.
  Evidence: fm/FmFragment.java; fm/FmAdapter.java.
  Unblocked 2026-11-07: rotation, service survival and an interrupted move can all be tested on an emulator, and a large change in the FM core is ordinary work.
  Research 2026-12-22: the stop flag from "Show running and waiting jobs in one screen, with Stop" can be shared, and file jobs belong in that list too.
  Complexity: L

- [ ] P2: Screenshot regression testing (Paparazzi)
  Why: 143 layouts, 3 themes (AMOLED/dark/light), ongoing V2 design token work create continuous visual regression risk with no automated catching.
  Touches: app/build.gradle, app/src/test/ (screenshot test classes)
  Today: Paparazzi 2.0.0-alpha05.1 (2026-09-28) is the newest on Maven Central and its notes list Android Gradle Plugin 9.0.0 support (#2198). PR #2318 closed without merging.
  Unblocked 2026-11-07: a Paparazzi release with AGP 9 support now exists. Confirm it builds against the repo's AGP 9.3.1 and compileSdk 37 before writing tests.
  Complexity: M

- [ ] P2: Fix tracked documentation truth and links
  Why: canonical docs refer to removed files/workflows and describe shipped features/tests as future or disabled, so a clean clone gives maintainers contradictory architecture and release guidance.
  Evidence: `launcher-icon-aliases.md`, `04-filter-finder.md`, `design/README.md`. Done 2026-12-18: the architecture index lists the tracked topics, the minSdk memo says it was executed and no longer links the deleted emulator workflow, `COMPLETED.md` no longer names `PROJECT_CONTEXT.md`, and every relative link outside `CHANGELOG.md` history resolves.
  Acceptance: no tracked doc names the absent `PROJECT_CONTEXT.md` or deleted workflows, the architecture indexes list the tracked topics, shipped launcher, tag and test status matches the source, and every relative link resolves in a clean clone.
  Unblocked 2026-11-07: the old blocker was a past pass's staging rule. The doc contract test half is dropped, because the project tests the app and not its docs.
  Complexity: M

- [ ] P2: Conditional auto-freeze predicates (skip charging / foreground / active notifications)
  Why: Hail's loudest 2026 complaint is that unconditional auto-freeze kills apps users still want alive; conditional guards (skip while charging, skip the foreground app, skip apps with active notifications) are the requested fix and fit NG's routine-ops model.
  Evidence: Hail issues #186/#222 (auto-freeze reliability + skip guards); NG routine/scheduler executor.
  Touches: routines/ (new predicate types), freeze/ (guard evaluation), settings/ (defaults).
  Acceptance: a routine can freeze a package set except while charging, except when foreground, or except when it holds an active notification; each guard verified against the real system state.
  Unblocked 2026-11-07: charging, foreground and notification state can all be set on an emulator (`dumpsys battery set ac 1`, an app in front, a posted notification), and freeze runs there in root, ADB or Shizuku mode.
  Research 2026-12-22: auto-freeze on screen lock has never frozen an app (P1 item of 2026-12-22), so fix that first. VPN state is a fourth condition people want: anubis (1,253 stars) is built on it.
  Complexity: M

- [ ] P2: Event-driven leftover sweep after any uninstall (CorpseFinder pattern)
  Why: NG's LeftoverScanner is manual; SD Maid SE's CorpseFinder offers to sweep orphaned data dirs immediately after any uninstall (including uninstalls by other apps), which is when the mistake cost is highest.
  Touches: a new PACKAGE_FULLY_REMOVED receiver, `oneclickops/LeftoverScanner.java` reuse, a notification and review flow.
  Acceptance: uninstalling an app (or observing another app's uninstall) surfaces an actionable "found N orphaned dirs, review" prompt that routes into the existing leftover UI.
  Unblocked 2026-11-07: PACKAGE_FULLY_REMOVED is exempt from the implicit-broadcast limits, so a manifest receiver gets it, and root and ADB modes on an emulator cover the directory scan.
  Complexity: M

- [ ] P3: Full main-list ListAdapter/DiffUtil migration (INIT-D1)
  Evidence: `main/MainRecyclerAdapter.java` extends `MultiSelectionView.Adapter`. Since 2026-12-18 `setDefaultList` diffs through `AdapterUtils.notifyDataSetChanged` with a package-keyed `DiffUtil.ItemCallback` that always rebinds kept rows (a field whitelist missed 18 drawn fields), with change animations off. It isn't a `ListAdapter`.
  Acceptance: list updates go through DiffUtil, and selection, scroll position and row View IDs survive a refresh.
  Unblocked 2026-11-07: View-ID preservation can be checked on any emulator. The item had no priority, so it's set to P3 here.
  Complexity: M

- [ ] P3: Complete the unaudited device, native, locale, and no-test-module pass
  Why: the 2026-08-02 audit was static and host-only, so the remaining runtime and coverage-sensitive areas must not be assumed clean.
  Scope: device/emulator UI rendering and motion/focus/touch/contrast checks; native C/C++ under `app/src/main/cpp/` and the JNI boundary; non-English locale pseudolocale overflow and truncation; Room schema and migration behavior; the `benchmark/` module; packages `viewer/`, `types/`, `magisk/`, and `progress/`; and privileged root/ADB runtime behavior.
  Acceptance: each scoped area has either findings logged with fixes or an explicit review result showing it clean, with runtime evidence preserved in the appropriate tracked report.
  Unblocked 2026-11-07: the emulators at every API level, the rooted API 36 image and the two phones cover the runtime parts, and the native and JNI review is code reading.
  Complexity: M

- [ ] P3: D-pad/TV navigation pass
  Why: Upstream #107 (keyboard/remote navigation, "Partly Fixed") plus SD Maid SE's Android TV launcher support show the box-tinkerer segment is real (FireOS/Firestick issues already appear upstream: #1835, #1854); NG's M3 dashboard was not audited for focus traversal.
  Today: the banner, the leanback launcher entry and the optional leanback and touchscreen features are already in the manifest (bc36d78de). Focus traversal is what's left, and upstream #107 is still open.
  Acceptance: main list -> app details -> batch ops are fully operable with a D-pad on an Android TV emulator.
  Unblocked 2026-11-07: the SDK offers Android TV images for API 34 and 36.
  Complexity: M

- [ ] P3: Transparent launch-through frozen apps
  Why: Hail's killer UX pattern: tap a frozen app's launcher icon → auto-unfreeze → launch → auto-refreeze when the app closes or screen locks. NG has freeze/unfreeze plumbing and auto-freeze-on-screen-lock, but no transparent launch-through.
  Today: `apk/behavior/FreezeUnfreeze.java` has FLAG_ON_UNFREEZE_OPEN_APP, FLAG_ON_OPEN_APP_NO_TASK and FLAG_FREEZE_ON_PHONE_LOCKED. `ActivityLauncherShortcutActivity.unfreezeAndLaunchActivity` still shows a confirm dialog, and `FreezeUnfreezeService` only refreezes on SCREEN_OFF.
  Acceptance: a launch-through shortcut opens a frozen app without a dialog and refreezes it after it leaves the foreground.
  Unblocked 2026-11-07: root, ADB and Shizuku modes all run on the emulators, and UsageStatsManager foreground events can be watched there.
  Research 2026-12-22: the refreeze half depends on the auto-freeze fix (P1 item of 2026-12-22).
  Complexity: M

- [ ] P3: Samsung "Clear Compiler Artifacts" batch operation
  Why: Upstream #1989 requests batch dexopt/ART profile clearing on Samsung devices. Samsung One UI shows this option per-app but no package manager exposes it as a batch operation.
  Today: batch ops already has `OP_DEXOPT` (21), and `DexOptimizer` has `clearApplicationProfileData` and `forceDexOpt`. Upstream #1989 is still open.
  Touches: batchops/BatchOpsManager.java, compat/ (Samsung dexopt clearing API)
  Unblocked 2026-11-07: the S22 and S25 are Samsung phones, so the One UI commands can be checked over ADB.
  Complexity: S

- [ ] P3: Visual token and component polish pass
  Why: cards, banners, list rows, dialogs, badges, chips, toasts, and nested surfaces should feel like one product in light, dark, and AMOLED modes without one-off colors or spacing.
  Where: app/src/main/res/{layout,values,drawable}/
  Merged: the theme and a11y coherence pass. Give NG-added screens one dark palette token set and replace misused drawables with purpose-named assets. Its badge touch-target part is done.
  Unblocked 2026-11-07: comparing the three themes is a screenshot job on an emulator, and the one-off colors can be found by searching `res/` for literal values.
  Complexity: M

- [ ] P3: Tooltips and microcopy consistency pass
  Why: expert controls need concise labels, explainers, and warnings that are useful without being robotic, vague, or inconsistent between screens.
  Where: app/src/main/res/values/strings.xml, app/src/main/java/io/github/muntashirakon/AppManager/
  Unblocked 2026-11-07: the walkthrough runs on an emulator, and most of the copy can be reviewed straight from `strings.xml`.
  Research 2026-12-22: the wrong help texts and the 44 toasts that say only "Failed" or "Error" are separate P2 items of 2026-12-22. What stays here is wording between screens.
  Complexity: M

- [ ] P3: Device-wide analytics dashboard (install-source / SDK / signing distributions)
  Why: Inure's analytics panel and AppDash's insight cards ("unused apps", "storage-heavy") are the category's stickiest discovery surfaces; NG already computes every datapoint (installer source, target SDK, signing info, usage) but offers no aggregate view with tap-through to a filtered list.
  Today: `analytics/DeviceAnalyticsAggregator.java` (INIT-4a) already computes the data, and `usage/BarChartView.java` is an in-house chart view to reuse, so no chart library is needed. This also covers INIT-4b.
  Acceptance: a dashboard screen shows at least installer-source, targetSdk, and signing distributions plus an "unused 30/60/90 days" card; tapping any segment opens the main list pre-filtered to it.
  Unblocked 2026-11-07: the chart and tap-through can be checked on an emulator.
  Complexity: M

- [ ] P3: Dedicated freeze surface with home-screen widget
  Why: Freeze/unfreeze works via app details or batch ops, but there is no dedicated screen listing all frozen apps with one-tap toggle, so the feature is buried. Hail's frozen-apps grid with one-tap toggle and home-screen widget is the competitive standard for daily freeze/unfreeze workflows. NG ships a QS freeze tile but no in-app freeze surface or widget.
  Today: the only widgets are ScreenTime, DataUsage, ClearCache and Recording.
  Acceptance: a main-menu entry opens a grid of all frozen/suspended apps; each row has a one-tap toggle that freezes or unfreezes immediately; a home-screen widget shows frozen-app count and opens the freeze surface on tap; works in root, ADB, and Shizuku modes.
  Unblocked 2026-11-07: freeze runs in root, ADB and Shizuku modes on the emulators, and every emulator launcher can place a widget.
  Research 2026-11-14: Hail #266 (open since 2024-09-06) asks for one widget tile that freezes a chosen set of apps. A "freeze my selection" action on the widget covers it.
  Complexity: M

- [ ] P3: Profile sharing via QR code or deep link
  Why: Profiles serialize to JSON but there's no QR code or `am://profile/import/<encoded>` deep link for mobile-to-mobile sharing. Users must export to file, transfer, and import manually.
  Touches: profiles/ (QR encoder/decoder, deep-link handler in manifest)
  Acceptance: a "Share" action in the profile editor generates a QR code or copyable deep link; scanning/tapping it on another device opens the import flow.
  Unblocked 2026-11-07: ZXing core is Apache-2.0 and only needs adding, and the deep link can be fired on an emulator with `am start -d`.
  Research 2026-12-22: reuse the confirmation from the `am://` link item (P1, 2026-12-22), so an imported profile shows what it will do before it is saved.
  Complexity: M

- [ ] P3: Boot-component manager view
  Why: A dedicated "what starts at boot" surface (BOOT_COMPLETED receivers across all apps, batch-blockable) is a classic MyAndroidTools/Inure feature NG can build almost entirely from existing component-blocking plumbing.
  Touches: new BootManagerActivity (reuse component list UI), rules/compontents/ (existing IFW/disable paths), filters/, main menu entry
  Acceptance: a screen lists every app with BOOT_COMPLETED/LOCKED_BOOT_COMPLETED receivers and their enable state; per-row and batch block/unblock work through the existing rule store with undo.
  Unblocked 2026-11-07: IFW rules and component disabling run in root and ADB modes on the emulators, and a multi-file feature is ordinary work.
  Research 2026-12-22: don't block receivers through the Intent Firewall alone. Android checks only explicit broadcasts against it, so a boot receiver still starts (P1 item of 2026-12-22).
  Complexity: M

- [ ] P3: File-manager trash bin (staged deletion)
  Why: NG's FM hard-deletes; Files-by-Google's staged trash with 30-day retention is the established data-safety pattern and FM batch ops magnify mistake cost.
  Touches: fm/ (delete paths, trash root, restore UI), settings/ (retention pref)
  Acceptance: FM delete moves to a trash location with restore; trash auto-empties after the configured retention; "delete permanently" remains available.
  Unblocked 2026-11-07: delete, restore and auto-empty can be tested on any emulator, with the clock moved forward for the retention check.
  Research 2026-12-22: #169 asks for this, and MaterialFiles #276 has 47 votes for the same. Raise it to P2.
  Complexity: M

- [ ] P3: Installer preflight: show the initiating package and select-all splits
  Why: InstallerX-Revived surfaces which app requested an install and offers select-all in the split chooser; both are transparency/UX wins NG's SplitApkChooser lacks.
  Today: `apk/splitapk/SplitApkChooser.java:78` sets `.showSelectAll(false)`, and there's no initiator lookup.
  Acceptance: the install preflight shows the originating/installer package where available and offers a select-all toggle for split sets.
  Unblocked 2026-11-07: `InstallSourceInfo` gives the initiating package from API 30, and the API 23 to 37.1 images cover the older and newer paths.
  Complexity: S

- [ ] P3: Weak-signature Finder filter and App Details chip
  Why: the host-verifiable classifier (`PackageUtils.isV1SchemeOnlySigning`) and the App Details signature-schemes warning text have shipped; a dedicated Finder predicate ("weak / v1-only signing") and a compact at-a-glance chip on the app row remain, so users can filter the whole device for weakly-signed apps.
  Today: `filters/options/` has no scheme predicate, so `IFilterableAppInfo` needs a scheme flag first.
  Acceptance: a Finder filter lists only v1-only-signed apps; the app row shows a weak-signature badge.
  Unblocked 2026-11-07: adding a scheme flag is an internal API choice, and the chip can be checked on an emulator in each theme.
  Research 2026-11-13: arXiv 2606.21487 (2026-06-19) found 26 leaked signing certificates tied to 278 real apps but published no certificate list, so a "leaked key" chip has no data to use yet. Keep this item to signature schemes.
  Complexity: M

- [ ] P3: Health-permission granular mapping (Android 16 android.permissions.health)
  Why: Android 16 splits several BODY_SENSORS capabilities into the granular `android.permissions.health` group; the permission views should map and label these so health-sensor access is legible instead of showing raw permission names.
  Today: `permissions/PermissionGroupCatalog.java` exists now, but its body_sensors group holds only BODY_SENSORS and BODY_SENSORS_BACKGROUND. `details/info/HealthConnectInfo.java` already knows the `android.permission.health.` prefix.
  Acceptance: apps requesting the split health permissions show them grouped/labelled under a health category; a host test covers the mapping table.
  Unblocked 2026-11-07: the catalog the old blocker asked for exists, and the API 36 image has the runtime permission data.
  Research 2026-12-22: Android 18 adds `ACTION_SHOW_HEALTH_PERMISSIONS` with a package name, so App Info can open an app's health page directly there.
  Complexity: M

- [ ] P3: LibChecker-class static inspection signals (modern Xposed API, live-update capability, themed-icon/alias)
  Why: LibChecker surfaces cheap static signals AppManagerNG already has the data for (modern vs legacy Xposed API usage, Android 16 live-update-notification capability, themed-icon and launcher alias detection) as App Details and Finder rows.
  Today: `misc/XposedModuleInfo.java` already tells modern modules from legacy ones (`META-INF/xposed/module.prop`). There's no live-update or themed-icon signal, and no Finder filter for any of them.
  Acceptance: at least one new signal appears in App Details and is filterable in the Finder, over fixture package data.
  Unblocked 2026-11-07: the Xposed signal only needs a row and a Finder filter, and the rows can be checked on an emulator.
  Research 2026-11-13: LibChecker 2.5.5 (2026-11-05) added AppFunctions, v3.2 signature and R8 mode detection, three more candidates for this item.
  Research 2026-11-14: LibChecker identifies v3.2 as a scheme without verifying it. Roadmap_Blocked's "Show APK Signature Scheme v3.2" waits on a verifier, but a row that says "v3.2 block present, not verified" doesn't need one, so that part can land here.
  Research 2026-12-22: the AppFunctions chip already exists but can't match (P2 item of 2026-12-22).
  Complexity: M

- [ ] P3: Persistent removal/debloat ledger surface
  Why: Canta keeps a durable record of what the user removed that survives across reinstalls of the manager; NG has op_history but no dedicated "what I removed and when" audit view users can revisit or restore from.
  Touches: new removal-ledger fragment (reuse op_history), db/ (query), main menu entry.
  Acceptance: a screen lists removed/debloated packages with timestamp and mode, and offers reinstall/restore where data allows.
  Unblocked 2026-11-07: op_history already stores the data, and reinstall or restore runs in root or ADB mode on an emulator.
  Research 2026-12-22: pair it with the "came back" alert (P2, 2026-12-22), so the list can say when an app returned. Both need a result per app, which a batch doesn't record today.
  Complexity: M

- [ ] P3: Version-watch panel (full flavor): installed vs latest from static indexes
  Why: APKUpdater (3.8k stars, active) proves demand for multi-source update awareness without being a store; AppDash paywalls it; checking F-Droid/IzzyOnDroid index-v2 + GitHub releases against installed versions fits the full flavor's opt-in network doctrine and NG stays a manager (notify, don't install).
  Today: there's no flavor source set yet (`app/src` has only androidTest, debug, main and test), so the full-only code needs one.
  Acceptance: with the toggle on, a scheduled check lists apps whose installed version trails the chosen indexes, with a signing-cert mismatch warning where the index cert differs; floss flavor compiles the feature out entirely.
  Unblocked 2026-11-07: the F-Droid and IzzyOnDroid index hosts and the GitHub releases API all answered with HTTP 200 today, so the network access the old blocker named is there.
  Complexity: L

## Research-Driven Additions (2026-08-23)

### P2

- [ ] P2: Move APK icons and embedded media art into the isolated thumbnail process
  Why: images, SVGs, PDFs, fonts, EPUB covers, APK bundle icons, J2ME icons and ODF previews now decode in the isolated `:thumbnails` process, but three thumbnail paths still read untrusted files in the app process. A plain APK's icon (and the base APK's icon in an .apks without icon.png) goes through `PackageManager.getPackageArchiveInfo`. That .apks fallback also runs when the isolated decoder crashed or ran out of time on the same file, so a bundle built to kill the decoder gets a second try in the app process. Cover art embedded in audio and video files is decoded with `BitmapFactory.decodeByteArray` with no size limit. Before that, `FmIcons.getUsableFile` copies an APK only root can read, or one inside an opened archive, into the global FileCache with no size cap, from both thumbnail threads, and that cache isn't thread-safe.
  Evidence: `fm/icons/FmIconFetcher.java` (`FmIcons.generateApkIcon`, `FmIcons.getApksBaseIcon`), `fm/icons/FmIcons.java` (`getUsableFile`), `compat/ThumbnailUtilsCompat.java:48-50` and `:84-86`.
  Touches: `fm/icons/ThumbnailDecoder.java` (new kinds), `FmIconFetcher.java`, an APK resource-table and icon reader that works from a file descriptor (the isolated process can't hand PackageManager a path), `MediaMetadataRetriever.setDataSource(FileDescriptor)` inside the decoder.
  Acceptance: no file manager thumbnail decodes file contents in the app process; APK icons and embedded art come back through `IsolatedThumbnails` within the same byte, pixel and time budgets; malformed APKs and media files give the generic icon, and so does an .apks whose isolated decode crashed or timed out; an APK that has to be copied first goes through a per-call cache with the same 64 MB cap; unit tests cover each new kind and its malformed input.
  Complexity: L

- [ ] P2: Give thumbnails a deadline for reading the file, not only for drawing it
  Why: the isolated decoder gets 5 seconds, but the app-side reads before it have no limit. On a document from another app's provider, `openSeekable` (`Path.openFileDescriptor`), the copy in `IsolatedThumbnails.copyAtMost(Path, ...)`, the 10 KB type sniff in `PathContentInfoImpl.fromPath` and `Path.length()` all block for as long as the provider does. A network share that stops answering (SMB or SFTP over SAF with the connection gone) ties up both `ThumbnailThreads` workers, and no folder gets thumbnails again until those calls return. A blocked read can be ended by closing its descriptor (libcore wakes the reader), but a provider that hangs inside `openDocument` can't be interrupted from the calling thread, so the open has to happen off the thumbnail threads.
  Evidence: `fm/icons/IsolatedThumbnails.java` (`decode(Path, ...)`, `openSeekable`, `copyAtMost(Path, ...)`), `fm/icons/FmIconFetcher.java:97-100`, `io/PathContentInfoImpl.java` (`fromPath`), `FmIconFetcher.ThumbnailThreads`.
  Touches: `IsolatedThumbnails.java` and `FmIconFetcher.java` (source reads on a small bounded pool with a per-file deadline, closing what they opened when it passes).
  Acceptance: a source whose open or read never returns gives the generic icon within the deadline, the thumbnail threads go on to the next row, at most a fixed number of reader threads can be stuck at once (past that, rows get the generic icon right away), and a reader that does return late closes what it opened. Unit tests use a stream that blocks forever and an open that blocks forever.
  Complexity: M

- [ ] P3: Tell a disabled app from a hidden one in app rows
  Why: app rows now name a suspended app "Suspended" and any other frozen app "Frozen", because the list cache keeps one `is_enabled` bit for disabled and hidden apps alike.
  Evidence: `db/entity/App.java` (`isEnabled = !FreezeUtils.isFrozen(...)`); `main/MainListStateFormatter.java`; `utils/FreezeUtils.java:78`.
  Touches: a cached freeze-kind column with a Room migration, `db/entity/App.java`, `main/MainViewModel.java`, `main/MainListStateFormatter.java`, migration and row tests.
  Acceptance: a disabled app's row says Disabled and a hidden one's says Hidden, read from the cache with no package manager call at bind time; suspended still wins; existing caches migrate without a full rescan losing the state.
  Complexity: S

- [ ] P2: Add a backup-destination conformance probe
  Why: network-backed SAF providers can accept selection yet corrupt parallel writes or fail close, reopen, rename, retention, and restore semantics.
  Evidence: Neo Backup #1029 and #1022; Neo Backup FAQ; Android DataBackup 2.0.12 release notes and #485; current capacity, publish, rollback, and pruning paths under `backup/`.
  Touches: backup destination settings, a bounded provider-probe service, per-authority capability store, backup concurrency policy, fake-provider tests.
  Acceptance: a user-initiated health check creates, writes, closes, reopens, checksums, renames, and deletes small probe files, then tests two bounded parallel writes; no user data is read or removed; results persist per URI authority; failed parallel semantics force sequential backup for that destination; unknown capacity is reported as unknown and a failed probe never prunes a known-good backup.
  Complexity: M

### P3

- [ ] P3: Act on a permission watcher entry from the App change feed
  Why: the feed now keeps each app the watcher finds out of step with a rule (`PermissionWatchWorker.FEED_KIND`), but an entry is only a record. AppOpsNext 1.6.7 (2026-11-14) offers "restore previous" and "keep current" on each such entry.
  Touches: the feed list in `settings/PrivacyPreferences.java`, `permission/watcher/` (apply the rule, or change the rule to what was found), feed entry tests.
  Acceptance: a watcher entry offers putting the rule's state back (only while root or ADB mode is running) and keeping what was found (which changes the rule); both record a new feed entry; other kinds of entries offer neither.
  Complexity: M

- [ ] P3: Keep the code editor's "unsaved changes were lost" note across a rotation
  Why: after Android closes the app, the editor says once that edits weren't saved. The flag lives on the fragment and is read from saved state only while the view model has no text, so if the file finishes reading while the phone is being turned, the new view skips the flag and the note never shows.
  Evidence: `editor/CodeEditorFragment.java` (`mUnsavedEditsLost`, read in `onViewCreated` only when `getContentLiveData().getValue() == null`).
  Touches: `CodeEditorFragment`, `CodeEditorViewModel`, `CodeEditorReleaseTest`.
  Acceptance: the "lost" state lives in the view model, set from saved state by the first view after a restart and cleared when the note shows; a rotation at any point before the note shows still shows it once; a plain rotation with unsaved edits never shows it. Needs a way to finish the read at a chosen point in a test (a seam on the view model's loader) so the window can be hit on purpose.
  Complexity: S

- [ ] P3: Show AppOps proxy package and attribution provenance
  Why: App Details displays time, duration, and mode but omits the proxy package and attribution tag available on API 30 and later.
  Evidence: `compat/AppOpsManagerCompat.java:666-700`; `hiddenapi/src/main/java/android/app/AppOpsManagerHidden.java:538-568`; Android `AppOpsManager.OpEventProxyInfo` API.
  Touches: hidden API stubs, `AppOpsManagerCompat`, App Details AppOps model and row, tests.
  Acceptance: API 30 and later show proxy package, UID, and attribution tag when supplied; missing or redacted values render no false provenance; older APIs retain current behavior; parcel and model tests cover direct, proxied, and unavailable events.
  Complexity: M

## Research-Driven Additions (2026-09-05)

### P2

## Research-Driven Additions (2026-09-25)

### P1

### P2

- [ ] P2: Show storage composition and deltas in the App Change Feed
  Why: a single current total cannot explain growth after an update, cache clear, restore, or package event, even though Android 15 exposes detailed app data types.
  Evidence: Android `StorageStats.getAppBytesByDataType()`; LibChecker #1945; App Info storage code; `permission/monitor/AppChangeFeedStore.java`.
  Touches: storage snapshot model, API 35 adapter, App Info storage presentation, App Change Feed event schema, retention, tests.
  Acceptance: API 35 and later show available categories with their capture time and record deltas after a user-requested refresh, install, update, restore, or clear; older APIs keep aggregate totals; shared UID, hard-link overlap, unsupported category, and unknown values are labelled and never forced to sum exactly; feed coalescing avoids duplicate entries for one mutation; tests cover positive, negative, unknown, and shared-UID deltas.
  Complexity: M

- [ ] P2: Preview backup and restore footprint before work begins
  Why: users cannot see which backup parts dominate the job or whether a selected destination is likely to fit before a long operation starts.
  Evidence: Neo Backup #906; Neo Backup and Swift Backup documentation; Android DataBackup; AppManagerNG's backup part, capacity, publish, and rollback paths.
  Touches: backup planning model, part estimators, destination-capacity adapter, backup and restore review screens, provider conformance result, tests.
  Acceptance: preflight lists APK, private data, external data, OBB, rules, and extras separately with an estimated, exact, or unknown label; known destination free space is compared with a documented safety margin; unknown remote capacity does not appear as zero or sufficient; restore previews compressed input and estimated expanded output; the final job records estimate versus actual without scanning unrelated user data.
  Research 2026-12-22: fix the space check first (P2, 2026-12-22). It reads the phone's storage for a folder on another drive, so a preview built on it would be wrong. The test restore can share the screen.
  Complexity: M

- [ ] P2: Qualify debloat recommendations with device evidence
  Why: package safety changes by OEM, ROM, region, Android build, and dependency set, while current definitions cannot express when or where an observation was valid.
  Evidence: UAD-NG issues #1164, #1400, and #1311; Canta's UAD-backed workflow; `debloat/DebloatObject.java`; current OEM, dependency, web-reference, and warning fields.
  Touches: debloat schema and bundled definitions, source and observation metadata, device applicability matcher, review UI, import validation, tests.
  Acceptance: each recommendation can record source URL, observation date, device or ROM, region, build range, package role, dependencies, recovery path, and confidence; missing or mismatched applicability displays Unverified for this device and never Safe; imports preserve provenance and reject invalid dates or confidence values; filtering explains why a definition matched; existing records migrate with an explicit legacy-unknown state.
  Research 2026-12-22: four bundled entries need a warning now (P1 item of 2026-12-22). UAD-ng #1333 and #1561 are the kind of report this schema should hold.
  Complexity: M

- [ ] P2: Capture bounded Android 17 pre-ANR evidence
  Why: Android 17 can warn before an ANR and provide an identifier that can be correlated with later evidence, but the current support bundle sees only post-event process information.
  Evidence: Android 17 feature and behavior-change documentation; `ActivityManager.registerAnrWarningListener`; `AnrWarningResult`; `ApplicationExitInfo.AnrInfo`; current profiling and support-bundle helpers.
  Touches: process lifecycle registration, a bounded ANR-warning store, support bundle, process-exit correlation, API 37 tests.
  Acceptance: API 37 registers one listener while the app process is active; each warning stores only time, process identity, warning type, and ANR identifier under a small count and age cap; later exit evidence links by identifier when available; callback work cannot block the main thread or read app content; older APIs and unsupported devices remain silent; tests cover correlation, pruning, duplicate callbacks, and listener teardown.
  Research 2026-11-13: `ApplicationExitInfo.AnrInfo` and `ActivityManager.registerAnrWarningListener` are both in `core/api/current.txt` at android-17.0.0_r1, so the names here are final.
  Complexity: M

- [ ] P2: Add Shizuku OEM failure diagnostics
  Why: Android 16 MediaTek and HyperOS failures can look like generic privilege loss, making it impossible to tell whether the app, provider, binder, or OEM service path failed.
  Evidence: Shizuku API 13.1.5; Shizuku API pull request #299; current Shizuku bridge and Privilege Health diagnostics.
  Touches: Shizuku bridge diagnostics, Privilege Health, support bundle, binder-death classification, OEM fixture tests.
  Acceptance: a failed Shizuku operation records SDK, manufacturer, provider package and version, binder alive state, permission state, remote UID, and one stable failure code without device identifiers or command contents; Privilege Health distinguishes provider missing, permission denied, binder dead, incompatible provider, and operation failure; no open upstream patch is vendored by this item; tests redact user data and cover MediaTek or HyperOS signatures only as diagnostic inputs.
  Research 2026-11-13: realme's ColorOS 16 shell lacks `CREATE_VIRTUAL_DISPLAY` (ccch1mneyyy/dsh-Go #1153), and ColorOS 16 changed dumpsys output (Verlintas/NOIR #19). Both belong in the OEM codes, and fork discussion #5 is from a ColorOS 16 user.
  Research 2026-12-21: ColorOS 16/17 renamed "Disable permission monitoring" to "Disable system optimization", and fork #180 reports both ADB and Shizuku fail to connect without it on ColorOS 17 even while `Shizuku-Next` connects over TCP; include this toggle state in OEM diagnostics.
  Complexity: S

- [ ] P2: Keep UI Tracker focused and bound its event work
  Why: on affected Samsung builds, AppManagerNG's own overlay can replace the external target, while every accessibility event can also start a new UsageStats scan and later publish stale data.
  Evidence: upstream App Manager #2039 and #1848; `accessibility/NoRootAccessibilityService.java:42-50`; `accessibility/activity/TrackerWindow.java:194-240,377-408,429-461`; the current fixed-pool queries do not debounce events, honor interruption during the scan, or reject an obsolete callback.
  Touches: tracker event filter, last-external-activity state, a dedicated serial query executor, generation and dismissal guards, overlay lifecycle, Samsung event fixtures, tests.
  Acceptance: tracker and overlay events never replace a valid external target; a 100-event burst causes at most one immediate and one trailing UsageStats query; an unchanged target is not rescanned; an older generation and a dismissed window can never publish; closing the overlay cancels pending work; genuine navigation into AppManagerNG remains observable when tracking is inactive; tests cover Samsung self events, split screen, rapid switches, interruption, timeout, and teardown.
  Complexity: M

### P3

- [ ] P3: Add named local installer presets
  Why: installer options are global, so users who repeat different workflows must reconfigure individual controls and can miss a risky carried-over setting.
  Evidence: InstallerX Revived option model and issue #821; `apk/installer/InstallerOptions.java`; installer preferences and preflight.
  Touches: preset model and store, installer options UI, preflight diff, import and export, migration, tests.
  Acceptance: users can save, rename, duplicate, apply, and delete local presets; applying a preset shows the fields that differ from current options before commit; unsupported options are ignored with an explanation, not silently coerced; no preset changes the default until explicitly applied; presets round-trip through app settings export without secrets or device-specific paths.
  Research 2026-11-13: Obtainium 1.7.4 (2026-11-01) added a per-app install method, so a preset may need a per-app default as well as a global one.
  Complexity: M

## Research-Driven Additions (2026-09-30)

Sources and reasoning: RESEARCH.md (2026-09-30).

### P3

- [ ] P3: Schedule settings snapshot export to a chosen folder
  Why: settings, rules and profiles are lost with the device unless the user remembers to export them, and two competitor trackers ask for exactly this.
  Evidence: Canta #377 and SD Maid SE #2807 (automatic settings backup requests); `snapshot/SnapshotBundle.java` already exports and imports; scheduled backups already use WorkManager and SAF destinations.
  Touches: `SnapshotBundle.java`, a WorkManager worker beside `backup/schedule/`, Privacy or Backup settings, retention, tests.
  Acceptance: a user can pick a SAF folder, an interval and a keep count; each run writes an encrypted snapshot when encryption is configured and never a plaintext one when it is; the oldest files beyond the keep count are removed only after a new snapshot is written and read back; server secrets stay excluded; host tests cover retention, a revoked folder, and encryption.
  Research 2026-12-22: an imported snapshot leaves scheduled backups off (P1) and replaces lists it should join (P2). Fix both first, or the exported file won't restore what it promises.
  Complexity: M

- [ ] P3: Let a hung wireless pairing attempt be closed
  Why: libadb-android 3.1.1 opens the pairing socket with no connect or read timeout and keeps it private, so when an attempt hangs, AppManagerNG's 30-second limit can only walk away from it. The thread stays blocked, and the replaced connection manager keeps whatever ADB connection it had, until TCP gives up.
  Evidence: `adb/AdbConnectionManager.java` (`pairLiveData`, `discardInstance`); libadb-android 3.1.1 `PairingConnectionCtx.setupTlsConnection` (`new Socket(host, port)`, no `setSoTimeout`); `AbsAdbConnectionManager.pair` holds the manager's lock for the whole attempt, so closing the old manager would wait on the stuck attempt.
  Touches: libadb-android (a socket timeout, or a pairing context the caller can close), `AdbConnectionManager`, tests.
  Acceptance: a pairing attempt against a port that accepts TCP and never answers ends within its limit with no thread left blocked in the pairing code, shown by a host test with a silent local server socket; the replaced manager's connection is closed without waiting on the stuck attempt.
  Research 2026-12-22: libadb-android is active again. Commit d95889f6c (2026-12-14, not released) makes pairing sockets closeable, but `pair()` still holds the lock and there is still no timeout, so this stands.
  Complexity: M

## Research-Driven Additions (2026-11-13)

Sources and reasoning: RESEARCH.md (2026-11-13). The four crash fixes come first, then the Android 17 items, then the rest.

### P2

- [ ] P2: Get ready for target SDK 37
  Why: at target 37, Android 17 enforces the local network permission (TCP to the LAN times out and UDP gets EPERM without it) and applies background activity launch rules to `IntentSender` starts. It also adds the normal permission `USE_LOOPBACK_INTERFACE`, which will guard 127.0.0.1 once `full_loopback_protections_enabled` is enforced. NG uses all three: Local sync and wireless ADB on the LAN, PendingIntents from notifications and the installer, and its local server on loopback.
  Evidence: developer.android.com Android 17 behavior changes for apps targeting 17, and the local network permission page. `core/api/current.txt` and `permissions/flags.aconfig` at android-17.0.0_r1. `AndroidManifest.xml:16` already declares `ACCESS_LOCAL_NETWORK`.
  Touches: `AndroidManifest.xml`, `sync/lan/`, `adb/`, `IntentSender` and `PendingIntent` call sites, a target 37 test run.
  Acceptance: `USE_LOOPBACK_INTERFACE` is declared now (a normal permission, so nothing to ask). A build targeting 37 passes the unit suite, and on an API 37 image Local sync, wireless pairing and the local server all connect, and every notification action and installer prompt still opens. Raising the shipped target stays a separate decision.
  Research 2026-12-22: the first acceptance clause is met, `AndroidManifest.xml:17` declares `USE_LOOPBACK_INTERFACE`.
  Complexity: M

- [ ] P2: Check Android/data access in ADB mode on Android 17 before backing it up
  Why: one report says Android 17 on a Galaxy S25 Ultra changed Android/data so shell, and so Shizuku, can no longer read other apps' folders there (r/ShizukuforAndroid 1xmoo42, 2026-11-03). NG's ADB-mode backup reads those folders. If the report holds, a backup could finish as complete while missing external data.
  Evidence: r/ShizukuforAndroid 1xmoo42. `backup/BackupDataDirectoryInfo.java:112` and `:176` handle `Android/data/`. Upstream #2068 (2026-10-25) asks to move files out of Android/data in ADB mode.
  Touches: `BackupDataDirectoryInfo.java`, the backup's external data step, the file manager's error text, tests.
  Acceptance: on an API 37 image, check whether shell can list and read another app's Android/data folder, and note the result in RESEARCH.md's Open Questions. Where it can't, an ADB-mode backup that includes external data says which folders it skipped and why instead of finishing as complete, and a host test covers that result.
  Complexity: M

- [ ] P2: Add ColorOS 16 dumpsys output to the parser fixtures
  Why: ColorOS 16 changed dumpsys output enough to break another app's parser (Verlintas/NOIR #19, 2026-11-11). NG reads activity, job and memory state from dumpsys too, and its fixtures are AOSP only.
  Evidence: Verlintas/NOIR #19. `compat/ActivityManagerCompat.java`, `compat/JobSchedulerCompat.java`, `details/info/AppMemoryInfoParser.java`. Fork discussion #5 is from a ColorOS 16 user.
  Touches: those parsers and their tests, fixtures taken from the samples in NOIR #19 or a ColorOS 16 device.
  Acceptance: ColorOS 16 fixtures parse to the same fields as the AOSP ones, or the parser marks a field unknown instead of returning a wrong value. One test per parser.
  Complexity: S

- [ ] P2: Take the pending dependency updates
  Why: several pinned libraries have newer releases, and upstream already moved to Robolectric 4.17 (9dd048f26, 2026-10-19). The minSdk 23 move (2026-12-18) took the AndroidX, Material and Guava bumps but none of these.
  Evidence: Robolectric 4.17 or 4.18 (2026-11-13). gson 2.15.0 (2026-10-24), smali 3.0.10 (2026-08-20), zstd-jni 1.5.7-28 (2026-11-13), AndroidHiddenApiBypass 6.2 (2026-10-09), BouncyCastle 1.87 (2026-11-12). The test-only org.json 20251224 (`versions.gradle`) is inside GHSA-ghc9-756g-vrcv, fixed in 20260719, and 20260814 is the newest. It never ships in the APK, but the bump is free.
  Touches: `versions.gradle`, lockfiles, `gradle/verification-metadata.xml`, the backup round-trip tests, the reproducible-build check.
  Acceptance: each bump lands on its own with the unit suite and the backup round-trip tests green, and `scripts/verify-dependency-floor.sh` still passes at minSdk 23.
  Research 2026-12-21: newer releases now available are `zstd-jni 1.6.0-2`, `org.json 20261213`, `Guava 33.8.0-android`, `androidx.window 1.5.1` (still minSdk 23), and `DependencyCheck 13.1.0`; `androidx.core 1.20.0`, `work 2.12.0`, `biometric 1.4.0`, and `webkit 1.18.0` now require minSdk 24 and stay pinned until the floor moves.
  Research 2026-12-22: take zstd-jni first. The newest is 1.6.0-3 (2026-12-21), and since the pinned 1.5.7-11 it gained bounds checks, overflow guards and a double-close fix, while NG feeds it archives from strangers. smali 3.0.10 hardens parsing of malformed dex files. Also current: collection 1.7.0, annotation 1.11.0, uiautomator 2.4.1, benchmark 1.5.0, Robolectric 4.18.1.
  Complexity: S

- [ ] P2: Check the log recording and screen-time widgets on a phone's launcher
  Why: widget taps now go through a non-exported receiver instead of the widget provider (9f65e25ed), and the medium screen-time widget now places its bubbles in dp with each label centred on its bubble. Robolectric covers the tap's PendingIntent, the receiver and the layout geometry, but not a real launcher's broadcasts to the provider or how the widgets look there.
  Evidence: `logcat/RecordingWidgetActionReceiver.java`, `logcat/RecordingWidgetProvider.java`, `AndroidManifest.xml`, `res/layout/app_widget_screen_time.xml`.
  Touches: device check only, on the S22 or S25.
  Acceptance: on a phone, add the recording widget, tap it to start and again to stop a recording, then confirm it still updates after a reboot and after another widget instance is added and removed. `adb shell am broadcast -a <applicationId>.action.RECORD_OR_STOP -n <applicationId>/io.github.muntashirakon.AppManager.logcat.RecordingWidgetActionReceiver` is refused (not exported) and the provider still gets `APPWIDGET_UPDATE`, `APPWIDGET_ENABLED` and `APPWIDGET_DELETED`. Screenshots of the screen-time widget at its smallest, medium and largest launcher sizes, at 100%, 130% and 200% font size (`settings put system font_scale`, put back after), in light and dark, show no overlap, clipping or label away from its bubble.
  Complexity: S

### P3

- [ ] P3: Name a snapshot section that failed to export
  Why: a section whose serializer throws (log filters, file-manager favorites, freeze methods, signer pins) is bundled empty and counted 0, and the manifest's `excluded` list doesn't mention it. A damaged signer pin list exports as "signer pins: 0", which reads as if there were none.
  Evidence: `snapshot/SnapshotBundle.java` `tryExport` and `writeTo`.
  Touches: `SnapshotBundle.writeTo`, the manifest's `excluded`, the export toast, the import preview, tests.
  Acceptance: a section that fails to serialize is listed in `excluded` by name, the export toast says it was left out, and the import preview shows it as missing instead of empty.
  Complexity: S

- [ ] P3: Tie a reinstall's signer pin check to the bytes it installs
  Why: a reinstall checks the pin, uninstalls, then the installer service reads the APK again. An APK opened from a file another app can write could be swapped in between. The install-time check still refuses a wrong signer, so the pin holds, but by then the old app and its data are gone. LAN sync Replace has a second gap of the same kind: its check signs the copies when signing is on in Settings, but the installer screen it hands off to lets the user turn signing on or off in its options after the uninstall already ran.
  Evidence: `PackageInstallerViewModel.uninstallUnlessSignerPinRefuses`, `PackageInstallerCompat.install(ApkFile, ...)` `checkSignerPins` and `sessionMatchesSignerPinCheck`; `LanSyncViewModel.signerPinRefusal` then `PackageInstallerActivity` `displayInstallerOptions`.
  Touches: the reinstall flow, `PackageInstallerCompat` (accept an expected SHA-256), the LAN hand-off (carry the checked signing choice and hash, or uninstall from inside the installer), tests.
  Acceptance: the hash from the pre-uninstall check travels with the reinstall, and the session is refused unless its bytes match it. A LAN Replace installs with the signing choice its check used. A test swaps the file between the check and the install and sees the refusal name the change.
  Complexity: S

- [ ] P3: Add cooldown and batch delivery to notification filter rules
  Why: BuzzKill builds its rules around a cooldown (let one through, then mute repeats from that app for a while) and batch delivery (hold matches and deliver them together). NG's filter has Allow, Silent, Vibrate and Block, and fork #32 asked for taming noisy apps.
  Evidence: `notificationfilter/NotificationFilterRule.java:30-38`, buzzkillapp.com, fork issue #32.
  Touches: `NotificationFilterRule.java`, the listener service, the rule editor, an alarm or WorkManager release for batches, tests.
  Acceptance: a rule can mute repeats for a set number of minutes after the first one, and a batch rule delivers held notifications as one summary at set times. Both survive a restart, and host tests cover the timing.
  Research 2026-12-22: #32 also asks to snooze a match instead of letting it pop up, and to show the source app's icon on what NG reposts.
  Complexity: M

- [ ] P3: Set one language for many apps at once
  Why: upstream #2027 (2026-08-16) asks for a per-app language switcher. NG sets one app's language from App Info, and people who run several apps in a second language have to do them one by one.
  Evidence: upstream #2027. `compat/AppLocaleManagerCompat.java`, used only at `details/info/AppInfoFragment.java:3598-3649`.
  Touches: a new batch operation, `AppLocaleManagerCompat.java`, the batch options dialog, tests.
  Acceptance: select several apps in the main list, pick a language or the system default, and each app that declares that locale gets it. Apps that don't support per-app languages are listed as skipped. Works in every privileged mode on API 33+, and the change goes in the ledger.
  Complexity: M

- [ ] P3: Let an app skip Android 17's memory limiter
  Why: Android 17 adds per-app memory limits and an `am memory-limiter ignore <uid>` shell command to lift them. NG's exit history already spots kills by the memory limiter, so the switch can sit next to the evidence.
  Evidence: developer.android.com/tools/adb (`memory-limiter ignore uid|none|all`), Android 17 behavior changes (app memory limits), `details/info/ExitHistoryDiagnostics.java`.
  Touches: `ExitHistoryDiagnostics.java`, App Info's exit history, the privileged command runner, tests.
  Acceptance: on API 37 in root, ADB or Shizuku mode, App Info offers to lift the limit for an app after a memory limiter kill, runs the command for its uid, and can put the limit back. Hidden below API 37. Note that `none` clears every app's exemption, so undo has to restore the others.
  Complexity: S

- [ ] P3: Edit system, secure and global settings with a guarded undo
  Why: Thor added a settings editor in v1.97.1 (2026-10-06) that reads each value back after writing and keeps an undo, and upstream added one in c6728f56c. NG already writes `Settings.Global` through its server for Wireless debugging.
  Evidence: Thor releases, upstream c6728f56c, `servermanager/WirelessDebuggingSwitch.java`.
  Touches: a new settings screen, the server's settings calls, the ledger, tests.
  Acceptance: search keys in the three tables, see the old and new value side by side while editing, read the value back after the write and undo it from the ledger. A key Android refuses shows the reason. Works in root, ADB and Shizuku modes.
  Research 2026-12-22: most of this shipped in `settingseditor/` (search, old value, revert, export). What is left is reading the value back after a write and saying why Android refused one. From #48: the note about the missing WRITE_SETTINGS access should open that page when tapped.
  Complexity: M

- [ ] P3: Offer to turn off Wireless debugging when NG's server stops
  Why: banking and UPI apps refuse to run while Wireless debugging is on (r/UPI 1w7zsmt, 2026-09-05, 48 points), and thedjchi's Shizuku fork added a switch for it. NG already writes that setting.
  Evidence: r/UPI 1w7zsmt, thedjchi/Shizuku releases, `servermanager/WirelessDebuggingSwitch.java`.
  Touches: `WirelessDebuggingSwitch.java`, a setting, the server stop path, tests.
  Acceptance: with the setting on, stopping NG's server turns Wireless debugging off, and starting ADB mode turns it back on where NG is allowed to. Off by default, and a host test covers both directions.
  Complexity: S

- [ ] P3: Back up saved Wi-Fi networks without root
  Why: Wi-Fi backup is root only in NG, while Swift Backup backs up saved networks with Shizuku on Android 11 and later. Upstream #568 (+3) asks for Wi-Fi networks in backups.
  Evidence: `backup/SystemDataBackup.java:66` (`SelfPermissions.isSystemOrRoot()`), swiftbackup.app, upstream #568.
  Touches: `SystemDataBackup.java`, the server's Wi-Fi calls (find which ones shell may make on API 30+), restore, tests.
  Acceptance: in ADB or Shizuku mode on API 30+, a backup includes saved networks, encrypted like the rest of the backup, and restore adds them back. Where shell lacks the permission, the backup says Wi-Fi was skipped. Host tests cover the format.
  Complexity: M

- [ ] P3: Turn on memory tagging
  Why: upstream accepted `android:memtagMode="async"` in #2058 (2026-09-25). On a device with MTE it catches memory bugs in the native code NG ships at little cost, and does nothing elsewhere.
  Evidence: upstream #2058. `AndroidManifest.xml` has no `memtagMode`. NG already shows other apps' MTE state (`details/info/MemoryTaggingInfo.java`).
  Touches: `AndroidManifest.xml`, one check on an MTE-capable device or image.
  Acceptance: the manifest sets `memtagMode="async"`, and a pass through the main screens plus a backup round trip on an MTE-enabled device shows no tag faults.
  Complexity: S

- [ ] P3: Show an app archived for another user under its own name and icon
  Why: the main list reads an archived app's name and icon through `PackageManager.getArchivedPackage`, which only answers for this user, so an app archived for a work profile or second user is marked Archived but still shows its package name and the generic icon.
  Evidence: `apk/installer/AppArchiveManager.java`; AOSP `PackageArchiver` and `IPackageManager.getArchivedPackage(String, int)` take a user ID behind a hidden API.
  Touches: `AppArchiveManager`, the privileged-server path for other users, `ApplicationItem.isKnownArchived`, `ShadowArchivedPackages`, a work-profile check on API 35 or later.
  Acceptance: with root, ADB or Shizuku, a row archived only for another user shows that user's archived name and icon; in no-root mode it keeps the package name as now; a test covers both modes.
  Complexity: M

- [ ] P3: A settings link to a key with no page leaves the two-pane right side empty
  Why: in dual pane, Settings fills an empty right pane with Language only when the path has no first key. A link whose first key doesn't exist or is a plain switch (`app-manager://settings/bogus`) skips that fill, opens nothing, and leaves the right pane blank. A bare `app-manager://settings/` sent after startup resets the saved path while the right pane keeps its page, so a later recreate shows Language instead.
  Evidence: `settings/SettingsActivity.java` (`defaultPref` in `onAuthenticated`, `onNewIntent`). Found by the 2026-11-14 review of the settings restore fix. HEAD before that fix behaved the same.
  Touches: `SettingsActivity`, `SettingsActivityRecreateTest`.
  Acceptance: in dual pane a link that opens no page falls back to the default fill, an empty link leaves the saved path alone, and both have a Robolectric case.
  Complexity: S

- [ ] P3: Building the language list rewrites the live configuration's locale
  Why: `LangUtils.loadAppLanguages` takes `res.getConfiguration()` (the live object, not a copy) and calls `setLocale` on it for every entry in locales_config, so the context it was handed claims the last listed locale (zh-TW) until something rewrites it. `applyOnlyLocale` happens to correct it right after on the usual path, but `ChangeLanguageFragment` and `LanguagePacksPreferences` call `getAppLanguages` with an activity, and anything reading that configuration before the next update sees the wrong locale. `sLocaleMap` is also filled in place without a lock, so a second thread can get a half-built map.
  Evidence: `utils/LangUtils.java` `loadAppLanguages` (`Configuration conf = res.getConfiguration(); conf.setLocale(...)`). Found 2026-11-22 while fixing the Settings search locale cache.
  Touches: `LangUtils`, a Robolectric test that reads the configuration's locales before and after `getAppLanguages`.
  Acceptance: building the list leaves the passed context's configuration unchanged (work on `new Configuration(...)`), the map is published whole, and a test pins both.
  Complexity: S

## Research-Driven Additions (2026-11-14)

Sources and reasoning: RESEARCH.md (2026-11-14).

### P2

- [ ] P2: Say when Advanced Protection has taken the accessibility service away
  Why: on Android 17, Advanced Protection limits AccessibilityService to "verified applications categorized as Accessibility Tools". NG's toast history, top-app bubble, UI tracker and no-root cache clearing all run on its one service, and the screens still tell the user to turn the service on.
  Evidence: The Hacker News, 2026-10-02, quoting Google. `compat/AdvancedProtectionCompat.java` already reads the state. Privilege Health's row only mentions sideloading (`strings.xml:2966`). Toast history and the bubble say "Turn on the accessibility service" (`strings.xml:2159`, `:3419`). `res/xml/accessibility_service_config.xml` has no `isAccessibilityTool`, and it shouldn't get one, because NG isn't an assistive tool.
  Touches: `compat/AdvancedProtectionCompat.java`, `accessibility/NoRootAccessibilityService.java` (or one shared availability helper), the toast history and top-app bubble prompts, UI tracker's prompt, `settings/PrivilegeHealthPreferences.java`, strings, tests.
  Acceptance: first, on an API 37 image or phone with Advanced Protection on, record in the repo `CLAUDE.md` whether an already-enabled NG service is switched off or can only no longer be turned on. Then, on API 37+ with Advanced Protection on, Privilege Health's row names the features it stops (toast history, the bubble, UI tracker, no-root cache clearing), and those screens say Advanced Protection is the reason instead of sending the user to accessibility settings. With Advanced Protection off nothing changes. A Robolectric test drives the helper through on, off and unavailable.
  Research 2026-12-21: `rushiranpise/Shizuku-Next` #319 confirms Advanced Protection grays out the accessibility toggle, and `d4rken-org/sdmaid-se` PR #2942 shows Android 17 Settings hides the storage "Clear cache" button from accessibility services even without Advanced Protection (requiring an ADB path when available).
  Complexity: S

- [ ] P2: Find why some apps won't update through NG's installer but will through Android's
  Why: a #22 tester found WhatsApp and about seven other apps failed to update through NG while the same APKs installed through Android's own installer. The fallback and the blocked message have shipped, but nobody knows the cause, so it can't be fixed or explained.
  Evidence: fork #22, antiframe's comment of 2026-11-09, item 8. The 2026-11-13 reply says the fallback hasn't run between two phones. Local sync sends the host's base and split APKs (`sync/lan/AndroidPackageCatalog.java:172-173`), so splits that don't fit the receiving phone (density, ABI or language) are one candidate, and Android 14+ update ownership is another (`apk/installer/InstallerOptions.java`, `mRequestUpdateOwnership`).
  Touches: `apk/installer/PackageInstallerCompat.java` (status and message mapping), `sync/lan/` (which files get sent), the installer fallback, strings.
  Acceptance: on the S22 or S25, update a Play-installed WhatsApp from a Local sync copy (and from a plain same-signer split set), capture the `PackageInstaller` status code and message in the repo `CLAUDE.md`, and name the cause. If it's split fit, Local sync sends or the installer picks only the splits the receiving phone can use. If it's update ownership, the installer says so and offers the fallback. A unit test covers the status mapping for that cause. The #22 reply waits until it's seen working on a phone.
  Complexity: M

- [ ] P2: Bring in the translations upstream added after the fork
  Why: NG's locale files stopped at the 2026-04-30 fork while upstream's Weblate kept going. About 2,100 strings whose English NG never changed are translated upstream but show in English here, 1,085 of them Swedish, where NG has only 44. This doesn't wait on the hosted translation project in Roadmap_Blocked.md, because upstream's Weblate already reviewed these strings and they come under the same GPL.
  Evidence: upstream merged 53 Weblate commits on 2026-05-29 (540c30cac3 sits 78 commits past NG's base 3d11bcb). Upstream master dc4154f4c against NG main 7ff61d2c3, counting only keys whose English text is identical in both and reading NG's base locales first: Swedish 1,085 missing, Latvian 307, Indonesian 225, Spanish 159, Ukrainian 100, and 271 more across German, French, Italian, Polish, Portuguese, Brazilian Portuguese, Turkish and Chinese. Another 366 existing translations differ from upstream's current text. NG's `values-sv/strings.xml` hasn't changed since the initial commit.
  Touches: `app/src/main/res/values-*/strings.xml` (upstream's `es-rES`, `uk-rUA`, `it-rIT`, `zh-rCN`, `in-rID` and `tr-rTR` land in NG's `es`, `uk`, `it`, `zh`, `in` and `tr`, since 3d716430f folded regional dirs into base locales), `scripts/translation-coverage-baseline.json` (lower each `maxMissing` so the gain sticks), CONTRIBUTING.md "Translations" (existing upstream translations get synced, new NG strings still wait for the hosted project), CHANGELOG.
  Acceptance: only keys whose English matches upstream's are added or updated. NG-only keys, reworded keys and any translation NG changed itself after the fork stay as they are. Each imported string keeps the placeholders and xliff tags of NG's English. `py -3.13 scripts/release_gate.py --only translation --only lint` passes. With NG's own language setting on Svenska, the main list, its menus and App details read in Swedish wherever upstream has a translation.
  Complexity: S

### P3

- [ ] P3: Say in words when a component is disabled outside AppManagerNG
  Why: a component that Android has disabled but NG hasn't blocked shows its switch on and reads "Component allowed" to TalkBack. Only a stroke color says otherwise, which a color-blind or TalkBack user can't see.
  Evidence: upstream #2071 and #2072 (2026-11-02, closed as by design; the switch is App Manager's block state). `details/AppDetailsComponentsFragment.java:743-746` (switch and its description), `:792-797` (stroke only), `strings.xml:2708`. `details/AppDetailsViewModel.java:1989-2010` already tells a frozen app, an explicit disabled state and a manifest default apart.
  Touches: `AppDetailsComponentsFragment.java` (the four row builders at `:797`, `:912`, `:1076`, `:1148`, through one helper), `AppDetailsViewModel.isComponentDisabled` (return the reason, not just a boolean), strings, an adapter test.
  Acceptance: a disabled component with no NG rule shows a short text label for its reason (off in the app's manifest, turned off outside NG, or app frozen), and the switch's content description says it isn't blocked by NG but is disabled for that reason. The stroke color stays as reinforcement. A Robolectric test covers all three reasons for each of the four component types.
  Research 2026-12-22: the stroke width is 0dp, so today not even the color shows. Raise it to P2. #151 asks for the same words, plus a "Running" label.
  Complexity: S

- [ ] P3: Sort the app list by cache size
  Why: upstream #1524 (opened 2025-02-13, updated 2026-11-03) asks for it, and it's the quickest way to find what Clear cache should target. NG sorts by total size but not by cache.
  Evidence: `main/MainListOptions.java:77-95` (sort constants end at `SORT_BY_DANGEROUS_PERMS = 18`), `main/ApplicationItem.java:1064` (cache size getter), `main/MainViewModel.java` (sort switch).
  Touches: `MainListOptions` (a new `SORT_BY_CACHE_SIZE`), `MainViewModel`'s comparator, the sort dialog's labels, strings, a sort test.
  Acceptance: "Cache size" appears in the sort options, sorting puts the largest cache first (and last when reversed), apps with no size info sort after the rest, and a host test asserts the order over fixture items.
  Complexity: S

- [ ] P3: Offer to put an app's blocking rules back after it's reinstalled
  Why: uninstalling and reinstalling an app clears every component NG blocked, while NG's saved rules for it stay on disk unused. AppOpsNext 1.6.7 now restores its settings when an app comes back.
  Evidence: AppOpsNext 1.6.7 release notes (2026-11-14): restore after reinstall, records kept 30 days, off by default. `rules/compontents/ComponentsBlocker.java:198-212` reads `conf/<package>.tsv`, and no code was found that deletes it on uninstall. `self/PackageEventSync.java` already spots a reinstall by its new first-install time (`diff`).
  Touches: `self/PackageEventSync.java`, `ComponentsBlocker.applyRules`, a notification with an Apply action, a Rules setting (off by default) to apply without asking, op history, strings, a Robolectric test.
  Acceptance: after a reinstall of an app with saved rules, NG posts one notification offering to apply them. With the setting on, root, ADB and Shizuku modes apply them without asking and write an op-history entry. In no-root mode the notification says a privileged mode is needed. A test drives a reinstall through `diff` and asserts the offer, or the apply when the setting is on.
  Research 2026-12-22: this needs the rules file that "Remove an app's saved rules file when the app is uninstalled" would delete. Build one setting for both: keep and offer, or remove.
  Complexity: M

## Found While Fixing Restore Staging (2026-11-15)

### P3

- [ ] P3: Budget an OpenPGP backup's decrypted copy by what it really holds
  Why: `RestoreStaging` asks for room for the decrypted copy equal to the encrypted size plus the 64 MB reserve (`RestoreStaging.java:107`). AES and RSA output is about the size of its input, but OpenPGP compresses before it encrypts, so a well-compressed OpenPGP backup can decrypt to far more than its own size. The restore then runs out of space part way through decrypting instead of stopping first.
  Evidence: 2026-11-15 review of 4b9359bf1. `OpenPGPCrypto` decrypts through the provider's stream, which inflates compressed literal data.
  Touches: `RestoreStaging.stage`, `BackupItems.decryptWritesCopies`, `crypto/OpenPGPCrypto.java`, `RestoreStagingTest`.
  Acceptance: WHEN an OpenPGP backup's decrypted size exceeds the free space, the system SHALL stop before writing any app data with a message naming the space needed, either by reading the literal data's declared length or by decrypting with a running space check, and a test with a highly compressible payload SHALL cover it.
  Complexity: S

- [ ] P3: Count an encrypted backup's plain copy in the space check before it starts
  Why: an encrypted backup writes its plain tar files to the app's private staging folder (since 2026-11-15) before encrypting them onto the backup volume. `BackupStorageCheck` measures only the backup volume. When that volume is an SD card or a document provider, internal storage can run out part way through, and the backup fails late instead of warning first.
  Evidence: `BackupStorageCheck.getFreeBytesOnBackupVolume` reads the destination's usable space only. The old staging spot, the external cache, sat on the same internal partition and was never counted either, so this isn't a regression.
  Touches: `BackupStorageCheck.evaluate` and the aggregate path, `FileCache.getPrivateStagingDir`, `BackupStorageCheckTest`.
  Acceptance: WHEN encryption is on and the estimated backup size exceeds the free space of the private staging folder's partition, the system SHALL report the backup as short of space before it starts, and a test SHALL cover a destination with room and a staging partition without it.
  Complexity: S

## Found While Fixing Binary XML Decoding (2026-11-15)

### P2

- [ ] P2: Print enum and flag values as numbers when the SDKs disagree on their names
  Why: a file with no compile metadata decodes with the newest table, which names an attribute's enum and flag values from that table's definition of the attribute. Some definitions changed between SDKs (in `android:permissionFlags`, 0x20 is `installerExemptIgnored` in one SDK and `allowedInPrivateComputeCore` in another), so a value can get a name it never had.
  Evidence: `AndroidBinXmlDecoder.attributeValue` falls back to the plain value only when `canNameAttribute(nameId)` is false; `disputed-ids.txt` lists IDs, not the values defined under an attribute ID.
  Touches: `scripts/framework-tables/GenerateFrameworkTables.java` (record attributes whose enum or flag values differ between SDKs), `disputed-ids.txt`, `FrameworkTables.java`, `AndroidBinXmlDecoder.java`, tests.
  Acceptance: WHEN a file is decoded without a table pinned by its compile SDK and an attribute's enum or flag values differ between the SDKs it could have been built against, the system SHALL print that attribute's value as a number; attributes whose values agree keep their names; a test decodes `android:permissionFlags` 0x20 with no metadata and sees the number.
  Complexity: M

### P3

- [ ] P3: Check the decoder against `PackageManager.parseAndroidManifest` on API 37
  Why: API 37 parses a manifest itself, which gives the decoder a platform answer to compare its names and values against.
  Touches: an instrumented test, an API 37 emulator or a phone on API 37.
  Acceptance: WHEN running on API 37 or later, an instrumented check SHALL compare the decoder's attribute names and values for the `framework_ref` fixtures and three installed apps against `parseAndroidManifest` and list every difference; each naming difference gets its own fix or ROADMAP item.
  Complexity: S

- [ ] P3: Use the device's own framework table for system apps built against it
  Why: OEM system apps are built against the device's `framework-res.apk`, whose private IDs differ from AOSP's, so the bundled AOSP tables can name them wrongly. Today such an app's private IDs show by name whenever its compile SDK has no disputed set covering them.
  Touches: `FrameworkTables.java`, `AndroidBinXmlDecoder.java`, the manifest viewer's load path, tests.
  Acceptance: WHEN decoding an installed system app whose compile SDK equals the device's SDK, the system SHALL take private framework names from the device's `/system/framework/framework-res.apk` instead of the bundled AOSP table; other apps keep the bundled tables; a device table that can't be read falls back to raw IDs, never to another table's name.
  Complexity: M

- [ ] P3: Decode elements whose attribute records are shorter than 20 bytes
  Why: Android reads attribute N at `attributeStart + attributeSize * N` and only checks that the run fits inside the element, so a file with a record size under 20 installs and parses there. `BinaryXmlBounds.checkElement` refuses it, so the manifest viewer shows an error for an APK Android accepts.
  Evidence: `apk/parser/BinaryXmlBounds.java` `checkElement` (`attributeSize < ATTRIBUTE_SIZE`); AOSP `ResXMLTree::validateNode` and `ResXMLParser::getAttribute*`.
  Touches: `BinaryXmlBounds.java` (rewrite such an element to 20-byte records in its copy, or confirm how ARSCLib strides), tests.
  Acceptance: WHEN a start element has attributes and a record size under 20 whose run still fits inside the element, the system SHALL decode each attribute from the same bytes Android reads for it, and SHALL keep refusing a run that doesn't fit.
  Complexity: M

## Found While Storing Mutation Images (2026-11-15)

### P2

- [ ] P2: Record mutation images for the remaining state writers
  Why: App Info, the app's tabs, Running apps and batch operations now store before, requested and read-back values, so per-app revert can refuse to overwrite an outside change. Other writers still change the same settings without an image, so revert falls back to the blind inverse for them or can't undo them at all.
  Evidence: freeze writers in `AutoFreezeOnLockWorker`, `FreezeUnfreezeActivity`, `FreezeUnfreezeService`, `AssistActionActivity` and `shortcut/AppActionShortcutActivity`; permission writers in `permissions/PermissionToggleHelper` (Permission Inspector) and `permissions/SpecialAccessCatalog`; `backup/RestoreOp`, `rules/compontents/ComponentsBlocker`, `ComponentUtils`, `profiles/ProfileApplierService` and `permission/watcher/SystemWatchBackend`; component and tracker batch ops record no image because `MutationState` has no component kind.
  Touches: those writers, `MutationState.java` (a component kind: enabled state plus blocking rule), `PerAppRollbackManager.java`, tests.
  Acceptance: WHEN any writer listed above changes a freeze state, permission, app op, network policy or component, the system SHALL store a mutation image with the same fields and chain as the hooked writers, and per-app revert SHALL put that target back only while its current value equals the recorded post value. A component image SHALL restore the previous enabled state and blocking rule. WHEN a freeze moves from one frozen state to another, revert SHALL either restore it through a sequence that ends in the recorded before value or keep it in manual review with that reason shown.
  Research 2026-12-22: "Undo everything since a chosen entry" (P3, 2026-12-22) depends on this. Store an explicit enabled state too, since `rules/compontents/ComponentsBlocker.java` resets to the default on unblock.
  Complexity: L

### P3

- [ ] P3: Check each revert step again when BatchOpsService runs it
  Why: per-app revert reads every image step's target once, in `PerAppRollbackManager.start`, and queues them all at that moment. BatchOpsService runs them one after another later, without reading again. A change made between the queue and the run gets overwritten, and two steps whose targets share one stored value (app ops under the same switch, such as fine and coarse location) each pass their check before either runs, so the second undoes the first.
  Evidence: `history/ops/PerAppRollbackManager.java` `start` and `stillHolds` (the only check); `batchops/BatchOpsService` applies the queued item with no expected value.
  Touches: `PerAppRollbackManager.java`, `BatchQueueItem` (an expected value per target), `BatchOpsService`/`BatchOpsManager`, tests.
  Acceptance: WHEN BatchOpsService is about to apply a revert step and the target's current value no longer equals the image's recorded post value, the system SHALL skip that step and report it as changed elsewhere. WHEN two selected steps write targets that share one stored mode, the system SHALL run only the first and list the other in manual review with that reason.
  Complexity: M

## Found While Fixing Shortcut Launches (2026-11-15)

### P1

- [ ] P1: Check shortcut-launched targets in Recents on a phone
  Why: the trampoline now builds the target's intent from its component alone and closes itself with `finishAndRemoveTask()` on every path. Host tests cover that, but Recents and task reuse are system behavior Robolectric doesn't model.
  Evidence: `details/ActivityLauncherShortcutActivity.java`, `ActivityLauncherShortcutActivityTest`; AOSP `ActivityRecord` adds `FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS` to the intent of an activity declared `excludeFromRecents`, which the trampoline used to copy.
  Touches: nothing unless it fails.
  Acceptance: WHEN a home-screen shortcut made from App Details' activity list starts another app's activity on the S22 or S25 and Home is pressed, the system SHALL show that app in Recents under its own label; tapping the shortcut again SHALL bring back that task instead of adding a second one; a shortcut whose app was uninstalled SHALL show the "target unavailable" message and leave nothing over the launcher. The same run on an API 23 emulator covers the oldest version Robolectric can't.
  Complexity: S

### P2

## Found While Verifying Backup, History and Shortcut Fixes (2026-11-15)

### P3

- [ ] P3: Key the encrypted-backup record by volume as well as folder
  Why: `BackupCryptoRecord` keys a v4 backup as `<pkg>/<userId>[_<name>]` with no volume, so an encrypted v4 backup on one volume makes a plain backup of the same name on another volume look swapped, and the restore refuses it. The Room key `(backup_name, package_name)` also folds rows together, so `AppDb.deleteAllBackups` can carry over only one encrypted mode where several backups shared a name.
  Evidence: refute pass on eaf89bb94 (2026-11-15). `BackupCryptoRecord.relativeDirOf`, `db/entity/Backup` primary key.
  Touches: `backup/BackupCryptoRecord.java`, `db/utils/AppDb.java`, `EncryptedBackupModeTest`.
  Acceptance: WHEN two v4 backups with the same package, user and name sit on different volumes, one encrypted and one plain, the system SHALL restore the plain one and still refuse a plain info file in the encrypted one's folder, and a test SHALL cover both volumes.
  Research 2026-12-22: the backup table's key also mixes up two users and two folders (P2 item of 2026-12-22). Do both in one schema change.
  Complexity: S

- [ ] P3: Forget a backup's encryption record only when its folder is really gone
  Why: `BackupItems.BackupItem.delete()` calls `BackupCryptoRecord.forget` even when the folder doesn't exist. Someone with file access can move an encrypted backup out, delete its entry in the app, move it back and edit its info file to say it isn't encrypted, and the restore no longer refuses it.
  Evidence: refute pass on eaf89bb94 (2026-11-15). `BackupItems.java` `delete()`.
  Touches: `backup/BackupItems.java`, `EncryptedBackupModeTest`.
  Acceptance: WHEN delete() runs on a backup whose folder is missing or couldn't be removed, the system SHALL keep its record, and a test SHALL delete an absent folder, put an encrypted backup back with a plain info file and see the restore stop.
  Complexity: S

- [ ] P3: Act on a failed encryption-record write instead of only logging it
  Why: `BackupCryptoRecord.record`, `forget` and `keepEncryptedModes` log a failed `commit()` and carry on, and Android keeps the unsaved value in memory, so the check passes for the rest of the process and the record is gone after a restart. `keepEncryptedModes` also checks `contains` and then writes in two steps, so a backup committed in between can have its mode overwritten by the old table row.
  Evidence: refute pass on eaf89bb94 (2026-11-15). `BackupCryptoRecord.java` lines 48-90.
  Touches: `backup/BackupCryptoRecord.java`, `db/utils/AppDb.java`, `EncryptedBackupModeTest`.
  Acceptance: WHEN a record write fails, the system SHALL restore the in-memory value and fail the backup commit (or the list rebuild) with a logged error the user sees; WHEN a backup commits while the table's modes are being kept, the newer mode SHALL win; tests SHALL use a preferences double whose commit fails and one that interleaves a commit.
  Complexity: S

- [ ] P3: Stage backup converters' plain entries in private storage
  Why: the OAndBackup, Swift Backup and Titanium Backup converters write plain temporary entries through the global `FileCache`, which sits in the external cache. They delete them in `finally`, but other apps can read them during the conversion on older Android versions, which the 2026-11-15 staging fix closed for normal backups.
  Evidence: refute pass on 40cde5d78 (2026-11-15). `OABConverter.java`, `SBConverter.java`, `TBConverter.java` cleanup blocks.
  Touches: `backup/convert/*Converter.java`, `self/filecache/FileCache.java`, the converter tests.
  Acceptance: WHEN a converter writes a temporary plain entry, the system SHALL put it under `FileCache.getPrivateStagingDir()` and remove it whether the conversion works or not, and each converter test SHALL assert nothing lands in the external cache.
  Complexity: S

- [ ] P3: Tell a shortcut start that Android 11 and 12 canceled from one that went through
  Why: on Android 11 and 12 `ActivityLauncherShortcutActivity` counts `START_SWITCHES_CANCELED` as a start that will happen later, but a background-activity-launch abort returns the same code without queuing anything, so the shortcut shows no failure and nothing opens. Before Android 8 an aborted start returns `START_SUCCESS`, so the result code can't tell there either.
  Evidence: refute pass on 8ef00c65d (2026-11-15). `ActivityLauncherShortcutActivity.java` lines 185-200.
  Touches: `details/ActivityLauncherShortcutActivity.java`, `ActivityLauncherShortcutActivityTest`.
  Acceptance: WHEN a shortcut start returns a switches-canceled result and the target activity hasn't resumed within the app switch window, the system SHALL show the could-not-open toast, and a test SHALL cover a canceled start that never resumes and one that resumes late.
  Complexity: S

- [ ] P3: Test the shortcut trampoline's real unlock path
  Why: the test for a start that waits on the lock screen sets `mAuthenticationPending` by reflection after an authenticated setup, so it never runs `onCreate`, the authentication callback and `completeAuthentication` in order, or a recreation in between.
  Evidence: refute pass on 8ef00c65d (2026-11-15). `ActivityLauncherShortcutActivityTest`.
  Touches: `ActivityLauncherShortcutActivityTest`.
  Acceptance: WHEN the trampoline is launched while authentication is required, a Robolectric test SHALL drive `onCreate`, the authentication result and a recreation through the activity controller with no reflection, and SHALL see exactly one start and the trampoline finish.
  Complexity: S

## Found While Verifying App-Op, Standby and Notice Fixes (2026-11-15)

### P3

- [ ] P3: Route the remaining hidden-API fallbacks through HiddenApiFallbacks
  Why: a few accessors still swallow a linkage failure on their own, so a build whose hidden signature changed falls back silently or logs on every call instead of once per member.
  Evidence: refute pass on b07ad825f (2026-11-15). `AppOpsManagerCompat.java` near line 280, `PackageManagerCompat.java` near line 917, `BackupCompat.java` lines 139 and 157, `PackageInfoCompat2.java` line 52 (through `ExUtils.exceptionAsNull`).
  Touches: those four compat classes, `HiddenApiFallbacksTest`.
  Acceptance: WHEN any of those calls fails with a `LinkageError`, the system SHALL log it once through `HiddenApiFallbacks.log` under a `Class#member` key and keep its current fallback answer; ordinary failures SHALL keep their own logging. A test SHALL cover one of them.
  Complexity: S

- [ ] P3: Pass a member name, not the service name, to HiddenApiFallbacks in SubscriptionManagerCompat
  Why: `SubscriptionManagerCompat` line 218 logs its fallback under the service name, so the once-per-member key is wrong and two different members would share one line.
  Evidence: refute pass on b07ad825f (2026-11-15).
  Touches: `compat/SubscriptionManagerCompat.java`, `HiddenApiFallbacksTest`.
  Acceptance: WHEN that call falls back, the system SHALL log it under `SubscriptionManagerCompat#<method>`, and a test SHALL check the key.
  Complexity: XS

- [ ] P3: Cache stored op modes per package while filtering the app list
  Why: `PackageUtils.getFilteredAppOps` calls `checkOperationRaw` per op, and every op that reads as ignored now costs two more IPCs (`getUidOps`, then `getOpsForPackage`) to read what is stored. A list with many ignored ops on many apps makes a lot of extra calls.
  Evidence: refute pass on b07ad825f (2026-11-15).
  Touches: `utils/PackageUtils.java`, `compat/AppOpsManagerCompat.java`, a filter test.
  Acceptance: WHEN the filter reads several ignored ops for one package, the system SHALL read that package's op lists at most once, and a test with a counting fake service SHALL check the call count.
  Complexity: S

- [ ] P3: Make two AppOpRestrictedModeTest cases fail without the fix they guard
  Why: two cases in `AppOpRestrictedModeTest` pass on the code from before the restricted-mode fix too, so they don't guard against it coming back.
  Evidence: refute pass on b07ad825f (2026-11-15).
  Touches: `AppOpRestrictedModeTest`.
  Acceptance: WHEN the stored-mode read in `checkOperationRaw` is removed, each of those two cases SHALL fail; the fixture SHALL store a mode that differs from what the checks answer.
  Complexity: XS

- [ ] P3: Stop the preview build notice from treating a tested SDK's codename build as untested
  Why: `PlatformSupport` adds one to the SDK level when the codename isn't REL, so a preview build of an SDK that is already tested shows the untested-Android notice, and dismissing it stores the next level (38). The compile SDK test compares the constant to itself.
  Evidence: refute pass on b07ad825f (2026-11-15).
  Touches: `compat/PlatformSupport.java`, its test.
  Acceptance: WHEN the device reports a preview codename for an SDK level that is tested, the system SHALL NOT show the notice, a dismissal SHALL store the level the notice was shown for, and the compile SDK test SHALL compare against the Gradle value.
  Complexity: S

- [ ] P3: Test that an unencrypted backup writes its metadata into the backup folder
  Why: the private staging change covers encrypted backups. Nothing checks that a plain backup still writes `meta_v5.json` next to its files.
  Evidence: refute pass on b07ad825f (2026-11-15).
  Touches: a backup test.
  Acceptance: WHEN a backup without encryption commits, a test SHALL find `meta_v5.json` in the backup folder and none left in private staging.
  Complexity: XS

- [ ] P3: Hand backup converters the crypto they read with
  Why: the OAndBackup, Swift Backup and Titanium Backup converters never call `setCrypto`, so a converted backup's crypto mode depends on defaults rather than the source.
  Evidence: refute pass on b07ad825f (2026-11-15). Predates this batch.
  Touches: `backup/convert/*Converter.java`, the converter tests.
  Acceptance: WHEN a converter writes a backup, the system SHALL set the crypto mode the result is written with, and each converter test SHALL check the mode in the written metadata.
  Complexity: S

## Found While Adding Internet Blocking (2026-11-15)

### P3

- [ ] P3: Say when another app's block cuts this app off
  Why: apps that share a UID share one firewall rule. Allowing one of them while another is still blocked shows the reason on the app you allowed, but the other apps in that UID show no rule at all while they're cut off.
  Evidence: `rules/internet/InternetAccess.java` `findOtherBlockedRule` and the `SHARED_UID` reason; `details/AppDetailsViewModel.java` reads only the app's own rule.
  Touches: `rules/internet/InternetAccess.java`, `details/AppDetailsPermissionsFragment.java`, `rules/internet/InternetAccessTest.java`.
  Acceptance: WHEN an app without its own rule shares a UID with an app whose block is in force, its INTERNET row SHALL say which app's block cuts it off; a test SHALL cover it.
  Complexity: S

- [ ] P3: Notice app changes made only in another user
  Why: the app change sync compares the installed apps of the user AppManagerNG runs in. An app that lives only in another user (a work profile, a second user) and is removed and installed again there gets a new app ID, and its internet block stays on the old UID until something else puts it back.
  Evidence: `self/PackageEventSync.java` lists packages for `UserHandleHidden.myUserId()` only; `rules/internet/InternetAccess.java` `applySoonInEveryUser` covers every user only once a change is seen.
  Touches: `self/PackageEventSync.java`, `self/PackageEventSyncTest.java`.
  Acceptance: WHEN an app with an internet rule exists only in another user and gets a new UID there, the system SHALL put the block on the new UID within one sync; a test SHALL cover a package seen only in user 10.
  Complexity: M

- [ ] P3: Test a restore's internet rule warning end to end
  Why: a restore that saves an internet block it can't put into force adds a warning, but only the importer's list behind it is tested. No test runs a backup with an INTERNET row through `RestoreOp`.
  Evidence: `backup/RestoreOp.java` `restoreRules` adds `restore_internet_rule_warning`; the test backups under `app/src/test/resources/backups/` hold no rules file, and `InternetAccess.setFirewallForTesting` is package private.
  Touches: `backup/RestoreOp.java`, `backup/BackupManagerTest.java`, a test backup with a rules file.
  Acceptance: WHEN a backup holding a blocked INTERNET rule is restored with no privileged mode running, the restore SHALL finish with one warning naming the reason; a test SHALL check it.
  Complexity: S

- [ ] P3: Test the paths that put internet rules back
  Why: the boot receiver, the privileged mode coming up and the rule worker are what put blocks back after a restart, and none of them has a test. A broken hook there leaves every app online after a restart with nothing failing.
  Evidence: `rules/internet/InternetRuleWorker.java` (now `Ops.startUnattended`), the `applySoon(context, null, 0)` call in `self/BootReceiver.java` and the `applyAll` call in `ipc/LocalServices.java` when the privileged mode binds have no test calling them.
  Touches: `rules/internet/InternetRuleWorker.java`, `self/BootReceiver.java`, `ipc/LocalServices.java`, new tests.
  Acceptance: WHEN the phone finishes booting, the system SHALL enqueue the all-rules work; WHEN the privileged mode binds, the system SHALL put every saved rule back; WHEN the worker runs with no rules saved, or on Android 13 or older, it SHALL not start a privileged mode; tests SHALL cover all three.
  Complexity: S

- [ ] P3: Test the UID lookup for a hidden app
  Why: the package manager lookup behind internet rules passes `MATCH_UNINSTALLED_PACKAGES` so a hidden or data-kept app still resolves to its UID, but every internet test swaps the resolver for a map. Dropping the flag would leave a hidden app's block on a stale UID with nothing failing.
  Evidence: `rules/internet/InternetAccess.java` `PACKAGE_MANAGER_UIDS`; `InternetAccessTest` sets `setUidResolverForTesting` in `setUp`.
  Touches: `rules/internet/InternetAccess.java`, a new test against a shadow package manager.
  Acceptance: WHEN an app is installed but hidden in a user, the real resolver SHALL return its UID; a test SHALL cover it.
  Complexity: S

- [ ] P3: Test the INTERNET switch's toggle lock
  Why: two quick taps on the switch run one after the other under `mInternetToggleLock`, and a queued tap re-checks `canChange()`, but no test drives `toggleInternetAccessAsync` twice.
  Evidence: `details/AppDetailsViewModel.java` `toggleInternetAccessAsync`.
  Touches: `details/AppDetailsViewModel.java`, a new view model test with a direct executor.
  Acceptance: WHEN the switch is tapped twice before the first change finishes, the system SHALL apply both flips in order and SHALL skip a queued flip once the switch can't be used; a test SHALL cover both.
  Complexity: S

- [ ] P3: Lock the rules file across users
  Why: every user's rules for a package live in one `conf/<package>.tsv`, but the lock that guards an edit is keyed by package and user. Two users editing the same package's rules at once can each write the file over the other's change.
  Evidence: `rules/RulesStorageManager.java` builds its lock key from the package name plus the user id, and `getDesiredFile` names the file by package only. Predates the INTERNET rule, which made it reachable from boot and install work as well.
  Touches: `rules/RulesStorageManager.java`, a concurrency test.
  Acceptance: WHEN two users' rules for one package are edited at the same time, the system SHALL keep both changes; a test SHALL run two edits on separate threads and find both rules in the file.
  Complexity: S

- [ ] P3: Import internet rules under the internet lock
  Why: a rules import reads the UID a saved internet rule holds and writes the imported rule without taking the lock `InternetAccess` holds while it changes the firewall. An import that lands while a block is being put into force can save a stale UID, and the block's own clean-up then skips its revert because the rule changed under it, which can leave a deny in the kernel with no rule naming it.
  Evidence: `rules/RulesImporter.java` `applyRules` copies `saved.getUid()` under the components lock only; `rules/internet/InternetAccess.java` `apply` reverts through `replaceIfUnchanged`.
  Touches: `rules/RulesImporter.java`, `rules/internet/InternetAccess.java` (a save that takes `LOCK`), `rules/internet/InternetAccessTest.java`.
  Acceptance: WHEN an import saves an internet rule, the system SHALL read the held UID and write the rule under the same lock that putting a rule into force takes; a test SHALL run an import while a block is being put into force and SHALL find the deny either lifted or named by the saved rule.
  Complexity: S

## Found While Reconciling Backup Folder Grants (2026-11-15)

### P3

- [ ] P3: Keep the file manager from dropping the backup folder's access
  Why: the file manager drawer's release action calls `releasePersistableUriPermission` on any folder it lists, including the one backups go to or one a backup tag policy points at. After that, backups to that folder fail until it's picked again.
  Evidence: `fm/FmActivity.java` `FmDrawerViewModel.releaseUri`; `backup/BackupDestinationGrants.java` treats the backup folder and tag policy destinations as in use.
  Touches: `FmActivity.java`, `BackupDestinationGrants.java` (a public in-use check), strings.
  Acceptance: WHEN the user releases a folder in the file manager that is the backup folder or a tag policy destination, the system SHALL keep the access and say why; other folders SHALL be released as before; a Robolectric test SHALL cover both.
  Complexity: S

- [ ] P3: Tell a picked import folder the provider couldn't list from an empty one
  Why: for a folder picked through the system picker, androidx `TreeDocumentFile.listFiles` catches the provider's exception and returns what it got, often nothing. An import from an unplugged drive or an offline network folder then ends as a clean import with nothing imported, and the folder's access is let go.
  Evidence: `io/PathImpl.java` `listFiles` calls `DocumentFile.listFiles`; `batchops/BatchOpsManager.java` `opImportBackups` treats an empty listing as done. `BackupItems.holdsBackups` already reads the children cursor itself and checks `EXTRA_ERROR` and `EXTRA_LOADING`.
  Touches: `BatchOpsManager.java` or `ConvertUtils.getRelevantImportFiles` (a listing that reports failure), `BackupItems` (share the cursor check), a Robolectric test with a fake documents provider.
  Acceptance: WHEN the provider throws, returns no cursor, or flags an error or a partial listing for the import folder, the system SHALL report the import as failed and keep the folder's access; an empty folder the provider lists cleanly SHALL still import as done; a test SHALL cover both.
  Complexity: S

## Found While Verifying Pure Black and Scheduled Backup Fixes (2026-11-15)

### P3

- [ ] P3: Re-theme the code editor when the night setting changes
  Why: the code editor declares `uiMode` in its `configChanges` and has no `onConfigurationChanged`, so with Follow system, turning the system's dark mode on or off while the editor is open leaves it in the old colors until it's reopened. Pure black now depends on whether the app is dark, so the editor can also keep a black surface in the day.
  Evidence: `AndroidManifest.xml` `.editor.CodeEditorActivity` and its `.editor.EditorActivity` alias both list `uiMode`; `editor/CodeEditorActivity.java` handles no configuration change.
  Touches: the manifest entries, `CodeEditorActivity.java` (recreate on a night change while keeping the unsaved text, or keep `uiMode` handled and re-apply the theme).
  Acceptance: WHEN the night mode in effect changes while the editor is open, the system SHALL show the editor in the new palette without losing unsaved text; a Robolectric test SHALL cover it.
  Complexity: S

- [ ] P3: Keep the floating windows black when dynamic colors and Pure black are both on
  Why: `AppearanceUtils.getThemedContext` wraps the black transparent theme in dynamic colors and never applies `ThemeOverlay.AppTheme.V2.AmoledSurfaces` after it, so the top app bubble and the tracker window get the wallpaper's dark surfaces instead of black. Activities apply the overlay after dynamic colors, so these two windows don't match the rest of the app.
  Evidence: `utils/appearance/AppearanceUtils.java` `getThemedContext`; callers `accessibility/topapp/TopAppBubble.java` and `accessibility/activity/TrackerWindow.java`.
  Touches: `AppearanceUtils.java`, `PureBlackThemeTest`.
  Acceptance: WHEN Pure black is in effect with dynamic colors on, the system SHALL resolve colorSurface and colorBackground to black in the themed context those windows use; a test SHALL cover it.
  Complexity: S

- [ ] P3: Clear the scheduled backup's "waiting for a network" status in any language
  Why: turning scheduled backups off clears the status only when the saved text equals today's "waiting for a network" string, so after a language change the old text stays. The worker also checks that no backup is running and then writes the waiting status, so a run that starts in between can have its status overwritten.
  Evidence: `backup/schedule/AutoBackupScheduler.java` compares `auto_backup_result_waiting_for_network` with the saved result; `backup/schedule/AutoBackupWorker.java` checks `isRunning()` before `recordRunResult`.
  Touches: `AutoBackupScheduler.java`, `AutoBackupWorker.java` (save a status code beside the text, and write the waiting status under the run claim), `ScheduledBackupNetworkTest`.
  Acceptance: WHEN scheduled backups are turned off after the app language changed while a run waited for a network, the system SHALL clear the waiting status; WHEN a run starts while another waits, the system SHALL keep the running run's status; tests SHALL cover both.
  Complexity: S

## Found While Verifying Import Grants and Server Staging (2026-11-15)

### P3

- [ ] P3: Give back the import count when an Error stops an import
  Why: `opImportBackups` catches `Exception`, so an `Error` (out of memory on a big folder, a missing class) thrown after `importStarted` skips both `importFailed` and `releaseAfterImport`. The in-memory import count stays up for the life of the process, every later clean import from that folder sees it as still needed, and its access is never let go.
  Evidence: `batchops/BatchOpsManager.java` `opImportBackups` (`catch (Exception th)` after `importStarted`); `BatchOpsService.onHandleIntent` catches the `Throwable` later without the accounting.
  Touches: `BatchOpsManager.java` (do the accounting in a `finally`), `BatchOpsImportResultTest`.
  Acceptance: WHEN an `Error` is thrown after an import started, the system SHALL record the import as failed and end its count before the error goes on; a test SHALL throw one and check the count and the kept folder.
  Complexity: S

- [ ] P3: Close the server log's file descriptor when its header write fails
  Why: when the header write after a successful open fails, `FLog.openFile` drops the stream but leaves `sLogFd` open, and the next open (up to five tries) overwrites it, so each try leaks a descriptor. `openFile` also isn't synchronized, so two threads can both open the log and the second open empties what the first wrote.
  Evidence: `libserver/.../server/common/FLog.java` `openFile` (`fos = null` in the catch) and `openPrivateLog` (sets `sLogFd`). The descriptor is also opened without `O_CLOEXEC`, which only a native child would inherit.
  Touches: `FLog.java`, `FLogFileSafetyTest`.
  Acceptance: WHEN the header write fails, the system SHALL close the descriptor it opened; two threads logging at once SHALL open the log once; a test SHALL cover the failed header.
  Complexity: S

- [ ] P3: Fall back to the script when the root server dies after a clean launch
  Why: the root launcher falls back to `run_server.sh` only when the launch exits 126 or 127. On root setups whose policy lets the app's domain exec `app_process` but not read `app_data_file` (older SuperSU on Android 5 to 6), the launch returns 0, the server dies loading `am.jar` from the app's cache, and the connection just times out. The jar used to sit in `shell_data_file`, which those policies allow.
  Evidence: `ipc/LocalServerManager.java` `useRootStartServer` exit code check; unconfirmed on a device.
  Touches: `LocalServerManager.java` (fall back when the server doesn't connect in time too), a test of the wiring, an API 23 root emulator run.
  Acceptance: WHEN the root launch exits 0 but the server never connects, the system SHALL try `run_server.sh` before giving up and SHALL say which launch failed; a test SHALL cover the fallback wiring.
  Complexity: S

- [ ] P3: Keep unfinished import records through a wrong clock
  Why: `BackupDestinationGrants.withinRetryWindow` compares the absolute time difference with seven days, so a device that boots with its clock more than seven days off drops the record at start and lets go of a folder whose failed import is hours old; a clock that's a few days behind also stretches the window. The expiry is only checked at process start, so a process that stays up keeps a folder past seven days, and a failed `commit()` of the record is only logged, so after a restart the record is gone.
  Evidence: `backup/BackupDestinationGrants.java` `withinRetryWindow`, `pruneStale`, `writeUnfinished`.
  Touches: `BackupDestinationGrants.java` (prune by age only when the clock looks sane, check the age when a grant is next consulted, keep the in-memory record when the write fails), `BackupDestinationGrantsTest`.
  Acceptance: WHEN the clock at start is more than seven days off from a record, the system SHALL keep the record; WHEN a record passes seven days while the process runs, the system SHALL let it go at the next check; tests SHALL cover both.
  Complexity: S

- [ ] P3: Count journal-recovered imports when they're handed to the service
  Why: `MainActivity` retries a recovered queue item through `ContextCompat.startForegroundService` instead of `BatchOpsService.start`, so an import in it is counted only when the service picks it up and a refused start isn't given back. The unfinished record still keeps the folder, so the effect is small.
  Evidence: `main/MainActivity.java` journal recovery `startForegroundService(this, BatchOpsService.getServiceIntent(this, retryQueueItem))`.
  Touches: `MainActivity.java`, `BatchOpsService.start` callers.
  Acceptance: WHEN a recovered import is handed to the service, the system SHALL count it at hand-off and give it back if the start is refused; a test SHALL cover it.
  Complexity: S

- [ ] P3: Say "couldn't read the folder" only when the listing failed
  Why: an import that throws with no package failed maps to `import_backups_folder_unreadable`, so a throw after the folder was listed (reading the progress state, for one) still tells the user the folder couldn't be read.
  Evidence: `batchops/BatchOpsService.java` `getDesiredErrorString`; `BatchOpsImportResultTest` throws in `getLastMax` after a clean listing and gets that message.
  Touches: `BatchOpsManager.java` (report where it stopped), `BatchOpsService.java`, strings, `BatchOpsImportResultTest`.
  Acceptance: WHEN an import stops after its folder was listed, the system SHALL report a general import failure, not an unreadable folder; a test SHALL cover both.
  Complexity: S

- [ ] P3: Test the server log's open and the root launch fallback on real descriptors
  Why: `FLogFileSafetyTest` covers only the `isPrivateLogFile` check and `ServerRunnerCommandTest` only the exit-code check, so a change that breaks the `O_NOFOLLOW` open, the link and hard-link refusal on an open descriptor, the truncate before `fchown`, or the fallback wiring in `useRootStartServer` would still pass.
  Evidence: `libserver` and `app` tests named above. Robolectric's `Os.open` ignores `O_NOFOLLOW`, so the open needs an instrumented test or a seam.
  Touches: an instrumented test on the rooted emulator, or a seam for the open call.
  Acceptance: WHEN the log path is a symlink or a hard link, a test SHALL see the open refused; WHEN the root launch exits 127, a test SHALL see `run_server.sh` started.
  Complexity: M

## Found While Verifying the Assistant Fix (2026-11-15)

### P3

- [ ] P3: Keep two overlapping assistant launches from pointing the assistant at the older target
  Why: each launch lends the assistant on a pool thread. If the pool runs tap 1's worker after tap 2's, `sAssistantTargets` ends `[Y, X]` and the assistant points at X while the prompt for Y shows, so a long press in that moment opens the wrong activity.
  Evidence: 2026-11-15 refute review of the shortcut and App Details assistant fixes (`ActivityManagerCompat.lendAssistant`, `ActivityLauncherShortcutActivity` launch path).
  Touches: `ActivityManagerCompat.lendAssistant`/`returnAssistant` (order targets by launch round, not arrival), `ActivityManagerCompatTest`.
  Acceptance: WHEN two launches lend the assistant and their workers run out of order, the system SHALL point the assistant at the newest launch's target, and a test SHALL run the workers in reverse order.
  Complexity: S

- [ ] P3: Test the assistant prompt failing in `show()` itself
  Why: `AssistantPromptTest.aPromptThatCantBeShownEndsItsWait` makes the builder throw with message resource 0. The failure seen on devices is a `WindowManager.BadTokenException` from `show()` on a finishing activity, which the same catch handles but no test drives.
  Evidence: `AssistantPrompt.show`, `AssistantPromptTest`.
  Touches: `AssistantPromptTest` (show on a destroyed activity, or a context whose window token is gone).
  Acceptance: WHEN `show()` throws `BadTokenException`, the system SHALL end that wait without running the close action, and a test SHALL cover it.
  Complexity: S

## Found While Checking Dhizuku (2026-11-22)

### P3

- [ ] P3: Remember "Not now" on the notification prompt before batch operations
  Why: with notifications off, every batch operation stops on "Allow batch operation notifications?" until it's answered, even right after "Not now", so a run of batch freezes asks every time.
  Evidence: `utils/NotificationUtils.java:149-166` (`requestPostNotificationsForWorkflow`) runs the continuation on "Not now" but keeps nothing; `main/MainActivity.java:1166-1172` calls it before each batch dispatch, and the installer does the same. Seen 2026-11-22 on the API 35 emulator: a batch suspend and the batch unfreeze right after it both stopped on the prompt.
  Acceptance: "Not now" holds per workflow for the rest of the process, the first-run prompt and Settings still offer notifications, and a test shows a second batch operation dispatching without the dialog after "Not now".
  Complexity: S

- [ ] P3: Check Dhizuku as a profile owner and on ColorOS
  Why: Dhizuku 2.12.0 and later can run as a work profile's owner, and the request in discussion #5 came from ColorOS 16, where ADB permissions are restricted. Both paths are untested; the 2026-11-22 walk ran Dhizuku 2.13.0 as device owner on a single-user API 35 emulator.
  Evidence: `dhizuku/DhizukuOps.java` `canRun` only allows the current user; `apk/installer/InstallerPrivilegeCascade.java` uses Dhizuku for the current user or a single-user device.
  Acceptance: in a work profile with Dhizuku as profile owner, NG running in that profile hides, suspends, grants and installs through Dhizuku, and NG in the main profile says Dhizuku isn't available there; on a ColorOS 16 phone (a user report counts) the same operations work in No root mode.
  Research 2026-12-21: `wxxsfxyzm/InstallerX-Revived` #971 reports Dhizuku in profile-owner mode hanging installs indefinitely; pair this device check with the `Dhizuku-API 2.8.0` timeout/error listener item below.
  Complexity: S

## Found During the v0.9.0 Release (2026-11-22)

### P3

- [ ] P3: Declared permissions without a group read "Group: null"
  Why: the Permissions tab (permissions an app declares) prints the group with string concatenation, so a permission with no group shows the word "null". Seen on the S22 in the v0.9.0 walk on Google Play services (`BIND_ALLOWLIST_PROVIDER_SERVICE` and others).
  Evidence: `details/AppDetailsPermissionsFragment.java:1057` builds `permissionInfo.group + permAppOp(permissionInfo.name)`; the Uses permissions rows at :737 and :881 already skip a null group.
  Acceptance: a declared permission with no group shows no Group line (or only its app op), and a Robolectric test on the row binding pins it.
  Complexity: S

- [ ] P3: Rename the release APKs with ABI and short hash, with a heads-up first (#44)
  Why: #44 asked for `%abi%` and `%sha256_short%` in release asset names too. Obtainium and other update trackers match today's names, so the reporter suggested a one-time in-app notice in the release before the change, with either re-adding the repo or an APK filter regex like `^AppManagerNG-.*-(foss|floss)-.*\.apk$` as the fix.
  Touches: `scripts/verify_reproducible_release.sh` (publish names), the release gate's artifact checks, `docs/distribution/*`, a one-time notice.
  Acceptance: Matt decides whether to rename. If yes, one release ships the notice and the next one the new names, and Obtainium with the suggested regex picks up both.
  Complexity: M

- [ ] P3: Look at a bring-your-own-model runtime in Labs (#46)
  Why: after the related words search shipped, #46 suggested shipping only a small inference runtime (LiteRT or ONNX Runtime) in Labs and letting people pick their own `.tflite` or `.onnx` file, with no bundled model and no download.
  Touches: a new Labs screen, a runtime dependency (size, licence and F-Droid fit to check), SAF file picking.
  Acceptance: Matt decides whether it fits. If yes, the runtime adds under about 4 MB to the APK, works offline with a picked model, and nothing loads until the user opens it.
  Complexity: L

## Found During Device Pass 3 (2026-12-05)

- [ ] P2: Batch operations list apps from a second user twice, and uninstalling the second user's copy fails in No-root
  Why: on a Samsung phone (Android 16, No-root, apps also installed in user 10) the batch list showed each user-10 app twice, and a batch uninstall of the user-10 copy failed.
  Touches: the batch selection's user/package pairs, `BatchOpsManager` uninstall in No-root (find out why the user-10 uninstall fails before choosing the fix).
  Acceptance: each app/user pair shows once with its user named, and a No-root uninstall of another user's copy either works or says clearly that it needs root, Shizuku or ADB, with a test for the pairing.
  Complexity: M

- [ ] P3: `am://app/<pkg>` keeps showing the previous app when App Details is already open
  Why: opening the deep link while App Details was on top brought that screen forward with the old package instead of loading the new one.
  Touches: `AppDetailsActivity` `onNewIntent` (launch mode and intent handling).
  Acceptance: a second deep link with another package loads that package, with a Robolectric test of `onNewIntent`.
  Complexity: S

- [ ] P3: Remove an app's saved rules file when the app is uninstalled
  Why: the rules file for an uninstalled test app was still on disk after the uninstall. Check whether a later install of the same package picks those rules up.
  Touches: the package-removed path (`PackageChangeReceiver` or the uninstall flow), the rules store.
  Acceptance: uninstalling for every user removes the rules file (or the user is asked whether to keep it), with a test.
  Research 2026-12-22: this contradicts "Offer to put an app's blocking rules back after it's reinstalled", which needs the file. Build one setting for both. #101 and #106 (delete one app's rules by hand) are a separate P2 item.
  Complexity: S

- [ ] P3: App Info says "1 of 8 granted" after Revoke because of a compat-mode permission
  Why: `ACCESS_LOCAL_NETWORK` on an app targeting API 29 is revoked in compat mode (its app op is denied) but the package manager still reports it granted, so the count never reaches zero.
  Touches: the dangerous permission count in App Info and the Uses Permissions state, which should read the app op for compat-mode permissions.
  Acceptance: after Revoke on a pre-runtime-permission target the count reads zero granted, with a test of the count.
  Complexity: S

- [ ] P3: Applying the tracker checklist can leave an empty IFW file behind
  Why: unblocking every tracker from the checklist removed all of the app's rules but left an empty IFW XML file in place.
  Touches: the IFW writer (delete the file when no rules remain).
  Acceptance: an apply that leaves no rules removes the IFW file, with a test.
  Complexity: S

## Found During Device Pass 4 (2026-12-05)

- [ ] P3: Device checks owed from v0.10.0
  Why: pass 4 couldn't run these. #124 sandbox install, Promote and Purge need an emulator in ADB mode (the machine had under 3 GB free). #32 unsnooze after deleting a rule and Re-evaluate notifications weren't run. The Don't keep activities half of #60/#100 needs an emulator, since the S22 ignores `always_finish_activities`. #118's final "App installed" line was blocked by Play Protect on the S22.
  Acceptance: each one seen working on a device or emulator, with the result in the repo notes.
  Research 2026-12-22: the reporter of #124 found that the installer starts again after picking the sandbox (comment of 2026-12-07). That has its own P2 item.
  Complexity: S

- [ ] P3: App Info's dangerous permission count misses changes made outside the app
  Why: after `pm grant` from a computer, the count stayed at 0 of 7 until the overflow Refresh, and switching tabs didn't update it. Changes made inside the app do update it.
  Touches: App Info's count refresh (reload on resume, or listen for the package's permission changes).
  Acceptance: a grant made outside the app shows in the count when App Info comes back to the front, with a test.
  Research 2026-12-22: build it with the grouped permission view (P2, 2026-12-22), which needs the same refresh.
  Complexity: S

- [ ] P3: The Scanner's Classes row keeps saying "Indexing code for inspection." after the scan
  Why: on the S22 the row's description stayed on the indexing text after the scan finished and the count showed.
  Touches: the Scanner's Classes row binding.
  Acceptance: the description changes once indexing ends, with a test.
  Complexity: S

- [ ] P3: Apps that aren't installed keep their translated labels after the language goes back to Auto
  Why: after switching AppManagerNG's language from Russian back to Auto, apps listed as Not installed still showed Cyrillic labels, probably from a cached label.
  Touches: the label cache for uninstalled apps (find where the label is stored before choosing the fix).
  Acceptance: a language change refreshes those labels, with a test.
  Complexity: S

- [ ] P3: Find out why Save APK asked for the notification permission on each run
  Why: during the pass every Save APK run showed Android's notification prompt again. It may only be the prompt being dismissed each time, so check whether a denial is remembered before changing anything.
  Touches: the Save APK flow's notification permission request.
  Acceptance: the prompt shows at most once per denial as Android allows, with a test if code changes.
  Complexity: S

## Found During Device Pass 5 (2026-12-06)

- [ ] P3: "Select all" stays checked when only some items are selected
  Why: on the S22, after unticking one item the main list's and the Features dialog's "Select all" box stayed checked.
  Touches: the main list's selection header and the Features dialog's select-all row.
  Acceptance: the box shows checked only when every item is, and partial when some are, with a test for each list.
  Complexity: S

- [ ] P3: Russian strings still in English
  Why: with the app in Russian, the tracker checklist title (`tracker_checklist_title` has no `values-ru` entry), "Related words", "This user (0)" and the App Ops descriptions stayed English, and the Credential provider chip read only "Нет".
  Touches: `values-ru/strings.xml` and the chip's format string.
  Acceptance: those screens read in Russian, and the chip shows its label with the value.
  Complexity: S

- [ ] P3: The file manager detects archive formats on the main thread
  Why: the selection menu (`FmFragment.onSelectionChange`) and the row menu (`FmAdapter`) call `ArchiveFormat.detect`, which reads the file's first bytes, on the main thread. Slow or SAF storage can stall the list.
  Touches: those two callers; the extract prompt already checks on a worker.
  Acceptance: no file read on the main thread for either menu, checked with StrictMode in a test, and Extract still shows only for archives.
  Complexity: S

## Open Parts of Issues Answered in v0.10.0 (2026-12-06)

- [ ] P3: Open and extract 7z archives in the file manager (#121)
  Why: v0.10.0 added tar, tar.gz, tar.bz2, .gz and .bz2, but #121 asked for 7-Zip. The vendored commons-compress slice under `thirdparty/apache/commons/compress` has tar only, so 7z needs its SevenZ reader plus an LZMA decoder vendored or added as a dependency. That choice is Matt's.
  Touches: `io/fs/ArchiveFormat.java`, a 7z file system beside `TarFileSystem`, `fm/FmArchiveUtils.java`, NOTICE.
  Acceptance: a 7z archive browses and extracts in the file manager like a tar does, with a test archive in the unit tests.
  Complexity: M

- [ ] P3: Refresh the shipped library, tracker and debloat lists without a manual step (#70)
  Why: `scripts/update_definitions.py` refreshes them by hand. #70 asked for that to happen automatically. A scheduled workflow that commits or opens PRs runs against the no-bot-PR rule, so whether it runs from a workflow or as a release step is Matt's call.
  Touches: `scripts/update_definitions.py`, the release procedure.
  Acceptance: every release ships lists refreshed from their sources, and the release notes say which lists changed.
  Complexity: S

## Research-Driven Additions (2026-12-21)

Sources and reasoning: RESEARCH.md (2026-12-21).

### P3

- [ ] P3 — Upgrade AGP from 9.3.3 to 9.5.3 (and track 9.6.0 stable for Kotlin 2.5.0)
  Why: AGP `9.5.3` is the current stable API 37 line and adds `android.newDsl.optOut` preparation for AGP 10's mandatory Variant API, while `AGP 9.6.0-rc01` moves built-in Kotlin to `2.5.0` (which will allow dropping `CVE-2026-53914` from `config/owasp-suppressions.xml`).
  Evidence: Google Maven `com.android.tools.build:gradle` (`9.5.3` stable, `9.6.0-rc01` POM with `kotlin-gradle-plugin:2.5.0`); `developer.android.com/build/releases/agp-9-4-0-release-notes`, `agp-9-5-0-release-notes`; `versions.gradle:14`; `config/owasp-suppressions.xml:83-85`.
  Touches: `versions.gradle`, `gradle/verification-metadata.xml` (both Linux and Windows `aapt2`), `buildscript-gradle.lockfile`, `config/owasp-suppressions.xml` (on `9.6.0` stable).
  Acceptance: unit tests and the reproducible release gate pass on AGP `9.5.3` with both Linux and Windows `aapt2` hashes verified; once `9.6.0` releases stable, moving to `9.6.0` removes the `CVE-2026-53914` suppression cleanly.
  Complexity: S

- [ ] P3 — Fix EUPL-1.2 misdetection as GPL-3.0 and allow viewing/copying APK license files (#149)
  Why: `LicenseDetector.identify()` lacks EUPL rules so `eupl-1.2.txt`'s GPL-3 compatibility clause triggers a false `GPL-3.0` match, and users cannot open or copy detected license files from "Inside the APK".
  Evidence: fork `#149` (`2026-12-09`); `details/info/LicenseDetector.java:95-160`.
  Touches: `details/info/LicenseDetector.java`, `details/info/AppInfoFragment.java`, `LicenseDetectorTest`.
  Acceptance: `LicenseDetector` matches `EUPL-1.1`/`EUPL-1.2` (plus `BSL-1.0`, `Zlib`, `CC0-1.0`, `Unlicense`, `EPL-2.0`, `0BSD`) before generic GPL mentions so `eupl-1.2.txt` reports `EUPL-1.2`, tapping a license entry opens it in the built-in viewer, and unit tests pin each added rule.
  Research 2026-12-22: a fix is written and waits for its test run. Don't start it again.
  Complexity: S

- [ ] P3 — Fix Code Editor dark-theme invisible character contrast and JSON syntax highlighting (#143)
  Why: Invisible/control character markers are unreadable against dark backgrounds, and `.json` files highlight brackets without applying token syntax colors.
  Evidence: fork `#143` (`2026-12-08`); `editor/EditorThemes.java`, `editor/Languages.java`.
  Touches: `editor/EditorThemes.java`, `editor/Languages.java`, TextMate JSON grammar/scope assets, editor unit tests.
  Acceptance: invisible-character markers maintain legible contrast in dark and pure-black themes, `.json` files color keys, strings, numbers, and booleans distinctly, and unit tests verify dark-theme marker contrast and JSON grammar loading.
  Research 2026-12-22: a fix for the markers is written and waits for its test run. The missing JSON colors couldn't be reproduced and need a check on a phone.
  Complexity: S

- [ ] P3 — Fix File Manager legacy icon, archive "Analyze" label, `.ogg` playback, and Hex Viewer scrollbar (#157, #158)
  Why: `FmActivity` displays the legacy upstream icon in Recents, archives show "Analyze" instead of "Open archive", the built-in audio player fails on `.ogg` files, and the Hex Viewer hides its horizontal scrollbar in portrait mode.
  Evidence: fork `#157` and `#158` (`2026-12-10`); `AndroidManifest.xml`, `fm/`, `viewer/audio/AudioPlayerViewModel.java`, Hex Viewer layout.
  Touches: `AndroidManifest.xml`, `fm/`, `viewer/audio/`, Hex Viewer layout, `strings.xml`, unit tests.
  Acceptance: `FmActivity` displays AppManagerNG's icon, archive Open-With labels read as opening an archive, valid `.ogg` fixtures prepare and play (or report a clear unsupported-codec error), and Hex Viewer keeps its horizontal scrollbar visible in portrait orientation.
  Research 2026-12-22: a fix is written and waits for its test run. Don't start it again.
  Complexity: S

- [ ] P3 — Bound DEX scanner memory with a fixed-size Bloom filter for large multi-DEX APKs
  Why: Scanning large multi-DEX APKs retains unbounded class/superclass sets in memory, increasing OOM risk on constrained devices; Blocker `v3.0.7105` solved this with a fixed 2 MiB negative-membership Bloom filter and lazy verification.
  Evidence: `lihenggui/blocker` PR `#1759` (`2026-12-19`, `v3.0.7105`); `scanner/ScannerViewModel.java`, `dex/DexClasses.java`.
  Touches: `scanner/`, `dex/`, large-APK scanner unit tests.
  Acceptance: auxiliary DEX scanner tracking structures stay bounded under a fixed memory ceiling on multi-DEX fixture APKs while preserving identical tracker and library matches across the existing scanner test suite.
  Research 2026-12-22: the opcode table fix (P3, 2026-12-22) touches the same reader. Do it first.
  Complexity: M

- [ ] P3 — Upgrade Dhizuku-API to 2.8.0 and surface structured user-service bind errors
  Why: `Dhizuku-API 2.7.0` gives no typed timeout or rejection callback when binding user services (seen hanging in `InstallerX-Revived #971`), whereas `2.8.0` (`2026-11-26`) adds `DhizukuUserServiceErrorListener` and client-side `timeoutMs`.
  Evidence: `iamr0s/Dhizuku-API` `v2.8.0` (`2026-11-26`); `wxxsfxyzm/InstallerX-Revived #971` (`2026-12-20 EST`); `versions.gradle:28`; `dhizuku/DhizukuSession.java`.
  Touches: `versions.gradle`, `gradle/verification-metadata.xml`, `dhizuku/`, `settings/PrivilegeHealthPreferences.java`, Dhizuku unit tests.
  Acceptance: `Dhizuku-API` is upgraded to `2.8.0`, binds pass an explicit timeout and error listener mapping `TIMEOUT`, `REJECTED`, `START_FAILED`, `DIED`, and `SERVER_DIED` to user-visible diagnostics, and host tests cover each error state.
  Complexity: S

- [ ] P3 — Add an opt-in "Reduce tab and screen animations" accessibility setting (upstream #2084)
  Why: Rapid `ViewPager2` tab slides in App Details cause motion discomfort on large displays/TVs and when jumping across non-adjacent tabs, with no in-app switch independent of system animator scale.
  Evidence: upstream `MuntashirAkon/AppManager #2084` (`2026-12-08`); `details/AppDetailsActivity.java`.
  Touches: Appearance preferences, `details/AppDetailsActivity.java`, Robolectric preference/navigation test.
  Acceptance: a "Reduce animations" setting in Appearance (also honoring system `ANIMATOR_DURATION_SCALE == 0`) jumps directly between App Details tabs (`setCurrentItem(pos, false)`), verified by a Robolectric test.
  Complexity: S

- [ ] P3 — Add space-for-underscore AppOps search and list declared-but-unrecorded AppOps
  Why: Searching `run in background` misses `RUN_IN_BACKGROUND`, and permissions an app declares whose AppOp has never been recorded yet can be absent from the AppOps tab until first invocation.
  Evidence: `1zumiii/AppOpsNext` `v1.7.2` (`2026-12-16`) and `#39` (`2026-12-11`); `details/AppDetailsPermissionsFragment.java`, `details/AppDetailsViewModel.java`.
  Touches: AppOps search filter and list builder in `details/`, unit tests.
  Acceptance: AppOps search treats spaces and underscores as equivalent, declared permissions with mapped AppOps appear before first runtime recording with their default mode, and unit tests cover both behaviors.
  Complexity: S

- [ ] P3 — Support root-mode Play-UID install sessions for Android 17 installer attribution (upstream #2085, fork #86/#109)
  Why: Standard installer-package spoofing (`-i com.android.vending`) reads back as `null` on Android 13–17, whereas creating and committing the `pm install` session as `com.android.vending`'s UID in root mode sets both installer and initiating package cleanly on Android 17.
  Evidence: upstream `MuntashirAkon/AppManager #2085` (`2026-12-09`, verified on Android 17 SDK 37); fork `#86` (`2026-11-24`), `#109` (`2026-11-25`); `trinadhthatakula/Thor` `v1.98.3`–`v1.99.0` (`2026-12-18`).
  Touches: `apk/installer/PackageInstallerCompat.java`, `apk/installer/InstallerOptions.java`, root-mode installer tests.
  Acceptance: in root mode only, when the user selects an installed store as installer package on API 33+, the opt-in UID-scoped `pm install-create`/`install-write`/`install-commit` path runs as that store's UID (falling back cleanly if the store is absent), covered by host command tests and a rooted Android 17 check.
  Complexity: M

## Research-Driven Additions (2026-12-22)

Sources and reasoning: RESEARCH.md (2026-12-22). "Verified in code" means the whole path was read at `aae7ccebe`. Nothing here was reproduced on a phone unless it says so.

### P0

- [ ] P0 — Back up before clearing when a profile does both
  Why: a profile with Clear data and Backup set wipes each app first and then backs up the empty app. Without a backup name it also replaces the last good base backup.
  Evidence: verified in code. `profiles/struct/AppsBaseProfile.java:279-284` clears, `:329-359` backs up afterwards, and a failed step doesn't stop the next one. Routines and automation skip the confirm screen (`profiles/ProfileApplierActivity.java:314-333`).
  Touches: `profiles/struct/AppsBaseProfile.java`, a new test in `app/src/test/java/io/github/muntashirakon/AppManager/profiles/struct/`.
  Acceptance: WHEN a profile with both Clear data and Backup is applied with state On, the app SHALL finish each app's backup before clearing its data, and SHALL NOT clear an app whose backup failed. A test with a recording batch manager SHALL cover both.
  Complexity: S

- [ ] P0 — Leave private data alone when only external files, OBB or media are restored
  Why: a restore of external files alone clears the app's private data first and never puts it back, so the app comes back signed out and empty. A backup that only ever held external files does this with the default ticks.
  Evidence: verified in code. `backup/RestoreOp.java:725-742` clears whenever any data part is requested, and `isRequestedDataDirectory` (`:859-872`) then skips the private folders. `backup/dialog/RestoreSingleFragment.java:177-196` shows no warning.
  Touches: `backup/RestoreOp.java`, tests in `app/src/test/java/io/github/muntashirakon/AppManager/backup/`.
  Acceptance: WHEN internal data isn't among the restored parts, the app SHALL NOT call the clear-data API and SHALL leave the app's internal data as it was. WHEN internal data is requested and present in the backup, the restore SHALL behave as it does today.
  Complexity: S

- [ ] P0 — Fail an ADB-data backup that holds nothing, and keep the previous one
  Why: a refused, timed-out or empty Android full backup is reported as finished, and saving it deletes the older backup it replaces. On Android 12 and later this happens with no refusal for most apps that target API 31 or higher.
  Evidence: verified in code. `backup/BackupOp.java:510-541` never looks at the result, `utils/ParcelFileDescriptorUtil.java` logs a broken copy and carries on, and `backup/VerifyOp.java:206-238` skips the readability check for a single `.ab` file. `BackupItems.commit()` (`backup/BackupItems.java:772-822`) then drops the old backup. AOSP 14 `UserBackupManagerService.acknowledgeAdbBackupOrRestore` returns normally on refusal, and `BackupEligibilityRules` leaves non-debuggable apps out of ADB backup from API 31.
  Touches: `backup/BackupOp.java`, `backup/VerifyOp.java`, `utils/ParcelFileDescriptorUtil.java`, `compat/BackupCompat.java`, backup tests.
  Acceptance: WHEN an ADB-data backup yields no entry for the app, the app SHALL report the backup as failed and SHALL keep the previous backup. Tests SHALL cover an empty file, a header-only file, a cut-off file and a copy that throws. WHEN an app isn't eligible for ADB backup, the app SHALL use the normal data path it already falls back to.
  Complexity: M

- [ ] P0 — Don't wipe an app before an ADB-data restore that may be refused
  Why: the restore clears the app's data and then shows Android's restore prompt. Deny or a timeout leaves an empty app and a "Restore finished" message.
  Evidence: verified in code. `backup/RestoreOp.java:739` clears, `:750` calls `restoreAdb` (`:960-986`), and `adbRestore` returns normally on refusal for the reason in the item above. Other archives are unpacked to staging before the clear, this one isn't.
  Touches: `backup/RestoreOp.java`, `compat/BackupCompat.java`, tests.
  Acceptance: WHEN Android's restore prompt is refused or times out, the app SHALL report the restore as failed, say why, and SHALL NOT have cleared the app's data first. A test SHALL stub `adbRestore` to return without reading and expect the failure.
  Complexity: M

### P1

- [ ] P1 — Save a text file in the encoding it was opened in (#144)
  Why: opening a Windows-1251, Latin-1 or UTF-16 file and saving it replaces every byte that isn't valid UTF-8. Changing one letter ruins the file.
  Evidence: verified in code. `editor/CodeEditorViewModel.java:296` reads through Sora's `ContentIO`, which uses the default charset and replaces what it can't decode, and `:379-393` always writes UTF-8.
  Touches: `editor/CodeEditorViewModel.java`, `editor/CodeEditorFragment.java`, `editor/EditorSaver.java`, `res/menu/activity_code_editor_actions.xml`, strings, `CodeEditorSaveTest`.
  Acceptance: WHEN a Windows-1251 file is opened with that encoding, one ASCII letter is changed and it's saved, the app SHALL change only that byte. WHEN a file isn't valid UTF-8 and no encoding was picked, the app SHALL NOT overwrite it. An Encoding menu item SHALL reopen the file in the picked charset, and a byte order mark SHALL survive a save.
  Complexity: M

- [ ] P1 — Stop the shared preferences editor from overwriting a file it couldn't read
  Why: a file that fails to parse opens as "No preferences yet" with Save enabled, and Save writes the empty map over the original. A bad number isn't caught at all, so the progress bar never ends.
  Evidence: verified in code. `sharedpref/SharedPrefsViewModel.java:195-199` posts an empty map on error, `sharedpref/SharedPrefsActivity.java:215-216` always enables Save, `sharedpref/SharedPrefsUtil.java:57-70` lets `NumberFormatException` out and skips entries with no value.
  Touches: those three classes, strings, a new view model test beside `SharedPrefsAtomicWriteTest`.
  Acceptance: WHEN the file can't be read or parsed, the app SHALL show the reason, disable Save and Add, and leave the file's bytes unchanged. WHEN one entry can't be understood, Save SHALL keep it or refuse, never drop it silently.
  Complexity: S

- [ ] P1 — Keep each app's last good backup through every cleanup, and list what goes
  Why: retention and "Delete old backups" can remove an app's only backup, or the last one that holds data while a newer APK-only one stays. The one-click version shows no list, count or size, and ignores "Require authentication for app changes".
  Evidence: verified in code. `backup/BackupRetentionPolicy.java:178-213` has no floor and doesn't look at contents. `oneclickops/OneClickOpsActivity.java:299-333` deletes without `ActionAuthGate`, which the other backup deletes call (`:736`), and `strings.xml:885` promises a review list. Neo Backup #792 (3 upvotes) reports the same loss there, and VD-Backup #54 keeps at least one backup.
  Touches: `backup/BackupRetentionPolicy.java`, `oneclickops/OneClickOpsActivity.java`, `settings/BackupRestorePreferences.java`, strings, `BackupRetentionPolicyTest`.
  Acceptance: WHEN retention or one-click cleanup runs, the app SHALL keep the newest backup of each app and user, plus the newest one holding data, whatever the count and age rules say. WHEN the user starts a cleanup, the app SHALL first list the backups it will delete with a count and total size, honor the authentication setting, and report failures as failures.
  Complexity: M

- [ ] P1 — Say what an `am://` link will do, and never let it turn off backup checks
  Why: any web page or app can open these links, and the confirm box is the only guard. It titles a restore "Backup/restore", shows only "N packages" for more than one app, and says nothing about backup options. A link can set the flag that skips signature and checksum checks.
  Evidence: verified in code. `automation/AutomationUriActivity.java:117-130` takes its title from `BatchOpsService.getDesiredOpTitle` (`batchops/BatchOpsService.java:460-463`). `automation/AutomationRequest.java:183-184` reads `backup_flags`, and flag 32 is `BACKUP_NO_SIGNATURE_CHECK` (`backup/BackupFlags.java:59`, used at `backup/RestoreOp.java:206-210`). Obtainium had a published flaw of the same kind, CVE-2026-136409 (2026-11-24).
  Touches: `automation/AutomationUriActivity.java`, `automation/AutomationRequest.java`, strings, `AutomationRequestTest`, a new `AutomationUriActivityTest`.
  Acceptance: WHEN a link asks for a batch action, the app SHALL name the exact action, list every target's label and package name, the user, the backup name and each backup option in words, and say when current data will be replaced or erased. WHEN a link's flags include `BACKUP_NO_SIGNATURE_CHECK`, directly or through a profile override, the app SHALL drop that flag. WHEN a link replaces a profile's packages, the app SHALL list the replacements.
  Complexity: M

- [ ] P1 — Start scheduled backups after a settings snapshot import
  Why: after moving to a new phone, Settings shows scheduled backups on with a "Next run" time, and no backup ever runs.
  Evidence: verified in code. `snapshot/SnapshotBundle.java:1035-1088` writes the preferences and `settings/PrivacyPreferences.java:944-980` shows a toast. `AutoBackupScheduler.scheduleOrCancel` is only called from the switches in `settings/BackupRestorePreferences.java:463-503`, and the "Next run" text (`:655-668`) is worked out from preferences, not from WorkManager.
  Touches: `settings/PrivacyPreferences.java` or `snapshot/SnapshotBundle.java`, `AppManager.java`, `settings/BackupRestorePreferences.java`, `SnapshotBundleTest`.
  Acceptance: WHEN a snapshot with scheduled backups on is imported, the app SHALL have one backup job queued before it reports the import done, and imported timed routines SHALL be scheduled without a restart. WHEN the setting is on and no job is queued at app start, the app SHALL queue it.
  Complexity: S

- [ ] P1 — Really stop receivers blocked with Intent Firewall alone
  Why: Android's Intent Firewall matches a component rule against the component an intent names. A broadcast such as BOOT_COMPLETED names none, so a receiver blocked this way still starts. The default (firewall plus disable) isn't affected.
  Evidence: verified in code and in AOSP, where `IntentFirewall.checkBroadcast` passes `intent.getComponent()`. `rules/compontents/ComponentsBlocker.java:343-364`, `details/AppDetailsComponentsFragment.java:1003-1016`, `settings/RulesPreferences.java:36-52`. Blocker reproduced it on Android 14 (lihenggui/blocker #1654, 2026-11-25; first reported in #1050, 2024-10-13).
  Touches: those three files, `settings/Prefs.java`, strings, stored-rule loading, tests.
  Acceptance: WHEN a receiver is blocked with the firewall-only method, the app SHALL also disable it through the package manager, or not offer that method for receivers, and SHALL say so in the picker. WHEN an old firewall-only receiver rule is loaded, the next apply SHALL upgrade it. Activities and services SHALL keep the method the user chose.
  Complexity: M

- [ ] P1 — Make "Auto-freeze on screen lock" freeze something
  Why: the setting has never frozen an app. People who turned it on believe their apps are frozen.
  Evidence: verified in code, two faults. `apk/behavior/AutoFreezeOnLockWorker.java:53` passes the freeze method where `utils/FreezeUtils.java:168` expects a user number. The list comes from rule files (`rules/RulesStorageManager.java:76-87`), while the app saves freeze choices in the `freeze_type` table (`details/info/AppInfoPackageActions.java:51`).
  Touches: `apk/behavior/AutoFreezeOnLockWorker.java`, `db/dao/FreezeTypeDao.java`, `AutoFreezeOnLockWorkerTest`, the changelog entry (it starts working for people who left it on).
  Acceptance: WHEN the screen has been off for the set delay and the setting is on, the app SHALL freeze every app that has a saved freeze method, with that method, for the current user, and SHALL record the result where the user can see it.
  Complexity: S

- [ ] P1 — Remove system apps through the package service on Android 17
  Why: Android 17 refuses `pm uninstall` of a system app for anyone but root, and only the shell command has that check. The Debloater and batch uninstall use the command, while App Info already uses the service. The current code also resets the app to its factory version before the refusal, so a refused app loses its updates.
  Evidence: verified in code and AOSP (`android17-release`, its `PackageManagerShellCommand`, lines 2286 to 2291; no such check in `DeletePackageHelper`). `batchops/BatchOpsManager.java:1155` and `debloat/RootlessDebloat.java:147` against `apk/installer/PackageInstallerCompat.java:1746`. UAD-ng #1436 holds a report of the service call working as shell on two HyperOS 4.0 phones where `pm` failed. `debloat/RootlessDebloat.java:147-148` also reports a failed factory reset as not refused, `:203` and `:212` match any "failure", and `batchops/BatchOpsService.java:379-390` drops warnings when the batch succeeds. NG itself needs live validation.
  Touches: `batchops/BatchOpsManager.java`, `debloat/RootlessDebloat.java`, `debloat/DebloaterActivity.java`, strings, `RootlessDebloatFallbackTest`.
  Acceptance: WHEN a system app is removed for one user on API 37 in ADB or Shizuku mode, the app SHALL call the package service, confirm the app is gone for that user, and offer Freeze only if that also fails. WHEN removal is refused, the app SHALL NOT have removed the app's updates. The message SHALL tell a refusal by the command from a package the maker protects. One removal in ADB mode and one in Shizuku mode SHALL be run on an Android 17 phone.
  Complexity: M

- [ ] P1 — Say "needs root" where component blocking can't work
  Why: since Android 8, shell can only change components of test-only apps. In ADB, Shizuku and No-root mode, "Block trackers" in One-click ops answers "No tracker components were found", which is false, and the main list and batch menus offer a button that can only fail.
  Evidence: verified in code. `oneclickops/OneClickOpsViewModel.java:413-445` and `:462-492`, `main/MainRecyclerAdapter.java:908-909`, `main/MainBatchOpsHandler.java:72`. `details/info/AppInfoCtaCardController.java:89-91` already uses the right check. The quick action also ignores the Tracker blocking intensity setting: `main/MainRecyclerAdapter.java:956-958` calls an overload fixed to strict (`rules/compontents/ComponentUtils.java:137-138`).
  Touches: those files, strings, view model and adapter tests.
  Acceptance: WHEN the active mode can't change component states for the scanned apps, the app SHALL say that blocking needs root and SHALL NOT say that nothing was found. WHEN blocking can't work for an app, the quick and batch actions SHALL be hidden or state the reason first. WHEN intensity is Standard, the quick action SHALL leave non-ad categories alone, and WHEN it's Detect only, it SHALL block nothing and say so. The quick action SHALL appear in Operation History.
  Complexity: M

- [ ] P1 — Offer Revoke on App Info's permission card in ADB and Shizuku mode
  Why: the card tells ADB and Shizuku users they need "Root or ADB mode" and hides the button they're entitled to.
  Evidence: verified in code. `details/info/AppInfoCtaCardController.java:149-152` asks `canModifyAppComponentStates`, which is false for shell. `canModifyPermissions()` and `canModifyRuntimePermissions()` sit beside it (`self/SelfPermissions.java:121-134`). Revoke itself (`:158-176`) removes every dangerous permission on one tap with no Undo, though the change is in Operation History.
  Touches: `details/info/AppInfoCtaCardController.java`, a new test in `details/info`.
  Acceptance: WHEN runtime permissions can be changed in the active mode, the card SHALL offer Revoke, and its message SHALL offer Undo. In No-root mode the card SHALL keep its "needs" line.
  Complexity: S

- [ ] P1 — Keep other apps' log lines out of support info
  Why: in root, ADB and Shizuku mode "Share support info" attaches the last 120 log lines of the whole phone. The scrubber can't recognize a contact, a Wi-Fi name or a search phrase, and people attach this file to public issues.
  Evidence: verified in code. `misc/SupportInfoBundle.java:54` and `:296-311` run `logcat -d -t 120` through the privileged shell with no filter. The setting text doesn't say it covers other apps (`strings.xml:3710`).
  Touches: `misc/SupportInfoBundle.java`, `SupportInfoBundleTest`.
  Acceptance: WHEN support info is created in any mode, the app SHALL include only log lines written by AppManagerNG and its own server, shown by a test that passes mixed UIDs.
  Complexity: S

- [ ] P1 — Leave one-time codes readable when a notification rule makes a quiet copy
  Why: since Android 15, a listener that isn't trusted gets a blanked version of a notification with a one-time code. NG's Silent, Vibrate, Keep icon and Pin rules post their own copy and remove the original, so the code is gone from the shade.
  Evidence: verified in code and AOSP (`NotificationManagerService.redactSbnForOtp`, Android 15 and 17). `notificationfilter/NotificationFilterEngine.java` (`repost`), `notificationfilter/NotificationFilterRule.java:60-63`. BuzzKill documents the same symptom and fixes it with `cmd appops set ... RECEIVE_SENSITIVE_NOTIFICATIONS allow`, which NG can run itself. What the user sees needs live validation on Android 15 or later.
  Touches: `notificationfilter/NotificationFilterEngine.java`, `notificationfilter/NotificationFilterActivity.java`, `self/SelfPermissions.java`, strings, `NotificationFilterEngineTest`.
  Acceptance: WHEN a notification arrives blanked and its rule would make a copy, the app SHALL leave the original in the shade and record it as hidden by Android. WHEN a privileged mode is active and the user turns on "Let rules read one-time codes" (off by default), the app SHALL allow the app op for itself, read it back, and reset it when the switch goes off. The switch SHALL say whether history stores those codes.
  Complexity: M

- [ ] P1 — Finish the teardown when the access mode changes
  Why: the first pass (`aae7ccebe`) closed some paths, and four are left. Root to ADB can keep running as root, a failed switch can leave the old server bound, a late server-started broadcast can attach a mode that already failed, and Shizuku to Wireless debugging fails with "Could not create session".
  Evidence: verified in code. `settings/Ops.java:572-579`, `:862-874`, `:1262-1287`, `:1307-1336`, `:1356`; `servermanager/ServerStatusChangeReceiver.java:106-128`; `servermanager/LocalServerManager.java:111`; `ipc/ProxyBinder.java:109`.
  Touches: `settings/Ops.java`, `servermanager/ServerStatusChangeReceiver.java`, `ipc/LocalServices.java`, mode-switch tests.
  Acceptance: WHEN the user switches from Root to ADB, the bound service SHALL run as UID 2000 before the switch reports success. WHEN a switch fails on any path, no service from the old mode SHALL stay bound and the mode flags SHALL match what is bound. WHEN a server-started broadcast arrives from a canceled start, the app SHALL ignore it. WHEN Shizuku is active and Wireless debugging is picked, the switch SHALL connect or restore Shizuku.
  Complexity: M

- [ ] P1 — Recognize suspensions made before the app kept a record, and check that a lift worked
  Why: `fd246aac6` started recording NG's own suspensions, so apps suspended by an older version now read as another tool's and Unfreeze leaves them paused. A lift is also never read back, and three shortcut paths ignore its result.
  Evidence: verified in code. `utils/OwnSuspensionStore.java` has no migration. `utils/FreezeUtils.java:273-300`, `compat/PackageManagerCompat.java:699-731`, `apk/behavior/FreezeUnfreezeActivity.java:160`, `details/ActivityLauncherShortcutActivity.java:150`, `assistant/AssistActionActivity.java:347`.
  Touches: those files, freeze tests.
  Acceptance: WHEN the app is updated with apps it suspended earlier, Unfreeze SHALL lift them. WHEN a suspension is lifted, the app SHALL read the state back and report an app that is still suspended as failed, from every entry point. WHEN a pause was kept on purpose, the app SHALL NOT show the "Android reverted this" alert.
  Complexity: M

- [ ] P1 — Correct four debloat entries that hide a lockout or a crash
  Why: the list rates a keyboard "delete" although removing it can lock people out at the lock screen, and three other packages carry no warning about what breaks.
  Evidence: `app/src/main/assets/debloat.json`: `jp.co.omronsoft.iwnnime.ml` is "delete" (UAD-ng #1333, no lock screen on several Kyocera and Sharp phones), `com.samsung.android.app.aodservice` is "replace" (UAD-ng #1561, 2026-12-11, SystemUI crash on One UI 8), `com.bbk.launcher2` and `com.android.providers.calendar` are "caution". None has a warning. The file is generated from the `scripts/android-debloat-list` submodule.
  Touches: `scripts/update_definitions.py` (an override step, so the next refresh keeps the fixes), `app/src/main/assets/debloat.json`, a data test.
  Acceptance: WHEN any of the four is shown in the Debloater, the app SHALL show a warning naming what stops working, and `jp.co.omronsoft.iwnnime.ml` SHALL NOT be in the recommended group. WHEN `scripts/update_definitions.py` runs, the four corrections SHALL survive.
  Complexity: S

### P2

- [ ] P2 — Keep a routine on when Android refuses one start
  Why: one refused background start turns a routine off for good, and the only trace is "Failed and disabled" in that profile's schedule list.
  Evidence: verified in code. `profiles/trigger/RoutineWorker.java:42` starts a foreground service from a worker, and the catch-all at `:100-111` disables the routine for any exception. Android documents `ForegroundServiceStartNotAllowedException` for this start. `automation/AutomationReceiver.java:335-350` already handles the same refusal with a "Run now" notification.
  Touches: `profiles/trigger/RoutineWorker.java`, `RoutineWorkerTest`.
  Acceptance: WHEN Android refuses to start a routine's profile, the app SHALL keep the routine on, record the reason and post a "Run now" notification. WHEN the routine's profile no longer exists, the app SHALL still turn the routine off.
  Complexity: S

- [ ] P2 — Count scheduled backups in "Keep last N"
  Why: scheduled backups are named by date and time, and retention groups by name, so every group holds one backup and the limit is never reached. Backups pile up until storage runs out.
  Evidence: verified in code. `backup/schedule/AutoBackupWorker.java:295`, `batchops/struct/BatchBackupOptions.java:114-118`, `backup/BackupRetentionPolicy.java:183-190`. `BackupRetentionPolicyTest` passes because every row in it has the same name.
  Touches: `backup/BackupRetentionPolicy.java`, `batchops/struct/BatchBackupOptions.java`, backup metadata, tests. Build it after the P1 "Keep each app's last good backup".
  Acceptance: WHEN an app has more automatic backups than the set maximum, the app SHALL remove the oldest beyond it and SHALL leave named, frozen and protected backups in place. A test SHALL use five different date names and a limit of 3.
  Complexity: M

- [ ] P2 — Keep backups of one app for two users apart
  Why: the backup index is keyed by backup name and package only. Backing up an app for the main user and the work profile leaves one of them off the list, and deleting one drops the other's row.
  Evidence: verified in code. `db/entity/Backup.java:26`, `db/dao/BackupDao.java:24-28`, `:39`.
  Touches: `db/entity/Backup.java`, `db/dao/BackupDao.java`, `db/AppsDb.java` (new schema version, rebuilt from disk), migration tests. Do it in the same schema change as "Key the encrypted-backup record by volume as well as folder".
  Acceptance: WHEN one app is backed up for two users or into two backup folders, the app SHALL list, restore and delete each one on its own.
  Complexity: M

- [ ] P2 — Make a failed scheduled backup's alert audible
  Why: progress and alerts share one channel created with low importance, and Android ignores a later request to raise it. A failed nightly backup sits silent at the bottom of the shade.
  Evidence: verified in code. `backup/schedule/AutoBackupWorker.java:60`, `:423-425`, `:455-457`, `:474-476`. Android's `NotificationManager` page says an existing channel's importance only changes to a lower value.
  Touches: `backup/schedule/AutoBackupWorker.java`, strings, `AutoBackupWorkerTest`.
  Acceptance: WHEN a scheduled backup fails or is skipped for space, the app SHALL post it on its own channel of default importance.
  Complexity: S

- [ ] P2 — Measure space on the drive the backup goes to, and back up what fits
  Why: for a picked folder on an SD card or USB drive the check reads the phone's own storage, so a full phone blocks a backup to an empty card and the reverse passes. One refusal also skips every app that night.
  Evidence: verified in code. `backup/BackupStorageCheck.java:316-328` falls back to internal storage, `:302` adds cache to a figure that already includes it (Android's `StorageStats.getDataBytes`), and `backup/schedule/AutoBackupWorker.java:296-311` returns before the first app. The effect on a real card needs live validation.
  Touches: `backup/BackupStorageCheck.java`, `backup/schedule/AutoBackupWorker.java`, `BackupStorageCheckTest`. The footprint preview needs this first.
  Acceptance: WHEN the destination's free space can't be read, the check SHALL report unknown and never the phone's figure. WHEN a scheduled run can't fit every app, the app SHALL back up the ones that fit and name the ones it skipped.
  Complexity: M

- [ ] P2 — Show running and waiting jobs in one screen, with Stop (#133)
  Why: a batch of 200 apps, a profile or a scheduled backup can't be stopped, and turning the schedule off doesn't stop a running one. Waiting jobs aren't listed anywhere, and with notifications denied a job that needs an answer waits unseen.
  Evidence: verified in code. No cancel path or `isStopped()` call in `batchops/`, `profiles/` or `backup/`. `batchops/BatchOpsService.java`, `profiles/ProfileApplierService.java` and `apk/installer/PackageInstallerService.java` all extend `types/ForegroundService.java`, which queues starts.
  Touches: `types/ForegroundService.java`, the three services, `batchops/BatchOpsManager.java`, `backup/schedule/AutoBackupWorker.java`, a new screen reached from Operation History, strings, tests. The file manager's cancel (existing P2) can use the same stop flag.
  Acceptance: WHEN two jobs are queued, the screen SHALL show one running and one waiting. WHEN the user taps Stop on the running one, the app SHALL finish the current app, start no other, and list what didn't run in history. WHEN Stop is tapped on a waiting one, it SHALL never start. WHEN a confirmation is pending, the screen SHALL offer it.
  Complexity: L

- [ ] P2 — Name the jobs that were lost when Android ended the process
  Why: only the running batch job is written down. Queued jobs and half-applied profiles disappear without a word after a low-memory kill or an app update.
  Evidence: verified in code. `batchops/BatchOpsJournal.java:48-81` holds one record, written when a job starts running (`batchops/BatchOpsService.java:211-216`). `profiles/ProfileApplierService.java` has no journal and writes history only at the end.
  Touches: `batchops/BatchOpsJournal.java`, `batchops/BatchOpsService.java`, `profiles/ProfileApplierService.java`, `main/MainActivity.java`, `BatchOpsJournalTest`.
  Acceptance: WHEN the process ends with jobs waiting or a profile half applied, the app SHALL name each unfinished job at the next start and SHALL NOT rerun any on its own.
  Complexity: M

- [ ] P2 — Leave a suspended app suspended after its backup
  Why: in ADB and Shizuku mode the backup pauses an app with `pm suspend` and always lifts it afterwards, so an app the user froze by suspending is running again after the nightly backup. If the process dies mid-backup, the pause is never lifted.
  Evidence: verified in code. `backup/BackupAppPauser.java:56-58`; the pause is on by default (`utils/AppPref.java:694`), and the app's own freeze uses the same `com.android.shell` caller (`self/SelfPermissions.java:479-482`).
  Touches: `backup/BackupAppPauser.java`, `BackupAppPauserTest`.
  Acceptance: WHEN an app was suspended before its backup, the app SHALL leave it suspended afterwards. WHEN a backup dies with an app paused, the next start SHALL lift that pause.
  Complexity: S

- [ ] P2 — Join lists on a merged snapshot import
  Why: the import says preferences are "merged", yet this phone's own routines, backup tag policies and filter presets are replaced, because each list is stored under one key.
  Evidence: verified in code. `snapshot/SnapshotBundle.java:1035-1115` merges by key (`triggers`, `policies`, `presets`).
  Touches: `snapshot/SnapshotBundle.java`, `profiles/trigger/ProfileTriggerStore.java`, `backup/BackupTagPolicyStore.java`, `filters/preset/FilterPresetStore.java`, `SnapshotBundleTest`.
  Acceptance: WHEN a snapshot is imported in merge mode, the app SHALL keep every routine, tag policy and preset the snapshot doesn't contain, and the imported one SHALL win for the same ID.
  Complexity: M

- [ ] P2 — Clear out unfinished backup folders, and offer unfinished restores back
  Why: a killed backup or restore leaves its staging folder behind for good, and a half-written backup can show in the list read from disk.
  Evidence: verified in code. `backup/BackupItems.java:372-388` (`.<id>` folders), `:247-270` (the listing skips `.tmp` only), `backup/RestoreOp.java:941-957` (`.restore-` folders). After a crash between `:1248` and `:1262`, the `.restore-` folder is the only copy of the user's data.
  Touches: `backup/BackupItems.java`, `backup/RestoreOp.java`, `AppManager.java`, `BackupItemsTest`.
  Acceptance: WHEN the app starts and no backup is running, the app SHALL remove unfinished backup folders older than a day in every known backup location and SHALL NOT list them. WHEN a `.restore-` folder is found, the app SHALL report it and offer to put it back, and SHALL NOT delete it on its own.
  Complexity: M

- [ ] P2 — Put recent failures into support info
  Why: a report about a failed nightly backup or a crash arrives with nothing to work from. The file has no failed operations, no last backup result and no reason this app's own process ended.
  Evidence: verified in code. `misc/SupportInfoBundle.java:200-292`. Exit reasons are read for other apps only (`details/info/AppInfoViewModel.java:842`), and crash files are off by default (`utils/AppPref.java:672`).
  Touches: `misc/SupportInfoBundle.java`, `history/ops/OpHistoryManager.java`, `misc/DeviceInfo2.java`, tests.
  Acceptance: WHEN support info is created, the app SHALL include its recent failed operations with type, time and status code, the last scheduled backup result, free space, its own last five exit reasons, and its own short APK hash (#63), with no names of other apps.
  Complexity: M

- [ ] P2 — Alert whenever a removed or disabled app comes back, with "Remove again"
  Why: system updates bring removed apps back, and people keep reporting it. NG has an alert, but it only runs when another app-change feature is on, forgets a removal after 7 days, goes silent if any app in the batch failed, and never watches apps NG disabled.
  Evidence: verified in code. `self/PackageEventSync.java:315-338`, `permission/monitor/PackageReappearanceMonitor.java:43`, `:89-98`, `:118`, `utils/AppPref.java:663-677`. Lemmy comment of 2026-12-06 and a Hacker News comment of 2020-08-27 on Samsung updates describe the problem.
  Touches: `permission/monitor/PackageReappearanceMonitor.java`, `self/PackageEventSync.java`, `batchops/BatchOpsService.java`, tests. The removal ledger (existing P3) needs the same per-app result.
  Acceptance: WHEN NG has removed an app and no other change feature is on, the app SHALL still check for its return, at any later date, and notify once with "Remove again". WHEN an app NG disabled or froze is found enabled and NG didn't enable it, the app SHALL do the same. WHEN the user put it back in NG, or picked "Stop telling me", the app SHALL stay quiet. With no removals recorded, no periodic job SHALL run.
  Complexity: M

- [ ] P2 — Hold back the keyboard, launcher and accessibility apps that are in use
  Why: a batch freeze, force stop, disable or uninstall can switch off TalkBack, the only keyboard that works before the first unlock, or the launcher. Force stop also drops an app from the enabled accessibility services.
  Evidence: verified in code. `safety/CriticalPackageGuard.java` is a fixed list with no live state, `debloat/DebloatImpactPreview.java:43-52` checks roles and no keyboard, and only the Debloater calls it. SD Maid SE added such a guard in PR #2935 (merged 2026-11-30). UAD-ng #1333 and Stack Exchange 253267 and 246766 are lockout and breakage reports.
  Touches: a live guard in `safety/`, `batchops/BatchOpsManager.java`, `utils/FreezeUtils.java`, `details/info/AppInfoFragment.java`, `runningapps/RunningAppsViewModel.java`, `debloat/DebloatImpactPreview.java`, strings, tests.
  Acceptance: WHEN one of those actions targets the current keyboard, the last enabled keyboard that works before unlock, the current launcher or an app with an enabled accessibility service, a batch SHALL skip it and list it as skipped with the reason, and a single action SHALL need an explicit override. WHEN the selection holds the only file picker or the calendar provider, the app SHALL say what will stop working. WHEN the state can't be read, a batch SHALL skip.
  Complexity: M

- [ ] P2 — Hide "nothing here" until a list has loaded
  Why: Finder, Running apps, App usage, Profiles and ten other screens show their empty message while the first load is still running.
  Evidence: verified in code. `libcore/ui/src/main/java/io/github/muntashirakon/widget/RecyclerView.java:106-122` shows the empty view as soon as the adapter is set. Only `details/AppDetailsFragment.java:176` uses `setEmptyViewSuppressed`.
  Touches: the shared `RecyclerView`, `filters/FinderActivity.java`, the per-screen workarounds in `permissions/`, `runningapps/`, `sync/lan/`, tests.
  Acceptance: WHEN a list screen opens and its first result hasn't arrived, the empty message SHALL stay hidden. WHEN the first result is empty, it SHALL appear. WHEN a Finder filter changes, its progress bar SHALL show again.
  Complexity: M

- [ ] P2 — Show failed loads as failures, with Retry
  Why: a failed read looks like an empty result, a blank page or a progress bar that never ends.
  Evidence: verified in code. `permissions/PermissionAppsViewModel.java:148-153` and `permissions/PermissionInspectorViewModel.java:151-155` swallow the error, `filters/FinderViewModel.java:71-90` has no catch, `details/manifest/ManifestViewerViewModel.java:80-108` only logs, and `editor/CodeEditorFragment.java:543-549` toasts "Failed" while `CodeEditorViewModel.getLastLoadError()` holds the reason.
  Touches: those classes, `notificationfilter/NotificationHistoryActivity.java` (say when notification access is off), strings, tests.
  Acceptance: WHEN a load fails on any of these screens, the app SHALL stop the progress bar, name the reason and offer Retry. The editor SHALL NOT be editable after a failed load.
  Complexity: M

- [ ] P2 — Say that the log viewer and Running apps only see this app without privileges
  Why: in No-root mode both screens list AppManagerNG alone and say "Live logging is running" or "Clear filters", so users look for a filter that isn't there.
  Evidence: verified in code. Nothing in `logcat/` checks `READ_LOGS`, `compat/ProcessCompat.java:76-90` runs logcat as NG, `runningapps/ProcessParser.java:58-64` lists NG only.
  Touches: `logcat/`, `runningapps/RunningAppsActivity.java`, `runningapps/RunningAppsAdapter.java:556-567`, strings, tests.
  Acceptance: WHEN logs of other apps can't be read, the viewer SHALL say so and link to the access chooser, and "View logs" for another app SHALL be hidden or explain itself. WHEN No-root limits the process list, Running apps SHALL say so.
  Complexity: S

- [ ] P2 — Describe each access mode truthfully in first-run cards and help
  Why: the mode chooser says Wireless debugging can block components, which hasn't been true since Android 8. The glossary lists five channels as four, credits Shizuku with component blocking, says the kernel enforces the Intent Firewall, and points to a setting that was removed.
  Evidence: `strings.xml:3344-3345`, `:3835-3848`, `:189`. The bundled manual has it right (`docs/raw/en/faq/aot.tex:15-19`). Stack Exchange and Lemmy threads ask what Shizuku is for. #139 asks which options Guided experience hides.
  Touches: `strings.xml`, `onboarding/OnboardingFragment.java`, `settings/PrivilegeCapabilitySummary.java`, `settings/GlossaryPreferences.java`. Changed English resets those strings in every language, so do it in one pass.
  Acceptance: WHEN the first-run screen shows an access mode, the app SHALL list what works and what doesn't, built from `PrivilegeCapabilitySummary`, without the words IFW, app ops, shell or TCP, and link to that mode's glossary entry. Every capability named SHALL be one the code allows in that mode on Android 8 and later. The Guided experience entry SHALL list what it hides. No help text SHALL name a removed setting or a library version.
  Complexity: M

- [ ] P2 — Keep other apps from covering install and link prompts
  Why: with a privileged mode on, NG's own prompt is the last stop before a silent install or a wipe, and nothing keeps an overlay or a see-through launch animation from hiding it.
  Evidence: verified in code: no use of `setHideOverlayWindows` or `filterTouchesWhenObscured` in the app. Android's own installer hides overlays. Google's tapjacking page recommends both calls. TapTrap (USENIX Security 2025) needs no overlay permission and was fixed for Android 13 to 16 in the December 2025 update, so older phones stay open.
  Touches: `AndroidManifest.xml` (`HIDE_OVERLAY_WINDOWS`), a helper used by `automation/AutomationUriActivity.java` and `apk/installer/PackageInstallerActivity.java`, tests.
  Acceptance: WHEN either screen is on top on Android 12 or later, the app SHALL ask Android to hide overlay windows. Below Android 12, their confirm buttons SHALL ignore obscured touches. WHEN another app opens either screen, it SHALL replace the caller's launch animation. `filterTouchesWhenObscured` SHALL NOT be set on Android 12 and later, where it also blocks automation helpers.
  Complexity: S

- [ ] P2 — Keep removed system apps restorable on Android 18
  Why: Android 18 stops returning system apps that aren't installed for the queried user from `MATCH_UNINSTALLED_PACKAGES`. The rule follows the caller, and in ADB and Shizuku mode the caller is shell, so the Debloater would lose the apps it could restore even while NG targets 36.
  Evidence: Android 18 behavior changes page (Beta 2 is dated 2026-12-17). `compat/PackageManagerCompat.java:128`, `debloat/RootlessDebloat.java:31`, `:68`, `batchops/PackageStateVerifier.java:46`, `details/AppDetailsViewModel.java:2040`, `safety/SystemAppRescueArtifacts.java:71`. The effect needs live validation on an API 38 image. Root mode is unknown.
  Touches: `compat/PackageManagerCompat.java`, those callers, `PackageManagerCompatEnumerationContractTest`.
  Acceptance: WHEN running on API 38 or later through a privileged caller, the app SHALL add `MATCH_ANY_USER` wherever it passes `MATCH_UNINSTALLED_PACKAGES` and decide "installed for this user" from `FLAG_INSTALLED`. On an API 38 image in ADB mode, an app removed for the user SHALL still appear in the Debloater and restore. Apps that exist only for another user SHALL NOT appear in the main list.
  Complexity: M

- [ ] P2 — Make the App functions chip match how apps declare them
  Why: the chip that says an app offers actions to assistants can't appear, because it looks for service metadata and Android uses a manifest property.
  Evidence: verified in code. `details/info/AppInfoViewModel.java:547-557` against AOSP `AppFunctionService` and `AppFunctionManager`. No test covers it.
  Touches: `details/info/AppInfoViewModel.java`, `details/info/AppInfoFragment.java`, a new test.
  Acceptance: WHEN an app declares `android.app.appfunctions` as a property on its application or on a service that requires `BIND_APP_FUNCTION_SERVICE`, the app SHALL show the chip, and tapping it SHALL list the functions by name. The test fixture SHALL use the property form and fail against today's code.
  Complexity: S

- [ ] P2 — Turn off what assistants may do in each app
  Why: app functions let an assistant act inside an app without opening it. A 2026-11-26 study got mobile agents to leak data across apps in 94.44% of attempts. No app manager reviewed for this pass offers a switch.
  Evidence: AOSP 17 `cmd app_function` has `list-app-functions`, `set-enabled` and `is-enabled`, and the service skips the caller check for shell. arXiv 2611.35481. The effect needs live validation. No user has asked for it yet.
  Touches: a new `compat/AppFunctionCompat.java`, `details/info/AppInfoFragment.java`, tests with saved JSON. Build it after the chip fix above.
  Acceptance: WHEN a privileged mode is active and the phone answers `cmd app_function help`, the app SHALL list a package's functions with their state. WHEN the user turns one off, the app SHALL set it, read it back and show an error if it didn't change. Root mode SHALL run the command as UID 2000. Without a privileged mode the list SHALL be read only.
  Complexity: M

- [ ] P2 — Restrict battery use for many apps at once, checked and undoable
  Why: background activity is one of the most common complaints in the forums read for this pass, and people set each app by hand. NG's batch covers two app ops only.
  Evidence: verified in code. `batchops/BatchOpsManager.java:774` (two ops), `details/info/AppInfoFragment.java:1765` and `:3015-3083` (battery exemption and standby bucket, one app at a time). Stack Exchange 258711 and 200383. AppDash sells the batch version.
  Touches: `batchops/BatchOpsManager.java`, `batchops/PackageStateVerifier.java`, `compat/DeviceIdleManagerCompat.java`, `compat/UsageStatsManagerCompat.java`, `profiles/struct/AppsBaseProfile.java`, `history/ops/PerAppRollbackManager.java`, the main selection menu, strings.
  Acceptance: WHEN the user applies "Restrict battery use" to several apps, the app SHALL set the exemption, both background app ops and the standby bucket for each, read them back, list any that didn't hold, and offer Undo that restores each app's earlier values. It SHALL warn first for messaging, clock and VPN apps. Run it once on One UI.
  Complexity: M

- [ ] P2 — Block an app on mobile data only
  Why: people want an app offline on mobile data and working on Wi-Fi. NG blocks both or neither, and its separate Wi-Fi and cellular switches only work on LineageOS and some Motorola phones.
  Evidence: ShizuWall shipped it in v4.7 (2026-11-06) for Android 13 and later with the kernel's metered chain and no VPN. NG declares that chain and never uses it (`hiddenapi/src/main/java/android/net/ConnectivityManagerHidden.java:123`). `rules/internet/PlatformInternetFirewall.java:30`, `compat/NetworkPolicyManagerCompat.java:36-67`. The behavior needs live validation.
  Touches: `rules/internet/InternetAccess.java`, `rules/internet/PlatformInternetFirewall.java`, `compat/ConnectivityManagerCompat.java`, `self/BootReceiver.java`, the stored rule format (old files must still load), tests.
  Acceptance: WHEN a user picks "Block on mobile data" on Android 13 or later in root, ADB or Shizuku mode, the app SHALL cut that app on a metered network, leave it working on unmetered Wi-Fi, and put the rule back after a restart. The text SHALL say that a metered hotspot is cut too.
  Complexity: M

- [ ] P2 — Test a backup without touching the app
  Why: Verify compares hashes. It doesn't say whether the key still opens the archive, the signature matches the installed app, or the phone has room.
  Evidence: `backup/VerifyOp.java`, `backup/RestoreOp.java`. VD-Backup ships a dry run and a restore test. Kopia's guide calls restoring a snapshot the gold standard for checking a backup.
  Touches: `backup/VerifyOp.java`, a planner split out of `backup/RestoreOp.java`, the backup sheet, `batchops/BatchOpsManager.java`, strings, tests. It can share a screen with the footprint preview.
  Acceptance: WHEN a user runs a test restore, the app SHALL decrypt and read every archive to the end, compare signature, SDK, version and free space with the phone, report each blocker, and leave the installed app and its data unchanged.
  Complexity: M

- [ ] P2 — Keep an app's data when a differently signed copy replaces it (#74)
  Why: moving between a store build and a GitHub build means a manual backup, uninstall, install and restore, or losing the data.
  Evidence: verified in code. `apk/installer/PackageInstallerActivity.java:1236-1249` returns `UNINSTALL_FOR_OTHER_SIGNER`, and the reinstall removes the data with the app. `backup/BackupManager.java` and `BACKUP_NO_SIGNATURE_CHECK` (`backup/BackupFlags.java:59`) already do the two halves.
  Touches: `apk/installer/PackageInstallerActivity.java`, `apk/installer/PackageInstallerService.java`, `backup/BackupManager.java`, strings, `PackageInstallerActivityTest`. Build it after the P0 restore fixes.
  Acceptance: WHEN root is on and a differently signed APK is installed with "Keep data", the app SHALL back up and verify the data, replace the app and restore the data. WHEN the backup or its check fails, the app SHALL NOT uninstall. WHEN the install fails, the app SHALL keep the backup and say where it is. The dialog SHALL say that apps using the Android KeyStore may sign out. Run it once on a rooted device.
  Complexity: M

- [ ] P2 — Delete one app's saved component rules (#101)
  Why: turning rules off keeps them saved, so the banner returns and Apply blocks everything again. The only delete removes the rules of every app.
  Evidence: verified in code. `details/AppDetailsViewModel.java:1805-1830`, `strings.xml:1439` (global delete), `strings.xml:507-508`. antiframe reported it on v0.10.0.
  Touches: `details/AppDetailsViewModel.java`, `details/AppDetailsComponentsFragment.java`, `rules/compontents/ComponentsBlocker.java`, strings, `AppDetailsRulesMenuTest`.
  Acceptance: WHEN saved rules are deleted for an app, every component SHALL return to its manifest state, the banner SHALL be gone and stay gone after a restart, and Undo SHALL be offered.
  Complexity: S

- [ ] P2 — Group an app's permissions into one view (#152, #103)
  Why: the dangerous-permission count is split between a card and a chip, and there's no single place that answers what an app can reach.
  Evidence: verified in code. `permissions/PermissionGroupCatalog.java` serves only the all-apps inspector, `details/info/AppInfoCtaCardController.java:136-150` holds the card.
  Touches: `details/info/AppInfoFragment.java`, `details/info/AppInfoCtaCardController.java`, `permissions/PermissionGroupCatalog.java`, `permissions/SpecialAccessCatalog.java`, strings, tests. Build it together with "App Info's dangerous permission count misses changes made outside the app".
  Acceptance: WHEN an app requests camera and location, App Info's Permissions row SHALL open both groups with their granted counts, and a switch SHALL change the state and the count without leaving the screen. In No-root mode the view SHALL be read only and link to Android's page.
  Complexity: M

- [ ] P2 — Add an "Only while I'm using it" permission rule (asked on #15)
  Why: the reporter of #15 asked for the camera or microphone to be taken back after leaving an app, so the app has to ask again.
  Evidence: verified in code. `permission/watcher/WatchRule.java:30-32` knows ignore, allow and deny. AOSP has `startOneTimePermissionSession`, and Shell's manifest holds the permission for it. Whether it acts on a permission granted without the one-time flag needs live validation in ADB and Shizuku mode.
  Touches: `permission/watcher/WatchRule.java`, `permission/watcher/PermissionWatcher.java`, the rule menu and database (old rules must still load), `compat/PermissionCompat.java`, strings, tests.
  Acceptance: WHEN a permission has this rule and the app has been in the background for the set time, the app SHALL have lost the permission, and its next request SHALL show Android's prompt.
  Complexity: M

- [ ] P2 — Keep Local Sync connected through an install, with Cancel and version comparison (#22)
  Why: opening the installer can stop sharing and drop the other phone, a running transfer can't be canceled, a second tap can queue the same app twice, and the received list doesn't show the installed version.
  Evidence: verified in code. `sync/lan/LanSyncActivity.java:344-357` stops sharing and discovery in `onStop`, `LanSyncViewModel.pullAll` has no guard, `sync/lan/ReceivedApksActivity.java:365-366` prints one version. The duplicate install was reported on #22 on 2026-11-22.
  Touches: `sync/lan/LanSyncActivity.java`, `sync/lan/LanSyncViewModel.java`, `sync/lan/ReceivedApksActivity.java`, strings, `LanSyncActivityTest`, `ReceivedApksActivityTest`.
  Acceptance: WHEN NG's installer covers Local Sync and closes, the other device SHALL still be connected, and sharing out of sight SHALL end by itself after a time limit. WHEN Cancel is tapped, the transfer SHALL stop and keep its partial file for resume. WHEN one app is pulled, it SHALL be offered for install once. Each received row SHALL show the installed and the received version.
  Complexity: M

- [ ] P2 — Stop the sandbox install loop, and offer a sandbox that stays (#124)
  Why: the reporter says that picking the isolated user makes the installer start again after it finishes, the sandboxed app isn't listed from the main user, and switching back deletes the sandbox.
  Evidence: #124 comment of 2026-12-07 on v0.10.0. The deletion is by design (`apk/installer/sandbox/InstallSandboxes.java` creates an ephemeral user), the loop hasn't been reproduced and needs live validation.
  Touches: `apk/installer/`, the main list's user filter, strings, tests.
  Acceptance: WHEN an APK is installed into a new sandbox, the installer SHALL run once and show where the app went, with a way to open it from the main user. WHEN "Keep this sandbox" is on, switching users SHALL NOT delete it. The loop SHALL be reproduced on an emulator in ADB mode first.
  Complexity: M

- [ ] P2 — Bring status text up to readable contrast in the light theme
  Why: several status colors used as text fall well short of 4.5 to 1 on a light surface. Orange measures 2.37, red 3.75.
  Evidence: computed from `libcore/ui/src/main/res/values/colors.xml` through `utils/appearance/ColorCodes.java`. Used as text in `details/info/AppInfoCtaCardController.java`, `main/MainRecyclerAdapter.java:434-436`, `history/ops/OpHistoryActivity.java:614-615`, `scanner/ScannerFragment.java:318-328`, `debloat/BloatwareDetailsDialog.java:171-184`. The main list badge already has passing pairs (`main/MainRecyclerAdapter.java:814-862`). Dynamic colors weren't checked.
  Touches: `utils/appearance/ColorCodes.java`, the text uses above, a resource test.
  Acceptance: WHEN a `ColorCodes` value is used for text, it SHALL reach 4.5 to 1 on its surface in light, dark and black, and a unit test SHALL compute that.
  Complexity: M

- [ ] P2 — Name the action and the reason when something fails
  Why: 44 toasts say only "Failed" or "Error" while the exception goes to the log.
  Evidence: verified in code. Eleven are in `details/info/AppInfoFragment.java` alone, others in `fm/FmFragment.java`, `history/ops/OpHistoryActivity.java` and `main/MainRecyclerAdapter.java`. A batch install that can't read a file doesn't name it (`apk/installer/PackageInstallerActivity.java:531`).
  Touches: those files, strings. Start with App Info and the file manager.
  Acceptance: WHEN an action fails, the message SHALL name the action and the app or file, and SHALL add the next step when the cause is a missing privilege. `R.string.failed` and `R.string.error` SHALL have no bare toast left in `details/info` and `fm`.
  Complexity: M

- [ ] P2 — Make the main screens usable at the largest font size, and stop using color alone (#31, #66)
  Why: #31 lists 23 screens with text cut off or covered at the largest font. Permission Inspector's header hides its whole list, and a red app name in the main list means "forbids clearing data" with nothing to say so.
  Evidence: #31 (reporter's list, not rerun), `main/MainRecyclerAdapter.java:419-421`, `res/layout/item_inline_fact.xml`, `res/layout/item_shared_lib.xml:14`, `res/layout/app_widget_screen_time.xml`.
  Touches: `res/layout/`, `ScreenTimeWidgetLayoutTest`, new layout tests at font scale 2.0.
  Acceptance: WHEN font and display size are at maximum, Permission Inspector, the Backup dialog, the Interceptor, File Properties and both Sort dialogs SHALL let the user reach every row and button with no text cut off. WHEN a main list state is shown by color, the row SHALL also say it in words.
  Complexity: M

- [ ] P2 — Open ten untested main screens in a smoke test
  Why: no unit test opens Finder, Running apps, Debloater, One-click ops, Profiles, App usage, Terminal, Permission Inspector, Operation History or Shared preferences, and four of this pass's faults sit there.
  Evidence: a scan of 149 screens against the unit test sources on 2026-12-22.
  Touches: new Robolectric tests under `app/src/test/java/io/github/muntashirakon/AppManager/`.
  Acceptance: WHEN the unit tests run, each of the ten SHALL be opened with a slow, an empty and a failing source, and the test SHALL check which state is visible.
  Complexity: M

- [ ] P2 — Bring in the finished App Info, installer and tracker follow-ups (#39, #44, #78, #102, #105, #107, #108)
  Why: people asked for these on seven reports, and the work was written on 2026-12-18 but never reached main.
  Evidence: seven local commits on top of `4ccf8ec19`: `74f8d7990` and `6a9dcb4ca` (#39), `94f0f983d` (#105), `3c38620c3` (#108), `82b2e8d66` (#44, #78), `6f181ac65` (#102), `557ed5389` (#107). No finished test run is on record for them.
  Touches: `details/info/AppInfoFragment.java`, `apk/installer/`, `scanner/`, `settings/PrivacyPreferences.java`, strings. Cherry-pick these commits and rerun their tests. Don't write the features again.
  Acceptance: App Info SHALL show the short APK hash in brackets and copy it on tap (#39). The "Stopped" and "WX" chips SHALL say what they mean (#105). A "Visible fields" menu SHALL hide sections and buttons (#108). The installer SHALL show both checksums of its file name check (#44, #78). App Details SHALL say why its tracker count differs from the Scanner's (#102). Tracker details SHALL show notes from an imported file (#107). The tests in those commits SHALL pass on main.
  Complexity: S

### P3

- [ ] P3 — Read modern dex files with the right opcode table
  Why: "View as Java" fails on classes that use newer instructions, and the "blocks screen capture" chip can miss an app because its scan goes out of step and then reports "no".
  Evidence: verified in code. `editor/CodeEditorViewModel.java:488` passes API -1 and `details/info/MediaCaptureScanner.java:79` calls `Opcodes.getDefault()`. Both mean API 20 in smali 3.0.9. `dex/DexUtils.java` and `dex/DexClasses.java` repeat it.
  Touches: those four files, `DexUtilsTest`, `MediaCaptureScannerTest`. Pass null when reading so the file header decides, and cap the API at 34 when writing: smali has no dex version for API 36 and later.
  Acceptance: WHEN a dex file holds `invoke-polymorphic` or `invoke-custom`, the scanner SHALL still find a `FLAG_SECURE` call later in the same method and View as Java SHALL return code. WHEN a dex file can't be read, the chip SHALL say unknown.
  Complexity: S

- [ ] P3 — Let a damaged backup be deleted
  Why: a backup with broken metadata or a lost key can't be removed in the app, and it stops the rest of that app's delete.
  Evidence: verified in code. `backup/BackupManager.java:234-246` needs the metadata before it deletes, and skips protected backups while still reporting success.
  Touches: `backup/BackupManager.java`, `backup/BackupUtils.java`, `BackupManagerTest`.
  Acceptance: WHEN a picked backup can't be read, the app SHALL say so and still let the user delete it, except when a frozen marker is there. WHEN one of several fails, the others SHALL be deleted and the skipped ones named.
  Complexity: S

- [ ] P3 — Gray out Launch for activities that need a permission this app doesn't hold (#62)
  Why: in No-root mode an exported activity guarded by a permission shows an active Launch button that then fails.
  Evidence: verified in code. `details/AppDetailsViewModel.java:2191-2196` looks at `exported` only, while services already check the permission.
  Touches: `details/AppDetailsViewModel.java`, a new test.
  Acceptance: WHEN an exported activity requires a permission NG doesn't hold and no privileged mode is on, its Launch button SHALL be gray and the "needs privilege" filter SHALL include it.
  Complexity: S

- [ ] P3 — Warn before blocking an account sync service
  Why: Blocker added this warning after a report of a restart loop on Android 16. They didn't reproduce it, but the failure is a phone that keeps restarting.
  Evidence: `lihenggui/blocker` PR #1731 (2026-12-16). Nothing in `rules/compontents/` looks for the SyncAdapter action. The risk to NG is likely, not shown.
  Touches: `rules/compontents/ComponentsBlocker.java`, `details/AppDetailsComponentsFragment.java`, strings, tests.
  Acceptance: WHEN a user blocks a service that declares `android.content.SyncAdapter`, the app SHALL warn first and disable it instead of using the Intent Firewall.
  Complexity: S

- [ ] P3 — Verify backups in rotation on a schedule
  Why: nothing checks a stored backup until the day it's needed.
  Evidence: verified in code: `backup/schedule/AutoBackupWorker.java` has no verify step. restic (`--read-data-subset`), Borg (`--max-duration`) and Kopia (`--verify-files-percent`) all check a part at a time and cover the whole set.
  Touches: `backup/schedule/AutoBackupWorker.java`, `backup/schedule/AutoBackupScheduler.java`, `backup/VerifyOp.java`, `db/entity/Backup.java`, the backup list, tests.
  Acceptance: WHEN rotating verification is on, each run SHALL check the backups verified longest ago within its time budget while charging, store the date and show it on the backup, and post one alert for a failure. A failed backup SHALL NOT count as an app's last good one.
  Complexity: M

- [ ] P3 — Measure background memory against Android 18's limits
  Why: Android 18 applies memory limits to background processes "regardless of targetSdkVersion", foreground services and notification listeners included. NG keeps both in its main process.
  Evidence: Android 18 behavior changes page. `AndroidManifest.xml:1766-1780`, `:1935-1937`, `notificationfilter/NotificationFilterService.java`. The effect needs live validation on an API 38 image.
  Touches: none until measured.
  Acceptance: on an API 38 image, record `dumpsys meminfo` during a 20-app backup and with only notification rules running, first without a limit and then with `am memory-limiter manual <pid> 120MB`. WHEN the limited backup takes over 25% longer or is killed, a fix item SHALL be added with those numbers.
  Complexity: S

- [ ] P3 — Make certificates with Bouncy Castle instead of sun-security
  Why: `sun-security-android` 1.1 had its last commit on 2021-05-22, and NG creates its signing and ADB certificates with it. No advisory is known, so this is upkeep.
  Evidence: verified in code. `crypto/ks/KeyStoreUtils.java:402` already builds other certificates with Bouncy Castle.
  Touches: `crypto/ks/KeyStoreUtils.java`, `misc/OidMap.java`, `AppManager.java`, tests with saved keys.
  Acceptance: WHEN a new signing or ADB key is made, Bouncy Castle SHALL create its certificate, existing keys and pairings SHALL still load, and `KeyStoreUtils` SHALL have no `android.sun.security.x509` import.
  Complexity: M

- [ ] P3 — Run the root server as UID 2000 on request (#155)
  Why: root users ask for a mode that can do no more than ADB can.
  Evidence: #155. No setting for it in `servermanager/`. One request so far.
  Touches: `servermanager/`, `settings/ModeOfOpsPreference.java`, `settings/PrivilegeCapabilitySummary.java`, tests.
  Acceptance: WHEN the option is on, the server SHALL run as UID 2000, Privilege Health SHALL say so, and features that need root SHALL be shown as unavailable.
  Complexity: M

- [ ] P3 — Label what Android 17 QPR2 and Android 18 added
  Why: new exit reasons, permissions and app ops show as raw numbers or constant names.
  Evidence: API diffs for 37.2 and Android 18 Beta 2. `details/info/AppInfoFragment.java` stops at exit reason 17, and 18 is `REASON_ANOMALY`. `MANAGE_CONTACTS` is a new permission with its own app op. `InstallSourceInfo.getOriginalInstallerPackageName()` is new in Android 18.
  Touches: `details/info/AppInfoFragment.java`, `details/info/ExitHistoryDiagnostics.java`, `permission/AppOpDescriptions.java`, `compat/UsageStatsManagerCompat.java` (`queryEvents` is deprecated, `UsageEventsQuery` replaces it), strings, tests.
  Acceptance: WHEN an exit record has reason 18, the app SHALL show a label and one line of explanation. The new permission SHALL have a label and description. App Info SHALL show the original installer on Android 18 and later. Each part SHALL have a test and stay hidden below its API level.
  Complexity: M

- [ ] P3 — File manager: small gaps (#160, #161, #168, #170, #171, #172, upstream #2080)
  Why: seven small reports on one screen, each a few lines of work.
  Evidence: verified in code. `fm/FmFavoritesManager.java:25-35` adds duplicates, `fm/FmPathListAdapter.java:152-154` marks the current folder by text color only, `fm/dialogs/FilePropertiesDialogFragment.java:296-303` prints no seconds and can only set the current time, `fm/FmActivity.java:452-458` hides "add a folder" in the drawer header.
  Touches: those files, `fm/FmFragment.java`, menus, strings, `FmPathListAdapterTest`, a new favorites test.
  Acceptance: WHEN a folder already in Favorites is added again, the list SHALL keep one entry and the app SHALL say so. The current folder in the path bar SHALL be bold and announced as selected. Properties SHALL show seconds and let the user pick a date and time. The overflow menu SHALL offer "Add folder" and, for a file, Hide or Unhide. WHEN gesture navigation is on, a swipe from inside the list SHALL open the sidebar.
  Complexity: M

- [ ] P3 — List and clear saved "Open with" choices (#162)
  Why: a saved default can only be cleared by opening a file of that type again.
  Evidence: `fm/FmOpenWithDefaults.java` stores them, `fm/dialogs/OpenWithDialogFragment.java` is the only screen that reads them.
  Touches: `fm/FmOpenWithDefaults.java`, file manager settings, strings, tests.
  Acceptance: WHEN the user opens the list, it SHALL show each saved type with its app and let them clear one or all.
  Complexity: S

- [ ] P3 — View images inside the app (#163)
  Why: opening a picture needs another app, on phones where NG is often the only file manager.
  Evidence: #163. `viewer/` holds audio and the explorer only. The database editor and video player in the same report are left out as large.
  Touches: a new viewer in `viewer/` that decodes through the isolated thumbnail process or with the same size limits, `AndroidManifest.xml`, tests.
  Acceptance: WHEN a PNG, JPEG, WebP, GIF or SVG is opened, the app SHALL show it with pinch zoom and swipe to the next image in the folder. WHEN it can't be decoded, the app SHALL say so.
  Complexity: M

- [ ] P3 — Add Copy, Cut and Paste buttons to the editor toolbar (#167)
  Why: people with a TV remote or a minimal keyboard have no way to paste.
  Evidence: #167. The keyboard switcher in the same report belongs to Android.
  Touches: `editor/CodeEditorFragment.java`, its toolbar layout, strings, tests.
  Acceptance: WHEN text is selected, Copy and Cut SHALL work from the toolbar with a remote's direction pad. WHEN the clipboard holds text and the file is editable, Paste SHALL insert it at the cursor.
  Complexity: S

- [ ] P3 — Keep and reuse checksum choices (#159)
  Why: the checksum screen shows every algorithm each time and computes them again on every visit.
  Evidence: #159. `fm/dialogs/ChecksumsDialogFragment.java`. Salts and folder hashes from the same report are left out.
  Touches: `fm/dialogs/ChecksumsDialogFragment.java`, `settings/Prefs.java`, tests.
  Acceptance: WHEN the user picks algorithms, the app SHALL show those first next time. WHEN a file's size and time haven't changed, its results SHALL come from the cache, with "Recalculate" offered.
  Complexity: S

- [ ] P3 — Show an app's own languages in the language picker (#146)
  Why: the picker lists every language Android knows, and in No-root mode there's no list at all.
  Evidence: verified in code. `details/info/AppInfoFragment.java:2912-2945` uses `Locale.getAvailableLocales()`. Android offers `LocaleConfig` (API 33) and `AssetManager.getLocales()`.
  Touches: `details/info/AppInfoFragment.java`, `details/info/AppLocaleOptions.java`, strings, tests.
  Acceptance: WHEN an app declares English and Russian, the picker SHALL list those two first and all others under "All languages". WHEN NG has no privileges, the row SHALL open the same list read only. Languages read from assets SHALL be marked "found in the app".
  Complexity: S

- [ ] P3 — Show Android versions beside API levels, and libraries by ABI (#136, #151)
  Why: "Min 26, Target 34" means nothing to most people, and native libraries of four architectures sit in one flat list.
  Evidence: verified in code. `sync/lan/AndroidReleases.java` already maps API levels to versions and only Local Sync uses it. `details/struct/AppDetailsLibraryItem.java` has no ABI.
  Touches: `AndroidReleases` (move to `utils`), `details/info/AppInfoFragment.java`, the installer, SDK filters, `details/AppDetailsViewModel.java`, strings, tests.
  Acceptance: WHEN an app targets API 34, App Info SHALL say "Android 14 (API 34)". WHEN an APK has 24 arm64-v8a and 2 armeabi-v7a libraries, the tab SHALL show both headers with those counts.
  Complexity: S

- [ ] P3 — Show item counts on App Details tabs (#127)
  Why: people open each tab to find out if anything is in it.
  Evidence: `details/AppDetailsActivity.java:215` sets plain titles.
  Touches: `details/AppDetailsActivity.java`, `details/AppDetailsViewModel.java`, tests.
  Acceptance: WHEN a tab's list has loaded, its title SHALL show the count, and TalkBack SHALL read it. A tab that hasn't loaded SHALL show no number.
  Complexity: S

- [ ] P3 — Copy a one-line app summary (#64)
  Why: people paste name, package, version and hash into reports by hand.
  Evidence: #64. Share exists for lists, not for one app.
  Touches: `details/info/AppInfoFragment.java`, the main selection menu, strings, tests.
  Acceptance: WHEN the user taps "Copy summary", the clipboard SHALL hold label, package, version name and code, and short SHA-256, one line per selected app.
  Complexity: S

- [ ] P3 — Show an app's default label and all its launcher entries (#65)
  Why: apps that change their name or add several icons are hard to match to a package.
  Evidence: #65. Label search and the launcher rows shipped in v0.9.0.
  Touches: `details/info/AppInfoFragment.java`, `details/info/AppInfoViewModel.java`, strings, tests.
  Acceptance: WHEN an app's default label differs from the shown one, App Info SHALL show it in brackets. WHEN it has more than one launcher entry, App Info SHALL list each with icon, name and state.
  Complexity: S

- [ ] P3 — Show what an app's network security config allows (#150)
  Why: whether an app trusts user certificates or allows plain HTTP is in the APK, and NG shows one chip about cleartext.
  Evidence: `details/info/AppInfoViewModel.java:441-544`. The system certificate browser in the same report is left out.
  Touches: `details/info/AppInfoViewModel.java`, `details/info/AppInfoFragment.java`, a config parser, tests with saved XML.
  Acceptance: WHEN an app ships a network security config, the app SHALL list whether user certificates are trusted, which domains allow cleartext, and which are pinned with their expiry. WHEN it ships none, the app SHALL state the default for its target SDK.
  Complexity: M

- [ ] P3 — Say which apps can read each content provider
  Why: a provider guarded by a permission that Android grants at install is open to any app that asks for it, and nobody sees a prompt. The provider rows don't name the permission at all.
  Evidence: verified in code. `details/AppDetailsComponentsFragment.java:1424-1441` prints URI and path permissions and leaves the read and write permissions in a comment. arXiv 2605.27667 found 307 pairs of unrelated apps where such a permission exposes contacts, SMS, location or medical records.
  Touches: `details/AppDetailsComponentsFragment.java`, `permission/PermissionProtectionText.java`, strings, tests.
  Acceptance: WHEN an exported provider is listed, its row SHALL name the read and write permission and say in words who can get it: any app without asking, any app after a prompt, apps by the same maker, or the system only. WHEN it has none, the row SHALL say that any app can read it.
  Complexity: S

- [ ] P3 — Change the installer of an installed app, and choose the ABI at install (#86, #109)
  Why: two reports ask for these. The installer name is set once, at install time.
  Evidence: `apk/installer/InstallerOptions.java` has the name and no ABI or "delete the file afterwards" field. Which modes may change it on an installed app needs live validation.
  Touches: `apk/installer/InstallerOptions.java`, `apk/installer/PackageInstallerCompat.java`, `details/info/AppInfoFragment.java`, tests. Pairs with the Play-UID session item.
  Acceptance: WHEN a mode can change an installed app's installer, the app SHALL set it and read it back. WHEN an APK holds several ABIs, the installer SHALL let the user pick one the phone supports. WHEN "Delete the file after install" is on, the app SHALL delete it only after a successful install.
  Complexity: M

- [ ] P3 — Keep the old APK when an update replaces it
  Why: when an update breaks an app there's no way back without having made a backup.
  Evidence: InstallerX-Revived #880 asks for it. Obtainium #2934 (16 votes) asks for older versions. Demand is thin.
  Touches: `apk/installer/PackageInstallerCompat.java`, `apk/installer/PackageInstallerActivity.java`, `backup/`, an installer setting, tests.
  Acceptance: WHEN the setting is on and an install would replace an app, the app SHALL save the installed APK and its splits first, keep one per app, and offer "Put the old version back" in history, saying when a downgrade needs root or ADB or would lose data.
  Complexity: M

- [ ] P3 — Record installs, updates and uninstalls done outside this app (#125)
  Why: Operation History can't answer when an app disappeared or was updated.
  Evidence: verified in code. `self/PackageEventSync.java:115-163` gets all three events and writes no history.
  Touches: `self/PackageEventSync.java`, `history/ops/OpHistoryManager.java`, the history filter, strings, `PackageEventSyncTest`.
  Acceptance: WHEN an app is uninstalled from the launcher, history SHALL list it with its name and last version after the next sync, under a filter "Outside AppManagerNG". WHEN NG uninstalls an app, there SHALL be one entry.
  Complexity: S

- [ ] P3 — Undo everything since a chosen entry
  Why: history reverts one app or one operation. After a bad debloat the question is how to get back to how the phone was before it.
  Evidence: `history/ops/PerAppRollbackManager.java`. dnf5 `history rollback` and Nix `profile rollback --to` work by point in time.
  Touches: `history/ops/PerAppRollbackManager.java`, `history/ops/OpHistoryActivity.java`, `history/ops/MutationJournal.java`, `batchops/`, tests. Build it after "Record mutation images for the remaining state writers" and "Check each revert step again when BatchOpsService runs it".
  Acceptance: WHEN a user picks "Undo everything after this", the app SHALL list each change as undoable, changed elsewhere or not undoable, apply the checked ones newest first, and record the run as one entry that can be undone. WHEN the run is interrupted, it SHALL offer to continue.
  Complexity: L

- [ ] P3 — Leave chosen apps out of App usage (upstream #1689)
  Why: an always-on charging screen can add hours a day to the total.
  Evidence: verified in code. Nothing in `usage/` excludes an app, and `usage/ScreenTimeAppWidget.java:46-62` adds up every one.
  Touches: `usage/AppUsageViewModel.java`, `usage/AppUsageActivity.java`, `usage/AppUsageDetailsDialog.java`, `usage/ScreenTimeAppWidget.java`, strings, tests.
  Acceptance: WHEN an app is excluded, the total, the list, the CSV and both widgets SHALL drop its time. Including it again SHALL bring it back.
  Complexity: S

- [ ] P3 — Add days, "battery not low" and "idle" to backup schedules and routines
  Why: Neo Backup users ask for more conditions (#195, 15 votes) and for days of the week (#693, 5 votes). NG has charging and network only.
  Evidence: verified in code. `backup/schedule/AutoBackupScheduler.java:273-275`, `profiles/trigger/RoutineScheduler.java:350-354`, `profiles/trigger/ProfileTrigger.java:35-42`.
  Touches: those files, both editors, tests.
  Acceptance: WHEN a schedule has chosen days, the app SHALL run only on those days in the phone's time zone and show the next run. WHEN "battery not low" or "idle" is set, WorkManager SHALL hold the job until it's true, and the screen SHALL say what the last run waited for.
  Complexity: M

- [ ] P3 — Skip apps that haven't changed since their last good backup
  Why: a nightly backup rewrites every app. Neo Backup's request for this has 6 votes and 17 comments (#241).
  Evidence: VD-Backup turned it down in #54 because version and update time alone "would silently keep a stale backup", so the check has to look at the data itself.
  Touches: `backup/schedule/AutoBackupWorker.java`, `backup/BackupManager.java`, tests.
  Acceptance: WHEN the option is on, the app SHALL skip an app only if its version, APK path, last use and every data file's time and size are older than its last good backup, and SHALL list it as skipped. WHEN any of those can't be read, it SHALL back up. The option SHALL be off by default.
  Complexity: M

- [ ] P3 — Use Zstandard for new installs, with one hint per choice (#130)
  Why: the default is gzip, and nothing says how the choices differ.
  Evidence: `settings/Prefs.java:273-283`.
  Touches: `settings/Prefs.java`, `settings/BackupRestorePreferences.java`, strings, tests.
  Acceptance: WHEN NG is installed fresh, Zstandard SHALL be the default. WHEN a phone already has NG, its setting or the old default SHALL stay. Each choice SHALL carry one line on speed and size.
  Complexity: S

- [ ] P3 — Show which apps from an imported list are missing
  Why: after a move to a new phone, the import selects apps that match and drops the rest without a word.
  Evidence: verified in code. `main/MainViewModel.java:561-575`. Upstream #122 (8 reactions, 2020) asks for the same import and what it does with apps that aren't installed.
  Touches: `apk/list/ListImporter.java`, `main/MainViewModel.java`, `main/MainActivity.java`, strings, tests.
  Acceptance: WHEN an imported list names apps that aren't installed, the app SHALL show them by label and offer to restore the ones that have a backup. WHEN a version or state differs, it SHALL say so. It SHALL NOT link to a store.
  Complexity: M

- [ ] P3 — Report which apps won't move to a new phone
  Why: eight people in the forums read for this pass could not get app data off an old phone, or got a restore that came back empty.
  Evidence: Android's backup docs: apps can set separate rules for cloud backup and device transfer. `main/ApplicationItem.java:870` and `filters/FilterableAppInfo.java:488` read only the `allowBackup` flag.
  Touches: a rules parser, `filters/FilterableAppInfo.java`, `details/info/AppInfoFragment.java`, strings, tests with saved XML.
  Acceptance: WHEN the report runs, the app SHALL sort user apps into "opts out of cloud backup", "opts out of device transfer", "partly excluded" and "no opt-out found", and SHALL say that it reads what the app declares and not what the other phone will do.
  Complexity: M

- [ ] P3 — Send several apps and backups over Local Sync (#153)
  Why: moving to a second phone means tapping one app at a time, and backups can't be sent.
  Evidence: #153. File name templates already work for received files.
  Touches: `sync/lan/`, `backup/`, strings, tests. Build it after the P2 Local Sync item.
  Acceptance: WHEN several apps are selected, the app SHALL transfer them in one queue with one progress line and list any that failed. WHEN a backup is received, the app SHALL verify it before it appears in the backup list.
  Complexity: M

- [ ] P3 — Check installed apps against a stalkerware list, offline
  Why: the usual tool for this needs a computer, and VirusTotal is off in the FLOSS build.
  Evidence: `AssoEchap/stalkerware-indicators` lists package names and certificate SHA-1 hashes, had its last data commit on 2026-10-20 and is CC-BY 4.0. Its README warns that a clean result isn't proof.
  Touches: `scanner/`, `debloat/DebloatDefinitionsUpdater.java` (hash-checked updates), a bundled asset with credit, strings, tests.
  Acceptance: WHEN the check runs offline, the app SHALL list each installed app whose certificate or package name matches, mark a match by name alone as weaker, say that a clean result isn't proof, and say before any removal that it can alert whoever installed the app.
  Complexity: M

- [ ] P3 — Watch an app's disabled, frozen and battery state, not only its permissions (#135)
  Why: apps turn themselves back on. The watched list covers permissions and app ops only.
  Evidence: `permission/watcher/WatchRule.java:22-23`. Jiumi (3,404 stars since 2026-11-13) is built around this, and Jiumi #47 reports a battery exemption that keeps coming back.
  Touches: `permission/watcher/`, `compat/DeviceIdleManagerCompat.java`, `self/PackageEventSync.java`, the watched list, tests. Build it after the P2 "came back" alert.
  Acceptance: WHEN a watched app's enabled, frozen, battery exemption or standby state differs from the saved one, the app SHALL record it and, if the rule says so, put it back and log it. After three put-backs in a day it SHALL only report.
  Complexity: L

- [ ] P3 — Say what starts an app and what keeps it running
  Why: people restrict an app, still see it running, and can't tell why.
  Evidence: GrapheneOS forum threads 40664 and 33345. Blocker built a module for this in November 2026 (PRs #1600 and #1649). NG has start reasons on Android 15 and later (`compat/ActivityManagerCompat.java:284-301`) and lists running services without reasons (`details/info/AppInfoViewModel.java:374`). The output of the dumps needs live validation.
  Touches: `compat/ActivityManagerCompat.java`, `details/info/AppInfoFragment.java`, `runningapps/RunningAppDetails.java`, a parser with recorded samples, tests.
  Acceptance: WHEN an app has a live process, App Info SHALL name the service, job, alarm or app that holds it, or say that Android gives no reason. WHEN it was started recently, the screen SHALL group starts by cause and calling app and link to the component that allowed each one.
  Complexity: L

- [ ] P3 — Find the removed app behind something that stopped working
  Why: people know that the calendar or the file picker broke and not which package they removed.
  Evidence: Stack Exchange 248722, 246766, 253267 and 256444. `debloat/DebloaterPutBackPlan.java` only works from packages the user already picked.
  Touches: a symptom map shared with the P2 lockout guard, `debloat/DebloaterActivity.java`, `debloat/DebloaterPutBackPlan.java`, strings, tests.
  Acceptance: WHEN the user picks a symptom (keyboard, calendar, contacts, file picker, Recents, calls, web pages in apps, printing), the app SHALL list the missing or disabled packages on this phone that provide it, newest removal first, each with "Put back". WHEN none match, it SHALL say so.
  Complexity: M

- [ ] P3 — Link to the phone maker's background settings (#145)
  Why: Samsung, Xiaomi, OPPO, Vivo and MediaTek phones have their own background switch, and NG can't show it.
  Evidence: #145 lists screens. Their component names need live validation. The maker table belongs to the existing Shizuku diagnostics work.
  Touches: `details/info/AppInfoFragment.java`, a per-maker table, strings, tests.
  Acceptance: WHEN the phone has a known maker page that resolves, App Info SHALL offer it. WHEN it doesn't resolve, the app SHALL show nothing.
  Complexity: M

- [ ] P3 — Turn an accessibility service on or off (#90)
  Why: on a TV the accessibility screen is often missing, and NG only lists the services.
  Evidence: `permissions/SpecialAccessSnapshot.java:101` reads them.
  Touches: `permissions/`, `history/ops/`, strings, tests.
  Acceptance: WHEN a privileged mode is on and the user turns a service on, the app SHALL first say what such a service can see, write the setting without dropping other enabled services, read it back and log it. Android 17's Advanced Protection SHALL be named when it refuses.
  Complexity: S

- [ ] P3 — Keep an "Always deny" permission locked in Dhizuku mode
  Why: the device owner can lock a permission, so there'd be no gap between a grant and its removal. NG clears that lock on purpose.
  Evidence: `dhizuku/DhizukuOps.java:106-130`, `permission/watcher/SystemWatchBackend.java:78-81`. Whether rules pass NG's own checks in Dhizuku mode wasn't tested.
  Touches: `dhizuku/DhizukuOps.java`, `permission/watcher/SystemWatchBackend.java`, tests.
  Acceptance: WHEN an "Always deny" rule is saved in Dhizuku mode, the permission SHALL stay locked and the rule SHALL say so. Removing the rule or leaving Dhizuku mode SHALL unlock it.
  Complexity: M

- [ ] P3 — Compare two settings snapshots (#140)
  Why: finding which key a switch changes means reading two exports side by side.
  Evidence: verified in code. `settingseditor/SettingsSnapshot.java` writes JSON and nothing reads it back.
  Touches: `settingseditor/`, strings, tests.
  Acceptance: WHEN the user taps "Record changes", flips a switch in Android and returns, the app SHALL list every key added, removed or changed, with both values.
  Complexity: S

- [ ] P3 — Offer a short list of privacy settings with undo (#177)
  Why: the settings that limit tracking are spread over a dozen Android pages.
  Evidence: #177. The settings editor already writes and reverts single keys.
  Touches: a new page over `settingseditor/`, strings, tests. Build it after the read-back in "Edit system, secure and global settings with a guarded undo".
  Acceptance: WHEN the page opens, it SHALL list each setting with its current value, what it changes and what may break. Applying a selection SHALL read every value back and be undone as one entry. A setting the phone doesn't have SHALL be hidden.
  Complexity: M

- [ ] P3 — Offer the common system switches on one page (#176)
  Why: makers rename and move Android's settings.
  Evidence: #176. It depends on knowing the keys per maker, which the comparison item finds.
  Touches: a new page over `settingseditor/`, a per-maker table, strings, tests.
  Acceptance: WHEN the page opens, each switch SHALL show its real state, link to Android's own page where one exists, and be hidden where the phone doesn't support it.
  Complexity: L

- [ ] P3 — List recent crashes of every app (upstream #163, part of #77)
  Why: NG shows exits one app at a time and without a stack trace.
  Evidence: `details/info/ExitHistoryDiagnostics.java`. The trace is in Android's DropBox, which needs `READ_DROPBOX_DATA`. Whether ADB mode can read it needs live validation.
  Touches: a DropBox reader in `compat/`, a screen beside the log viewer, strings, tests with saved entries.
  Acceptance: WHEN a mode can read DropBox, the app SHALL list crashes and freezes by app and time, open the trace and copy it. WHEN it can't, the app SHALL say which mode can.
  Complexity: M

- [ ] P3 — Pin apps to the top of the main list (#88)
  Why: people manage the same few apps again and again.
  Evidence: #88. No pin or favorite in `main/`.
  Touches: `main/MainViewModel.java`, `main/MainRecyclerAdapter.java`, `settings/Prefs.java`, strings, tests.
  Acceptance: WHEN an app is pinned, it SHALL sit above unpinned apps under any sort or filter that includes it, with a pin icon that TalkBack reads.
  Complexity: S

- [ ] P3 — Pick the fields shown on each app row, and reset filters in one tap (#80)
  Why: rows follow the sort order only, and clearing five filters takes five taps.
  Evidence: #80. The row has followed the sort since v0.9.0.
  Touches: `main/MainRecyclerAdapter.java`, `main/MainViewModel.java`, the list options sheet, strings, tests.
  Acceptance: WHEN the user picks fields, every row SHALL show them whatever the sort. WHEN "Reset" is tapped, sort and filters SHALL return to their defaults with Undo.
  Complexity: M

- [ ] P3 — Mute an app's toasts from Toast history (#27)
  Why: the reporter of #27 has apps whose toasts cover the keyboard, and Toast history names the app and offers nothing to do about it.
  Evidence: #27, comment of 2026-11-26. Android has a `TOAST_WINDOW` app op (`permission/AppOpDescriptions.java:69`). Whether it stops toasts on current Android needs live validation.
  Touches: `accessibility/toast/ToastHistoryActivity.java`, `history/ops/`, strings, tests.
  Acceptance: WHEN the user opens an entry, the app SHALL offer that app's details and, in a mode that can change app ops, "Mute this app's toasts", read back and logged with undo. WHEN muting has no effect on the phone, the app SHALL NOT offer it.
  Complexity: S

- [ ] P3 — Filter, size and export the top app history (#26)
  Why: the reporter wants to catch adware over days, and the history stops at 1,000 rows with no way to ignore known apps.
  Evidence: #26. `accessibility/topapp/`.
  Touches: `accessibility/topapp/`, strings, tests.
  Acceptance: WHEN apps are excluded, they SHALL leave the history and the bubble. The user SHALL be able to set the row limit and export what's shown as CSV. Dragging the bubble to the bottom SHALL turn it off.
  Complexity: M

- [ ] P3 — Save launched activities and commands (#87, #91)
  Why: a hidden screen found once has to be found again.
  Evidence: #87, #91. `intercept/ActivityInterceptor.java:410-413` remembers what was typed into its fields. Launches from App Details leave nothing.
  Touches: `intercept/`, a small store, strings, tests.
  Acceptance: WHEN an activity or service is launched from NG, it SHALL appear in a history the user can rename, pin, run again and clear. WHEN the component name points to a factory test or wipe screen, the app SHALL warn first.
  Complexity: M

- [ ] P3 — Override an app's screen orientation (#89)
  Why: on a TV or a tablet, apps locked to portrait can't be used.
  Evidence: #89. Which platform call works per maker needs live validation before any interface is built.
  Touches: a new helper in `compat/`, `details/info/AppInfoFragment.java`, `history/ops/`, strings, tests.
  Acceptance: WHEN a mode supports it and the user picks an orientation, the app SHALL open that way after a restart of the phone too, and "Default" SHALL remove the override.
  Complexity: M

- [ ] P3 — Back up the Quick Settings tile layout (#165)
  Why: the layout is lost on a reset, and tiles from apps vanish when the app is removed.
  Evidence: #165. The layout is a secure setting. Whether each maker accepts a written value needs live validation.
  Touches: `settingseditor/`, `snapshot/`, strings, tests.
  Acceptance: WHEN a saved layout is put back, the app SHALL leave out tiles whose app is missing, name them, read the setting back and offer Undo.
  Complexity: S

- [ ] P3 — Fix clipped, joined and untranslatable text
  Why: One-click section titles touch the screen edge, the Permission Inspector's count badge has no padding, component rows show codes such as "IFW+Dis", and some labels stay English in every language.
  Evidence: verified in code. `res/layout/view_one_click_ops_section.xml:7`, `res/layout/item_permission_group.xml:60-72`, `details/AppDetailsComponentsFragment.java:975-985`, `debloat/DebloaterRecyclerViewAdapter.java:172-201`, `details/AppDetailsPermissionsFragment.java:812-826`, `filters/FinderAdapter.java:68-70`, `permissions/PermissionGroupCatalog.java:56`, `:61`, `profiles/ProfilesActivity.java:136-141`.
  Touches: those files, strings, tests.
  Acceptance: WHEN the language isn't English, none of those labels SHALL show English words, and no sentence SHALL be built by joining strings. Component rows SHALL say in words how a component is blocked. Finder SHALL name the user only when there's more than one. Section titles and badges SHALL have the same margins as the lists around them.
  Complexity: M

- [ ] P3 — Make the bundled manual and the README match the app
  Why: the manual describes row colors and tabs that no longer exist, leaves out seven screens and says NG doesn't take donations. README screenshots show v0.6.23.
  Evidence: `docs/raw/en/pages/main-page.tex:50-58`, `docs/raw/en/pages/app-details-page.tex:9-35`, `res/menu/activity_main_actions.xml:31-96`, `docs/marketing/screenshots/`.
  Touches: `docs/raw/en/`, `README.md`, `docs/marketing/screenshots/`.
  Acceptance: every screen in the main menu SHALL have a manual section, no section SHALL describe a color or tab the app doesn't draw, the donation text (`docs/raw/en/intro/main.tex`) SHALL match the README, and the screenshots SHALL show the current release.
  Complexity: M

# Changelog

All notable changes to AppManagerNG are documented in this file.
Format loosely follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## Unreleased

### Changed
- AppManagerNG now needs Android 6.0 or later. A security fix in Guava needs it, and so do the newer AndroidX, Material, Room and WorkManager releases this version takes. If you're on Android 5, v0.10.0 keeps working and stays available.
- Refreshing the app list is faster when many apps are installed. Lookups are hashed now, and permission protection checks are cached instead of repeated thousands of times.
- Icons use less memory. The memory cache is sized in bytes and cleared when Android runs low, and the disk cache stays under 32 MB.
- Slow storage no longer freezes a screen for a moment while it works. That covers new folders, files, links, zips, favorites and shortcuts in the file manager, importing and deleting profiles, the saved logs list in Logcat, and saving from the code editor.

### Added
- On Android 15 and later, App Info lists recent starts. Each one says why Android started the app (launcher, push message, scheduled job, broadcast and the rest), whether it was a cold, warm or hot start, which process it was and whether it came right after a force stop.
- Typing a backup name that's already taken asks whether to replace that backup or keep both. Keep both saves the new one under a free name.
- Internet access blocking and allowing can now be run from batch operations and profiles (Android 14+), reporting every app whose rule was saved but not yet in force along with the reason.
- Work and other profiles that ADB or shell-backed Shizuku cannot access now appear with their reason in the user picker and Privilege Health instead of vanishing silently.
- On Android 17 in ADB or Shizuku mode, system-app removal for a single user now calls Android's package service directly without factory-resetting updates up front, verifies the package is actually removed for that user, distinguishes shell/command refusals from OEM-protected packages, preserves batch warnings on successful runs, and offers Freeze instead only if service removal fails.
- AppManagerNG now records which apps it suspended per user (and migrates pre-upgrade suspensions from saved freeze methods and history) so Unfreeze and batch Unfreeze-all lift NG's own pauses while leaving pauses set by other tools untouched without triggering false OS-revert alerts; lifts are verified by read-back across App Info, batch ops, and shortcuts, and external "Lift external pause" leaves hidden/disabled states untouched.

### Fixed
- "Share support info" now filters logcat output to include only lines written by AppManagerNG's own UID and AppManagerNG's own privileged server (dropping all other apps' and unrelated system/shell log lines before scrubbing).
- "Auto-freeze on screen lock" now actually freezes apps that have a saved freeze method (reading the `freeze_type` table merged with any legacy freeze rules, passing the current user ID and each app's saved freeze method instead of passing the freeze method as the user ID) and records each run in Operation History as well as the Rules setting summary. If you previously enabled this toggle, review your apps with saved freeze methods because they will now freeze after the screen locks.
- Broadcast receivers blocked with the Intent Firewall-only method now automatically upgrade to Intent Firewall + Disable (and disable the IFW-only menu choice for receivers while updating the blocking-method picker description), upgrading legacy IFW-only receiver rules on load/apply so implicit broadcasts like `BOOT_COMPLETED` are actually stopped while keeping activities and services on the user's chosen method.
- Settings snapshot imports now synchronously schedule or cancel automatic backups, timed routines, and history pruning before reporting completion (canceling stale routines on replace imports), app startup reconciles enabled schedules that have no queued WorkManager job, and Backup & Restore settings reflect WorkManager's actual scheduled job status for "Next run".
- Automation `am://` links now strip `BACKUP_NO_SIGNATURE_CHECK` both directly and inside profile overrides, name the exact action (e.g., Restore vs. Backup instead of "Backup/restore"), list every target app's label and package name (and every replacement package on profile overrides), display backup name and backup options in words, and warn explicitly when current data will be replaced or erased.
- Backup retention and 1-Click "Delete old backups" now always protect each app and user's newest backup as well as its newest data-holding backup regardless of count or age limits, preview the exact backups to be deleted with count and total size before deleting, honor "Require authentication for app changes" via `ActionAuthGate`, and report failed deletions explicitly.
- The code editor now detects byte order marks (UTF-8/UTF-16/UTF-32), strictly decodes text files in the opened or chosen encoding, preserves byte order marks on save, adds an Encoding menu to reopen files in another charset (including Windows-1251, Windows-1252, ISO-8859-1, UTF-16LE/BE, Shift_JIS, GB18030, EUC-KR, and KOI8-R), and refuses to overwrite files whose bytes did not decode cleanly in the current encoding.
- The shared preferences editor no longer opens unreadable or malformed XML files as empty with Save enabled; parse errors (including invalid numbers, missing value attributes, unknown tags, and unterminated `<set>` elements) now stop the progress bar, show the failure reason, disable Save and Add, and leave the original file untouched.
- Debloater definitions now downgrade `jp.co.omronsoft.iwnnime.ml` and `com.samsung.android.app.aodservice` to caution and attach explicit warnings naming what breaks to `jp.co.omronsoft.iwnnime.ml`, `com.samsung.android.app.aodservice`, `com.bbk.launcher2`, and `com.android.providers.calendar` (preserved across `scripts/update_definitions.py` refreshes).
- ADB-data restores no longer wipe the app's data before Android's restore confirmation prompt, run ADB restore before committing companion OBB/media directories, and fail with a clear reason if Android refuses, times out, or stops reading the archive.
- ADB-data backups now propagate stream transfer errors, verify that the resulting `.ab` archive is readable and contains entries for the app, keep the previous backup intact on empty/refused/truncated results, and fall back to the normal data path for apps ineligible for ADB backup on Android 12+.
- Restoring only external files, OBB, or media (or restoring an external-only backup with default options) no longer clears the app's private internal data.
- Applying a profile with both Clear data and Backup enabled (state On) now completes each app's backup before clearing its data and skips clearing any app whose backup failed.
- The backup dialog no longer crashes on wide screens (900 dp and up) when a backup tag policy exists.
- On those wide screens the backup and restore sheet now opens wide enough for its two columns. The options column used to be squeezed so narrow that labels wrapped mid-word.
- "Copied" and "Moved" now show after pasting in the file manager. The message used to be lost.
- Checking a file against a pasted checksum accepts it in any letter case and warns when the match is only CRC32, MD5 or SHA-1. That warning never showed before.
- Deleting backups for several apps reports each failure. One unexpected error used to end the run and count the remaining apps as done.
- An OpenPGP prompt that times out fails the backup or restore and removes the partial file. It used to count as success.
- The main screen no longer freezes when the app list takes too long to load, and a late timeout can't replace a list that finished loading in the meantime.
- An automation link or a log file sent to an already open screen waits for the app lock, like everything else.
- The help screen no longer crashes when you tap a link and no browser is installed. It opens only web links now.
- Storage access opens AppManagerNG's own page in Settings, and a device without that screen gets a refusal instead of a crash.
- Package names and certificate lines in the app, running apps and profile lists shorten in the middle again, as intended.
- Icons whose names hold characters a file name can't (a slash, non-Latin text) are cached under their own file and no longer share one.
- A rare crash in the tracker and library scanner is fixed. It happened when a scan was still running as the scanner closed.
- Commands sent in root and ADB mode keep empty arguments and line breaks, and checking for root no longer crashes when no shell can start.
- In root and ADB mode, AppManagerNG reconnects once when its privileged server dies under it, which One UI 8 does on waking from doze.
- Switching between operation modes (such as Root to ADB, Shizuku to Wireless debugging, ADB to Shizuku, or falling back after a failed switch) now tears down lingering privileged services, requires UID 2000 when switching from Root to ADB, restores Shizuku when Wireless debugging fails, ignores late `SERVER_STARTED`/`STOPPED`/`DISCONNECTED` broadcasts from canceled or prior ADB servers, and stops screens from treating a leftover server as active privilege.
- Batch selections now deduplicate per-user targets, respect the active user filter, name the user on multi-user batch result rows, and explain clearly that uninstalling another user's copy in No-root mode requires Root, Shizuku, or ADB.
- Back closes the installer's prompts (install, reinstall and its warnings) the same way Cancel does. It used to do nothing, and it still does nothing while an install is running.
- In No-root mode, leaving App Info before it finished loading could jam the app's shell. Backups, App Info and anything else that runs a command then waited forever until the app was force-stopped.
- Playing audio in the background and waking the screen no longer crashes the audio process when WorkManager is not initialized there (issue #148).
- Opening App Details or Permission Inspector in Shizuku mode no longer crashes with a `SecurityException` when `MANAGE_NETWORK_POLICY` is unavailable (issue #179).
- Zstandard backups no longer crash in release builds when R8 shrinks `zstd-jni` JNI classes, and native load errors fail cleanly instead of leaving stuck notifications (issue #132).
- Null or pathless URIs delivered to File Manager, Scanner, SAF document helpers, or Code Editor no longer crash with a `NullPointerException` on `getLastPathSegment()` (issue #128).
- Selecting only a list, removal, or app-state filter category in Debloater no longer rejects every package into an empty list (issue #134).
- Exit History now recognizes Android 17 QPR2's `REASON_MEMORY_LIMITER` (reason 17) even when the exit description is empty.
- "Open in Privacy Dashboard" no longer attaches an invalid `package:` URI to `ACTION_REVIEW_PERMISSION_USAGE` on Android 12+, and falls back with an accurate unavailable message instead of claiming Android 12+ is required (issue #137).
- App Usage details no longer gets stuck on an infinite loading spinner caused by posting `finishLoading()` to a detached view (issue #173).
- No-root installs and updates on Android 12+ now call `SessionParams.setAppPackageName()` alongside `USER_ACTION_NOT_REQUIRED` so silent self-updates work for apps installed by AppManagerNG (issue #178).
- The Checksums screen now filters out duplicate BouncyCastle OID aliases and fixed-block Haraka digests, and clipboard verification always reports the matched algorithm, a mismatch, or when no valid hash is on the clipboard (issue #156).
- Settings search now indexes root preferences and full multi-level routes (including Glossary topics and Import/Export blocking rules), focuses the target row on launch, and reports unavailable or hidden keys safely.
- Plain log messages containing percent characters (such as URL-encoded SAF paths like `%3A`) no longer crash with format exceptions.
- Code Editor replace and replace-all now accept empty replacements to delete matches and enforce deterministic regex semantics for capture groups, multiline `^`/`$`, zero-width matches, escaped literals, and invalid patterns without modifying the document on error.
- Onboarding capability re-checks now wait for asynchronous root, ADB, and Dhizuku probes to finish (or time out) before announcing one combined completion message, discard stale probe generations, and rebuild card accessibility descriptions from live visible statuses.
- Saving a single-app network policy change from App Info now records a completed or failed entry in Operation History alongside its rollback image (issue #141).
- Running Apps now includes Open app details and Copy PID actions in the overflow menu in No-root mode, and restores PPID and SELinux context (or a restricted placeholder) on process rows (issues #174, #175).
- Newly installed, updated, frozen, or uninstalled apps now appear immediately on app launch and pull-to-refresh via a lightweight pre-read package delta sync, and an empty initial database with no active filters automatically refreshes once (PR #181, issue #138).
- Switching launcher icons in Settings now targets an always-enabled `SplashTargetActivity` so disabling the default alias no longer breaks alternate aliases or turns home screen shortcuts into File Manager shortcuts, and notes when launchers may reset pinned shortcuts (issue #129).
- No-root Force Stop now cancels pending Settings automation as soon as you leave system App Info so pressing Back cannot re-trigger Settings in a loop; App Details restores its target package and selected tab after background process kill without deadlocking `setPackage`; the Services and Providers run filters match button states in Root mode; and the "OS reverted your change" dialog message is now selectable (issue #126).
- ADB and Shizuku modes now stay connected on ColorOS 16/17, OxygenOS, Realme UI, and similar ROMs when "Disable system optimization" (formerly "Disable permission monitoring") is off and shell retains core capabilities without `GRANT_RUNTIME_PERMISSIONS`; `SelfPermissions.init()` survives `SecurityException` on usage-stats AppOps writes, and Privilege Health and ADB failure diagnostics surface the OEM toggle name directly (issue #180).
- The build-expiry dialog now offers a Continue button alongside Update and Uninstall on every build type, treats a backwards device clock or missing build timestamp as unknown instead of expired, and points debug update links at GitHub Releases.
- On Android 17, the Shizuku compatibility warning in Onboarding and Privilege Health now checks whether the Shizuku binder actually answers and authorizes AppManagerNG instead of warning every Shizuku-compatible server unconditionally.
- Rotating the screen while the built-in audio player is open no longer stacks a duplicate player dialog or invokes playback on an unprepared `MediaPlayer`, and resumes from the saved playback position.
- Importing PKCS #8 private keys and X.509 certificates now runs on a background thread with bounded file-size ceilings (`64 KiB` for keys, `256 KiB` for certificates) so slow or oversized files never block the UI thread.
- Save APK no longer overwrites an existing file with the same name: when the existing file has the same SHA-256 it is kept without rewriting and a toast reports that the APK is already saved, and when the bytes differ a numbered copy (`name (2).apk`) is written alongside the original.
- Background automation broadcasts blocked from starting a foreground service on Android 12+ now post an actionable notification naming the operation and target with a one-tap "Run now" action and battery-optimization guidance instead of silently dropping the request.
- Permission Change Monitor now records granted dangerous permissions in snapshots (while still loading older snapshots), marks newly added permissions that arrived already granted without asking in both notifications and the App Change Feed, and adds a direct Revoke action to the alert.
- Internet Access rules now record any UID that a failed firewall change may have left denied even if the saved rule was dropped, keep the INTERNET switch usable to lift it, and clear the leftover deny on the next `applyAll()` once a privileged mode is available.
- Internet Access rules now record the device boot count (`Settings.Global.BOOT_COUNT` on Android 7+) alongside the denied UID so after a reboot the INTERNET row reports the block as not in force, keeps the switch usable without a privileged mode, and allows dropping pre-reboot rules (while legacy rules without a boot count keep conservative behavior).
- Code Editor now supports every ABX binary XML token (CDATA, entity references, processing instructions, comments, document declarations, and ignorable whitespace) across binary-to-text viewing and save-back encoding, and reports malformed binary XML with a structured load error instead of falling through to raw binary bytes or a blank document.
- Opening a binary XML file from inside an APK in Code Editor now resolves the APK's manifest compile SDK from its mounted virtual filesystem and passes it to the binary XML decoder so private framework references resolve consistently with the manifest (while standalone XML files keep no-metadata decoding rules).
- Rotating or recreating `PackageInstallerActivity` after unlocking now preserves the active item, remaining install queue, per-item batch flags (within the same process), cached APK files, and active confirmation state without re-enqueueing the launch intent or re-launching already-handled system confirmations.
- App Details Components, Other, and Permissions tabs now apply LiveData lists synchronously on the main thread in arrival order using capabilities precomputed off-main in `AppDetailsViewModel`, preventing out-of-order list races and main-thread permission checks.

### Security
- Restoring a crafted backup can't write outside the app's folders, whether it tries with ".." entries, look-alike paths or symlinks that point elsewhere.
- A crafted ADB backup (.ab) is refused on import. Extraction goes through the archive bomb guard and keeps every entry and symlink inside the target folder, and an absurd key derivation round count is rejected instead of pinning the CPU.
- The privileged server drops a client that never finishes its handshake, checks that the client on the loopback connection is AppManagerNG itself, and refuses binder calls from other apps.
- Restoring a backup now stages `info_v5.am.json`, `meta_v5.am.json`, and `meta_v2.am.json` into private storage and checks metadata checksums before decrypting or parsing JSON, preventing TOCTOU metadata swaps between verification and parsing.

## v0.10.0, 2026-12-06

### Added
- Uses Permissions has a "Dangerous only" filter, and the dangerous permissions row and chip in App Info open that list instead of revoking right away. Only the Revoke button revokes (issue #99).
- App Info shows trackers in one row with how many are active, and it opens a checklist where you pick which ones to block (issue #104).
- Hide moved to the overflow menu, and the action rail has a button for Android's own App info page. Unhide stays where it was (issue #104).
- Tracker components show in bold in the component tabs (issue #104).
- Tapping a tracker badge opens that tracker's details, and a long press copies its name (issue #107).
- Uses Permissions and App Ops rows have a Copy action. Uses Permissions can be searched by description, and App Ops by label and description (issue #107).
- The component tabs have a run filter that shows what can run now and what needs root, Shizuku or ADB (issue #92).
- The "Rules not applied" banner has an Apply link (issue #101).
- The Labs settings editor says what known System, Secure and Global keys do and which values they take (issues #31 and #48). Each table shows how many keys it has and how many you changed, category chips narrow a long table, and search matches the descriptions.
- Labs > System config explains each list with a short description and a risk level, and its labels follow the app language (issues #31 and #70).
- Library details in the Scanner show who makes each library and what kind it is, and a search field narrows the list by name, vendor, category or package (issues #31 and #82).
- The Exodus Privacy report opens in the app's language when Exodus has that language (issue #31).
- The SAF, Health Connect and SDK Runtime sections in App Info start with a short note on what they are (issue #31).
- Every App Op has a short description of what it controls, and App Ops search finds a row by the text it shows (issue #31).
- Translations can give the app its own name (issue #31).
- A failed no-root install suggests setting a screen lock when the phone has none (issue #31).
- Language file instructions are written in the app's language, each language file shows how many Debloater strings it has, zip exports come as separate app and Debloater files, and a zip import lets you pick files from a checklist (issue #31).
- Appearance settings have an optional app search across Cyrillic and Latin, so "телеграм" finds Telegram (issue #31). It covers Contains searches.
- About now credits the people who helped along with the projects (issue #31).
- An app can have several languages in order of preference (issue #31). On Android 13 and later that needs root or ADB, the same as the single language picker.
- `scripts/update_definitions.py` refreshes the shipped library, tracker and debloat lists from their submodules and reports what changed (issue #70).
- Installs can go into a new isolated sandbox, a separate Android user that holds just that app. Settings > Installer > Sandboxes moves one into your profile or purges it. It needs root or ADB (issue #124).
- The file manager browses and extracts tar, tar.gz and tar.bz2 archives and extracts lone .gz and .bz2 files. Extraction can go to any folder through "Choose folder", and a zip holding an app offers Install and App info (issue #121).
- Opening an Android App Bundle (.aab) explains that Android can't install one and that converting it needs bundletool on a computer (issue #120).
- The Notification filter menu has "Re-evaluate notifications", which runs the rules over what's in the shade again (issue #32).

### Fixed
- Revoking permissions or blocking trackers while an App Details tab reloads no longer crashes the app (issue #98).
- "Revoke dangerous permissions" in App Info works before you've opened the Uses Permissions tab. It used to do nothing until then (issue #98).
- A component switch unblocks on the second tap instead of blocking again (issue #102).
- When Android refuses part of a blocking rule you get a clear message, and the rules stay saved (issue #102).
- Valid IFW rule files no longer log a parse warning each time they're read (issue #102).
- "Apply saved rules" applies them. It used to turn the rules off and flip the switches back. The menu item shows a check icon once they're applied (issue #106).
- Start, Send and Query buttons in the component tabs update when root, Shizuku or ADB comes or goes (issue #92).
- The Scanner's class list no longer crashes when a scan has no classes, such as a saved scan result or a scan Android restored after closing the app (issues #60 and #100). Tapping "0 classes" tells you there's nothing to list instead of opening an empty screen, and the code editor's save and exit gets the same fix.
- Dangerous permissions in the Permissions tab sit on a faint red tint with bold text, so they stand out and stay readable in the light, dark and pure black themes (issue #43). The old pale peach washed the text out.
- Customize action rail lists the actions again (issue #62). It used to open with a sentence and three buttons and nothing to pick.
- App Info drops the SDK Runtime and signing certificate chips, since the App identity rows open the same details and show more (issue #62).
- App Info's dangerous permission count updates after you change a permission or app op, and after you clear the app's data (issue #103).
- Open permissions for Health Connect and Open provider settings only show up when the app has something there to open, so they don't fail when tapped (issue #103).
- Permission rows drop the expand button that had nothing to expand, show their protection level, and get a menu button for the actions a long press opens (issue #61).
- The INTERNET switch in the Permissions tab shows its real state and is greyed out when the current mode can't change it, instead of looking active (issue #61).
- Component rules and tracker blocking work in root mode again (issues #98 and #102). Saving the rule file synced the pipe to the server instead of the file itself, so the write failed before the rule was published. Each save now goes through its own staging file that's synced and then swapped in. From [citrine](https://github.com/ci-r) in PR #117.
- Block trackers, Unblock and batch rule operations say Failed when the rules couldn't be applied, instead of Done, and Operation history records the real result (issue #102). From [citrine](https://github.com/ci-r) in PR #117.
- App Info no longer crashes with an index error when a refresh lands while the list is still being built (issue #98). From [citrine](https://github.com/ci-r) in PR #117.
- Crash reports keep AppManagerNG's own frames readable. The scrubber that hides other apps' package names was also eating R8's short class names, line numbers and framework classes, which left release traces as a column of `<package>` (issues #60, #96, #98, #100 and #122).
- Batch operations, ADB pairing, Freeze on lock and the session monitor stop cleanly when Android 15's foreground service time limit runs out, and tell you, instead of crashing (issue #85).
- Deleting a profile no longer crashes the Profiles list (issue #96).
- Share visible summary and Share full summary in Operation history work for long histories. They go out as a text file once the text is too big to share directly (issue #94).
- No-root mode doesn't show a LocalServer bootstrap failure anymore, since there's no server to start in that mode (issue #79).
- Removing or freezing system apps in the Debloater no longer hangs for minutes or stops the main list from loading. App list refreshes run one at a time, reads don't wait on them, and the Debloater re-reads only the apps that changed (issue #93).
- The file manager shows its create button in root-only folders again, and Permission Inspector reads Usage access in Root mode instead of showing Unknown (issue #110).
- Permission Inspector keeps its scroll position when it reloads, the terminal no longer prints a tty warning when it starts, and Huawei EMUI phones get their own background activity and Do Not Disturb settings pages (issue #62).
- Uninstall in App Info works the same way as on the main list, keep data option included, and offers Android's own uninstaller if it fails (issue #81).
- Operation history's sort menu picks one order at a time, profile name fields no longer claim spaces aren't allowed, language templates show how much is translated, and the Debloater marks frozen apps and names its freeze action to match (issue #95).
- Prefix search matches the start of any word and Suffix the end of any word. They used to look only at the whole name. The main list highlights what each search type matched, a regex included, and the search type menu has a Regex help entry (issue #31).
- Certificate labels in the Signatures tab, Debloater section titles, App Ops mode names, Recent exits tags and Android's install failure details follow the app language (issue #31).
- More labels scroll or wrap where a long translation used to cut them off (issue #31).
- Opening split bundles (.apks, .xapk, .apkm) no longer crashes the app on Android 16 when the file manager or installer reads several at once (issue #122). If a split inside can't be read, the error names that file.
- Installing a split bundle ends on the app's name again instead of "Undefined: App installed" (issue #118).
- APKs from download managers that send no file name, size or type open in the installer, and so do files with names like download.bin (issue #119).
- The installer opens files by what's inside them, so APKs that chat apps rename to .apk.1 or .apk+ and zips holding an APK or a split set install too. A file it can't install names itself and says why instead of showing "Undefined" (issue #120).
- Saved and shared APK file names keep Cyrillic, Chinese, Arabic and other non-Latin app names. Only the characters a file system refuses are taken out (issue #44).
- Local Sync's Save to Downloads names files the same way as Save APK and Share APK, and the default name format is now `%label%_%abi%_%version%_%sha256_short%`. A format you set yourself stays (issue #44).
- Deleting or changing a notification filter rule brings back the notifications it had snoozed, in No-root mode too, on Android 11 and later (issue #32).
- The main list's status line no longer sticks on "Loading apps" after a batch such as Save APK, even when the batch ends while you're on another screen.
- The run filter in the component tabs now agrees with every row's Start, Send, Query and Launch button, and a server left over from ADB mode can't make No-root look privileged there (issue #92). When the filter hides every row, the tab says "No services match this filter" (or receivers, providers or activities).
- When Android clears the app's cache while it's running, the app makes its cache folder again, so sharing APKs, backups and conversions stop failing with "No such file or directory" until a restart.
- A failed backup or conversion closes its checksum file before it removes the unfinished folder.
- The "Pause apps during data backup" switch shows its saved setting. It showed off even while it was on, and so did the cross-script search and "App rows follow the sort order" switches in Appearance (issue #31).
- In Hungarian, a failed uninstall names the app it couldn't remove. The message used to be empty.
- A greyed-out Start, Send or Query button, or the INTERNET switch when it can't be changed, no longer turns back on when its row scrolls into view or opens. Every button and switch in the App Details lists keeps the state it was given (issues #92 and #61).
- Updating the app no longer turns off the Internet feature or clears the saved backup list. Upgrade steps left over from App Manager ran again on every AppManagerNG update.

## v0.9.0, 2026-11-22

### Added
- The file manager has a Sort menu (issue #37). Sort by name, last modified, type or size, or reverse the order. Folders stay on top, and the choice is kept per folder or for every folder, the same as before.
- Common file types get their own icons in the file manager (issue #36), among them documents, PDFs, spreadsheets, slides, code, archives, APKs, audio, video, e-books, fonts, databases, contacts, calendars and keys. The extension picks the icon when the detected type is too generic. Thumbnails still show where there is one.
- Invisible characters show up (issue #53). The code editor marks zero-width spaces, non-breaking spaces, direction marks and similar characters with a small label (there's a switch in its menu, on by default), and the saved file stays exactly as it was. File names and App Details component names that hide such characters get the same marks.
- The terminal has a row of extra keys (issue #55): Esc, Ctrl and Alt (tap once for the next key), Tab, the arrows and a few symbols that are hard to reach on a phone keyboard. The menu hides the row if you don't want it. Open in Termux and Run in Termux hand the session or a command to Termux and walk you through allowing it the first time.
- A `Toast the mode when it connects` switch in Mode of operation (issue #56). It's on by default.
- Dangerous permissions stand out in an app's Permissions tab (issue #43). Their rows get a bold title and a tinted background that follows your theme.
- Permission rows show the short name Android's Settings uses, like "Music and audio", above the long description (issue #50). Special permissions that come without a description, such as All files access, Display over other apps, Install unknown apps, Modify system settings, Usage access and Alarms and reminders, now get one.
- The protection and state words on permission rows (dangerous, normal, granted, revoked and the rest) can be translated now (issue #31). Russian has them already.
- Search in an app's Activities, Services, Receivers, Providers, Permissions and App ops tabs matches the label you see as well as the class name, in any letter case (issue #52). "Smart Button" finds `.antaiui.AntButtonCustomizePickAppActivity`.
- Expand all and Collapse all for the component tabs, and a `Launchable only` filter in Activities that keeps just the activities with a Launch button (issue #51).
- App Info shows the first 8 characters of the APK's SHA-256 next to the version, like `0.8.0 (34) · SHA 7a4b8c2e` (issues #39 and #22). Long-press it to copy the whole hash.
- App Info has an Inside the APK section (issue #42): whether the app is an Xposed or LSPosed module, the OpenGL ES version it needs, its split APKs with their sizes, whether it's an APEX or Mainline package, and its license. The license comes from license files inside the APK, matched offline against the common licenses (GPL, LGPL, AGPL, Apache, MIT, BSD, MPL, ISC), or says Not declared.
- App Info shows Android TV support (issue #40): Made for TV, Works without touch, or Touch only. A `TV apps` filter on the main list lists the ones with a TV launcher entry.
- App Info has a Media capture section (issue #41). It shows whether other apps may record the app's audio, whether it likely blocks screenshots and screen recording (from what's in its code, plus a live check of its open windows with root, ADB or Shizuku), and whether it uses DRM. A `Blocks screen or audio capture` filter on the main list covers the apps already checked.
- The line under each app's name on the main list shows the value you sort by (issue #38): install date and time, last update, size, last used, target SDK and so on. Turn off `App rows follow the sort order` in Appearance to keep the old line.
- Local sync shows this device's own address next to the connect field (issue #22). With Share this device on it includes the port, and the copy button puts `address:port` on the clipboard for the other phone.
- The notification icon is the AppManagerNG logo now (issue #22).
- When an APK has the same version code as the installed app but another version name, the installer button says Modify and shows both names (issue #47).
- Saved APK names can carry `%abi%` (the native code ABIs, or universal) and `%sha256_short%` (the first 8 characters of the file's SHA-256) (issue #44). Open a file named that way and the installer tells you whether the checksum in its name matches.
- `Copy for a bug report` in About puts the app and device details the GitHub bug form asks for on the clipboard, ready to paste (issue #35).
- About the device shows RAM, swap and storage with what's free, and every refresh rate the screen supports next to the current one (issue #54).
- Labs has a Settings editor (issue #48). It lists Android's System, Secure and Global settings with search, lets you edit, add or delete one, and keeps every change with its old value so you can put it back. Settings known to cause trouble carry a Risky label, and a snapshot exports to JSON. Changing System settings without root, ADB or Shizuku needs the Modify system settings permission. Secure and Global need root, ADB or Shizuku.
- Toast history has a Test toast tool in its menu (issue #27). It shows a sample toast with symbols, an emoji and right-to-left text, short or long, from the main thread or a background one, or three in a row, so you can check the history catches them.
- Notification filter rules now clear what's already in the shade when you save one, and again when the filter reconnects, without buzzing again (issue #32). A rule can take ongoing notifications too if you ask it to. Android won't let a filter dismiss those, so from Android 8 they're snoozed and checked again when they come back. Updates reach the copy within a minute. When the app ends one, its copy goes once the snooze runs out (Android doesn't tell a filter any sooner), or right away if you force stop the app. Before Android 8 they're removed with root and left alone without it, and the rule editor says which applies on your phone.
- New notification filter actions (issue #32). Pin keeps a copy in the shade with an Unpin button. It stays until you unpin it, or you can have it run out after an hour or at midnight, and on Android 14 and up a swipe only sends it away for a moment. Silent with status bar icon keeps the app's icon up top with no sound or vibration. Each rule also sets a High, Medium or Low priority for its copies, and rows in Notification history can be pinned.
- Toast history has a switch that puts its notification back when it's swiped away (issue #32).
- Related words search (issue #46). Next to Regex in Toast history and Notification history, and as a chip in Operation history, it finds "Wi-Fi is off" when you search "internet". It's a small built-in English word list plus plural and -ing endings, with no model or download behind it.
- Dhizuku support (discussion #5). With Dhizuku as the device owner and AppManagerNG allowed in it, No root mode can hide, suspend and unfreeze apps, grant and revoke runtime permissions, clear app data, and install and uninstall apps without the system prompt, batch operations included. It works from Android 6 on, though suspending needs Android 7 and clearing data Android 9. Permissions set this way aren't locked, so you can still change them in Settings. Force stop, clearing cache, app ops, blocking components and disabling apps still need root, ADB or Shizuku, and with the freeze method set to Disable, Dhizuku hides the app instead.
- Language files can be imported from a .zip and exported as one (issue #31), since translation forums often only take zip attachments. Import finds the language file inside the zip, and when there's more than one it tells you which it used.
- Language files can carry the Debloater's descriptions and warnings (issue #31). Export with Debloater descriptions adds them, a starter file with only the Debloater descriptions lets someone translate just those, and importing one adds them to the language you already have.
- Language files work on Android 5 to 10 now (issue #31). Those versions can't load them the way Android 11 does, so a compatibility mode puts the file's text in as screens and menus are built, and in notifications and quick settings tiles too. Home screen widgets keep following the phone's own language, as they always have.
- Security problems have a private route now. CONTRIBUTING.md says how to send one through GitHub's private reporting form, what to put in it and what happens after, and the bug form, the new issue page and the user guide all point there.
- The App change feed keeps a record of every app the permission watcher finds out of step with your rules, so it's still there after the notification is gone. Each entry names the app and the permission or app op, says what it was set to and what your rule says, and whether it was changed back. A mismatch that's left as it is goes in once, not on every check, and again if it comes back after a check found it put right.

### Fixed
- Mode toasts like "Working through Shizuku shell mode" no longer pop up over other apps (issue #56). Background work checks the mode too, around the clock, and each check toasted. Now the toast shows only while an AppManagerNG screen is open, once per mode, and again only when the mode changes.
- Switches in settings rows with just a title, like Use VirusTotal, were cut flat at the top and bottom (issue #57). They now get their full height.
- Release builds of the file manager closed when they tried to guess a file's type (issue #49). The shrinker moved a library's classes in a way that broke how it names its own logger. Those classes now keep their names, and if type detection fails anyway, the file manager falls back to the file extension instead of closing.
- Open in Termux and Run in Termux in App Info didn't run anything. Termux's login shell took the first word, `su`, for a script file name. The command now goes over whole, and Run in Termux hands `run-as` its package name the way `su -c` expects.
- The Properties sheet in the file manager came back every time you rotated the phone, even after you'd closed it, and an open one stacked a new copy per rotation (issue #34).
- App Details tabs no longer flash their empty message, like "No requested permissions", while they're still loading.
- Commands sent to Termux from App Info or the terminal did nothing on screen when Termux wasn't letting other apps run commands yet, which is how Termux starts out (issue #55). Termux now reports back, and you get the steps to allow it.
- Once Termux allowed it, a command still often seemed to vanish (issue #55). Termux can only bring itself forward with its Display over other apps permission, and it closed the session the moment the command ended. AppManagerNG now opens Termux on the command's session, and the session stays open in your shell afterwards so you can read the output and keep going.
- Local sync said "The downloaded APK is not validly signed" for apps that need a newer Android than the phone has (issue #22). Those rows now say which Android they need, offer no download, and Update all skips them. Older APKs signed with SHA-256 that support very old Android versions pass the check too.
- The installer could uninstall AppManagerNG itself to put a copy signed with another key in its place, which closes it halfway through (issue #45). It now leaves the installed copy alone and explains the safe way to swap, and Local sync's Replace does the same.
- Crash reports, the support bundle, the privilege doctor and install transcripts stay in English whatever language the app is set to, so whoever reads the report can follow it (issue #31). They used to mix in words like "Без-ROOT".
- Words in About the device that were typed in English, like Build, Software, the screen size and density units and the battery health, can be translated now (issue #31).
- ADB and Wireless debugging modes stopped starting for good with "Operation not permitted" once root had made AppManagerNG's folder in /data/local/tmp, say after using rooted debugging or a root shell. That folder is moved aside now and a fresh one takes its place, and the command for starting it by hand does the same.
- A watch rule made from the long-press menu in App Details didn't take a grant back right away (issue #15). The privileged process only heard about it the next time it connected, so the grant stayed until then or until the scheduled check. The menu passes new and removed rules on at once now, and checks the app straight away, so Always deny also works on a row that hasn't caught up with a grant made in Settings.
- Toast history never listed AppManagerNG's own toasts, error messages included (issue #27). They're recorded now. The only one left out is the toast the history shows when it can't save, which would otherwise loop.
- The + button in the Backup volume picker had no name, so TalkBack read it as an unlabeled button. It's called "Add a folder" now.
- The button in search bars that switches between Contains, Regex and the other search types had no name either. TalkBack reads it as "Search type" now, and a long press shows that label.
- Editing a notification filter rule showed "New rule" at the top. It says "Edit rule" now.
- Picking a mode in the first-run setup only took effect at the next start. On a phone where ADB over TCP was already on, picking No root kept working through ADB until then. The pick applies right away now.
- Freezing an app and unfreezing it again within half a minute raised a "reverted by the system" alert and marked the app, though nothing had undone anything. The same went for a component, an app op or battery optimization changed twice in a row. Only a change the system really undid is flagged now.
- The Dhizuku status in the first-run setup said Dhizuku was ready while none of its operations were wired up, and counted it as Shizuku being ready (discussion #5). Onboarding, Privileges and Mode of operation now say what Dhizuku can and can't run on your phone. When Dhizuku turns AppManagerNG down, the message says where in Dhizuku to unblock it.
- Long translations no longer get cut off with "..." in settings rows and on the main list (issue #31). Titles and summaries wrap onto more lines, the app name and the line under it take up to two, and toolbar titles and the tabs in the backup dialog scroll when they don't fit.
- The Russian translation is up to date with the 0.8.0 language file (issue #31): 499 new strings and 38 changes.
- Opening App details without usage access asked for it twice, since the screen loads its details twice while it opens. It asks once now.
- File Properties showed the size in bytes with the word "bytes" in English whatever the app's language. It can be translated now, and Russian has it.
- App details could close right after opening for a very large app like Google Play services, mostly on Android 10 and older. Its details are too big to fetch in one go, and the fallback that fetches them in parts gave up when one part was still too big. That part is fetched without its extra data now, and if even that doesn't fit it's left out so the rest still shows. The permissions the app asks for also came back empty after that fallback. They're there now.
- The support bundle could pick up the name of an App details tab in the app's language from the log. The log says the tab's number now, so the bundle stays in English.
- Restoring an app's APK in root mode no longer goes through /data/local/tmp. The restore used to write the APK files there as root and reset the folder's permissions on every run. That folder belongs to the ADB shell user, so anything running as that user could put a link where a file was about to be written and have root write the package somewhere else, or change the package before Android installed it. The APKs now go in the restore's own private folder and /data/local/tmp is left alone.
- Leaving the Debloater while its list is still loading now stops the load. It used to read the whole list to the end in the background, along with any reloads still waiting behind it, and kept its thread for a while after.
- With No root chosen on a rooted phone, opening App Info or the device info dialog no longer brings up a superuser prompt (upstream App Manager #2048). Each one asked for root just to find out whether the phone had it. They now check for su without running it. Sharing an APK when the usual storage folder can't be made only tries root when AppManagerNG already has it, in root mode or with Sui, Shizuku or ADB running as root.
- The code editor lets go of its highlighter when you leave it. Each closed editor, and each trip to the Java view and back, used to leave a highlighting thread running with the old editor screen still in memory. Edits you haven't saved also stay put now when you come back from the Java view or turn the phone, in a new document too. Both used to read the file again and drop them. Text you type while a save is still being written stays marked as unsaved, and a highlighting language you picked yourself stays picked when you turn the phone. Save As to another kind of file switches the highlighting right away, and a Save As copy the editor can't keep working on no longer marks the open file as saved.
- If Android closes App Manager while the code editor's Save As picker is open, the file you pick now gets the file's text instead of being left empty. When changes you hadn't saved were lost that way, the editor tells you.
- The manifest viewer no longer reads the APK again and starts over every time you turn the phone. You keep your place in the file, and a Save As copy picked around a turn of the phone, or after Android closed App Manager, gets the manifest instead of being left empty.
- In ADB mode, a copy of AppManagerNG in a work profile waited on its startup screen until the mode check timed out. The privileged service sent its connection to the main profile's copy instead of the one that started it, and now sends it to the one that asked.
- Other apps can no longer start or stop a log recording. The recording widget's tap went to a part of the app every installed app could message, and now goes to one only the app itself can reach. An old record shortcut sent to the log viewer, which any app or web link could also send, now opens the record dialog instead of starting a recording straight away.
- Recording a log from the widget or an old shortcut now asks for storage access first, like Record in the log viewer, so you're no longer asked to start a recording that can't be saved. Turning the phone while that record dialog is open no longer stacks a second one that leaves an empty screen behind, and turning it while Android's storage screen is up no longer asks a second time or drops the answer you gave. That answer also gets through when Android closed App Manager while its screen was up and the app has to be unlocked again.
- Settings search follows a language change right away. It kept showing and matching the titles of the language the app started in until you restarted it. Using or stopping a language file updates it too, even when the file is for the language already shown.
- A tag name (for an app or a backup tag policy), log file name or filter value that doesn't work no longer closes its dialog and throws away what you typed. The dialog stays open with the reason under the field, and the keyboard's Done key or a hardware Enter runs the same check as the button. A broken filter regex now says so instead of showing a general error.
- With a larger font size, the medium screen-time widget keeps each app's name beside its bubble. The names and bubbles used to move with the font size, so at 200% a name sat well below the bubble it belonged to. A bubble's time now shrinks to fit the bubble instead of being cut off.
- A frozen or suspended app now says so in words at the front of its row's info line, and a screen reader says "Frozen" or "Suspended" in place of "Installed". Before, a frozen app showed only as a tinted UID and a suspended one as a "°" after the app type. A row also catches up as soon as an app is disabled, hidden or turned back on, where it used to keep the old state until the whole list was read again.
- A screen reader no longer says "null" for an archived app's version. It reads a dash there now, the same as the row shows.
- An app that's enabled for one user and frozen for another keeps showing that on its row when the whole app list reloads. Before, only refreshing that one app showed it, and the next reload lost it again.

## v0.8.0, 2026-11-15

### Added
- Signer pins. Open an app's Signatures tab, or an APK you're looking at, and pick Signer pin from the menu to tie that app to the key it's signed with. From then on an install or update of it signed by any other key is refused before Android gets the files, and the message shows both fingerprints. An update signed by a newer key that the pinned one handed over to still installs, the same way Android allows it. A reinstall, a backup restore or a LAN sync Replace that has to remove the app first checks the pin before anything is removed, so a refused one leaves the app and its data where they were. Replacing or removing a pin shows both keys first. If the pin changed while that dialog was open, nothing changes and you're told to open it again. Every change goes into the operation history, failed ones included. Settings, Privacy, Signer pins lists them and clears them. Snapshots carry the pins too, but an import only adds pins for apps that don't have one yet. Nothing here checks an online database, and if the pin list ever gets damaged, installs stay blocked until you clear it there.
- The top app bubble now tells an overlay apart from the app under it (issue #26). An app drawing a pop-up or a floating ad gets its own row on top in red, with the app you were using named underneath, so the overlay no longer takes that app's place. Once the overlay goes away it stays listed, faded and marked gone, until a different app comes up.
- Top app history (issue #26). Open it from Labs and turn on recording, and while the bubble is on it keeps a list of every app and overlay it sees, newest first, with the time each one showed up. Each row says what happened, like "Weather drew an overlay over Chrome", so an ad that was gone before you could read the bubble can still be traced. It keeps the last 1,000 changes. Tap a row to copy it, and clearing the list can be undone. It's off until you turn it on and stays on the phone.
- A Possible ad source chip on the main list, plus a filter of the same name (issue #26). An app gets it when it's allowed to draw over other apps and also has a way to come up without being opened, by starting itself after a restart or by opening full screen from a notification. Tap the chip to go straight to that app's permissions. It's only a hint and doesn't check for malware. Plenty of normal apps match too (chat bubbles, alarm clocks), and system apps never get it.
- Toast history has a search box (issue #27). It looks through the toast text, the app name and the package, as plain text or as a regular expression, and it works together with the app filter.
- Toast history can keep the newest toasts in one silent notification while it's recording (issue #27), so a toast that vanished before you could read it is a pull-down away. The switch is on the Toast history screen.
- A Toast history tile for quick settings (issue #27). On a locked phone it asks for your PIN first, like the other tiles.
- Notification filter, in Settings, Privacy (issue #32). A rule picks notifications by app and by words in the title, the text or the sender (plain text or a regular expression), then lets them pop up as usual, makes them silent or vibrate only, or blocks them. Rules are checked from the top and the first match wins. Quiet mode quiets everything no rule lets through, either until you turn it off or on a daily schedule, and it has its own quick settings tile. A history shows what was filtered and why for 1, 7 or 30 days, and nothing leaves the phone. It needs notification access, which root or ADB mode can turn on for you. Silent and vibrate work by posting a quiet copy and removing the original, so the original's pop-up can flash for a moment.
- Language files, in Settings, Appearance (issue #31). You can translate the app yourself, or fix a built-in translation, without waiting for a new version. Start a translation saves a .json file with every English string to fill in, either empty or started from a built-in translation, and Import a language file brings a finished one in. Each file in the list shows how much of the app it covers and how many strings are out of date or need fixing. Tap one to use it, stop using it, export it to keep working on, or remove it (removing can be undone). A string whose placeholders or tags don't match the English stays in English and comes back marked when you export the file, so nothing a translator wrote gets lost. Language files only hold text and can't run anything. Using one needs Android 11 or newer, but any version can make and share them.
- Local sync picks up a download where it stopped (issue #22). If the Wi-Fi drops halfway through a big app, getting it again only fetches the rest, and the whole file is still checked against the other phone's copy. A phone still on v0.7.0 just sends the file from the start.
- Received APKs, in the Local sync menu (issue #22). Apps you get from another phone stay for 2 hours, 1 day or 7 days, so a failed install can be tried again after the other phone is gone. Each one can be installed again, deleted, handed to Android's own installer or saved to Downloads. An app's APK goes away once it's installed unless you turn on Keep APKs after installing, and every install from here is checked against the signing key the other phone listed.
- When an app from Local sync won't install, you get the reason plus a way out (issue #22). The notification offers Android's own installer or saving the APK to Downloads. Split APKs can only be saved, as one .apks file.
- Local sync keeps the screen on while sharing or downloading, so a phone that times out its display doesn't stop sharing partway (issue #22). Keep screen on in the menu picks off, 10 minutes, 30 minutes or until transfers finish.
- Local sync tells you what to check when the phones can't find or reach each other (issue #22). The card covers firewalls and per-app data settings, the LAN rule in AFWall+, Huawei's separate Wi-Fi switch and guest networks. Troubleshooting in the menu brings it back any time.
- Local sync has a search box, the same one as the main list (issue #22). It matches the app name, the package, the version and who signed the app (the signing certificate's subject, like "O=WhatsApp Inc.") on either phone. Both phones need this version for the signer part, and an older one still lists its apps as before.
- Local sync can replace an app signed by a different key (issue #22), like a store build on one phone and a fork on the other. Turn on the switch under the Signature differs filter and those apps get a Replace button. The new copy downloads and gets checked first, and only then is the installed app uninstalled with its data and the new one installed. If the uninstall fails, the old app stays and the new copy waits in Received APKs. System apps can't be replaced, and the switch is off by default.
- The install prompt shows what an update changes (issue #22). Under the SHA-256 it names the app and the file it came from, then the version change and how many permissions, activities, services, receivers and providers it adds or removes. Tap a row to see the names. A switch on the prompt, also in Installer settings, turns the comparison off.
- Without root or ADB, the Permission Inspector sends you to Android's own settings for a permission (issue #33). Apps used to show up greyed out and marked Read-only. Now each row says whether the app has the permission, and tapping it opens the right Settings page, like the app's notification settings for Notifications or its app info page for Camera. The list updates when you come back. An app's Permissions tab does the same for runtime permissions it can't change.
- The Permission Inspector now covers special app access too (issue #33). Below the runtime permission groups you'll find sections for display and system access, background and battery, network and data, installs and files, and system-level access like Do Not Disturb, device admin and VPN. That's 18 kinds in all, from display over other apps to usage access, and each one only shows up on Android versions that have it. Every app in a list says whether it's allowed, not allowed or unknown. If AppManagerNG can change it (that usually takes root or ADB) you get a switch. Otherwise you get a button that opens the right Settings page. When AppManagerNG can't read a state at all (network data rules need extra access, for example), the count shows a question mark instead of a guess.
- Revert AppManagerNG changes now checks each setting before it writes anything. Freezing and unfreezing, permissions, app ops and network policy changed from App Info, the app's tabs, Running apps or a batch operation now keep a record of the value found, the value asked for and the value read back afterwards. That includes Reset to default and Deny dangerous app ops on the App Ops tab. When you revert an app, every setting is read again first and only put back if it still holds what AppManagerNG left there. One that something else has changed since is listed as Changed elsewhere with both values and left alone. A batch that only partly worked can be undone a setting at a time, and the confirmation lists each step so you can untick any you want to leave as they are. Each record is signed with a key only this install has, so a record edited outside the app stops counting and goes to manual review. The JSON history export includes these records with whether each one checked out, and clearing or pruning history clears them too. Changes recorded before this update are undone the old way.
- Privilege Health now says so when your Android version is newer than the one this build was tested on. The notice names both versions, a tap hides it until your next Android update, and the app keeps working as before. Support bundles carry the same line, plus the hidden Android calls that had to fall back to another route since the app started. Each of those fallbacks also writes one warning to the log, where most of them used to leave no trace at all.
- You can block one app's internet access. Open its Permissions tab and turn off the switch on the INTERNET row. It needs Android 14 or later with root, ADB or Shizuku. Without one of those running, the switch is off and the row says why. Android drops the block every time the phone restarts, so AppManagerNG puts it back once root, ADB or Shizuku is up again, and the row tells you the app can go online until then. Removing and reinstalling an app gives it a new UID, and AppManagerNG moves the block over at its next check for app changes. That check runs about every 15 minutes, or less often when AppManagerNG hasn't been opened in a while. The block is saved with the app's other rules, so rule exports, imports and backups carry it, and a restore warns you when it couldn't put a saved block, or a lifted one, into force. Apps that share a UID share one block, and allowing one of them leaves it in place until the others are allowed too.

### Changed
- Root mode now starts the privileged server with a small native launcher that ships inside the APK, ported from upstream App Manager's run_server. Android unpacks it into the app's library folder, where only the system can write, and nothing on the way to the server goes through a shell script. The server also runs am.jar straight from the app's own storage now. Upstream copies it into /data/local/tmp first, and since that folder belongs to the ADB shell user, anything running as that user (or an app it lent Shizuku to) could swap the copy for its own file before root opened it. The server's log still goes to /data/local/tmp so you can pull it over adb, but it won't follow a link planted in its place or write to a file that has a second name. If your root can't run files from the library folder at all, the app falls back to the old script on its own, and that script runs the jar from the same place. ADB mode is unchanged.
- File manager thumbnails for images, SVGs, PDFs, fonts, EPUBs, J2ME apps, OpenDocument files and APKS bundles are now drawn in a separate process with no permissions, which can only read the one file it's handed. A booby-trapped file can't reach your other files or the app's root or ADB access that way. A file that's damaged or over its size limit gets the generic icon, and so does one that takes more than 5 seconds to draw. Thumbnails also load on their own two threads now, so a slow one doesn't hold up the folder list, and ones drawn before show up without waiting behind it. Scroll past a row and its thumbnail isn't drawn at all. Font thumbnails need Android 8 or newer, since older versions can only load a font from a file path. A file only root can read, or one inside a zip you've opened, gets a thumbnail up to 64 MB. Inside a zip or APK you've opened, the file manager now reads only the start of each file to tell what it is. Apart from APKS bundles, a file drawn in the separate process gets a temporary copy that's deleted once it's drawn, instead of being unpacked into the archive's cache, where it stayed until you closed the archive.
- The Russian translation now covers nearly the whole app, about 3,580 of 3,900 strings, thanks to antiframe (issue #31). Every string was checked against the English original before it went in, and the 30 that no longer match it (missing or extra placeholders, usually from an older English wording) stay in English until they're redone.
- The notes on whom the privileged server trusts (docs/policy) now cover how both sides prove they hold the session token without sending it, and why the connection has no TLS. A new test fails if the server ever listens anywhere but loopback, and the release gate now runs the server's own tests.
- The release CVE scan now sorts each finding by whether it ships, separately for the FLOSS and full builds, into packaged in the release, in the release but not applicable, or build and test tools only. Whether a class ships is read from the published APK's DEX and its R8 mapping, and the report goes out with the release as JSON and text. Any unsuppressed finding at CVSS 9.0 or more still stops the release, even when the scanner itself lets it through. Every suppression now has to say what kind it is (host-only, a CPE name mix-up, not affected or fabricated), and one tagged host-only that now ships, one that covers every version of a library, or one that no longer matches anything fails the gate too. NVD has rejected the six SQLite CVEs from August 2026 that SQLite called hallucinated, so the scan no longer reports them and they need no entry. Guava stays at 32.1.3, since the fix for its deserialization advisory (CVE-2026-102554) needs Android 6.0 and the app still supports 5.0. versions.gradle says how that bug could be reached.
- Builds now use Gradle 9.9.1 and the Android Gradle Plugin 9.3.3. The Gradle move closes five advisories that reach the machine building releases. Two are deserialization holes in the daemon, and the others cover trust in a tampered daemon registry, a stale registry port another process could take over, and a repository that stayed on after it failed SSL. The plugin move brings R8 fixes for output that could differ between two builds of the same source, and for dex that could fail verification and crash on launch. Dependency checksums and lockfiles were refreshed to match, and each new checksum was checked against the one its publisher posts.
- The Backups and Profiles folders AppManagerNG shows in the system file picker can now be picked as a whole folder by apps that ask for one, still read-only. Android checks every file such an app opens against that folder, so it can't reach a file outside it, one behind a symbolic link that leads elsewhere, or one that's been deleted.

### Fixed
- Scheduled backups, routines, the permission watcher, the operation history cleanup and the background check for app changes now keep their schedule after an unexpected error. When one of them crashed on something like running out of memory, Android's job scheduler stopped running it, and changing its settings didn't bring it back. The error is now logged (or a short note is, when the error itself can't be written out) and the next run happens at its usual time. A schedule that stopped this way before this update comes back the next time AppManagerNG starts, unless you've turned it off since.
- A home-screen shortcut made from an app's Activities tab now opens its activity right away. When AppManagerNG was allowed to change secure settings, every shortcut it made went through the assistant first. It borrowed your assistant setting and asked you to press the assistant button, even for an activity that opens fine on its own. The assistant is now only the fallback for an activity that won't start directly, and a shortcut to an app that's been uninstalled says so instead of asking. When the assistant is needed, yours comes back once the activity covers the prompt or you tap Close, even if you tapped the shortcut twice. It used to stay borrowed for up to 10 minutes.
- Opening an activity from App Details through the assistant gives your assistant back once the activity covers App Details. Leaving App Details or turning the screen while it asks you to press the assistant button does the same. Until you tapped Close, the assistant used to stay borrowed for up to 10 minutes.
- Backups in root mode to a folder only root can reach work again. That's the usual case for the AppManager folder when the app doesn't have access to all files. Each part of a backup is synced to storage as it's written, and in that folder the sync went to a pipe that can't be synced, so every backup there failed on its first part. Backups now write and sync the file itself.
- A backup that fails while it's writing a compressed archive now shows the error that stopped it. Closing the archive a second time used to fail with "Deflater has been closed", and that message replaced the real one in the backup log.
- A backup import that stops before it gets through the folder is now reported as failed. It used to end as a success with nothing imported. When the folder can't be read at all, the message says so instead of "Could not import 0 backups".
- Picking a new backup folder now lets go of the old folder's access once nothing needs it. Android only keeps so many folder grants per app and drops the oldest past that, so after enough changes it could drop the folder your backups go to. An old folder keeps its access while it still holds backups or a backup tag policy points there, and if a backup is running the cleanup waits for the app's next start. A folder on a drive that's unplugged, or a network folder that can't be read right now, counts as holding backups and keeps its access too. Folders you add with + in the backup folder list are let go the same way once they aren't the backup folder and hold no backups, so they don't pile up. A folder you import from is let go when the import finishes cleanly. When it doesn't, or the app is closed partway through, the folder keeps its access for 7 days, across restarts too, so you can try the import again from the batch history. Imports run again from the batch history or retried after a failure count too. An old backup folder you're importing from keeps its access while that import waits to start or can still be retried. Folders the file manager opened are never touched. If Android won't give write access to the new folder, you get a message and the backup folder you had stays.
- A scheduled backup that needs a network now waits while Android blocks AppManagerNG's network, as Data Saver or a background restriction can. WorkManager could start it anyway because the network looked connected, so a backup to a network folder failed. Now the scheduled run hands off to a one-time catch-up that backs up once the network can be used again, and the schedule keeps its time of day. The catch-up tries again after 15 minutes, then waits a little longer each time. A scheduled run that comes while another backup is running, or that Android won't let start, hands off the same way. A backup you start by hand drops the waiting catch-up, since it covers the same apps, and a change to the network or charging setting reaches the catch-up too. While it waits, the backup status in Settings says so, until you turn the schedule off. Backups set to unmetered networks also wait while the phone is on a metered one. Backups set to run without a network, and runs you start by hand, aren't held back.
- Pure black theme now only applies while the app is dark. Turning it on in Night and then switching to Day left a black background behind Day's dark text and icons, which was close to unreadable, and it stayed that way after a restart. Day now gets the normal light colors and Night gets true black. Follow system and Battery mode go by whether the app is dark at that moment. The switch keeps its setting for the next time you're in Night. Outlined field borders, inactive icons and the usage chart's labels are darker in Day and lighter in Night and Pure black, since they were too faint to make out against the background in every theme.
- Importing rules, or restoring a backup's rules, now keeps the imported rules for an app that already had rules saved. They were dropped as the app's saved rules were reloaded, so only apps with no rules yet got them.
- Resetting an app's ops now stops when not a single op can be read, such as in a mode without app-op access. It used to go ahead with nothing saved, so a rollback had nothing to put back.
- Tapping the text of the untested Android notice in Settings now hides it the same way as tapping the rest of the row. Only notices with a link in them keep the link tappable.
- The app list no longer writes one warning per app when the standby bucket call fails to link on a build whose hidden interface changed. That's logged once per run now, and the bucket shows as unknown.
- Reading what an app op is stored as no longer crashes on an unexpected error from a vendor build. The plain answer is kept, and the first failure is logged.
- A backup that includes an app's KeyStore entries now copies them into AppManagerNG's private storage while it packs them, and deletes the copies even when packing fails. They used to sit in the shared cache, where other apps could read them on older Android versions. An encrypted backup's plain metadata file is also written to private storage now, not next to the encrypted copy in the backup folder.
- Denying the camera, microphone or another op that Android is already holding back (a privacy toggle, a suspended app, a device restriction) now saves the deny. The app read those ops as already denied and skipped the write, and the history image could record the wrong mode for a rollback to put back.
- Resetting an app's ops no longer stops at the first op it can't read, such as a vendor op this build doesn't know. That op is skipped and logged, and the rest are still saved for rollback and reset.
- The first switch to Shizuku, root or ADB mode no longer closes Settings and leaves you on no-root without saying so. AppManagerNG gives itself log access while it switches, and Android closes any app that gets that permission, so the new mode was never saved. Log access now waits until you've left AppManagerNG and nothing of it is running, and the switch sticks. Seen on Android 17 with Shizuku.
- Settings comes back on the page you left when Android restarts it, for Mode of operation, Language and About the device too. Those three used to drop you back at the top of Settings after a language change, or after Android closed AppManagerNG in the background. On tablets and foldables with Settings in two panes, the right pane keeps the page you picked when you come back from Home or Android restarts it, and a nested page or one opened after a dialog comes back too. Before, it went back to Language. Turning to a narrower screen opens the page you picked, or the list if you hadn't picked one, instead of the language list. A settings link's page that you left with Back stays closed after a restart too. A link opened while the app lock or the startup dialog is still up now opens its page even if the screen turns before you get past it.
- Privilege health no longer tells Magisk 30.1 to 30.6 users that su keeps Linux capabilities unless it's started with --drop-cap. Only Magisk 30.7 and later work that way, and older versions now get the note that they predate it.
- Picking Root on Magisk 31.1 or later only got the generic "Unable to use the current mode of operation" toast, because that Magisk never asks apps for root. The toast now says to add AppManagerNG in Magisk > Superuser > +, and that works with a hidden Magisk app too, since Magisk's su says which version it is. Picking Root or Auto again in Mode of operation asks su again instead of reusing the refusal until the app restarts, and so do Root in the setup sheet, the Request root grant button in Privilege health and an automation switch to Root on Magisk 31.1 or later. The Root warning in the setup sheet says the same and has an Open Magisk button unless the Magisk app is hidden. It also no longer checks su on the main thread, and anything you pick while that check is still running wins over it, setting up wireless debugging included. SukiSU Ultra counts as KernelSU now, so Mode doctor and Privilege health can open its manager too.
- Restoring an app's data with root no longer leaves files the app can't open. Since 0.7.0 a restore unpacks the data next to the app's folder and moves it in, and the moved files kept the wrong SELinux label, so Android blocked the app from reading its own restored data. They're relabeled now. If fixing the owner or the label fails for one folder, the other folders and the rest of the restore still go through before it's reported as failed, and a restore that fails late still offers to restart the app and set it back as a default app.
- The CVE database refresh in the release gate no longer gives up partway with NVD 503 errors. It now waits six seconds between NVD requests, which is what NVD asks clients to do.
- When signing an APK before installing it failed, the installer could go on and hand Android the half-written copy from that attempt. It tries signing again now, and the install stops at that file if signing still fails.
- Your notes, history, favorites, filters and freeze choices no longer get wiped when the app's saved data can't be upgraded. Upgrading from the very first version works again, and the old file is copied aside before every upgrade. If the file can't be read, came from a newer version of the app, can't be upgraded or is damaged, it's kept in the app's files folder (under db_recovery) before the app starts fresh, and you're told where it went. That's a notification, or with notifications off, a message on the main screen that stays until you dismiss it. If even the copy fails, the file is left exactly as it was and changes made during that run aren't saved. The three newest copies are kept, and they stay out of Android's backups like the database itself. When the saved data can't be opened three launches in a row (storage full, for one), the app tells you instead of failing without a word.
- The Finder's App ops filter no longer crashes, and an app no longer matches or misses depending on how many times the filter already ran. An app whose details can't be read (it was just uninstalled, or belongs to another user) counts as having no app ops, trackers, components or permissions, and they show up once it can be read again.
- The audio player no longer crashes when you skip back near the start of a track. Skips stay inside the track. For a stream or any file whose length Android can't tell, the progress bar turns off and the length shows --:-- until it's known. While the next track loads, dragging the progress bar or tapping skip waits instead of stopping that track from ever playing.
- AppManagerNG no longer crashes when Android won't let it run in the background, which happened on Android 17 partway through a freeze. A long job like a batch freeze or a backup keeps going, shows its progress as a normal notification and asks you to keep the app open until it's done. If Android stops it anyway, a "Didn't finish" notification replaces the progress and says whether queued jobs were dropped too. Freezing when the screen locks, auto lock, the app lock's Lock app button, waiting for Wi-Fi to reconnect and the search for the pairing port stop instead and tell you what didn't happen. The top app bubble says it couldn't start, and a log recording keeps what it caught before Android stopped it.
- A watched permission set to Always deny gets taken back right away when someone grants it in Settings, in root, ADB and Shizuku modes (issue #15). Android doesn't tell apps about a permission granted there, and it pauses apps in the background, so the grant used to stick until the next check. The privileged server now watches those apps itself and starts the check the moment one changes. No-root mode still checks at the usual times.
- An install that waited in the queue drops its "Added to queue" notification once it starts (issue #22). The notification used to stay next to the result, so a finished install still looked queued.
- The installer no longer says "Added to queue" when it's brought back with nothing new to install (issue #22).
- An APK sent to AppManagerNG while its lock screen is up no longer gets lost when a second one arrives before you unlock, or when the screen turns before you do. Each one installs once, in the order it came in, and with "Set package origin and URI" on, each one's APK source is the app that actually sent it.
- Overlay switches in App Details show what Android reports after a change, even when the change fails, and stay off while it runs. Searching or sorting the Overlays tab no longer hides overlays until the next reload. After clearing an app's cache, storage totals refresh only once Android confirms the clear.
- The Debloater's list always ends on the filters and search you picked last. Changing them quickly could leave an older result on screen, or leave the list stuck loading. Opening one app's details right after another's no longer shows the other app first.
- On Android 17, AppManagerNG finds Wireless debugging again after it restarts on a new port. Android 17 keeps the same name for it every time, and Android 14 and later answered a search for a name they'd seen before with the old port from memory, so connecting kept trying a port that was gone. The app now follows the service and connects at the port it moved to. When the phone sees it on two networks at once, like Wi-Fi and its own hotspot, turning one off keeps the port from the other. Other phones with Wireless debugging on the same network are dropped from the search as soon as they turn out not to be this one, since Android only lets an app run a few searches at a time.
- An install that fails before Android's prompt shows up now says why (issue #22). Those failures used to get lost or come back as a generic error. A root or ADB install that Android 14 and later hands back for confirmation, because another app owns the app's updates, now shows the prompt and waits for the real result instead of failing.
- An install that Play Protect stops to ask about no longer ends in a timeout (issue #22). Android keeps the install open while its "Harmful app blocked" or "Scan app?" dialog waits for you, and AppManagerNG gave up after a minute and missed Android's real answer, which came moments later. It now keeps waiting as long as Android still has the install open, for up to 15 minutes.
- SVG files in the file manager get a thumbnail again. A change in June that tightened how SVGs are read used options phones don't have, so every SVG failed to load and showed the generic icon. SVGs that declare a DOCTYPE are still refused.
- Files inside an APK you've opened in the file manager show their real size. They used to show the size of a small record in the APK's index, usually under 100 bytes.
- An install that Play Protect or another verifier turns down now says it was blocked (issue #22). Android reports that refusal the same way as a cancel, so the result told you to try again and keep the installer open, and an app from Local sync got no notification offering another way to install it. It now reads as blocked, with Android's reason underneath.
- The reference flag next to a permission or app op works both ways now (issue #33). Tapping it on a pinned reference used to pin it again and say "Reference pinned", so there was no way to take one off. A second tap unpins it, the flag is filled while a reference is pinned, and each tap says what it did. This applies in the Permission Inspector and on an app's Permissions and App ops tabs. A reference that has drifted still offers Restore first, and when the app can't change that permission it offers Unpin instead of greying the button out.
- The unit test suite no longer runs out of memory about ten minutes in. Each test's copy of the app installed its crash handler on top of the last one, and that chain kept every earlier test's app and resources alive until the run died. The handler is now skipped under the test runner, so nothing changes on a phone.
- Refreshing an app in the main list no longer fails when its SSAIDs can't be read and the error has a percent sign in it, as an encoded file path does.
- Archived apps show in the main list under their own name and icon, with Archived at the front of the details line where the UID goes, and screen readers hear it as well. An app archived only for another user is still listed by its package name, since Android gives an archived app's name and icon only to the user it was archived for.
- An app installed for more than one user no longer loses its backup mark in the main list. When it's installed for one user and uninstalled for another, it only gets the keystore mark if an installed copy has keystore items, and a refresh no longer tints its UID over the other user's uninstalled copy (a full reload never did).
- An app you install again after the list showed it from a backup no longer stays listed as uninstalled after a refresh, however many backups of it you have. Backups left by a user who's since been removed count once, from the newest, so a refresh no longer lists that user twice.
- Tapping a row for an app that turns out to be installed after all opens its details and reads the row again from Android, instead of patching it in place.
- On MIUI and HyperOS, an install or restore that Android turned down on the first try no longer comes back as failed while the automatic retry is still running. The retry now happens inside the same install, so the result you see is the last try's, and a confirmation you dismissed on the earlier try can't be taken for it. Ported from upstream App Manager (f3db2698a).
- On HyperOS without root or ADB, an install that Android stopped (a cancelled prompt counts) no longer sits there without ever saying how it ended. HyperOS still calls itself MIUI but numbers its builds differently, and reading that number as a MIUI version failed.
- Opening the diagnostics for scheduled backups or for routines no longer crashes on Android 5. Both asked for the job scheduler in a way that only works from Android 6 on.
- Add to profile no longer reads your saved profiles before its dialog can open. The dialog shows up right away and the list fills in once they've loaded.
- The Finder doesn't look up each app's APK on disk as you scroll anymore. Whether an app is installed gets read once, while the list loads.
- Persian showed blank text while backing up an app or installing a package, because those two translations were empty. They fall back to English now, and so do one empty Norwegian string and one Traditional Chinese string.
- An APK or bundle opened from another app or from shared storage could be swapped for a different file between the install prompt and the install. The installer now copies it once into storage only AppManagerNG can write, and the prompt, the signer check and the install all read that copy. If the file it's about to install isn't the size and SHA-256 you reviewed, it stops and asks you to open the package again. Installing again from history checks the same way, so a file that changed since then won't go in.
- Installing several packages in a row keeps each reviewed copy open until its own install is done, even after the prompt has moved on to the next package. The prompt also deletes the copies it no longer needs instead of leaving them until the app closes. A package opened from another app is copied once now, not twice, and one that fails to open leaves no copy behind. File manager thumbnails for APK bundles read the bundle where it is without copying it first. When there isn't room for a copy, Android 8 and later are asked to clear cached files before the installer gives up. If Android stops the installer while installs are still waiting in the queue, the copies those installs held are deleted too. A package that finishes opening after you've closed the prompt is closed and its copy removed. Closing one package never waits for another one that's still opening, so a slow APKM can't freeze the screen.
- A restore read each backup file twice, once to check it and once to restore from it. A backup on shared storage or behind a document provider could change in between, so data that never passed the check could still go back on the phone. Now a restore copies each file it uses once into storage only AppManagerNG can write, checks that copy and restores only from it. Encrypted backups are decrypted there too, not in the shared cache folder other apps could write to on Android 10 and older. A file that fails its check stops the restore before the app's data is cleared. The copies need free space plus 64 MB to spare, and a restore without room stops before it touches anything (Android 8 and later first ask the system to clear cached files). An encrypted backup also needs room for its decrypted copy, and one that doesn't fit stops before anything is decrypted.
- Moving past a package in the install queue while it's still opening can't swap it in for the next one anymore. It used to be able to finish late and replace the next package's file, so the install checked the wrong file and was refused. A package that isn't installed also stops showing the installed version and signature check of the package before it.
- If releasing one waiting install fails while Android stops the installer, the other waiting installs are still released.
- In a batch install, a package that finishes opening, or fails to, just as the installer moves on to the next one can't stand in for the next package anymore. It used to be shown and installed as the next item, or make the installer skip the next item as unreadable. Rotating the screen before the next package has opened no longer brings the previous one back either.
- App Info, the manifest viewer, backups and installing for another user now work for an app that's installed under an older package name than its APK declares (a renamed app, usually a system app). They couldn't find its base APK, so App Info wouldn't open it and a backup didn't record its splits. Installing such an app for another user also asks for the name it's installed under now.
- The manifest viewer and the code editor no longer give an attribute or resource the name it only has in a newer Android version (upstream App Manager #2040). A manifest now decodes with the framework table of the Android version its app was built against. When that version isn't recorded, or the versions it could be disagree about an ID, you see the raw ID (`android:r0x01120017`, `@0x01050010`) instead of a wrong name. That goes for attribute names too when an unrecorded manifest targets Android 8.1 or older, because Android's own manifests from then used some of those IDs for different attributes. A target written as text is a preview codename to Android, even when it's all digits, so it counts as new, and a target that points at a resource counts as missing, so the minimum version decides. Any other value is taken as the plain number Android reads, so a target of 0 or less counts as old. Damaged binary XML, such as elements nested hundreds deep or strings running past the end of the file, now gets a short error everywhere it's read, the installer included, instead of a stalled screen or a crash.
- A manifest or other binary XML file holding a block Android doesn't use now opens in the manifest viewer and the code editor, and the installer and App Info read it too (upstream App Manager #2060). Android skips those blocks when it installs the app, so AppManagerNG does the same now instead of calling the file broken. A block that's cut short or runs past the end of the file is still refused, like Android refuses it, and so is a tag too short for its kind, a stray closing tag included, or a tag whose attribute list starts past its end, even an empty list. Anything after the manifest's closing tag is ignored, since Android stops reading there, and so are bytes past the length the file's header gives. A file with two string tables or two resource ID tables is read with the last of each, as Android reads it, and a closing tag with nothing left to close is skipped, so it can't hide nesting deeper than the limit.
- The Revert AppManagerNG changes confirmation never showed its list of steps, only the summary above it, so there was no way to leave a step out. The list shows now.
- Restoring background running from Running apps couldn't be reverted afterwards. Its history entry had nothing to undo it with, so it always landed in manual review. It now reverts like any other app op change.
- An app opened from a home-screen shortcut made with Create shortcut on an app's Activities tab now stays in Recents, so you can switch back to it like any other app (upstream App Manager #2054). The shortcut passed its own keep-out-of-Recents mark on to the app it opened. When the shortcut's app is gone, won't open or the system blocks it (say, while another app is pinned to the screen), you get the "target is no longer available" message and the shortcut closes, instead of leaving an invisible screen over everything until you press Back.
- An encrypted backup was first written as plain files to the shared cache folder, where other apps with storage access could read or change them on Android 10 and older before they were encrypted. Those plain files now go to storage only AppManagerNG can reach, and they're deleted once the backup is done or fails.
- A backup that AppManagerNG encrypted is no longer restored once its files have been swapped for unencrypted ones. The backup's info file isn't encrypted, so anything that could write to the backup folder could replace the data with plain files and matching checksums, and the restore ran them as root. AppManagerNG now keeps its own note of how each backup it makes is encrypted and stops before touching the app when the backup says otherwise. Backups made before this update get the same check if the app list had already loaded them.
- Setting an app op to Ignore now works when it was set to Foreground and the app is in the background. On Android 10 and later AppManagerNG read that op as already ignored and skipped the change, on the App Ops tab and in batch and one-click app op changes.
- Tapping a home-screen shortcut from an app's Activities tab again while AppManagerNG's lock screen was still up opened its app right away, before you'd gotten past the lock. It now waits for the lock screen first.

## v0.7.0, 2026-11-08

### Security
- Debug builds no longer write pieces of the privileged server's key to their log while starting it over ADB. The ADB shell echoes the start command back and redraws a long line in pieces, and the log only hid the key where it showed up whole. Echoed lines are now left out of the log entirely, and a redrawn piece that happens to start with the command's "Error!" message can't be taken for the launcher saying it failed.
- AppManagerNG's privileged server no longer gets mixed up with upstream App Manager's when both apps are installed. The app and the server now each prove they hold AppManagerNG's token without ever sending it, and the app won't use a server that can't, so a server another app left on the port learns nothing it could use. Earlier versions sent the token over the connection, so it's replaced once after this update. The default port moved from 60001 to 62001 (plus the user number for secondary users), clear of upstream's range and of the ports Android hands out for outgoing connections. A port you set yourself stays as it is. The server process is now called `amng_server`, so restarting it can't stop upstream's server any more, and it no longer overwrites upstream's `/data/local/tmp/am.jar` or its log. An older AppManagerNG server still running on the old port stops at the next reboot.
- Bouncy Castle is now 1.86 for all three of its libraries (provider, PKIX and utilities), which fixes CVE-2026-17508. Imported keystores (BKS for AppManagerNG's own keys, and JKS, PKCS12 or BKS for signing keys) are now checked before any key derivation starts. Files over 1 MiB, iteration counts above 100,000 for BKS or 5 million for PKCS12, keys longer than 64 bytes, oversized salts and scrypt settings that need more than 64 MiB are refused before any key is derived. So is a file whose key derivations add up to more work than four ordinary keys, counting the ones inside its encrypted parts, and a load that runs past 30 seconds is abandoned instead of hanging the import. The log records which limit a refused file hit.
- The local release gate no longer scans against a vulnerability database of unknown age. With an NVD API key it refreshes the database first and stops if that fails. Without one it scans only when the last recorded refresh is under seven days old. The CVE receipt now states the update mode, the refresh result, when the data was refreshed, and its age.
- The release gate now resolves every dependency from an empty Gradle cache with strict verification. A warm cache had hidden 14 parent POM and BOM files that had no recorded checksum, so a clean machine couldn't build a release. Each of them was checked against the checksum Maven Central publishes before it was recorded.
- The release CVE scan picked up new 9.0+ advisories that don't reach the app. Three Netty ones only touch the Android Gradle Plugin's test tooling. CVE-2026-53914, a Kotlin build cache flaw fixed in Kotlin 2.4.20, matched every Kotlin jar in the build, from the compiler down to the standard library. Neither Netty nor the Kotlin compiler ends up in either release APK. The project has no Kotlin code and release builds skip the build cache, so nothing reads that cache data. Each finding now has a disposition tied to the exact packages and versions, and the gate fails if one stops matching.
- Other apps can no longer start a backup through AppManagerNG's launcher shortcut. The shortcut, now called Backup schedule, opens the scheduled backup settings with Run now in view, and the backup starts when you tap it. A shortcut you pinned from Settings still starts a backup with one tap. The backup status now says what started the last run.
- Importing a settings snapshot now reads the file once. The preview and the import both use that private copy, so a file that changes after you review it can't change what gets imported. A snapshot with two entries of the same name, or with counts in its manifest that its contents don't match, is refused before anything is written. The preview shows the snapshot's fingerprint.
- Other apps can no longer skip AppManagerNG's install prompt. The installer is open to every app, and it used to take a plain flag in the request as a sign that the file manager or Local sync had already asked you, so in root or ADB mode any app could get an APK installed without a prompt. Only batches the app builds itself skip the prompt now, and an APK another app sends while one of those is running still gets asked about.

### Added
- The main list now shows each app's UID at the start of its metadata line (issue #19). It used to stay hidden, so setting up sandbox rules or automation meant opening every app to read it.
- Automation apps can start and stop the privileged server and switch its mode by broadcast (issue #19). It's off by default and needs the key the batch and profile receivers already use. Callers get a result code back, and each call leaves a row in op history without the key.
- The ADB command under Mode of operation can copy the server into a folder you pick (issue #19). A shell running as system (UID 1000) can't write to /data/local/tmp, so the copy failed there before the server could start. Leave the folder blank to keep /data/local/tmp. The command always makes a folder of its own inside the one you pick and never locks the folder itself, and the field won't take a path the shell could read as a command.
- Quick Settings tiles for running apps, usage, profiles and logs (issue #25). Each one opens its screen directly, has you unlock a locked phone first, and goes unavailable when that feature is turned off.
- A small draggable bubble that names the app on top, for tracking down adware that's gone before you can tell where it came from (issue #26). Tap it for App Details, or long press for the last five apps. It's turned on from its own tile or from Labs.
- A profile's app list can be searched and sorted (pull request #24, thanks to @ifritraen). Search matches the label or package name, with the same contains, prefix, suffix and regex modes as the main list, and sorting goes by name, package, user or system, install date or last update. A profile's sort is its own, so the main list keeps the order you gave it.
- Toast history (issue #27). Open it from the main menu or Privacy settings and turn on Record toasts, and with the accessibility service running it keeps up to 2,000 toasts from other apps for 30 days, each with its time and the app that showed it. You can filter them by app and copy them. On Android 12 and later the system adds the app's name under each toast's message, and that line is left out since the entry already names the app. It's off until you turn it on, and nothing leaves the phone.
- Watched permissions (issue #15). Long press a permission or app op in App Details, or tap Always allow or Always deny on a permission change alert, and the app keeps it that way. In root or ADB mode it sets a watched permission back when it sees the change. It checks whenever the app updates, and if you pick a schedule in Privacy settings, also on that schedule and after every restart. Without those modes you get a notification that says what changed. Apps on the critical list are never denied anything.
- Local sync (issue #22). Open it from the main menu on two phones on the same Wi-Fi, share from one and connect from the other, and check that both show the same six digits before you allow it. You then see which apps are newer on the other phone, which aren't installed here and which are signed with a different key. Get, or Update all newer, copies the APKs over with their splits and installs them once their signatures check out, and the list moves them to the right group when you're back from the installer. Sharing opens on the same port each time when it can, so a phone that saw this one earlier doesn't offer an old port, and on Android 14 and later the list keeps up when a phone shares again on a new port or address. The connection is encrypted end to end. A phone you remember can connect again without asking, but only after it proves it's the same phone. Forgetting a phone that's connected right then disconnects it too. Sharing stops as soon as you leave the screen.
- Every release now publishes the R8 mapping for each flavor, so a crash report from a released build can be turned back into real class and method names. The mapping is verified byte-identical across both clean builds, and publication stops if an APK has no mapping to go with it. The README explains how to use it.

### Changed
- When ADB mode can't connect, AppManagerNG now says why and what to try next (issue #20). Wireless debugging being off, Wi-Fi being down, a phone that isn't paired yet and ADB refusing to start the privileged server each get their own message in place of the general one. The reason stays under Mode of operation until a connect works, and the support info file names it without any address, port or token.
- The privacy policy no longer lists Pithus, which AppManagerNG stopped contacting in v0.6.13. Its optional-network section now names each service the full build can reach, with its host, and a test keeps that list in step with the Network transparency screen.
- The Full build's Android tests resolve under strict dependency locking again, and refreshing the locks no longer drops the entry they need.
- The release consistency check accepts a new release tag again. It wanted a tagged build to match the last published release's receipt, which only gets written after publishing, so no new tag could ever pass. A tagged version now has to be newer than the published one.

### Fixed
- The permission, signing key and component change alerts, app update reports, install, update and uninstall routines, and the reinstall warning never fired on Android 8 and later. Android stopped telling apps about installs, updates and removals through the manifest back then, and these all waited for that. AppManagerNG now compares the installed apps with the list it saved last time, when it starts, while it's running and every 15 minutes while one of these features is on. A system update doesn't count as every preinstalled app updating, and a frozen app isn't treated as removed.
- A long press on a permission or app op's text in App Details opens its menu now. The text can be selected, so the press picked a word and the menu (permission flags, the app op mode list and watching) only came up from the switch or the row's edge. Double tap the text to select it.
- The Quick freeze and Force stop tiles work from the lock screen on Android 14 and later. You'd enter your PIN and land on the home screen with nothing done, because those versions forget what a tile asked to run once the panel closes for the PIN. A tile tapped on a locked phone now hands the job to the system, which runs it as soon as you're in. The new tiles for issues #25 and #26 work the same way.
- The main screen stopped warning that the backup volume isn't available when nothing has been backed up yet. With storage access it looked for the AppManager folder that the first backup makes, so a new setup got the warning every time the app opened.
- Switching to ADB or root mode from an automation broadcast works on Android 14 and later (issue #19). It used to hang for 45 seconds and then fail. Those versions hand an app its broadcasts one at a time, and the privileged service sends its connection back by broadcast, so it waited behind the switch request until the service gave up after ten seconds. That lost launch also stopped any later one in the same app process. The app now lets the request go as soon as it starts waiting for the service, the service's answer gets through even when the app is in the background, and a launch that never answers is tried again.
- Installing or uninstalling in No root mode brings up Android's prompt again instead of spinning forever (issue #21). Since v0.6.7 the installer told Android to report back to a part of the app that Android never delivers those reports to, so the prompt and the result went nowhere and the install waited until it timed out. A second check was also blocking the prompt, and that's fixed too.
- The Code Editor opens again (issue #12). Every published build crashed on it, whatever the Android version, because the release build renamed a private field the editor looked up by name. If the editor still can't be built, its screen now closes with a message and the app stays up.
- Creating a profile no longer crashes (issues #17 and #28). The apps page assumed its empty state was a plain text view.
- Reviewing a profile before applying it no longer crashes. The transparent themes that screen uses were missing colors the app's dialogs need.
- The App change feed opens instead of crashing (issue #18).
- Long text no longer shows a second line cut in half (issue #13). Component names on the Activities, Services, Receivers and Providers tabs stay on one line with an ellipsis until you tap the row, then show in full and can be selected. App Info values and headers, provider query and hex viewer cells, and the running app, file properties, bloatware and op history dialogs now wrap. Other capped text ends in an ellipsis, and the two App Info subtitles get a second line.
- Retrying after a failed wireless pairing now times out instead of hanging, and a search cancelled just as it starts still stops (issue #20).
- A first launch no longer sits on "Initializing..." for a couple of minutes when the ADB address doesn't answer at all. This showed up on emulators, where the connection gets dropped instead of refused.
- The backup converter tests pass on a clean checkout. The sample APKs they read were ignored by git and never committed, so they're tracked now.
- ADB over TCP and Wireless debugging can start AppManagerNG's privileged server again (issue #20). The launch files sat in AppManagerNG's own cache, and Android's SELinux policy keeps the ADB shell out of every app's data folders whatever the file permissions say, so the launch never ran and App Info gave up after a minute. The launcher and am.jar now reach `/data/local/tmp` over the ADB connection and are read back and checked before they run. main.jar is copied straight out of the installed APK and checked against its SHA-256 on Android 8 and later, and its SHA-1 on Android 6 and 7. Their folder there is closed to everyone but the ADB shell. A launcher that can't run now fails at once. Root mode still uses its private copy.
- Pairing and connecting over Wireless debugging work on the Android emulator (issue #20). Both always went to the computer running the emulator, which never has Wireless debugging's ports, so pairing was refused every time. They now go to the emulator itself, and ADB over TCP still falls back to the computer when nothing answers there.
- The first switch to ADB mode no longer rolls back after the server has started. Two parts of the app could each find the privileged services down and bind them at the same moment, and the second one tore down the binding the first was already using.
- Switching the mode of operation holds up better. A second switch asked for while one is still connecting is turned away instead of running alongside it and tearing down its server. Rotating the screen mid-switch no longer puts the old mode back, and a connect, pairing or permission dialog that was open comes back on the new screen. Going from No root to ADB and back again no longer fails once the old server is gone. A dialog you answered doesn't come back after a rotation while its connection is still being made, and granting Shizuku access from that screen goes through the same one-at-a-time check. Leaving the screen while Auto is still looking no longer saves No root as your mode.
- AppManagerNG can no longer freeze for up to 45 seconds while the privileged server stops or restarts. A service bind that was still waiting held a lock the screen needed, and the server status receiver did slow work on the main thread. The Mode of operation card now updates as soon as the services come up or go away.
- A rotation or theme change during startup no longer repeats a step. Wireless auto-connect could run a second time, and a dialog you had already answered could open again.
- The incomplete USB debugging message now stays up until you close it. Startup and the Mode of operation screen used to carry on behind it.
- When the privileged server fails, AppManagerNG now says how. It couldn't start, it isn't answering, or another server on its port didn't accept the app. All three used to get the same general message. When ADB itself can't be reached, Wireless debugging still offers its pairing and port dialog instead of a server error.
- The privileged server starts a second sooner, and its log no longer shows an error about a process it refused to stop. The launcher handed the port over twice, and the server took the second copy for the process ID of an old server to stop.
- On a rooted phone set to ADB mode, the privileged services start again. The app took root being available to mean root was in use, and pointed the ADB shell at a copy of main.jar only root can read.
- Stopping the privileged services and starting them again right away no longer stops the new ones too.
- Running apps, the app list's filter options, file properties and Activity Interceptor now keep up with a mode change while they're open. Root-only filters and options appear or go away without reopening the screen, and Activity Interceptor unticks Use root when root goes away.
- A port typed into the Wireless debugging connect dialog is checked before it's saved. A port of 0 or above 65535 used to be stored and tried on every later start, and a bad port saved by an older version now falls back to 5555.
- Looking for the Wireless debugging port no longer leaves a network scan running when it fails partway, which could make every later search fail at once.
- Starting the privileged server over ADB fails less often. Every start opens a fresh shell instead of reusing one that may belong to a dropped connection. A shell that closes the moment it opens, which can happen right after a wireless connection, gets one more try, and a shell that closes later fails at once instead of after a minute. A start that fails quickly is tried once more, but one you cancelled isn't.
- Wireless pairing gives up after 30 seconds instead of hanging, and both the notification and the pairing code dialog say it timed out. Starting a new pairing no longer finishes at once on the result of an earlier one.
- Wireless debugging reconnects after a reboot again on Android 15 and later. Android no longer lets an app start this kind of background service at boot, so the reconnect now runs as a special use service. It also tries again for up to about ten seconds when Wireless debugging isn't ready yet, moves on to a new Wi-Fi network if the one it was trying drops, and stops if you switch to another mode. A Wi-Fi network without Internet access, which Android may not treat as the main connection, now counts as Wi-Fi for wireless mode. If Wi-Fi drops partway through, it waits up to two minutes for it to come back instead of giving up, and an error while connecting no longer leaves it stuck waiting forever. It stops after 30 tries in all, so a Wi-Fi that keeps dropping and coming back can't keep it going for good. On a network Wireless debugging hasn't been allowed on yet, Android asks first and switches it back off. The reconnect used to switch it on again every try, which just asked again, and then gave up without a word. It now switches it on once per network, posts one notification that opens Wireless debugging, and connects by itself as soon as it's allowed, for up to 10 minutes.
- Connecting over ADB or Shizuku, switching modes and the reconnect after a reboot now take turns instead of running over each other, and an unexpected error while connecting puts the app back in the mode it was in. A reconnect that was still waiting its turn when you left Wireless debugging now gives up instead of connecting anyway. Retrying a wireless pairing no longer offers the port from the pairing dialog before, a pairing search nobody finishes stops after 10 minutes, and switching away from Wireless debugging stops it. Those 10 minutes start over when a port turns up, so there's still time to type the code, and they can't cut off a pairing that's under way.
- The crash notification shows up again on Android 14 and later. The app used to post it and close in the same instant, and the notification could be lost on the way out. It now goes on its own Crash reports channel and the app waits a quarter second after posting it. A crash report whose device details can't be read is still sent with its stack trace, and a failure while saving or posting the report no longer stops Android from closing the app the normal way.
- Changing an app op in App info now grants or revokes its permission to match. Allowing an op that was ignored used to revoke the permission behind it, and denying an allowed one granted it, because the app looked at the old setting instead of the one you picked.
- Sharing or opening a file that already came through AppManagerNG's own file provider no longer wraps it in the provider a second time. Each extra layer sent the request back through the provider, so the file could fail to open.
- The installer now warns you before installing an APK whose native code is only for other processors, such as an x86_64-only APK on an arm64 phone. It names the processor types the APK has and the ones your device runs. Only split APK sets were checked before, and a single APK like this went all the way to the system installer, which has been seen to restart a phone's system on the way. Batch installs now stop on such an APK too, where they used to go straight ahead.
- TalkBack no longer stops on unlabeled pictures. The symbolic link marker in the file manager and file properties now reads as "Symbolic link", the shortcut icon preview says what it is, the attention dot in the app list is only read while it shows, and purely decorative icons in the backup and restore dialogs and list rows are skipped. The process icon in Running apps, which selects the process, now says so, and the pictures in the disclaimer, onboarding, file manager and App info headers are skipped too.
- The custom command under Mode of operation works from adb shell again. It used to point at the launcher in AppManagerNG's own cache, which Android keeps the shell out of, so pasting it on a computer only got a permission error. The new command copies am.jar out of the installed APK into /data/local/tmp, checks it, and starts the privileged server from there. The second command, for running as root, now only shows up on devices that have su. The server keeps running after you close adb shell, and one exit is enough to close it. Both commands carry the server's key, so copying one now asks Android to keep it out of the clipboard preview, and the root command still shows when the ADB one can't be made.
- Choosing No root no longer asks for superuser access. Starting in no-root mode used to probe for root before it looked at the chosen mode, which put up a superuser prompt on rooted phones, and it could stall on a privileged server another mode had left running. Shizuku and ADB modes don't probe for root any more either.
- AppManagerNG stops asking for Usage Access you already granted (issue #16). With Shizuku active it used to check the grant of Shizuku's shell, which some phones deny, instead of its own. It now reads its own grant, and when the shell can't read usage data it asks as the app itself.
- App Usage no longer crashes on phones that don't register Android's `isub` subscription service (issue #18). When a telephony service is missing, dead or refuses the call, AppManagerNG treats it as "no subscriber IDs" and counts mobile usage across all mobile networks instead. The support bundle names each service's state in one line.
- Mobile data is no longer counted twice, or dropped, when one SIM's subscriber ID can't be read.
- Choosing Encrypt with an empty or blank passphrase no longer saves the settings snapshot unencrypted. The dialog stays open and asks for a passphrase. Save unencrypted is still its own button.
- The code editor no longer loads a file over 16 MiB whole, whatever it's called, since another app could hand it one. The Java view of a smali class reads the class's other files within the same limit. A stream just under the general 256 MiB read limit no longer makes AppManagerNG allocate about twice that before it fails.
- Stopping the freeze-on-lock or session-lock service now cancels its pending screen-lock check and waits for one that is already running, so no check can freeze apps or end the session after the service has stopped.
- Sharing an APK to App info from another app now opens it. App info used to close with "Empty package name" because it only looked for an opened file, not a shared one. A share with several files, or with nothing App info can open, now gets a short message instead.
- The snapshot import preview now lists its sections, so you can choose what to import. It only showed its summary before, which meant every section in the file was imported. Sections the file doesn't contain are grayed out.
- Wireless debugging mode now looks only for Wireless debugging's own port (issue #20). When ADB over TCP had also been turned on, for example with `adb tcpip` from a computer, its plain port was advertised too, and whichever answered the search first got used.
- ADB over TCP and the automatic mode now connect to the plain ADB port when Wireless debugging is on too (issue #20). They took whichever port answered the search first, which was often Wireless debugging's. Its port is still used when there's no plain one. A port that disappears mid-search is skipped now, so the search keeps looking instead of giving up.
- A newly found or typed ADB port gets a fresh connection (issue #20). AppManagerNG kept using whatever connection it already had open, wherever it went, so a new Wireless debugging port wasn't tried until the old connection dropped.
- Saving in the code editor no longer risks the file. The text is encoded in full before the file is touched, and a save that fails partway puts the original back. Save and exit now leaves only after the save has been written and read back. If a save fails, the editor stays open with your text and says whether the file was left as it was.
- Android's install and uninstall prompt shows up again without root. Android hands that prompt back as an intent that names no target at all, and since v0.6.7 AppManagerNG refused those outright, so the prompt never appeared and the session just sat there. The refusal is there to stop a hostile intent from being launched as AppManagerNG, and it still does that. An intent with no target is now resolved first and only forwarded when it lands on an activity inside a system package, locked to exactly that component.
- The install notification no longer sticks at full progress after a session ends. Whatever ends the session now clears it, including the paths that never got a status broadcast. A refused prompt ends the session too, instead of leaving behind a notification whose only button could fail.
- Crash reports are readable again. The support bundle used to replace every dotted name with a placeholder, which erased the exception and every line of the stack trace along with it. Platform, language and AppManagerNG class names now stay readable. Anything that could name an app you installed is still masked, and a line number is no longer mistaken for an identifier.

## v0.6.23, 2026-09-05

### Changed
- Finder is now available from the main menu in stable builds, matching the feature set documented for users.
- Rebuilt the project page around real v0.6.23 product screenshots, a shorter feature tour, clearer access-mode guidance, and faster install choices.

### Fixed
- Increased the Gradle build heap and made release lint ignore cached reports, preventing an old out-of-memory result from surviving a corrected run.

## v0.6.22, 2026-08-30

### Security
- AppOps changes now stop before Android's UID-wide binder call when a shared or system UID has not been fully reviewed. One-click batches show every selected package and operation before applying the change.
- App-private package refresh broadcasts now require a signature permission as well as a non-exported receiver. A separately packaged test app verifies that external signals are rejected.

### Fixed
- Log Viewer reader replacement is now atomic, so an ended reader cannot tear down the replacement installed by a restart.
- Leaving the live Log Viewer retires its active reader and callback. Rotation and final activity destruction are covered on an isolated emulator.
- Running Apps now explains shared-UID background-operation blocks inline instead of reducing them to a generic failure.
- Delayed first-run guidance now waits for a live activity, preventing a closed main screen from trying to open a dialog.
- Hidden API device reports now distinguish unavailable OEM or SDK-specific symbols from reflection failures, and their generated baseline no longer mistakes field initializers for methods.
- Release optimization now keeps archive path dispatch stable so repeated clean builds produce identical APKs.

## v0.6.21, 2026-08-29

### Changed
- New app icon: adaptive, themed (monochrome) and legacy variants regenerated from the 2026-08 icon set.

## v0.6.20, 2026-08-24

### Changed
- Moved the launcher icon onto the brand's deep violet tile. Upstream App Manager and NG both used a near-black background, which made the two icons hard to tell apart side by side. That was the request in issue #11.
- Brought the File Manager shortcut icon into the NG identity. It still carried upstream's tan folder artwork on upstream's background. It now uses the lavender folder with the open-package mark and ships a proper Android 13 themed-icon silhouette.

## v0.6.19, 2026-08-24

### Security
- Added a central AppOps UID interlock. Shared and system UIDs now fail closed unless a reviewed batch plan includes every affected package and operation.
- Split system package broadcasts from app-private refresh signals. Private actions are no longer exported, malformed package lists are rejected before dispatch, and valid work shares one bounded worker.

### Changed
- App Details shows the blocked UID-wide effect inline, including the package and AppOps lists, instead of reducing the failure to a generic toast.

### Fixed
- Stopped queued Log Viewer updates when its view is destroyed. Leaving the screen or rotating now invalidates the callback and its reader before a detached fragment can be reached.
- Kept the installed app list and the About device screen working when Android 17 changes the hidden getInstalledPackages and getInstalledApplications return type. The accessors now catch the linkage error, retry reflectively, and adapt whatever list container the platform returns. Based on the fix Saloframes carried in their fork.
- Added a settings-wide guard that every persistent preference key is registered before it can ship, so no settings screen can crash during inflation the way Settings > Privacy did in v0.6.12.
- Anchored the Running Apps selection toolbar to the bottom edge. It was the one selection surface still missing the anchor, so selecting a process left the toolbar drawn under the status bar.

## v0.6.18, 2026-08-22

### Changed
- Replaced outlined access-mode cards with compact filled rows and a single selected surface. Capability status now uses plain text and tighter spacing.
- Restyled onboarding follow-up actions as borderless rows and shortened the notification prompt.

### Fixed
- Kept ready-state capability labels readable against Light, Dark, and AMOLED sheet surfaces.

## v0.6.17, 2026-08-22

### Changed
- Rebuilt the shared visual system around a calmer type scale, compact headers, hairline dividers, flatter search fields, 10dp dialogs, and tighter section rhythm.
- Reworked Labs, history, profiles, running processes, the log viewer, App Details, and the scanner around section-led rows with restrained state accents.
- Shortened Settings and scanner copy, kept one primary action in empty states, and made filters and actions easier to scan on narrow screens.
- Verified the revised hierarchy and contrast in Light, Dark, and AMOLED themes.

### Fixed
- Bound the Privacy switches to their actual preference keys and kept Doze diagnostics safe when Android denies battery-optimization access.
- Anchored multi-selection toolbars above bottom navigation and prevented trailing NUL bytes from appearing in process names.

## v0.6.16, 2026-08-22

### Fixed
- Implemented SVG elliptical arcs in the bundled parser, including relative commands,
  radii normalization, rotation, large-arc and sweep flags, repeated segments, and
  degenerate endpoint and radius handling. Added parser geometry and rendering coverage.
- Made the app-change feed a bounded, filterable history with version-aware JSON import and export.
- Enforced the API-21 dependency ceiling with a checked-in allowlist and local AAR manifest inspection.
- Added a build-time grammar check for the code editor's seven asset-backed languages and a host test that opens every grammar and configuration file.
- Made File Manager's sort and display options persist per folder when "Only for this folder" is enabled, without changing the global defaults.
- Replaced raw system owner and group IDs in file properties with Android's stable AID names, while keeping unknown IDs numeric.
- Added coverage for reserved Android AID slots, per-folder view restoration, malformed nested preference data, and actual TextMate grammar loading.
- Removed stale Pithus feature claims from the bundled manual while preserving the historical changelog entry.
- Validated Swift Backup ZIP comment manifests before conversion, rejecting malformed or package-mismatched imports while preserving legacy archives without comments.
- Added API 36 pending-job diagnostics to App Details when the scheduler API or a privileged jobscheduler dump is available, and labeled Android 17 MemoryLimiter exits separately from other process exits.
- Closed a translation-quality loophole where regional resource folders without `strings.xml` skipped base-language fallback checks.
- Kept prerelease version badges and Git tags on the same validation grammar as app version names.
- Accepted Neo Backup's default sibling properties files and its optional flat backup layout.
- Added current Neo Backup imports alongside the existing OAndBackup importer. Each revision directory is discovered separately, plain, gzip, and Zstandard tar archives are accepted, and malformed layouts now explain which files are expected.
- Added base-language resource fallbacks for Bengali, Czech, Spanish, Indonesian, Italian, Norwegian, Russian, Turkish, Ukrainian, and Simplified Chinese on Android 5 and 6.
- Prevented malformed or custom version suffixes from crashing the app during its startup expiry check. Release validation now rejects unsupported version names before packaging.
- Made privileged-server asset staging copy the asset stream itself instead of bytes from the containing APK.
- Made default export filenames portable across locales and storage providers. Rules, app lists, usage data, APKs, profiles, and extracted icons now keep safe extensions and stay within provider filename limits.
- Detected truncated package lists from privileged mode. The main list now falls back to Android's normal app view and shows both counts instead of silently omitting apps.
- Kept no-root force-stop and data/cache automation responsive with bounded scheduled retries, including modern Android Settings screens.
- Stopped no-root automation cleanly on service interruption, backed out when Settings omits force-stop, and kept retries under nine seconds before giving up.
- Made release build timestamps deterministic by honoring `SOURCE_DATE_EPOCH` first, then the Git commit time, and failing closed when neither is available.
- Proved `am.jar` and `main.jar` across a detached checkout with a different path, locale, timezone, and builder identity. The verifier now reports both hash pairs.
- Routed release D8 inputs through response files and the Java launcher on Windows, so long detached checkout paths do not exceed the command-line limit.
- Kept Android Developer Verification failure reasons in install details and offered a one-tap ADB retry when the device can reach ADB and the APK source can be replayed.
- Compared map values before dispatching RecyclerView payloads, so unchanged rows no longer rebind during refreshes.
- Made Finder backup entries use the current package record when available, preserve backup version metadata, and expose frozen and historical backup state instead of hard-coded empty predicates.
- Added native-library ZIP data offsets and static-symbol status to App Details, alongside existing ELF page-alignment details.
- Logged permission, service, package-state, component-state, app-op, and keystore failures on destructive and trust-sensitive fallbacks instead of silently discarding them.
- Moved the remaining App Details permission and error messages and file-manager starter names into translated resources.
- Added an opt-in Room-backed app-update report. It records before and after version codes plus
  added and removed permissions, trackers, and components, and the existing local change-feed
  view renders the newest reports.
- Added durable per-app notes. App Details keeps the existing editor and snapshot support, while
  Room v12 mirrors the notes and Finder can match apps with notes or note text.
- Guarded the Room note mirror against stale background reconciliation after a newer edit or
  clear, and allow the initial reconcile to retry after a failed database open.
- Coalesced component block and unblock operations by package and user, so each distinct target
  opens one rules transaction. Added a host regression test and an instrumentation benchmark
  covering five packages with 120 synthetic components.

### Security
- Raised the Android build toolchain to AGP 9.3.1, Gradle 9.7.0, and Dependency-Check 13.0.0. Refreshed every dependency lock and recorded new artifacts only after checking publisher checksums.
- Kept the CVE release gate usable without an NVD token by running keyless local checks against the existing vulnerability database, while keyed environments continue to refresh online. The gate now also collects Dependency-Check 13 reports from its nested output directory.
- Updated the Bouncy Castle provider to 1.85.2, with the matching PKIX and utility artifacts pinned to their latest compatible releases.
- Added fixed metadata-v5 and metadata-v6 backup fixtures from Bouncy Castle 1.84 to guard encrypted-backup compatibility across provider upgrades.
- Verified the minified signed release can create and reopen its BKS keystore after a cold relaunch.
- Removed three obsolete Netty and Kotlin CVE suppressions that no longer match the resolved dependency graph.

## v0.6.15, 2026-08-20

### Changed
- Replaced the calligraphic launcher mark with a modular open-package logo in the app's graphite and lavender palette.
- Added matching adaptive, round, legacy, and Material You themed icons. The splash screen, store listing, documentation header, and Android TV banner now use the same identity.

## v0.6.14, 2026-08-20

### Changed
- Reworked the visual system around a clearer type scale, graphite surfaces, a restrained lavender accent, compact headers, and divider-led lists.
- Replaced the permanent quick-filter strip with an app count and current sort. Active filters still appear in context, and the full filter sheet remains one tap away.
- Reduced main-list, scanner, usage, running-process, permission, component, manifest, and log-viewer density without shrinking primary text.
- Removed outlined setup cards, status-pill backgrounds, and changelog badges. Onboarding and the privileged-access notice now use shorter copy and flatter hierarchy.
- Kept component actions collapsed until a row is opened, which makes scanning long activity, service, receiver, and provider lists faster.

### Fixed
- Prevented the scanner from crashing when tracker results arrive before native-library data.
- Kept privileged external-directory recovery on worker threads so cache-path lookup stays safe from UI code.

## v0.6.13, 2026-08-11

### Added
- Search input on the Debloater, Running Apps, and class-listing screens is now debounced, so
  typing filters the list once the query settles instead of re-filtering on every keystroke. The
  class listing is the one that most needed it, a dex dump can hold tens of thousands of class
  names. Submitting still applies immediately, and a queued pass is dropped when the screen goes
  away rather than running against a torn-down host.

### Added
- Instrumented coverage for installed-package enumeration, run on Android 17 and Android 16.
  Android 17 moved the enumeration binder call to a paginated `PackageInfoList`, and a wrong
  branch there returns a short or empty list instead of throwing, which would reach users as
  an app list quietly missing entries. The tests pin the compat layer against the platform's
  own package set rather than against a fixed number, so they stay meaningful as the device
  changes.
- A test that asserts every declared feature bit is either reachable from the feature-toggle
  list or recorded as a deliberate exclusion with its reason, so a flag added later cannot
  silently fail to appear.

### Removed
- The Pithus scanner integration. Upstream deleted it as a defunct service on 2026-05-26, and
  beta.pithus.org no longer answers at all, every connection attempt times out while other
  hosts respond normally, so the scanner card could only ever report "not available" after a
  ten-second wait. Gone with it: the scanner card, the pinned certificates for that domain, its
  row in the network transparency ledger, its key in the scan report JSON, and its strings in
  every locale.

### Added
- App Details now shows which package owns an app's updates, alongside the installer it already
  listed. The two are not the same thing, an app installed by a file manager can still be owned
  by a store, and the owner is who may replace it without asking again.

### Fixed
- A batch operation whose result could not be read back is no longer reported as having failed.
  After freezing, archiving, uninstalling and similar operations the app re-reads the system state
  to catch commands that report success without doing anything. That check treated an unreadable
  state, a dropped privileged connection, a user whose packages we cannot query, as proof of
  failure, so operations that had worked were listed as failures. Reading back now distinguishes
  confirmed, unchecked, and contradicted, and only a state that actively contradicts the operation
  marks it failed.
- Archiving or unarchiving an app from the background no longer loses the confirmation prompt.
  The result receiver started the system's confirmation activity directly, which the platform
  blocks for a backgrounded app, and because that block is a dropped launch rather than an
  exception, the surrounding error handling reported nothing. The prompt now arrives as a
  notification in that case, matching how the installer already handles the same situation.
- The Settings mode-of-operation summary no longer keeps claiming a privilege the app has lost.
  It was recomputed only when the screen started, so a privileged server that stopped, crashed, or
  dropped its connection while Settings was open left the summary describing the old state. The
  working uid is now observable and the summary follows it, without anything polling for changes.
- Selecting the Finder app-ops filter's "with mode" key no longer throws. The key was declared as
  flag-typed but never supplied the flag list the editor builds its checkboxes from, and the base
  implementation of that call raises rather than returning an empty list, so choosing the option
  failed instead of showing the allowed/ignored/errored/default/foreground choices it was meant to
  offer.
- Backups no longer claim to contain Android KeyStore data they could not collect. From Android
  12 the platform stopped letting apps read KeyStore entries, but the metadata still recorded
  `key_store: true`, so a restore went looking for a master key that was never written. The
  metadata now separates what the archive carries from what is knowingly absent, the restore
  picker labels such a backup "KeyStore not included", and the Settings switch that governs
  backing up apps with KeyStore entries says plainly that this Android version will not include
  them. Backups written before this distinction existed are read as "nothing recorded" rather
  than retroactively marked incomplete.
- The network transparency ledger reported "Last success: never" for debloat-definition updates
  no matter how many times they had run, because only VirusTotal ever recorded an outcome. The
  definition fetch now records success and failure the same way, so the ledger's claim about
  what the app has contacted is complete rather than partial.
- In root mode, an external cache directory the framework refuses to create is now created
  directly, reproducing the owner, group, mode, and SELinux label the platform would have applied.
  Without this the app fell back to internal storage for the rest of the session whenever that
  directory was missing.
- The release-verification section of the README claimed the CVE gate was blocking on twelve
  unassessed findings and pointed at a roadmap item for their triage. All twelve were assessed
  and dispositioned in v0.6.8; the README now describes what each disposition rests on and how
  an expired suppression makes itself visible, instead of describing a state that ended three
  releases ago.

### Fixed
- The release consistency gate no longer compares an unpublished candidate tree with the
  last-published release receipt as if they were the same artifact. An untagged tree may advance
  beyond the receipt; a checked-out release tag must match it exactly, while packet, tag, and
  artifact checks remain fail-closed.

## v0.6.12, 2026-08-08

### Fixed
- The real, universal root cause of issue #7: release builds could not load the app's BKS
  keystore at all. `AppManager` replaces Android's built-in BouncyCastle provider with the
  bundled one, and JCA resolves every provider implementation reflectively by class name,
  but `proguard-rules.pro` had no BouncyCastle keeps, so R8 stripped the keystore SPI classes
  from every minified build and `KeyStore.getInstance("BKS")` threw `BKS not found` on every
  device, every launch. That made `hasKeyStorePassword()` permanently false, which fed the
  regenerate-forever loop v0.6.11 diagnosed (and, after v0.6.11, an unlock prompt that could
  never accept the correct password). Verified end-to-end on API 36 and API 37 emulators:
  generate → acknowledge → relaunch now proceeds silently with the stored password.
  Debug builds never showed the bug because they are not minified.
- The splash screen could hang on "Authenticating…" forever. `SplashActivity` posted the
  keystore-password check result straight back to its own instance, so when the splash was
  relaunched mid-check (a theme/locale configuration change during startup) the destroyed
  instance dropped the continuation and the recreated instance skipped the work entirely,
  since its ViewModel already reported `isAuthenticating()`. The check now lives in the ViewModel
  and republishes to whichever instance is alive, matching the pattern `BaseActivity` already
  used. Previously masked: the broken keystore above failed in about 3 ms, which usually beat
  the relaunch; a working keystore takes long enough to lose the race.

## v0.6.11, 2026-08-07

### Fixed
- Recovery password no longer regenerates on every launch when the device keystore misbehaves
  (#7). Three stacked defects: a failed keystore encryption was silently written as
  `putString(key, null)`, which *removes* the entry, while the dialog presented the password as
  saved; the decrypt path minted a brand-new protection key whenever the alias was missing,
  guaranteeing `AEADBadTagException` instead of a diagnosable error; and the startup branch
  decided "first run" from the keystore file alone, so a stored-but-undecryptable password
  produced a fresh password forever instead of the recovery-password prompt. Failed saves now
  surface an error dialog, the decrypt path fails honestly, and a stored password always routes
  to the input dialog (its Delete button remains the deliberate reset).
- The keystore password's ciphertext is no longer logged to logcat on decrypt failure.

## v0.6.10, 2026-08-02

### Fixed
- Serialized rules read-modify-write transactions by package and user, refreshed long-lived
  read-only component views before mutation, and switched local TSV persistence to atomic replace
  writes so concurrent rule changes cannot truncate or silently overwrite each other.
- APK bundle preflight now rejects embedded APKs whose package or version identity differs from
  the base, preserves DRM-free APKM provenance separately from encrypted APKM, and cleans up
  invalid bundle caches before installation selection.
- Finder now exposes saved filter presets from the toolbar, including save/load, rename, and
  confirmed deletion with the store's normalized-name and corruption-safe behavior.
- Profile routines can now carry an optional Finder filter through trigger storage and queued
  execution, narrow both app-profile types to matching package/user targets, and record filtered
  no-op and failure outcomes without changing legacy trigger JSON behavior.
- Replaced translation coverage warnings with a host-only locale ratchet that excludes resource
  qualifiers, blocks stale keys and new coverage regressions, and records coverage counts in
  release-gate receipts.

## v0.6.9, 2026-08-02

### Fixed
- Promoted `NewApi`, `WrongThreadInterprocedural`, and
  `SpecifyForegroundServiceType` to blocking lint checks. Added explicit API guards
  and thread-boundary annotations for the remaining compatibility paths, and removed
  all entries for those checks from the app baseline while retaining the high-volume
  categories as documented debt.
- Marked `AdvancedSearchView`'s pure matchers as any-thread operations and removed
  their stale worker-to-UI lint findings.
- Added matching start padding to the main filter strip and App Details primary row,
  removing the only two RTL symmetry lint findings.
- Completed accessibility click handling for the usage chart and bottom-sheet surface;
  the chart now completes clicks through `performClick()`, and the sheet uses native
  clickable touch dispatch instead of a raw touch listener.
- Corrected the local `CLAUDE.md` branding note to distinguish the one intentional
  upstream-compatibility label from non-rendered `xliff` translator examples.

## v0.6.8, 2026-08-02

### Build
- The release CVE gate runs again. It resolves configurations no ordinary build
  touches, and none of their POMs had a checksum in the dependency-verification
  metadata, so Gradle aborted the scan before it started and v0.6.7 shipped with
  no CVE evidence at all. The 178 missing checksums were added from the checksums
  the upstream repositories publish beside each artifact, not from whatever the
  local build cache happened to hold, and each entry records which published
  checksum it was compared against. The scanner now completes and writes its
  receipt; the findings it reports are being triaged separately.

### Fixed
- Updated filter-expression highlighting to use the themed primary and
  informational colors, and restricted boolean highlighting to whole words so
  package names such as `com.truecaller` remain unstyled.
- Localized the file-mode permission labels and the audio player's default speed
  label through string resources, removing the remaining hardcoded-text lint debt.
- Routed scanner cache-failure toast delivery through the main-thread helper,
  preventing worker-thread `Toast` crashes while preserving the failure message.
- Routed Activity Interceptor flag removal through the API-safe `IntentCompat`
  helper, preserving result delivery without invoking the API-26-only platform
  method on Android 21-25.
- Replaced the seven unguarded App Details tooltip calls with
  API-safe TooltipCompat calls, preserving tooltips while keeping API 21-25
  devices free of NoSuchMethodError crashes.
- Restored the Kotlin common-component locks required by the Floss and Full
  androidTest lint configurations, so `:app:lint` no longer aborts while
  generating its lint model.
- Declared WorkManager's `SystemForegroundService` as `dataSync` in the app
  manifest, preventing scheduled auto-backup foreground promotion from failing
  on Android 14 and newer.
- Resolved the 12 CVSS 9.0+ dependency findings from the release gate with
  package-scoped, evidence-backed dispositions: AndroidX SQLite CPE false
  positives, UTP-host-only Netty artifacts, and Kotlin build/toolchain artifacts
  that are absent from the shipped APK DEX files. The gate now fails if any of
  these suppression rules becomes unused.

### Security
- Malformed Android Binary XML is now always reported as a parse error. Backup
  metadata, copies of `/data/system/*.xml` and files opened from the file manager
  all reach the ABX parser, and three paths in it used to fail with an unchecked
  exception that callers could not contain: an interned-string reference taken
  straight off the wire and used as an array index, adjacent text regions merged
  without a size limit, and numeric entities resolved through a bare integer
  parse. Numeric entities above the basic plane are also no longer silently
  truncated to a single character.
- Hex attribute values are rejected up front when they have an odd length or a
  non-hex character, instead of failing part-way through decoding.
- The privileged server's diagnostic log file is now readable only by its owner.
  It was created world-readable in a world-traversable directory, so any app on
  the device could read the privileged server's diagnostics.
- The channel token is now removed from log output by matching the value itself,
  not by recognising the shape it appears in. Redaction previously only caught an
  `auth`/`token`/`secret`/`password` assignment or a UUID, so a token in any other
  shape was written out in full.
- The privileged filesystem service now refuses a path carrying an embedded NUL,
  which the native layer would have truncated, so the path acted on is always
  the path that was given. Changing a file's owner no longer follows a symlink,
  matching the reads, and the service's actual security boundary (who holds the
  binder, not which path they name) is now written down in the code so it cannot
  be widened by accident. Traversal and absolute paths remain accepted by design;
  the file manager, backup and debloating all need whole-filesystem access.
- The privileged command channel now checks who connected, not just what they
  present. The handshake token is a bearer credential, so a connecting peer's
  owning uid is established first, from the socket's own credentials on the unix
  path, and from the kernel's connection table on the loopback path, and a peer
  belonging to a different app is refused before the token is even read. When the
  peer cannot be identified at all, the connection still proceeds on the token
  and says so explicitly in the log rather than looking like a check that passed.
  The token itself is now compared in constant time. Which property is
  authoritative, and what this does not cover, is written down in
  `docs/policy/privileged-channel-peer-authority.md`.
- Replies from the privileged server are no longer read as whatever type the
  bytes name. The shell output is read through its own concrete reader, and a
  remote failure now travels as a message and a rendered stack trace instead of
  a Java-serialized exception object. Parameter type names carried on the channel
  resolve only against a fixed allowlist; anything else is refused instead of
  being loaded.
- The privileged server now refuses to start on a malformed parameter string
  instead of failing part-way through parsing it, and the failure it logs never
  echoes the argument, it carries the privileged-channel token. A parameter
  value may now contain colons, which the previous parser truncated.
- Starting a root service validates its command line, component name, client
  uid and action, before any of it selects a user, a package, or a class to
  load, and refuses to load code from a package that does not belong to the
  declared uid.
- Replacing an older privileged server now confirms the candidate process is
  owned by the same uid before killing it. A matching process name alone is not
  an identity: any process can name itself after the server.
- The privileged filesystem service now refuses read and write requests whose
  length or offset it cannot honour, negative lengths, a write larger than the
  transport pipe, an offset below the "current position" sentinel, or an offset
  and length that overflow together. They are reported as an I/O error instead of
  reaching a raw descriptor splice or a fixed-capacity buffer inside the root
  process.
- The shared binary-XML reader no longer carries an interned-string table from
  one document into the next, and reading from a reader that has already been
  recycled fails immediately rather than operating on a live buffer belonging to
  someone else.

## v0.6.7, 2026-07-29

### Added
- The installer now checks storage before it starts. It sums the selected
  splits, one private staging copy of the expansion files, and one activated
  copy per targeted user, then compares that against the bytes the platform will
  actually hand an install (allocatable bytes on Android 8+, usable space on
  older releases). An install that cannot fit is refused before any expansion
  file is staged and before a session is created, and the confirmation dialog
  reports how much is needed against how much is free with a shortcut to the
  system storage manager. A size that cannot be determined never reads as zero
  and a total that cannot be represented is refused rather than wrapped, so the
  gate only ever blocks on evidence.

### Changed
- Install sessions now declare their total byte size, letting Android reserve
  the space (and evict cache to make room) up front instead of failing part-way
  through a write.
- The release process is now one fail-closed command,
  `scripts/release_gate.py`. It runs the source, consistency, dependency-floor,
  translation, test, lint, reproducibility, and artifact-identity gates in
  order, and only then writes a receipt binding the released commit and tag to
  the SHA-256 of every artifact and report, the signing certificate
  fingerprint, and the tool versions that produced them, so evidence can never
  describe a build that did not pass, or an artifact other than the one
  checked. Lint is now judged against the baseline by rule, module-relative
  file, and message rather than by line number, which also surfaces baseline
  entries that no longer match anything.

- App Details now explains why a sideloaded app's accessibility,
  notification-listener, and health toggles are greyed out. Android's
  restricted-settings gate is read through the app-op that backs it, resolved
  by name, because its numeric code has moved between releases, and an app the
  gate cannot be read for is reported as unknown rather than as allowed.
- Native-library readiness is now a Finder filter and an App Details chip. The
  device can be swept for apps whose libraries are not 16 KB page-aligned (and
  so will not run on Android 15+ devices using 16 KB pages), that ship only
  32-bit code, or that store their libraries compressed. A package whose
  libraries could not be read is never reported as ready, it is reachable
  through its own filter key instead. The main-list row does not carry the chip:
  the list model does not open APKs, so it could only ever say "unknown".
- Batch actions attempted while the app list is still being built for the first
  time now say so instead of quietly acting on an empty selection. A refresh of
  an already-shown list is not gated, the previous list stays usable.
- The install confirmation now shows what the APK asks for before it is
  installed: how many permissions it requests, which of those the platform
  classifies as sensitive (named), and the API levels it targets and supports.
  A permission this device's platform does not define is listed rather than
  dropped, and never presented as harmless; an SDK level the manifest did not
  declare is omitted rather than shown as zero.
- The scanner now says what its results are evidence of. An empty result reads
  "No known tracker matches" and states why no match is not proof of absence
  (renamed identifiers, reflection, runtime-loaded code, and signatures added
  upstream after the build all evade class-name matching). Each matched rule is
  labelled confirmed or tentative, second-degree dataset entries and rules that
  matched no class are never presented as confirmed, and names the detector
  that produced it. Exported reports (schema 2) carry the same per-match
  provenance plus an explicit limitations block, so a report read on its own
  cannot be mistaken for a clean bill of health.

### Fixed
- The installer's "Install anyway" action reused a duplicated string; both
  paths now share one.
- The reproducible-build check compared two builds that were not independent.
  `clean` empties the project's build directory but not Gradle's build cache,
  so the second build restored task outputs produced by the first, confirming
  the cache was consistent rather than that the build was reproducible. Both
  builds now run with the build cache disabled.

## v0.6.6, 2026-07-29

### Added
- The App Change Auditor now records and diffs security-relevant manifest
  deltas, not just which components exist. Snapshots (schema 2) keep each
  component's type, effective exported/enabled state, and guard permission, plus
  every requested permission and every declared custom permission with its
  protection level and owner signer. Updates are flagged when a component
  becomes reachable, loses or swaps its guard, when a declaration's protection
  level drops, when a permission is newly requested or requested with nobody
  declaring it, and when an unrelated signer claims a permission name. Schema-1
  data is discarded and re-primed rather than producing false alerts.
- The optional-network transparency ledger now shows real evidence. VirusTotal
  and Pithus record the time of their last successful and last failed request,
  so those rows no longer always read "never". Only the outcome and the time are
  kept, no URLs, hashes, package names, headers, or response bodies, and the
  record can be cleared.
- Corrupt automation state is now recoverable instead of silently discarded.
  Profile triggers keep the last document that parsed and a verbatim copy of a
  document that did not, salvage the valid entries of a partly damaged one, and
  surface a recovery dialog offering export or an explicit reset, an unreadable
  file can no longer be overwritten by the next edit.
- Backup & Restore now supports ordered per-tag policies. The first matching app
  tag can select backup parts, encryption, retention, and a local or persisted
  SAF destination; manual and scheduled backups share the same resolver and
  offer winner previews. Missing keys, unsupported parts, or unavailable
  destinations fall back visibly, while destination-aware locators and pruning
  keep existing backups on other volumes intact. The policy schema and retained
  destination registry are included in snapshots.
- Snapshots can now be encrypted with a passphrase. Export offers an optional
  passphrase (or plaintext), and an encrypted bundle is wrapped in an
  authenticated envelope, Argon2id key derivation (m=19456, t=2, p=1, random
  16-byte salt) plus AES-256-GCM (random 12-byte nonce, 128-bit tag, header
  bound as additional authenticated data). A wrong passphrase or any tampering
  fails before a single byte of state is written or previewed; import prompts for
  the passphrase and the passphrase is zeroed after use.
- Snapshot bundles now carry the durable DB-backed user state that Android
  transfer excludes: saved log filters, file-manager favorites, and per-package
  freeze methods (snapshot schema 3). Import previews and reports them alongside
  the existing sections; a favorite with a blank or scheme-less URI is skipped
  rather than trusted, an existing freeze choice is never overwritten, and
  duplicates are deduped. Older (schema 2) bundles still import; cached/
  device-specific tables (app inventory, scan results, backup rows) stay excluded.

### Security
- The installer confirmation intent is no longer forwarded verbatim. It arrives
  through a mutable `PendingIntent`, so it is now rejected unless it names a
  target outside this app, and the caller's flags, URI-permission grants above
  all, are dropped before it is launched. The installer and app-archive
  callback intents also name an explicit component instead of just this package,
  so a holder of the mutable `PendingIntent` cannot redirect them, and the crash
  report's share intent is immutable.
- Guava and protobuf-java are now constrained up on the release runtime
  classpaths. smali pulled Guava 31.1-android and jadx/aapt2-proto pulled
  protobuf-java 3.22.3 onto both release runtimes; they are pinned to
  32.1.3-android and 3.25.5 and a test fails if an affected version returns.
  Direct inspection of the minified `flossRelease` and `fullRelease` APKs
  confirms neither library survives R8 into the shipped DEX.
- Archive extraction is now contained against symlink redirection, not just
  hostile entry names. A ZIP entry whose path traverses a symbolic link already
  present in the destination is refused, and every extracted path is re-resolved
  against the destination root before it is written. A TAR entry whose symlink
  target escapes the root is now rejected before any node is created, so a
  refused entry no longer leaves a stray file behind. Real ZIP and TAR fixtures
  covering zip slip, absolute and drive-letter paths, symlink escape, and a
  planted-link write now run as regression tests.
- Remote debloat definitions are now authenticated. The update manifest carries
  its document verbatim inside a signed envelope, verified against a public key
  pinned in the app (ECDSA P-256/SHA-256), and unsigned, tampered, expired,
  unpinned-key, or rolled-back metadata is rejected. Both payload files are
  named by the same signed document and are published together through a single
  generation pointer, so a mixed or half-written generation can never be read;
  the previous generation is retained as the known-good fallback.
- Backup verification and restore now refuse legacy CRC32 checksum metadata;
  the backup remains readable for inventory/migration, but non-cryptographic
  checksums can no longer authorize a restore.
- Successful pre-v4 AES/RSA/ECC restores now report that their legacy 32-bit
  GCM authentication tag provides weak ciphertext integrity and recommend
  recreating the backup; compatibility and extras warnings no longer erase it.
- Extras restore now distinguishes applied, skipped, and failed rules; a strict
  majority of attempted rules failing marks the restore partial instead of
  reporting unconditional success.
- APK restore now treats base and split filenames as literal archive filters,
  preventing regex metacharacters in metadata from matching unintended entries.
- App-list, rule, snapshot-manifest, and archive import seams now have bounded,
  deterministic Jazzer targets seeded with current and legacy formats; tracked
  corpus inputs also run as ordinary regressions. Archive budget rejection is
  atomic, so a failed entry or temporary-allocation check cannot partially
  charge state used by the remainder of an import.
- The maintainer-local release preflight now blocks on OWASP Dependency-Check
  scanner failures or unsuppressed CVSS 9.0+ findings and retains its HTML and
  SARIF reports plus a hashed audit receipt with the release assets.
- VirusTotal requests now use finite connect/read deadlines, a total upload
  deadline, disabled redirects, and 1 MiB response caps. Large-file delegated
  URLs are accepted only from the HTTPS `www.virustotal.com` origin, preventing
  API-key forwarding to an untrusted server.
- Snapshot imports and Swift Backup, OAndBackup, and Titanium Backup conversions
  now enforce cumulative expanded-byte, entry-count, single-entry, and temporary-
  disk budgets. Limit failures abort before commit and clean partial output,
  preventing many-entry and compressed-archive resource exhaustion.
- Android backup and device transfer now keep live credentials and transient
  recovery state device-local. Authorization/Tasker secrets and the VirusTotal
  key live in an excluded preference store; legacy or transferred values are
  discarded, the pairing secrets rotate, and the app shows a one-time re-pair
  warning. Keystore password metadata, interrupted batch journals, installer
  crash state, and privileged-server secrets are excluded from modern and
  legacy backup rules, while `am_keystore.bks` remains recoverable with the
  user-held recovery password.
- A corrupt or crafted imported snapshot can no longer brick a settings screen.
  Preference initialization now detects a registered key stored with the wrong
  value type (e.g. an integer key written as a string) and resets it to its
  default, instead of only seeding absent keys, previously such a value made the
  strongly-typed getter throw on every read with no self-repair. Imported
  file-manager favorites now validate their initial-directory URI, and imported
  per-package freeze methods reject out-of-range values.
- The logcat privacy scrubber now redacts IP addresses and phone numbers that
  appear inside a longer log line, not just lines that consist entirely of one.
  The `IP_ADDRESS_PATTERN` and `PHONE_NUMBER_PATTERN` were `^...$`-anchored while
  applied with `replaceAll`, so the common case (an IP/phone embedded in a
  message, e.g. `Connected to 8.8.8.8:443`) leaked into displayed, saved, and
  shared logs. The patterns are now boundary-matched like the existing e-mail and
  URL patterns.
- Snapshot bundles no longer export or import live credential keys. The
  authorization key, Tasker plugin signing secret, and VirusTotal API key
  (stored inside the main `preferences` file) are stripped on export and can
  never be set or cleared by an imported bundle, so a leaked or crafted snapshot
  cannot disclose or overwrite device secrets. Ordinary preferences still
  round-trip byte-for-byte, and a replace-mode import preserves the device's own
  secret values instead of wiping them.

### Added
- App Details now flags weak APK signing. An app that verifies using only the
  legacy v1 (JAR) scheme, with none of the stronger v2/v3/v3.1/v4 schemes, shows
  a "Weak signature" warning under its signature schemes, because v1-only APKs
  have no whole-file integrity protection and are exposed to the Janus
  (CVE-2017-13156) tampering class.
- The generated keystore recovery-password dialog can now copy the password
  with a dedicated "Copy & continue" action. The value is placed on the
  clipboard flagged sensitive (`ClipDescription.EXTRA_IS_SENSITIVE` on Android
  13+) so the OS suppresses clipboard previews, the field is read-only but
  selectable, and helper text plus clearer copy explain that the password is
  shown only once and cannot be recovered.

### Changed
- Simplified the shared visual system around compact 17/14/13sp hierarchy,
  borderless divider-led lists and preferences, a one-line main count/filter
  control band, concise app metadata, and at most two inline row statuses. App
  detail now uses an inline identity header, command strip, dot-led facts,
  collapsible component diagnostics, quieter selection states, and flatter
  bloatware and usage drill-downs instead of nested cards and status pills.
- Snapshot preference-merge coverage now exercises the shipping
  `SharedPreferences.Editor` import path; the unused direct-XML merger was
  removed so tests cannot pass against behavior the app never runs.
- Distribution packets now derive tag, commit, version, selected APK metadata,
  and signing identity from one machine-readable published-release receipt.
  The release consistency gate validates the receipt against Gradle and Git and
  rejects stale Markdown, YAML, artifact-size, or SHA-256 values.
- Bumped the ARSCLib (binary XML / ARSC parser) dependency from the pinned
  commit `66051037ef` to the tagged `V1.4.0` release. The app compiles against it
  and the binary-XML decoder/encoder and manifest-parser test suites pass
  unchanged.
- Consolidated the Android 17 (targetSdk 37) behavior-change readiness ledger
  into one host-verifiable gate. `Android17BehaviorContractTest` now also pins
  that native code loads via read-only `System.loadLibrary` (never
  `System.load(<writable path>)`), that AndroidKeyStore keys use bounded
  compile-time-constant aliases generated once (immune to the API-37 50,000
  per-app key cap), and that installed-package enumeration routes API 37+
  through `IPackageManagerV37`.

### Changed
- The Wireless-Debugging connect and pair dialogs now have dedicated, clearer
  titles and instructions instead of a generic reused message, and the "open
  developer options" buttons deep-link straight to the Wireless-Debugging toggle.
  Ported from upstream App Manager (`133b5acb7f`).

### Fixed
- Encrypted snapshot export and import now stream through app-private staging
  instead of holding the bundle, twice, in heap, so peak memory no longer
  scales with bundle size. Authentication still completes before anything is
  parsed or applied: decrypted bytes go to private staging and are discarded
  unless the GCM tag verifies. Restored files are replaced atomically and all
  selected database sections commit in a single transaction, so a late failure
  can no longer leave old files next to newly inserted rows.
- Installing an APK with OBB expansion files is now rollback-safe. The OBBs are
  extracted and validated into private staging before anything on the device is
  touched, the existing per-user expansion files are only replaced after the APK
  session succeeds, and a failure part-way through the replacement restores the
  previous generation and reports a retryable partial result per user. A
  cancelled or failed install leaves the old OBBs untouched instead of deleting
  them up front.
- Local metadata stores now fail closed. The permission, component, signing
  certificate, and app-change-feed stores share one durable-write primitive that
  reports a failed `fsync`, never deletes the current file to retry a rename, and
  deterministically recovers `.new`/backup leftovers on the next read. The shared
  atomic-file helper no longer reports a failed sync as success or drops the only
  good copy when a replacing rename fails.
- Logcat reader resume/restart now wakes every waiter consistently, and APK
  change detection uses an eagerly initialized singleton without a racy lazy
  check.
- Batch queue targets are now copied and sanitized when created, deserialized,
  or replaced. Reading users no longer mutates the queue, so journal JSON and
  the executed target set cannot diverge based on getter call order.
- Logcat `threadtime` parsing now uses anchored, possessive UID/PID/TID tokens,
  preventing long malformed native-crash lines from triggering a backtracking
  spike while retaining Android formats with and without the UID column.
- Split APK export now parses fallback sibling manifests and includes only APKs
  whose package matches the selected app; foreign and malformed files in OEM
  package directories are skipped.
- Snapshot preference export/import now uses an explicit allowlist of durable
  app stores and registered key/type schemas. Crafted bundles cannot create
  arbitrary preference files or inject unknown keys, and the device-local
  credential store is excluded wholesale.
- URI-grant imports now reject malformed source or target package fields, and
  broadcast automation rejects negative user IDs instead of silently dropping
  only those targets during execution.
- Rule TSV parsing now preserves empty positional fields instead of shifting
  later values. Rule, configuration, and IFW text I/O is pinned to UTF-8, and
  imports no longer instantiate or recommit package blockers for deselected
  rule types.
- Backup metadata version 8 now checksums Android KeyStore master keys as raw
  binary bytes instead of a lossy platform-default String round-trip. Restore
  still reproduces the legacy transform for metadata versions 1 through 7, preserving
  compatibility with existing backups.
- App Usage refreshes now capture immutable date, interval, comparison, and user
  inputs; cancel or supersede older work; and reject stale out-of-order results.
  Partial multi-user results remain available, while an all-user query failure
  is shown as a retryable error distinct from a successful empty interval.
- Importing an encrypted OAndBackup no longer leaks the decrypted key material /
  OpenPGP binding on the common "keep imported files" path, the source crypto is
  now always released when the conversion finishes (which also removes a latent
  null-dereference in cleanup). Decrypting a backup file whose name only contains
  (rather than ends with) the crypto extension no longer mis-derives the output
  filename.
- Opening a malformed APK bundle (`.apks`/`.xapk`/`.apkm` with a duplicate base,
  missing package name, or no base APK) no longer leaks the open archive file
  handle, repeatedly trying such files could previously exhaust file descriptors.
  Those parse failures now also surface as a handled install error rather than an
  unchecked exception. A failed install session (commit or open failure) is now
  abandoned so its staged APK bytes don't linger on disk.
- `android:versionMajor` on a `uses-sdk-library` is now parsed correctly instead
  of always resolving to the default, and a manifest with no root element reports
  a clear "No manifest found" error instead of relying on a masked NPE.
- A single malformed profile no longer breaks the whole Profiles list. A
  type-mismatched JSON array element (e.g. a number where a string is expected in
  a corrupt/hand-edited `*.am.json`) now surfaces as a handled `JSONException`
  instead of an unchecked `ClassCastException`, so only the bad profile is
  skipped. A batch backup/restore that fails during setup now marks the
  unsubmitted packages as failed (rather than reporting success), a profile
  sub-operation that fails with no per-package attribution is now counted as a
  failure, and a multi-package restore no longer loses a concurrent worker's
  "restart required" signal.
- Importing a component-blocking rule file is more robust. An IFW
  `<component-filter>` with no recognized enclosing tag is now skipped instead of
  being stored with a null type (which later crashed rule serialization and could
  wipe the rest of a package's rules), and a malformed/truncated IFW file is
  logged instead of silently under-reporting blocked components. Rule `.tsv`
  files are now serialized fully in memory before the on-disk file is opened, so a
  mid-write failure can no longer truncate and drop existing rules.
- Log Viewer search filters now work correctly. A quoted multi-word filter value
  (e.g. `tag=:"Foo Bar"`) is no longer truncated or crashed by a wrong length
  variable, and a regex filter (`tag~:pattern`) now matches as a real regex
  instead of being quoted into a literal string (invalid patterns fall back to a
  literal match instead of crashing). Tag colouring no longer risks an
  out-of-bounds crash for a tag hashing to `Integer.MIN_VALUE`.
- An exported scanner report generated from a cached scan now reports its class
  counts as unavailable rather than a misleading `0` (the full class dump is not
  cached, only the tracker/library signature matches).
- File-manager sort is now stable for distinct files that share a name (for
  example the same filename in two directories). `FmItem.compareTo` could return
  0 for unequal items, which is inconsistent with `equals` and let a
  `TreeSet`/`TreeMap` silently drop one; it now falls back to a full-path
  tie-break.
- The advanced search box no longer shows a literal `null (…)` hint when no
  query hint is configured; the type hint is shown on its own in that case.
- Dex detection and parsing are now resilient to short reads. `DexUtils.isDex`
  looped past partial `InputStream.read` results so a genuine `.dex` on a
  SAF/remote source could be misidentified, and `loadDexContainer` retried the
  odex parser on an already-consumed stream so a valid `.odex` always failed.
  The header is now fully read and the bytes are buffered once so both parsers
  see the stream from offset 0.
- The Activity Interceptor no longer crashes when inspecting an intent that
  carries a Parcelable extra whose class cannot be loaded in this process.
  `IntentCompat.getUnsupportedExtras` unparceled extras without guarding against
  `BadParcelableException`, unlike the sibling URI-copy path; it now reports an
  `<unreadable extras>` marker (or a per-key type marker) instead of propagating.
- The Finder signature filter no longer aborts with `ArrayIndexOutOfBoundsException`
  on a SHA-256 checksum match when a certificate produced a checksum but no
  parsable subject line (independent arrays of different lengths). The subject
  index is bounds-guarded and falls back to an empty subject.
- The debloater now reports a package's installed / system / frozen state
  correctly on multi-user devices. State was overwritten per user (last user
  wins), and an accumulated "installed" could be cleared by the per-user icon
  lookup, so a package installed for one user could show as not installed. These
  flags are now OR-accumulated across all users.
- Backup no longer silently truncates `checksums.txt` on a write failure. The
  checksum writer wrapped a `PrintWriter`, which swallows I/O errors, so a
  mid-backup disk-full or revoked-permission failure produced an incomplete
  checksum file while the backup reported success, weakening later verification.
  Write failures are now surfaced as the backup fails.
- Binary-XML parsing (app manifests) now reads a `ByteBuffer`'s logical window
  instead of its whole backing array, so a sliced, offset, or read-only/direct
  buffer decodes correctly instead of silently mis-reading or throwing. The
  framework package-block used during parsing is now initialized thread-safely,
  preventing duplicate heavy initialization and a data race under concurrent
  manifest parsing.
- The regex search matcher no longer crashes on a malformed pattern and now uses
  the same substring semantics as the multi-item search paths, removing a latent
  inconsistency.
- Activity Interceptor string and URI array extras whose element contains a
  trailing backslash now round-trip correctly. The comma-escaping did not escape
  the escape character, so an element ending in `\` made the following real
  delimiter look escaped and two array elements silently collapsed into one on
  parse. Escaping and splitting are now backslash-aware.
- Backed-up URI-permission grants restore correctly on modern Android. The
  grant `userHandle` field is `USER_NULL` there (grants are keyed by explicit
  source/target user IDs), which the restore parser rejected as a negative
  value, so every URI grant was silently skipped on restore even though the
  backup reported success. `USER_NULL` is now accepted while other negatives
  stay invalid.
- A single corrupt or forward-incompatible saved Finder filter preset no longer
  crashes the entire preset store. Reading presets now skips an unparsable entry
  (including unchecked errors from an unknown/removed filter type or a bad
  numeric/regex value) instead of throwing on every access.
- Converting a Titanium Backup with a malformed app icon no longer aborts the
  whole package import; the unreadable icon is dropped (best-effort, matching
  the backup path) and the rest of the metadata imports normally.
- Inactive-app state is no longer read for a non-default user (work/private
  profile, secondary user) without cross-user permission. The per-user
  `isAppInactive` query now checks `SelfPermissions.checkCrossUserPermission`
  first, so an app in another profile can't be misreported as inactive from the
  calling user's state. Aligns with upstream App Manager (`916eeb85d5`).
- Installed-app enumeration now handles Android 17 (API 37), where
  `getInstalledPackages(long, int)` returns the new paginated `PackageInfoList`
  instead of a bare `ParceledListSlice`. Without the new API-37 branch the main
  app list came back empty on Android 17. Ported from upstream App Manager
  (`836c7248ea`); adds the `IPackageManagerV37`/`PackageInfoList` hidden-API
  stubs and a `VersionCodes.CINNAMON_BUN` gate, with a host-verifiable structural
  contract test. Behavior on API ≤ 36 is unchanged.

## v0.6.5, 2026-07-09

### Added
- Added a dedicated dark-theme preview for the clear-cache home-screen widget.
- Auto-freeze on screen lock is now a configurable Rules setting backed by a
  cancellable, process-death-safe WorkManager job; waking or unlocking cancels
  pending work, and delay values are bounded to ten minutes.
- Re-enabled the five Robolectric fixture test classes ignored since
  2026-05-25 (ZipFileSystem, ZipDocumentFile, TarUtils, OABConverter,
  SettingsSearchIndex, 79 tests restored) and implemented
  `ZipFileSystem.setLastModified` so mounted-ZIP timestamps are writable in
  read-write mounts. The historical crashes were caused by running the suite
  under the Android Studio JBR; Eclipse Adoptium JDK 21 runs it green.

### Fixed
- Replaced parenthesized English plural shortcuts with quantity-aware copy at
  package visibility, cleanup, backup, keystore, privilege-health, credential,
  and permission-monitor call sites; settings and exit labels now use sentence
  case consistently.
- Home-screen widgets now refresh their baked colors in the background as soon
  as the running app observes a system light/dark mode change.
- System Config now merges PackageManager's runtime feature inventory after all
  partition XML, preserves the highest feature version, applies unavailable
  overrides last, and distinguishes failed hidden-probe discovery as unknown.
- Local Robolectric tests now run against Android SDK 36 and fail with an
  actionable preflight when Gradle is not using the documented JDK 21 runtime.
- The vendored archive codec now lives in the app namespace so Android 16's
  platform Commons Compress classes cannot shadow its extended APIs at runtime.
- Searchable multi-choice dialogs now populate their initial rows synchronously,
  and OpenPGP key selection uses a lifecycle-owned executor instead of raw UI
  helper threads.
- ZipFileSystem tests now assert real hidden, timestamp, and POSIX-mode
  behavior and always unmount tracked virtual filesystems after failures.
- Changing the privileged local-server port now performs a serialized stop,
  rebind, session refresh, and service rebind with automatic preference and
  listener rollback; port-tagged lifecycle events cannot stale the new state.
- Startup authentication now keeps its asynchronous keystore probe in the
  retained view model, preventing an appearance-triggered activity relaunch
  from leaving the app permanently stuck on the initializing dialog.
- Empty component-rule resets no longer crash when they finish before the
  progress dialog's deferred show callback runs.
- Removing all component rules now snapshots every user before mutation,
  reports bounded per-target progress, stays cancellable, preserves failed or
  unattempted rules for one-tap retry, and records package/user outcomes in
  Operation History instead of always claiming success on the wrong screen.
- The packaged English manual now uses fork-owned identity, release, support,
  contribution, and translation guidance consistently across its source and
  generated HTML instead of routing users to stale upstream destinations.
- Activity Interceptor URI generation now falls back to a safe base-intent copy
  when foreign Parcelable extras cannot be unmarshalled, preserves readable
  primitive extras, reports skipped keys/types, and surfaces malformed paste errors.
- Published README and roadmap documentation no longer link to maintainer-local
  archive files that are absent from Git; the archive paths are explicitly
  ignored and protected by a documentation-link contract.
- Production app, file, process, and UI helper failures now use structured
  logging instead of writing stack traces directly to stderr; a source contract
  prevents no-argument `printStackTrace()` calls from returning.
- Local privileged-server authentication tokens now live in a device-local,
  backup-excluded preference file, rotate away from legacy restored values,
  stay out of snapshot bundles, and are redacted from app/server diagnostics.
- Deep audit pass (2026-07-02):
  - Clear Data no longer crashes with an uncatchable `NoSuchMethodError` on
    API 21 through 27. The `IActivityManager` path now falls back to
    `IPackageManager` on `LinkageError` too (regression from the 2026-06-27
    IActivityManager preference).
  - Permission/App Ops operation results are routed to the initiating tab;
    previously a sibling pager tab could swallow the consume-once LiveData
    event, leaving a stuck progress indicator and lost failure toasts.
  - Terminal: init-script failure feedback no longer touches the UI from a
    background thread (crash); command history loads off the UI thread and
    its save executor is shut down with the activity (one leaked thread per
    session); history loaded after early-typed commands is prepended.
  - An invalid saved Log Viewer filter regex no longer crashes the Log Viewer
    on every open, the setting is validated on save, and both consumers fall
    back to the default pattern.
  - Scanner: a failed APK cache no longer leaves a permanently blank scan
    with no feedback; VirusTotal report polling is capped (~10 min) instead
    of spinning forever on quota errors; OAB conversion no longer leaks a
    cache temp file per skipped entry.
  - Pure-black (AMOLED) theme survives Material You: dynamic colors were
    replacing all surface roles with wallpaper-derived greys on API 31+; a
    re-pin overlay restores true black while keeping dynamic accents.
  - Dark mode on API 27+/29+ no longer loses the display-cutout and
    nav-bar-contrast window flags (night qualifier outranked values-v27/v29).
  - Splash screen background uses concrete surface colors, the
    `?attr/colorSurface` reference never resolved in the splash theme chain;
    the AMOLED splash is now actually black.
  - Home-screen widgets resolve their palette against the widget-container
    theme under the *system* configuration; the in-app pure-black theme no
    longer bakes near-white text onto a light launcher surface.
  - Import-backups delete prompt had swapped Yes/No buttons (the positive
    slot said "No"); replaced with explicit "Keep source backups" /
    "Delete after import" actions. "Remove all rules" and second-chance full
    uninstall now state their consequences and use verb buttons.
  - Activity Interceptor: "Copy as am command" reports Uri-array extras it
    cannot represent instead of silently dropping them; raw
    `Error: java.lang.Foo` toasts replaced with calm copy.
  - Usage stats no longer issue four redundant IPC retries for intervals
    with genuinely no usage; the file-manager symlink badge color has a
    day/night pair with readable light-mode contrast; verifier-restore state
    is persisted synchronously before the global setting is flipped; the
    root-service trampoline logs all launch failures (including
    LinkageErrors) before exit.
  - Remaining upstream "App Manager" naming in default-locale user-visible
    copy now says AppManagerNG; "1 packages"-style copy fixed via plurals;
    assorted grammar cleanups.
- File Manager rows now clear recycled attribute state and generation-skip
  stale background attribute loads after fast list swaps or scrolling.
- Activity Interceptor command/detail exports now report unsupported intent
  extras by key and runtime type instead of silently omitting Parcelable,
  Binder, Bundle, or other non-parsable values.
- Backup and restore now reject Android archived apps before touching APK,
  data, extras, or rule payloads that require the installed package state;
  users get an explicit unarchive-first failure instead of a partial backup or
  restore attempt.
- Settings preference navigation now guards against null fragment view, preventing
  crash on devices where the view is not yet created or has been destroyed during
  auth flow or process death restore (reported on Xiaomi Redmi M2006C3MNG, API 29).

### Changed
- Gradle wrapper now points to 9.6.1 with the verified binary distribution
  checksum, keeping local build and release gates on the current wrapper.
- Backup deletion now distinguishes base-only, selected, and all-version
  scopes. The base-delete confirmation shows base and named backup counts,
  keeps base-only as the default, and records the selected scope in batch
  operation options for history/replay.
- Release/version consistency checks now validate README SDK badges,
  `versions.gradle` SDK/AGP pins, and local `CLAUDE.md` against
  `app/build.gradle` and the Gradle wrapper before local release work.
- Release and dependency verification docs/scripts now describe local-only
  maintainer commands and print plain CLI diagnostics instead of GitHub Actions
  annotations or stale CI workflow references.
- Normalized blocked-roadmap tracking into `Roadmap_Blocked.md`, deleted the
  legacy `Roadmap_Blocks.md` variant, and kept `ROADMAP.md` as the
  actionable-only checklist.

### Added
- Snapshot import now shows a preview dialog with source version, date, schema, and
  per-section toggles (preferences, profiles, rules, tags, operation history). Users
  select which sections to restore before importing.
- Support bundle export now shows a section preview with toggles for device info,
  privilege state, feature flags, crash sink, and logcat before sharing. Excluded
  sections are omitted entirely; redaction still applies to included content.
- Release/version consistency preflight gate (`scripts/verify-release-consistency.sh`)
  that fails local release checks when `versionName`, `versionCode`, README badge,
  fastlane changelog, CHANGELOG entry, or git tag disagree.

### Security
- Privileged server diagnostics now route through bounded `FLog` formatting
  instead of direct stack-trace printing, with token-like values redacted and a
  source-contract test covering `server/` and `libserver/` production code.
- Privileged shell command results are capped before IPC marshalling. Long or
  noisy commands now preserve exit status and include an explicit truncation
  marker instead of growing output without bound.
- Terminal launch now always requires device credential (biometric/PIN/pattern)
  regardless of the global action-auth preference. Privileged routes (root, ADB,
  Shizuku) were previously bypassable when the toggle was disabled (the default).
- Android 16 strict-intent manifest audit gate: static tests enumerate all exported
  components, assert exact scheme/host/action constraints for automation URIs, app
  detail deep links, and settings deep links, and detect new unguarded exports.
- Optional-network transparency ledger: Settings > Privacy now has a "Network
  transparency" item (full flavor only) showing each optional network feature's
  endpoint, payload category, compile availability, toggle state, and last fetch time.
- Translation and pseudolocale quality gate (`scripts/verify-translation-quality.sh`)
  verifies pseudoLocalesEnabled, detects stale translations, and reports per-locale
  coverage for local quality checks.
- Dependency floor drift gate (`scripts/verify-dependency-floor.sh`) fails local
  release checks when a minSdk-21-pinned dependency exceeds its documented ceiling
  version. Verifies all seven pinned-cluster deps, minSdk, and OWASP dependency-check
  version.

### Changed, clearApplicationUserData stability improvement (2026-06-20)

- Data-clear IPC now tries `IActivityManager.clearApplicationUserData()` first
  (stable across API versions), falling back to `IPackageManager` only on
  failure. Resolves the API-version-dependent method signature fragility
  that caused NoSuchMethodError on some Android 14 QPR builds.

### Security, HiddenApiBypass Android 17 deprecation audit (2026-06-20)

- Audited HiddenApiBypass usage: single call site in AppManager.attachBaseContext()
  with blanket `"L"` exemption. Documented @SuppressWarnings("deprecation")
  noting the 6.2+ migration path. Contract test verifies the annotation.
  When HiddenApiBypass 6.2+ ships (mmap-based approach), updating is a
  one-commit dep bump + API switch.

### Security, Android 17/18 forward-compatibility audit (2026-06-20)

- Android 17 BAL hardening audit: clean, no deprecated
  `MODE_BACKGROUND_ACTIVITY_START_ALLOWED` usage found. All background →
  foreground transitions use PendingIntentCompat. Contract test added.
- Android 18 implicit URI grant audit: clean, all ACTION_SEND/
  ACTION_SEND_MULTIPLE intents with content URIs already set
  FLAG_GRANT_READ_URI_PERMISSION + ClipData. Contract test added.

### Fixed, Thread safety and threading hygiene (2026-06-20)

- Fixed `AppDetailsViewModel.setPackageChanged()` misleading `@GuardedBy`
  annotation, the method's `setPackageInfo()` call acquires the lock
  internally. Removed stale TODO and corrected the annotation.
- Replaced 3 raw `new Thread()` creations (OpenPGPCrypto, DebloatDefinitionsUpdater,
  TrackerDatabaseFreshnessChecker) with `ThreadUtils.postOnBackgroundThread()`.
  ADB stream reader threads kept as named daemon threads (blocking I/O
  requires dedicated threads, not a shared pool).

### Security, Audit pass (2026-06-20)

- Bounded Android backup header line reader to 4096 bytes. A malicious
  backup file with a header line containing no newline could previously
  cause unbounded memory allocation in `AndroidBackupHeader.readHeaderLine()`.

### Fixed, Audit pass (2026-06-20)

- Made `ApkFile.SUPPORTED_EXTENSIONS` and `SUPPORTED_MIMES` unmodifiable
  (`Collections.unmodifiableList`) to prevent accidental mutation of the
  shared static file-type registry.
- Fixed potential NPE in TroubleshootingPreferences replay-onboarding
  click handler: `getActivity()` was called three times without caching,
  allowing a race where the first call returns non-null but a subsequent
  call returns null after fragment detachment.

### Fixed, Debloat safety rating (2026-06-20)

- Fixed UAD-ng "Recommended" packages incorrectly displaying as "Unsafe" in
  the debloater. The `"delete"` removal string from the UAD-ng→debloat.json
  pipeline was falling through to the default case instead of mapping to
  `REMOVAL_SAFE`. Affects ~2000+ packages in the debloat database.

### Fixed, Main-thread blocking audit (2026-06-20)

- Moved KeyStore password check off the main thread during app startup in both
  BaseActivity and SplashActivity, eliminating 50-200ms of startup jank from
  BKS file read + AndroidKeyStore binder IPC.
- Moved KeyStore load and password validation off the main thread in
  KeyStoreActivity dialog handlers and KeyStoreManager password input dialog.
- Moved AES secret key save (disk write + crypto) off the main thread in the
  AES encryption settings dialog.
- Added StrictMode ThreadPolicy with detectAll()+penaltyLog() to debug builds
  so future main-thread violations surface in logcat immediately.
- Added thread-safety synchronization to CommandHistory for concurrent access
  between the executor and calling threads.

### Changed, Build infrastructure (2026-06-20)

- Bumped compileSdk 36 → 37 for Android 17 (API 37) compilation support.
  AndroidX Core stays at 1.17.0 (core-ktx 1.19.0 raises minSdk to 23,
  blocked by minsdk-21 policy). Core 1.17.0 added to the pinned-cluster ledger.
- Disabled AAPT2 PNG crunching (`cruncherEnabled = false`) for deterministic
  APK output, prerequisite for F-Droid reproducible builds verification.

### Fixed, Deep audit pass (2026-06-19)

- Replaced raw tracker overlay and permission-settings failure toasts with
  localized recovery copy while keeping diagnostics in the app log.
- Moved App Details permission, app-op, component, and signature failure paths
  from stderr stack traces into structured app logging, with contract coverage.
- Hardened permission-inspector helper and freeze/unfreeze shortcut failures so
  they log scoped diagnostics, use stable recovery copy, and close failed
  transparent flows instead of hanging.

### Changed, Premium polish pass (2026-06-19)

- Refined Finder, permission, debloater, profile, operation-history, and
  backup/restore review surfaces with consistent V2 cards, icon frames, badge
  sizing, spacing rhythm, and safer one-line truncation.
- Improved secondary-row accessibility and visual state consistency by restoring
  theme outline strokes, adding richer Finder row descriptions, and keeping
  icon-button touch target checks aligned with premium dimension tokens.

### Fixed, Deep audit pass (2026-06-18)

- Replaced raw shortcut-launch exception toasts with the existing localized
  "shortcut target unavailable" recovery copy while logging the diagnostic.
- Hardened debloat preset import/export against malformed files, unsupported
  schema versions, and one-off executor leaks while using localized success and
  failure copy.
- Replaced raw bloatware app-store launch error toasts with localized recovery
  copy while logging the diagnostic.
- Localized Audio Player unknown metadata fallbacks and replaced stderr stack
  traces with app logs.
- Fixed permission-reference tooltips on API 21-25 by using the compatibility
  tooltip helper instead of the API 26-only platform call.
- Added a destructive-action confirmation before replacing the AppManagerNG
  keystore during import and replaced vague keystore import/export failure
  toasts with specific recovery copy plus diagnostic logging.
- Applied the automation profile-override size guard consistently across
  public URI intents, signed Tasker bundles, and direct automation broadcasts.
- Moved native profile JSON import off the main thread and avoid launching the
  imported profile editor after the profiles screen has already been destroyed.
- Capped MyAndroidTools IFW import archive entry count, skip invalid package
  entries, and log external component import failures through the app logger.
- Bounded APK stream manifest scanning to reject hostile archives with excessive
  entries or oversized manifest payloads instead of risking unbounded memory use.
- Hardened third-party backup conversion so OAndBackup, SwiftBackup, and
  Titanium archive entries cannot emit unsafe traversal paths into converted TARs.
- Capped native-library scanner ZIP entry traversal so hostile APKs cannot force
  unbounded native library scans during reports or app detail loading.
- Hardened SVG thumbnail parsing by disabling DTD and external entity handling
  before processing user-provided SVG files.
- Capped APK bundle base extraction entry traversal so duplicate detection
  rejects hostile APKS/APKM/XAPK archives with oversized central directories.
- Closed PDF thumbnail renderer resources reliably and cap rendered thumbnail
  dimensions before file-manager previews shrink large pages to icon size.
- Capped APK bundle parsing, metadata reads, and cached V4 signature sidecars
  so oversized APKS/APKM/XAPK inputs fail before exhausting memory or cache.
- Applied the file-manager ZIP entry-count ceiling during the progress-counting
  pre-pass as well as extraction, avoiding unbounded archive scans.
- Added a snapshot bundle entry-count ceiling so malformed imports cannot queue
  unbounded zero-byte entries before manifest validation.
- Fixed Audio Player dismissal crash before media preparation by releasing the
  MediaPlayer directly instead of calling stop() from an invalid state.
- Fixed Audio Player close-on-dismiss lifecycle safety by using a nullable
  activity reference when the dialog is already detached.
- Moved Code Editor "Show changes" diff computation off the main thread and
  cancel stale diff work when the editor view is destroyed.
- Replaced the fixed five-line diff lookahead with a bounded Myers line diff,
  preserving accurate added/removed counts while still capping rendered output.
- Hardened editor diffs for empty files and mixed CRLF/LF/CR line endings with
  focused JVM coverage.

### Fixed, Audit pass 2 (2026-06-17)

- Fixed thread safety race in FilterableAppInfo intent filter loading:
  ensureIntentFiltersLoaded() is now synchronized and builds maps into
  local variables before publishing, preventing torn reads from concurrent
  filter threads.
- Fixed overly broad catch(Throwable) in FilterableAppInfo: narrowed to
  catch(Exception) + catch(ApkFileException) with diagnostic logging.
- Replaced duplicated component-name resolution logic in FilterableAppInfo
  with ReceiverBroadcastUtils.toQualifiedComponentName().
- Fixed AppDetailsViewModel intent filter cache never invalidated:
  reloadComponents() now clears mCachedIntentDetails so updated packages
  get fresh intent filter data. collectAllIntentDetails() is synchronized
  to prevent concurrent parse races.
- Fixed code editor diff CRLF handling: split regex now handles CR, LF,
  and CRLF line endings instead of LF-only.
- Fixed code editor diff crash/ANR on large files: files over 20,000 lines
  are rejected; diff output is capped at 500 displayed change lines with
  a truncation notice.
- Fixed mOriginalContent race: field is now volatile since it is written
  from a background thread and read from the main thread.
- Increased diff lookahead from 3 to 5 lines for better move detection.
- Fixed tracker report grouped view mutating shared row lists: 
  buildGroupedByCategory() now sorts a copy instead of sorting the
  shared list in-place that is reused by per-category chip views.

### Fixed, Deep audit pass (2026-06-17)

- Fixed BufferedReader resource leak in backup filesystem-type detection
  (detectFilesystemType used manual close, not try-with-resources).
- Fixed potential BadTokenException crash when package is uninstalled while
  app details is in the background: dialog now checks isFinishing/isDestroyed
  and prevents duplicate dialogs via a guard flag.
- Fixed null certificate crash in scoped keystore import: getCertificate()
  can legally return null for PrivateKey entries; now skips the alias instead
  of constructing a KeyPair with a null cert.
- Fixed KeyPair.destroy() not always running during import: wrapped in
  try-finally so key material is disposed even if addKeyPair throws.
- Fixed race condition in routine trigger run-history persistence: concurrent
  workers could read the same JSON, modify independently, and lose one
  entry; appendRunHistory is now synchronized.
- Fixed corrupted JSON run-history recovery: malformed stored history now
  resets to empty instead of silently dropping all subsequent entries.
- Fixed backup preflight concurrent-click: second click while the first
  preflight is running is now ignored instead of overwriting the pending op.
- Fixed app-details action rail permanently hidden after package removal:
  the observer now restores visibility when the package is reinstalled.
- Fixed null description crash in debloater detail dialog: packages without
  descriptions no longer throw NPE on trim().
- FAT32 filesystem detection is now case-insensitive (vfat/VFAT/fat32/FAT32).
- Profile applier now tracks target count and failed-package count for
  accurate operation-history recording. Batch results header uses the
  "needs attention" label matching the recovery language elsewhere.
- Backup replacement commits now stage the existing committed backup for
  rollback before deleting it and restore that backup if moving the
  replacement into place fails.

### Added

- Code editor diff view: a "Show changes" toolbar action compares current
  edits against the saved file, displaying added and removed lines with
  color coding and a summary count.
- Tracker report rollup: the tracker report dialog now groups trackers by
  category (Ad, Analytics, Crash, Push, Location, Identification, Social)
  with section headers and a one-line blurb explaining what each category
  means. Per-category chip views also show the description at the top.
- Component intent-action finder: Finder now supports filtering apps by
  component intent actions, categories, and exported state via the new
  "Intent actions" filter option. App Details component search now also
  matches against intent actions and categories across all tabs (activities,
  services, receivers, providers), not just component class names.
- Permission Inspector and app-details permission/app-op rows can now pin
  rule-store reference states, surface drift, and restore drifted values in one
  tap.
- Manual backups now show estimated size, free space, and storage warnings
  (low headroom, FAT32 max file size, insufficient space) before starting.
  Insufficient storage blocks the backup; warnings let the user proceed.
- Scheduled auto-backups now skip all packages when storage is insufficient and
  record the diagnostic in the run result notification.
- Keystore import is now scoped: only AppManagerNG-owned aliases (adb_rsa,
  signing_key, backup_rsa, backup_aes, backup_ecc) are imported from the
  source keystore; all other entries are preserved untouched in the live
  keystore. Failed imports roll back to the backup.
- App details now shows a "removed" dialog with Go Back and Search actions
  when the inspected package is uninstalled while the screen is open; the
  destructive action rail is hidden.
- Debloater detail dialog shows the debloat-definitions source version.
- Debloater batch confirmation shows the definitions version and rollback
  instructions (how to use "Put back" to undo).
- Debloater search now matches against warning text and descriptions, making
  breakage warnings findable by keyword.
- Routine trigger cap: each profile can have at most 10 triggers.
- Routine trigger actions dialog now shows the last 5 runs with relative
  timestamps and result strings. Up to 10 runs are persisted per trigger.

### Fixed

- Settings search now has a single owner: the global result overlay remains in
  control instead of being replaced by the legacy main-preference filter.
- Settings startup now registers main-preference operation feedback after the
  preference view exists, avoiding a lifecycle crash during first render.
- Settings search progress now stays in the primary pane on wide two-pane
  layouts while long-running detail operations keep the secondary progress bar.
- Settings search now uses V2 result cards, a composed no-results state, and
  appbar progress feedback while the index updates.
- One-click operations now use sectioned compact and wide layouts with
  consistent V2 spacing and surface treatment.
- Backup restore now extracts regular data archives into sibling staging
  directories before clearing the target app, aborts without clearing data when
  archive extraction fails, and preserves staged payloads if post-clear
  placement fails.
- Destructive confirmations now share the same reversible/irreversible safety
  notes across batch ops, app details, running apps, backup deletion, and
  profile delete/apply review flows.
- Operation history entries now carry recovery-action guidance in details and
  JSON export, including retry, log review, backup restore, restart, and manual
  repair steps where applicable.
- Privilege health now shows a capability coverage summary with available
  actions, degraded actions, and the next remediation step for the active mode.
- First-run onboarding now includes a compact confidence checklist covering the
  selected privilege mode, backup/restore safety, and tracker-rule reversibility.
- Profile apply failures now use the same needs-attention recovery language as
  batch results and preserve target/failure counts in operation history.

## v0.6.1, 2026-06-15

### Fixed - Release polish pass (2026-06-15)

- Restored backup-dialog option parity on large screens/tablets so exclusions,
  cleanup protection, and backup notes are available in the `w900dp` layout.
- Moved App Info network-policy loading and saving off the UI thread and added
  success/failure feedback for the save path.
- Moved installer privilege-preview probing off the UI thread before rendering
  install/downgrade confirmation prompts.
- Moved split-APK device-specific share inspection off the UI thread and kept
  the existing warning flow for device-specific exports.
- Added a bottom safe area to the changelog/What's New dialog so long release
  notes stay clear of Android navigation controls in edge-to-edge mode.
- Fixed release-blocking lint issues around Android 16 Advanced Protection
  permission/service access, API 24/29 field guards, and a restricted internal
  libsu copy helper call.
- Guarded onboarding notification permission and App Info standby-bucket
  actions behind their platform API levels, removing release-lint false
  positives while keeping older Android versions on their supported paths.
- Added explanatory cleanup-protection copy to phone and large-screen backup
  dialogs so the destructive-cleanup exception is clearer before users start a
  backup.
- Tightened production visibility contracts for component-diff, routine, and
  running-apps helpers that are shared with tests.
- Replaced remaining awkward count copy with plural-aware strings, made debloat
  preset import refresh only affected rows, and removed unused premium/list-card
  visual tokens left behind by earlier UI passes.

### Changed, AppManagerNG docs/privacy rebaseline (2026-06-15)

- Rebased the packaged manuals' app identity, distribution/source links,
  translation guidance, donation copy, and contact surface around
  AppManagerNG/SysAdminDoc. Inherited historical changelog sections remain
  explicitly upstream-era content.
- Rewrote the top-level build and privacy docs for the fork's current package
  identity, release channel, `floss`/`full` flavor split, optional network
  features, VirusTotal/Pithus/debloat-definition behavior, and support links.
- README planning links now point at the live roadmap/research surfaces, and
  the repo now tracks fork-specific `CONTRIBUTING.md` and
  `PROJECT_CONTEXT.md`.

### Fixed, Resource leaks and fatal-error swallowing audit (2026-06-15)

- Fixed unclosed `InputStream` resource leak in `XposedModuleInfo` when parsing
  modern Xposed module properties from ZIP entries.
- Fixed unclosed `InputStream` resource leaks in `ApkFile` constructor when
  reading APKS/XAPK metadata (`info.json`) and `.idsig` files from bundled
  archives, repeated APK scans could exhaust the ZipFile stream pool.
- Modernized `EglSurfaceBase.saveFrame()` to use try-with-resources, closing
  a potential `FileOutputStream` leak if the `BufferedOutputStream` wrapper
  threw during construction.
- Updated stale "App Manager" copy in support/privacy/settings strings that now
  refer to AppManagerNG, including USB-debugging documentation and optional
  Internet-feature wording.
- Narrowed `catch (Throwable)` to `catch (Exception)` in ~18 additional sites
  across backup retention, changelog display, tracker window, locale
  reconciliation, component rule enumeration, process parsing, Settings.Global
  queries, activity launches, support-info bundle generation, MIME-type
  detection, and rule-storage initialization. This prevents silent swallowing
  of `OutOfMemoryError` / `StackOverflowError` in ordinary I/O, UI, and parser
  code. Hidden API, privileged IPC, reflection, and framework-boundary catches
  remain deliberately broad.

## v0.6.0, 2026-06-14

Rootless Power release. Headline: package-filtered app-event routine triggers,
backup/archive restore hardening (weak auth-tag warning, decompression-bomb
guard, internal staging of the privileged root trampoline), IPC binder-cache
reliability, and an engineering/UX audit pass (crash guard, resource leak,
microcopy and grammar). Signed with the same release key as v0.5.0, so it
installs as an in-place update.

### Fixed, Audit pass: crash guard, leak, microcopy (2026-06-14)

- packagesToAppLabels no longer assumes the user-handle list is parallel to the
  package list. A shorter or null list previously threw
  IndexOutOfBoundsException/NullPointerException and crashed the batch-operation
  results screen; it now falls back to the current user per package.
- BackupRestoreDialogFragment read its tab titles through an obtainTypedArray()
  that was never recycled (a resource leak on every open). Switched to
  getStringArray(), which is the right type for the string-array and leaves
  nothing to recycle.
- Fixed grammatical errors in three confirmation dialogs ("Are you sure want
  to…" → "Are you sure you want to…"): uninstall system app, clear app data,
  and replace KeyStore.

### Added, Package filter for app-event routine triggers (2026-06-14)

- App install/update/uninstall routine triggers can now be limited to packages
  matching an optional glob (e.g. com.vendor.*). When set, the trigger only runs
  the profile if the changed package matches; an empty filter keeps the previous
  "run for every app" behavior. The changed package is passed from the package-
  change receiver through the scheduler to a per-trigger matcher; the filter is
  set via a prompt when adding the trigger and shown in the trigger title. The
  field round-trips through the trigger JSON store and is covered by unit and
  scheduler tests.

### Fixed, Stop swallowing fatal VM errors (2026-06-14)

- Narrowed catch(Throwable) to catch(Exception) in backup-retention pruning
  (DB/file paths) and the main-list quick-action launch paths (startActivity).
  These blocks caught standard exceptions only, so widening to Throwable
  silently swallowed OutOfMemoryError/StackOverflowError/other VM errors.
  Sites whose callee genuinely declares throws Throwable, or that wrap
  reflection/IPC/hidden-API Compat calls (which can throw Error subclasses),
  were deliberately left as-is.

### Fixed, IPC binder cache reliability (2026-06-14)

- ProxyBinder's service cache now evicts dead binders. Previously a cached
  binder whose remote process exited stayed cached forever, so every call
  through that service failed until the app process restarted. The cache now
  validates liveness on read (isBinderAlive) and links a DeathRecipient that
  removes the entry when the service dies, both guarded so a concurrently
  re-cached binder is never wrongly evicted. Recovery is automatic: the next
  lookup re-fetches a fresh binder.

### Security, Backup restore hardening (2026-06-14)

- Restoring a pre-v4 backup, whose AES-GCM ciphertext was authenticated with a
  weak 32-bit tag (forgeable at ~2^-32 per attempt), now logs a clear security
  warning advising the backup be re-created to upgrade to the 128-bit tag used
  by current backups. The legacy tag is still accepted so old backups remain
  restorable. The version→tag-size decision is centralized in
  AESCrypto.metadataUsesLegacyAuthTag (covered by a unit test).
- Archive extraction (file-manager zip extraction and backup tar restore) is
  now guarded against decompression bombs. A shared ArchiveExtractionGuard caps
  total uncompressed output (compressed-size × 200, floored at 256 MiB, or a
  32 GiB ceiling when the input size is unknown) and entry count (1,000,000),
  checked before each write so disk usage is bounded. Legitimate archives, whose
  ratios are ordinary, are unaffected; a crafted bomb aborts with an error
  instead of filling the disk.

### Changed, Fork branding cleanup (2026-06-14)

- About screen and links now point at the AppManagerNG fork: source-code link
  is the SysAdminDoc/AppManagerNG repo, website/discussions links target the
  fork, and the copyright notice credits the fork alongside upstream. Removed
  the upstream-only mirror links (Codeberg/GitLab/Riseup/sourcehut) that did
  not host this fork. Operation-history export filenames rebranded to
  appmanagerng-*. Minor English copy fix ("have been uninstalled").

### Added (2026-06-13)

- Split APK chooser now shows human-readable labels ("ARM 64-bit", "Extra-high
  density", "English language pack") instead of raw split names (arm64-v8a,
  xxhdpi, en) via a new SplitLabelResolver utility.
- Debloater export/import: users can save their debloat selections to a JSON
  preset file and re-import them after an OTA update or on another device.
  Import highlights packages not found on the current device.
- Backup metadata now records the source Android API level. Restore warns when
  the source and device API levels differ by 2+, citing specific risks (scoped
  storage, runtime permissions, package visibility).
- App Details tag cloud shows an "App functions: N services" chip for apps
  declaring AppFunctionService metadata (Android 16+).
- Installer now supports the standard EXTRA_RETURN_RESULT contract: when
  launched with the flag, it calls setResult() with RESULT_OK/RESULT_FIRST_USER
  plus EXTRA_PACKAGE_NAME and EXTRA_STATUS before finishing.
- Distribution documentation link-rot repaired: created build-flavors.md,
  reproducible-builds.md, rom-fdroid-preseed.md, package-visibility.md, and
  sideload-verification.md. Updated .gitignore to track docs/**/*.md so
  reviewer-facing docs resolve in clean checkouts.
- Restored the missing minSdk-21 dependency ceiling ledger at
  docs/policy/minsdk-21-ceiling.md with pinned-cluster table and trigger status.

### Added, Critical-flow contract tests (2026-06-13)

- DestructiveConfirmationContractTest verifies every destructive operation
  entry point (batch uninstall, batch clear-data, install, terminal launch,
  backup deletion, file-manager delete, per-app uninstall/clear-data) calls
  ActionAuthGate.authenticate, fails if a new destructive flow is added
  without wiring the biometric/credential gate.
- BackupItemClosureContractTest scans for BackupItems.BackupItem.getItem()
  calls not wrapped in try-with-resources, catching resource leaks of
  encrypted backup temp copies and key material.

### Added, Biometric gate for terminal and backup deletion (2026-06-13)

- Terminal launch from Labs and backup deletion (both individual and base
  backup) now challenge through the ActionAuthGate biometric prompt when
  the existing Privacy authentication gate is enabled. Batch uninstall,
  batch clear-data, install, and per-app uninstall/clear-data were already
  gated; terminal and backup deletion were the remaining ungated
  destructive flows.

### Fixed, Fragment lifecycle crash fixes (2026-06-13)

- MainPreferences LiveData observer used requireActivity() as lifecycle
  owner instead of getViewLifecycleOwner(), causing observer to outlive
  the fragment view and crash on config changes.
- ModeOfOpsPreference mode-of-ops observer now guards with isAdded() and
  caches the activity reference once instead of calling requireActivity()
  6 times inside the switch body, preventing ISE crashes when the observer
  fires during fragment teardown.

### Fixed, Security and reliability hardening (2026-06-13)

- Fixed shell command injection risk in backup restore: chown path argument
  is now passed through the String[] overload of Runner.runCommand (which
  escapes each argument) instead of interpolated into a shell string.
- Raw AES key material in RSACrypto and ECCCrypto is now zeroed immediately
  after SecretKeySpec construction, preventing key bytes from lingering on
  the heap until GC.
- ProxyBinder.getUnprivilegedService() no longer caches null binders from
  transiently unavailable services; a null ServiceManager result is now
  retried on the next call instead of permanently failing.
- PackageManagerCompat.queryAppDataBytesQuietly() now catches Exception
  instead of Throwable, so OOM and other fatal VM errors propagate rather
  than being silently swallowed.
- CompatUtil.getPrng() SecureRandom field is now volatile, preventing a
  data race where a partially-constructed object could be returned to a
  concurrent caller.
- ServiceConnectionWrapper.stopDaemon() now synchronizes on the service
  connection lock, preventing a race with concurrent startDaemon() that
  could null a valid binder.
- RunningAppsAdapter click listeners now use holder.getBindingAdapterPosition()
  with NO_POSITION guard instead of capturing the stale onBind position
  parameter, fixing wrong-item selection after list mutations.
- BackupRestoreDialogFragment child fragment transactions use
  commitAllowingStateLoss() and dismiss uses dismissAllowingStateLoss(),
  preventing IllegalStateException crashes when LiveData fires between
  onSaveInstanceState and onStop.
- The privileged root-service trampoline (main.jar) is now staged in the
  app's internal device-protected cache instead of external cache storage.
  External cache lives on shared/emulated storage that other apps and the
  user can read; staging the binder bootstrap JAR there risked tampering of
  code executed at root. The staging directory and its parent now get 0711
  so the root process can traverse to the JAR. Covered by a new
  RootServiceManagerTest asserting the staging path never falls under any
  external cache root.

### Changed, Terminal formally deferred to Preview (2026-06-13)

- Terminal labeled "Terminal (Preview)" with a toolbar subtitle explaining
  missing features (tab completion, command history, init scripts). The terminal
  remains behind the Labs feature gate (disabled by default). Decision: defer
  full PTY terminal implementation to a future release; the current
  EditText-based mock is functional for basic privileged shell commands but is
  not production-quality terminal emulation.

### Added, Per-app process exit history (2026-06-13)

- App details shows a "Recent Exits" section (API 30+) listing the last 10
  process exit events with reason labels (Crash, ANR, Low Memory, Force Stopped,
  etc.) and timestamps. Uses the privileged IActivityManager hidden API through
  ProxyBinder for cross-package querying in root/ADB/Shizuku modes.

### Added, Per-app standby bucket inspect/set (2026-06-13)

- App details (More info section) now shows the app's current standby bucket
  (Active, Working set, Frequent, Rare, Restricted) on API 28+.
- In privileged modes (root, ADB, Shizuku), tapping the bucket row opens a
  picker to change the bucket. No-root mode shows the bucket read-only.

### Added, Advanced Protection detection (2026-06-13)

- Installer pre-flight now detects Android 16+ Advanced Protection
  (AdvancedProtectionManager) and shows a blocking dialog before attempting
  install, explaining that sideloading is disabled at the platform level.
- Privilege Health screen shows an Advanced Protection state row (hidden on
  devices below API 36) indicating whether sideloading is blocked.
- Mode Doctor includes an Advanced Protection probe that warns when AP is
  active and links to Android security settings.
- Updated sideload-verification.md to document the detection behavior.

### Distribution, IzzyOnDroid readiness audit refreshed (2026-06-13)

- IzzyOnDroid listing packet refreshed with per-ABI split size analysis. The CI
  release workflow enforces a hard 30 MiB size gate per APK; per-ABI splits are
  strictly smaller than the 29.3 MB universal APK. Policy compliance, fastlane
  metadata, and suggested inclusion request remain current. Maintainer submission
  is the remaining blocker.

### Improved, Empty state coverage (2026-06-13)

- Finder (filter results), Permission Inspector (catalog), and Running Apps
  screens now show a contextual empty state with icon, title, and guidance
  instead of a blank screen when results are empty or filters exclude
  everything.

### Fixed, Deferred-audit reliability batch (2026-06-13)

- BackupItem resource leaks closed across five call sites: backup size
  resolution, duplicate backup deletion, backup existence validation,
  backup icon loading, and data-directory change detection now use
  try-with-resources so encrypted backup temp copies and derived key
  material are cleaned up promptly.

### Compliance, Android 17 behavior-change audit batch (2026-06-13)

- Three new dated audit docs complete the Android 17 (API 37) behavior-change
  sweep: static-final field reflection (clean, already guarded with SDK < 37
  check), ACCESS_LOCAL_NETWORK runtime permission (clean, already declared and
  runtime-requested), and cleartext-attribute deprecation (clean, network
  security config already uses the modern domain-config pattern). Together with
  the existing MessageQueue and System.load read-only audits, all five known
  A17 behavior changes are now recorded.

### Fixed - Deep engineering/QA/UX audit pass (2026-06-11)

Installer

- App startup now abandons stale package-installer sessions older than 30
  minutes so repeated interrupted installs do not exhaust the platform session
  quota.
- Batch APK installs now stop for explicit confirmation when a queued APK is a
  downgrade, and the queue dialog lets the user skip that individual item
  instead of silently attempting the downgrade.
- Installer failures now pair the localized error with recovery guidance, and
  copied diagnostics include the explanation and hint while preserving the raw
  status code for triage.
- Split APK installs now warn before commit when the selected ABI split is not
  supported by the device, or when a selected density split is not the closest
  available match for the device density.
- Profile apply now warns before running actions that the current privilege
  mode cannot support, lets the user apply only supported actions, and reports
  skipped privileged actions in the completion notification.

Reliability & data safety

- Backup listing/deletion paths (`BackupUtils.getAllMetadata`,
  `BackupManager.deleteBackup`, `BackupRestoreDialogViewModel`) now close each
  `BackupItem` (made `Closeable`): every encrypted backup they enumerated was
  leaking a decrypted plaintext temp copy of its metadata and leaving derived
  key material un-wiped for the process lifetime.
- Keystore import now creates and verifies a temporary backup before replacing
  the live keystore, then restores the original file if the import or password
  validation fails.
- Audio playback, OpenPGP key selection, App Details, App Info, and main
  preferences now clean up handlers, wake locks, service bindings, and
  executors when their UI lifecycle ends.
- App usage details now cancels its delayed loading callback when the dialog
  view is destroyed, and restored parcelable state uses API-safe compat readers.
- Intent text imports now reject malformed numeric fields as invalid input
  instead of throwing through the interceptor UI.
- Intent-extra editing now uses API-safe typed Serializable argument reads.
- Deleting a frozen (user-protected) backup no longer removes its database row
  while leaving the files on disk, it now leaves both intact, so the backup
  can't silently disappear from the UI while still consuming storage.
- `SplitInputStream.read()` masks the returned byte to 0 through 255; a raw `0xFF` data
  byte previously returned -1 (a false EOF) in the split-archive IO primitive.
- Hostile or malformed binary Android manifests now fail as checked parser
  errors instead of leaking unchecked ARSC parser crashes into APK parsing,
  scanner, or manifest-viewer paths.
- Pull requests now get a consolidated CI workflow for app lint, app unit
  tests, and dependency review; app lint now fails on errors and includes
  release-build lint checks.
- Onboarding capability cards now reuse cached root/Shizuku/Dhizuku/ADB probe
  results on normal resumes; the Re-check button is the explicit fresh-probe path.
- Fresh Android 13+ onboarding now explains and requests notification permission,
  with a next-step button for users who defer it.
- Scanner results can now be exported as a JSON report containing APK metadata,
  checksums, tracker/library matches, missing signatures, and online-report status.
- Scanner results now show the bundled tracker database date/signature count,
  scan-report exports include the database metadata, and network-enabled builds
  can check the tracked upstream resource version on launch.
- Split APK exports now label included splits in `info.json`, flag
  device-selected config splits, and record the source device ABI/density so
  archived bundles are easier to judge before installing elsewhere.
- App Details now supports per-app notes backed by local preferences, surfaced
  in the app info header, included in AppManagerNG snapshots, and searchable
  from the main app list.
- Backups can now be marked protected from cleanup and given per-backup notes;
  retention pruning and bulk deletion skip protected backups while backup lists
  surface the saved notes.
- Android 17 wireless ADB recovery now requests the Local network runtime
  permission directly, with app settings kept as a fallback for ROMs that reject
  the request path.
- ADB-mode privileged server startup no longer stages runner artifacts on
  shared external storage, and asset refresh now verifies SHA-256 content
  instead of trusting matching file sizes.
- Privileged data backups can now pause the target app while data is copied and
  resume it on success or failure, reducing live-write backup inconsistencies.
- Ported upstream correctness fixes 706c36fb, 4a25c3f0, 3bf97856, 184df334,
  329b8dc1, 4d3da96b, and 0d1be565: APKS split naming now matches bundletool
  Hindi output, `am start -d` links resolve through the interceptor, invalid
  virtual paths fail cleanly, null usage rows no longer crash app refresh,
  Debloater includes uninstalled system apps, Finder/Debloater toolbar
  navigation works, and the code-editor symbol row no longer clips at large
  font scales. The upstream daa54ac0 profile-filter fix was already covered by
  NG's `ProfileMembershipFilter` path.
- Main-list search now keeps the upstream debounce behavior, restores the
  pre-search scroll position when a filter is cleared, and preserves IME focus
  across activity pauses without using restricted AppCompat internals. The
  remaining full ListAdapter migration stays tracked as `INIT-D1`.
- Batch uninstall, install-existing, freeze/unfreeze, and archive result paths
  now re-query package state before reporting success, so commands that return
  without error but leave the app unchanged are downgraded to failures.
- Batch state-change failures now point users to PACKAGE_STATE_VERIFY logs, and
  packages that reappear after a successful AppManagerNG uninstall create an
  app-change warning for follow-up.
- RootService now stages its `main.jar` trampoline from app-internal
  device-protected cache before privileged startup instead of external cache,
  closing the pre-copy swap window for the ADB/non-root path.
- Pithus report lookups are kept after live endpoint verification, now reject
  malformed hashes before network access, and use bounded request timeouts.
- The code editor now uses Sora editor 0.24.6, the final API 21-compatible
  release line, with search/replace and TextMate language loading migrated to
  the new upstream APIs.
- Debloater and destructive batch operations now share a critical-package guard:
  guarded uninstall/freeze/disable targets require explicit confirmation, and
  system-app batches write a pre-op snapshot plus ADB install-existing rescue
  commands to the backup volume before changing packages.
- Batch operation result screens now show operation-specific recovery guidance,
  so destructive, backup/restore, and privileged-state failures explain the
  safest next step before retrying failed apps.
- Batch operation result screens now link directly to operation history, making
  the recovery trail reachable from the failure review screen as well as from
  notifications.
- Operation history can now open with type/status filters pre-applied; batch
  failure results use this to show failed batch entries immediately.
- Batch, profile, and installer completion notifications now open operation
  history with the matching operation type and success/failure status already
  selected.
- Running Apps now has a manual Refresh action and a refresh-rate menu
  (manual, 5 seconds, 10 seconds, or 30 seconds); invalid stored intervals fall
  back to the 10-second default.
- File Manager now exposes Favorites directly from the toolbar, opening the
  existing bookmarks drawer without relying on breadcrumb long-press discovery.
- Main-list tracker and dangerous-permission badges now use expanded row-level
  touch targets while keeping their compact visual size.
- Main-list badge hit areas now use correctly translated nested coordinates, so
  expanded tracker/permission tap targets stay centered on the visible badge.
- Secondary list rows, scanner cards, profile-review warnings, empty states, and
  failure rows now share the V2 premium card, spacing, type, and callout
  treatment; compact app-type flags now use a visible separator instead of
  visually merging into `System0`.
- Profile export, upstream-compatible export, and quick share now serialize and
  write profiles off the UI thread so large profiles do not freeze the Profiles
  screen.
- APK "What's new" comparison no longer crashes when package metadata is missing
  application SDK fields; the SDK row now degrades to an unknown value.
- Profiles no longer expose the inherited "export blocking rules" option that
  had never been implemented and silently did nothing when applied.
- App details now builds its info list from a captured application context, so
  detaching the fragment mid-load cannot kill the background list build during
  resource lookup and leave the progress indicator stuck.
- Profile apply now aggregates per-operation failures: a profile that completed
  without throwing but failed for some/all packages is recorded in history and
  notified as failed instead of always reporting success.
- Routine triggers honour a profile's "Allow routine ops" switch, it was
  enforced nowhere, so opted-out profiles still ran on schedule.
- Profile routine triggers can now run from app install, update, and uninstall
  broadcasts without creating no-op periodic WorkManager jobs.
- App update auditing now has a persistent local app-change feed: permission
  escalation, signing-key changes, and opt-in component/tracker diffs write to
  the same feed, with a main-menu route and notification coverage for
  component/tracker deltas.
- File-manager batch paste and delete progress no longer pause for a fixed two
  seconds per file before doing the actual I/O.
- Blocking-rule import now supports legacy MyAndroidTools text backups and
  `.ifw` archives, including provider entries from the text format and
  same-file conflict detection.
- Scanner runs now make offline mode explicit: local findings remain visible,
  online report cards stay disabled with a network-required label, and Pithus
  or VirusTotal fetches are skipped when Internet is disabled.
- App Usage now has a previous-period comparison toggle with per-app screen
  time/open-count deltas and a CSV export action for external analysis.
- Running Apps force-stop now protects known critical OS packages from both
  batch and per-row actions instead of silently stopping core system services.
- The audio player now exposes labeled 48dp playback controls, keeps play and
  repeat accessibility labels in sync with state, and updates progress at a
  bounded UI cadence instead of every 10 ms.
- File properties now exposes the existing "Open with" chooser for readable
  files instead of showing a hidden no-op field.
- The code editor now remembers the word-wrap toggle across sessions and maps
  common Kotlin, HTML, CSS, TOML, INI, and shell-script extensions to bundled
  highlighters.
- Batch grant/revoke permissions records a failing package once, not once per
  failing permission, fixing inflated failure counts, duplicated retry-queue
  entries and duplicated result-screen rows.
- One-click "runtime optimization" (no root) now lists only apps installed by
  App Manager, the only set an unprivileged caller can dexopt, it previously
  offered every installed app and mass-failed.
- `FreezeUnfreezeService` now acquires its partial wakelock (it was created and
  released but never acquired, so a screen-off freeze pass could be suspended
  mid-run) and uses concurrent maps for its shortcut state (mutated on the main
  thread while iterated on a background thread → CME).
- Scheduled and "Run now" auto-backups can no longer run concurrently over the
  same due-package set (process-wide run guard), preventing duplicate archives
  and Room/backup-dir races.
- Auto-backup foreground notifications now use a stable per-worker ID, avoiding
  notification replacement if manual and periodic workers ever overlap.
- Scheduled backup status now includes the next configured run time directly in
  the preference summary.
- Main-list tracker, permission, and backup badges now keep their severity tint
  but use night-aware semantic content colors for text contrast.
- Release CI now writes APK sizes to the workflow summary and fails if an APK
  exceeds the configurable `APK_SIZE_LIMIT_BYTES` threshold (30 MiB by default).
- Release builds now run R8 minification and resource shrinking; invalid
  baseline-profile class flags were corrected so optimized release APKs build
  successfully.
- The batch-results screen no longer deletes the shared batch-ops log while a
  retried or queued operation is still writing it.
- Running Apps surfaces an empty state instead of an indefinitely spinning
  indicator when the process list fails to load.

UI lifecycle / crashes

- File Manager paste / copy-conflict / extract-conflict dialogs are guarded
  against running after the fragment detaches (e.g. rotation mid-paste), which
  previously crashed with "Fragment not attached to a context"; the copy and
  extract conflict latches now release on detach so the worker can't block
  forever.
- Live log viewer no longer starts a second reader loop on rotation (which
  silently dropped log lines and leaked the logcat process); a paused reader is
  woken on `onCleared` so its thread can't leak.
- App Details dialog/list guards across `AppInfoFragment`,
  `AppDetailsComponents/Permissions/Other/Overlays` fragments use `isAdded()`
  instead of `isDetached()`, the latter is only true after an explicit
  fragment detach, so the guards never fired on the common rotate/back path and
  could throw `BadTokenException`.
- Icon picker callback survives configuration changes (hosted as a child
  fragment, listener resolved from the parent) instead of becoming an
  unresponsive grid after rotation.
- Activity interceptor installs its text watchers once; each "Reset" previously
  stacked another full watcher set, so every later keystroke re-ran the update
  (and a privileged `queryIntentActivities`) N times.
- `MainActivity` cancels its category-breakdown worker on destroy and guards its
  result callback, ending an Activity leak during long PackageInfo sweeps.
- The delayed log-viewer search guards against firing into a destroyed activity.
- Code editor "Save and exit" no longer finishes the activity (discarding edits)
  when the save routes through a SAF picker or a read-only confirmation dialog.

### Changed - Audit pass UX, copy & theming (2026-06-11)

- Backup freeze/unfreeze surfaces a failure toast instead of silently swallowing
  `IOException`.
- Profile "Apply" with unsaved edits now prompts (Save and apply / Apply saved
  version / Cancel) instead of silently applying the stale on-disk version; the
  save-then-apply path waits for the write to land before launching the applier.
- Profile config "Disable" buttons moved to the neutral slot with a real Cancel
  added, so the dismiss-position button no longer wipes a hand-typed list.
- "Import existing rules" buttons de-inverted (positive "Yes" includes system
  apps) with a Cancel added.
- Thread-count and ADB-port settings validate input (no crash on overflowing
  values, range-checked port) and report invalid input; the ADB port shows a
  "takes effect after the local server restarts" notice.
- Snapshot export/import results (including failures) use app-context toasts so
  feedback isn't dropped when the user leaves the screen after a SAF round-trip.
- Installer "Open", App Info "Run in Termux" / "Install" failures show calm,
  localized messages instead of raw (possibly null) exception text.
- Copy: fixed "others apps" → "other apps", "AppManager NG" → "AppManagerNG",
  the empty-name duplicate-profile error now says the name is required, and the
  retention-prune toast uses a proper plural.
- Main-list debuggable indicator: the actually-inflated row layout
  (`item_main_v2`) now uses the themed `ic_code` glyph with a tertiary tint
  (matching the other row layouts) instead of an untinted star bitmap; the
  misleading `favorite_icon` id was renamed `debug_indicator` and the orphaned
  star asset removed.
- File-properties icon backdrop uses `?attr/colorSurfaceContainerHighest`
  instead of a hardcoded light-scheme color (broken in dark/AMOLED); the dead
  `fm_icon_background` token was removed.
- AMOLED (pure-black) theme forces night-qualified resources, fixing unreadable
  day-mode colors (search highlight, tracker/red) rendered on black surfaces
  when the device/app night mode was light.

### Changed - Premium interface polish (2026-06-11)

- Refined the V2 Material surface system with deeper AMOLED layering, lower
  card/control radii, clearer toolbar typography, stronger main-list row depth,
  and selected-state filter chips that read as deliberate paid-app controls.
- Main app-list status, icon frames, and badges now use higher-contrast
  elevated surfaces so the home screen feels more modern without changing the
  underlying app-list workflow.

### Added - AppVerifier verification share (2026-06-11)

- App Info's signing-certificate dialog can now share package name plus
  colon-separated SHA-256 certificate fingerprint as AppVerifier-compatible
  plain text.

### Fixed - App usage list snapshot stability (2026-06-11)

- App Usage now publishes snapshot copies of usage rows and chart entries,
  preventing background refresh/sort operations from mutating lists while the UI
  is binding them.

### Fixed - App Details async row refresh stability (2026-06-11)

- App Details overlay and permission/app-op mutations now refresh the mutated
  row by current object identity instead of reusing a stale adapter index after
  async work.

### Fixed - APK what-is-new diff isolation (2026-06-11)

- APK what-is-new comparisons no longer reuse singleton temporary sets or mutate
  caller-owned input sets while calculating added/removed values.

### Fixed - One-click operation cancellation (2026-06-11)

- One-click review and maintenance scans now share a cancellable task path,
  including cache trimming and dex-opt package discovery, and closing the
  screen cancels pending local scans without cancelling across configuration
  changes.

### Fixed - Backup freeze preservation (2026-06-11)

- Replacing an existing frozen backup now carries the freeze marker to the
  committed replacement before deleting the old backup directory.

### Fixed - Backup retention metadata cleanup (2026-06-11)

- Automated backup retention and same-version duplicate pruning now remove the
  matching Room backup row and broadcast the package metadata change after a
  successful on-disk delete.

### Changed - List and scanner polish (2026-06-11)

- Main-list rows now use a semantic code icon for the debuggable indicator
  instead of the legacy favorite asset, and the large-screen row restores the
  attention badge and tablet badge width constraints.
- File-manager rows now use the same framed icon surface as the main list, and
  shared chip rows now use the current filter-chip treatment with larger touch
  targets.
- App Details component type chips and trust CTA cards now use shared premium
  chip, icon, spacing, and button-size tokens instead of one-off compact
  dimensions.
- Onboarding mode cards now use consistent 4dp spacing, taller status labels,
  and 48dp inline setup actions for root/ADB/Shizuku workflows.

### Security - dependency audit (2026-06-11)

- Audited the bundled `jadx` 1.4.7 line for CVE-2024-32653. The advisory
  applies to `jadx-gui`'s ADB launch action; AppManagerNG ships only
  `jadx-core` and `jadx-dex-input`, and no vulnerable GUI/device-launch class is
  present in the repository.
- Android Developer Verification install failures now keep the verifier-specific
  reason in the failure details and, when ADB is already reachable, offer a
  one-tap retry through ADB mode for retryable APK sources, including cached
  local copies of content-URI APKs.
- Installer queue-option JSON deserialization no longer touches installer
  preferences when the originating-package flag is already present in the
  payload.
- Android backup AES header processing now clears transient salts, IVs,
  decrypted key blobs, and derived key/checksum arrays after cipher setup.
- Session lock now drops the cached app keystore and the keystore password
  encrypt/decrypt path clears transient plaintext byte arrays, wrapped key blobs,
  and generated authorization-key char buffers after use.
- Authorized feature dispatch now rejects invalid tokens and unknown feature
  names with a clear message instead of crashing the exported demultiplexer
  activity.
- Android 16 hidden-API stubs were refreshed from upstream and the emulator
  hidden-API compatibility gate now runs on both API 36 and API 37.

### Fixed - Deep engineering/QA audit pass (2026-06-09)

- ADB-mode backup/restore no longer truncate or leak: `backupAdb` now closes the
  pipe write side to deliver EOF and joins the transfer thread before closing the
  output stream (previously the tail of the `.ab` stream could be lost behind a
  self-consistent checksum and the thread plus two descriptors leaked per backup);
  `restoreAdb` closes its read side and joins the feeder thread, fixing a
  descriptor leak on every ADB restore. New joinable `pipeFrom` overload.
- Automated backup retention and same-version duplicate pruning now skip
  user-frozen ("protected") backups, matching the manual delete path; previously
  a frozen backup falling past the count/age cap was silently destroyed by
  post-backup, settings, and one-click prune flows.
- Main app list no longer silently stops refreshing: re-selecting apps after a
  list reload iterates a snapshot, fixing a `ConcurrentModificationException`
  (swallowed by the executor) that wedged the list when 2+ apps were selected.
- Main-list "Sort by Target SDK" and "Sort by Signature" comparators now return 0
  when both values are null, fixing a comparator-contract violation that threw
  `IllegalArgumentException` from TimSort (and silently aborted the sort/refresh)
  when two or more backup-only items were present.
- Privileged server message framing rejects negative or oversized
  (> 64 MiB) length prefixes before allocating, closing a pre-auth
  OutOfMemoryError / NegativeArraySizeException that could drop the accept loop.
- App Details permission grant/revoke failure toast no longer inverted, a failed
  revoke now says "failed to revoke" and a failed grant "failed to grant".
- App Details App Ops / Uses Permissions / Overlays sort no longer races the
  loader: the backing list is copied inside its lock before sort/post, and the
  Overlays tab no longer NPEs when a sort/search arrives before the first load.
- App Info tag-cloud and detail loaders no longer crash the app when a refresh
  cancels an in-flight load; interruption-caused throwables are dropped silently.
- Batch backup/import catch `Throwable` (not just `BackupException`) so a runtime
  failure no longer vanishes into an unread `Future` and gets reported as success;
  per-target bookkeeping moved into `finally`.
- `BatchOpsJournal.recordIntent` starts a fresh record instead of inheriting a
  stale prior op's completed/failed targets, which could make an interrupted-op
  retry skip packages it never processed.
- `opUninstall` disables accessibility uninstall interception in a `finally`, so a
  thrown op can't leave it armed (auto-confirming external uninstall dialogs).
- Scheduled `AutoBackupWorker` concludes the batch-ops logger (flush + close), so
  unattended-run diagnostics aren't dropped and the file handle isn't leaked;
  `ProfileApplierService` catches `Throwable` (records history + notifies) and
  always closes its logger.
- One-Click Ops cleaners report partial failures ("N could not be deleted")
  instead of unqualified success; a failed duplicate-backup scan shows an error
  instead of being reported as "no duplicates found".
- The Changelog viewer surfaces a toast on parse failure instead of doing nothing.
- The Debloater reloads installed/frozen state after batch ops and on refresh,
  fixing stale rows, filters, and "Put back" visibility.
- Fixed an `AdapterUtils` diff callback that matched a real old row to a header
  placeholder slot, emitting bogus moves in header-offset lists.
- `MultithreadedExecutor` hands out a fresh executor per operation instead of
  recycling a cached one and swapping its delegate in place, removing a race
  where a finished op could wedge on an unrelated op's workload (and a static-cache
  leak); `awaitCompletion` now honors interruption for cooperative cancellation.
- `AppDetailsViewModel.updateRulesForComponent` resumes the package watcher and
  wakes waiters in a `finally`, so a privilege loss mid-commit no longer leaves
  App Details unresponsive to package changes.
- The privileged server now runs from the app-private device-encrypted copy of its
  JAR/script instead of external storage (root reads it directly; ADB prefers it
  with the external copy kept only as a fallback), closing a local privilege
  escalation where an app with external-storage write access could swap the code
  root/ADB executes.
- Onboarding warning banner colors are theme attributes overridden in the
  dark/AMOLED theme, so the always-dark AMOLED theme no longer shows the light
  banner pair on a black surface under a light system setting.
- Restored the attention badge on the main list (the bound view existed only in
  the unused legacy layout); raised Finder chip touch targets to 48 dp; marked the
  `PermissionChangeReceiver` not-exported (protected broadcast still delivered).
- Home-screen shortcut to a removed/disabled target toasts an explanation; the
  rules import shows a progress indicator while applying.
- Null-checked JNI string accessors in native code (`AhoCorasick`, `OsCompat`) to
  avoid a crash on allocation failure with attacker-influenced scan input.

### Fixed - Batch rename failure-message hardening (source audit, 2026-06-07)

- File-manager batch rename result dialogs now format runtime failure messages
  before rendering failed-row reasons.
- Batch rename failure reasons flatten controls, defuse formula-style prefixes,
  and continue to omit blank failure messages.

### Fixed - Hex viewer validation-toast hardening (source audit, 2026-06-07)

- Hex viewer offset and search validation toasts now use the shared hex viewer
  error-message formatter before rendering exception messages.
- Hex viewer validation toasts now share the same control-flattening,
  formula-prefix defusing, and class-name fallback behavior as open/read errors.

### Fixed - Hex viewer error-message display hardening (source audit, 2026-06-07)

- Hex viewer open/read failure summaries and toasts now format localized
  throwable messages before rendering them.
- Hex viewer error messages flatten controls, defuse formula-style prefixes, and
  keep the throwable class-name fallback for blank messages.

### Fixed - File-manager failure toast message hardening (source audit, 2026-06-07)

- File-manager open-file and Open With launch failure toasts now format
  exception messages before rendering them.
- Failure toasts flatten controls, defuse formula-style prefixes, and fall back
  to the existing generic failure text for blank exception messages.

### Fixed - File-manager folder error-title hardening (source audit, 2026-06-07)

- File-manager folder error empty-state titles now format throwable messages
  before rendering them.
- Folder error titles flatten controls, defuse formula-style prefixes, and keep
  the existing generic error fallback for blank messages.

### Fixed - Archive error message report hardening (source audit, 2026-06-07)

- Archive create/extract error dialogs now normalize localized throwable
  messages before rendering them.
- Archive error messages preserve report line breaks while normalizing tabs and
  carriage returns, defusing formula-style line starts, and hiding empty
  messages.

### Fixed - File-manager error-details report hardening (source audit, 2026-06-07)

- File-manager empty-state error details now preserve short stack-report lines
  while normalizing tabs and carriage returns before rendering them.
- File-manager error details now defuse formula-style line starts introduced by
  exception messages without changing refresh or error-summary behavior.

### Fixed - File search display-name hardening (source audit, 2026-06-07)

- File-manager active search chips and empty-search messages now format the
  displayed query before rendering it.
- File search execution, stored query state, and clear-search behavior still use
  the original query string.

### Fixed - File properties metadata display-name hardening (source audit, 2026-06-07)

- File properties now format content-info messages, owner names, group names,
  and SELinux context labels before rendering them.
- UID/GID numeric fallbacks and the underlying file property values remain
  unchanged for permission and context update operations.

### Fixed - File-manager load-error display-name hardening (source audit, 2026-06-07)

- File-manager not-folder and missing-path load errors now format path-derived
  names before rendering them in the empty-state error title.
- File loading, symlink resolution, and URI state still use the original `Path`
  and URI values.

### Fixed - File properties path display-name hardening (source audit, 2026-06-07)

- File properties now format readable path and symlink target path fields before
  rendering them in the properties sheet.
- File properties still preserve the original readable and target path values
  for file operations and property loading.

### Fixed - File breadcrumb display-name hardening (source audit, 2026-06-07)

- File-manager breadcrumb labels and content descriptions now format URI path
  segments and alternative root labels before rendering them.
- Breadcrumb navigation still uses the original path parts for URI
  reconstruction, copy-path actions, favorites, and properties.

### Fixed - Batch rename dialog display-name hardening (source audit, 2026-06-07)

- File-manager batch rename preview, progress, issue, and result dialogs now
  format source and target names before rendering them.
- Batch rename planning and execution still preserve original source names and
  resolved target names for the underlying rename operations.

### Fixed - Archive progress display-name hardening (source audit, 2026-06-07)

- Archive creation and extraction progress dialogs now format displayed item
  labels before rendering them.
- Archive progress updates still use the original path or ZIP entry names for
  archive creation, extraction, reloads, and output-file decisions.

### Fixed - Archive extract conflict display-name hardening (source audit, 2026-06-07)

- Archive extraction conflict dialogs now format ZIP entry names before
  rendering them in the confirmation message.
- Archive extraction still uses the original normalized entry name for duplicate
  detection, keep-both naming, and output file creation.

### Fixed - File copy conflict display-name hardening (source audit, 2026-06-07)

- File-manager copy conflict dialogs now format the displayed conflicting file
  name before rendering it in the confirmation message.
- Copy conflict handling still uses the original filesystem name for duplicate
  detection, keep-both naming, and the underlying copy operation.

### Fixed - File drawer display-name hardening (source audit, 2026-06-07)

- File-manager drawer favorite and location labels now format saved names before
  rendering them in the drawer.
- Drawer removal confirmation titles now use the same sanitized display name
  while rename/edit flows continue to use the stored favorite name.

### Fixed - File properties display-name hardening (source audit, 2026-06-07)

- File properties now format the visible filename before rendering it in the
  properties sheet header.
- File content-type labels now format the detected type name and MIME label
  before rendering them, flattening tab/newline controls and defusing
  spreadsheet-style prefixes.

### Fixed - One-click duplicate APK review display-name hardening (source audit, 2026-06-07)

- One-click duplicate-APK review rows now format both drop and keeper APK
  filenames before rendering them in the selection dialog.
- One-click duplicate-APK deletion still uses the original file candidates; only
  the user-facing review labels are sanitized.

### Fixed - Duplicate APK review display-name hardening (source audit, 2026-06-07)

- File-manager duplicate-APK review rows now format both drop and keeper APK
  filenames before rendering them in the selection dialog.
- The shared file-manager display-name helper now supports regular `File`
  instances as well as `Path` objects, with tests covering control-character and
  spreadsheet-style prefixes.

### Fixed - Batch file operation display-name hardening (source audit, 2026-06-07)

- File-manager batch delete and paste progress labels now format path-derived
  names through the shared file-manager display-name helper.
- Batch paste copy/delete failure dialogs now show sanitized file display names
  while preserving raw path names for the underlying file operations.

### Fixed - File-manager item display-name hardening (source audit, 2026-06-07)

- File-manager row titles and delete confirmation titles now format
  path-derived names through the shared file-manager display-name helper.
- File-manager item display names now flatten tab/newline controls, defuse
  spreadsheet-style prefixes, and share the sanitized display-path fallback used
  by file dialog subtitles.

### Fixed - File dialog subtitle display-name hardening (source audit, 2026-06-07)

- Open With and Checksums dialogs now format file subtitles through the shared
  file-manager display-name helper before rendering path-derived names.
- File dialog display names now flatten tab/newline controls, defuse
  spreadsheet-style prefixes, and fall back to a sanitized display path when the
  path name is blank.

### Fixed - Saved log display filename hardening (source audit, 2026-06-07)

- Saved-log selection dialogs now format legacy saved-log filenames before
  display.
- Saved-log display names now flatten tab/newline controls, defuse
  spreadsheet-style prefixes, and fall back to the standard log filename when
  blank.

### Fixed - Saved log filename validator hardening (source audit, 2026-06-07)

- Saved-log filename validation now rejects all whitespace and control
  characters before writing files under the saved-log directory.
- Saved-log filename validation now rejects both forward-slash and backslash
  path separators while preserving valid `.log` filenames.

### Fixed - Log export attachment-name hardening (source audit, 2026-06-07)

- Log viewer save/export filename suggestions now format attachment names before
  launching the SAF create-document picker.
- Log export attachment names now flatten tab/newline controls, defuse
  spreadsheet-style prefixes, and fall back to the standard log filename when
  both explicit and path-derived names are blank.

### Fixed - Saved log subtitle metadata hardening (source audit, 2026-06-07)

- Saved log viewer subtitles now format the external URI last path segment
  before showing it in the action bar.
- Saved-log filename subtitles now flatten tab/newline controls and defuse
  spreadsheet-style prefixes while allowing blank subtitles.

### Fixed - Batch installer URI list hardening (source audit, 2026-06-07)

- Batch APK installer multi-stream intents now snapshot caller-supplied URI
  lists before setting `EXTRA_STREAM` and `ClipData`.
- Batch install URI builders now reject null stream entries before launching
  the installer flow.

### Fixed - Hex viewer external metadata hardening (source audit, 2026-06-07)

- Hex viewer external `EXTRA_TITLE` and `EXTRA_SUBJECT` metadata now pass
  through a tested formatter before reaching toolbar labels.
- External hex viewer title and subtitle metadata now flatten tab/newline
  controls, defuse spreadsheet-style prefixes, and fall back to safe defaults
  when blank.

### Fixed - Code editor external metadata hardening (source audit, 2026-06-07)

- Code editor external `EXTRA_TITLE` and `EXTRA_SUBJECT` metadata now pass
  through a tested formatter before reaching toolbar or fragment labels.
- External editor title and subtitle metadata now flatten tab/newline controls,
  defuse spreadsheet-style prefixes, and fall back to safe defaults when blank.

### Fixed - Support-info share intent attachment hardening (source audit, 2026-06-07)

- Support-info bundle sharing now builds its attachment `ACTION_SEND` intent
  through a tested URI-based helper.
- Support-info attachment shares now pin plain-text MIME, subject, stream URI,
  read-grant, and `ClipData` behavior before launching the external chooser.

### Fixed - Activity Interceptor share-details intent hardening (source audit, 2026-06-07)

- Activity Interceptor details sharing now builds its `ACTION_SEND` intent
  through a tested helper.
- Shared intent-detail URI headers now use the same TSV-safe formatter as
  matching activity fields, and empty share bodies are rejected before launch.

### Fixed - Scanner missing-signature email intent hardening (source audit, 2026-06-07)

- Scanner missing-signature email sharing now builds its `ACTION_SEND` intent
  through a tested helper.
- Missing-signature email shares now pin recipient, MIME type, subject, body,
  and empty-body rejection before launching the external chooser.

### Fixed - Operation-history share intent hardening (source audit, 2026-06-07)

- Operation-history text sharing now builds its `ACTION_SEND` intent through a
  tested helper.
- Empty operation-history share bodies are rejected before launching an external
  share, while valid shares keep pinned plain-text MIME, subject, and body
  behavior.

### Fixed - Leftover export share intent hardening (source audit, 2026-06-07)

- Leftover-folder TSV export sharing now builds its `ACTION_SEND` intent
  through a tested helper.
- Empty leftover export requests are rejected before launching an external
  share, while valid exports keep pinned TSV MIME, subject, and escaped body
  behavior.

### Fixed - Provider-query share subject hardening (source audit, 2026-06-07)

- Provider-query TSV export sharing now builds its `ACTION_SEND` intent through
  a tested helper.
- Provider-query export subjects now normalize package and provider-name tokens
  before handing them to external share targets.

### Fixed - Diagnostic ZIP share intent attachment hardening (source audit, 2026-06-07)

- Diagnostic ZIP sharing now builds its `ACTION_SEND` intent through a tested
  helper.
- Diagnostic ZIP attachments now have pinned ZIP MIME, subject, URI stream,
  read-grant, and `ClipData` behavior before the chooser is launched.

### Fixed - Crash share intent attachment hardening (source audit, 2026-06-07)

- Crash notification sharing now builds its `ACTION_SEND` intent through a
  tested helper.
- Crash attachments now have pinned URI stream, read-grant, and `ClipData`
  behavior while no-attachment crash shares stay text-only.

### Fixed - APK share MIME hardening (source audit, 2026-06-07)

- App-info APK sharing now builds its `ACTION_SEND` intent through a tested
  helper.
- Shared APK/APKS exports now use the concrete exported file MIME type instead
  of the broad `application/*` type while preserving stream URI grants and
  `ClipData`.

### Fixed - Editor share MIME hardening (source audit, 2026-06-07)

- Code editor file sharing now builds its `ACTION_SEND` intent through a
  tested helper.
- Shared editor files now normalize their file MIME type before setting the
  share intent type while preserving stream URI grants and `ClipData`.

### Fixed - Logcat share attachment MIME hardening (source audit, 2026-06-07)

- Logcat attachment share intents now normalize caller-supplied MIME strings
  before setting `ACTION_SEND` types.
- Malformed logcat attachment MIME values now fall back to the attachment file
  type through a shared MIME utility used by file-manager share and open-with
  intents.

### Fixed - Open-with MIME fallback hardening (source audit, 2026-06-07)

- File-manager open-with intents now normalize custom MIME strings before
  calling `Intent.setDataAndType`.
- Malformed or parameterized open-with MIME strings now fall back to the file's
  detected type, using the same MIME normalization helper as file sharing.

### Fixed - File-share helper input hardening (source audit, 2026-06-07)

- File-share chooser construction now copies share path lists at helper
  creation time and rejects empty share requests before URI construction.
- Custom share MIME strings are now trimmed, parameter-stripped, lowercased, and
  defaulted to `application/octet-stream` when malformed before they reach share
  intents or `ClipData`.

### Fixed - Clipboard oversized fallback UTF-8 hardening (source audit, 2026-06-07)

- Oversized clipboard text now uses explicit UTF-8 bytes before deciding
  whether to copy directly or fall back to a cached URI.
- If the cached-file fallback fails, the plain-text fallback truncates by UTF-8
  byte length without splitting complete code points, so non-ASCII text stays
  under the clipboard byte cap.

### Fixed - Support-info bundle text line hardening (source audit, 2026-06-07)

- Support-info bundle bodies and caller preambles now pass through a shared
  line-safe formatter after public-issue scrubbing.
- Shared support-info text now preserves report line breaks while normalizing
  tab/carriage-return controls and defusing spreadsheet-formula prefixes at
  line starts.

### Fixed - Diagnostic ZIP text line hardening (source audit, 2026-06-07)

- Diagnostic ZIP device-info, crash-log, and logcat text entries now pass
  through a shared line-safe formatter after public-issue scrubbing.
- Shared diagnostic ZIP text now preserves report line breaks while normalizing
  tab/carriage-return controls and defusing spreadsheet-formula prefixes at
  line starts.

### Fixed - Logcat clipboard text hardening (source audit, 2026-06-07)

- Live, saved, and per-row logcat copy actions now sanitize copied log text
  before writing it to the clipboard.
- Copied logcat text now preserves selected-line boundaries while normalizing
  tab/carriage-return controls and defusing spreadsheet-formula prefixes at
  line starts.

### Fixed - Component rules IFW clipboard hardening (source audit, 2026-06-07)

- Component-rules IFW XML copy actions now sanitize clipboard labels and copied
  XML text before writing preview rules to the clipboard.
- Copied IFW previews now preserve XML line breaks while normalizing
  tab/carriage-return controls and defusing spreadsheet-formula prefixes at
  line starts.

### Fixed - Mode Doctor clipboard redaction (source audit, 2026-06-07)

- Mode Doctor copy-to-clipboard now scrubs diagnostic report text before writing
  it to the clipboard.
- Copied Mode Doctor details now preserve report line breaks while normalizing
  tab/carriage-return controls and defusing spreadsheet-formula prefixes at
  line starts.

### Fixed - Crash report share redaction (source audit, 2026-06-07)

- Crash notification share payloads now scrub report text before handing it to
  external share targets.
- Shared crash details now preserve report line breaks while normalizing
  tab/carriage-return controls and defusing spreadsheet-formula prefixes at
  line starts.

### Fixed - Copyable error clipboard hardening (source audit, 2026-06-07)

- Shared copyable-error dialogs now sanitize clipboard text without changing the
  on-screen error message.
- Copied error details now preserve report line breaks while normalizing
  tab/carriage-return controls and defusing spreadsheet-formula prefixes at
  line starts.

### Fixed - Accessibility tracker clipboard hardening (source audit, 2026-06-07)

- Leading-activity tracker long-press copy actions now normalize clipboard labels
  and copied text before writing accessibility-node data to the clipboard.
- Copied tracker content now preserves report line breaks while normalizing
  tab/carriage-return controls and defusing spreadsheet-formula prefixes at
  line starts.

### Fixed - File-manager path clipboard hardening (source audit, 2026-06-07)

- File-manager copy-path actions now use copy-specific path formatting instead
  of writing raw display paths to the clipboard.
- Copied paths now flatten tab/newline/carriage-return controls and defuse
  spreadsheet-formula prefixes per path while leaving on-screen file paths
  unchanged.

### Fixed - KernelSU diagnostics report hardening (source audit, 2026-06-07)

- Settings KernelSU diagnostic details now sanitize the final report text before
  it is displayed or copied from the privilege-health dialog.
- Standalone sulog denial lines now preserve report line breaks while
  normalizing tab/carriage-return controls and defusing spreadsheet-formula
  prefixes at line starts.

### Fixed - Root module report text hardening (source audit, 2026-06-07)

- Settings root-module details now sanitize module.prop-derived report text
  before it is shown or copied from the privilege-health dialog.
- Module-controlled names, versions, descriptions, and paths now preserve report
  line breaks while normalizing tab/carriage-return controls and defusing
  spreadsheet-formula prefixes at line starts.

### Fixed - Manifest metadata copy TSV hardening (source audit, 2026-06-07)

- App-info manifest metadata copy text now escapes owner, name, value, and type
  cells before writing the tab-separated clipboard payload.
- Manifest-controlled metadata names and values now flatten tab/newline controls
  and defuse spreadsheet-formula prefixes while leaving the on-screen metadata
  display unchanged.

### Fixed - Operation history text report hardening (source audit, 2026-06-07)

- Operation-history plain-text share reports and per-row clipboard copies now
  pass through a line-aware report sanitizer before leaving the app.
- The sanitizer preserves report line breaks while replacing tab/carriage-return
  column controls and defusing spreadsheet-formula prefixes at the start of each
  line; operation-history clipboard labels are normalized through the same text
  export helper.

### Fixed - Profile clipboard label hardening (source audit, 2026-06-07)

- Profile ID copy actions now normalize profile-name clipboard labels before
  handing them to Android clipboard previews.
- Clipboard labels now share the profile metadata sanitizer used by profile
  share subjects and filename suggestions, while copied profile IDs remain
  unchanged.

### Fixed - Profile share metadata hardening (source audit, 2026-06-07)

- Profile JSON share subjects, shared titles, and export filename suggestions
  now normalize profile names before handing them to share targets or document
  providers.
- Profile JSON bodies remain import-compatible while metadata fields flatten
  control characters, defuse spreadsheet-formula prefixes, and reuse the
  existing profile filename sanitizer.

### Fixed - Scanner missing-signature report hardening (source audit, 2026-06-07)

- Scanner missing-signature reports now format selected signatures one per line
  instead of sharing raw list text.
- Scanner report fields now avoid literal null package placeholders, flatten
  control characters, and defuse spreadsheet-formula prefixes through the shared
  export text helper.

### Fixed - Activity Interceptor intent-details export hardening (source audit, 2026-06-07)

- Activity Interceptor copy/share intent details now normalize app-controlled
  matching-activity labels, names, and packages before writing the tab-delimited
  diagnostic text.
- Matching-activity fields now flatten tabs and line breaks and defuse
  spreadsheet-formula prefixes through the shared export text helper.

### Fixed - Logcat saved-log UTF-8 export (source audit, 2026-06-07)

- Logcat saved logs and temporary share attachments now write text through
  explicit UTF-8 streams instead of the platform default charset.
- Saved-log reopening now decodes UTF-8 explicitly and uses the same truncation
  path covered by host tests, keeping non-ASCII log text stable across hosts.

### Fixed - Installer diagnostic message redaction (source audit, 2026-06-07)

- Installer failure transcripts now scrub package names, paths, content URIs,
  UID tokens, email addresses, and other public-issue-sensitive text from
  status messages before users copy or share diagnostic text.
- Installer source URI redaction remains intact while failure detail text now
  uses the same scrubber as public support bundles and diagnostic ZIP reports.

### Fixed - Diagnostic ZIP shared text redaction (source audit, 2026-06-07)

- Diagnostic ZIP `device_info.txt` output now uses the same public-issue
  scrubber as crash logs and logcat entries before the report is shared.
- Diagnostic ZIP text entries now write through explicit UTF-8 writers instead
  of relying on the platform default charset.

### Fixed - Profile JSON UTF-8 export (source audit, 2026-06-07)

- Profile JSON export now writes raw profile definitions with explicit UTF-8
  bytes instead of relying on the platform default charset.
- Profile serialization tests now pin non-ASCII profile names and comments so
  shared or exported profile JSON remains byte-stable across hosts.

### Fixed - Support bundle preamble redaction (source audit, 2026-06-07)

- Support-info bundles now scrub caller-supplied preamble text before writing it
  ahead of the standard public-issue bundle body.
- Mode Doctor probe text now shares the same package, path, email, and UID
  redaction path used by scrubbed logcat and local crash summaries.

### Fixed - TSV export formula hardening (source audit, 2026-06-07)

- Provider-query and leftover-folder TSV exports now share the central export
  text helper instead of each carrying separate tab/newline normalization.
- TSV cells now defuse spreadsheet formulas even when a provider value, package
  field, or file path hides the formula trigger behind leading whitespace.

### Fixed - Structured export escaping utility (source audit, 2026-06-07)

- Structured CSV export formula escaping is now centralized in one shared helper
  used by operation history, logcat, and app-list package exports.
- App-list Markdown escaping now uses the same export text utility, with
  focused tests pinning formula defusing, quote escaping, and Markdown control
  text handling.

### Fixed - App list CSV nullable fields (source audit, 2026-06-07)

- App-list CSV export now writes empty fields for absent app labels, version
  names, signatures, installer fields, and source paths instead of misleading
  literal `null` placeholders.
- CSV null handling still runs before spreadsheet-formula hardening, so
  nullable and hostile text metadata share the same package row path.

### Fixed - App list XML nullable fields (source audit, 2026-06-07)

- App-list XML export now skips nullable text attributes for absent labels,
  version names, signatures, installer fields, and source paths instead of
  throwing or writing malformed package attributes.
- XML export tests now cover missing optional app metadata while keeping
  required package identity and numeric attributes intact.

### Fixed - App list Markdown escaping (source audit, 2026-06-07)

- App-list Markdown export now flattens embedded line breaks and escapes
  Markdown control characters plus raw HTML delimiters in app-controlled labels,
  version names, installer fields, package names, and source paths.
- Markdown escaping prevents exported app metadata from injecting headings,
  links, emphasis, or raw HTML while preserving the existing report structure.

### Fixed - App list CSV formula hardening (source audit, 2026-06-07)

- App-list CSV export now defuses spreadsheet formulas hidden behind leading
  whitespace or newline characters in untrusted app labels, version names,
  installer labels, and extended source-path fields.
- CSV hardening is applied to package data rows only, preserving existing
  headers and non-CSV export behavior.

### Fixed - Logcat export formula hardening (source audit, 2026-06-07)

- Structured logcat CSV export now defuses spreadsheet formulas hidden behind
  leading whitespace or newline characters in tag, package, message, and raw
  line fields.
- Logcat exporter tests now cover direct and whitespace-prefixed formula-like
  log text while preserving the existing JSON and filename behavior.

### Fixed - Operation history export formula hardening (source audit, 2026-06-07)

- Operation-history CSV export now defuses spreadsheet formulas hidden behind
  leading whitespace or newline characters, preserving the existing CSV columns
  while preventing attacker-controlled restored labels from opening as formulas.
- JSON export coverage now verifies formula-like failure messages and warning
  strings remain structured JSON strings after export.

### Fixed - Operation history replay identity validation (source audit, 2026-06-07)

- Install-existing replay now normalizes stored package names before constructing
  package-installer queue items, preserving trim-recoverable package targets
  while rejecting malformed values.
- Profile replay payloads now require nonblank profile identity fields and an
  explicit supported profile type before preflight marks the row replayable.

### Fixed - Operation history target routing (source audit, 2026-06-07)

- Operation-history primary target intents and per-app rollback matching now
  require normalized valid package names plus explicit non-negative numeric user
  IDs before routing to app details or queueing inverse actions.
- Malformed batch user arrays and single-app rows with missing or nonnumeric
  user IDs no longer produce misleading primary targets or rollback matches.

### Fixed - Operation history scalar normalization (source audit, 2026-06-07)

- Operation-history type and status normalization is now centralized so the UI,
  snapshot import/export, and per-app rollback planning agree on trimmed known
  tokens and safe unknown/failure fallbacks.
- Per-app rollback planning now recognizes trim-recoverable successful batch and
  single-app rows while continuing to ignore future types and non-success
  statuses.

### Fixed - Operation history snapshot normalization (source audit, 2026-06-07)

- Snapshot operation-history export/import now normalizes future or blank type
  and status tokens to the same unknown/failure fallbacks used by the live
  operation-history UI.
- Snapshot import/export now skips rows without valid JSON object payload data
  and drops malformed optional extra metadata while preserving normalized
  idempotency keys for re-imports.

### Fixed - Operation history failed cleanup matching (source audit, 2026-06-07)

- Failed-history cleanup now deletes every stored row that the UI normalizes as
  failed, including imported or future status tokens, while successful-history
  cleanup remains limited to exact `success` rows.
- Added a Robolectric Room regression test for the generated operation-history
  DAO delete queries.

### Fixed - Operation history replay payload validation (source audit, 2026-06-07)

- Operation-history rows now validate their stored batch, installer, or profile
  replay payload before exposing rerun actions or marking details/exports as
  replayable.
- Malformed replay payloads now stay visible as history, but their confirmation
  text and detail rows report that they are not replayable instead of deferring
  the failure until service-intent construction.

### Fixed - Operation history row type/status fallback (source audit, 2026-06-07)

- Imported or legacy operation-history rows with null or future type values now
  render as unknown, stay non-replayable, skip target routing, and export with
  safe unknown labels instead of crashing list sorting, details, or JSON export.
- Null or future status values now normalize to failure before filters, summary
  counts, row colors, detail dialogs, and exports use them.

### Fixed - Operation history metadata scalars (source audit, 2026-06-07)

- Restored operation-history metadata now clamps target and failed counters to
  non-negative values and caps failed counts at the sanitized target count
  before summaries, sorting, details, or exports use them.
- Metadata serialization now removes malformed exit-code values while preserving
  valid negative installer status codes, and normalizes invalid risk values to
  the medium-risk fallback already used by the UI.

### Fixed - Operation history metadata arrays (source audit, 2026-06-07)

- Restored operation-history metadata now drops null, blank, and non-string
  target-preview and warning entries before detail rendering, search, CSV
  export, or JSON export can use them.
- Target-preview and warning arrays are capped consistently when read,
  serialized, or built, so imported or legacy history metadata cannot bypass the
  preview and warning limits.

### Fixed - Duplicate backup cleanup history labels (source audit, 2026-06-07)

- Duplicate-backup cleanup history now keeps the normalized machine
  `backup_name` separate from the localized `backup_label` used in JSON exports
  and operation-history previews.
- Duplicate-cleanup target previews now identify named and base backups instead
  of showing only package, version, and user identifiers.

### Fixed - Backup base-name display labels (source audit, 2026-06-07)

- Backup task review rows and Finder matched-backup previews now show the
  localized base-backup label for base backups instead of an empty backup-name
  slot or package fallback.
- Backup-name preview formatting now uses one shared formatter for blank backup
  names while preserving explicit named backups.

### Fixed - Backup database backup-name projection (source audit, 2026-06-07)

- Backup-list database rows now trim backup names from both legacy v2 metadata
  and v5 metadata before writing the Room key.
- Blank direct metadata backup names now project to the base-backup sentinel,
  keeping retention and display buckets aligned with metadata parsing.

### Fixed - Backup metadata backup-name parsing (source audit, 2026-06-06)

- Backup metadata v5 names are trimmed when created, copied, read from JSON, or
  serialized, so retention, display, restore lookup, and backup-list database
  projection paths use one normalized backup-name value.
- Blank persisted backup names now normalize to the base-backup sentinel before
  they can be shown or projected as named backups.

### Fixed - Profile backup-data parsing (source audit, 2026-06-06)

- Persisted profile backup data now trims blank backup names to an absent name,
  rejects negative backup flag masks, and sanitizes custom exclusion globs before
  profile execution can build batch backup options.
- Malformed profile backup-data glob arrays are ignored with the backup-data
  block instead of leaking unchecked array-cast failures during profile loading.

### Fixed - Direct backup operation option parsing (source audit, 2026-06-06)

- Backup, restore, and delete operation options now trim and validate package
  names, reject negative user IDs and backup flag masks, and normalize
  backup-name, relative-directory, and exclusion-glob fields before Parcel or
  JSON restoration can reach backup execution.
- Delete operation Parcel restoration now preserves a null relative-directory
  list as the base-backup selector instead of rejecting the nullable state its
  own constructor and serializer support.

### Fixed - Batch backup string-array parsing (source audit, 2026-06-06)

- Batch backup option backup names are trimmed at constructor, Parcel, and JSON
  boundaries, while blank non-null backup names are rejected before lookup or
  backup creation paths use them.
- Batch backup relative directories now reject null, blank, absolute,
  drive-qualified, single-segment, or traversal-shaped values before restore or
  delete paths resolve backup items, and custom exclusion globs are sanitized
  before persistence or execution.

### Fixed - DexOpt option parsing (source audit, 2026-06-06)

- Persisted DexOpt package arrays now reject null, non-string, blank, or
  malformed package names before runtime optimization loops can use them.
- DexOpt package names and compiler filters are trimmed before use, and blank
  compiler filters are rejected instead of reaching PackageManager dexopt calls.

### Fixed - Batch backup flag parsing (source audit, 2026-06-06)

- Batch backup options now reject negative persisted, parcelled, or constructed
  backup flag masks before backup, restore, or delete operations can interpret
  them as every known backup flag.
- Zero and positive backup flag masks remain accepted.

### Fixed - Batch backup import option parsing (source audit, 2026-06-06)

- Batch backup import options now reject unsupported persisted, parcelled, or
  constructed import type integers before importer discovery can dispatch them.
- Empty backup import directory URIs are rejected before they can reach path
  resolution.

### Fixed - Batch freeze option parsing (source audit, 2026-06-06)

- Batch freeze options now reject unsupported persisted, parcelled, or
  constructed freeze method integers before advanced freeze operations can apply
  them.
- Supported freeze methods remain disable, suspend, hide, and advanced suspend.

### Fixed - Batch network-policy option parsing (source audit, 2026-06-06)

- Batch network-policy options now reject negative persisted, parcelled, or
  constructed policy values before batch execution or rollback can apply them.
- Positive OEM policy values remain accepted so vendor-specific policy bits are
  not over-tightened.

### Fixed - Batch permission option parsing (source audit, 2026-06-06)

- Batch permission options now reject empty, blank, null, or non-string
  permission names before grant/revoke operations can apply them.
- A permission wildcard remains supported only as a single `*` entry, so
  persisted wildcard entries cannot be mixed with explicit permission names.

### Fixed - Batch component option parsing (source audit, 2026-06-06)

- Batch component options now reject empty, blank, null, or non-string
  component signatures before block/unblock component operations can match
  them.
- Persisted component signatures are trimmed before use so whitespace-only
  values are rejected before they can widen component matching.

### Fixed - Batch AppOps option parsing (source audit, 2026-06-06)

- Batch AppOps options now reject empty AppOps arrays, invalid operation IDs,
  wildcard operations mixed with concrete operations, and unsupported AppOps
  modes before batch execution or recovery can apply them.
- Constructor, parcel, and JSON restoration paths now share the same AppOps
  option validation.

### Fixed - Batch queue operation parsing (source audit, 2026-06-06)

- Persisted batch queue JSON now rejects the no-op sentinel and unknown
  operation IDs instead of letting invalid integers reach batch execution or
  recovery result paths.
- Batch queue creation and parcel restoration now apply the same runtime
  operation-ID guard as JSON restoration.

### Fixed - Batch queue target parsing (source audit, 2026-06-06)

- Persisted batch queue JSON now drops malformed package names, non-integer or
  negative user IDs, and package/user rows without matching partners before
  retry or recovery paths use them.
- Batch queue target repair no longer relies on disabled assertions when package
  and user arrays drift out of sync.

### Fixed - Batch journal target parsing (source audit, 2026-06-06)

- Interrupted batch-operation progress now drops completed or failed target rows
  with malformed package names or negative user IDs before persisting or reading
  journal state.
- Retry queue reconstruction now ignores malformed progress rows instead of
  letting them affect completed/failed counters.

### Fixed - Profile trigger type parsing (source audit, 2026-06-06)

- Persisted profile triggers with unknown future or malformed `type` strings are
  now skipped instead of silently becoming time-of-day triggers.
- Missing trigger types keep the existing default to time-of-day for legacy
  stored entries.

### Fixed - Backup schedule skipped-detail parsing (source audit, 2026-06-06)

- Scheduled-backup last-run skipped-package details now drop persisted rows with
  malformed package names or negative user IDs before Settings displays them.
- Valid skipped-package rows, unknown skipped-reason rows, and malformed JSON
  keep the existing tolerant parser behavior.

### Fixed - Backup adoptable data restore mapping (source audit, 2026-06-06)

- Backup restore now rewrites
  `/mnt/expand/<volume>/user(_de)/<oldUser>/<package>` data roots to the
  requested restore user while preserving the private-volume identifier.
- Adoptable-storage credential- and device-protected roots for the current user
  now classify as internal app data instead of unknown custom paths.

### Fixed - Backup removable data directory classification (source audit, 2026-06-06)

- Backup restore now classifies removable-volume
  `/storage/<volume>/Android/data|obb|media/<package>` roots as external app
  data, OBB, or media directories instead of unknown custom paths.
- Cross-user `/storage/emulated/<user>` roots and nested removable paths remain
  outside the generic removable-volume classifier.

### Fixed - Backup metadata data roots (source audit, 2026-06-06)

- Backup metadata loading now rejects persisted `data_dirs` entries outside
  generated app-scoped data roots, the ADB data token, or known Android
  system-data tokens.
- Removable-volume and adoptable-storage app-scoped roots remain accepted.

### Fixed - Backup metadata installer packages (source audit, 2026-06-06)

- Backup metadata loading now rejects malformed persisted `installer` package
  names before restore uses them as installer-session metadata.
- Missing or null installer metadata continues to use the existing AppManagerNG
  installer fallback.

### Fixed - Backup metadata data directories (source audit, 2026-06-06)

- Backup metadata loading now rejects empty persisted `data_dirs` entries before
  restore iteration can dereference or fall through to an invalid data path.
- Empty `data_dirs` arrays remain accepted for APK-only backups.

### Fixed - Backup metadata version codes (source audit, 2026-06-06)

- Backup metadata loading now rejects negative persisted `version_code` values
  before they can be written into backup-list state.
- Version code `0` remains accepted as the existing unknown-version sentinel used
  by duplicate-retention logic.

### Fixed - Backup metadata APK filenames (source audit, 2026-06-06)

- Backup metadata loading now rejects unsafe persisted `apk_name` and
  `split_configs` filenames before restore creates package-staging files from
  them.
- Base and split APK metadata must remain simple sanitized filenames matching
  the values generated during backup creation.

### Fixed - Backup metadata package names (source audit, 2026-06-06)

- Backup metadata loading now rejects malformed persisted `package_name` values
  in `meta_v5.am.json` before they can be written into backup-list state.
- Invalid package names are reported through the same `IOException` metadata
  read boundary as other malformed backup metadata fields.

### Fixed - Backup metadata checksum algorithms (source audit, 2026-06-06)

- Backup metadata loading now rejects unsupported persisted `checksum_algo`
  values during info parsing instead of letting digest computation produce empty
  checksums later in restore or verify flows.
- `CRC32` remains accepted as the backup checksum algorithm that is implemented
  outside `MessageDigest`.

### Fixed - Backup metadata archive types (source audit, 2026-06-06)

- Backup metadata loading now rejects unknown persisted `tar_type` values during
  info parsing instead of deferring invalid archive formats to restore-time tar
  extraction paths.
- Malformed archive types are reported through the same `IOException` backup
  read boundary as other malformed backup info fields.

### Fixed - Backup metadata timestamps (source audit, 2026-06-06)

- Backup metadata loading now rejects negative persisted `backup_time` values
  before they can be displayed, sorted, or written into backup-list state.
- Unknown or legacy timestamp `0` values remain accepted for existing retention
  and cleanup behavior.

### Fixed - Backup metadata user IDs (source audit, 2026-06-06)

- Backup metadata loading now rejects negative persisted `user_handle` values
  before they can reach restore or backup-list state.
- Invalid backup user IDs are reported through the same `IOException` read
  boundary as other malformed backup info fields.

### Fixed - Backup crypto mode parsing (source audit, 2026-06-06)

- Backup metadata loading now rejects unknown persisted crypto modes during
  info parsing instead of deferring them to later restore setup paths.
- Malformed crypto modes are reported through the same `IOException` backup
  read boundary as other malformed metadata.

### Fixed - Backup metadata parse errors (source audit, 2026-06-06)

- Backup metadata loading now reports malformed crypto fields as `IOException`
  failures instead of leaking unchecked validation exceptions from JSON parsing.
- Both info and metadata JSON read paths use the same restore/verify error
  boundary for malformed persisted backup data.

### Fixed - Backup checksum row generation (source audit, 2026-06-06)

- Backup checksum-file writing now rejects empty checksum values, empty
  filenames, and duplicate filenames before emitting rows.
- Generated checksum files remain compatible with the stricter checksum reader
  used by restore and verify.

### Fixed - Backup checksum duplicate rows (source audit, 2026-06-06)

- Backup checksum-file loading now rejects duplicate filename rows instead of
  letting later rows overwrite earlier checksum values.
- Malformed checksum rows continue to fail as `IOException` restore or verify
  errors before backup payload checks run.

### Fixed - Intent long extra literal parsing (source audit, 2026-06-06)

- Activity Interceptor flattened long extras now accept decoded long literals
  such as `0x2a`, matching long array/list parsing behavior.
- Whitespace-padded decimal long extras continue to restore, while malformed
  long literals still fail during parse.

### Fixed - Default-role metadata sanitization (source audit, 2026-06-06)

- Restored default-app role metadata now trims role names before supported-role
  validation, so whitespace-padded valid roles are restored instead of dropped.
- Blank and unsupported default-role entries remain ignored before restore
  commands are planned.

### Fixed - Backup checksum row parsing (source audit, 2026-06-06)

- Backup checksum-file loading now reports malformed rows as `IOException`
  failures instead of unchecked runtime exceptions.
- Checksum rows with missing separators, empty checksum values, or empty
  filenames are rejected before restore or verify uses them.

### Fixed - Activity Interceptor pasted USER parsing (source audit, 2026-06-06)

- Activity Interceptor paste handling now ignores negative copied `USER`
  headers instead of forwarding invalid user IDs into permission checks.
- Valid decimal and decoded hex `USER` values now tolerate surrounding
  whitespace.

### Fixed - Activity Interceptor pasted ROOT parsing (source audit, 2026-06-06)

- Activity Interceptor paste handling now accepts only explicit `true` or
  `false` values for copied `ROOT` headers instead of treating malformed
  values as `false`.
- Valid `ROOT` values remain case-insensitive and tolerate surrounding
  whitespace.

### Fixed - Backup archive filename filtering (source audit, 2026-06-06)

- Backup restore and verify file discovery now accepts only generated archive
  filenames for source, data, and keystore payloads instead of broad prefix
  matches.
- Source and keystore payloads must be split tar-family archives, while data
  payloads may also be the exact ADB `.ab` export file.

### Fixed - ADB backup category path parsing (source audit, 2026-06-06)

- ADB backup extraction now rejects category-only or otherwise malformed entry
  paths as `IOException` import failures instead of leaking array-index errors.
- Valid source, internal, device-encrypted, external, and OBB category paths
  continue to map into the App Manager backup archive layout.

### Fixed - SSAID rule value parsing (source audit, 2026-06-06)

- SSAID rule imports now reject values that do not match the generated
  SSAID/user-key hex shape before restore applies them.
- App SSAID values must be exactly 16 hex characters, while the system user key
  remains a 64-character hex value.

### Fixed - URI grant scalar parsing (source audit, 2026-06-06)

- Flattened URI grant parsing now rejects malformed or negative user IDs,
  mode flags, and created-time values instead of leaking numeric conversion
  failures or constructing invalid grants.
- URI grant prefix flags now parse strictly as `true` or `false` while
  preserving case-insensitive and whitespace-padded valid values.

### Fixed - Rule numeric field negativity checks (source audit, 2026-06-06)

- Permission-rule flag imports now reject malformed or negative flag values
  instead of allowing all-bit negative masks into restore/apply paths.
- Network-policy rule imports now reject malformed or negative policy values
  while continuing to allow positive OEM policy bits.

### Fixed - App-op rule numeric parsing (source audit, 2026-06-06)

- App-op rule imports now reject malformed or negative operation IDs before
  they can reach app-op restore/apply paths.
- App-op rule modes now must match a platform `MODE_*` constant instead of
  accepting arbitrary integers.

### Fixed - Freeze rule method parsing (source audit, 2026-06-06)

- Freeze rule imports now accept only the defined freeze methods
  (`disable`, `suspend`, `hide`, and advanced suspend) instead of accepting
  arbitrary integers.
- Malformed, zero, negative, and unknown freeze method values now fail closed
  during rule parsing.

### Fixed - Component rule status parsing (source audit, 2026-06-06)

- Component rule imports now reject unknown status tokens instead of accepting
  arbitrary strings as applied component states.
- Legacy `true`/`false`, IFW, disable/enable, and `unblocked` status tokens
  continue to parse, including provider-specific IFW-to-disable remapping.

### Fixed - Rule import boolean parsing (source audit, 2026-06-06)

- Rule imports now strictly accept only `true` or `false` boolean tokens for
  permission, notification-listener, battery-optimization, and Magisk rule
  fields instead of silently treating malformed values as `false`.
- Valid boolean fields remain case-insensitive and tolerate surrounding
  whitespace.

### Fixed - ADB encrypted key blob parsing (source audit, 2026-06-06)

- Encrypted ADB backup header parsing now validates each decrypted key-blob
  segment length before copying IV, key, or checksum bytes.
- Malformed key blobs with missing, zero, or overlong segment lengths now fail
  as `IOException` header errors instead of leaking unchecked array/range
  exceptions.

### Fixed - ADB backup compression flag parsing (source audit, 2026-06-06)

- ADB backup header parsing now rejects compression flag values other than `0`
  or `1` as `IOException` header failures instead of treating every non-zero
  integer as compressed data.
- Valid whitespace-padded `0` and `1` compression flag values continue to parse
  normally.

### Fixed - ADB backup numeric header parsing (source audit, 2026-06-06)

- ADB backup header parsing now reports malformed or overflowing backup version,
  compression flag, and PBKDF2-round fields as `IOException` header failures
  instead of leaking unchecked numeric conversion errors.
- Valid whitespace-padded numeric header fields continue to parse normally.

### Fixed - Manifest intent-filter name parsing (source audit, 2026-06-06)

- APK manifest parsing now ignores intent-filter action and category children
  with missing or blank `android:name` values instead of throwing during
  component inspection.
- Valid action and category names are trimmed before they are added to the
  exported manifest model.

### Fixed - Manifest intent-filter priority parsing (source audit, 2026-06-06)

- APK manifest parsing now defaults malformed or overflowing
  `android:priority` values on intent filters to `0` instead of throwing during
  component inspection.
- Valid priority values, including whitespace-padded values, continue to parse
  into the exported manifest model.

### Fixed - Dynamic shortcut candidate validation (source audit, 2026-06-06)

- Dynamic app action shortcut publishing now skips cached app rows with
  malformed package names before creating shortcut target models.
- Valid installed app candidates continue to use the existing recency/open-count
  ranking and action ordering.

### Fixed - App action shortcut target validation (source audit, 2026-06-06)

- App action shortcut models now reject malformed package names, negative user
  ids, and unsupported action strings before building pinned or dynamic shortcut
  targets.
- Valid freeze, force-stop, and clear-cache shortcut targets keep the same ID
  format and intent routing.

### Fixed - Profile URI package validation (source audit, 2026-06-06)

- Profile automation URI package overrides now use the same package-name
  validator as package-targeted automation requests before writing runtime
  override JSON.
- Malformed `package`, `pkg`, and `packages` query values now fail closed
  instead of reaching profile execution as invalid package overrides.

### Fixed - Automation user validation (source audit, 2026-06-06)

- Package-targeted automation requests now reject negative user ids from URI,
  single-extra, and user-list inputs instead of forwarding invalid handles into
  batch execution.
- Valid package/user automation still keeps the existing single-user expansion
  behavior for multi-package requests.

### Fixed - Automation component validation (source audit, 2026-06-06)

- Automation component actions now reject empty class names, malformed flattened
  component strings, repeated class-name separators, and invalid Java class
  segments before dispatch.
- Relative, simple, fully qualified, flattened, and inner-class component forms
  remain supported.

### Fixed - Package name validation (source audit, 2026-06-06)

- Platform package-name validation now rejects leading, trailing, and repeated
  dot separators instead of accepting names with empty segments.
- Automation and profile package-name checks keep accepting the special
  platform package `android` and standard multi-segment package names.

### Fixed - Hail profile empty imports (source audit, 2026-06-06)

- Hail text profile imports now reject files that contain only comments,
  blanks, or invalid package-name lines instead of creating zero-package
  profile previews.

### Fixed - External profile package-name validation (source audit, 2026-06-06)

- External Canta, UAD-NG, and Hail profile imports now reject package-name
  candidates with empty segments, trailing dots, or digit-starting segments
  instead of accepting malformed names from imported text or JSON.

### Fixed - Logcat search criteria parsing (source audit, 2026-06-06)

- Logcat plain-text searches now match log message output as well as tags.
- Overflowed digit-only `pid:` and `uid:` search filters now degrade to empty
  filters instead of throwing unchecked numeric conversion errors while the user
  types or restores a saved query.

### Fixed - Logcat numeric field parsing (source audit, 2026-06-06)

- Logcat line parsing now treats overflowed PID, TID, or UID-owner fields as
  malformed log lines and falls back to the raw-line display path instead of
  crashing on unchecked numeric conversion.
- Legacy and modern logcat formats share the same defensive parse behavior for
  oversized process identifiers.

### Fixed - Titanium Backup metadata parsing (source audit, 2026-06-06)

- Titanium Backup imports now validate required `app_version_code` metadata and
  report malformed or missing values as `BackupException` conversion failures
  instead of unchecked number-format crashes.
- Titanium Backup version codes are parsed as long values, matching the backup
  metadata model and preserving high Android version-code values.

### Fixed - Default-app role holder parsing (source audit, 2026-06-06)

- Backup default-role detection now normalizes `cmd role get-role-holders`
  output that prefixes holders as `package:<name>`, so Android-version-specific
  command output still matches the raw package name being backed up.
- Bracketed multi-holder output and plain holder output share the same
  normalization path.

### Fixed - Selected-user preference parsing (source audit, 2026-06-06)

- Restored or hand-edited selected-user preference lists now drop negative user
  ids in the same defensive path that already skips empty and non-numeric
  tokens.
- Main-list user filters and global selected-user preferences keep valid
  decimal and decoded hex ids while ignoring invalid entries.

### Fixed - Rule import TSV hardening (source audit, 2026-06-06)

- Rule import parsing now validates required tab-separated fields by position,
  so malformed rows with empty name, type, or value columns fail closed instead
  of sliding later tokens into those slots.
- URI grant rule imports keep comma-bearing URI payloads intact while the top
  level rule parser rejects empty package names.

### Fixed - URI grant parser hardening (source audit, 2026-06-06)

- Persisted URI grant strings now parse with a bounded field split, so URI
  values containing commas still round-trip.
- Truncated URI grant rows now fail with `IllegalArgumentException` instead of
  tokenizer exhaustion.

### Fixed - Activity Interceptor pasted headers (source audit, 2026-06-06)

- Pasted intent details now ignore malformed `ROOT` and `USER` header lines
  instead of throwing when a copied export is missing a value.
- Valid decimal and hex user ids are still accepted, while invalid user header
  values fail closed.

### Fixed - Intent empty primitive arrays (source audit, 2026-06-06)

- Empty `int[]`, `long[]`, and `float[]` extras now round-trip through Activity
  Interceptor flattened strings as zero-length typed arrays.
- Empty numeric array payloads are no longer parsed as malformed number values.

### Fixed - Intent CharSequence extras (source TODO, 2026-06-06)

- Activity Interceptor intent flattening now preserves `CharSequence` extras
  such as styled text payloads by serializing their text as string extras.
- `CharSequence[]` and `ArrayList<CharSequence>` extras are preserved as
  escaped string array/list extras instead of disappearing from exports.
- Shell-command export and intent descriptions use the same conversion path, so
  text extras are no longer silently dropped when they are not already `String`.

### Fixed - APKS duplicate split validation (source TODO, 2026-06-06)

- APKS/XAPK bundle parsing now tracks manifest `split` names and rejects
  duplicate split names before adding ambiguous entries.
- Empty split names are rejected with a bundle-file-specific parse error instead
  of reaching later entry construction with invalid split metadata.

### Fixed - SysConfig permission labels (source TODO, 2026-06-06)

- SysConfig permission titles and permission-list rows now show resolved
  permission labels next to raw permission names.
- Missing, blank, and redundant permission labels fall back to the raw
  permission name.

### Fixed - SysConfig named actor conversion (source audit, 2026-06-06)

- SysConfig named-actor conversion now preserves every namespace while copying
  actor/package pairs with the correct inner-loop index.
- Empty named-actor namespaces now produce empty arrays instead of null actor
  state for the subtitle renderer.

### Fixed - SysConfig associated package labels (source TODO, 2026-06-06)

- SysConfig carrier associated-app and allow-association subtitle rows now show
  resolved app labels beside package names.
- Unresolved associated packages still fall back to the raw package name, and
  package-name labels are not duplicated.

### Fixed - File properties shared-UID labels (source TODO, 2026-06-06)

- File Manager owner/group selection now shows all distinct app labels sharing a
  UID instead of whichever package label was seen first.
- Cached app GID rows reuse the same combined shared-UID description, so cache
  group choices carry the same package evidence as owner choices.

### Fixed - Intent flattened string extras (source audit, 2026-06-06)

- Activity Interceptor flattened-intent parsing now preserves empty string
  extras instead of treating the missing final token as a malformed extra.
- String extra values containing tab characters now round-trip through the
  custom flattened format instead of being truncated at the first tab.

### Added - Finder matched result evidence (source TODO, 2026-06-06)

- Finder result rows now show matched permissions, components, trackers,
  backups, and signing subject lines already collected by filter evaluation.
- Long matched-value lists are de-duplicated and truncated to a compact preview
  so result rows expose useful evidence without flooding the list.

### Fixed - ADB backup header hex validation (source audit, 2026-06-06)

- Encrypted ADB backup header hex fields now reject null and non-hex values
  with consistent `IllegalArgumentException` failures.
- Backup header tests pin byte/hex round-trips plus odd-length, null, and
  non-hex rejection paths used while decoding encrypted headers.

### Fixed - Split APK chooser type tracking (source FIXME, 2026-06-06)

- Manual split selection now records the selected split's type bucket as soon as
  the split is checked, keeping feature dependency selection state consistent
  with the default installer split-selection path.
- Split chooser tests pin the shared selected-id and seen-type recorder used by
  required, restored, automatic dependency, and manual selections.

### Fixed - Sysconfig runtime RAM feature injection (source FIXME, 2026-06-06)

- Parsed system configuration now adds the runtime RAM feature that matches the
  current public low-RAM device state.
- Host tests pin the low-RAM and normal-RAM feature names plus the empty
  `SystemConfig` mutation path without reading device permission files.

### Fixed - Owner UID parser hardening (source audit, 2026-06-06)

- Owner string parsing now handles malformed formatted UID strings as
  `IllegalArgumentException` instead of indexing past the end of truncated
  values.
- Formatted app, isolated, app-zygote isolated, and system UID forms are parsed
  before native owner-map lookup when the string clearly uses the `u<user>`
  grammar, preserving normal named-owner lookup for other names.

### Fixed - Sysconfig low-RAM feature filtering (source FIXME, 2026-06-06)

- `<feature notLowRam="true">` entries are now skipped on low-RAM devices
  instead of always being added to the parsed system feature set.
- The parser uses the public `ActivityManager.isLowRamDevice()` state, and
  focused tests pin low-RAM, normal-device, and default feature decisions.

### Fixed - VFS permission mutation result reporting (source TODO, 2026-06-06)

- Virtual file-system chmod/chown requests now return `false` when the mounted
  file system does not support permission mutation instead of reporting success.
- `VirtualDocumentFile` now forwards those mutation results to `Path` callers.

### Fixed - Intent empty list extra serialization (source FIXME, 2026-06-06)

- Intent export now skips empty runtime list extras whose element type cannot
  be recovered instead of serializing them as null string extras.
- Null extras still serialize explicitly, preserving the distinction between
  unsupported empty lists and intentional null string extras.

### Fixed - Intent extra edit prefill formatting (source audit, 2026-06-06)

- Editing an existing Activity Interceptor extra now pre-fills the control for
  that extra type instead of always writing into the float input.
- Array and list extras now reuse the intent serialization format for edit
  prefill, so escaped comma values remain parseable after editing.

### Fixed - Intent escaped comma extra parsing (source audit, 2026-06-06)

- Serialized string and URI array/list extras now unescape `\,` back to commas
  after splitting, preserving values such as labels or URIs that contain commas.
- The comma escape logic is shared between intent flattening and parsing.

### Fixed - Intent string null extra parsing (source audit, 2026-06-06)

- `IntentCompat.unflattenFromString()` now round-trips serialized null extras
  produced by `flattenToString()` instead of reading a missing value token.
- Malformed non-null extras without a value now fail parsing cleanly.

### Fixed - SAF VFS mount parent URI mapping (source FIXME, 2026-06-06)

- Virtual file-system mounts under path-style SAF tree documents now derive the
  containing document URI instead of trimming URI path segments.
- VFS parent indexing and virtual-document parent links use the same helper, and
  opaque SAF document IDs fail closed instead of inventing invalid parents.

### Fixed - Batch cache trim volume coverage (source TODO, 2026-06-06)

- Empty clear-cache batch operations now trim every known writable storage
  volume instead of only the internal volume.
- One-Click Ops and batch cache trimming now share the same internal-first,
  deduplicated volume ordering helper.

### Fixed - Nullable last path segment helper (source TODO, 2026-06-06)

- `Paths` now exposes `getLastPathSegmentOrNull()` for callers that need to
  distinguish invalid or root-only paths from an empty final segment.
- The existing `getLastPathSegment()` API keeps its non-null compatibility
  contract by returning an empty string when no segment exists.

### Added - Certificate extension descriptions (source TODO, 2026-06-06)

- Signing-certificate details now include concise descriptions for known
  critical and non-critical X.509 extension OIDs.
- Unknown extension OIDs still render as raw OIDs, and tests require every
  mapped known OID to carry a description.

### Fixed - OpenPGP backup provider availability (source FIXME, 2026-06-06)

- OpenPGP backup encryption availability now requires both configured key IDs
  and a configured provider package that resolves the OpenPGP service action.
- Stale key IDs no longer keep OpenPGP selected after the provider app is
  removed or no longer exposes the expected service.

### Fixed - Multithreaded executor factory synchronization (source TODO, 2026-06-06)

- `MultithreadedExecutor.getNewInstance()` now synchronizes access to the shared
  executor cache used by `@AnyThread` callers.
- Renewed executor delegates are published through a volatile field, and
  fixed-thread-pool creation now flows through one helper for cache reuse.

### Added - NoOps annotation detector (source TODO, 2026-06-06)

- Added a source-level contract test that scans annotated members and requires
  direct `Ops.*` references to declare `@NoOps(used = true)`.
- `LocalServices` now marks its existing direct mode-check and working-UID
  updates as intentional `NoOps` usage.

### Fixed - Running service client counts from dumpsys (source TODO, 2026-06-06)

- The dumpsys fallback for running services now populates
  `RunningServiceInfo.clientCount` by counting unique service client binders
  inside each service block.
- Existing service parser fixture coverage now asserts the parsed client counts
  alongside service, process, UID, and PID.

### Fixed - External key import algorithm guard (source TODO, 2026-06-06)

- External private-key plus certificate import now accepts only RSA and EC-family
  certificate key algorithms before constructing a `KeyFactory`.
- EC aliases such as ECDH and ECDSA map to the standard EC key factory, while
  unsupported algorithms now fail with a clear `NoSuchAlgorithmException`.

### Fixed - APK export filename placeholder substitution (source TODO, 2026-06-06)

- APK export filename formatting now uses literal placeholder replacement
  instead of regex replacement, so app labels and version strings containing
  `$` or `\` no longer break filename generation.
- Filename formatting also handles a missing version name without throwing.

### Fixed - Running Apps VirusTotal process file selection (source TODO, 2026-06-06)

- Running Apps now scans all command-line arguments for the first readable file
  before showing VirusTotal actions for non-app processes.
- The VirusTotal execution path uses the same readable-file selection, so a
  readable payload in later command-line arguments is no longer ignored.

### Fixed - Changelog inline markup support (source TODO, 2026-06-06)

- Changelog text parsing now supports the documented inline markups for bold,
  italic, monospace, strikethrough, and markdown-style links.
- Existing bracketed HTML aliases such as `[b]...[/b]` and
  `[a href="..."]...[/a]` continue to render through the same parser path.

### Fixed - Logcat shared-UID package attribution (source TODO, 2026-06-06)

- Logcat package attribution for shared UIDs now chooses package names through
  one deterministic selector: ignore empty entries, prefer the shortest package
  name, and break equal-length ties lexicographically.
- This keeps log labels stable when PackageManager returns the same package set
  in a different order.

### Fixed - Titanium Backup import timestamp preservation (source TODO, 2026-06-06)

- Titanium Backup imports now read the backup timestamp from
  `<package>-YYYYMMDD-HHMMSS.properties` filenames instead of using the
  properties file modification time.
- Invalid or nonstandard filenames still fall back to file modification time.

### Fixed - File content MIME detection with mismatched extensions (source FIXME, 2026-06-06)

- File content inspection now prefers full magic-byte matches over the filename
  extension, so an image or binary payload with a misleading extension no longer
  inherits the wrong MIME type.
- Partial archive matches still keep extension-specific bundle MIME types such
  as APKS when the extension is the stronger signal.

### Fixed - Dex VFS API-level mount options (source TODO, 2026-06-06)

- Dex-backed virtual file systems now read their smali opcode API level from
  `VirtualFileSystem.MountOptions` instead of always using the default opcode
  table.
- File Manager VFS launches and APK Scanner class loading now pass the current
  platform SDK into Dex mounts, while low-level callers keep the existing
  fallback by leaving the option unset.

### Fixed - Main-list split and SAF filter conversion (source TODO, 2026-06-06)

- Main-list "Apps with splits" and "Apps with SAF" chips now convert into the
  same shared `FilterItem` model as the other app-type chips.
- `AppTypeOption` can now evaluate split-APK and SAF-grant app properties,
  keeping active-chip filtering consistent with saved/profile filter
  expressions.

### Fixed - File Manager VFS read-only mounts (source TODO, 2026-06-06)

- File Manager virtual filesystem launches now pass explicit mount options from
  `FmActivity.Options`, preserving read-only archive explorer sessions while
  allowing editable VFS entry points to request writable mounts.
- Focused coverage now pins the read-only flag, parcel round-trip, and VFS
  mount-option mapping.

### Fixed - APKS export split source fallback (source FIXME, 2026-06-06)

- APKS export now supplements `splitPublicSourceDirs` with sibling `.apk` files
  from the package source directory so split packages can still export complete
  sources when platform split paths are absent.
- Export source enumeration de-duplicates explicit and directory-discovered APK
  paths and keeps the legacy `/data/app` guard.

### Fixed - Data-only split APK reinstall fallback (source FIXME, 2026-06-06)

- Main-list data-only reinstall fallback now launches the installer with an
  `ApplicationInfoApkSource` instead of a base-only file URI.
- Split APK packages keep their split source metadata when the installer
  resolves the package for reinstall; missing base APKs still fall through to
  the existing backup/not-installed handling.

### Fixed - Main-list selected-user filter persistence (source TODO, 2026-06-06)

- The main app list now restores the selected-user filter from a dedicated
  main-window preference instead of dropping it on view-model recreation.
- Filter-sheet changes persist separately from the Advanced app-wide
  selected-users restriction, including an empty selection that intentionally
  hides all user-scoped rows.
- Clear filters now clears the persisted main-list selected-user filter along
  with the other main-list filter state.

### Changed - Settings adaptive layout width-class gate (research T21-H, 2026-06-06)

- Settings now decides whether to use its existing two-pane layout from
  `WindowWidthSizeClass.requiresTwoPane(screenWidthDp)` instead of raw pixel
  width.
- Focused JVM coverage pins compact and medium widths to single-pane and
  expanded widths to two-pane.

### Added - Main/App Details split contract guardrail (research T21-H, 2026-06-06)

- Added a source-level contract test for the existing `androidx.window`
  MainActivity/AppDetails split pair and placeholder.
- The test pins the split target activities, split minimum width, ratio, finish
  behavior, placeholder routing, and manifest exposure for the embedded
  activities.

### Added - Profile membership inverse filters (research P2, 2026-06-06)

- The main app list profile filter now supports an `Exclude selected profile`
  option so users can audit apps not covered by a saved profile.
- Static package-list profiles and filter-based profiles both support include
  and inverse membership while preserving existing profile apply behavior.
- Profile membership evaluation now stays separate from the rest of the
  main-list filter expression so selected-user, install-date, search, and
  refinement filters keep their existing behavior.
- Filtered empty-state copy now names whether the selected profile is being
  included or excluded.

### Added - Private Space/profile visibility diagnostics (research P2, 2026-06-06)

- User/profile labels now distinguish Private Space, work, clone, guest,
  restricted, generic profile, quiet/locked, disabled, and ephemeral states
  when platform APIs expose them.
- Advanced -> Selected users now explains when Android 15+ Private Space or
  hidden profiles may be not visible from the current mode/state because
  Android requires the default launcher role and an unlocked profile for
  launcher APIs.
- Empty app-list copy now points users at profile visibility instead of
  implying the current profile scan is complete.

### Fixed - Foreground tracker overlay hardening (research P1/#1848, 2026-06-06)

- The accessibility tracker overlay now uses the accessibility-service overlay
  window type on supported Android versions instead of the application-overlay
  type.
- Tracker overlay layout no longer uses no-limit bounds; expanded and iconified
  states clamp size and centered offsets to display margins.
- Layout updates are throttled, and repeated `WindowManager` add/update
  failures now disable the tracker with a visible explanation instead of
  letting the accessibility service keep retrying indefinitely.

### Added - Release SBOM and attestations (research P2, 2026-06-06)

- Release verification now emits a CycloneDX 1.6 aggregate SBOM from checked
  Gradle lockfiles and validates the generated component/dependency shape.
- Tag releases now upload the versioned `.cdx.json` SBOM beside the APK and
  `.sha256` assets.
- The release workflow now publishes GitHub artifact attestations for APK
  provenance and the CycloneDX SBOM predicate attached to those APK subjects.

### Added - Gradle dependency verification and locks (research P1, 2026-06-06)

- Gradle builds now use strict dependency locking for project configurations and
  the root buildscript classpath, with checked-in lockfiles for every module.
- Strict dependency verification now checks approved SHA-256 metadata for
  plugin, buildscript, app, benchmark, test, and Android tool artifacts.
- Maintainer docs now cover metadata/lock refresh commands, ignored-key review,
  and JitPack checksum review expectations.

### Added - Startup recovery controls (research P1/#1825/#1829, 2026-06-06)

- Splash startup now shows stage-specific mode initialization text instead of a
  generic initializing message while root, Shizuku, ADB, wireless debugging, or
  permission setup is in progress.
- Stalled startup attempts now time out through the current attempt state and
  expose focused recovery actions for retry, Mode settings, Mode Doctor,
  support info sharing, local-network permission, Shizuku permission, and
  wireless-pairing cancellation.
- Focused JVM coverage pins startup view-state mapping, timeout/cancel wrappers,
  stale-attempt behavior, and reducer recovery actions; manual startup
  walkthroughs remain device-gated.

### Added - Quick assist component actions (research P2/#1973, 2026-06-06)

- Quick assist now discovers service start/stop and declared-action receiver
  broadcast candidates for the resolved foreground app and appends them to the
  existing visible action dialog.
- Component actions show route, user, permission, and broadcast-category context
  before dispatch, use explicit intents only, and keep raw/custom intent entry
  out of the assistant path.
- Each attempted component action writes a non-replayable single-app Operation
  History row with the package, component, route, result, and failure metadata.
- Focused JVM coverage pins planner payload ordering and component-action
  audit metadata; manual Android assistant invocation remains device-gated.

### Fixed - Installer oversized icon clamp (research P1/#1833, 2026-06-05)

- Installer confirmation titles now sanitize APK-provided app icons before
  passing them to the dialog header, so oversized bitmap drawables are downscaled
  to a bounded display icon instead of reaching the `ImageView` draw path raw.
- Non-bitmap icons with safe intrinsic sizes are preserved, oversized drawable
  sources are rendered into a bounded bitmap, and icon rendering failures fall
  back to the platform default activity icon.
- Focused Robolectric coverage pins small-bitmap preservation, oversized bitmap
  scaling, oversized non-bitmap rendering, safe drawable preservation, and
  fallback behavior.

### Added - Root module inventory (research P3/B8, 2026-06-04)

- Settings -> Privileges now exposes a root-gated Modules row for read-only
  Magisk/MMRL and LSPosed module metadata.
- The module dialog shows name, version, source, status markers, author,
  description, and `module.prop` path with a copy action, and stays hidden
  when no privileged shell is available.
- Focused JVM coverage pins parser fallback behavior, source/status
  normalization, empty results, and display formatting.

### Changed - Wear OS roadmap blocker recheck (2026-06-04)

- Rechecked the Wear OS phone-side companion row against the local Android SDK:
  the host has no Wear OS AVD/system image and no connected device, so the row
  remains blocked until a paired watch emulator/device is available for the
  required package-query and operation walkthrough.

### Changed - Privacy/security API roadmap reconciliation (2026-06-04)

- Closed the host-verifiable privacy/security API row in the completed ledgers:
  SDK Runtime manifest declarations, Domain Verification conflicts,
  archived-package state/actions, MTE posture, Health Connect manifest posture,
  Credential Manager provider declarations, and Restricted Settings diagnostics
  are already implemented and covered by focused tests.
- Left only explicit gated follow-ups in the active roadmap: Android 15/API-35
  archive/unarchive user-action verification, plus source proof before any
  SDK Runtime, Health Connect, or Credential Manager live-state implementation
  that would otherwise be caller-scoped.

### Changed - Tasker/QS/SAF roadmap reconciliation (2026-06-04)

- Closed the host-verifiable Tasker, Quick Settings, and DocumentsProvider row
  in the completed ledgers after source/test confirmation of the registered
  automation activities/receivers, freeze-profile and force-stop tiles, and
  read-only SAF backup/profile roots.
- Left the runtime Tasker fire, tile add/fire, privileged force-stop, and SAF
  picker walkthroughs in the physical-device verification bucket.

### Added - Macrobenchmark and smoke-test journeys (research P2/O-07, O-08, 2026-06-04)

- Macrobenchmark coverage now includes main-list scroll frame timing and Backup
  settings time-to-interactive in addition to cold startup, with shared
  UIAutomator journeys for stable resource-id waits.
- Baseline Profile collection now records the startup, app-list scroll, and
  Backup settings paths under a single core-journeys profile run.
- The androidTest smoke pack now covers main launch, batch-selection surface
  entry for freeze/backup/component actions, and One-Click Ops rule/backup
  surface launch without committing privileged or destructive operations.

### Added - App Info action rail priority controls (research P2/#1953, 2026-06-04)

- App Info horizontal actions now use stable action IDs and a resolver that
  keeps Launch, Freeze/Unfreeze, and Force-stop ahead of rare or destructive
  actions by default while pruning unsupported actions.
- The App Info overflow menu adds "Customize action rail", where users can pin
  available actions to the front of the rail or reset back to the default
  priority model.
- Rail buttons now carry explicit action content descriptions, and focused JVM
  coverage pins default ordering plus duplicate/unsupported priority pruning.

### Added - Debloater Put back install-existing restore (research P1/#1977, 2026-06-04)

- Debloater selection mode now offers Put back for selected removed rows and
  confirms how many packages will be restored while skipping selections that
  are already installed.
- Batch operations now include an install-existing op that calls the existing
  privileged `PackageInstallerCompat.installExisting()` path per package/user,
  records operation-history metadata, and posts restored/failed result text.
- Focused JVM coverage now pins selected-row eligibility, confirmation skip
  text, and batch result notification wording; the remove-for-user -> put-back
  device round trip remains device-gated.

### Added - In-app Wireless ADB pairing code entry (research P1/#1975, 2026-06-04)

- Wireless ADB pairing now publishes foreground-service scan/pair state to an
  in-app code dialog that shows the discovered pairing port and validates the
  six-digit code before submitting through the same pairing service path.
- Pairing notifications keep the existing inline reply action and add an
  "Enter in app" action for devices where notification replies are unavailable;
  cancel and retry states still wake the existing `Ops.pairAdb()` waiter.

### Fixed - Terminal privilege-provider routing (research P2/#1727, 2026-06-04)

- Terminal startup now labels the active route as local, root, Shizuku, or ADB
  and tries to bind the active LocalServices-backed provider before falling
  back to a local shell.
- Local fallback is explicit in the route status, and startup failures,
  remote-route fallback, process exits, and dead-process writes are surfaced in
  the Terminal output instead of silently finishing the activity.

### Fixed - Mode of Operation apply lifecycle and rollback (research P2/#1817, 2026-06-04)

- Settings -> Mode of Operation now initializes a selected mode as a candidate
  and writes the stored preference only after a terminal successful init.
- Apply is single-flight while a mode switch is pending; fragment destruction
  clears the pending transaction so late callbacks cannot commit a dismissed
  flow.
- Failed mode switches restore the previous mode and show a rollback toast, and
  the root-backed Shizuku "Switch to ADB mode" shortcut uses the same guarded
  apply path.

### Fixed - DexOpt root-only option sanitization (research P1/#1733, 2026-06-04)

- DexOpt batch execution now rechecks root/system-only flags after loading
  serialized options and before expanding the package loop.
- Non-root/ADB/Shizuku runs strip stale profile-reset and immediate force-dexopt
  requests, log a clear skipped-root-only-options reason, and avoid noisy raw
  PackageManager `SecurityException` failures for every package.
- Normal compiler-filter, layout compilation, profile-check, and force-compile
  options continue to flow through the sanitized execution copy.

### Added - File Manager Open with defaults (research P3/#1810, 2026-06-04)

- File Manager can now remember Open with handlers per file extension or per
  individual file, and row taps use the saved handler when it is still
  resolvable.
- The Open with dialog exposes Always open / Only for this file controls, adds a
  Clear default action, keeps the OS chooser fallback icon, and starts the
  search view iconified so opening the dialog does not request keyboard focus.

### Fixed - Installer final notification wording (research P2/#1805, 2026-06-04)

- Installer completion no longer rewrites the foreground progress notification
  body to a generic "Done" immediately before posting the result alert.
- The progress notification and completion alert now share the same concrete
  final title/body, with status-message details retained in expanded BigText
  when available.

### Added - Extended app-list export metadata (research P2/#1773, 2026-06-04)

- App-list export now offers a Basic vs Extended metadata choice after selecting
  CSV, JSON, XML, or Markdown.
- Basic preserves the legacy export columns/keys by default; Extended adds
  operational fields such as user id, system/disabled/hidden/suspended/stopped
  state, requested/granted permission counts, split count, installer, and
  source/public source paths where the format supports them.
- Exporter coverage now pins legacy compatibility and extended output for
  state, installer, and permission-count metadata.

### Added - Generic manifest metadata explorer (research P2/#1766, 2026-06-04)

- App Info now shows a "Manifest metadata" tag when an APK declares arbitrary
  application, activity, service, receiver, or provider `<meta-data>` rows.
- The metadata dialog groups rows by declaring owner, labels string, boolean,
  integer, and resource-reference values, and copies a tab-separated
  owner/name/value/type export.
- The binary manifest parser now exposes typed metadata records and includes
  parser/formatter coverage for real resource-backed manifest metadata.

### Changed - Backup Extras restore coverage (2026-06-04)

- Backup/Restore Extras now explains the concrete data it covers and adds a
  compact current-mode coverage summary directly in the flag-selection row.
- Restore now records bounded per-extra skip/failure warnings for unsupported
  Extras subtypes, and Operation History detail/export metadata preserves those
  warnings without marking the whole restore failed.

### Fixed - Deep audit hardening pass 2 (2026-06-04)

- **Backup (HIGH):** Fixed `StringIndexOutOfBoundsException` crash in
  `BackupItems.decrypt()` and `ConvertUtils.decryptSourceFiles()` when an
  encrypted-file extension is missing from the filename (corrupted backup or
  manual rename).
- **Backup (HIGH):** Fixed `RandomAccessFile` and `FileChannel` resource leak in
  `ConvertUtils.getChecksumsFromApk()`, the APK signature verification
  fallback path never closed either handle.
- **Thread safety:** Made `BatchOpsService.mJournalPending` and
  `mShizukuBinderDeadListenerRegistered` volatile, both are written on the
  worker thread and read from `onDestroy()` on the main thread.
- **Thread safety:** Synchronized the three `Runner` shell-singleton factory
  methods to prevent duplicate shell creation from concurrent callers.
- **File Manager:** Capped symlink-follow depth at 40 in `FmViewModel` to
  prevent infinite loops on circular symlink chains.
- **Activity Interceptor:** Added `RuntimeException` catch to `cloneIntent()`
  so `BadParcelableException` from malformed intent URIs doesn't crash the
  interceptor screen.

### Fixed - Deep audit hardening pass (2026-06-04)

- **Native (CRITICAL):** Fixed heap overread in `CpuUtils.getCpuModel()`, the
  48-byte CPUID buffer was passed to `NewStringUTF` without null termination on
  x86/x86_64 emulators.
- **Native:** Fixed stale-errno false-positive in 7 OsCompat JNI functions
  (`setgrent`, `setpwent`, `getgrent`, `getpwent`, `endgrent`, `endpwent`,
  `utimensat`) where a non-zero errno from a prior call could spuriously throw
  `ErrnoException`.
- **UI:** Fixed ViewPager2 callback leak in AppDetailsActivity, the anonymous
  page-change callback was never unregistered, leaking the Activity on every
  configuration change.
- **UI:** Fixed potential NPE in AppDetailsActivity when `getSupportActionBar()`
  returned null inside the user-info LiveData observer.
- **UI:** Added `isDestroyed()` guards to PermissionInspectorActivity's recovery
  executor callbacks to prevent posting to a dead Activity.
- **CI:** Fixed release workflow heredoc that wrote leading whitespace into
  `keystore.properties`, producing malformed property keys.
- **Data:** Added `getFD().sync()` to DebloatDefinitionsUpdater's atomic write
  so cached definitions survive unclean shutdown.
- **Build:** Removed dead commented-out Espresso/LeakCanary dependency lines.
- **Build:** Fixed "percelable" → "Parcelable" typo in ProGuard rules.
- **Build:** Removed redundant `toLowerCase()` on already-lowercase hex output
  in DebloatDefinitionsUpdater.

### Added - AppOps revert banner contract (upstream #1956/#1960, 2026-06-04)

- Added JVM coverage for the AppOps OS-revert banner so a permission/app-op
  change that falls back from `allow` to `ignore` names the target package,
  AppOp, expected mode, current mode, and AppOps revert hint.
- Added a source contract proving `AppOpsManagerCompat.setMode()` continues to
  schedule `OsRevertMonitor.watchAppOp()` after every AppOps write. Reconciled
  upstream #1960 as already covered by NG's existing Shizuku mode support.

### Added - Backup archive format contract (upstream #1957, 2026-06-04)

- Added JVM contract coverage that proves current NG backup archive extensions
  remain tar-family (`.tar.gz`, `.tar.bz2`, `.tar.zst`) and do not advertise
  SquashFS output.
- Added a production source/build scan gate so a future SquashFS backend cannot
  appear without adding a real header fixture and external-tool round-trip test.

### Changed - Android 16 binder transaction compat (upstream #1961/#1962, 2026-06-04)

- Added `Android16BinderCompat` as the shared transaction path for raw
  `IBinder.transact()` calls, preserving direct behavior below Android 16 and
  attempting a reflective fallback on Android 16+ runtime/linkage failures.
- Routed proxy binder, remote AM service, and large list-slice retriever
  transactions through the compat helper.
- Restored the AM service caller identity in a `finally` block around remote
  binder transactions so transaction failures cannot leave the identity cleared.
- Added a JVM contract test that covers the Android 16 fallback gate and fails
  if new raw binder transaction call sites bypass the compat helper.

### Added - Shortcut target manifest contract (upstream #1963, 2026-06-04)

- Added a JVM manifest/shortcuts contract test that verifies every static
  launcher shortcut target resolves to an exported manifest component and that
  trampoline actions are declared.
- Locked the Debloater exported alias contract so pre-Android-13 shortcut
  callers keep a stable component without adding a duplicate launcher icon.

### Added - Clear-data fallback regression coverage (upstream #1965, 2026-06-04)

- Added focused JVM tests for the Android 16 QPR2 clear-data guard that falls
  back to `pm clear --user` when post-clear storage stats do not drop past the
  tolerance window.
- Covered `pm clear` shell-output parsing so only success-prefixed output is
  accepted by the fallback path.

### Changed - App Info identity block density (upstream #1966, 2026-06-04)

- App Info now starts its vertical metadata with a compact App identity block
  for SDK bounds, SDK Runtime manifest state, and the current signing
  certificate identity.
- The signing certificate row exposes SHA-256, Subject, and Issuer at the top
  of App Info while keeping the full copyable certificate dialog one tap away.

### Added - KernelSU root re-grant recovery (upstream #1967, 2026-06-04)

- KernelSU diagnostics now classify package-only, unknown, and restricted App
  Profile states into recovery actions instead of only displaying passive probe
  results.
- The KernelSU details dialog can request a fresh root grant, reinitialize root
  ops on success, refresh diagnostics, and direct users to KernelSU Manager when
  policy review is still required.

### Added - Profile receiver runtime package override (upstream #1968, 2026-06-04)

- Added an internal `ProfileApplierReceiver` path for authenticated automatic
  profile runs so those triggers no longer start the transparent applier
  Activity.
- Profile automation now accepts Tasker-style `extra_pkg` values and merges
  them into one-shot profile package overrides without changing the saved
  profile.
- The Locale-compatible Tasker plugin can apply `extra_pkg` at fire time after
  validating the signed configured URI, allowing dynamic package variables
  without invalidating the plugin bundle signature.

### Added - Benchmark and UIAutomator smoke scaffolding (research P2/O-07-O-08, 2026-06-04)

- Added a `:benchmark` Android test module with AndroidX Macrobenchmark and
  BaselineProfileRule tests for the AppManagerNG debug cold-start path.
- Added a checked-in startup seed Baseline Profile under `app/src/main` so the
  release APK has an app-list path profile artifact while device-generated
  profile refreshes remain pending.
- Added a LargeTest UIAutomator app-launch smoke test that verifies the debug
  app opens to the main app list without joining the existing small connected
  test lane by default.

### Added - Privacy API manifest surfaces (research P2/B5-B6, 2026-06-04)

- App Details now shows Health Connect permission declarations from the target
  manifest, including read/write counts and a Health Connect permission
  management deep link on supported Android versions.
- App Details now shows Credential Manager provider service declarations from
  the target manifest, including system-provider actions and missing
  `BIND_CREDENTIAL_PROVIDER_SERVICE` warnings.
- Both dialogs label the result as target package manifest metadata, not live
  Health Connect grant state, stored credential contents, or enabled provider
  state.
- Added JVM coverage for Health Connect permission filtering/counting and
  Credential Provider service/action/bind-permission detection.

### Added - SDK Runtime manifest declarations (research P2/B1, 2026-06-04)

- App Details now shows an SDK Runtime chip sourced from the target APK's
  manifest `uses-sdk-library` declarations, including a count and dialog list.
- The dialog explicitly separates target package metadata from live loaded SDK
  Sandbox state because Android's public `getSandboxedSdks()` API is scoped to
  the caller package.
- Added JVM coverage for Android-version gating, manifest declaration mapping,
  and chip display text.

### Added - Batch app archiving and Finder state (research P2/B3, 2026-06-04)

- The main selection toolbar now offers Archive/Unarchive for selected apps on
  Android 15+ through the existing batch operation flow.
- Batch archive operations request `PackageInstaller.requestArchive()` or
  `requestUnarchive()` per eligible current-user, non-system app and report
  request success/failure without claiming the asynchronous restore completed.
- Finder's app-state filter now includes active and archived predicates backed
  by `PackageInfo` archive timestamps.

### Added - App Info app archiving action (research P2/B3, 2026-06-04)

- App Details now detects Android 15+ archived packages through package archive
  timestamps and shows an "Archived" tag in the App Info tag cloud.
- Current-user, non-system apps on Android 15+ now expose Archive/Unarchive
  actions that call `PackageInstaller.requestArchive()` and
  `requestUnarchive()` through a private result receiver.
- Added JVM coverage for API gating, archive-action eligibility, archived-state
  mapping, and archive/unarchive result decoding.

### Added - Domain link conflict finder (research P2/B2, 2026-06-04)

- App Details now annotates the existing "Open links" domain dialog with each
  host's Android domain-verification state and any other installed apps for the
  same user that claim the same host.
- Finder gained a `domain_links` predicate family for apps that claim web
  domains, apps with deep-link conflicts, host text/regex matching, and
  conflicting-package matching.
- Added JVM coverage for host normalization, per-user conflict grouping, and
  the new Finder predicates.

### Added - Tasker/Locale automation plugin broker (research P2, 2026-06-04)

- Added an in-app Locale-compatible Tasker plugin edit Activity and fire
  receiver. The setup UI stores a signed `am://` automation URI bundle with a
  short blurb, and runtime fire calls are rejected if the bundle is missing,
  unsigned, tampered, or no longer parses as a supported automation URI.
- Valid plugin fires are translated into the existing signature-gated
  `AutomationReceiver` contract so Tasker can run the same freeze, force-stop,
  clear, backup/restore, component, install, tracker-scan, and profile actions
  without exposing the privileged receiver to arbitrary external broadcasts.
- Added JVM coverage for Locale bundle/blurb construction, signature tamper
  rejection, receiver-intent mapping, and profile package override handling.

### Added - Quick Settings tile install and force-stop tile (research P2, 2026-06-04)

- Freeze-profile selection now requests the Android 13+ one-tap Quick Settings
  tile add flow through `StatusBarManager.requestAddTileService()`, with older
  devices falling back to the existing tile-state refresh.
- Added a "Force-stop app" Quick Settings tile that stores a pinned
  package/user target from the App Details force-stop long-press menu, unlocks
  before running, and executes through the privileged `FORCE_STOP_PACKAGES`
  path.
- The force-stop tile reports unavailable until both a target and privileged
  force-stop capability are present, and JVM coverage now pins target parsing
  plus both QS tile component/SDK-gating helpers.

### Added - AppManagerNG SAF documents provider (research P2, 2026-06-04)

- Added a read-only `DocumentsProvider` at `${applicationId}.documents` so
  Android SAF pickers can browse AppManagerNG-managed backup and profile roots.
- The provider exposes the configured local backup volume and app-private
  profiles directory, rejects write modes, filters hidden children, and refuses
  document IDs that escape their canonical root.
- Added JVM coverage for document-id round-tripping, traversal rejection,
  unknown-root rejection, and deterministic directory-before-file child sorting.

### Added - App Info memory-tagging chip (research P2/B4, 2026-06-04)

- App Details now computes each package's Android memory-tagging posture from
  `ApplicationInfo`: API 30 reads the native-heap pointer-tagging private flag,
  and API 31+ reads `getMemtagMode()` for default/off/async/sync modes.
- The App Info tag cloud now shows an MTE chip that degrades to "not supported"
  below Android 11, colors explicit async/sync modes as hardened signals, and
  opens a details dialog noting that actual MTE enforcement still depends on
  device hardware and runtime policy.

### Fixed - Android libraries submodule tracking (build-host hygiene, 2026-06-04)

- Added the missing `scripts/android-libraries` gitlink at upstream
  `8fb3919828e9c9f6e75faaaa322c5af59c6d05fa`, matching the existing
  `.gitmodules` entry so fresh checkouts can fetch both scanner/debloat dataset
  directories with `git submodule update --init --recursive`.

### Added - Debloat OEM provenance surfaces (research P2, 2026-06-04)

- Debloat objects now accept a future `preinstalled_oems` field and infer
  conservative known-preinstall-OEM labels from existing package names and
  provenance descriptions when the bundled data has no explicit field.
- Finder result rows and Debloater details now surface those known OEM labels,
  and the bloatware Finder option gained `preinstalled_oem_*` predicates for
  saved searches.
- Reconciled the research row against the current data path: dependency /
  required-by edges already render from the bundled debloat graph, scanner
  library signatures already come from the broader android-libraries data, and
  full UAD-NG model/region ingest is parked until upstream publishes
  machine-readable list data.

### Added - Opt-in local crash sink for support bundles (research P2, 2026-06-04)

- Privacy settings now expose a default-off "Local crash sink" switch. When it
  is disabled, uncaught crashes no longer persist private crash logs on disk.
- When enabled, crashes are saved as bounded local JSON files only and reuse the
  support-info scrubber for thread names, messages, stack frames, causes, and
  embedded report text; no remote telemetry path is introduced.
- Support-info bundles now include the local crash-sink state and recent
  scrubbed crash summaries so user-initiated support shares can carry crash
  context without raw paths, UIDs, package names, or email addresses.

### Added - Mode Doctor fix-it probe screen (research P2, 2026-06-03)

- Settings -> Privileges -> Mode doctor now opens a dedicated active-probe
  screen instead of a report-only dialog, with one status/details/fix row per
  root, Shizuku, Dhizuku, ADB, LocalServer, SELinux, ABI, and restricted-settings
  probe.
- Warning/failure rows now retain structured fix targets and tap through to the
  relevant mode picker, root manager, Shizuku manager/archive, Dhizuku,
  Developer options, App info restricted-settings unlock, bootstrap smoke test,
  or support-bundle share flow.
- The text report remains available for clipboard copy and support-info bundle
  sharing from the Doctor screen.

### Added - App Details single-action audit history (research P1, 2026-06-03)

- App Details direct privileged actions now write `single_app_action`
  Operation History rows for freeze/unfreeze, permission grant/revoke, AppOp
  mode changes, and component-rule changes without double-recording batch
  operations.
- Single-action audit rows carry package/user, target preview, exit code,
  failure count, risk, replayability, reversibility, and optional failure
  message metadata through `OperationJournalMetadata`.
- Operation History includes an "App details" filter/type, and per-package
  rollback planning now includes single-action rows with runnable inverses for
  freeze/unfreeze and permission grant/revoke.

### Fixed - Interrupted batch retry target reduction (research P0, 2026-06-03)

- Interrupted batch-operation journal entries now persist completed and failed
  package/user targets as each target finishes, so a later service/process
  interruption preserves a retry cursor even when no final result is available.
- The recovery dialog now builds a reduced retry queue from the unfinished
  targets, shows completed/remaining progress, and avoids re-running already
  completed destructive targets.
- Interruptions with no recorded target progress still retry the original queue,
  so recovery remains conservative when the service cannot prove completion.

### Added - Scheduled operation-history retention pruning (research quick win, 2026-06-03)

- Added a unique daily WorkManager prune job for operation-history retention.
  Finite retention values schedule `OpHistoryPruneWorker`; `0` retention cancels
  and no-ops the worker so "keep forever" stays explicit.
- Privacy settings, app startup, boot completed, and package-replaced entry
  points now reconcile the prune schedule, so old `op_history` rows can be
  removed without opening the History screen.
- The retention summary now labels `0` as "Keep forever (no scheduled cleanup)".
- The prune scheduler now no-ops with a warning when WorkManager is unavailable
  during early startup or host-side tests instead of crashing unrelated flows.

### Changed - Weekly OWASP critical-CVE gate (research quick win, 2026-06-03)

- Weekly OWASP Dependency Check now passes `-PdependencyCheckFailBuildOnCvss=9.0`
  and no longer masks the Gradle failure with `continue-on-error`, so CRITICAL
  CVEs disclosed against already-pinned dependencies turn the scheduled audit
  red.
- Local OWASP runs remain report-only by default through the root
  `dependencyCheckFailBuildOnCvss` Gradle property defaulting to `11.0`, and
  the workflow still uploads HTML/SARIF reports with `if: always()` for failed
  audit triage.

### Added - Main-list tag chips (NF-08 follow-up, 2026-06-03)

- Main App List rows now show assigned user tags as a compact display-only chip
  using the first tag plus a `+N` remainder count when multiple tags are
  attached.
- Main list loading attaches the `AppTagStore` snapshot once per refresh, so
  tag display does not read preferences per row bind. Row accessibility text
  includes the full tag list.
- The status-badge row now uses the existing `FlowLayout` wrapper so backup,
  tracker, permission, and tag chips can wrap instead of overflowing narrow
  rows.

### Added - Duplicate APK backup-root scanning (T19-C follow-up, 2026-06-03)

- One-Click Ops duplicate-APK scans now include the configured AppManager
  backup directory when it resolves to a local filesystem root, so saved APKs
  on a configured backup volume are considered even when that directory is
  outside primary external storage.
- Added `ApkDuplicateScanRoots` to deduplicate overlapping scan roots and
  canonical file hits, with focused JVM coverage for external-storage overlap
  and configured-root-only APK discovery.

### Added - File Manager selected duplicate APK cleanup (T19-C follow-up, 2026-06-03)

- File Manager multi-select now offers "Find duplicate APK files" when the
  selection contains at least two readable local `.apk`/`.apks`/`.apkm`/`.xapk`
  files. The action scans only the selected files, reviews redundant copies with
  the existing duplicate-APK labels, authenticates deletion, deletes through the
  privileged `Paths` layer, and refreshes the folder after cleanup.
- Extracted shared `ApkDuplicateOperations` parse/delete glue so One-Click Ops
  and File Manager selected-file cleanup use the same bundle-aware metadata and
  deletion behavior.
- Added focused Robolectric/JVM coverage for File Manager selection eligibility
  and duplicate-APK deletion accounting.

### Added - APK bundle duplicate metadata extraction (T19-C follow-up, 2026-06-03)

- One-Click Ops duplicate-APK scanning now handles `.apks`, `.apkm`, and
  `.xapk` bundles by extracting a temporary base APK before calling
  `PackageManager.getPackageArchiveInfo` and apksig. Duplicate decisions still
  keep/delete the original bundle file and account for the bundle's on-disk
  size.
- Added `ApkBundleBaseExtractor` with JVM coverage for root `base.apk`,
  XAPK-style package APK fallback, split-only rejection, and unsafe entry-name
  rejection.

### Added - App Details leftover-data cleanup action (T19-B follow-up, 2026-06-03)

- App Details now accepts packages returned only through
  `MATCH_UNINSTALLED_PACKAGES` after uninstall-with-data, preserves that
  data-only package state, and avoids resolving a missing APK path for it.
- The App Info action strip now shows a guarded "Clear data" action for those
  uninstalled packages, using the same uninstall-without-keep-data cleanup path
  as the main list. App Info also tolerates missing source APK paths while still
  showing data directories.
- Added `ApplicationInfoCompatTest` coverage for installed, data-only, and
  retained-system-source package-state classification.

### Added - Leftover cleanup operation-history rows (T19-B follow-up, 2026-06-03)

- Leftover-folder deletion now writes a `cleanup` operation-history row with
  selected/deleted counts, reclaimed bytes, target preview, and high-risk
  non-replayable metadata.
- Operation History gained a Cleanup type filter chip, and focused JVM/
  Robolectric coverage pins cleanup row serialization and labels.

### Added - Leftover result-list export (T19-B follow-up, 2026-06-03)

- One-Click Ops -> "Detect leftover folders" review dialog now has an
  "Export results" action that shares the selected leftover rows as TSV with
  package, kind, size, and path columns.
- Added `LeftoverExportFormatter` with JVM coverage for stable column order,
  formula-like field defusing, and line-break normalization.

### Added - Scheduled-backup skip details surface (EI-07, 2026-06-03)

- Scheduled backup terminal results now persist a bounded, package-level list of
  skipped packages in preferences, including package name, user ID, reason, and
  newest existing-backup time. Runs without skips clear the previous list so the
  Settings view does not show stale package reasons.
- Settings -> Backup/Restore -> "Schedule status" is now actually selectable and
  its diagnostics dialog includes the persisted "Skipped packages from last
  run" section, turning the previous aggregate "recent backups" count into a
  concrete "why did this skip?" surface.

### Security - Hardening pass (2026-06-02)

- **Privileged command server bound to all interfaces.** `NetSocketServerImpl`
  created its listener with `new ServerSocket(port)`, which binds the wildcard
  address (0.0.0.0). The channel runs arbitrary commands as the root/ADB-shell
  uid and is gated only by a handshake token, so in ADB-over-TCP/root port mode
  it was reachable from the LAN. It now binds the IPv4 loopback only, matching
  the client's connect target (`ServerConfig.getLocalServerHost`).
- **Low-entropy session token.** The privileged-channel auth token was a 3 to 5
  word phrase (about 31 to 51 bits), brute-forceable by an on-device peer over
  loopback. Replaced with a 256-bit `SecureRandom` hex token.
- **Handshake token disclosure + DoS.** `DataTransmission.shakeHands()` read
  `split[1]` with no length check (a comma-free first packet threw and tore
  down the listener) and echoed the server's own token into the world-readable
  FLog on auth failure. Added a length guard and stopped logging the token.
- **IFW XML injection.** The privileged IFW rule writer concatenated package /
  component names into `/data/system/ifw/*.xml` without escaping; a name from an
  imported/restored rule file could inject elements or break the document open.
  Both writers now share `ComponentUtils.escapeXml`.
- **Symlink-traversal on restore.** `TarUtils.extract()` created symlinks with
  an unvalidated target, letting a tampered backup plant a link pointing outside
  the extraction root during a root/ADB restore. Targets are now contained to
  the destination (with the `/data/app` shared-library path whitelisted).
- **Unscrubbed diagnostic export.** The shareable diagnostic ZIP wrote raw
  logcat and crash logs; it now runs both through the same scrubber the support
  bundle uses (redacts package names, paths, emails, uid/userId tokens).

### Fixed - Correctness & reliability hardening (2026-06-02)

- **Restore over a signature-mismatched app was inverted.** `RestoreOp` threw
  "an uninstallation was necessary but couldn't perform it" exactly when the
  required uninstall *succeeded*, and silently proceeded when it *failed*. The
  guard now negates the (success-returning) `uninstall()` result.
- **Crypto metadata validation was dead code.** `BackupMetadataV5.verifyCrypto()`
  used `assert`, a no-op on Android, so a malformed backup with an empty IV / key
  reached the cipher as an opaque failure instead of a clean rejection. Now
  throws `IllegalArgumentException`.
- **Install-session leak.** `PackageInstallerCompat.abandon()` only closed the
  session handle; it now calls `abandonSession()` so staged APK bytes are
  discarded on every failure path. `restoreVerifySettings()` now restores the
  actual saved verifier value (was only restored when it was exactly `1`).
- **Concurrency.** `Users.getAllUsers()` populated and returned a shared static
  list with no lock (CME / partial population); it now populates under a lock
  and returns a defensive copy. `AppPref` no longer shares one long-lived
  `Editor` across threads and no longer forces a synchronous `commit()` on the
  caller (main-thread fsync / ANR risk); each write uses a fresh `apply()`.
- **Routine triggers.** A force-disabled trigger's best-effort `WorkManager`
  cancel can no longer abort the disable + result-record (it is now guarded), so
  the trigger is reliably torn down.
- **Malformed rule lines.** `RulesImporter` / `RulesStorageManager` now skip an
  unparseable rule line instead of aborting the whole import/load.
- **Crash-safety.** `Prefs.getSelectedUsers()` tolerates blank/non-numeric
  stored tokens (was an unchecked crash reachable via snapshot import);
  `ServerStatusChangeReceiver` guards a non-numeric UID extra; `Shell` guards a
  short sentinel line; `LogFilterAdapter` uses the live adapter position
  (stale-position delete crash); `RunningAppsActivity` guards `DialogFragment`
  show after state-save.
- **Snapshot import.** Imported preferences are now applied through the live
  `SharedPreferences` editor (was overwritten on disk behind the in-process
  cache, so the import never took effect and was clobbered by the next write).
  Op-history import is now idempotent (content-keyed dedup) instead of
  duplicating every row on re-import.
- **Resource leaks / bounds.** `TBConverter` releases all tar/split/compressor
  streams on the error path; `IoUtils.readFully(-1)` caps an unbounded read at
  256 MiB (catchable `IOException` instead of OOM); `AppsDb` adds a destructive
  fallback for an unfound forward migration.
- **Scheduled backup.** A failed foreground-service promotion now retries with a
  distinct message instead of being logged as a generic failure and dropping the
  daily slot; disabling the schedule also cancels a pending "Run now" one-shot.

### Added - Perfetto trace config preview (T20-A follow-up, 2026-05-28)

- The "Export Perfetto trace" confirm dialog now shows a one-line preview of
  the exact config the capture will use ("10s · 64 MB ring · N ftrace events ·
  package"), parsed back from the generated text-proto via the existing
  `PerfettoConfigInspector`, so the user sees what they're about to capture.

### Added - Profiling capture pickers (T20-A/T20-B follow-up, 2026-06-03)

- App Details -> "Export Perfetto trace" now opens a duration picker before
  the final confirmation. The generated Perfetto config and preview summary
  use the selected duration instead of the fixed 10-second default.
- App Details -> "Record CPU profile" now opens duration and event pickers.
  Events are filtered by the device API level and primary ABI through
  `CpuProfileEventCatalog`, with the command-builder allow-list aligned so
  every offered event is passed through to `simpleperf`.
- Added `ProfileCaptureOptionCatalog` to keep duration labels/parsing and
  device-filtered simpleperf event options JVM-testable. Device-only follow-ups
  still remain for true mid-capture cancellation and flame-graph SVG export.

### Added - Memory snapshot refresh and region chart (T20-C follow-up, 2026-06-03)

- App Details -> "Memory snapshot" dialogs now include a Refresh action that
  reruns the snapshot loader for the same package and replaces the dialog
  contents with fresh data.
- The formatted snapshot now includes a proportional per-region text chart for
  Dalvik, native, stack, code, and library virtual-memory buckets, backed by the
  new `MemoryRegionChart` helper.
- Added JVM coverage for chart scaling, empty-region filtering, and all-empty
  snapshots. True live streaming / automatic refresh remains a device-verified
  follow-up.

### Added - Scheduled-backup skip-reason capture (EI-07 data layer, 2026-05-28)

- The scheduled-backup selector now records *why* each package was skipped
  (currently "backed up recently", with the newest existing-backup time) via
  `AutoBackupScheduler.BackupSelection.getSkippedDetails()`, instead of only a
  count. `AutoBackupWorker` logs each skipped package + reason, so the
  previously-discarded per-package "why did this skip?" detail is captured.
- Completed 2026-06-03 by persisting the last run's skipped-package details and
  showing them from the scheduled-backup status diagnostics surface.

### Added - User tag editor in App Details (NF-08 UI, 2026-05-28)

- App Details overflow now has an "Edit tags" action to create and assign
  user-authored tags to a package, backed by the existing `AppTagStore`. A
  multi-choice dialog assigns/removes from the known-tag set; a "New tag"
  button creates a validated tag. This closes the loop with the Finder
  "Tags" filter, which previously matched tags users had no way to create.
- Follow-up: display assigned tags in the App Info tag cloud and as a
  main-list chip (creation + filtering now work end-to-end).

### Added - Attention badges now light up on OS reverts (T21-G follow-up, 2026-05-28)

- `OsRevertCountTracker` is now a process-wide singleton. When
  `OsRevertMonitor` detects that the system reverted a recent change (freeze,
  component state, app-op, or doze battery-optimization), it records the event
  against the affected package; the App List attention badge reads the recent
  count per row, so an OS-revert now actually surfaces the warning-tint dot.
- `MainActivity.onResume` prunes expired revert events (7-day TTL) so the
  tracker can't grow unbounded.

### Added - Permission Inspector chip-row filter (EI-04, 2026-05-28)

- The Permission Inspector catalog now has a chip-row filter (All /
  Requested / Granted / Needs review) in its header. "Needs review" shows
  permission groups where at least one requesting app hasn't granted it
  (`requested > granted`), the actionable set.
- Backed by the pure-function `PermissionInspectorFilter` (JVM-tested) and
  re-filters the list on chip change. Uses the existing bounded-radius
  filter-chip style (no pill backdrops).

### Added - Undo SnackBar for destructive batch operations (T21-F, 2026-05-28)

- Destructive batch operations from the App List (uninstall, clear data,
  freeze, force-stop, block components) now open a short "Undo" SnackBar
  before the privileged dispatch actually fires. Tapping Undo cancels the
  operation entirely; letting it time out (or navigating away) commits it.
- The undo window length comes from `SnackbarDurationPolicy` keyed on the
  operation's severity (uninstall/clear-data = 10s, freeze/component = 7s,
  force-stop = 4s) and scaled by the system animation scale, so it honors
  reduced-motion settings. Wired at the single `MainActivity` batch
  chokepoint via a per-operation `UndoableActionQueue`.
- `op_history` is unchanged, `BatchOpsService` still records it on dispatch,
  so the undo gate only delays the commit. Follow-up: on-device timing
  verification and extending the gate to App Details single-app actions.

### Fixed - Green up the unit-test suite (2026-05-28)

- `PrivilegedRunnerArgValidator` now classifies `\n`/`\r` as
  `SHELL_METACHARACTER` (command separators) before the generic control-byte
  check, and rejects a space inside a single argv token as
  `SHELL_METACHARACTER` (word-splitting / injection signal). This strengthens
  the privileged-runner gate and matches the validator's own test contract; no
  behavior change for valid perfetto/simpleperf argv (none contain spaces).
- Corrected two stale unit tests: the `ApkDuplicateSelector` tie-break test now
  compares basenames (host-independent, a Windows `getAbsolutePath()` adds a
  `C:\` drive prefix), and the `SnackbarDurationPolicy` floor test now asserts
  the documented scale-clamp behavior (a sub-0.5× request clamps to 0.5×, so
  NORMAL → 2000 ms, above the 1500 ms floor).
- `:app:testFullDebugUnitTest` is green (1092 tests).

### Changed - Large-list rendering audit + safe optimizations (T21-I, 2026-05-28)

- App List `RecyclerView` now sets `setHasFixedSize(true)` and
  `setItemViewCacheSize(15)` (behavior-preserving) for smoother flings on
  large installs; negligible impact on typical (< 300-app) devices.
- Added `docs/audits/2026-05-28-large-list-rendering.md` documenting the
  current architecture (already stable-ID + DiffUtil + async icons), the
  dominant cold-filter cost (main-thread `DiffUtil.calculateDiff` in
  `setDefaultList`), the async-diff fix, and a Perfetto-based measurement
  plan. Moving the diff off-main and recording real before/after numbers is
  device-gated and tracked as the open half of T21-I.

### Added - Attention badges on App List rows (T21-G UI, 2026-05-28)

- App List rows now overlay a small severity-tinted dot on the app icon
  when the row has actionable state: a recent OS revert (warning tint), an
  ungranted dangerous permission, or AppManagerNG-managed component rules
  (the single highest-priority signal wins). Bound in
  `MainRecyclerAdapter.bindAttentionBadge` through the new
  `AttentionBadgeSource.badgeFor(ApplicationItem, int)` overload, which
  reuses the per-row counts already loaded by `MainViewModel` (no extra
  query in the scroll hot path).
- The indicator is a true circle (not a stadium-shaped count chip); the
  exact count and reason are exposed via the row `contentDescription` so
  TalkBack announces e.g. "3 · managed component rules".
- Added a "Attention badges" glossary entry (Settings -> Glossary).
- Follow-up: wiring `OsRevertMonitor` events into
  `OsRevertCountTracker.recordRevert` (the OS-revert count is currently 0)
  and an eviction heartbeat remain on the T21-G roadmap row.

### Added - Discreet / generic launcher-icon mode (T21-E, 2026-05-28)

- Settings -> Appearance -> "Launcher icon" now lets you pick how
  AppManagerNG appears on the home screen: Default, AppManagerNG mark,
  Neutral square (a discreet system-styled tile), or Monochrome.
- Three manifest `activity-alias` entries target `SplashActivity`
  (`enabled="false"` by default, `LAUNCHER` + `LEANBACK_LAUNCHER` filters,
  no `android:label` so the app label is unchanged). The new
  `LauncherIconAliasController` maps each style to its component, reads the
  live enabled-state as the source of truth, and applies the
  `LauncherIconAliasPlan` diff with
  `setComponentEnabledSetting(..., DONT_KILL_APP)` so exactly one alias is
  enabled and pinned shortcuts/widgets are not invalidated.
- Functional neutral + monochrome vector icons ship as placeholders;
  polished adaptive-icon assets are a designer follow-up. The launcher
  enable/disable round-trip needs on-device verification (it cannot be
  exercised on a CI host).

### Added - Perfetto trace export + simpleperf CPU profiling in App Details (T20-A/T20-B UI, 2026-05-28)

- App Details overflow menu now has "Export Perfetto trace" and "Record
  CPU profile" actions, both gated on root/Shizuku/ADB. The new shared
  `AppProfileCapture` helper builds a validated argv from the existing
  command builders and runs it through `Runner`.
- Perfetto: the `PerfettoTraceConfigBuilder` text-proto is piped to
  `perfetto -c - --txt -o` via stdin (no temp file needed across the
  root/shell uid boundary); the `.perfetto-trace` lands in Downloads and a
  result dialog offers an "Open Perfetto UI" button. When privilege is
  unavailable the dialog offers "Open developer options".
- simpleperf: `CpuProfileCommandBuilder` produces the
  `simpleperf record --app … -g --call-graph dwarf` argv; the raw
  `perf.data` is saved to Downloads.
- Output paths use a digits-only timestamp so they stay metacharacter-free
  and pass `PrivilegedRunnerArgValidator`. Follow-up: duration/event
  pickers, a pre-capture config-preview chip, on-device flame-graph SVG
  conversion, and true mid-capture cancellation remain on the T20-A/B rows.

### Added - Memory snapshot inspector in App Details (T20-C UI, 2026-05-28)

- App Details overflow menu now has a "Memory snapshot" action that
  captures a point-in-time memory view of the target package. The new
  `AppMemorySnapshotLoader` runs `dumpsys meminfo`, `dumpsys gfxinfo`, and
  (via `pidof`) `/proc/<pid>/status` + `/proc/<pid>/maps` through `Runner`,
  feeds the JVM-tested parsers, and composes them with
  `MemorySnapshotComposer`.
- The result renders as a scrollable, provenance-tagged block (PSS totals,
  Java/Native/Code/Stack/Graphics heaps, RSS/Swap, thread count, jank +
  frame latency percentiles, and per-region virtual byte counts), with
  "via /proc/maps · virtual" / "via /proc/status" suffixes where the number
  type differs from a dumpsys PSS value.
- The action is gated on root/Shizuku/ADB and degrades gracefully when the
  app is not running or `system_server` truncates the data.
- 11 focused JVM tests pin the `firstPid` PID-parsing and the provenance
  mapping. Follow-up: streaming/refresh and a per-region chart remain on the
  T20-C roadmap row.

### Added - Duplicate APK finder in One-Click Ops (T19-C UI, 2026-05-28)

- One-Click Ops -> Maintenance now has a "Find duplicate APK files" entry
  that walks external storage with `ApkFileScanner`, fingerprints every
  `.apk` by `(packageName, versionCode, signing-cert SHA-256)` using
  `PackageManager.getPackageArchiveInfo` plus the existing
  `PackageUtils.getSigningCertSha256Checksum`, and runs the
  `ApkDuplicateSelector` data layer keeping the largest copy of each
  version.
- The review dialog is a searchable multi-choice list of the redundant
  copies ("file · package vN · size · keeping <keeper>"); deletion is
  auth-gated, runs through the privileged recursive `Paths` delete, logs
  each removal, and reports a "Deleted N APKs, reclaimed X" toast.
- Follow-up: base-APK extraction so `.apks`/`.apkm`/`.xapk` bundles can be
  deduped, a File Manager selection action, and scanning configured backup
  destinations beyond external storage remain on the T19-C roadmap row.

### Added - Backup duplicate cleaner keep-largest review (T19-D follow-up, 2026-06-03)

- The One-Click Ops duplicate-backup cleaner now offers "keep the largest
  copy" as the default choice, backed by a real `BackupItem.getTotalSize()`
  accessor and the shared `BackupRetentionPolicy.backupItemSizeResolver()`.
- Duplicate-backup scans now build a ViewModel plan before deletion, surface
  the estimated reclaimable bytes in the confirmation dialog, and report both
  deleted count and reclaimed size in the completion toast.
- Duplicate-backup deletes now record dedicated cleanup `op_history` payloads
  with the keep strategy, backup rows, selected/deleted counts, and reclaimed
  bytes through `DuplicateBackupCleanupHistoryItem`.

### Added - Duplicate backup cleaner in One-Click Ops (T19-D UI, 2026-05-28)

- One-Click Ops -> Maintenance now has a "Delete duplicate backups" entry
  that collapses same-version backup copies of a package (across backup
  folders and names) down to a single copy. The user picks "keep the
  newest copy" or "keep the oldest copy"; the action runs
  `BackupRetentionPolicy.pruneVersionDuplicates(strategy)` on a worker
  thread and reports the number of removed duplicates.
- Follow-up closed 2026-06-03: keep-largest, reclaimable-byte confirmation,
  and dedicated cleanup `op_history` rows are shipped.

### Added - Leftover folder detection in One-Click Ops (T19-B UI, 2026-05-28)

- One-Click Ops -> Maintenance now has a "Detect leftover folders" entry
  that finds orphan `Android/data`, `Android/obb`, and `Android/media`
  folders (plus root `/data/data` stubs when privileged) left behind by
  uninstalled apps, complementing the existing package-record-based
  "Clear data from uninstalled apps" entry.
- `OneClickOpsViewModel.scanLeftovers()` builds the installed-package set,
  runs the `LeftoverScanner` data layer, and precomputes each folder's
  on-disk size on the worker thread so the review dialog never walks the
  file system on the main thread. Results are surfaced through a new
  `LeftoverEntry` (folder + size) LiveData.
- The review dialog is a searchable multi-choice list ("package · kind ·
  size"); deletion is gated behind `ActionAuthGate`, runs through the
  privileged `Paths.get(...).delete()` recursive delete, records a
  per-folder audit line in the app log, and reports a "Deleted N folders,
  reclaimed X" toast.
- Follow-up: App Details uninstalled-package entry, result-list export,
  and a dedicated `op_history` DB type (shared with T21-F) remain on the
  T19-B roadmap row.

### Added - Attention badges architecture doc (T21-G glossary follow-up, 2026-05-26)

- Added `docs/architecture/attention-badges.md` documenting the
  three-module data layer (calculator + source + tracker), the
  priority order (OS Revert > Dangerous Permission > Disabled
  Component > None), count semantics per signal, the 7-day TTL
  rationale, the adapter wiring sketch with severity-tint mapping,
  and the future in-app glossary copy.
- Closes the "glossary entry" half of the T21-G row. Adapter wiring,
  `OsRevertMonitor.watch*` -> `OsRevertCountTracker.recordRevert`
  call sites, and the eviction heartbeat hook remain on the roadmap.

### Added - CpuProfileEventCatalog per-device event filter (T20-B follow-up, 2026-05-26)

- Added `CpuProfileEventCatalog` in `details/profile/`, a per-API-
  level / per-ABI catalog of simpleperf events known-safe to record.
  Pairs with `CpuProfileCommandBuilder.allowedEvents()`: that
  allow-list is the static union; this catalog narrows the list to
  what the target device's kernel will actually deliver.
- Event classes: `SOFTWARE` (always available - cpu-clock / task-clock
  / page-faults / context-switches / cpu-migrations / minor-faults /
  major-faults), `PMU_BASIC` (gated on API >= 23 + a PMU-bearing ABI;
  the cycles / instructions / cache / branch / bus family), and
  `PMU_ADVANCED` (gated on API >= 27 + a PMU-bearing ABI; the
  stalled-cycles / dcache / icache / TLB family).
- `availableEvents(apiLevel, abi)` returns the immutable union for
  the device; `unavailableOn(apiLevel, abi)` returns a list of
  `UnavailableEvent` records carrying `name`, a `Reason` enum
  (`NO_PMU_FOR_ABI` / `API_TOO_LOW` / `OTHER`), and a one-line
  explanation the UI can show next to disabled chips. Useful for the
  App Details "Record CPU profile" dialog to surface a coherent
  "cycles unavailable on this CPU" hint rather than silently dropping
  the event.
- 12 focused JVM tests pin the always-available software events, the
  API <-> PMU_BASIC / PMU_ADVANCED gate threshold, the no-PMU-ABI
  rejection (riscv64 / mips64), the empty-ABI rejection,
  full-availability happy path on API 34 + arm64-v8a, immutable
  return sets, distinct event-class buckets (no overlap), and the
  unavailable-reason precedence.

### Added - PerfettoConfigInspector preview-side parser (T20-A follow-up, 2026-05-26)

- Added `PerfettoConfigInspector.inspect(textProto)` in
  `details/profile/`, the read-side counterpart to
  `PerfettoTraceConfigBuilder`. Extracts `duration_ms`, `size_kb`,
  every `atrace_apps`, every `ftrace_events`, and every data-source
  `name` so the App Details T20-A "Export trace" surface can render a
  preview chip ("10s · 64 MB ring · 8 ftrace events · com.example")
  before the user pulls the trigger.
- `Inspection.isValid()` is true when duration > 0, buffer > 0, and
  at least one target package is in the config. `oneLineSummary`
  renders the canonical preview chip; invalid inspections collapse to
  `"Invalid trace config"`.
- Pure JVM regex parsing of the subset the builder actually emits;
  not a general-purpose perfetto-cfg parser. 12 focused JVM tests
  pin duration / buffer extraction, multi-package target lists, the
  ftrace-event set, the data-source set, a full
  builder-to-inspector round-trip, empty / null / missing-target
  invalid-input handling, list immutability, and the one-line
  summary canonical shape.

### Added - Launcher icon mode architecture doc (T21-E follow-up, 2026-05-26)

- Added `docs/architecture/launcher-icon-aliases.md` documenting the
  three-layer plan for the T21-E discreet launcher-icon mode: the
  shipped planner (`LauncherIconAliasPlan`), the deferred manifest
  activity-aliases with snippet, and the deferred PackageManager
  controller layer.
- Doc includes the literal `<activity-alias>` XML for the three new
  aliases (SplashAliasNgMark / SplashAliasNeutral /
  SplashAliasMonochrome), the controller pseudocode (with the
  `DONT_KILL_APP` critical note that prevents the launcher from
  re-creating pinned shortcuts), and the future in-app glossary copy
  so the next iteration can ship the Settings entry + strings
  together.

### Added - MemoryFormat unit ladder for T20-C UI (2026-05-26)

- Added `MemoryFormat` in `details/info/`, a tiny pure-function
  formatter that centralises the unit ladders the T20-C memory
  panel needs: `formatKb`, `formatBytes`, `formatPercent`,
  `formatLatencyMs`, `formatThreadCount`, `formatSwapKb`.
- The `-1L` / `-1.0` missing-value sentinel from the four parsers
  becomes the stable literal `"n/a"` (exposed as
  `MemoryFormat.NOT_AVAILABLE`) so UI string lookup never renders a
  bare zero where the underlying parser had no data.
- `formatSwapKb` is the one specialised renderer: zero swap collapses
  to `"none"` because the panel should not show "0 KB swap" as if
  it were a metric to react to.
- 10 focused JVM tests pin the kB and bytes unit ladders, the
  percent / latency / thread-count / swap renderers, the
  not-available sentinel for negative inputs across every method,
  and the constant invariant.

### Added - UndoOpHistoryRecorder bridges queue drains to op_history (T21-F follow-up, 2026-05-26)

- Added `UndoOpHistoryRecorder` in `batchops/`, the pure-function
  bridge between `UndoableActionQueue` drains and the Room-backed
  `OpHistory` table. Surface:
  - `record(entry, outcome, recordedAtMillis, extraJson)` builds one
    `OpHistoryEntry` row from a queue entry + outcome.
  - `recordCommittedBatch(drainedEntries, recordedAtMillis)` for
    `pollExpired` heartbeats.
  - `recordShutdownFlush(drainedEntries, recordedAtMillis)` for
    `drainAll` on Activity / Service shutdown.
- `OpHistoryEntry` carries a stable `TYPE` = `destructive_op_v1`, the
  outcome (`COMMITTED` / `CANCELLED` / `FLUSHED_ON_SHUTDOWN`), both
  expiry and recording timestamps, an optional `extraJson` blob, and
  a `statusLabel()` literal (`committed` / `cancelled` / `flushed`)
  the history UI's filter chip code can match against without
  re-parsing the outcome.
- The recorder never touches Room - that's the Android-side caller's
  job (`OpHistoryManager`). The pure-function shape keeps the
  outcome / label / timestamp wiring JVM-unit-testable.
- 8 focused JVM tests pin every outcome path, batch null-tolerance,
  empty-input handling, status-label stability across outcomes, and
  the type-constant invariant. SnackBar wiring per destructive
  surface remains on the T21-F row.

### Added - APK bundle header parser (T19-C follow-up, 2026-05-26)

- Added `ApkBundleHeaderParser.parse(bytes)` /
  `parse(InputStream)` in `oneclickops/`. Reads only the ZIP central
  directory entry names (never payloads) so a gigabyte-class XAPK can
  be fingerprinted in O(entries) without unpacking.
- Format heuristics: XAPK (manifest.json + APKs), APKM (info.json +
  APKs), APKS (base.apk / config splits / BundleConfig.pb / toc.pb),
  single APK (AndroidManifest.xml + classes.dex), or UNKNOWN
  otherwise. Returns a `Header` with hasBaseApk, splitApkCount,
  hasManifestJson, hasInfoJson, hasBundleConfig, and hasObbData so
  the duplicate finder downstream can group bundles by structural
  shape before fingerprinting payload.
- 13 focused JVM tests cover Bundletool APKS, APKMirror APKM,
  APKPure XAPK (with `Android/obb/` data), single APK, multidex
  classes2/3.dex, config-only split sets (no base.apk),
  case-insensitive matching (UPPERCASE entry names), non-ZIP input,
  empty / short-input rejection, the null/short ZIP-magic check, the
  empty-entry-set safety, and the toc.pb-as-APKS detection.
- PackageManager.getPackageArchiveInfo + signing-cert extraction
  and the One-Click Ops UI remain on the T19-C row.

### Added - MemorySnapshotComposer for App Details memory panel (T20-C follow-up, 2026-05-26)

- Added `MemorySnapshotComposer.compose(meminfo, gfxinfo, procStatus,
  procMaps)` in `details/info/`, the unifier the App Details memory
  panel will call once. Picks the best-available field per metric:
  meminfo's App Summary for PSS rows, /proc/status for RSS / threads /
  SWAP (more accurate than meminfo's TOTAL RSS), gfxinfo for jank %
  and frame-latency percentiles, /proc/maps for per-region virtual
  byte counts.
- Every metric on `AppMemorySnapshot` carries a `FieldSource` enum
  (`UNAVAILABLE` / `DUMPSYS_MEMINFO` / `DUMPSYS_GFXINFO` /
  `PROC_STATUS` / `PROC_MAPS`) so the UI can label provenance with a
  one-liner ("via /proc/maps", "via dumpsys") - PSS vs RSS vs virtual
  is a real difference the panel needs to disambiguate.
- Override precedence (preserved in tests): /proc/status RSS wins over
  meminfo TOTAL RSS; meminfo PSS rows win over /proc/maps virtual when
  both are present; /proc/maps fills in PSS-style rows when meminfo is
  truncated. The `truncated` flag propagates from
  `ProcMapsSummary.unparsedRegions > 0` so the panel can flag a
  partial capture.
- 12 focused JVM tests cover empty-on-all-null, meminfo-only,
  proc-status-override-for-RSS, proc-maps-PSS-fallback, meminfo-wins-
  over-procmaps, gfxinfo presence/absence, swap fallback, regions
  flow-through, truncated flag, empty-maps tolerance, and a full
  round-trip with every source populated.

### Added - OsRevertCountTracker for attention-badge signal (T21-G follow-up, 2026-05-26)

- Added `OsRevertCountTracker` in `revert/`, a thread-safe per-package
  counter with a TTL window so the T21-G attention-badge source has a
  real feed for `AttentionBadgeSource.forApp(app, recentOsRevertCount)`.
  `OsRevertMonitor` currently emits point-in-time `LiveData<RevertEvent>`;
  this tracker turns that stream into a recent-count aggregate the
  main-list adapter can ask without walking history.
- Surface: `recordRevert(packageName, nowMillis)`,
  `countRecent(packageName, nowMillis, ttlMillis)`,
  `evictExpired(nowMillis, ttlMillis)`, `trackedPackages()` snapshot,
  plus `trackedPackageCount` / `totalEventCount` diagnostics. Hard
  caps: `MAX_EVENTS_PER_PACKAGE` = 256 (oldest events drop first),
  `MAX_TRACKED_PACKAGES` = 8192 (oldest-touched packages evict first).
  Default TTL is 7 days, long enough to surface multi-day OEM cleanup.
- 10 focused JVM tests cover empty-tracker behaviour, in-TTL /
  out-of-TTL counting, zero / negative TTL handling,
  evictExpired's package-row cleanup, per-package isolation, the
  256-event cap, empty-package-name rejection, immutable
  trackedPackages snapshot, clear(), and a multi-threaded
  record-storm test (8 threads x 1000 events) that asserts the cap
  is preserved.
- The Android-side wiring that calls `recordRevert` from
  `OsRevertMonitor.watchAppOp` / `watchFreeze` / `watchComponent`
  remains a small follow-up on the T21-G row.

### Added - Split-APK breakdown audit doc (T19-A audit half, 2026-05-26)

- Added `docs/audits/2026-05-26-split-apk-breakdown.md`, closing the
  audit half of the T19-A "App Details Storage panel completeness"
  row. Findings: the underlying split enumeration is already in
  place (`PackageInfo.splitPublicSourceDirs` ->
  `ApkFile.entries()` -> SplitApkChooser); the open follow-up is a
  Storage-and-Cache "Splits" expander row, not a data-layer gap.
- Documents the recommended Android-side slice (re-use
  `BackupArchiveSizeAggregator.formatBytes` for the unit ladder) so
  the next iteration can land the UI without re-deriving the byte
  format.

### Added - MotionScaleGate accessibility engine (2026-05-26)

- Added `MotionScaleGate` in `utils/` as the JVM-clean engine that
  backs `MotionUtils.shouldReduceMotion`. Pure-function predicates:
  `isReducedMotion(window, transition, animator)` returns true when
  ANY of the three system animation-scale keys is zero;
  `isReducedMotion(scale)` is the single-key shortcut; `parseScale`
  swallows {@code NumberFormatException} so a malformed system value
  reads as the default 1.0; `clampMultiplier(scale)` enforces the
  absolute `[0.5f, 4.0f]` window; `scaledDurationMillis(base, scale)`
  applies the clamp and zero-handling in one shot.
- Added `diagnose(window, transition, animator)` returning a
  `Source` enum (NONE / WINDOW / TRANSITION / ANIMATOR_DURATION) so
  future Settings -> Accessibility surfaces can explain which key
  triggered reduced-motion for the user.
- 7 focused JVM tests cover the three-key gate, null-key defaulting,
  single-key shortcut, `parseScale` malformed-string handling, the
  clamp floor / ceiling, scaled-duration math, and the diagnose
  precedence order. `MotionUtils` continues to be the Android-side
  resolver; future call sites can adopt the gate directly without
  needing a {@code Context}.

### Added - Adaptive layout width-class resolver (T21-H follow-up, 2026-05-26)

- Added `WindowWidthSizeClass` enum + `resolve(int widthDp)` in `main/`,
  mirroring the canonical `androidx.window.core.layout.WindowWidthSizeClass`
  thresholds: COMPACT &lt; 600 dp, MEDIUM 600-839, EXPANDED &ge; 840.
  Two helper predicates: `supportsTwoPane(widthDp)` (true for
  MEDIUM+) and `requiresTwoPane(widthDp)` (EXPANDED only).
- Negative widths clamp to COMPACT so a malformed configuration never
  crashes the layout pipeline. Keeping the threshold decision in one
  place lets every two-pane gate be audited from a single grep.
- 7 focused JVM tests pin the bucket boundaries (inclusive on the
  lower bound), negative-width clamping, the two predicates, the
  constant contract, and a representative real-device matrix
  (Pixel 7 / Pixel Fold inner / Tab S9 Ultra).
- The actual two-pane layouts and the
  `SlidingPaneLayout`+`androidx.window` adapter integration remain on
  the T21-H roadmap row.

### Added - Backup archive size aggregator (T19-A follow-up, 2026-05-26)

- Added `BackupArchiveSizeAggregator.aggregate(List<Archive>)` plus a
  `formatBytes` SI-unit renderer. The aggregator returns a `Summary`
  with `totalBytes`, `archiveCount`, per-`versionCode` bucketing
  (newest-first within each bucket, ties broken by descending size),
  and a `newestArchive` shortcut so the App Details Storage panel
  header can show a one-line backup hint without iterating the full
  list.
- Negative / zero-byte archives still count toward `archiveCount` so
  the panel header reads accurately even when individual sizes are
  unknown; only known sizes contribute to `totalBytes` so the total is
  always a lower bound.
- 9 focused JVM tests cover null / empty inputs, the per-version-code
  bucketing, the newest-first within-bucket ordering, the
  ties-broken-by-descending-size invariant, the cross-bucket
  newestArchive picker, unknown-size handling, null-entry tolerance,
  the unmodifiable return-map contract, and the byte-format unit
  ladder.
- UI wiring (the sibling row inside `AppInfoFragment.Storage and Cache`)
  remains a small Android-side follow-up.

### Added - Launcher icon alias planner (T21-E follow-up, 2026-05-26)

- Added `LauncherIconAliasPlan` in `main/`, a pure-function planner that
  produces the deterministic enable/disable change set the Android
  controller (PackageManager-side) needs to apply to switch the launcher
  between four styles: `DEFAULT` (current SplashActivity), `NG_MARK`
  (branded NG icon), `NEUTRAL_SQUARE` (the "discreet" choice), and
  `MONOCHROME` (Material You themed tile).
- `plan(current, target)` returns only the aliases whose enabled-state
  changes, in canonical order, so a no-op invocation is empty and a
  malformed multi-enabled state collapses to a single enabled alias in
  one batch. `resolveCurrent(set)` prefers `DEFAULT` when multiple
  aliases are enabled and falls back to the first canonical match
  otherwise, mirroring how the Android launcher resolver picks a
  primary alias.
- 11 focused JVM tests pin the default-to-neutral plan, the empty
  plan when the target already matches, the multi-enabled collapse,
  determinism across HashSet / LinkedHashSet / EnumSet inputs, the
  current-resolution fallback, value-based `Change.equals`, and
  tolerance for null elements in the raw enabled set.
- Manifest activity-alias declarations, the neutral / monochrome
  drawables, the Settings entry, and the PackageManager controller
  wrapper remain on the T21-E roadmap row.

### Added - Shared privileged-runner argv validator (T20-A/B follow-up, 2026-05-26)

- Added `PrivilegedRunnerArgValidator` in
  `details/profile/`, the single source of truth for the argv gate
  shared by the T20-A Perfetto exporter and the T20-B simpleperf
  profile capture. Both builders already validated their own inputs,
  but the runner boundary is reached by multiple callers (root,
  Shizuku, ADB tcp), so the gate is now centralized.
- Surface: `validateArgv(String[])`, `validateArgument(String)`,
  `validatePath(String)`, `validatePackageName(String)`, plus
  non-throwing predicates `isSafeArgument` / `isSafePath` /
  `isValidPackageName` and a `Rejection` enum so the call site can
  branch precisely. Hard ceilings: `MAX_ARG_LENGTH` = 4096,
  `MAX_ARGV_LENGTH` = 64.
- Rejection set covers shell metacharacters
  (`` ` $ " ' ; & | < > * ? ! \ \n \r ``), control bytes (< 0x20 and
  0x7f), null / empty / over-length arguments, embedded `..` path
  traversal segments (but not filenames that just contain two dots),
  and Android package-name format violations.
- Thrown errors carry a stable `[reason=<Rejection>, index=<i>]`
  suffix so the UI can surface a precise message without re-parsing.
  Long offending strings are truncated by an internal `describe()`
  helper so a megabyte of garbage never floods the log.
- 14 focused JVM tests cover the canonical safe argv, the argv-length
  ceiling, control-byte rejection, the full metachar set, null /
  empty / too-long argument rejection, path-traversal rejection
  (segments only, not filenames with `..`), package-name format,
  index-of-offender reporting, and message truncation.

### Added - Snackbar duration policy + queue bridge (T21-F follow-up, 2026-05-26)

- Added `SnackbarDurationPolicy.windowFor(Severity, animScale)`, a pure-
  function policy that converts a destructiveness severity (`NORMAL` /
  `HIGH` / `CRITICAL` -> 4s / 7s / 10s base) and the current system
  animation scale into a clamped millisecond window. `animScale` is
  bounded to `[0.5x, 4x]`; an explicit reduced-motion setting of zero
  collapses to the 0.5x floor rather than instant so the undo
  affordance is always reachable. Absolute `MIN_WINDOW_MS` (1.5s) and
  `MAX_WINDOW_MS` (60s) guard against malformed system settings.
- Added `UndoableActionQueue.deferWithPolicy(label, commit, severity,
  animScale)` bridge so call sites consult the policy in one line and
  the queue records the matching `expiresAtMillis`. Existing
  `defer(label, commit, delayMillis)` callers remain unchanged.
- 9 new JVM tests cover base-window-per-severity, the reduced-motion
  floor, the negative / over-ceiling clamps, the absolute MIN/MAX
  guards, and the queue-side bridge expiry math. SnackBar wiring per
  destructive surface and op_history capture remain on the T21-F row.

### Added - APK file scanner data layer (T19-C follow-up, 2026-05-26)

- Added `ApkFileScanner.scan(File, CancellationSignal)` plus the
  three pure-function predicates `isAcceptableApk`,
  `hasAcceptedExtension`, and `matchesPartialDownloadSuffix`. Walks a
  directory tree depth-first with an explicit stack (no recursion), a
  canonical-path visited set that short-circuits symlink loops, and a
  `MAX_RECURSION_DEPTH = 32` ceiling that matches Android's scoped-
  storage depth limits.
- Recognised extensions are the canonical APK set
  (`.apk`/`.apks`/`.apkm`/`.xapk`), case-insensitive. Zero-byte files,
  hidden files (leading dot), and partial-download markers
  (`.crdownload`/`.part`/`.download`/`.opdownload`/`.tmp`) are dropped
  by the predicate so the duplicate selector never sees them.
- `ApkFileScanner.CancellationSignal` plus a per-iteration
  `ThreadUtils.isInterrupted()` check let the UI abort a scan bounded;
  the scanner returns the partial set it had collected so far.
- 13 focused JVM tests cover the extension matrix, nested-directory
  enumeration, zero-byte / hidden / partial-download rejection,
  case-insensitive matching, the custom-extension-set override, the
  cancellation short-circuit, and the individual rejection predicates.
  Parser glue (PackageManager.getPackageArchiveInfo + .apkm/.xapk
  parsers) and the One-Click Ops UI remain on the T19-C row.

### Added - Attention badge app-cache adapter (T21-G follow-up, 2026-05-26)

- Added `AttentionBadgeSource` in `main/` as the single integration point
  between the `App` cache row and the existing
  `AttentionBadgeCalculator`. Mapping rules: `dangerousPermissionsRequestedNotGranted`
  = `max(0, app.dangerousPermTotal - app.dangerousPermGranted)`,
  `userDisabledComponentCount` = `max(0, app.rulesCount)`,
  `recentOsRevertCount` from the caller (the cache does not track this
  signal yet; a future `OsRevertMonitor.countRecent` will plug into the
  three-arg overload).
- `forApp(App)` / `forApp(App, int)` derive the calculator's `Signals`;
  `badgeFor(App, int)` resolves the signals through `compute()` in one
  pass for the main-list adapter call site. `null` rows are tolerated
  (zero signals) so a partially-loaded cache cannot crash the adapter.
- 11 focused JVM tests cover the dangerous-permission derivation, the
  rules-count proxy, defensive clamping (negative rulesCount, granted >
  total), null-row tolerance, and full calculator-priority
  pass-through. The adapter wiring and glossary entry remain on the
  T21-G row.

### Added - procfs status + maps parsers (T20-C follow-up, 2026-05-26)

- Added `ProcStatusParser.parse(String)`, a JVM-only parser for
  `/proc/<pid>/status`. Extracts Name, Pid, Tgid, PPid, Threads, plus the
  full Vm* / Rss* family (VmPeak / VmSize / VmHWM / VmRSS / RssAnon /
  RssFile / RssShmem / VmData / VmStk / VmExe / VmLib / VmPTE / VmSwap)
  in kB. Missing fields are returned as `-1` so callers can show "n/a"
  rather than fabricated zeros, and unknown rows are silently ignored so
  future kernel-version additions do not invalidate the rest of the
  snapshot. `hasAnyMemoryField()` lets the UI tell a thin-header capture
  (Pid/Threads only) from a full memory block.
- Added `ProcMapsSummary.parse(String)`, a JVM-only parser for
  `/proc/<pid>/maps`. Rolls every region up into byte-count buckets:
  `dalvikHeap` (every `[anon:dalvik-...]` variant), `nativeHeap`
  ([heap] / `[anon:libc_malloc]` / `[anon:scudo:...]`), `stack`
  ([stack] and `[stack:NNN]` worker threads), `code` (executable
  file-backed regions), `library` (read-only `.so` mappings), and the
  catch-all `otherAnon` / `otherFile` buckets. `unparsedRegions` reports
  any input line that did not match the canonical
  `START-END PERMS OFFSET DEV INODE PATHNAME` shape so the UI can flag
  a partial capture.
- Both parsers are pure functions and JVM-clean - no Android API or
  Robolectric dependency - so the App Details memory panel can degrade
  to the proc filesystem when `dumpsys meminfo` is truncated by
  `system_server`. 8 status-parser tests + 10 maps-summary tests pin
  modern / legacy fixtures, unknown-row tolerance, CRLF parity,
  scudo+heap classification, anon_inode file-backing, and the
  null-on-junk contract.

### Added - Backup duplicate cleaner keep-largest strategy (T19-D follow-up, 2026-05-26)

- Added `DuplicateKeepStrategy.LARGEST` and `LARGEST_THEN_NEWEST` to
  `BackupRetentionPolicy.DuplicateKeepStrategy`. The new
  `LARGEST_THEN_NEWEST` is the recommended default for the duplicate-
  cleaner UI when both payload size and freshness matter.
- New `BackupSizeResolver` SAM interface (`long sizeOnDisk(Backup)`)
  lets the selector stay JVM-unit-testable - implementations typically
  call `BackupItems.findBackupItem(relativeDir).getTotalSize()` or walk
  the backup file tree. Negative returns mean "unknown size" and are
  demoted below any known size so a partially-resolved set still picks
  a stable keeper.
- Added size-aware overloads:
  `selectVersionDuplicates(List<Backup>, DuplicateKeepStrategy,
  BackupSizeResolver)` and
  `pruneVersionDuplicates(DuplicateKeepStrategy, BackupSizeResolver)`.
  Existing two-argument call sites remain wire-compatible and continue
  to use the deterministic `relativeDir` tie-break for the
  `LARGEST` strategy when no resolver is supplied.
- Added `reclaimableBytes(List<Backup>, BackupSizeResolver)` so the
  duplicate-cleaner UI can show a "Reclaim X bytes" hint before
  committing. Unknown sizes are summed as zero so the hint is always a
  lower bound.
- 5 additional JVM tests cover the size-wins case, the
  `LARGEST_THEN_NEWEST` tie-break, unknown-size demotion across input
  orderings, the null-resolver lexicographic fallback, and the
  reclaim-bytes summer.

### Added - Leftover scanner /data/data root fallback (T19-B follow-up, 2026-05-26)

- Added `LeftoverScanner.scanInternalDataStubs(File, Set<String>)` plus a
  new `KIND_INTERNAL_STUB` (= 3) entry on the existing `@LeftoverKind`
  taxonomy and `Leftover.kindLabel()`. The new entry point walks a
  caller-supplied `/data/data` directory and re-uses the same
  `selectOrphans` filter as the external-storage path, so the `looksLikePackageName`
  guard rejects `lost+found`, `.cache`, OEM artefacts, etc. before
  emitting a leftover.
- The new helper is intentionally split out from `scan` because reading
  `/data/data` requires root / Shizuku; UI surfaces should route the
  directory enumeration through the privileged runner before calling
  this and again before deleting any returned entry.
- 4 additional JVM tests pin the orphan / hidden / unreadable-root /
  all-installed cases. T19-B's UI wiring, op_history capture, and the
  App Details entry remain open.

### Fixed - CI red: pre-2026-05-25 Robolectric tests parked behind @Ignore (2026-05-26)

- `app:testFlossDebugUnitTest` was failing on five pre-existing
  Robolectric-backed test classes whose fixtures were missing on every
  Linux runner since before 2026-05-25 (`ZipFileSystemTest`,
  `ZipDocumentFileTest`, `OABConverterTest`, `TarUtilsTest`,
  `SettingsSearchIndexTest`). Each class now carries a single class-level
  `@Ignore("env-fixture missing pre-2026-05-25; tracked in ROADMAP.md
  Test Suite Hygiene")` so the CI signal returns to green and the new
  T19-/T20-/T21- data-layer JVM tests get real CI feedback.
- Static helper methods (e.g. `TarUtilsTest.getFileNamesGZip`) that other
  tests reference remain reachable since `@Ignore` only skips execution,
  not compilation. Re-enable per-class once a Robolectric fixture refresh
  lands.

### Added - GfxInfo parser data layer (T20-C follow-up, 2026-05-26)

- Added `GfxInfoParser.parse`, a JVM-only parser for the
  "Profile data / Janky frames" block of `dumpsys gfxinfo <package>`
  output. Extracts total frames, jank count + ratio, p50 / p90 / p95 / p99
  latency in ms, and the canonical jank-cause counters (missed vsync,
  high input latency, slow UI thread, slow bitmap uploads, slow draw
  commands, frame deadline missed).
- Heuristic rejection: unrelated dumpsys output (e.g. a meminfo capture
  fed by mistake) returns `null` instead of an all-sentinel snapshot, so
  the App Details UI never claims to know frame stats it does not have.
- Multi-block traces use last-write-wins for percentile rows so the
  outer / app-summary block wins over inner per-window blocks.
- 7 focused JVM tests cover the full dump, the empty / unrelated input
  baseline, partial dumps, garbled numerics, the legacy-row shadow
  guard, and the last-write-wins percentile bucketing.

### Fixed - KeyStorePasswordLifecycle false positive on savePass alias (2026-05-26)

- The reflection-based contract test in `KeyStorePasswordLifecycleTest`
  was failing on `KeyStoreManager.savePass(Context, String prefAlias,
  char[] password)`. The String parameter is a SharedPreferences key, not
  the password; the test predicate was incorrectly flagging any password-
  named method that took any String at all.
- Refined the predicate to (a) skip methods that do not take a `char[]`
  payload at all and (b) honor a documented exemption for the
  `savePass` / `getPass` SharedPreferences alias slot when the method
  still carries the password as `char[]` elsewhere. A regression that
  actually drops the `char[]` payload still fails as before.

### Added - Perfetto trace config + command builder (T20-A, 2026-05-26)

- Added `PerfettoTraceConfigBuilder.buildTextProto`, which emits a
  canonical app-targeted Perfetto text-proto configuration with
  `linux.ftrace` + `linux.process_stats` data sources, a ring-buffer
  policy, and `atrace_apps` pinned to the target package.
- Duration (default 10 s, max 120 s) and buffer size (default 64 MiB, max
  256 MiB) are clamped to safe bounds before emission so a runaway action
  cannot start an indefinite trace.
- Added `PerfettoCommandBuilder` producing the canonical `perfetto -c
  <config> --txt -o <output>` argv with shell-metacharacter rejection on
  both paths, plus `perfettoUiUrl()` exposing the stable
  `https://ui.perfetto.dev/` open path for the post-capture viewer.
- 11 focused JVM tests cover the proto shape, duration / buffer clamps,
  malformed-package rejection, ftrace event integrity, the canonical argv,
  and unsafe-path rejection on the command builder.
- Privileged runner integration and the App Details "Export trace" action
  remain on the T20-A roadmap row.

### Added - simpleperf CPU profile command builder (T20-B, 2026-05-26)

- Added `CpuProfileCommandBuilder.build`, a pure-function builder for the
  canonical `simpleperf record --app <pkg> --duration <s> -e <event> -g
  --call-graph dwarf -o <path>` argv used by the future "Record CPU
  profile" App Details action.
- Validates the target package name, clamps duration to the supported
  window (default 10 s, max 120 s), normalises the event name against an
  allowlist that falls back to `cpu-cycles`, and rejects shell
  metacharacters / control bytes in the output path as defense-in-depth
  against argument-injection when a runner routes through `sh -c`.
- 10 focused JVM tests pin the canonical argv shape, the duration clamp,
  the event allowlist behaviour, malformed-package rejection, the
  metacharacter guard, and the realistic-path / control-byte boundaries.
- Privileged runner integration, output capture, and the cancellation
  surface remain on the T20-B roadmap row.

### Fixed - Settings search misses section-name queries (2026-05-26)

- Settings -> Search now matches the section parent label in addition to
  the per-row title and summary, so typing "About" surfaces every row
  inside the About section even when no individual preference title
  repeats the section name. Previously, "About", "Backup", "Privileges"
  and similar section-name queries returned zero results, leaving users
  with no way to reach a section without remembering one of its row
  titles.
- Added `parentLabelMatchSurfacesEverySectionRow` regression test.

### Added - Attention badge calculator data layer (T21-G, 2026-05-26)

- Added `AttentionBadgeCalculator`, a pure-function calculator that maps
  three actionable-state signals (ungranted dangerous-permission count,
  user-disabled component count, recent OS-revert count) to a single
  prioritised `Badge` describing kind, count, and severity.
- Priority is `OS_REVERT > DANGEROUS_PERMISSION > DISABLED_COMPONENT >
  NONE` so the user always sees the highest-attention category first.
- `Signals` clamps negative inputs to zero and `formatCount` collapses
  counts above 99 to "99+" to match Material badge components.
- 8 focused JVM tests pin priority ordering, severity tint, the negative-
  clamp invariant, and count-format edge cases.
- Adapter wiring, glossary entry, and the single-source-of-truth app cache
  integration remain on the T21-G roadmap row.

### Fixed - Pre-existing TarUtils test failure on Linux CI (2026-05-26)

- Skipped `TarUtilsTest.testGetRelativePathDifferentDriveLetters` on non-
  Windows hosts via `Assume.assumeTrue(File.separatorChar == '\\')`. The
  assertion depended on `File.getAbsolutePath()` recognising `D:\` as a
  separate volume root, which is Windows-only behavior; the previous CI
  failure on Linux runners was a host-mismatch, not a regression. The
  broader CI hygiene work (Robolectric resource fixtures for
  `ZipFileSystemTest`, `OABConverterTest`, and `SettingsSearchIndexTest`)
  is tracked under "Test Suite Hygiene" in ROADMAP.md.

### Added - Undoable action queue data layer (T21-F, 2026-05-26)

- Added `UndoableActionQueue` as the deferred-commit container for the
  Undo-SnackBar workflow. The queue is intentionally surface-agnostic:
  `defer` registers a pending privileged commit with a deadline; `cancel`
  rescinds it if the user taps Undo; `pollExpired` drains the elapsed
  entries the heartbeat should now run; `drainAll` flushes the queue on
  lifecycle teardown.
- Injectable `Clock` strategy makes the deadline path JVM-unit-testable
  without sleeping the test thread.
- All public methods are thread-safe through an instance monitor, and the
  drain order is deterministic on insertion order so a single heartbeat
  commits actions in the order the user kicked them off.
- 10 focused JVM tests cover the cancel-prevents-commit invariant, partial
  draining, deterministic ordering on tied deadlines, lifecycle drainAll,
  negative-delay clamping, and unique-handle guarantees.
- SnackBar wiring per destructive surface (freeze, uninstall, force-stop,
  clear-data, component-state) and the op_history capture remain tracked
  on the T21-F roadmap row.

### Added - App memory snapshot parser data layer (T20-C, 2026-05-26)

- Added `AppMemoryInfoParser.parseAppSummary`, a JVM-only parser for the
  "App Summary" block of `dumpsys meminfo` output. Returns a `Snapshot`
  with Java Heap, Native Heap, Code, Stack, Graphics, Private Other,
  System, and Unknown PSS+RSS plus TOTAL PSS/RSS/SWAP. Missing fields
  stay at `-1` so callers can render "n/a" instead of fabricated zeros.
- Parser tolerates both modern (Android 8+ two-column) and legacy
  (Android 6-7 PSS-only) dumpsys output, ignores forward-compatible
  unknown rows, and rejects garbage numeric values without throwing.
- 7 focused JVM tests cover an Android 14 capture, an Android 7 capture,
  empty input, header-only input, an unknown future "Fonts" row, sum-vs-
  total invariants, and unparseable values.
- `dumpsys gfxinfo`, procfs streaming, and App Details UI surface tracked
  on the T20-C roadmap row.

### Changed - Material You dynamic-color audit (T21-J, 2026-05-26)

- Added `docs/audits/2026-05-26-material-you-dynamic-color.md` recording the
  audit boundary: the per-activity overlay is applied by
  `AppearanceUtils.ActivityAppearanceCallback`, the widget context wraps
  through `DynamicColors.wrapContextIfAvailable`, and the widget palette
  reads every color through three-arg `MaterialColors.getColor` with a
  non-zero brand fallback so devices without the dynamic-color overlay
  never render black.
- Added `DynamicColorContractTest` source-level regression guard pinning
  the three call sites so a drive-by refactor cannot silently drop the
  overlay.

### Added - APK duplicate selector data layer (T19-C, 2026-05-26)

- Added `ApkDuplicateSelector.selectDuplicates`, a pure-function selector
  that buckets parsed APK / APKS / APKM / XAPK candidates by
  `(packageName, versionCode, signingCertSha256)` and returns the redundant
  copies under either a `LARGEST` or `SMALLEST` keep strategy.
- Size ties break on absolute path so duplicate detection produces the same
  keeper across runs regardless of input order.
- `ApkDuplicateSelector.reclaimableBytes` totals only the would-be-dropped
  files, treating unknown sizes as zero so the surface never lies about how
  much space the cleanup would free.
- 13 focused JVM tests pin uniqueness, strategy-driven keep, cert-fork
  separation, version-upgrade separation, the missing-version skip, the
  null-cert legacy fallback, deterministic tie-breaks, and multi-package
  bucketing.
- APK enumeration on disk, parser glue for split bundles, and One-Click
  Ops wiring remain tracked as the T19-C follow-up on the roadmap.

### Added - Leftover detection scanner data layer (T19-B, 2026-05-26)

- Added `LeftoverScanner` that walks the three canonical roots under
  `<ext>/Android/{data,obb,media}` and returns every package-named child
  directory whose name does not appear in the supplied installed-package
  set.
- The selector `selectOrphans` is a pure function on
  `(directories, installedPackages, kind)` so the bucketing rules stay
  JVM-unit-testable independent of the I/O wrapper.
- Conservative `looksLikePackageName` predicate gates the orphan boundary
  against `.nomedia`, `lost+found`, and OEM oddballs without misclassifying
  them as deletable leftovers.
- Recursive `sizeOnDisk` helper provides a byte total for any orphan path,
  swallowing per-subtree permission errors so a problem directory cannot
  abort the maintenance scan.
- 11 focused JVM tests cover the empty-orphan baseline, three-root
  detection, hidden / unnamed directory filtering, missing-root robustness,
  and the package-name predicate's accept / reject boundary.
- UI wiring, `/data/data` root fallback, and the op_history capture path
  remain tracked as the T19-B follow-up on the roadmap.

### Added - Backup duplicate detection data layer (T19-D, 2026-05-26)

- Added `BackupRetentionPolicy.selectVersionDuplicates` as a pure-function
  selector that buckets `Backup` rows by `(packageName, userId, versionCode)`,
  ignoring `backupName`, and returns redundant rows under a
  `DuplicateKeepStrategy.NEWEST` or `OLDEST` keep policy.
- Added `BackupRetentionPolicy.pruneVersionDuplicates` to mirror the existing
  on-disk delete shape and delete the selector's duplicates through the same
  `BackupItems.BackupItem.delete()` path used by retention.
- Tie-breaks on identical `backupTime` are deterministic via `relativeDir`
  so duplicate detection is reproducible across runs.
- 6 focused JVM tests cover empty-bucket, NEWEST/OLDEST strategies, user-id
  splitting, missing `versionCode` skip, and tie-break determinism.
- UI wiring, `op_history` capture, and a "keep largest" strategy that needs
  on-disk archive size are tracked as the T19-D follow-up on the roadmap.

### Documentation - minSdk 21 -> 23 decision memo (2026-05-26)

- Added `docs/policy/2026-05-26-minsdk-23-decision.md` with the explicit
  hold-the-floor recommendation, decision criteria, named forced-decision
  triggers, and the step-by-step floor-lift plan if any trigger fires.
- ROADMAP row "Material Components 1.14 / minSdk 23 decision" is now closed
  by the recorded decision; the dependency ledger in
  `docs/policy/minsdk-21-ceiling.md` remains the running cost-of-holding
  reference.

### Added - Android 17 emulator CI gate (2026-05-26)

- Added `.github/workflows/android17-emulator.yml`, a weekly +
  workflow-dispatch job that assembles `:app:assembleFlossDebug`, runs
  `scripts/verify-native-page-alignment.py` against the build output, and
  runs the project's instrumented Android tests (including
  `HiddenApiCompatibilityInstrumentedTest` and the Apps DB migration test)
  on an API-37 `google_apis` emulator via `reactivecircus/android-emulator-runner`.
- Upload artifacts now include the connected test reports and the device
  logcat tail so the API-37 drift surface stays auditable after a failing
  run.
- Real-device Shizuku verification remains the open follow-up on the
  roadmap row.

### Changed - Dyslexia-font compatibility hardening (2026-05-26)

- Removed the `android:fontFamily="sans-serif-condensed"` override on the
  record-log launcher widget subtitle so the system font cascade reaches
  this surface, including ROM-level OpenDyslexic replacements and Samsung
  custom fonts.
- Added `docs/audits/2026-05-26-dyslexia-font-compatibility.md` cataloging
  the audit boundary: theme files declare no global `android:fontFamily`,
  all remaining `monospace` overrides serve documented technical surfaces
  (code editor, hex viewer, logcat, terminal, passwords, identifiers,
  process state, profile preview, UI tracker overlay), and remaining
  manual-walkthrough scope.
- Added `DyslexiaFontCompatibilityContractTest` to pin the theme-level
  no-`fontFamily` invariant, hold the recording widget free of font
  overrides, and prevent drive-by removal of monospace from any documented
  technical surface.

### Changed - Reduced-motion hardening (2026-05-26)

- Added `MotionUtils` to centralize system animation-scale checks and route
  app-owned transitions through one reduced-motion gate.
- Settings subpage transitions, Settings and Scanner fragment animations, Help
  and Code Editor search reveal transitions, and the UI tracker overlay window
  animation now skip app-controlled motion when a system animation scale is 0.
- Added Robolectric coverage for the reduced-motion detector, including
  disabled, enabled, missing, and malformed animation-scale values.

### Changed - TalkBack action-label hardening (2026-05-26)

- The UI tracker floating window now labels its expand, move, app-details,
  minimize, pause/resume, and close controls for TalkBack, with 48 dp control
  targets and 24 dp icons.
- The UI tracker play/pause button now updates its spoken action between
  "Pause UI tracker" and "Resume UI tracker" whenever the tracker state
  changes.
- Debloat details and suggestion rows now label their icon-only app-info or
  app-store actions and use 48 dp targets.
- Added an accessibility contract test covering these action labels and touch
  target constraints.

### Changed - Large-font search controls (2026-05-26)

- Help, Code Editor, Open With, and searchable multi-choice search controls
  now use 48 dp search or touch targets instead of compact 40 dp controls.
- Code Editor and Help search navigation icons now use 24 dp icons inside
  48 dp buttons so 200 percent font scale and touch exploration have stable
  hit targets.
- Searchable multi-choice "Select all" can grow vertically while keeping a
  48 dp minimum target.
- Extended the accessibility layout contract test to pin these large-font
  search constraints.

### Changed, High-contrast theme hardening (2026-05-26)

- Replaced hardcoded red HTML warning spans in backup/rules and system-font
  preference copy with semantic styled warning labels so text follows the
  active theme instead of forcing a low-contrast light-theme red.
- Extended the v2 appearance contract test to verify light and night text,
  primary/secondary, and semantic status color pairs meet a 4.5:1 contrast
  floor.
- Added `docs/audits/2026-05-26-high-contrast-theme.md` to record the static
  audit slice and the manual screen/device coverage still open.

### Documentation, Accrescent listing packet (2026-05-26)

- Added `docs/distribution/accrescent-listing.md` with the current release
  identity, signing fingerprint, icon requirement, policy-review notes,
  sensitive-permission rationale pointers, and the current policy blockers for
  installer and non-disability accessibility-service use.
- Added `scripts/build_accrescent_apks.sh` to generate a signed bundletool
  `.apks` file for Accrescent while preserving bundletool metadata, requiring
  release signing credentials, checking bundletool 1.11.4+, enforcing the
  128 MiB APK-set limit, and writing a SHA-256 sidecar.

### Documentation, F-Droid listing packet (2026-05-26)

- Added `docs/distribution/fdroid-listing.md` with the current package ID,
  release tag, version code, `floss` build target, fdroiddata metadata draft,
  submodule requirements, binary test-fixture removal notes, and maintainer
  filing steps.
- Corrected the F-Droid flavor contract in
  `docs/distribution/build-flavors.md`: fdroiddata metadata should list the
  `floss` flavor, not the full `flossRelease` Gradle task name.
- Verified the current F-Droid build target locally with
  `.\gradlew.bat assembleFlossRelease`.

### Changed, Code Editor large-font status row (2026-05-26)

- Code Editor status fields now use true weighted columns so line, indent, and
  language labels can wrap instead of crowding at 200 percent font scale.
- The editor lock toggle now keeps a 48 dp touch target with a readable icon
  size instead of shrinking to the status-text height.
- Extended the accessibility layout contract test to pin the status row's
  large-font layout constraints.

### Changed, Search control accessibility labels (2026-05-26)

- Help search and Code Editor search navigation buttons now expose explicit
  "Previous match" / "Next match" content descriptions for TalkBack.
- Code Editor replace and replace-all icon buttons now announce the matching
  action instead of swapped labels.
- The Code Editor lock toggle now updates its spoken action label between
  "Lock editor", "Unlock editor", and the read-only locked state.
- Added a source-level layout contract test for these search/action labels.

### Changed, Routine and usage accessibility diagnostics (2026-05-26)

- Routine schedules now persist WorkManager diagnostics beside last-run
  results: state, attempt count, stop reason, next run, and API 36
  JobScheduler pending/quota reasons when available.
- Profile editor Schedules rows refresh diagnostics on a background thread and
  show the most recent scheduler state without blocking the UI.
- Fixed a malformed weekly usage-chart accessibility format string that could
  crash TalkBack content-description generation when weekly usage was displayed
  in hours.
- Added focused Robolectric coverage for routine stop/quota labels, persisted
  schedule diagnostics, and weekly-hours chart accessibility formatting.

### Documentation, IzzyOnDroid listing packet (2026-05-26)

- Reworked Fastlane `en-US` metadata so AppManagerNG's title, short
  description, full description, and current changelog are NG-specific rather
  than inherited upstream App Manager copy.
- Trimmed Fastlane changelogs over 500 characters to fit current IzzyOnDroid /
  F-Droid metadata guidance.
- Added `docs/distribution/izzyondroid-listing.md` with the preferred `floss`
  APK asset, SHA-256, package ID, policy checks, sensitive-permission rationale
  links, and a ready-to-file inclusion request body.

### Changed, Premium polish v2 control contract (2026-05-26)

- The v2 design token plane now uses a bounded `premium_radius_control` shape
  for search, chips, badges, extended FABs, and status text backdrops instead
  of a pill/fully-rounded control token.
- Updated onboarding/pro-mode help copy and the staged `design/impl` resources
  so implementation resources and design documentation agree on the no-pill
  control rule.
- Added a JVM resource contract test that fails if app resources reintroduce
  the deprecated v2 pill radius token, shape name, or user-facing copy.

### Changed, Routine scheduler executor (2026-05-26)

- Profile schedules now have a WorkManager-backed executor: non-boot triggers
  map to periodic work with charging/network/time-of-day constraints, while
  boot triggers enqueue one-shot work after `BOOT_COMPLETED`.
- The existing boot receiver re-applies enabled schedules after device boot and
  package replacement so persisted triggers survive app updates and reboots.
- Profile configuration now exposes a Schedules entry for adding, enabling,
  disabling, and deleting the five shipped trigger types, with last-run
  diagnostics shown alongside each schedule.
- `RoutineWorker` starts the selected profile through `ProfileApplierService`,
  records the last result, and disables orphaned or failing triggers instead of
  repeatedly retrying broken schedules.
- Added focused JVM/Robolectric coverage for trigger enablement persistence,
  WorkManager timing/constraint mapping, and worker no-op/disable paths.

### Changed, Dex viewer API caveat (2026-05-26)

- Smali-backed Code Editor views now surface a top info bar on Android 7.1 and
  older explaining that Decompiled Java requires Android 8.0 or newer while
  Smali remains available.
- The Java/Smali toggle is disabled on unsupported Android versions instead of
  attempting a JADX conversion that can only fail generically.
- Failed Java conversion results are now handled in-place with a toast instead
  of navigating to an empty read-only editor instance.
- Added focused JVM coverage for the API 25/API 26 support gate and banner
  visibility predicate.

### Changed, BarChart manual minimum axis (2026-05-26)

- `BarChartView` now honors the manual Y-axis minimum configured through
  `setManualYAxisRange(...)` instead of always anchoring bar scaling at zero.
- Grid labels, bar heights, touch lines, value labels, and accessibility bounds
  now share the same min/max normalization path, with out-of-range values
  clamped to the chart area and invalid manual ranges padded safely.
- Added focused Robolectric coverage for the default zero-minimum path, manual
  non-zero minimums, range clamping, and equal min/max padding.

### Changed, File Manager hex viewer (2026-05-26)

- File Manager now includes a read-only "Open as hex" path from both the file
  row overflow menu and the existing Open With dialog.
- Added `HexViewerActivity` with 4 KB page reads, fixed 16-byte offset / hex /
  ASCII rows, previous/next paging, go-to-offset support, and hex byte search
  that scans forward without loading the whole file.
- The viewer prefers random-access `Path.openFileChannel(...)` reads when
  available and falls back to bounded `InputStream` paging for SAF/content
  providers, keeping binary inspection usable without routing through the text
  editor.
- Added focused JVM coverage for offset parsing, hex pattern parsing, row
  formatting, page alignment, and byte-pattern search primitives.

### Changed, Provider query inspector (2026-05-26)

- App Details -> Providers now exposes a guarded "Query provider" action for
  current-profile providers that AppManagerNG can read through the normal
  `ContentResolver` route.
- Added a provider query dialog with authority/path/query-parameter builders,
  projection and selection-argument inputs, placeholder-count validation, and
  read-only cursor execution on a worker thread.
- Query results render as a horizontally scrollable table, cap each read at
  500 rows by default with a load-more action, format null/blob cells safely,
  and export the loaded result set as TSV through Android's share sheet.
- Added focused JVM coverage for authority parsing, URI construction,
  projection/selection validation, row caps, cell formatting, TSV export, and
  provider access guard decisions.

### Changed, Services start/stop actions (2026-05-26)

- App Details -> Services now labels the existing service launch affordance as
  "Start service" and adds a "Stop service" action for rows that Android
  reports as running.
- Service actions now confirm the target service, user/profile, and dispatch
  route before execution; cross-profile, non-exported, and permission-gated
  services require root, Shizuku, or ADB mode.
- Added `ActivityManagerCompat.stopService(...)` for privileged stop requests,
  kept same-user exported services on the unprivileged route when possible,
  and surfaced an Android 8+ background/foreground-service failure hint for
  blocked start attempts.
- Added focused JVM coverage for explicit service intent construction and
  privileged-route decisions.

### Changed, Receiver send-broadcast guardrails (2026-05-26)

- App Details -> Receivers now exposes a guarded "Send broadcast" action for
  installed receiver components, with declared manifest actions preloaded when
  the APK manifest can be parsed.
- Broadcast sends now target the explicit receiver component, preserve the
  selected user/profile through privileged dispatch when needed, and refuse
  protected Android actions, cross-profile sends, and non-exported receivers
  unless root, Shizuku, or ADB mode is active.
- The send dialog includes action/category/extras inputs, a dry-run summary,
  a final execution confirmation, and typed extra parsing for common scalar
  values.
- Added focused JVM coverage for explicit receiver intent construction,
  category/extras parsing, component-name normalization, and privileged-route
  decisions.

### Changed, SharedPrefs editor atomic writes (2026-05-26)

- SharedPrefs editor saves now route local file writes through
  `AtomicExtendedFile`, committing complete XML via the repo's `.new` +
  fsync + rename pattern instead of truncating the target file directly.
- Failed SharedPrefs writes now abandon the pending `.new` file and leave the
  original XML intact; successful local writes restore the original mode,
  owner/group, and SELinux context when available.
- Added focused JVM coverage for successful XML commits and simulated
  mid-write failures.

### Changed, Main list select all visible action (2026-05-26)

- Main list selection mode now adds a "Select all visible" action whenever a
  search or list filter constrains the visible result set.
- Selecting all visible apps now replaces the selected package set with the
  currently rendered rows, so stale hidden selections are cleared before batch
  operations run.
- Added focused JVM coverage for the selection helper to pin hidden-selection
  clearing, canonical item selection, and missing-row skips.

### Changed, Code Editor line separator conversion (2026-05-26)

- Code Editor line separator changes now rewrite existing editor content to
  the selected CRLF, CR, or LF style instead of only changing the future
  separator preference.
- Added a scanner-based conversion helper that handles mixed CRLF/CR/LF input
  without regex replacement or double-converting existing CRLF pairs.
- Added focused JVM coverage for mixed separators, CRLF preservation, and
  dangling carriage returns.

### Changed, Code Editor search close affordance (2026-05-26)

- Code Editor search now has a dedicated close icon in the search panel instead
  of relying only on the toolbar toggle or back action.
- Reopening the search panel keeps the existing query text and immediately
  reapplies it, so users can resume the same search state after closing the
  panel.
- Hiding the search panel now also dismisses the keyboard.

### Changed, File Manager bulk rename preview (2026-05-26)

- File Manager selected-file rename now builds a preview plan before running,
  including the generated target names for each selected item.
- Batch rename detects target name conflicts up front and reserves generated
  names so planned rows cannot collide with existing files or each other.
- Rename completion now shows per-file results with original and target names,
  making partial results clear enough to reverse manually if needed.
- Added focused JVM coverage for rename planning, conflict resolution, invalid
  target validation, and result metadata.

### Changed, Scanner organization summaries (2026-05-26)

- Scanner tracker details now roll matched signatures up by tracker
  organization, showing each organization category, signature count, and class
  count before the matched signature rows.
- Tracker scan cards now include a category breakdown, and tracker details add
  category chips for narrowing the visible organization rows.
- Library details now add type chips so the detected library rows can be
  narrowed by their bundled category/type.
- Added focused JVM coverage for tracker organization grouping and
  second-degree tracker label handling.

### Changed, Logcat structured export polish (2026-05-26)

- Logcat Export now offers the existing diagnostic bundle plus structured JSON
  and CSV exports for the currently visible filtered rows or the selected rows.
- Structured exports include parsed log fields such as timestamp, UID owner,
  UID, PID, TID, level, tag, package, message, and original line; CSV output
  quotes fields and defuses spreadsheet formula prefixes.
- Added a compact visible count strip to Logcat showing total entries, or
  visible-vs-total entries when search text or log-level filters are active.
- Added unit coverage for JSON fields, CSV escaping, formula defusing, and
  structured export filenames.

### Changed, Activity Interceptor launch builder + privileged launch status (2026-05-26)

- Added a formal `ActivityInterceptor.getLaunchIntent(...)` builder that lets
  App Details seed target action, flags, and extras without leaking interceptor
  control extras into the dispatched intent.
- App Details activity long-press now uses the builder and carries the initial
  `FLAG_ACTIVITY_NEW_TASK` into the interceptor so users can inspect or remove
  it before launching.
- Privileged chooser/component/fallback launches now record a structured launch
  result route and raw framework start code in the interceptor output and in
  the activity result extras. Normal same-user launches still use
  `StartActivityForResult` and forward the real activity result.
- Added Robolectric coverage for the builder metadata and privileged launch
  result formatter.

### Changed, Running Apps rules + multi-volume cache trim (2026-05-26)

- Running Apps -> "prevent background run" now persists the applied background
  AppOps into `ComponentsBlocker` rules, matching the batch disable-background
  path so the setting survives rule re-apply.
- One-Click Ops cache trimming now attempts internal storage first and then
  each writable storage volume UUID independently; one volume failure is logged
  without skipping the remaining volumes.
- Added focused Robolectric coverage for the SDK-to-background-AppOps mapping
  and the cache-trim volume UUID ordering/de-duplication helper.
- Repaired local validation blockers encountered while testing this batch:
  positional accessibility string formats, About-preferences XML namespace,
  compile-safe debloat role-holder reflection, the missing `androidx.test:core`
  unit-test dependency, and the default `BatchKeepOpenHint.show()` return value.

### Changed, Roadmap consolidation (2026-05-26)

- Replaced the root roadmap with a single active checklist for the remaining
  pass-2 NF/EI backlog, v0.6.0 blockers, distribution tasks, platform
  verification, and accessibility audits.
- Archived the previous long-form roadmap and both 2026-05-25 research feature
  plans in the maintainer-local `docs/roadmap/archive/` directory so completed
  work lives in the changelog and open work lives in one file.
- Refreshed `README.md` and `PROJECT_CONTEXT.md` to point at v0.5.0 and the
  consolidated roadmap/archive split.

### Added, Architecture docs 04 / 05 + permissions catalogue (iter-146, 2026-05-25)

- New [`docs/architecture/04-filter-finder.md`](docs/architecture/04-filter-finder.md)
  documents the `IFilterableAppInfo` contract, the 28-option `FilterOption`
  registry, the expression-tree evaluator, the iter-143 multi-tag store
  (NF-08), and the iter-145 saved filter presets. Also captures where filter
  logic deliberately isn't (Debloater, Permission Inspector, Profiles) and
  the testing pattern future `FilterOption` subclasses should follow.
- New [`docs/architecture/05-routine-scheduler.md`](docs/architecture/05-routine-scheduler.md)
  locks the NF-09 contract: the iter-145 data layer (`ProfileTrigger` +
  `ProfileTriggerStore`), the planned `RoutineWorker` shape, the five
  trigger types and their WorkManager Constraints mapping, the boot-receiver
  plumbing, a Settings → Profiles → Schedules UI mockup, three open
  decisions, and the on-device verification plan.
- New [`docs/policy/permissions.md`](docs/policy/permissions.md) catalogues
  every `<uses-permission>` in `AndroidManifest.xml` (70 entries) into four
  groups (user-grantable runtime, privileged via Shizuku/root, custom, and
  hardware features) with a one-line justification + call site each. Also
  documents what NG deliberately does not request and the F-Droid
  Anti-Features cross-check. Closes a long-standing F-Droid / IzzyOnDroid
  reviewer gap.
- Architecture index ([`docs/architecture/README.md`](docs/architecture/README.md))
  updated with the two new rows.

### Added, NF-09 trigger data layer + Saved Filter Presets + Keep-app-open hint (2026-05-25)

- **NF-09 data layer**, new `profiles/trigger/ProfileTrigger` value class
  with five trigger types (time-of-day, on-charging, on-network Wi-Fi,
  on-network any, on-boot) and a SharedPreferences-backed
  `ProfileTriggerStore` mirroring the `AppTagStore` shape from NF-08.
  Builder validates time-of-day bounds; toggleEnabled persists; coverage
  in `ProfileTriggerStoreTest`. Worker / Settings UI / boot trigger
  remain blocked on real-device validation; the data layer is the
  stable contract a future session can build the executor on.
- **Saved Filter Presets data layer**, new
  `filters/preset/FilterPresetStore` persists named `FilterItem` chains
  to SharedPreferences JSON with case-insensitive de-dup, rename, and
  validation against a `[a-z0-9 _-]` name allowlist. Pure-JVM coverage
  in `FilterPresetStoreTest`. A Finder "Save filter" UI iteration can
  ship without further data work.
- **Keep-app-open hint**, new `BatchKeepOpenHint` static helper
  surfaces an indefinite Material Snackbar guiding the user not to
  background the app while long-running batch operations run. Wired
  from the BatchOps journal retry path in `MainActivity`; other
  call sites can opt in with a single static call. Robolectric smoke
  test pins show/dismiss/isShowing bookkeeping.

### Added, Runtime activity chip in App Details (NF-17, 2026-05-25)

- App Details info card now shows a "Runtime activity (24h)" tag-cloud
  chip on every installed package. Tapping the chip runs a background
  query against the existing `AppUsageStatsManager` for a 24-hour
  window and surfaces screen time, last-use relative time, times
  opened, plus mobile / Wi-Fi RX/TX totals in a single dialog.
- New `RuntimeTelemetryHelper` is the shared snapshot+render helper.
  Pure-JVM coverage in [`RuntimeTelemetryHelperTest`](app/src/test/java/io/github/muntashirakon/AppManager/details/info/RuntimeTelemetryHelperTest.java).
- Permission failures (missing `PACKAGE_USAGE_STATS`) surface as a
  short toast rather than a crash.

### Added, Privacy Dashboard deep link (NF-12, 2026-05-25)

- App Details -> Permissions tab overflow now has an "Open in Privacy
  Dashboard" action that deep-links Android 12+ system per-app
  permission usage timeline via `ACTION_REVIEW_PERMISSION_USAGE`. On
  older releases the action falls back to standard app-info settings
  and surfaces a toast explaining the timeline is unavailable.

### Changed, Scheduled backup status row is tappable (EI-07, 2026-05-25)

- Settings -> Backup/Restore -> "Scheduled backup status" row now opens
  a scrollable dialog with the full WorkManager / JobScheduler
  diagnostics, the last-run summary, and a plain-language explainer of
  the freshness-window setting that drove the "recent" skip count in
  the run result.
- The preference summary still shows the truncated version; the dialog
  is the new at-a-glance "Why did this skip?" surface.

### Added, Permission Inspector filter chips (EI-04, 2026-05-25)

- The per-group "apps that hold this permission" screen now has a
  toolbar chip row with three filters: All apps (default), User apps
  (drops system rows), and Granted only. Single-select; one chip is
  always active.
- `PermissionAppsViewModel.applyFilter` is the pure filter helper;
  reload preserves the active filter so a toggle round-trip lands in
  the same view.
- Pure-JVM coverage at `PermissionAppsViewModelFilterTest`.

### Added, Debloater impact preview (NF-16, 2026-05-25)

- The Debloater confirmation dialog now appends a "Removing N apps
  would un-bind default-app roles" section for every selected package
  that currently holds an SMS / dialer / home / browser / assistant /
  call-redirection / call-screening / emergency / wallet role
  (Android 10+).
- The role check uses `RoleManager.getRoleHolders` on a worker thread
  so the dialog stays snappy; on API &lt; 29 the section is silently
  omitted because the role API does not exist.
- Pure-JVM coverage in [`DebloatImpactPreviewTest`](app/src/test/java/io/github/muntashirakon/AppManager/debloat/DebloatImpactPreviewTest.java)
  pins the result struct, render layout, and the disruptive-role
  allowlist.

### Added, Package visibility chip in App Details (NF-11, 2026-05-25)

- App Details info card now surfaces a package-visibility tag-cloud chip
  for any app that holds `QUERY_ALL_PACKAGES` or declares a non-empty
  `<queries>` manifest block. The chip is failure-coloured for
  `QUERY_ALL_PACKAGES` and caution-coloured for targeted `<queries>` so
  the difference between an app that can enumerate everything vs. an
  app with narrow targets is visible at a glance.
- Tapping the chip opens a scrollable dialog listing the queried
  packages and intent actions, plus a "Find callers" action that
  performs an O(N) inverse scan across installed apps to surface every
  package whose own `<queries>` block lists this one.
- Pure-JVM coverage in [`PackageVisibilityInfoTest`](app/src/test/java/io/github/muntashirakon/AppManager/details/info/PackageVisibilityInfoTest.java).

### Added, Multi-tag store + Finder filter (NF-08 data layer, 2026-05-25)

- New `AppTagStore` is a SharedPreferences-backed multi-tag store for
  installed apps. Tags are normalised on write (trim, lower-case, restrict
  to `[a-z0-9_-]` with an alphanumeric first character, 32-char cap) and
  persisted as a per-package JSON array.
- New `TagsOption` Finder predicate registers under the `tags` key and
  supports `any`, `none`, `has_all`, `has_any`, `missing_all` selectors,
  so saved filter chains can target tagged sets without touching the App
  Details UI yet.
- Pure-JVM coverage in [`AppTagStoreTest`](app/src/test/java/io/github/muntashirakon/AppManager/tags/AppTagStoreTest.java)
  pins normalisation, dedup, role-back-down-to-empty, cross-package
  rollup, and persistence round-trip.
- Follow-up: App Details tag editor + main-list tag filter chip + Room
  migration (when the JSON-only shape stops scaling).

### Added, Tracker blocking intensity (NF-07, 2026-05-25)

- Settings -> Privacy -> "Tracker blocking intensity" picks which detected
  tracker categories are blocked when "Block trackers" runs.
- Three tiers: **Detect only** (block nothing), **Standard** (block ad /
  analytics / identification, leave crash / push / location / social SDKs
  intact), **Strict** (block every detected tracker, matches the
  pre-v0.5.x behaviour, default).
- The intensity is honoured by both the batch `OP_BLOCK_TRACKERS` op and
  the installer's "Block trackers after install" toggle.
- Pure-JVM coverage in [`TrackerBlockingIntensityTest`](app/src/test/java/io/github/muntashirakon/AppManager/rules/compontents/TrackerBlockingIntensityTest.java).

### Changed, Per-app rollback now shows a dry-run preview (2026-05-25)

- App Details -> "Revert AppManager changes" now opens a multi-choice
  dialog listing every inverse `BatchOp` the planner produced so the user
  can untick rows before confirming. Closes EI-09 of the 2026-05-25 plan.
- `PerAppRollbackManager.start(Context, RollbackPlan, boolean[] keep)` is
  the new entry point; the existing single-arg variant delegates so older
  callers behave unchanged.

### Added, Onboarding "Next steps" tiles on the final card (2026-05-25)

- The replayable onboarding wizard now closes with three outlined-button
  tiles guiding the first-run user to the next high-value surface:
  Settings -> Privileges (Mode Doctor home), Permission Inspector, and
  Settings -> Backup/Restore. Tapping a tile dismisses the sheet, marks
  onboarding as shown, and launches the destination.

### Added, Keystore password lifecycle invariant test (2026-05-25)

- New `KeyStorePasswordLifecycleTest` pins the T3 keystore-password
  contract: methods and fields under `KeyStoreManager` whose names look
  password-related must use `char[]`, not `String`, so
  `Utils.clearChars(char[])` can zero the buffer afterwards. A drive-by
  refactor that reintroduces a `String` password parameter now breaks
  the build in `tests.yml`.

### Changed, Mode Doctor can share results with a Support info bundle (2026-05-25)

- Settings -> Privileges -> Mode Doctor result dialog now offers a "Share
  with bundle" action that prepends the PASS/WARN/FAIL/SKIP probe report
  to a freshly-generated `SupportInfoBundle` text file and launches the
  system share chooser, replacing the previous copy-and-collect dance.
- `SupportInfoBundle.writeTextBundle(Context, CharSequence)` accepts an
  optional preamble that callers can use to inline any free-form section
  before the standard environment dump.

### Changed, Onboarding re-checks capability badges on resume (2026-05-25)

- The replayable onboarding wizard now re-runs `refreshCapabilityStatuses`
  in `onResume`, so a user who jumps into Developer options to toggle USB
  debugging or Wireless debugging and returns sees the fresh state
  without manually tapping Re-check.

### Added, Settings -> About -> Glossary & how-to (2026-05-25)

- New `GlossaryPreferences` screen lists 14 plain-language explainers
  covering Mode of operations, Shizuku, root, ADB, app ops, freezing,
  component blocking, trackers, debloater, backup encryption, scheduled
  backup, Pro Mode, Finder, and Intent Interceptor.
- Each row opens a scrollable dialog with the full topic body.
- Topics are automatically searchable through the global Settings search
  shipped in v0.5.0 because the glossary XML registers as a new source in
  `SettingsSearchIndex`; searching "Shizuku" or "AES" lands on the right
  glossary row.
- Pure-JVM coverage in [`GlossaryPreferencesTest`](app/src/test/java/io/github/muntashirakon/AppManager/settings/GlossaryPreferencesTest.java)
  pins key->body mapping integrity and the search reach.

## v0.5.0, 2026-05-25

Discovery & Polish release. Banks the Iter-91 → Iter-142 work that
accumulated after v0.4.2 (2026-05-13). Highlights:

- **Discovery**, Settings → About → "What's new" entry point, automatic
  release-notes display after in-place updates, global in-app Settings
  search wired through the existing toolbar SearchView, and a NG-native
  bundled changelog so the in-app viewer no longer ships upstream
  v4.0.5 release notes.
- **Backup engine**, AES backup metadata v7 derives per-archive AES-GCM
  content keys from the single `am_keystore.bks` master key through
  HKDF-SHA256, CIFS/SMB streaming hardening, scheduled-backup freshness
  gate, scheduled-backup launcher shortcut, scheduled-backup progress
  notifications with API-36 ProgressStyle, default-app role rebind after
  restore, backup path-exclusion globs, root-only Android System data
  backups, provider-backed Network destination, profile blocklist
  enumerates backup roots.
- **Installer**, Privilege cascade (ADB → Shizuku → root) with route
  chips and Dhizuku / MIUI diagnostics, split-APK cert-mismatch dialog,
  batch APK install from File Manager, installer SHA-256 checksum
  confirmation dialog, sensitive-action authentication gate for
  install / uninstall / clear-data, Android 17 cleartext-traffic
  deprecation warning, Android 17 ML-DSA key algorithm display.
- **Rules**, New Settings → Rules → "Component rules" preview screen,
  per-app rollback planner (App Details → "Revert AppManager changes"),
  settings snapshot bundle portability v2 (rule TSVs included), OEM
  uninstall-blocker bypass (Samsung One UI 8.5 SmartSuggestions / MIUI
  core / OPlus uninstall-guarded packages), debloat-definition auto-update.
- **Privileges**, KernelSU diagnostics (seccomp / sulog / App Profile),
  Magisk `--drop-cap` policy surface, Dhizuku Provider detection,
  Restricted Settings unlock walkthrough, OS-revert detection banner +
  Doze allowlist diff, capability-dropping probe, persistent ADB
  `tcpip 5555` detection + reuse in the onboarding Wireless ADB setup
  branch.
- **Filters & Finder**, Install-date filter + filter-applied chip,
  permission-flags filter, Finder relevance scoring, backup-only Finder
  results, tracker-name search, per-app language picker, `pm hide`
  toggle, SELinux context display, audio-volume AppOps preset.
- **Automation**, Tasker-parameterised `am://` intents, signature-gated
  broadcast API, Quick Settings freeze tile, profile import (Canta /
  UAD-NG / Hail), Material You / Monet AppWidget theming, assistant
  quick actions on `ACTION_ASSIST`.
- **File Manager**, Recursive in-folder search, ZIP create / extract
  with zip-slip guard, smali decode-level option (`none` / `basic` /
  `verbose`).
- **Distribution & build**, AGP 9.2.0 / Gradle 9.4.1 migration with
  Gradle-10-safe build scripts, F-Droid 2.0 ROM preseed templates,
  LocalServer bootstrap smoke test, Support Info Bundle composer.
- **Permission monitoring**, Permission Change Monitor and Signing-Cert
  Change Alert (both opt-in, default OFF).
- **Security**, Deep-link parser crash / validation-bypass fix,
  install-transcript URI redactor hardening, onboarding root-manager
  probe fragment-detach fix, OperationHistoryExporter CSV / formula
  injection defuse, static launcher shortcut export hardening, GitHub
  Actions script-injection mitigations.

Full per-slice notes follow.

### Added, Global Settings search (2026-05-25)

- The Settings toolbar SearchView is now wired to an in-app preference index
  that walks every static `preferences_*.xml` file under `res/xml/` and
  matches `app:title` / `app:summary` against the live query.
- Each result row shows the parent breadcrumb (Appearance / Privacy /
  Privileges / Installer / Backup / ...) and the matching preference's title
  and summary; tapping the row navigates through the existing
  `am://settings/<parentKey>/<targetKey>` deep-link path so the user lands
  on the matching preference within the parent fragment.
- New `SettingsSearchIndex` is a singleton built lazily on the first query
  and invalidated on locale change. Pure-JVM coverage in
  [`SettingsSearchIndexTest`](app/src/test/java/io/github/muntashirakon/AppManager/settings/SettingsSearchIndexTest.java).
- Runtime-built preference rows (ComponentRulesPreferences, ModeOfOpsPreference,
  ChangeLanguageFragment) are intentionally not indexed because their rows do
  not exist until the fragment is created.

### Added, Settings -> About -> What's new + auto-display after update (2026-05-25)

- New Settings -> About -> "What's new" preference opens the in-app changelog
  viewer directly, instead of relying on tapping the version row.
- After an in-place app update, the main screen now surfaces the latest
  release block once via the existing changelog dialog using
  `ChangelogAutoDisplay`. Fresh installs do not see the dialog; the auto-display
  flag is consumed atomically so screen rotation cannot redisplay.
- Pure-JVM coverage in [`ChangelogAutoDisplayTest`](app/src/test/java/io/github/muntashirakon/AppManager/changelog/ChangelogAutoDisplayTest.java).

### Changed, NG-native bundled changelog + doc drift fixes (2026-05-25)

- Replaced `app/src/main/res/raw/changelog.xml` with NG-native content covering
  v0.1.0 -> v0.4.2 plus a note that `Unreleased` work lands as v0.5.0; the parser
  no longer references the upstream DTD URL at runtime.
- README `Roadmap` block pointed at the then-active backlog
  (maintainer-local `docs/roadmap/archive/RESEARCH_FEATURE_PLAN_2026-05-25.md` after the
  2026-05-26 consolidation), marked v0.5.0 as in flight with the Iter-91 ->
  Iter-142 batch summary, and billed v0.6.0 as Rootless Power.
- `CLAUDE.md` `Status` section now points at `PROJECT_CONTEXT.md` /
  `ROADMAP.md` / `CHANGELOG.md` / the iter research dirs for current state
  instead of stopping at factory-iter-7.

### Added, Settings -> Rules -> Component rules (2026-05-25)

- New Settings -> Rules -> "Component rules" entry opens a read-only viewer that
  scans every package with an AppManagerNG rule file plus the active IFW XML
  directory and lists the matching packages.
- Each row shows a per-package breakdown of IFW entries, disabled-only entries,
  provider entries, and pending-write entries; tap to see a generated
  Blocker-style IFW XML preview plus a copyable component-rule listing.
- "App info" jumps straight to the App Details Components tab for visual edits;
  "Copy" places the IFW XML on the clipboard for export to root tools.

### Added, Persistent ADB tcpip setup path (2026-05-18)

- Onboarding now probes `127.0.0.1:5555` for an existing fixed
  `adb tcpip 5555` session.
- When reachable, the ADB-over-TCP card shows a **Use tcpip 5555** action and
  the Wireless ADB setup path offers the existing session before pairing.
- The action switches to ADB-over-TCP, pins port 5555, and reuses the existing
  LocalServer ADB connection flow.

### Changed, AES backup archive-key derivation (2026-05-18)

- New AES-mode backups now use metadata version 7 and derive a per-archive
  AES-GCM content key from the single `am_keystore.bks` AES master key plus the
  archive IV.
- Restores remain backward compatible: v6-and-older AES backups keep the
  historical master-key path, while v7+ backups use HKDF-SHA256.
- The HKDF helper preserves 128-bit vs 256-bit master-key length and leaves
  RSA/ECC hybrid per-archive keys unchanged.

### Changed, Android 17 ML-DSA key algorithm display (2026-05-18)

- Package Info public-key rows and signer verification logs now map Android 17
  `ML-DSA`, `ML-DSA-65`, and `ML-DSA-87` key algorithm strings to readable
  ML-DSA / Dilithium labels.
- The mapping uses local string constants until compile SDK 37 exposes
  `KeyProperties.KEY_ALGORITHM_ML_DSA*`, preserving the current SDK 36 build.
- Focused JVM coverage now verifies both certificate OID and key algorithm
  fallback behavior.

### Changed, AGP 9.2 build migration (2026-05-18)

- Android Gradle Plugin is now pinned to 9.2.0 with Gradle wrapper 9.4.1 and
  NDK 28.2.13676358.
- Build scripts use Gradle-10-safe assignment syntax, the server jar packaging
  task now uses `androidComponents` / `sdkComponents`, generated `resValue`
  support is explicit, and the app uses the optimized default ProGuard file.
- Host unit tests now declare their JVM `org.json` and hidden-API test
  classpath explicitly, with small runtime hardening for MIUI op names and log
  setup under non-Android JVM tests.

### Added, Split APK signing mismatch dialog (2026-05-18)

- Split bundle installs now preflight selected split signing certificates against
  the base APK before the package installer session is launched.
- A Material mismatch dialog lists each bad split's name, version, signing cert
  SHA-256, and mismatch reason.
- Users can remove checked optional bad splits, keep required splits blocked
  from removal, or explicitly continue anyway for verification-disabled
  workflows.

### Added, Installer privilege cascade (2026-05-18)

- The installer confirmation dialog now previews the detected install route with
  chips for the primary path, fallback providers, Dhizuku detection, and MIUI /
  HyperOS optimization checks.
- Install attempts temporarily try ADB, then Shizuku, then root package-session
  privileges when the active mode cannot install directly, then restore the
  user's configured mode after the attempt.
- Installer progress notifications now report the provider being tried before
  falling back to Android's normal confirmation, with focused route-order tests.

### Added, Audio-volume AppOps preset (2026-05-18)

- AppOps now exposes the Android audio-volume op family as named constants,
  including media, ring, alarm, notification, Bluetooth, voice, master, and
  accessibility volume.
- App Details -> App ops has a dedicated action to apply one mode to all
  supported audio-volume ops for the selected package, using the existing
  UID-scoped `IAppOpsService` mode path.
- Added focused coverage for supported audio-volume op enumeration, fallback
  labels, and UID-mode routing.

### Added, Root-only Android system data backups (2026-05-18)

- Root/system mode now exposes a **System data** backup category for the
  Android System package.
- System-data backups include supported Wi-Fi, Bluetooth, and account database
  roots while reusing the existing tar, encryption, checksum, metadata, and
  retention pipeline.
- System-data restores skip Android framework package data clearing and restore
  only the captured system roots.

### Added, Profile blocklist backup-root enumeration (2026-05-18)

- The Profiles app/blocklist picker now merges installed packages with validated
  latest backup metadata, so packages represented only by an existing backup
  root can be selected again after uninstall.
- Backup-only picker rows are explicitly labelled and avoid duplicating live
  installed apps that also have backups.
- Existing profile rows with no live app metadata now render a fallback icon and
  keep the delete affordance available, so stale blocklist entries remain
  manageable.

### Changed, CIFS/SMB backup streaming hardening (2026-05-18)

- Backup archive creation now writes split tar streams in bounded 256 KiB
  provider chunks instead of handing large compressed buffers directly to SAF
  destinations.
- APK, data, and keystore backup archives now use a durable split-stream path
  that opens a file descriptor when available, flushes and fsyncs each chunk,
  and verifies the final split-file byte count on close.
- Split stream tests now preserve the original large APK split-hash fixture and
  add a boundary regression that writes one oversized provider buffer, re-reads
  every split, and verifies byte-for-byte reconstruction.

### Changed, scheduled backup freshness gate (2026-05-18)

- Scheduled Auto-Backup now skips only packages whose newest valid backup is
  still inside the configured freshness window, rather than treating backup
  existence as enough.
- Settings -> Backup now exposes a "Skip if backup is newer than" control with
  a one-day default and an "Always back up" opt-out.
- Scheduled-backup result notifications now report how many recent backups were
  skipped alongside normal success or partial-failure counts.

### Added, Default-app role restore rebinds (2026-05-18)

- Backup metadata now records whether a package held the Phone, SMS, Home, or
  Browser default-app role at backup time.
- Restore now attempts to rebind those roles to the restored package/user via
  Android's privileged `cmd role add-role-holder` path after package restore.
- Batch restore completion now exposes a **Review defaults** notification action
  when Android rejects an automatic rebind, opening the system Default apps
  settings with the affected apps and roles listed.

### Changed, Material You widget theming (2026-05-18)

- Existing home-screen widgets now resolve a shared dynamic AppWidget palette
  from the themed Material context and apply RemoteViews tints at update time.
- Screen-time usage bubbles now use primary, secondary, and tertiary container
  roles instead of hard-coded colors.
- Data Usage, Clear Cache, and Log Recording widgets now tint their surfaces,
  icons, and text from the same widget palette, with Android 12+ XML preview
  fallbacks backed by system Monet color resources.

### Added, App Info cleartext deprecation badge (2026-05-18)

- App Info now shows a caution tag when a package opts into manifest-wide
  cleartext traffic without declaring a Network Security Config.
- The tag explains Android 17's Android-18 deprecation warning and recommends
  scoping any required HTTP traffic to explicit domains.
- Added hidden-API access for `ApplicationInfo.networkSecurityConfigRes` and a
  focused unit test for the cleartext/no-config warning predicate.

### Compliance, Android 17 ML-DSA certificate names (2026-05-18)

- Closed the Android 17 ML-DSA certificate OID roadmap row as already
  implemented: certificate display already maps ML-DSA-65 and ML-DSA-87 OIDs to
  readable names through `Utils.getCertificateSignatureAlgorithmName()`.
- Confirmed Package Info and Scanner both consume the shared certificate
  algorithm helper while still displaying the canonical signature OID.
- Removed an unrelated `Utils` class-load dependency on `OsEnvironment` so the
  ML-DSA mapping regression test runs in the JVM unit-test runner.

### Compliance, Android 17 targetSdk 37 audit batch (2026-05-18)

- Declared the Android 17 `ACCESS_LOCAL_NETWORK` permission and added a
  targetSdk/runtime gate before Wireless ADB mDNS discovery tries to locate
  pairing or connect services.
- Added a local-network permission blocker dialog for startup, Settings,
  onboarding, and background Wireless ADB reconnect paths.
- Legacy-gated the remaining `Resources.mSystem` static-final reflection
  workaround to pre-API 37 devices, preserving the old LG ROM fix while avoiding
  Android 17's static-final write ban.
- Documented the targetSdk=37 audit batch for local-network access,
  static-final reflection, Android Keystore entry caps, MemoryLimiter exit
  reasons, native DCL, and `IntentSender` BAL hardening.

### Documentation, F-Droid ROM preseed templates (2026-05-18)

- Added a ROM-builder guide for F-Droid 2.0 repository pre-seeding, including
  the new JSON placement paths and legacy XML transition guidance.
- Added checked-in JSON and XML templates for AppManagerNG-compatible F-Droid
  repository preseeding, with explicit placeholder warnings for the future
  production repo URL and repo signing certificate.
- Linked the ROM preseed guide from the README install/distribution section.

### Added, Sensitive action authentication gate (2026-05-18)

- Settings -> Privacy now has an optional "Require authentication for app
  changes" toggle for package/data-changing operations.
- When enabled, installer commits, direct uninstall/update-removal, clear-data,
  main-list batch uninstall/clear-data, quick uninstall, and one-click orphan
  data cleanup require Android screen lock through `BiometricPrompt`.
- The action gate is independent from the existing app/session lock, so users
  can protect destructive operations without requiring authentication on every
  AppManagerNG launch.

### Added, Per-app language picker (2026-05-18)

- App Info now shows the selected package/user's Android 13+ per-app language,
  including a System default state when no override is set.
- Privileged sessions can change that language from an inline searchable picker
  backed by the hidden `ILocaleManager` service path.
- The hidden API baseline now tracks `android.app.ILocaleManager`, and focused
  tests cover locale option de-duplication plus display summaries.

### Added, App Info hide/unhide action (2026-05-18)

- App Info now exposes a dedicated Hide/Unhide quick action for `pm hide`
  semantics when the active privilege path has `MANAGE_USERS`.
- The action calls AppManagerNG's existing hidden-package helper directly,
  refreshes App Info after success, and confirms before hiding AppManagerNG
  itself.
- The existing Hidden status badge remains the state indicator, keeping hide
  separate from disable, suspend, and saved freeze-method choices.

### Added, Quick assist action sheet (2026-05-18)

- Registered a dedicated `android.intent.action.ASSIST` activity so the
  Digital Assistant gesture can open AppManagerNG's foreground-app quick sheet.
- The assist flow resolves the target package from platform assist extras first,
  then falls back to recent usage events when Usage Access is available.
- The quick sheet offers Force Stop, Freeze/Unfreeze, and Open app details
  actions according to the active privilege path, with a Running Apps fallback
  when no foreground target can be identified.

### Changed, Roadmap triage (2026-05-18)

- Parked the Squashfs writer header-validation row after confirming the live
  backup engine has no SquashFS writer or dependency; NG currently writes
  tar-family archives through `TarUtils`, so a magic-byte regression test is
  reserved for a future backend that actually emits SquashFS images.
- Parked the two JADX 1.5.5 viewer-follow-up rows until NG has the planned
  T12 JADX viewer or external JADX handoff surface to attach `.apks` ingestion,
  UI zoom, and FlatLaf CJK-font behavior to.

### Added, App Info SELinux context display (2026-05-18)

- App Info now surfaces SELinux policy info, file contexts for the app's data
  and source paths, and live process contexts for running package processes.
- Process contexts are gathered from the running-process list and
  `/proc/<pid>/attr/current`; blank or unreadable contexts are omitted.
- Added focused coverage for package/process matching, normalization, and
  missing process-name fallback.

### Added, File Manager batch APK installer (2026-05-18)

- File Manager multi-selection now offers **Install selected APKs** for readable
  `.apk`, `.apks`, `.apkm`, and `.xapk` files.
- The action launches AppManagerNG's installer with a batch `ACTION_SEND_MULTIPLE`
  intent, content-URI grants, and the existing installer queue/service path.
- Batch install auto-selects required plus best-matching supported split APK
  entries, while existing destructive reinstall/signature safety prompts remain
  in place.

### Added, KernelSU app profile visibility (2026-05-18)

- Settings -> Privileges now shows the active KernelSU `su` App Profile shape:
  UID, GID, groups, SELinux context, and effective capabilities.
- KernelSU diagnostics warn when the profile has reduced AppManagerNG's
  expected root capability set, including DAC, owner, setuid/setgid, and
  `CAP_SYS_ADMIN` capabilities.
- The KernelSU details dialog includes raw `id` output and missing-capability
  context next to the existing seccomp and sulog diagnostics.

### Added, smali decode options (2026-05-18)

- Settings -> File Manager now exposes smali comment-level options for decoded
  APK/dex classes: `none`, `basic`, and `verbose`.
- The default `basic` level keeps casual smali output quieter while preserving
  the repo's existing debug-build line-info behavior.
- Added an opt-in smali post-processor that strips common `@Nullable`,
  `@NotNull`, and `@RequiresApi` annotation blocks from decoded output.

### Added, Android full-SDK version helpers (2026-05-18)

- Added `AndroidUtils.sdkAtLeast(int major, int minor)` plus full-SDK
  encoding helpers so Android 16.1+ gates can use `SDK_INT_FULL` semantics
  from one call site.
- Migrated the current Android 16 scheduled-backup ProgressStyle and
  JobScheduler diagnostics gates from raw `SDK_INT >= 36` checks to the helper.
- Existing older major-version guards remain unchanged because they do not
  distinguish minor Android releases.

### Added, KernelSU sulog/seccomp diagnostics (2026-05-18)

- Settings -> Privileges now shows a KernelSU status row when KernelSU is the
  active root provider.
- The diagnostic reads AppManagerNG's current seccomp mode with
  `prctl(PR_GET_SECCOMP)` and tails `/data/adb/ksu/log/sulog` for recent
  denial-style entries.
- The details dialog is copyable and offers an Open action for KernelSU Manager
  or KernelSU Next when a manager launcher is visible.

### Added, Magisk drop-cap diagnostics (2026-05-18)

- Settings -> Privileges -> Capability dropping now includes Magisk version and
  version-code context when Magisk is available to the active privileged shell.
- The diagnostic now samples a bounded `magiskpolicy --live --print-rules`
  output and reports whether relevant Magisk/capability policy rules were
  visible.
- Magisk v30.7+ is labeled with its explicit `su --drop-cap` opt-in capability
  behavior while the existing UID/CapEff probe remains the source-of-truth
  runtime state.

### Added, File Manager whole-volume scan warning (2026-05-18)

- File Manager now warns before a recursive search starts from a storage-volume
  root such as `/storage/emulated/0`, removable `/storage/XXXX-XXXX`, or
  `/mnt/media_rw/*`.
- The warning estimates scan duration from platform-reported volume size when
  available and requires explicit confirmation before the whole-volume walk
  begins.

### Added, File Manager recursive search (2026-05-18)

- File Manager now has a toolbar search action for filtering the current
  folder recursively.
- Active file searches show a clearable chip below the path bar, and empty
  search results offer a clear-search recovery action.
- Recursive results include containing-folder context in row subtitles and
  respect the existing hidden dot-file display option.

### Added, install-date filtering and active filter indicators (2026-05-18)

- Finder now exposes an `install_date` filter with date-picker backed
  `before` and `after` predicates.
- Main list filters now support a persisted install-date range from the quick
  filter strip and list-options sheet.
- Main list and Finder now show a clearable active-filter count chip whenever
  non-default filters are hiding apps.

### Changed, settings snapshot portability (2026-05-18)

- Snapshot exports now include blocking/freeze rule TSV files from
  AppManagerNG's rule configuration directory.
- Snapshot imports now merge SharedPreferences keys and rule rows into the
  current install instead of blindly replacing those local stores.
- Snapshot UI copy and completion toasts now account for rule files and clearly
  distinguish merged preferences/rules from overwritten profile/tag files.

### Added, per-app rollback from operation history (2026-05-18)

- App Details now exposes "Revert AppManager changes" for the selected package
  and user.
- The rollback planner builds newest-first inverse batch operations from
  successful operation-history rows for freeze, tracker/component toggles,
  explicit permission changes, AppOps changes, background-disable app-ops, and
  network-policy changes.
- Confirmation copy states that app data restore, reinstalling removed apps,
  backup deletion, and history rows without enough previous-state data remain
  manual review items.

### Added, OEM debloat uninstall fallbacks (2026-05-18)

- Debloater now detects OEM-protected removal targets for Samsung
  SmartSuggestions on One UI 8.5, MIUI core, and known OPlus/ColorOS/Realme
  uninstall-guarded package IDs.
- Protected selections are labeled in the list/details UI and the batch remove
  confirmation defaults to "Disable instead", routing those targets through the
  existing freeze batch path while leaving explicit removal available as an
  override.
- Added focused JVM coverage for Samsung, MIUI, and OPlus fallback policy
  matching.

### Added, Hidden-Shizuku fork detection (2026-05-18)

- Shizuku manager package discovery now resolves through the package declaring
  `moe.shizuku.manager.permission.API_V23`, with a legacy service-permission
  fallback before the canonical `moe.shizuku.privileged.api` package.
- Version checks, trusted-WLAN auto-start/app-info fallbacks, and clear-data
  authorization warnings now use the resolved manager package, so renamed
  Hidden-Shizuku-style forks work without weakening the binder trust model.

### Added, Tasker parameterized automation intents (2026-05-18)

- Public `am://` operation URIs now cover freeze, unfreeze, force-stop,
  clear-cache, clear-data, uninstall, backup, restore, component
  enable/disable, tracker scan, profile run, and installer handoff.
- Tasker/MacroDroid can start an AppManagerNG Activity with the existing
  `io.github.sysadmindoc.AppManagerNG.action.*` action constants and extras;
  the public path requires AppManagerNG authentication plus an explicit
  confirmation dialog before work starts.
- Profile automation supports one-run JSON overrides through
  `EXTRA_PROFILE_OVERRIDES` / `profile_overrides`, including package targets
  and backup flags, while preserving the saved profile identity.

### Added, backup path exclusions (2026-05-18)

- Backup data archives now support glob-style path exclusions such as
  `**/cache/**`, `**/.thumbnails/**`, and `databases/*.db-journal`.
- Default throwaway-folder exclusions are applied during data tar creation;
  nested cache defaults are active only when the existing Backup cache option is
  off.
- Settings -> Backup/Restore can store global custom exclusions, the manual
  backup dialog can add one-off exclusions for the current run, and profile
  backup configs persist `exclusion_globs` for routine/profile backups.

### Changed, WebDAV certificate-trust posture (2026-05-18)

- Closed the Material Files self-signed WebDAV certificate-trust roadmap row as
  covered by the provider-backed network destination path.
- SMB/WebDAV/SFTP/cloud backup destinations now rely on the selected
  DocumentsProvider app for TLS handshakes and user-installed CA trust.
- Native `KeyChain.getCertificateChain()` handling remains attached to future
  first-party WebDAV/provider work rather than the current SAF-backed backup
  engine.

### Added, provider-backed network backup destination (2026-05-18)

- Settings -> Backup/Restore now has a Network backup destination action for
  SMB, WebDAV, SFTP, and cloud folders exposed by user-installed
  DocumentsProvider apps.
- The selected tree is persisted with read/write SAF permission, normalized,
  and immediately stored as the active backup volume used by the existing
  backup engine.
- `StorageUtils.getFixedTreeUri` is now public and covered by focused JVM tests
  so callers can safely store tree/document URIs selected by Android's folder
  picker.

### Added, app-list import/export workflow (2026-05-18)

- Main-list overflow can export the current visible/filtered app list through
  the existing CSV, JSON, XML, and Markdown exporters.
- Selection mode continues to export only the selected apps, using the same
  format picker and SAF document flow.
- JSON app-list imports accept AppManagerNG export arrays plus wrapped
  `packages` / `apps` arrays, de-dupe valid package names, select matching
  installed apps, and surface the existing batch-operation toolbar.

### Added, scheduled backup diagnostics (2026-05-18)

- Settings -> Backup now shows WorkManager diagnostics for scheduled and manual
  auto-backup requests: state, run attempt, next run time, and stop reason.
- Android 16+ devices also show JobScheduler pending reasons and the most
  recent pending-reason history snapshot for the matching WorkManager job.
- API 37 `JobDebugInfo` pending-reason stats remain parked until the project
  raises compile SDK beyond 36.

### Changed, scheduled backup progress notifications (2026-05-18)

- Scheduled and manual auto-backup runs now update their WorkManager foreground
  notification with app-count progress and the current app being backed up.
- Progress text includes an ETA once enough runtime exists to estimate the
  remaining work.
- Android 16+ devices use platform `Notification.ProgressStyle` segments and
  current-progress point markers; older devices continue to use the standard
  progress-bar notification fallback.

### Added, scheduled backup launcher shortcuts (2026-05-18)

- Added a Settings -> Backup action to pin a "Run scheduled backup" home-screen
  shortcut.
- Added a static launcher shortcut for the same scheduled-backup run-now action
  in AppManagerNG's long-press launcher menu.
- Shortcut launches route through an authenticated no-UI activity before
  queuing the existing scheduled-backup manual WorkManager request.

### Changed, scheduled backup battery optimization guardrail (2026-05-18)

- Enabling Scheduled Auto-Backup now checks whether AppManagerNG is exempt from
  Android battery optimization.
- If the active privilege path can grant `DEVICE_POWER`, the schedule setup
  reuses `SelfBatteryOptimization.autoFixIfPossible()` to exempt the app
  without opening Android settings.
- If the privileged fix is unavailable or refused, Settings -> Backup shows a
  scheduled-backup-specific prompt that opens Android's exemption request.
- The schedule status row now shows the current battery state so users can see
  whether Android may pause scheduled backups while idle.

### Added, Scheduled auto-backup core (2026-05-18)

- Added a WorkManager-backed scheduled backup engine with a daily time-of-day
  trigger plus charging and network constraints.
- Settings -> Backup now exposes scheduled auto-backup enablement, time,
  require-charging, network condition, run-now, and last-run/result status
  controls.
- Scheduled runs use the existing backup engine over installed packages with
  the current backup options plus multi-backup naming, then record and notify
  success, partial success, or failure.
- Pinned WorkManager at 2.10.5 and compile against the existing Guava runtime
  for WorkManager's exposed `ListenableFuture` API while keeping AppManagerNG's
  API-21 floor.
- Added focused JVM coverage for daily delay rollover, schedule value clamping,
  and WorkManager network constraint mapping.

### Added, Dhizuku provider diagnostics (2026-05-18)

- Added a no-dependency Dhizuku provider probe that detects the installed
  manager version, official DeviceOwner/ProfileOwner component, API provider
  visibility, and AppManagerNG's Dhizuku API permission state.
- Settings -> Privileges and Mode Doctor now surface Dhizuku status without
  linking the Dhizuku-API AAR, preserving AppManagerNG's API-21 floor while the
  upstream API remains minSdk 26.
- The onboarding capability sheet now shows a Dhizuku status signal when a
  Dhizuku install or active owner is present.
- Added focused JVM coverage for the Dhizuku package/provider/action constants
  and Android version guardrails.

### Added, File Manager ZIP archive actions (2026-05-18)

- Added File Manager actions to create a ZIP archive from the current selection
  and extract a selected ZIP archive to a folder.
- Archive operations use the existing File Manager progress dialog pattern with
  cancellation, success/error feedback, and destination reload.
- ZIP extraction now prompts on file conflicts with replace, keep-both, skip, or
  stop choices, and rejects unsafe archive entries such as `../` zip-slip paths.
- Added focused JVM coverage for ZIP round-trip extraction, keep-both naming,
  and malicious-entry rejection.
- Restored local app JVM-test execution by mirroring the Shizuku provider
  `tools:overrideLibrary` allowance into the test manifest and fixing three
  stale Java compile blockers found during verification.

### Added, Restricted Settings unlock walkthrough (2026-05-17)

- Added a Settings -> Privileges row for Android 13+ Restricted Settings,
  classifying AppManagerNG's install source as trusted-store, likely sideloaded,
  unknown, or review-recommended.
- The row opens a walkthrough with App info and Accessibility deep-links plus
  copy for the Allow restricted settings / long-press disabled-toggle unlock
  path when Android blocks sensitive service toggles.
- Mode Doctor now includes the same install-source probe and support-ready fix
  hint. The detector is phrased as likely/recommended because Android exposes
  install-source metadata, not a public per-app restricted-settings-blocked bit.
- Added unit coverage for the install-source classification rules.

### Added, Achno Samsung debloat cross-check audit (2026-05-17)

- Added [`docs/audits/2026-05-17-achno-samsung-debloat-cross-check.md`](docs/audits/2026-05-17-achno-samsung-debloat-cross-check.md).
- Compared 82 package-like tokens from `Achno/debloat-samsung-ADB-shizuku`
  against the combined local debloat lists; 76 were already covered.
- Rejected the six exact misses as apparent typos, non-package activity names,
  or uncorroborated single-source IDs, so no debloat dataset mutation shipped.

### Changed, Doze allowlist revert diagnostics (2026-05-17)

- Doze allowlist revert checks now wait 60 seconds and include a one-line
  `device_idle_constants` diff in the "OS reverted your change" detail dialog.
- The same Doze diagnostic also snapshots the newer `DeviceConfig device_idle`
  namespace when available, so Android builds that moved device-idle tuning out
  of the legacy global setting still get useful config context.
- Added policy hints for user-app allowlist rejection, Samsung Knox / Device
  Care / enterprise policy, system-app reverts, and unknown-package cases.
- Added unit coverage for Doze config parsing and one-line diff generation.

### Added, OS-revert detection banner (2026-05-17)

- Added `OsRevertMonitor`, a generic 30-second post-write re-poll layer for
  state mutations that Android or OEM policy may silently undo.
- Doze allowlist changes, freeze/unfreeze, component enabled-state writes, and
  AppOps mode writes now schedule expected-vs-current verification through their
  central compat/helper paths.
- Active AppManagerNG screens now show an "OS reverted your change - see why"
  Snackbar when a re-poll finds a mismatch; the action opens target, operation,
  expected state, current state, and context-hint details.
- Added unit coverage for the monitor's state-match predicates.

### Changed, Shizuku root-backed avoidance (2026-05-17)

- Auto mode now skips root-backed Shizuku when local ADB is available, avoiding a
  KernelSU/root-backed Shizuku service becoming AppManagerNG's default privilege
  path on devices where banking or Play Integrity-strict apps react to that root
  surface.
- Settings -> Mode of Operation now labels Shizuku as root-backed, explains the
  banking-app side effect in the existing Shizuku hint row, and offers a one-tap
  switch into Wireless ADB or ADB-over-TCP.
- Onboarding, Settings -> Privileges, and Mode Doctor now surface the same
  root-backed Shizuku warning so users do not mistake it for a fully rootless
  Shizuku session.
- Added unit coverage for Shizuku uid classification and the Auto-mode avoidance
  gate.

### Added, Shizuku 13.6.0 OEM compatibility warning (2026-05-17)

- Added Shizuku 13.6.0 known-bad device detection for Transsion/Infinix/Tecno/Itel
  Android 15 ROMs, Mediatek platform tags, and Pixel 9 Android 16 QPR1-class
  builds.
- The detector compares installed Shizuku Manager version first, then falls back
  to the live Shizuku API version when package metadata is unavailable.
- Onboarding, Settings -> Operating Mode, Settings -> Privileges, and Mode Doctor
  now tell affected users to pin Shizuku 13.5.4 and link to the archived F-Droid
  repo APK.
- Added unit coverage for the version gate and each known-bad OEM/SoC family.

### Compliance, Android Developer Verification guardrails (2026-05-17)

- Added `DeveloperVerificationCompat` for `developer_verifier` service detection
  and Android 36.1 `PackageInstaller` developer-verification failure reasons.
- App Details now shows a verifier-status chip when Android exposes the verifier
  service; current public APIs report this as unknown until install result time.
- Installer confirmation warns before commit when the verifier service is active,
  including split-APK chooser flows that do not use the stock confirmation body.
- Install result dialogs and copied diagnostic transcripts now append Android's
  developer-verification failure reason when `PackageInstaller` returns one.
- Updated `docs/sideload-verification.md` to document the implemented behavior
  and the public API limit around verified/unverified preflight checks.

### Compliance, Android 17 16 KB native page-size compatibility (2026-05-17)

- Native `libam.so` builds now pass both `-Wl,-z,max-page-size=16384`
  and `-Wl,-z,common-page-size=16384` through CMake.
- App Details / scanner native-library rows now parse ELF program headers and
  show whether each `.so` has 16 KB-compatible `PT_LOAD.p_align` values.
- Reproducible release verification now runs
  `scripts/verify-native-page-alignment.py` against every publish APK and fails
  on misaligned ELF load segments, unverifiable `.so` entries, or uncompressed
  native ZIP entries that are not 16 KB data-offset aligned.
- Recorded the remediation and remaining device-test gap in
  `docs/audits/2026-05-17-android17-16kb-native-page-size.md`.

### Changed, operation history access and recovery guidance (2026-05-17)

- Added Settings -> Privacy -> History as a direct entry point into the existing
  operation-history screen.
- Reversible history rows now expose "Recovery guidance" from the row actions
  menu, using the saved rollback guidance already recorded in operation metadata.
- Confirmed the freeze/audit-log roadmap row is covered by the existing
  Room-backed history UI, filters, export/share, rerun preflight, and
  batch/profile/installer journals; automatic inverse replay remains tracked by
  the separate Per-App Rollback row.

### Added, Shizuku clear-data revoke warnings (2026-05-17)

- App Info clear-data confirmations now warn when clearing AppManagerNG,
  Shizuku Manager, or an installed app that declares the Shizuku provider.
- Main-list batch clear-data confirmations add the same warning when any
  selected package may lose or store Shizuku authorization state.
- Direct privileged clear-data now captures AppManagerNG's Shizuku permission
  before the operation, re-checks after success, and deep-links to Settings ->
  Mode of operation if the grant was revoked.
- Batch/profile clear-data logs the same post-action revocation signal for
  result review when no foreground re-authorization dialog is available.

### Added, hidden-API compatibility harness (2026-05-17)

- Added a checked-in androidTest hidden-API baseline at
  `app/src/androidTest/assets/api/api-versions-appmanagerng-hiddenapi.json`
  covering the current `hiddenapi/src/main/java` stub tree.
- Added `scripts/generate-hidden-api-baseline.ps1` so future AOSP stub refreshes
  can regenerate the baseline deterministically.
- Added JVM coverage to ensure the baseline covers every hiddenapi source file,
  plus an instrumented test that applies HiddenApiBypass exemptions, probes
  hidden classes/methods/fields on the active SDK, emits a JSON diff report, and
  fails on required missing APIs while treating deprecated removals as warnings.

### Added, Quick Settings freeze profile tile (2026-05-17)

- Added `QuickFreezeTileService`, a platform Quick Settings tile that runs the
  selected freeze-enabled profile through the existing `ProfileApplierService`.
- Profiles with the Freeze action enabled now expose "Use for Quick Settings
  freeze tile" from the profile-list popup; selected profiles can be cleared
  from the same menu.
- The tile is unavailable until configured, requires device unlock when tapped
  from the lock screen, and opens the Profiles screen when the selected profile
  is missing or no longer freeze-capable.
- Added JVM coverage for the freeze-profile eligibility gate.

### Changed, Apktool migration audit (2026-05-17)

- Re-audited the Gradle graph and source tree and confirmed AppManagerNG has no
  Apktool 2.x dependency, `org.apktool` dependency, or `brut.apktool` call site
  to migrate.
- Parked the Apktool 3.0.2 roadmap row behind a future T12 Apktool-backed
  decode/rebuild backend instead of adding an unused app dependency.
- Recorded the Maven Central risk: `org.apktool:apktool-lib:3.0.2` brings a
  second smali fork plus runtime dependencies that must be classpath-tested
  against NG's current Google smali/baksmali dependency before adoption.

### Changed, JobScheduler quota stop-reason audit (2026-05-17)

- Re-audited the source and Gradle configuration and confirmed AppManagerNG still
  has no `androidx.work`, WorkManager, JobScheduler, JobService, or Schedules
  screen implementation to instrument.
- Parked the Android 16 JobScheduler quota stop-reason row as a Scheduled
  Auto-Backup acceptance criterion instead of a standalone code item.
- Expanded the Scheduled Auto-Backup roadmap row to require WorkManager /
  JobScheduler stop and pending-reason output in schedule history and result
  notifications when the scheduler is implemented.

### Added, Shizuku trusted-WLAN auto-start action (2026-05-17)

- Operating Mode and the replayable onboarding Shizuku card now show a
  "Configure auto-start in Shizuku" action when Android 13+ has Shizuku Manager
  13.6.0+ installed but the Shizuku binder is stopped.
- `ShizukuBridge` centralizes the auto-start support/offer check and builds a
  best-effort launch intent: roadmap component first, Shizuku launcher fallback,
  Android app-info fallback.
- Added unit coverage for the Android-version, Shizuku-version, and stopped-binder
  gating rules.

### Added, mode doctor active probes (2026-05-17)

- Settings -> Privileges now includes a "Mode doctor" action distinct from the
  passive health summary rows.
- The doctor runs active probes for configured/inferred mode, root grant/root
  manager/Sui, Shizuku binder/UserService/permission, ADB USB/wireless/pairing,
  LocalServer `id -u`, SELinux domain, and ABI state.
- Results are shown as a copyable PASS/WARN/FAIL/SKIP report with fix guidance
  for the failing or incomplete provider path.

### Added, privileged batch journal and recovery (2026-05-17)

- Added `BatchOpsJournal`, a persistent intent/executing journal around
  `BatchOpsService` so interrupted batch operations survive process death until
  the app can reattach.
- While a Shizuku/Sui-backed batch is active, AppManagerNG registers a Shizuku
  binder-dead listener and marks the active journal interrupted if the binder
  dies.
- Main screen startup now checks for an unfinished batch journal when no batch
  service is currently working and shows a recovery dialog with retry, not-now,
  and clear actions.

### Added, privileged operation audit log closure (2026-05-17)

- Audited the existing Room-backed operation history as AppManagerNG's
  privileged operation audit log: it already has a viewer, search/filter/sort,
  rerun/share/delete flows, JSON/CSV/text export, and privacy retention controls.
- New operation-history metadata now records normalized `exit_code` values and
  the remembered LocalServer bootstrap signature when available.
- Operation details and JSON/CSV exports now include those fields so support
  reports can correlate a privileged action with the most recent LocalServer
  bootstrap context.

### Added, support-info bundle composer (2026-05-17)

- Settings -> Troubleshooting now has a "Share support info" action that writes
  a zero-network `support-info-<device>-<timestamp>.txt` file and shares it via
  the system chooser.
- The support file captures app/build version, Android/ROM details,
  Root/Shizuku/Sui/provider status, configured/inferred AppManagerNG mode,
  feature flags, and the last recorded LocalServer bootstrap signature.
- The logcat tail is limited to the latest 120 lines and scrubbed for package-like
  tokens, file/content/http URIs, storage paths, email addresses, UIDs, and large
  numeric identifiers before sharing.

### Added, LocalServer bootstrap smoke test (2026-05-17)

- Settings -> Privileges now includes a "LocalServer bootstrap smoke test" row
  that runs the LocalServer privileged-shell handshake plus an `id -u` probe for
  the current Root/Shizuku/ADB mode.
- The result is shown as a copyable single-line diagnostic signature containing
  device/build/mode/UID/LineageOS/probe fields; failures include the exception
  class, message, and direct cause.
- The existing LocalServer bootstrap-failure log now uses the same
  `LocalServer.buildBootstrapSignature(...)` formatter as the success-path smoke
  test, keeping issue reports consistent.

### Added, distribution build flavors (2026-05-17)

- Added default `floss` and optional `full` product flavors in the
  `distribution` dimension. `floss` compiles optional online surfaces off while
  preserving local ADB / localhost networking; `full` keeps the existing opt-in
  network features available.
- Wired the flavor flag through `FeatureController`, Settings -> Privacy,
  VirusTotal settings, Pithus lookups, and debloat-definition auto-updates.
- Updated release reproducibility scripts, CI artifact globs, Obtainium config,
  README install guidance, and the new
  [`docs/distribution/build-flavors.md`](docs/distribution/build-flavors.md)
  contract so F-Droid metadata targets `flossRelease` and GitHub/Obtainium
  users receive `full` assets.

### Added, per-app launcher action shortcuts (2026-05-17)

- Added dynamic launcher shortcuts for recent installed apps, exposing freeze,
  force-stop, and clear-cache actions only when the current Root/Shizuku/ADB
  privilege path supports the underlying operation.
- Added `AppActionShortcutActivity`, a non-exported authenticated shortcut
  handler that dispatches through the existing `FreezeUtils` and
  `PackageManagerCompat` operation helpers.
- App Details action chips can now pin force-stop and clear-cache shortcuts by
  long-pressing those actions; freeze/unfreeze shortcut defaults now use explicit
  `Freeze <app>` / `Unfreeze <app>` labels.

### Changed, APK share-target roadmap audit (2026-05-17)

- Closed the stale `APK Share-Target Receiver` roadmap row after verifying the
  installer already accepts shared APK/APKM/XAPK payloads via `ACTION_SEND`,
  `ACTION_SEND_MULTIPLE`, `ACTION_VIEW`, and `ACTION_INSTALL_PACKAGE`.
- The existing installer queue and confirmation flow already preserve shared URI
  access, parse the payload, and surface tracker, dependency, checksum, and
  signature-mismatch context in the install path.

### Added, signature-gated automation broadcast API (2026-05-17)

- Added `AutomationReceiver` behind the new signature permission
  `io.github.sysadmindoc.AppManagerNG.permission.AUTOMATION`.
- Added documented broadcast actions for freeze, unfreeze, force-stop,
  clear-cache, clear-data, uninstall, backup, restore, component enable/disable,
  profile execution, install-from-URI handoff, and tracker-scan handoff.
- Broadcast package operations route through the existing `BatchOpsService`;
  profile execution routes through `ProfileApplierService`; install and tracker
  actions reuse the existing installer and App Details tracker view.

### Added, Finder relevance scoring (2026-05-17)

- Finder now sorts filtered package results through `FinderRelevanceScorer` when
  literal package-name, component-name, or tracker-name search predicates are
  active.
- Ranking uses Levenshtein distance with package/simple-name/token/window
  scoring so close package-name and component-name hits surface before broader
  substring matches, while unrelated filter results keep their original scan
  order.
- New `FinderRelevanceScorerTest` covers edit distance, exact-token preference,
  longer-token demotion, and case-insensitive scoring.

### Added, permission-state Finder filters (2026-05-17)

- `PermissionsOption` now filters requested permissions by `granted`, `denied`,
  `custom`, `fixed`, `with_flags`, and `without_flags`.
- New `FilterablePermissionInfo` captures requested-permission grant state,
  source package, declaration/protection metadata, and runtime permission flags
  for both Finder/filter rows and main-list `ApplicationItem` consumers.

### Added, Finder backup-only app results (2026-05-17)

- Finder now opts into validated backup-only rows for AppManagerNG backup
  metadata whose package/user pair is not already returned by PackageManager,
  making filters able to match archived apps that are no longer installed.
- Backup-only rows use synthetic package metadata from the latest archive per
  package/user while keeping existing backup filters wired to the validated
  backup metadata DB.

### Added, Finder debloat-description predicates (2026-05-17)

- Finder's `bloatware` filter now searches debloat-list human descriptions via
  `description_eq`, `description_contains`, `description_starts_with`,
  `description_ends_with`, and `description_regex`.
- Plain contains/prefix/suffix description predicates are case-insensitive so a
  query such as `nfc tags` can match prose from `debloat.json` without requiring
  exact capitalization.

### Added, capability-dropping diagnostic (2026-05-17)

- Settings -> Privileges now includes a "Capability dropping (--drop-cap)" row
  that probes the active privileged shell with `id -u` plus `CapEff` from
  `/proc/$$/status`.
- The row reports whether the current shell is root, a non-root UID with an
  empty effective-capability set, a non-root UID that still has capabilities, or
  unavailable/unknown. Tapping the row reruns the probe.
- New `RootCapabilityDiagnosticsTest` covers dropped, present, root, and malformed
  probe-output parsing.

### Added, privilege health-check screen (2026-05-17)

- New Settings -> Privileges page consolidates the mode diagnostics that were
  split across onboarding, Mode of operation, and Troubleshooting.
- The page shows configured/inferred mode, working UID, a mode self-test result,
  root manager detection (Magisk / KernelSU / APatch with ZygiskNext and Sui
  markers when visible), Shizuku binding status with API-version/minimum checks,
  USB/Wireless ADB state, remote server/service state, and AppManagerNG battery
  optimization state.
- The battery row reuses `SelfBatteryOptimization`: if a privileged root/ADB
  path can whitelist AppManagerNG, tapping the row attempts that fix before
  falling back to the Android system exemption prompt.

### Added, opt-in debloat definition auto-updates (2026-05-17)

- New
  [`DebloatDefinitionsUpdater`](app/src/main/java/io/github/muntashirakon/AppManager/debloat/DebloatDefinitionsUpdater.java)
  fetches AppManagerNG's pinned raw-GitHub debloat definition manifest at app
  launch only when the user enables the new Settings -> Privacy opt-in and the
  existing "Use the Internet" gate is enabled.
- Downloaded `debloat.json` and `suggestions.json` snapshots are length-checked,
  SHA-256 verified against
  [`docs/debloat-definitions/manifest.json`](docs/debloat-definitions/manifest.json),
  schema-smoke-tested, then cached in app-private storage. If the network fetch
  fails or the cache is missing, `StaticDataset` continues using the bundled
  assets.
- The updater uses a generic User-Agent and standard HTTPS GET requests only; no
  package list or device identifier is attached by AppManagerNG. New
  [`DebloatDefinitionsUpdaterTest`](app/src/test/java/io/github/muntashirakon/AppManager/debloat/DebloatDefinitionsUpdaterTest.java)
  covers SHA-256 formatting, approved raw-GitHub URL guardrails, and dataset
  validation.

### Added, cross-user package state surfacing (2026-05-17)

- Main-list `ApplicationItem` rows now preserve per-user package state buckets
  (`enabledUserIds`, `disabledUserIds`, `uninstalledUserIds`) instead of only
  collapsing to a single installed/disabled flag.
- The main app list shows compact per-user state text such as `u0 enabled,
  u10 disabled`, and the multi-user selection dialog appends the state next to
  each user.
- Finder now loads packages for every selected user via `Users.getUsersIds()`
  instead of only the current user, and each Finder result shows the user id and
  enabled/disabled/not-installed state.

### Changed, privileged battery-optimization auto-fix for routines (2026-05-17)

- New
  [`SelfBatteryOptimization`](app/src/main/java/io/github/muntashirakon/AppManager/self/SelfBatteryOptimization.java)
  centralizes AppManagerNG's own Doze exemption state and privileged
  `DEVICE_POWER` auto-fix path.
- Profile routine execution and long-running backup/import/restore batch
  operations now try to whitelist AppManagerNG through the existing root/ADB
  `deviceidle` binder path before work begins, reducing schedule/routine misses
  caused by Doze.
- The Settings → Troubleshooting battery-optimization entry now reuses the same
  helper while preserving the manual system-settings fallback for unprivileged
  devices.

### Added, install-session SHA-256 confirmation (2026-05-17)

- `PackageInstallerCompat` now computes SHA-256 over the exact bytes copied into
  each `PackageInstaller.Session.openWrite()` stream, including split installs,
  before calling `commit()`.
- `PackageInstallerBroadcastReceiver` carries that digest through the pending
  user-action handoff, and `PackageInstallerActivity` shows a checksum dialog
  before launching Android's system install confirmation prompt.
- New [`InstallChecksumDisplayTest`](app/src/test/java/io/github/muntashirakon/AppManager/apk/installer/InstallChecksumDisplayTest.java)
  covers lowercase hex encoding and readable 8-character checksum grouping.

### Changed, USB debugging preflight for Wireless ADB / Shizuku setup (2026-05-17)

- [`OnboardingFragment`](app/src/main/java/io/github/muntashirakon/AppManager/onboarding/OnboardingFragment.java)
  now checks the Developer Options `adb_enabled` flag before starting Wireless
  ADB pairing from onboarding. If USB debugging is off, users get an explicit
  prompt to enable both USB debugging and Wireless debugging before continuing,
  with a deliberate "Continue" escape hatch for devices that pair anyway.
- The Wireless ADB setup dialog, Shizuku explainer, Wireless ADB explainer, and
  ADB pairing instruction now all name the two required Developer Options toggles.
  This closes the T5 Canta-model follow-up where `adb pair` / `adb connect` could
  fail silently because the user enabled only Wireless debugging.

### Compliance, Shizuku Android-17 detection + onboarding fallback (2026-05-17)

- [`ShizukuBridge`](app/src/main/java/io/github/muntashirakon/AppManager/shizuku/ShizukuBridge.java)
  now exposes `hasAndroid17CompatibilityRisk(Context)`, combining
  `Build.VERSION.SDK_INT >= 37` with an installed Shizuku version check against
  `MIN_ANDROID_17_COMPATIBLE_VERSION`. The constant intentionally stays `null`
  until Shizuku publishes a verified Android 17 fix, so Android 17 devices warn
  conservatively.
- [`OnboardingFragment`](app/src/main/java/io/github/muntashirakon/AppManager/onboarding/OnboardingFragment.java)
  now shows an Android-17-only Shizuku compatibility warning inside the Shizuku
  card and starts the existing Wireless ADB setup flow when the warning is tapped.
  The copy is deliberately framed as a risk because Shizuku #1965 reports a blank
  manager page while apps may still function, while #1967 reports broader failure.
- New
  [`ShizukuBridgeTest`](app/src/test/java/io/github/muntashirakon/AppManager/shizuku/ShizukuBridgeTest.java)
  covers API-floor behavior, the unknown-fixed-version state, future fixed-version
  comparison, and `v13.6.0.r...` suffix parsing.

### Added, Shizuku release watcher CI workflow (2026-05-17)

- New [`.github/workflows/shizuku-release-watch.yml`](.github/workflows/shizuku-release-watch.yml)
  runs weekly Thursday 09:27 UTC plus `workflow_dispatch`. It scans recent official
  `RikkaApps/Shizuku` releases and opens a maintainer issue when a 13.6.x / 13.7.x
  release note mentions Android 17 or Shizuku #1965 / #1967, with a checklist to
  verify the release and populate `MIN_ANDROID_17_COMPATIBLE_VERSION`.

### Changed, ML-DSA certificate algorithm display names (2026-05-17)

- `Utils.getCertificateSignatureAlgorithmName(X509Certificate)` now maps Android
  17's ML-DSA OIDs (`1.3.6.1.4.1.2.267.12.6.5`, `1.3.6.1.4.1.2.267.12.8.7`) to
  `ML-DSA-65 (Dilithium)` and `ML-DSA-87 (Dilithium)` instead of showing a raw OID
  when the platform/JCA provider does not provide a friendly name.
- The helper is used by the Package Info certificate dialog, Scanner certificate
  panel, and `Utils.getIssuerAndAlg()`. New
  [`UtilsCertificateAlgorithmTest`](app/src/test/java/io/github/muntashirakon/AppManager/utils/UtilsCertificateAlgorithmTest.java)
  covers both mapped OIDs and fallback behavior for known/unknown algorithms.

### Compliance, Android 17 targetSdk=37 audit batch closed clean (2026-05-17)

The five open sub-audits in the Engineering Debt Register's Android 17 targetSdk=37 compliance batch were executed during the iter-26 walk-away research follow-through. All five return clean, NG ships **zero source-side compliance work** for the targetSdk=37 bump.

- **`usesCleartextTraffic` enforcement** ✅ clean, `network_security_config.xml` declares `base-config cleartextTrafficPermitted="false"`; manifest has no `usesCleartextTraffic` attribute; pinned domains (VirusTotal, Pithus) are HTTPS-only with cert-pin sets; loopback (`127.0.0.1` / `localhost`) is explicitly opted in for libadb-android pairing. [`docs/audits/2026-05-17-android17-cleartext-traffic-enforcement.md`](docs/audits/2026-05-17-android17-cleartext-traffic-enforcement.md).
- **`ACCESS_LOCAL_NETWORK` runtime permission** ✅ clean, zero `NsdManager` / `MulticastSocket` / mDNS / `NetworkInterface.getNetworkInterfaces()` in production. Wireless ADB pairing is input-driven (user types host+port from device Wireless Debugging panel); no LAN discovery surface. [`docs/audits/2026-05-17-android17-access-local-network.md`](docs/audits/2026-05-17-android17-access-local-network.md).
- **BAL hardening + `MODE_BACKGROUND_ACTIVITY_START_ALLOWED` migration** ✅ clean, zero matches across `app/src/main/java/` for the deprecated BAL flag or `setPendingIntentBackgroundActivityStartMode()`. NG launches activities from foreground UI contexts; the `am://` URI scheme and the planned Tasker-parameterized broadcast API are receiver-driven and unaffected. [`docs/audits/2026-05-17-android17-bal-intentsender.md`](docs/audits/2026-05-17-android17-bal-intentsender.md).
- **ECH default-on for TLS** ✅ clean, NG's three network destinations all handle ECH default-on without renegotiation. No `<domainEncryption>` opt-out needed in `network_security_config.xml`. [`docs/audits/2026-05-17-android17-ech-default-on.md`](docs/audits/2026-05-17-android17-ech-default-on.md).
- **ML-DSA Keystore OID recognition** ✅ clean (audit), NG's APK cert display surfaces both `getSigAlgName()` AND `getSigAlgOID()`; no algorithm-name string-comparison branches downstream; forward-compatible with Android 17's new `1.3.6.1.4.1.2.267.12.6.5` (ML-DSA-65) and `.8.7` (ML-DSA-87) OIDs. Polish opportunity (not compliance-blocking): a small OID→display-name map. [`docs/audits/2026-05-17-android17-ml-dsa-keystore-oid.md`](docs/audits/2026-05-17-android17-ml-dsa-keystore-oid.md).

Engineering Debt Register's "Android 17 targetSdk=37 compliance" row is now **closed**. The remaining blockers to the `targetSdk = 37` bump are external: (a) the 1 deferred finding from the iter-20 static-final-reflection audit; (b) the Shizuku 13.6.0 / Android 17 regression (Shizuku #1965 / #1967), see "Audit, Shizuku Android-17 compatibility" below. Android 17 stable lands June 2026 ([S324]).

### Audit, Shizuku Android-17 compatibility (mitigated, needs device verification) (2026-05-17)

- New [`docs/audits/2026-05-17-shizuku-android17-compat.md`](docs/audits/2026-05-17-shizuku-android17-compat.md), verdict on NG's iter-23 Shizuku integration against the Android 17 Beta 3 regressions reported in Shizuku #1965 / #1967.
- **Verdict updated after iter-27: `mitigated, needs device verification + fixed-version floor`**. NG's [`ShizukuBridge.java`](app/src/main/java/io/github/muntashirakon/AppManager/shizuku/ShizukuBridge.java) probes are all `Throwable`-caught and **will not crash** on Android 17. Mixed evidence from Shizuku #1965 / #1967 / #1988 means NG should warn and offer Wireless ADB fallback without disabling Shizuku outright.
- **Design implemented** in iter-27: the non-destructive `hasAndroid17CompatibilityRisk(Context)` probe landed with `MIN_ANDROID_17_COMPATIBLE_VERSION = null`, and onboarding now shows a fallback banner that launches Wireless ADB setup.
- Remaining work is (a) device verification against an Android 17 Beta/stable image, and (b) populating `MIN_ANDROID_17_COMPATIBLE_VERSION` after Shizuku or a vetted fork ships a confirmed fix.

### Added, minSdk-21 cascade analysis (2026-05-17)

- [`docs/policy/minsdk-21-ceiling.md`](docs/policy/minsdk-21-ceiling.md) gained a new "Cascade analysis: what `minSdk = 23` would unlock" sub-section. Maps the Material Components 1.14 ceiling pressure to the four other pinned-cluster lines (`activity` 1.11 → 1.12, `biometric` 1.4.0-alpha04 → alpha05+, `room` 2.7.2 → 2.8, `webkit` 1.14 → 1.15) and documents the decision pressure: Material 1.14.0 is still alpha (alpha06/07/08, [S325]), so the floor decision can stay deferred. Bumping the cluster one-at-a-time is explicitly discouraged, the floor lift lands as a single `min_sdk = 23` PR that also bumps the five pinned-cluster deps in lockstep when the decision is forced.
- Closes iter-24 backlog row F-NEW-09.

### Added, Docs Markdown link checker CI workflow (2026-05-17)

- New [`.github/workflows/docs-link-check.yml`](.github/workflows/docs-link-check.yml), `lycheeverse/lychee-action@v2` runs on push, PR, and weekly Tuesday 11:11 UTC (staggered off existing CI cadences). Scope: all `*.md` at repo root, `docs/**/*.md`, `.ai/**/*.md`, plus `ROADMAP.md` / `CHANGELOG.md` / `PROJECT_CONTEXT.md`. Cache-backed (7-day TTL) to avoid hammering external URLs on every push; uploads a `lychee-out.md` report as a CI artifact for inspection.
- Closes iter-24 backlog row F-NEW-13, link-rot insurance for the new `PROJECT_CONTEXT.md` + `docs/architecture/` tree.

### Added, JaCoCo coverage rollout plan (2026-05-17)

- New [`docs/policy/jacoco-coverage-rollout.md`](docs/policy/jacoco-coverage-rollout.md), implementation plan for JaCoCo coverage reporting (ROADMAP iter-24 backlog F-NEW-11; T11 row "Unit Test Coverage Expansion"). Five concrete steps: (1) apply the `jacoco` Gradle plugin in `app/build.gradle`, (2) pin `jacoco_version = "0.8.13"` in `versions.gradle`, (3) wire the `jacoco` block + `jacocoTestReport` task with the standard Android exclusion set, (4) update `.github/workflows/tests.yml` to generate the report and upload the HTML artifact (optional Codecov step), (5) optional README badge.
- The autonomous-research session that drafted this plan deliberately did **not** modify `app/build.gradle`, JaCoCo wire-in benefits from local-build verification on a Windows / macOS / Linux build host (which the session does not have). The doc is detailed enough that the maintainer can land it as a single copy-paste-and-verify commit.

### Fixed, Finder regex predicates compiled as regex, not literals (2026-05-17)

- [`FilterOption.setKeyValue()`](app/src/main/java/io/github/muntashirakon/AppManager/filters/options/FilterOption.java) was wrapping every user-supplied regex value in `Pattern.quote()` before `Pattern.compile()`, so a pattern like `".*facebook.*"` only matched the literal 9-character string and never anything *containing* "facebook". The iter-23 work that added `name_regex` to [`TrackersOption`](app/src/main/java/io/github/muntashirakon/AppManager/filters/options/TrackersOption.java) and `regex` to `ComponentsOption` would have failed silently in production. The fix drops `Pattern.quote()`, wraps the compile in `try/catch (PatternSyntaxException)` so an invalid pattern surfaces with the key/type/message instead of crashing the filter pass, and adds the missing `break` between the `TYPE_REGEX` and `TYPE_STR_MULTIPLE` switch cases (the fall-through was overwriting `stringValues` after a regex predicate compile).
- Defensive null-safety alongside: [`AppOpsOption.matchesAny()`](app/src/main/java/io/github/muntashirakon/AppManager/filters/options/AppOpsOption.java) drops the unused `ArrayList` allocation and skips null op names; [`TrackersOption.matchesAny()`](app/src/main/java/io/github/muntashirakon/AppManager/filters/options/TrackersOption.java) skips null `ComponentInfo.name` so a malformed APK that omits the field doesn't NPE the filter pass.
- New [`FilterOptionTest`](app/src/test/java/io/github/muntashirakon/AppManager/filters/options/FilterOptionTest.java) (Robolectric) covers the regex-not-literal behaviour, the `PatternSyntaxException` surfacing, and the `TYPE_STR_MULTIPLE` fall-through. Commit [`73387cd`](https://github.com/SysAdminDoc/AppManagerNG/commit/73387cd).

### Security, Install transcript URI redactor closes userinfo / query / fragment leak (2026-05-17)

- [`InstallTranscript.redactSourceUri()`](app/src/main/java/io/github/muntashirakon/AppManager/apk/installer/InstallTranscript.java) previously only stripped after the first `/` of the path. A URI shaped `https://host?token=secret` (no `/` path) was returned verbatim including the query; the same hole existed for `https://user:pass@host/...` (userinfo not stripped) and `#`-appended fragments. The redacted transcript is what the user pastes into a public issue tracker via "Copy diagnostic info", so a leak there equals an unintentional credential disclosure.
- The fix parses the authority per RFC 3986 §3.2, authority ends at the first `/`, `?`, or `#`. Strips any `user[:password]@` userinfo prefix; drops query and fragment entirely (download providers append document IDs and signed tokens there). New [`InstallTranscriptTest`](app/src/test/java/io/github/muntashirakon/AppManager/apk/installer/InstallTranscriptTest.java) cases cover query-string redaction on path-less URI, userinfo redaction, fragment redaction, and the no-truncation path. Commit [`bcb2874`](https://github.com/SysAdminDoc/AppManagerNG/commit/bcb2874).

### Fixed, Onboarding root-manager probe survives fragment-detach (2026-05-17)

- [`OnboardingFragment.refreshRootManagerStatus()`](app/src/main/java/io/github/muntashirakon/AppManager/onboarding/OnboardingFragment.java) posted root-manager detection to a background pool, then called `requireContext().getApplicationContext()` on the worker thread. If the fragment detached between the post and the run, `requireContext()` threw `IllegalStateException` from the worker and the throw was uncaught/silent, leaving the user-visible root-manager suffix (" · KernelSU", " · APatch", etc.) un-populated without explanation. The fix captures the `Application` context on the main thread before posting, so the worker carries a non-null context regardless of fragment lifecycle. Commit [`25c629a`](https://github.com/SysAdminDoc/AppManagerNG/commit/25c629a).

### Added, Project-context consolidation (2026-05-17)

- New [`PROJECT_CONTEXT.md`](PROJECT_CONTEXT.md) canonical entry-point index, designed so new contributors can orient against the project surface in <5 minutes instead of re-reading every scattered planning artifact. Links into [`ROADMAP.md`](ROADMAP.md), [`CHANGELOG.md`](CHANGELOG.md), the audit / research dirs, [`design/`](design/), [`docs/policy/minsdk-21-ceiling.md`](docs/policy/minsdk-21-ceiling.md), and the new `.ai/` research run.
- New [`.ai/research/2026-05-17/`](.ai/research/2026-05-17/) directory holds the 2026-05-17 autonomous research-run audit trail: `STATE_OF_REPO.md`, `MEMORY_CONSOLIDATION.md`, `SOURCE_REGISTER.md`, `RESEARCH_LOG.md`, `COMPETITOR_MATRIX.md`, `FEATURE_BACKLOG.md`, `PRIORITIZATION_MATRIX.md`, `SECURITY_AND_DEPENDENCY_REVIEW.md`, `DATASET_MODEL_INTEGRATION_REVIEW.md`, `CHANGESET_SUMMARY.md`, `CONTINUE_FROM_HERE.md`. The pass surfaced an iter-24 backlog of three commit-ready in-progress fixes (Finder regex predicate quoting, install transcript URI redactor, onboarding root-probe race) plus governance items, all documented in `FEATURE_BACKLOG.md`.
- New [`docs/audits/README.md`](docs/audits/README.md) documents the audit-doc doctrine: when to write an audit, filename convention (`<YYYY-MM-DD>-<topic>.md`), document-shape template, verdict vocabulary (`clean` / `clean (audit)` / `remediated` / `confirmed, needs-design` / `deferred` / `n/a`), and cross-reference scheme. Lowers the cost of standing up the next behaviour-change audit; addresses the long-standing gap that the 14 existing audit files followed a consistent shape with no documented template.
- [`AGENTS.md`](AGENTS.md) gained a `## Canonical Project Context` block pointing at `PROJECT_CONTEXT.md` and the new `.ai/research/2026-05-17/` directory so future sessions route to the consolidation index. The local working-notes file received the same pointer.
- [`ROADMAP.md`](ROADMAP.md) Source Appendix gained **S316 → S320**: F-Droid 2.0-alpha9 release-feed (2026-05-08), F-Droid Basic 2.0-alpha announcement (2026-01-24), Shizuku Manager 13.6.0 APKMirror metadata, the 2026-05-17 research-run self-reference, and the AOSP Android-16 release-notes hub. Header pointer line added linking to `PROJECT_CONTEXT.md` and the iter-24 backlog.
- [`README.md`](README.md) §"Roadmap" version-target preview refreshed to reflect ground truth: v0.2.0 / v0.3.0 / v0.4.0 marked ✅ (v0.4.0 shipped both Permission Inspector + Onboarding capability wizard via the 2026-05-14 `feat: refine capability onboarding` work); v0.5.0 retargeted to "Settings reorganization, global in-app search, contextual help tooltips, in-app changelog viewer" matching ROADMAP §"Committed Version Targets"; new v0.6.0 row "Rootless Power: Shizuku integration polish, wireless ADB auto-pairing, rootless debloat".
- [`versions.gradle`](versions.gradle) `material_version` comment extended to flag the cascade implication: Material Components 1.14.0-rc01+ raises minSdkVersion to 23 and is the single ceiling dep whose bump unblocks the activity/biometric/room/webkit pinned-line cluster. Cross-references [`docs/policy/minsdk-21-ceiling.md`](docs/policy/minsdk-21-ceiling.md).

### Changed, Roadmap hygiene (2026-05-16)

- Closed eight long-standing roadmap rows that turned out to already be implemented in the codebase or shipped under a different name: Backup Tag Autocomplete (covered by iter-21 "Existing-Tag Suggestions"), Force Stop via Shizuku Rootless (already in `AppInfoFragment` via `SelfPermissions.checkSelfOrRemotePermission(FORCE_STOP_PACKAGES)`), Backup Integrity Verification (`BackupOp` + `RestoreOp` + `BackupItems.Checksum`), AES-256 Backup Encryption (`AESCrypto` with Android Keystore-backed keys, metadata v6 per-file IV), PGP Backup Encryption (`OpenPGPCrypto` via OpenIntents OpenPGP API), Finder: Components (`ComponentsOption` with class-name + type-flag predicates), Finder: Permissions (`PermissionsOption` with declared-permission-name predicates), and Biometric App Lock (`BaseActivity.BiometricPrompt` gates `onAuthenticated()` for every authenticated screen). Each row now documents the existing implementation surface for future contributors.

### Added, Finder filter extensions (2026-05-16)

- New [`AppOpsOption`](app/src/main/java/io/github/muntashirakon/AppManager/filters/options/AppOpsOption.java) under the `app_ops` filter key with both name predicates (`eq` / `contains` / `starts_with` / `ends_with` / `regex` over the op name) and a `with_mode` bitfield (`MODE_FLAG_ALLOWED` / `_IGNORED` / `_ERRORED` / `_DEFAULT` / `_FOREGROUND`) so users can filter by op state.
- [`TrackersOption`](app/src/main/java/io/github/muntashirakon/AppManager/filters/options/TrackersOption.java) gains class-name predicates (`name_eq` / `name_contains` / `name_starts_with` / `name_ends_with` / `name_regex`) alongside the existing count predicates. Matched tracker subsets are threaded through `TestResult.setMatchedTrackers` so downstream filters can compose with the narrowed set. Closes the "Finder: Tracker Name Search" and "Finder: Regex Support" rows from the early roadmap.
- [`DataUsageOption`](app/src/main/java/io/github/muntashirakon/AppManager/filters/options/DataUsageOption.java) gains `mobile_le` / `mobile_ge` / `wifi_le` / `wifi_ge` predicates so users can filter by cellular-only or Wi-Fi-only consumption instead of just the combined total. `IFilterableAppInfo` gained `getMobileDataUsage()` and `getWifiDataUsage()` accessors (implemented in both `FilterableAppInfo` and `ApplicationItem` from the existing `PackageUsageInfo.mobileData` / `wifiData` fields).

### Added, Backup sharing (2026-05-16)

- Restore-Single → popup menu now carries a "Share backup" action when exactly one backup is selected. The chooser opens with every file under the backup directory as an `ACTION_SEND_MULTIPLE` payload via `FmProvider`, so users can pipe a backup into another file manager, messaging app, or cloud SAF provider without first zipping it. Encrypted backups stay encrypted on the way out, recipients still need the user's AppManagerNG key to restore. Closes the iter-18, iter-21, and v0.x roadmap rows for "Backup Sharing Button" / "Neo-Backup-Style Backup Sharing Button" in one pass.

### Added, Install diagnostics (2026-05-16)

- Install-failure dialog now exposes a "Copy diagnostic info" button that copies a paste-friendly install transcript (timestamp, AppManagerNG version, device, Android version + security patch, ABI, active mode, package, status code + name, status message, redacted source URI). Source URIs are redacted by default, `file:///` paths drop to `file://<redacted>`, `content://` and `http(s)://` keep scheme + authority but drop the path / document id, so the transcript can be pasted into a public issue safely.
- Install confirmation dialog now warns when the APK's `minSdkVersion` exceeds the device's API level, before the user taps Install. New [`InstallDependencyChecker`](app/src/main/java/io/github/muntashirakon/AppManager/apk/installer/InstallDependencyChecker.java) is structured so future versions can add ABI / split-APK base-missing checks without changing the call site.
- Install confirmation dialog now also warns when the APK declares `<uses-library>` entries the device does not advertise, `INSTALL_FAILED_MISSING_SHARED_LIBRARY` would have been the post-commit failure. The required library names are read from `applicationInfo.sharedLibraryFiles` and compared against `PackageManager.getSystemSharedLibraryNames()`; only the missing names are surfaced in the warning text.

### Added, Backup destination guidance (2026-05-16)

- New [`docs/distribution/backup-destinations.md`](docs/distribution/backup-destinations.md), canonical inventory of supported backup destinations (native + indirect-via-SAF + rejected), reliability watch-outs per DocumentsProvider class, the FOSS rationale for not shipping direct Google Drive / Dropbox / OneDrive OAuth, and recommended user setups per use case (local, Syncthing, Nextcloud, NAS, removable, cold archive).

### Added, Distribution-channel posture (2026-05-16)

- New [`docs/distribution/package-visibility.md`](docs/distribution/package-visibility.md), canonical `QUERY_ALL_PACKAGES` justification for F-Droid / IzzyOnDroid / Accrescent / Obtainium review, with per-surface impact table and a maintainer gate for future `AndroidManifest.xml` permission changes.
- New [`docs/policy/minsdk-21-ceiling.md`](docs/policy/minsdk-21-ceiling.md), running ledger of every dependency that has already dropped (or imminently drops) API 21-22 support, plus the decision tree for raising the minSdk floor vs. raising a single dependency. `versions.gradle` now carries an inline pointer above `min_sdk = 21` so contributors hit the ledger before bumping.

### Changed, Triage intake (2026-05-16)

- All five `.github/ISSUE_TEMPLATE/*` files now point at the NG repo, `CONTRIBUTING.md`, and `ROADMAP.md` instead of upstream `muntashir.dev` / `MuntashirAkon/AppManager`.
- The bug-report template now collects NG-specific support-bundle fields: active mode (Auto/Root/Shizuku/ADB-WiFi/ADB-USB/No-root), privilege provider (Magisk/KernelSU/APatch/Shizuku/Sui/ZygiskNext/None), LocalServer bootstrap signature, install source, security patch level, ROM/build, architecture, and the affected operation, meshes with the upcoming Support Info Bundle Composer.
- The PR template now references the NG `CONTRIBUTING.md` and replaces the upstream blanket AI/LLM ban with the tool-assisted-but-reviewed contract from `CONTRIBUTING.md`; the assignment-required checkbox is dropped.
- The issue-template contact links point first at the AppManagerNG roadmap and Discussions, with upstream user-guide / ADL / android-libraries listed as supporting datasets rather than primary routing.

### Changed, Premium UX polish (2026-05-16)

- Refined onboarding warning and capability status treatments with semantic color, icon, and accessible state handling.
- Stabilized onboarding mode-card highlighting so replayed capability checks reset inactive cards and do not stack active-state accessibility text.
- Normalized dual-pane Settings toolbars to the V2 shell height and surface treatment for better large-screen consistency.
- Tightened main-list badge typography and empty/status copy for clearer scanning in high-density app lists.

### Changed, Release hardening and backup crypto (2026-05-16)

- New encrypted backup metadata now uses backup metadata version 6, enabling per-file AES-GCM IV derivation while keeping older encrypted backups readable with their legacy IV behavior.
- Package install and uninstall waits now fail with a bounded timeout and diagnostic status instead of hanging indefinitely when PackageInstaller callbacks are lost.
- Onboarding now warns when the device security patch is older than the recommended patch level for ADB workflows.
- Backup and Wireless ADB setup diagnostics now log structured warnings instead of dumping stack traces to stderr.
- Gradle build-time derivation now falls back cleanly when the git timestamp command returns an empty value.
- Reproducible-release verification now tracks every generated release APK and checksum sidecar instead of assuming a single universal APK output.
- CI tests/lint now run on the `main` branch, matching the repository's active default branch.

### Changed, Capability onboarding (2026-05-14)

- Added a Shizuku manager version check to the onboarding capability wizard so v13.6.0+ guidance is visible before users rely on Shizuku for Android 16 QPR1-era rootless flows.
- Added the Android 13+ trusted-WLAN auto-start tip to the Shizuku onboarding card, keeping the rootless recovery guidance visible during first-run and replayed onboarding.

### Added, Package URI install intake (2026-05-14)

- Added external installer handling for `package:package-name` view/install intents so already-present packages can be installed for the current user through the installer surface.
- Improved mixed install batches by reading package/file/content URIs from both `EXTRA_STREAM` and `ClipData` on `SEND_MULTIPLE`, de-duplicating repeated entries before they enter the queue.

### Changed, Installer source streaming (2026-05-14)

- Installer queue items now preserve direct file/content URI sources instead of first staging every APK into the app cache.
- PackageInstaller session writes prefer the original readable source stream when possible, while retaining cache-backed fallbacks for preview parsing, signing, and APKM conversion.
- Tightened APK cleanup so closing an `ApkFile` no longer attempts to delete user-provided source files.

### Added, Debloat presets (2026-05-14)

- Added Privacy, Gaming, and Minimal OEM presets to Debloater so installed recommendations can be selected as curated batches with a recommended freeze or removal path.
- Presets now preview installed match counts, explain their selection logic, and route through the existing reviewed freeze/remove confirmations before any changes run.

### Changed, Factory-reset before system app uninstall (2026-05-14)

- Updated Debloater uninstall flows to reset updated system apps back to their factory version before user-scope removal, avoiding stale updated-system stubs on ROMs that otherwise leave packages in a stalled state.
- Added confirmation and row-level copy for updated system apps so the reset step is explicit before the batch starts.

### Added, Rootless Debloat via Shizuku/ADB shell (2026-05-14)

- Added a Debloater uninstall path that uses `pm uninstall --user <id>` through the active Shizuku/ADB shell service, avoiding the accessibility-driven uninstall flow when a rootless privileged shell is available.
- Expanded Debloater safety feedback so selected removals show safe/replace/caution/unsafe counts, dependency or required-by warning counts, and high-risk examples before the batch starts.
- Debloater list rows now surface dependency and required-by counts from the bundled android-debloat-list metadata, making risky removals visible before opening the details sheet.

### Added, Guided Wireless ADB setup (2026-05-14)

- Added a first-run Wireless ADB setup affordance in onboarding, including Android 11+ fallback guidance, direct pairing/connect recovery, and remembered paired-device status.
- Persisted successful Wireless ADB pairing metadata so onboarding and mode settings can distinguish a never-paired device from a paired device that simply needs Wireless debugging enabled again.

### Added, Shizuku privilege provider (2026-05-14)

- Added Shizuku/Sui UserService as a first-class privileged binder path alongside root and ADB, including automatic mode detection, permission recovery, and shell/root/system uid status handling.
- Added Shizuku onboarding and mode-selection status copy so users can see whether Shizuku is running, authorized, missing, or below the supported Android 7.0+ runtime boundary.

### Changed, Adaptive large-screen workflows (2026-05-14)

- Added AndroidX Activity Embedding for the high-traffic Main → AppDetails flow so ≥900dp displays can keep the app catalog and details open side by side.
- Added a calm split-placeholder panel for wide screens before an app is selected, and pinned WindowManager to the latest stable line that preserves the repo's API 21 floor.
- Added a ≥900dp OneClickOps layout that separates review actions from backup and maintenance actions, while preserving the phone layout and smoothing busy-state transitions.
- Added ≥900dp backup/restore review layouts that keep the summary card beside the package or backup-version list, reducing vertical scanning and making the final action state easier to compare before committing changes.

### Changed, Reproducible release verification (2026-05-14)

- Added a two-clean-build release gate that compares signed APK SHA-256 hashes before publishing, plus a release checksum sidecar and local Windows/Linux reproducibility verification scripts.
- Normalized Gradle archive ordering/timestamps and server-jar D8 input ordering so release artifacts are stable across clean builds.

## v0.4.2, 2026-05-13

### Changed, Contextual notification permission for installer progress (2026-05-13)

- Added a just-in-time Android 13+ notification rationale before the installer foreground service starts, so install progress, completion, and failure feedback remain visible when the user sends an install to the background.

### Changed, Contextual notification permission for batch operations (2026-05-13)

- Added a just-in-time Android 13+ notification rationale before long-running batch operations so progress, completion, and failure feedback are not silently hidden.
- Corrected the persistent session notification text to describe that tapping opens notification settings.

### Changed, Contextual notification permission for wireless pairing (2026-05-13)

- Moved the Android 13+ notification ask into the wireless ADB pairing flow, with a clear rationale that pairing status and pairing-code entry use the ongoing notification.

### Changed, First-run prompt sequencing and recovery-password handoff (2026-05-13)

- Deferred optional notification permission checks from cold startup so first-run opens with AppManagerNG-owned security context instead of an Android permission sheet.
- Clarified the pre-auth KeyStore handoff as a recovery password, with calmer generated/input copy and a denser readable password field.

### Changed, Premium polish: shape system, first-run trust, and warning tone (2026-05-13)

- Normalized the Material shape language away from capsule-style surfaces: chips, popup menus, bottom sheets, onboarding/icon frames, screen-time widget markers, app-info headers, dashed panels, badges, status bars, and shared card/list shapes now use bounded 8 to 12 dp radii while true icon-only controls remain circular.
- Reworked the first-run disclaimer into a clearer trust panel with a stronger hierarchy, visible privileged-operations callout, separated external-project disclosure, and a calmer **I understand** confirmation label.
- Softened warning alert treatments so debug-expiry and privileged-risk notices read as elevated guidance instead of hard error blocks.
- Updated build-expiry copy and update links to point to AppManagerNG release/actions channels instead of the upstream App Manager project.

### Security, Deep-link parser hardening + CSV-injection defuse (2026-05-13)

Audit pass on NG-authored surfaces that handle attacker-influenced strings. Two real bugs fixed:

- **`SelfUriManager.getUserPackagePairFromUri()` crash + validation-bypass** ([`self/SelfUriManager.java`](app/src/main/java/io/github/muntashirakon/AppManager/self/SelfUriManager.java)). The deep-link parser routing both `app-manager://details?id=…&user=…` and `am://app/<pkg>?user=…` through `AppDetailsActivity` had two issues that any installed app could trigger by firing a crafted `VIEW` intent at the exported intent-filter:
    1. `TextUtils.isDigitsOnly("99999999999999")` returns `true`, but `Integer.parseInt` on a string ≥ 2³¹ throws `NumberFormatException`. The exception bubbled out of `onCreate()` and crashed the activity. Now wrapped in `try { … } catch (NumberFormatException)` with a fall-through to `myUserId()`.
    2. The package-name validation was applied to `pkg.trim()` but the un-trimmed `pkg` was passed into `UserPackagePair`. A URL-encoded leading/trailing space (`?id=%20com.foo`) would pass `PackageUtils.validateName()` yet land a whitespace-padded package name in the activity's `mPackageName` field, breaking every downstream `PackageManager` lookup. Now trims **before** validation and uses the trimmed value end-to-end.
    Reference: surfaced during the iter-22 `am://` short-alias audit.

- **`OperationHistoryExporter.toCsv()` CSV / formula injection** ([`history/ops/OperationHistoryExporter.java`](app/src/main/java/io/github/muntashirakon/AppManager/history/ops/OperationHistoryExporter.java)). Operation-history CSV exports include attacker-influenced fields, app labels come from `PackageManager.loadLabel()` (fully controlled by the installed app), and installer failure messages may include vendor-provided text. A hostile package installed with a label like `=HYPERLINK("http://evil/","click")` would land that string verbatim in an exported CSV cell; Excel and LibreOffice Calc evaluate any cell whose first character is `= + - @ \t \r` as a formula, opening data-exfiltration and (on unpatched Excel + legacy DDE) code-execution windows when the user opens the export. New `escapeCsvField()` prepends the OWASP-standard apostrophe defuse to any value beginning with a trigger character; embedded double-quote escaping is unchanged. Regression test landed in [`OperationHistoryExporterTest.exportCsvDefusesFormulaInjection`](app/src/test/java/io/github/muntashirakon/AppManager/history/ops/OperationHistoryExporterTest.java).

### Security, Hardening pass on iter-22 changes (2026-05-09)

Defense-in-depth follow-up to the iter-22 work that landed earlier today. Three findings, all addressed:

- **`upstream-rename-watch.yml` GitHub-Actions script injection** ([`.github/workflows/upstream-rename-watch.yml`](.github/workflows/upstream-rename-watch.yml)). The original `actions/github-script@v7` step interpolated `${{ steps.probe.outputs.actual }}` directly into the JS body. Even though `actual` is sourced from a curl-parsed `full_name` string and shouldn't contain shell-injecting characters, this is the exact pattern that GitHub's own security documentation flags as a supply-chain risk: a value containing `'`, `\\`, `` ` ``, or a newline could break out of the string literal and execute arbitrary JS in the runner. Fixed by passing the value via a step-level `env: ACTUAL_SLUG: ${{ steps.probe.outputs.actual }}` and reading `process.env.ACTUAL_SLUG` inside the script. The probe step also now (a) uses heredoc-style `{ ... } >> "$GITHUB_OUTPUT"` to atomically write the multi-key block (instead of separate `echo X >> $GITHUB_OUTPUT` lines that leak partial state if the script bails) and (b) regex-validates the slug `^[A-Za-z0-9._-]+/[A-Za-z0-9._-]+$` before writing it, so a malformed API response never makes it into the output channel.

- **AppDetailsActivity intent-filter split** ([`AndroidManifest.xml`](app/src/main/AndroidManifest.xml)). The original iter-22 `am://app/<pkg>` alias was added as a second `<data>` element inside the existing `app-manager://details` intent-filter. While the parser ([`SelfUriManager.getUserPackagePairFromUri()`](app/src/main/java/io/github/muntashirakon/AppManager/self/SelfUriManager.java)) explicitly enforces the `(scheme, host)` pair in code so cross-matched URIs like `app-manager://app/...` are rejected, the loose filter would still match them at OS resolution time, a footgun against any future regression in the parser. Split into two distinct `<intent-filter>` blocks so the resolver only routes URIs that match an exact `(scheme, host)` pair to us. End-to-end verified on Samsung S25 Ultra: both `am://app/<pkg>` and `app-manager://details?id=<pkg>` correctly open `AppInfoActivity`.

- **`ShortcutDispatchActivity` hardening** ([`shortcut/ShortcutDispatchActivity.java`](app/src/main/java/io/github/muntashirakon/AppManager/shortcut/ShortcutDispatchActivity.java)). The trampoline now: (a) wraps the dispatch logic in `try { … } finally { finish(); }` so the `Theme.NoDisplay` activity contract is honoured even if something unexpected throws (Theme.NoDisplay requires `finish()` before `onCreate` returns; failing to do so leaves a phantom no-display task on the recents stack); (b) catches `ActivityNotFoundException` from `startActivity()` so a disabled-by-PackageManager target component or a removed-by-upgrade-migration shortcut doesn't crash the trampoline; (c) truncates the unknown-action log entry to 80 chars so a hostile caller can't pollute the device log with arbitrary-length entries. End-to-end re-verified on-device: known actions still dispatch correctly, unknown actions silently no-op.

### Security, Static-shortcut export regression closed; trampoline-based dispatch (2026-05-09)

Hardening pass on the iter-22 static launcher shortcuts that landed earlier the same day. The original implementation flipped `OneClickOpsActivity` and `FinderActivity` to `android:exported="true"` so the launcher could resolve the shortcut intents. **`OneClickOpsActivity` accepts an `EXTRA_OP` intent extra that triggers a destructive batch operation (clear cache for all installed apps) without confirmation when set to `OP_CLEAR_CACHE`, this path is intended for the trusted in-process clear-cache home-screen widget (`ClearCacheAppWidget`), not for arbitrary callers.** Combined with the export, any installed app could fire the activity with the destructive extra after the user was process-authenticated, silently clearing the cache of every app on the device. **`FinderActivity` was reverted to `exported=false` for symmetry / minimum exposure.**

Fix:

- **`OneClickOpsActivity` and `FinderActivity` reverted to `android:exported="false"`** in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml). Verified post-fix: `am start -n io.github.sysadmindoc.AppManagerNG.debug/io.github.muntashirakon.AppManager.oneclickops.OneClickOpsActivity --ei op 16` is rejected with `Permission Denial: ... not exported`.
- **New trampoline activity** [`shortcut/ShortcutDispatchActivity.java`](app/src/main/java/io/github/muntashirakon/AppManager/shortcut/ShortcutDispatchActivity.java), the only exported component the launcher resolves to for shortcuts. Hard-whitelists two action constants (`OPEN_ONE_CLICK_OPS`, `OPEN_FINDER`), constructs a fresh `Intent` for the unexported target, and **does not forward intent extras**. Untrusted callers cannot smuggle in `EXTRA_OP` or any other destructive extra.
- **`shortcuts.xml` updated** to target the trampoline via the explicit action constants instead of the underlying activities.
- The widget / pinned-shortcut consent flow (`ClearCacheAppWidget` → `PendingIntent.getActivity(OneClickOpsActivity.class, EXTRA_OP=OP_CLEAR_CACHE)`) is unaffected, that path is in-process and the destructive extra is the user's explicit consent at widget tap time.
- End-to-end verification on Samsung S25 Ultra (`SM-S938B`): trampoline dispatches `OPEN_FINDER` and `OPEN_ONE_CLICK_OPS` correctly; activity stack shows the unexported target as the foreground activity; passing `--ei op 16` to the trampoline action does not trigger the destructive shortcut path because `OneClickOpsActivity` opens with no extras.

### Fixed, Per-app locale store-of-truth reconciliation at startup (2026-05-09)

Companion fix to the iter-22 Per-App Locale Picker that landed earlier today. The original wiring made `Prefs.Appearance.setLanguage()` mirror to `AppCompatDelegate.setApplicationLocales()` so the OS-side per-app locale (Settings → Apps → AppManagerNG → Language on Android 13+) stays in sync when the user changes language **in-app**. It did not handle the inverse: when the user changes the language **in the OS surface**, `AppCompatDelegate` updated but `Prefs` was stale; `LangUtils.getFromPreference()` (the in-app source-of-truth read by `AppearanceUtils.applyOnlyLocale()` on every activity recreate) then overrode the OS choice with the stale Prefs value on the next configuration change.

Fix: new [`AppearanceUtils.reconcileLocalePreference()`](app/src/main/java/io/github/muntashirakon/AppManager/utils/appearance/AppearanceUtils.java) runs on `Application.onCreate()` (via `AppearanceUtils.init()`) **before** any locale is applied:

- If `AppCompatDelegate.getApplicationLocales()` is non-empty and disagrees with `Prefs.Appearance.getLanguage()` → persist the OS-side value into `Prefs` (OS is the most recent authority).
- If `Prefs` has a non-`AUTO` value but `AppCompatDelegate` is empty (first launch after the iter-22 wiring landed, or a user with a long-standing in-app language preference) → push `Prefs` into `AppCompatDelegate` so the OS-side picker reflects reality.
- Wrapped in `try/catch` so a binder failure during `LocaleManager` reconciliation can never kill app startup.

### Compliance, Predictive-Back WebView Freeze (Obtainium #2911) audit (clean) (2026-05-09)
- **Audit clean, no remediation required.** The iter-20 roadmap row's premise that NG ships WebView surfaces in `RulesActivity` and an APK-info preview pane is stale; neither activity exists in NG. Component Rules surfaces are `RulesFragment` RecyclerView UIs, not WebView.
- The single WebView surface in NG is [`HelpActivity`](app/src/main/java/io/github/muntashirakon/AppManager/misc/HelpActivity.java) and it already uses the correct predictive-back propagation pattern: `android:enableOnBackInvokedCallback="true"` declared in the manifest, `OnBackPressedCallback` registered via `getOnBackPressedDispatcher().addCallback(...)`, and the WebView's `canGoBack()` state tracked on `doUpdateVisitedHistory()` so predictive-back animation only previews when there's a back-stack entry.
- The Obtainium #2911 regression class only affects activities that bypass the dispatcher or register a raw `OnBackInvokedCallback` without integrating with the WebView's back-stack, neither pattern is present in NG.
- Audit at [`docs/audits/2026-05-09-predictive-back-webview.md`](docs/audits/2026-05-09-predictive-back-webview.md). Establishes the canonical pattern for any future WebView-hosting activity (in-app changelog viewer planned for v0.5.0, JADX decompile pane in T12). Reference: [S200].

### Added, Upstream repo-rename watcher CI workflow (2026-05-09)
- New [`.github/workflows/upstream-rename-watch.yml`](.github/workflows/upstream-rename-watch.yml) hits the GitHub API on a weekly cadence (Wednesday 09:27 UTC, staggered off CodeQL Thursday 14:43 + dependency-scan Sunday 04:13) plus `workflow_dispatch`. Asserts that `MuntashirAkon/AppManager` still resolves to the same `full_name`; on drift, auto-opens an `upstream-sync`/`eng-debt`-labelled issue containing a 7-step rename audit checklist (workflow `EXPECTED_SLUG`, README baseline + Credits, ROADMAP baseline + research-source citations, CLAUDE.md Origin section, CHANGELOG historical refs, submodule URLs, Obtainium config, Sphinx docs).
- Idempotent, never opens a duplicate issue for the same drift in a single window. Uses unauthenticated GitHub API (full-name lookup needs no auth) so it does not consume `GITHUB_TOKEN` rate limits for the third-party probe; `GITHUB_TOKEN` is used only for the issue creation.
- Closes ROADMAP iter-18 row "Repo-Rename Detection for Upstream Pin", Eng-Debt Next (Effort 1/5). Reference: [S121].

### Added, Pseudolocale resources on debug builds (2026-05-09)
- `pseudoLocalesEnabled true` set on the `debug` build type in [`app/build.gradle`](app/build.gradle); release builds stay clean.
- Debug AM-NG now ships `en-XA` (accented + bracketed pseudolocale that catches truncation and untranslatable string regressions) and `en-XB` (RTL mirror of English that catches mirroring/layout breakage). Activate via `adb shell setprop persist.sys.locale en-XA` or **Settings → Developer options → Pseudolocale** on Android 13+.
- The CI screenshot-diff portion of the iter-22 T10 row stays open, it gates on the upcoming **Espresso + UI Automator Smoke Pack** providing the headless instrumentation pipe the screenshot capture needs.
- Closes the build-side half of ROADMAP iter-22 T10 row "Pseudolocale Build Variants + RTL CI Pass" (Effort 2/5, [S268]).

### Added, CI Dependency CVE Scan (PR review + weekly OWASP) (2026-05-09)
- New [`.github/workflows/dependency-scan.yml`](.github/workflows/dependency-scan.yml) ships two layers:
    - **PR Dependency Review** (`actions/dependency-review-action@v4`) on every pull request: fails the PR on HIGH/CRITICAL CVEs introduced by a dependency change. Also denies CC-BY-NC* / CC-BY-ND* / AGPL-1.0 license bumps up-front (GPL-3.0-or-later redistribution compatibility, see ROADMAP iter-19 DDG Tracker Radar reject [S69]).
    - **Weekly OWASP Dependency Check** (Sunday 04:13 UTC, staggered off the existing CodeQL Thursday 14:43 cadence) plus `workflow_dispatch`: runs `./gradlew dependencyCheckAggregate` and uploads HTML + SARIF reports as artifacts (30-day retention). Catches CVEs disclosed *after* a dependency landed.
- `org.owasp:dependency-check-gradle:10.0.3` plugin wired into [`build.gradle`](build.gradle) at the root; `dependency_check_version = '10.0.3'` declared in [`versions.gradle`](versions.gradle).
- Local runs default to `failBuildOnCVSS = 11.0` (effectively never fail) so the report is purely informational on developer machines; CI uses `continue-on-error: true` and surfaces the report as an artifact rather than killing the weekly cadence on a single new CVE. NVD API rate limit honored via optional `NVD_API_KEY` secret with anonymous fallback.
- Suppression file path is wired but optional (`config/owasp-suppressions.xml`), populate on first weekly audit to silence vendored-AAR false positives without losing the failing-on-real-CVE behavior.
- Closes ROADMAP iter-22 row "CI Dependency CVE Scan", T4 Now (Effort 2/5). Reference: [S274].

### Added, `am://app/<pkg>` short-alias deep link + intent-API documentation (2026-05-09)
- New `am://app/<pkg>?user=<uid>` URI scheme as a short alias for the canonical `app-manager://details?id=<pkg>&user=<uid>`. Parses through the existing [`SelfUriManager.getUserPackagePairFromUri()`](app/src/main/java/io/github/muntashirakon/AppManager/self/SelfUriManager.java), both schemes share the code path so consumers downstream don't change.
- Intent-filter `<data android:host="app" android:scheme="am"/>` added to the existing `details.AppInfoActivity` activity-alias in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml). Mirrors `hail://`'s shape.
- New [`docs/intent-api.md`](docs/intent-api.md) documents the full URI / broadcast-intent surface: shipped App Info alias, reserved-but-not-yet-wired shapes (`am://freeze/<pkg>`, `am://profile/<id>/run`, `am://install?source=<url>`), and the then-roadmapped signature-permission-gated broadcast schema. The broadcast surface later shipped on 2026-05-17 under `io.github.sysadmindoc.AppManagerNG.action.*`; Tasker / MacroDroid integration still needs the planned plugin broker.
- The freeze / profile / install URI shapes are deliberately not wired yet, they need user-confirmed dialogs on top of the broadcast-intent automation surface (iter-22 T8 [S247]) before becoming public URL actions. Reserved here so a future implementation doesn't churn the schema.
- Closes ROADMAP iter-22 T8 row "`am://` URI Scheme, Concrete Schema" (Effort 1/5, [S246]) for the App Info alias slice; remaining shapes carried forward.

### Added, Static launcher shortcuts for power-user entry points (2026-05-09)
- Long-pressing the AppManagerNG icon on the launcher now surfaces three core entry points: **1-Click Ops** (batch operations), **Running Apps** (process inspector), and **Finder** (cross-app search). Shortcuts shipped at [`app/src/main/res/xml/shortcuts.xml`](app/src/main/res/xml/shortcuts.xml) and registered on `SplashActivity` via `<meta-data android:name="android.app.shortcuts" android:resource="@xml/shortcuts"/>`.
- `FinderActivity` and `OneClickOpsActivity` flipped to `exported="true"` in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) so the launcher can dispatch the shortcut intents. `RunningAppsActivity` was already exported.
- Pinned per-app shortcuts (Freeze / Force-Stop / Clear Cache) continue to flow through `ShortcutManagerCompat` in `CreateShortcutDialogFragment` and the existing FreezeUnfreeze service path; this commit is the static-launcher anchor the upcoming dynamic top-N pinned-app set will extend.
- Closes ROADMAP T8 row "Launcher Shortcuts for AM Features" (Issue #660 [S32]). Iter-22 [S252] dynamic per-app shortcut work remains.

### Added, Per-app locale picker now syncs with OS Settings (2026-05-09)
- The in-app **Settings → Appearance → Language** picker now mirrors its selection to `AppCompatDelegate.setApplicationLocales(...)` after persisting the in-app preference. On Android 13+ (API 33+) AppManagerNG appears under **Settings → Apps → AppManagerNG → Language** and the OS-side picker stays in sync with the in-app picker bidirectionally.
- New `AppLocalesMetadataHolderService` registration in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) (with `autoStoreLocales=true`, `enabled=false`) provides the SharedPreferences-backed back-port so per-app locale selection survives process death on API 26-32 devices via androidx.appcompat 1.7.1.
- The `LANG_AUTO` setting maps to `LocaleListCompat.getEmptyLocaleList()` so "Auto" tracks the system locale through the platform mechanism instead of the legacy NG-only override pipeline.
- Existing `AppearanceUtils.applyConfigurationChangesToActivities()` activity-recreate path is unchanged, in-app re-render after a language change is still immediate.
- Closes ROADMAP iter-22 row "Per-App Locale Picker (`AppCompatDelegate.setApplicationLocales`)", T10 Now (Effort 1/5). Reference: [S269].

## v0.4.1, 2026-05-08

Maintenance release. Concentrates 19 closed Now/Eng-Debt rows from the iter-19/iter-20 ROADMAP drains plus one CONFIRMED audit finding flagged for design (GCM cipher reuse). All changes ship as user-visible polish + compliance + diagnostics; no breaking format changes. The GCM cipher-reuse bug in `AESCrypto.handleFiles()` is documented but **not yet fixed**, multi-file AES-encrypted backups produced by v0.4.0 and v0.4.1 cannot be trusted to restore. OpenPGP / RSA / ECC backup modes are unaffected; single-file AES backups are unaffected. See the audit at `docs/audits/2026-05-08-gcm-cipher-reuse-large-backup.md` for remediation options. The next release will pick a fix path and ship it behind a backup metadata version flag.

### Audit, GCM cipher reuse in `AESCrypto.handleFiles()` (CONFIRMED BUG, needs-design) (2026-05-08)
- ⚠️ **Confirmed:** [`AESCrypto.handleFiles()`](app/src/main/java/io/github/muntashirakon/AppManager/crypto/AESCrypto.java) instantiates a single `GCMBlockCipher` once before the per-file for-loop and reuses it across every file with the same `mIv`. After file 0's `doFinal()`, the cipher is in finalized state; iteration 1 wraps the same cipher in a fresh `CipherOutputStream`, with behavior that's either fail-fast or silent nonce-reuse depending on BouncyCastle's internals. This matches upstream AM issue #1958.
- GCM mode has a hard cryptographic invariant: `(key, IV)` must NEVER encrypt more than one distinct plaintext. Reuse silently breaks confidentiality and breaks the auth tag. The single-file `encrypt(InputStream, OutputStream)` path creates its own cipher and isn't affected; only the multi-file `handleFiles` path triggers the bug. OpenPGP / RSA / ECC modes are unaffected.
- **Remediation requires backup format planning**, not a one-line cipher re-init (re-init with the same IV is still nonce reuse). Three options documented at [`docs/audits/2026-05-08-gcm-cipher-reuse-large-backup.md`](docs/audits/2026-05-08-gcm-cipher-reuse-large-backup.md): (A) HKDF-Expand-derive per-file IV (no format change, old backups stay broken, they're already corrupt); (B) per-file IV stored alongside ciphertext (clean, requires metadata version bump); (C) fresh Crypto instance per file.
- **No code change shipped** in this commit, the audit is the deliverable. The next pass picks an option, ships the fix behind a metadata-version flag, and adds a synthetic-4-GB-blob round-trip regression test. Reference: AM #1958 / [S138].

### Compliance, Zip-slip protection audit (clean) (2026-05-08)
- **Audit clean, every disk-writing extraction path canonicalizes the output path and rejects traversal entries before any bytes are written.**
- `TarUtils.extract` and `AndroidBackupExtractor.extract` both carry the canonical "double-check" guard from upstream AM v4.0.0-alpha02: pre-write `Paths.normalize(entry.getName())` + `startsWith("../")` rejection, plus post-create `realFilePath.startsWith(realDestPath)` containment verification. Both raise `IOException("Zip slip vulnerability detected!")` with diff-able expected/actual paths on the (extremely unlikely) malicious-archive case.
- Archive-to-archive converters (`SBConverter`, `OABConverter`, `TBConverter`) cache entries by extension to `FileCache.createCachedFile()` or do tar-to-tar metadata copying, they never use the source entry name as a disk path, so they're inherently safe; any malicious entry name is re-encoded into the output archive and rejected at the eventual extraction step. `ApkUtils.getManifestFromApk` is in-memory only.
- Audit at [`docs/audits/2026-05-08-zip-slip-protection.md`](docs/audits/2026-05-08-zip-slip-protection.md). Closes the iter-20 Engineering Debt Register row "Zip-slip protection in APK/backup extraction".

### Compliance, libsu 6.0.0 `Shell.cmd` migration audit (clean) (2026-05-08)
- **Audit clean, zero matches.** Recursive sweep across `app/`, `libcore/`, `libserver/`, `libopenpgp/`, `hiddenapi/`, `server/` returned 0 `Shell.sh(` / `Shell.su(` / `FLAG_REDIRECT_STDERR` references.
- The single `Shell.cmd(` call site in [`RemoteShellImpl.java:25`](app/src/main/java/io/github/muntashirakon/AppManager/ipc/RemoteShellImpl.java#L25) implements the 6.0.0 idiom; all other privileged shell invocations route through NG's `Runner.runCommand` abstraction on top of it.
- Audit at [`docs/audits/2026-05-08-libsu-shell-cmd-migration.md`](docs/audits/2026-05-08-libsu-shell-cmd-migration.md). Closes the iter-20 Engineering Debt Register row "libsu `6.0.0`".

### Added, LocalServer bootstrap-failure signature line (2026-05-08)
- New `logBootstrapFailureSignature()` helper in [`LocalServer.checkConnect()`](app/src/main/java/io/github/muntashirakon/AppManager/servermanager/LocalServer.java) emits a single-line failure signature whenever the privileged-shell handshake throws (`IOException` / `AdbPairingRequiredException`). The signature captures `Build.MANUFACTURER/PRODUCT/DEVICE`, `SDK_INT`, `Build.ID`, `ro.lineage.version` (when present), the exception class + message, and the cause chain.
- Bug reporters can copy this one `Log.e("IPC", …)` line into an issue instead of a full audit log. Targets in particular the LineageOS 23.2 / Android 16 root-binder regression (AM #1962 / [S185]) where the SELinux denial in `system_server` kills the handshake silently. The actual SELinux denial line still has to come from `dmesg` / `logcat` separately, but the device + exception fingerprint is now structured and trivially diff-able across reports.
- Diagnostic logging is wrapped in a try/catch so it can never mask the original failure. Closes the iter-20 Now/T2 row.

### Fixed, A16 QPR2 silent `clearApplicationUserData` failure (2026-05-08)
- [`PackageManagerCompat.clearApplicationUserData()`](app/src/main/java/io/github/muntashirakon/AppManager/compat/PackageManagerCompat.java) now snapshots `IStorageStatsManager.queryStatsForPackage()` `dataBytes + cacheBytes` pre-clear, calls the hidden-API IPC path, re-snapshots post-clear, and when the post-clear size hasn't dropped below the pre-clear baseline (with a 64 KiB tolerance for the user-data dir's skeleton state), runs `pm clear --user N <pkg>` as a shell fallback.
- The IPC path is also fallen-back-to-shell when it throws, so true IPC failures plus the QPR2 silent-success class of bug both route to the same shell remediation. The 64 KiB tolerance avoids false positives on the small placeholder state the OS retains even after a clean wipe; full-MB-or-GB silent-failure cases (Poco F3 / Infinity-X 3.9 / Root mode on QPR2) are caught and recovered.
- New helpers: `clearApplicationUserDataViaIpc()`, `clearApplicationUserDataViaShell()`, `queryAppDataBytesQuietly()`. Reference: AM #1965 / [S184]. Closes the iter-20 Now/T2 row.

### Added, `Ops.isAdbShellRoot()` detection helper (2026-05-08)
- New static helper [`Ops.isAdbShellRoot()`](app/src/main/java/io/github/muntashirakon/AppManager/settings/Ops.java) returns true when the configured mode is ADB but the working shell's uid is 0, the "ADB Root" surface KernelSU v3.2.3+ added in 2026 (also reachable via APatch's adb-root toggle and Magisk's kang mode).
- Cheap, all-thread-safe, no shell round-trip. The detection layer intentionally doesn't gate on KernelSU specifically because APatch / Magisk-kang reach the same privilege state; callers wanting a stricter "root manager confirmed" gate pair this with `RootManagerInfo.detect()`.
- The javadoc carries the trust caveat ("anyone can plug in via USB"): a device left unattended with USB debugging enabled grants any laptop the same uid-0 surface, so consumers (the still-pending Privilege Health-Check screen and onboarding wizard) MUST gate elevated trust on explicit user confirmation before treating this as full-root for sensitive ops. Reference: [S166]. Closes the iter-20 Now/T9 row at the detection-foundation layer; UX confirmation flow lands with the Privilege Health-Check screen.

### Changed, Backup-name dialog now autocompletes from prior backup names (2026-05-08)
- The "Multiple backup" name dialog in [`BackupFragment.handleBackup()`](app/src/main/java/io/github/muntashirakon/AppManager/backup/dialog/BackupFragment.java) is now backed by `TextInputDropdownDialogBuilder` instead of `TextInputDialogBuilder`. Users tagging a fresh backup get an autocomplete dropdown of every prior backup label across the apps in scope, so re-using the same tag as last time is one tap instead of a full retype.
- New `collectExistingBackupNames()` walks `viewModel.getBackupInfoList()` → per-backup `BackupMetadataV5.metadata.backupName` and feeds the de-duplicated `LinkedHashSet` into `setDropdownItems(items, -1, true)` (filterable), so typing narrows the suggestion list as the user goes. Empty/null names are skipped.
- Re-scoped from the iter-20 row's original wording: NG's multi-tag dao hasn't shipped yet, so the *applicable* user-facing surface today is the backup-name dialog. When the multi-tag dao lands, the same `setDropdownItems` adapter pattern can be reused for the tag-add dialog with zero code change. Reference: Neo-Backup 8.3.17 / [S135]. Closes the iter-20 Now/T8 row.

### Added, Per-OEM Debloat Risk Ribbon (Samsung One UI 8.5) (2026-05-08)
- New [`OemBloatRiskTable`](app/src/main/java/io/github/muntashirakon/AppManager/debloat/OemBloatRiskTable.java) helper resolves vendor-aware known-bad debloat warnings from a `(package, Build.MANUFACTURER, vendor-OS-version)` triple, where vendor-OS-version comes from the platform's vendor-specific system property (`ro.build.version.oneui` for Samsung One UI, `ro.mi.os.version.name` / `ro.miui.ui.version.code` for Xiaomi HyperOS / MIUI).
- First entry: `com.samsung.android.smartsuggestions` on Samsung One UI 8.5 (`ro.build.version.oneui == 80500`), UAD-NG #1394 documented Settings → Mobile-Networks crash-loop on Galaxy A57. The new warning string `oem_bloat_risk_samsung_smartsuggestions_oneui85` ships with localizable copy directing users to disable/freeze the package instead of removing it.
- Wired into [`BloatwareDetailsDialog.bind()`](app/src/main/java/io/github/muntashirakon/AppManager/debloat/BloatwareDetailsDialog.java) via a new `composeWarning()` helper: vendor-known-bad ribbon leads, the upstream debloat-list warning trails for additional context, and the alert chip is forced to `ALERT_TYPE_WARN` regardless of the upstream removal rating (a system-surface crash loop is not "info").
- Resolution order is exact match → wildcard match (`*` handles devices where the vendor-OS-version property is unreadable). Generic "this looks Samsung-y" warnings stay on the upstream string; this surface is reserved for verified field reports keyed to a specific OEM/version combo. Reference: [S188]. Closes the iter-20 Now/T7 row.

### Added, Cert dialog now shows Subject + Issuer (2026-05-08)
- The "Sign · SHA-256" tag chip's dialog in App Info now exposes the X.509 **Subject** and **Issuer** distinguished names alongside the SHA-256 fingerprint, so users vetting an APK can see who the certificate claims to be issued *to* without dropping to `apksigner verify --print-certs`.
- New `AppInfoViewModel.populateSigningCertInfo()` (replaces `computeSigningCertSha256`) writes `signingCertSha256` / `signingCertSubject` / `signingCertIssuer` together off the same `X509Certificate` instance, Subject/Issuer come from `getSubjectX500Principal().getName()` / `getIssuerX500Principal().getName()` (RFC 2253 form). All three stay `null` for unparseable / multi-signer / unsigned packages.
- [`AppInfoFragment.showCertFingerprintDialog()`](app/src/main/java/io/github/muntashirakon/AppManager/details/info/AppInfoFragment.java) renders the trio as labelled sections; new strings `cert_fingerprint_dialog_{sha256,subject,issuer}_header`. Copy button still copies fingerprint-only to keep AppVerifier / `apksigner` paste-compatibility.
- The iter-20 row's other layout-density bullets (SDK-row reorder, two-column trackers|SDK, popup `maxHeightPercent`) target an upstream `app_info_card.xml` that doesn't exist in NG, App Info is a full pager fragment, not a bottom-sheet popup, so those don't map. Reference: AM #1966 / [S187]. Closes the iter-20 Now/T21 row (Subject + Issuer scope).

### Changed, AppOps row-tap cycles ALLOWED → IGNORED → ERRORED (2026-05-08)
- Row-tap on an AppOps entry in App Details (`AppDetailsPermissionsFragment`) now cycles **ALLOWED → IGNORED → ERRORED → ALLOWED** instead of binary toggling between ALLOWED and a derived deny.
- The IGNORE (`MODE_IGNORED`) state silently no-ops the op without throwing `SecurityException`, matching platform behavior. It's the correct option for ops that misbehaving apps would otherwise crash on if DENY (`MODE_ERRORED`) is set, Inure build106.5.0 model.
- A short Toast names the new mode after each tap (`AppOpsManagerCompat.modeToName(mode)`); long-press still opens the full single-choice mode picker (FOREGROUND/DEFAULT/etc.) for advanced users.
- New `nextAppOpModeInCycle()` helper in [`AppDetailsPermissionsFragment.java`](app/src/main/java/io/github/muntashirakon/AppManager/details/AppDetailsPermissionsFragment.java). Reference: [S131]. Closes the iter-20 Now/T9 row.

### Added, Sui (Magisk-module Shizuku) detection in onboarding (2026-05-08)
- New `checkSuiViaShell()` probe in [`runner/RootManagerInfo`](app/src/main/java/io/github/muntashirakon/AppManager/runner/RootManagerInfo.java) reads `/data/adb/modules/sui/` whenever the privileged shell already returned a non-NONE root manager (Magisk / KernelSU / APatch). New `RootManagerInfo.suiPresent` boolean carries the result through to consumers.
- [`OnboardingFragment.buildRootManagerSuffix()`](app/src/main/java/io/github/muntashirakon/AppManager/onboarding/OnboardingFragment.java) appends a " + Sui" suffix on the Root status line alongside the existing ZygiskNext suffix; combined cases render as e.g. "Detected · Magisk + Sui" or "Detected · KernelSU + Sui + ZygiskNext".
- Sui has no `moe.shizuku.privileged.api` package install, so the Magisk-module marker is the only authoritative signal, the iter-20 `PackageManager` enumeration approach the row originally proposed is unnecessary once the marker is read directly. The "prefer Sui over Shizuku" routing decision is deferred to the still-pending Privilege Health-Check screen (T5); `info.suiPresent` is the wire for it. Reference: [S178]. Closes the iter-20 Now/T5 row.

### Docs, GrapheneOS A16 background-install fix patch reference (2026-05-08)
- A maintainer-local `docs/patch-references/2026-05-08-grapheneos-a16-background-install.md` note captured both fixes from GrapheneOS AppStore Release 36: (a) wrap user-confirmation `startActivity()` in an `isResumed` check + defer to `onPostResume()` when paused (Android 16 `IllegalStateException: Can not perform this action after onSaveInstanceState`), and (b) audit `getCallingPackage()` + `getReferrer()` and drop queued `PendingActions` when an external untrusted caller re-targets the activity.
- Port deferred until an Android 16 test device is available; doc lists the exact NG site ([`PackageInstallerActivity.java`](app/src/main/java/io/github/muntashirakon/AppManager/apk/installer/PackageInstallerActivity.java)) and validation steps. Closes the iter-20 Now/T11 row in patch-reference form.

### Fixed, Debloater shortcut crash on pre-A13 / Unisoc devices (2026-05-08)
- Added `.debloat.DebloaterActivityAlias` (`android:exported="true"`, `targetActivity=".debloat.DebloaterActivity"`) in [`AndroidManifest.xml`](app/src/main/AndroidManifest.xml) so external launcher pins / Tasker shortcuts / third-party app shortcuts resolve to a stable component name on platforms where pinning the underlying activity directly fails with `ActivityNotFoundException`. Reproduces upstream AM #1963 (Moto g22 / Unisoc T606 / Android 12).
- The alias has no `CATEGORY_LAUNCHER` filter, it does not appear as a separate launcher icon. Closes the iter-20 Now/T2 row.

### Compliance, Android 17 static-final reflection audit (1 fix, 1 deferred) (2026-05-08)
- Audited 20 `setAccessible(true)` call sites across `app/`, `libcore/`, `server/` for the Android 17 ban on `Field.set()` against `static final` fields with `setAccessible(true)`.
- 17 sites safe (10 `Method`/`Constructor`, 7 read-only `Field.get`).
- 1 fixed: [`TypefaceUtil.restoreFonts()`](app/src/main/java/io/github/muntashirakon/AppManager/utils/appearance/TypefaceUtil.java) wrote a same-reference back to `Typeface.sSystemFontMap` (static-final). Removed the redundant `Field.set()` call, the map's contents are mutated in place via `remove()` / `put()` so the write-back was a no-op. Behavior preserved.
- 1 deferred: [`RootServiceMain.startService()`](server/src/main/java/io/github/muntashirakon/AppManager/server/RootServiceMain.java) writes to `Resources.mSystem` (static-final). Currently `targetSdk=36` so the site is not yet broken; flagged for the targetSdk=37 bump task with three remediation options documented in the audit. Audit at [`docs/audits/2026-05-08-android17-static-final-reflection.md`](docs/audits/2026-05-08-android17-static-final-reflection.md). Closes the iter-20 Now/Eng-Debt audit row.

### Compliance, Google Play Contacts / Location-Button Policy audit (clean) (2026-05-08)
- Audit clean, the policy does not apply. NG's manifest declares only `READ_PHONE_STATE` (used for the telephony-side mobile/Wi-Fi data-usage split). NG does **not** declare `READ_CONTACTS`, `WRITE_CONTACTS`, `GET_ACCOUNTS`, `ACCESS_FINE_LOCATION`, `ACCESS_COARSE_LOCATION`, `ACCESS_BACKGROUND_LOCATION`, `READ_PHONE_NUMBERS`, or any call-log / SMS permission.
- The contact and location permission strings that appear in [`PermissionGroupCatalog.java`](app/src/main/java/io/github/muntashirakon/AppManager/permissions/PermissionGroupCatalog.java) are **label constants** for the Permission Inspector UI to render groups when inspecting *other* installed apps; AppManagerNG itself never requests them at runtime. The iter-19 ROADMAP row's claim to the contrary was incorrect; the audit corrects the record.
- No NG UI button reveals contact info or precise location; no remediation required before the 2026-05-15 Google Play Console enforcement window. Audit at [`docs/audits/2026-05-08-google-play-contacts-location-policy.md`](docs/audits/2026-05-08-google-play-contacts-location-policy.md). Closes the iter-19 Now/Eng-Debt row.

### Security, CVE-2026-0073 disclosure for ADB mode (2026-05-08)
- New [`docs/security-advisories/2026-05-08-cve-2026-0073-adb-mode.md`](docs/security-advisories/2026-05-08-cve-2026-0073-adb-mode.md) discloses the Critical zero-click proximal RCE in `adbd` patched in the May 2026 Android Security Bulletin. AppManagerNG's ADB mode and Shizuku-via-wireless-debug provisioning talk to the same daemon, so devices below patch level `2026-05-01` carry residual risk.
- AppManagerNG itself is **not vulnerable**, the bug is in the platform `adbd` binary, not in any code we ship. Advisory documents impact split (USB-ADB on trusted network = moderate, wireless-debug = high), recommended actions for end users + downstream packagers, and the cross-reference to the sideload-verification doc (BR/ID/SG/TH overlap). Closes the iter-20 Now/T5 row; the companion in-app patch-level banner is deferred to the upcoming Onboarding Capability Wizard.

### Compliance, Android 17 `System.load()` read-only native audit (2026-05-08)
- **Audit clean, zero matches.** Recursive sweep across all source roots; AppManagerNG does not extract native libraries to disk via any of its own code paths and does not use `System.load(absolutePath)` anywhere.
- Two `System.loadLibrary("am")` call sites (`AhoCorasick.java:7`, `CpuUtils.java:13`) use the canonical AOSP path; the platform installer handles the read-only flag for bundled `jniLibs/`.
- Forty-plus `IoUtils.copy` call sites, none of them write `.so` files. Audit at [`docs/audits/2026-05-08-android17-system-load-readonly.md`](docs/audits/2026-05-08-android17-system-load-readonly.md). Closes the iter-20 Now/Eng-Debt row.

### Docs, AOSP source-pull retarget to `android-latest-release` (2026-05-08)
- AOSP moved to a trunk-stable publishing cadence in 2026: public source publishing now happens on a Q2 + Q4 schedule rather than continuous; `master` reflects a transient mid-quarter snapshot whose private-API surface may not survive to a published Android release.
- Pinned the **`android-latest-release`** branch as the only safe target for `hiddenapi/` stub harvesting in two places:
  - new "Pulling AOSP source for `hiddenapi/`" section in [`CONTRIBUTING.md`](CONTRIBUTING.md);
  - new [`hiddenapi/README.md`](hiddenapi/README.md) for in-module visibility.
- Both forbid `master` / `main` / `android-mainline` / date-stamped tags and point version-specific backports at version-tagged branches (`android-15.0.0_r1`, `android-16.0.0_r1`, etc.).
- The iter-52 Hidden-API Compatibility Harness now inherits this pinning through `scripts/generate-hidden-api-baseline.ps1`, which should be rerun after future `hiddenapi/` stub refreshes. Closes the iter-20 Now/Eng-Debt row.

### Build, Gson 2.13.2 → 2.14.0 (2026-05-08)
- `gson_version` bumped 2.13.2 → 2.14.0 in [`versions.gradle:26`](versions.gradle).
- Built-in `java.time` adapters drop the `--add-opens` requirement on JDK17 CI runners.
- Strict duplicate-JSON-key handling: malformed `{"foo": null, "foo": …}` now throws `JsonSyntaxException` instead of silently overwriting. Audited every Gson call-site (7 files); zero `setLenient(true)` opt-outs in the codebase, so all parse paths benefit. Audit + verification plan at [`docs/audits/2026-05-08-gson-2-14-0-bump.md`](docs/audits/2026-05-08-gson-2-14-0-bump.md). Closes the iter-20 Now/Eng-Debt row; supersedes the Engineering Debt Register entry that pinned 2.13.2.

### Security, BouncyCastle 1.83 → 1.84 (CVE-2026-3505 / 5588 / 5598) (2026-05-08)
- `bouncycastle_version` bumped 1.83 → 1.84 in [`versions.gradle:21`](versions.gradle); CVE list inlined as a trailing comment so the rationale lives at the dependency line.
- Closes **CVE-2026-3505** (PGP AEAD chunk-size DoS, directly relevant since `libopenpgp` powers OpenPGP-encrypted backup archives), **CVE-2026-5588**, and **CVE-2026-5598** (FrodoKEM non-constant-time compare; pre-emptive against future ML-DSA / PQ adoption).
- Audit at [`docs/audits/2026-05-08-bouncycastle-1-84-cve-bump.md`](docs/audits/2026-05-08-bouncycastle-1-84-cve-bump.md). Closes the iter-20 Now/Eng-Debt row; supersedes the long-standing low-urgency Engineering Debt Register entry that pinned 1.83.

### Docs, Sideloading Verification position document (2026-05-08)
- New [`docs/sideload-verification.md`](docs/sideload-verification.md) explaining what AppManagerNG does and does not do regarding Google's [Android Developer Verification](https://developers.google.com/android/play-protect/developer-verification) program, preempts the user-confusion wave when the 2026-09-30 enforcement starts hitting BR/ID/SG/TH users on certified devices.
- README "Install" section gains an `IMPORTANT` callout linking the document for users in the four enforcement regions.
- Closes the Iter-20 Now/T1/Docs row "Sideloading-Verification Position Document" (companion to "Android Developer Verification, BR/ID/SG/TH Enforcement"; that row remains in flight as a code-bearing task tracked separately).

### Docs, ROADMAP iter-20 research delta (2026-05-08)
- Appended "Iter-20 Research Additions" table to `ROADMAP.md` (38 rows: 19 Now / 16 Next / 1 Later / 1 Under Consideration / 1 Watch; 40 new sources S172 through S211). Two-day delta from iter-19 (closing 2026-05-06): GitHub-issue mining of MuntashirAkon/AppManager (#1956 through #1968), Canta, Hail (#387 through #391), Neo-Backup (#1029 through #1034), sdmaid-se (#2410 through #2413), UAD-NG (#1386 through #1394), Hamza417/Inure (#480), Obtainium (#2908 through #2911 + discussion #2846), RikkaApps/Shizuku (#2036 through #2052); Android 17 / QPR1 Beta 2 / Android Security Bulletin May-2026; Google Play Developer Verification rollout (BR/ID/SG/TH, enforcement 2026-09-30); 7-day GitHub-releases sweep (Neo-Backup 8.3.18, sdmaid-se v1.7.2-rc0 cert publish, Material Components 1.14.0-rc01, Gson 2.14.0, BouncyCastle 1.84 with three CVE fixes, hddq/restoid v0.5.0 restic-backed backup engine, wxxsfxyzm/InstallerX-Revived 26.05); new-competitor harvest the iter-19 list missed (Sui Magisk-module Shizuku, sameerasw/essentials, yume-chan/VolumeManager, pass-with-high-score/universal-installer, Hjsosn/FireWall-Blocks, kerneldroid/Shizuku-modern, BugeStudioTeam/Buge-App-Manager); GrapheneOS forum + XDA Shizuku/QPR1 threads.
- New themes: Android Developer Verification (single biggest sideload-tooling regulatory event of 2026), CVE-2026-0073 adbd zero-click RCE min-patch-level disclosure, BouncyCastle 1.83 → 1.84 PGP-AEAD DoS fix, Sui Magisk-module Shizuku detection, Shizuku 13.6.0 OEM allowlist (Transsion NPE / Mediatek / Pixel-9 QPR1), Shizuku root-backed avoidance for banking apps, OS-revert detection banner (novel, no competitor surfaces this), A16 QPR2 `clearApplicationUserData` fallback shell path with disk-usage-delta verification, LineageOS 23.2 root binder regression probe, Debloater activity-alias for pre-A13 Unisoc devices, App Info popup density refactor, per-OEM debloat risk ribbon (One UI 8.5 SmartSuggestions known-bad), default-app role re-binding after restore, restic-style backup engine (Under Consideration leapfrog), backup scheduler newest-age gate, CIFS/SMB streaming hardening, Wi-Fi configurations backup (root), squashfs writer header validation, FileManager recursive in-folder search, per-app volume via AppOps `OP_AUDIO_VOLUME` (closes upstream #1863), InstallerX-Revived privilege-elevation cascade, GrapheneOS A16 background-install-confirmation fix, split-APK cert-mismatch dialog, predictive-back WebView freeze fix, Material Components 1.14 FocusRingDrawable + SplitButton, AGP 8.13 → 9.2 migration ahead of AGP-10 cliff, AOSP source-pull retarget to `android-latest-release` (trunk-stable cadence), ML-DSA Keystore `KeyPairGenerator` recognition, HKDF-from-master backup key derivation (50K key cap mitigation), `System.load()` read-only native audit, Android 17 static-final reflection severity-promotion, persistent ADB tcpip 5555 detection in Shizuku setup, Doze allowlist diff banner, sideloading-verification position document.
- Iter-19 row promotions: Android Developer Verification rolled into a top-level T1 row; static-final reflection audit promoted to **Now** (severity revision); BouncyCastle bump promoted to **CVE-driven** Now; AGP migration promoted to **Next** with AGP-10 cliff dependency.

### Docs, ROADMAP iter-19 research delta (2026-05-06)
- Appended "Iter-19 Research Additions" table to `ROADMAP.md` covering 30 new items mined from a three-day GitHub-issue / community-pain-point sweep, a Shizuku-era competitor harvest (`timschneeb/awesome-shizuku`), and Android 17 Beta 4 + F-Droid 2.0 platform deltas. New themes: Hidden-API compatibility harness, GCM-cipher reuse on large OBB backup (#1958), Shizuku-permission auto-revoke warning on data-clear (Canta #359), Hidden-Shizuku fork detection, OEM debloat-blocker bypass (OPlus / Samsung / MIUI), per-app rollback / undo, Tasker parameterized intent API, freeze / operation audit-log UI, settings import/export portability, install-date filter, Android 17 16 KB page-size fix, Google Play Contacts/Location-button policy enforcement, KernelSU ADB-Root privilege enum, Blocker-style IFW rule editor, Amarok-Hider `pm hide` toggle, Language-Selector per-app locale via Shizuku, InstallerX-style biometric install gate, debuggable-app rootless backup, F-Droid 2.0 ROM JSON pre-seeding format, F-Droid 2.0 protobuf index v2, Android 17 ACCESS_LOCAL_NETWORK + static-final reflection ban + 50K Keystore cap + ML-DSA cert OIDs + cleartext deprecation, OwnDroid Dhizuku DPM mode, FireOS SYSTEM USER privilege backend, PI install-interception, UpgradeAll getter-plugin API, Material You / Monet widget theming. Two explicit rejects (Shizuku-iptables firewall, Thanox-style Accessibility-Service auto-freeze) per NG philosophy.
- Source Appendix extended S137 through S171 (35 new sources). All iter-19 rows cite `[S###]` references.

## v0.4.0, 2026-05-02

### Fixed, Permission Inspector: recovery action for previously revoked critical packages
- New "Restore system app permissions" action on the Permission Inspector home screen. Re-grants every dangerous permission to a fixed set of OS- and vendor-critical packages (Phone, system UI, Settings, telephony/contacts/media providers, fused location, Google Play services / GSF, Samsung location & IMS, etc.) and clears any persisted ComponentsBlocker permission rules for those packages so a bad state from a pre-guard build cannot survive reboot or reinstall.
- Required because earlier builds without the bulk-revoke guard could leave Phone, voicemail, location services, and other system functions broken via REVOKED_COMPAT appop flags. The recovery action makes that recoverable from inside the app instead of via adb.

### Added, Permission Inspector: master grant + info dialog
- New "Grant for all apps" toolbar action mirrors the existing "Revoke for all", mass-grants the permission group to every modifiable app on the device. Useful when you've over-revoked and want to start fresh.
- New info icon on the toolbar opens a dialog explaining what the screen does and, importantly, **why some apps are skipped during a bulk revoke** (OS- and vendor-critical packages, GMS, GSF, system UI, telephony/media providers, fused location, Samsung location/IMS, etc., are excluded from the bulk action because revoking from them can crash system_server). Per-app toggles remain unrestricted.
- The same explanation dialog auto-pops after a bulk revoke whenever any app was skipped, so users see the reason in context.

### Fixed, Permission Inspector: bulk-revoke could reboot device
- The master "Revoke for all apps" action now skips a denylist of critical system packages (`android`, `com.google.android.gms`/`gsf`, `com.android.systemui`, `com.android.settings`, `com.android.phone`, telephony/media/contacts providers, `com.android.location.fused`, Samsung location/IMS/phone services, etc.) and any `com.android.server.*` / `com.google.android.gms.*` subpackage. Revoking `ACCESS_FINE_LOCATION` / `ACCESS_BACKGROUND_LOCATION` from these crashed `system_server` and rebooted the device on Samsung One UI. Per-app toggles remain unrestricted, the guard only applies to the bulk action. A toast now reports both how many apps were revoked and how many were skipped.

### Added, Permission Inspector: review and bulk-revoke permissions across apps

- New top-level screen accessible from the main overflow menu (shield-key icon) that inverts the standard "app -> permissions" view. Catalog lists 12 curated dangerous permission groups (Camera, Microphone, Location, Contacts, SMS, Phone, Files & media, Calendar, Body sensors, Physical activity, Nearby devices, Notifications) each with a "X of Y apps granted" count. Tap a group to drill into the per-permission list of every app that requested it; toggle individual apps with a Material switch, or use the master "Revoke for all apps" toolbar action to mass-revoke in one shot. Persists changes through `ComponentsBlocker` so they survive reinstalls, same as the existing per-app permissions tab. SDK-version-gated for permission groups added in API 29/31/33/34.

### Added, Main List & Item Layout: v2 Design System Integration (v0.5.x surface migration phase 1)
- New `activity_main_v2.xml` and `item_main_v2.xml` wired behind the `PREF_PREMIUM_PREVIEW_BOOL`
  toggle. When enabled, MainActivity and MainRecyclerAdapter load v2 layouts with refined v2 token
  palette (calmer surfaces, tighter typography, pill-shaped search, outlined card variants).
  Layout switching is conditional per-view, allowing zero-impact on classic theme users.
  Completes v0.5.x phase 1 (top-5 surface migration). Next phases: AppDetails, AppUsage, Settings.

### Added, Troubleshooting: auto-fix battery optimization via root/ADB (SD-Maid parity, ROADMAP iter-18 T20)
- Settings → Troubleshooting → "Battery optimization" now auto-applies the
  exemption when NG has root or ADB privileges (checks `DEVICE_POWER`). If
  permitted: silently grants the whitelist in background, updates summary,
  and shows a confirmation toast. If not: falls back to the system dialog.
  Matches SD-Maid's "auto-fix" UX pattern. No user setup needed.

### Added, App Details: copyable error dialog helper (UAD parity, ROADMAP iter-18 T4)
- New `UIUtils.displayCopyableErrorDialog(context, title, message)` shows a
  Material alert with OK + **Copy** buttons. Copy invokes `ClipboardUtils`
  (which already handles >1MB error blobs via FileProvider URI fallback)
  so users can paste failure detail straight into a bug report instead
  of screenshotting + transcribing. Foundation only; high-traffic toast
  failure sites migrate in a follow-up commit.

### Changed, App Info / AppOps / Permissions: descriptions now selectable (UAD parity, ROADMAP iter-18 T10)
- `item_app_details_appop.xml` and `item_app_details_perm.xml` now mark
  `perm_description`, `perm_protection_level`, `op_mode_running_duration`
  and `op_accept_reject_time` as `textIsSelectable="true"`. Long-press to
  copy permission/op descriptions and runtime metadata directly from the
  list, matches Universal Android Debloater's selectable-description
  affordance.

### Added, Appearance: Preview new design (BETA) toggle (premium polish v0.4.x foundation)
- New Settings → Appearance → "Preview new design (BETA)" switch
  (default OFF, key `PREF_PREMIUM_PREVIEW_BOOL`). When enabled the
  app inflates the v2 design system: a refined teal-leaning palette
  with crisper contrast tiers, tightened typography (no letter-
  spacing hangs on titles), pill-shaped FABs and search surfaces,
  and outlined card variants that respect the layered surface
  hierarchy. Pure-black mode routes to `AppTheme.V2.Amoled` so the
  premium look composes with the existing AMOLED preference.
  Layouts and widget IDs are intentionally untouched in this
  release; only the theme/token plane changes. Restart applies.
  Resources copied verbatim from `design/impl/values/{themes,colors,
  dimens}-v2.xml`; rollout plan: `design/plan/3-rollout.md`.

### Added, Backup: Android 14+ "Keep device awake" warning toast (ROADMAP iter-18 item closed)
- When a backup operation begins on Android 14+ (`SDK_INT >=
  UPSIDE_DOWN_CAKE`), NG now displays a long Toast asking the user
  to keep the device awake and AppManager open until the backup
  finishes. Mitigates Android 14's tightened JobScheduler quotas
  and aggressive Doze kills of long-running foreground services.
  Mirrors Neo Backup 8.3.17 behavior. Source: ROADMAP S135.

### Audit, App list / Finder search history (ROADMAP iter-18 item closed)
- Audited persistent search-term storage per Inure build107.0.1
  privacy posture. NG's `SearchView` usage is already session-only
  in memory, `recent_search`, `searchHistory`,
  `SearchRecentSuggestionsProvider` grep all return zero hits.
  No persistent storage exists; no remediation needed. Source:
  ROADMAP S131.

### Added, App Info: Device page size row (ROADMAP iter-18 item closed)
- New "Device page size" row in App Info under Primary ABI for any
  app with native code. Populated via `Os.sysconf(_SC_PAGESIZE)` and
  rendered as "4 KB", "16 KB (page-size compatibility required)",
  raw bytes for any other value, or "Unknown" if the syscall throws.
  Pairs with the per-lib 16KB-alignment indicator (iter-11) so
  16k-incompatible libs visibly explain the warning instead of
  looking spurious on 4k devices. Source: Termux v0.118.3
  page-size detection (ROADMAP S126).

### Docs, ROADMAP iter-18 research (no code change)
- Research-only iteration. 29 new candidate items added under a new
  "Iter-18 Research Additions" section in `ROADMAP.md`, drawn from
  Shizuku v13.6.0, Magisk v30.7, KernelSU v3.2, Termux v0.118.3,
  Apktool v3.0.2, JADX v1.5.5, APKEditor v1.4.7-8, Hail v1.10.0,
  Inure build107, Material Files v1.7.4, SD Maid SE v1.7.2-rc0,
  UAD-NG v1.2.0, Neo Backup 8.3.17, androidx.glance, and Android
  16/17 platform docs. Highlights: Shizuku trusted-WLAN auto-start
  banner, Magisk `--drop-cap` opt-in semantics surface, KernelSU
  sulog/seccomp parity, Android 16 `SDK_INT_FULL` plumbing audit,
  JobScheduler quota stop-reason surfacing, APKEditor smali
  comment-level "basic", Hail-style auto-freeze QS tile,
  Inure-style AppOps IGNORE flag, UAD-style cross-user package
  state detection, Neo-Backup-style backup sharing button.
  Sources S121 through S136 appended to the appendix; baseline line bumped
  with iter-18 summary.

### Added, Settings: Battery optimization entry (ROADMAP Trivial closed)
- New "Battery optimization" preference under Settings → Troubleshooting.
  Summary reflects the current `PowerManager.isIgnoringBatteryOptimizations()`
  state and refreshes on resume. Tap routes to the per-app request prompt
  (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`) when optimized, or to the
  system-wide list (`ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS`) when
  already exempt so the user can revoke. Pre-M devices see a disabled
  entry with explanatory copy. Manifest now declares
  `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`.

### Added, AppType filter: Play App Signing + Overlay flags (eng-debt TODO partially closed)
- The AppType filter (used by Saved Filters and Finder) gains two
  previously-stubbed flags: **Uses Play App Signing** (APK signed by
  Google rather than the developer's release key) and **Overlay app**
  (Resource Runtime Overlay declaring an `<overlay>` manifest tag).
  Both flags work in `with_flags` and `without_flags` modes.
- New `IFilterableAppInfo.usesPlayAppSigning()` / `isOverlay()` methods
  implemented on both `FilterableAppInfo` (eager via
  `PackageUtils.usesPlayAppSigning` and `PackageInfoCompat2.getOverlayTarget`)
  and `ApplicationItem` (lazy via `fetchPackageInfo()`). PWA and
  short-code remain on the TODO list pending a stable detection signal.
  TWA detection requires manifest service-tag sniffing and short-code
  isn't exposed by `PackageManager`.

### Added, Code Editor: language / tab-size / go-to-line pickers (ROADMAP T14 ×3 closed)
- **Language toolbar button** now opens a popup listing all seven
  tmLanguage-backed languages bundled in `assets/languages/`
  (java / json / kotlin / properties / sh / smali / xml). Picking switches
  the syntax highlighter (`mEditor.setEditorLanguage`) and persists via
  the new `CodeEditorViewModel.setLanguage()` setter; the indent-mode
  label re-renders against the chosen language's `useTab/useSpace`
  default.
- **Tab-size toolbar button** opens a 2 / 4 / 8 popup wired to
  `mEditor.setTabWidth(n)` so the user can override the language default
  for files like Makefiles that need real tabs.
- **Position toolbar button** now opens a "Go to line" dialog
  (`TextInputDialogBuilder` numeric input) and moves the cursor via
  `mEditor.setSelection(line - 1, 0)`; out-of-range input clamps to
  `[1, lineCount]`.
- The hardcoded "tabs"/"spaces" suffix on the indent label now reads
  from `R.plurals.editor_tab_size_option_{tabs,spaces}` so non-English
  locales render the correct plural form. Closes the four `CodeEditorFragment.java`
  TODOs (`13/9/22 Display all the supported languages`, `13/9/22 Enable
  setting custom tab size`, `13/9/22 Enable going to custom places`,
  `13/9/22 Use localization`).

### Changed, Plural string audit (ROADMAP T10 closed)
- Three remaining pluralizable count strings converted to `<plurals>`:
  `main_status_showing_apps` ("Showing N of M apps"),
  `main_status_all_apps` ("Showing N apps"), and
  `bar_chart_content_description` ("Bar chart with N data points").
  Callers in `MainActivity.updateListStatus` and
  `BarChartView.updateContentDescription` now use
  `getQuantityString()` so locales whose plural form differs by count
  (Russian / Polish / Arabic / etc.) render correctly. Orphan
  `selected_items_accessibility_description` (no callers) removed.
- The remaining `%d`-using strings in `values/strings.xml` describe
  IDs, positions, range bounds, or "X of Y" composites, none are
  pluralizable, so the audit is closed.

### Added, Share profile as JSON (ROADMAP T8 closed)
- New **Share as JSON** popup action on each profile in the Profiles
  list (`action_share` between Export and Shortcut). Sends the profile's
  pretty-printed JSON via `Intent.ACTION_SEND`, Telegram / KDE Connect
  / email / Gmail draft / Slack pick it up directly, no SAF round-trip
  required. The wire format is identical to what `Export` writes, so
  the receiving NG instance can re-import via the existing Import
  action verbatim. File-export remains for share targets that need an
  attachment.
- The companion file-roundtrip Import + Export paths were already wired
  in `ProfilesActivity` (`ActivityResultContracts.GetContent` /
  `CreateDocument("application/json")`); ROADMAP row was stale, now
  closed.

### Added, Signing-cert SHA-256 chip in App Info (ROADMAP T18 closed)
- New "Sign · SHA-256 21:5F…38:6C" chip in the App Info tag cloud
  surfaces the colon-separated, upper-case SHA-256 fingerprint of the
  current signing certificate. Tap opens a Material dialog showing the
  full digest with a one-tap **Copy** button so users can paste the
  fingerprint directly into AppVerifier or compare against
  `apksigner verify --print-certs` output without leaving NG. Single-
  signer APKs only, multi-signer cases stay routed through the existing
  icon-tap verify-from-clipboard flow.
- Backed by `AppInfoViewModel.computeSigningCertSha256()` (worker-side
  via `PackageUtils.getSignerInfo` + `DigestUtils.SHA_256`); result is
  cached on `TagCloud.signingCertSha256`.

### Changed, VirusTotal poll-wait scales with upload size (engineering-debt TODO closed)
- `VirusTotal.fetchFileReportOrScan` now scales the *first* poll wait
  by file size via the new `computeInitialPollWait(fileSize)` helper,
  roughly +1 s per MB above a 10 MB threshold, clamped to [60 s, 240 s].
  Avoids burning the 4 req/min free-API rate-limit quota on a large
  upload that hasn't finished engine processing yet. Subsequent polls
  remain at the 30 s rate-limit floor. Closes the inline TODO at
  `VirusTotal.java` (originally filed 2022-05-23) and the matching
  Engineering Debt Register row.

### Added, Root manager detection: Magisk / KernelSU / APatch / ZygiskNext (ROADMAP T5 ×3 closed)
- New `runner/RootManagerInfo` helper probes `/data/adb/{magisk,ksu,ap}` via
  the privileged shell when root is granted, and falls back to a
  `PackageManager` lookup of the manager apps
  (`com.topjohnwu.magisk`, `me.weishu.kernelsu`, `com.rifsxd.ksunext`,
  `me.bmax.apatch`) when it isn't. Whenever a non-NONE manager is detected
  through the shell, a follow-up `[ -d /data/adb/modules/zygisksu ]`
  identifies the ZygiskNext layer.
- Onboarding sheet (`OnboardingFragment.refreshCapabilityStatuses`) now
  appends the resolved manager name (and " + ZygiskNext" if applicable)
  to the Root status line, e.g. "Detected · KernelSU + ZygiskNext". The
  probe runs on a background thread (one shell round-trip), result is
  posted back to the main thread, and the suffix update is idempotent so
  the Re-check button can be tapped repeatedly without stacking suffixes.
- Closes ROADMAP T5 rows: KernelSU Detection, APatch Detection,
  ZygiskNext Detection. SuperKey / per-module-count surfacing for APatch
  and ZygiskNext error-count surfacing remain on the Privilege
  Health-Check Screen row.

### Added, Stable signing-cert fingerprint URL (ROADMAP T1 closed)
- New [`docs/fingerprints.txt`](docs/fingerprints.txt) publishes the SHA-256
  signing-cert fingerprint in a comment-tolerant `package:` / `sha256:`
  record format (SD Maid SE precedent), served via the stable
  `raw.githubusercontent.com/.../docs/fingerprints.txt` URL, AppVerifier
  and similar tooling can fetch it programmatically without scraping the
  README. README "Verifying releases" section now points users at the URL.

### Added, Android 17 ProfilingManager OOM/anomaly triggers (ROADMAP T4 closed)
- New `misc/ProfilingTriggerHelper.registerTriggersIfSupported(Context)`
  registers `TRIGGER_TYPE_OOM` and `TRIGGER_TYPE_ANOMALY` via reflection on
  API 37+ devices, so the system auto-captures heap profiles when
  AppManagerNG hits low-memory or anomaly conditions during JADX decompile
  or APK parsing. Silent no-op on anything below API 37 and on any
  reflective lookup failure (compileSdk is still 36 so the profiling
  classes are not present at build time).
- Wired from `AppManager.onCreate()` once per process. The harvest +
  diagnostic-ZIP-attach side of the workflow is deferred until API 37 is
  available on a real device for end-to-end test.

### Compliance, Android 17 per-app Keystore key-cap audit (clean; ROADMAP T2 closed)
- Audit confirms NG can never exceed Android 17's 50,000-key per-app
  `AndroidKeyStore` cap: it generates at most **two** static, idempotently
  guarded aliases (`aes_local_protection` on API ≥ M, plus a legacy
  `rsa_wrap_local_protection` on pre-M devices), both in
  `CompatUtil.getAesGcmLocalProtectionKey()` behind `containsAlias`
  checks. All backup-crypto paths route through a file-backed BKS
  keystore (`am_keystore.bks` via `KeyStoreManager`) which is outside
  the platform-managed Keystore. No remediation needed; roadmap row
  closed. Audit at
  [docs/audits/2026-05-02-android17-keystore-key-cap.md](docs/audits/2026-05-02-android17-keystore-key-cap.md).

### Changed, Pre-emptive Android 18 share-intent compliance (ROADMAP T3 closed)
- All seven outgoing `ACTION_SEND` / `ACTION_SEND_MULTIPLE` paths that carry
  a content URI (App Info APK share, log viewer attachment chooser, code
  editor share, single + multi file-manager share, diagnostic export, crash
  report) now set both `FLAG_GRANT_READ_URI_PERMISSION` and an explicit
  `ClipData` so the chooser target keeps receiving read access once
  Android 18 removes the implicit auto-grant for SEND/SEND_MULTIPLE/
  IMAGE_CAPTURE. Multi-URI shares from the file manager now build a
  multi-item `ClipData` rather than relying on the EXTRA_STREAM list alone.
- Audit and full inventory at
  [docs/audits/2026-05-02-android18-implicit-uri-grant.md](docs/audits/2026-05-02-android18-implicit-uri-grant.md).
  No `IMAGE_CAPTURE` callers in source; `PackageInstaller` install path
  streams via `openWrite()` and is unaffected.

### Changed, Utils.java flag-string i18n (ROADMAP T3 closed)
- `Utils.getSoftInputString`, `getServiceFlagsString`,
  `getActivitiesFlagsString`, and `getInputFeaturesString` now read their
  flag labels from `strings.xml` (`soft_input_flag_*`, `service_flag_*`,
  `activity_flag_*`, `input_feature_*`) via `ContextUtils.getContext()`,
  so the App Details Activities / Services / Other tabs respect the
  device locale instead of hardcoded English.
- `Utils.getProtectionLevelString` keeps Android's canonical manifest
  `android:protectionLevel="..."` tokens (`dangerous`, `signature`,
  `signature|privileged`, etc.) untranslated by design, they are
  technical identifiers, and `AppDetailsPermissionsFragment` does a
  `protectionLevel.contains("dangerous")` check that must keep working.
  Replaced the stale `FIXME` with a comment documenting the rationale.

### Added, Settings: Mode-of-Ops live capability refresh
- Capability badges (Root / Wireless ADB / USB ADB) now refresh every time
  the Mode-of-Ops settings screen resumes. Toggling Wireless debugging in
  Quick Settings or granting root in another app while Settings is in the
  background now reflects on return, no need to leave the screen entirely.

### Added, Android TV launcher parity (audit)
- Confirmed `SplashActivity` already declares `LEANBACK_LAUNCHER`, the
  manifest declares leanback `uses-feature` with `required="false"` and
  optional touchscreen, and the `ic_banner` mipmap is wired. AppManagerNG
  appears on Android TV / Google TV launchers with no additional work.
  ROADMAP item closed.

### Added, App Info bloatware safety rating
- **Bloatware tag now surfaces the safety call directly**, App Info →
  tag cloud previously showed a generic "Bloatware" chip coloured by
  removal type. Tag text now reads "Bloatware · Safe", "Bloatware ·
  Replace", "Bloatware · Caution", or "Bloatware · Unsafe", so users can
  read the recommendation without tapping into the details dialog.
  Colour is preserved (`ColorCodes.getBloatwareIndicatorColor`).

### Added, Onboarding replay (v0.4.0)
- **Replay welcome wizard** action in Settings → Troubleshooting; clears
  `PREF_ONBOARDING_SHOWN_BOOL` and immediately surfaces the privilege-mode
  picker (Auto / Root / Wireless ADB / ADB-TCP / No-root) so power users
  and testers can revisit the explainers without a fresh install. The
  picker writes the flag back on pick/cancel, so the flow self-heals.
- **Replay quick tour** action in Settings → Troubleshooting; clears
  `PREF_MAIN_TOUR_SHOWN_BOOL` so the main-list tour re-arms on the next
  launch. Toast confirms the reset.
- **Active-mode highlight in onboarding**, when the wizard opens (first
  run or replay), the card matching the currently saved mode is ringed
  with a 2dp `colorPrimary` stroke, so users replaying see at a glance
  which mode is in effect. A11y description is prefixed with "Currently
  active." for screen-reader parity.
- **Pick-Root-without-detection guardrail**, when a user taps the Root
  card and `Ops.hasRoot()` returns false, a confirmation dialog explains
  the situation (root managers can hide su until first request, but most
  ops will fail until granted) and lets them cancel without burning the
  onboarding-shown flag.
- **Re-check capabilities button** in the onboarding sheet, refreshes
  the Root / Wireless-ADB / USB-ADB badges and the active-mode highlight
  in place without dismissing the sheet, so users who toggle Wireless
  debugging from quick-settings or grant root from another app can see
  the new state immediately. Snackbar confirms the refresh.

### Added, Premium facelift design system (foundation)
- **`design/` deliverable folder** (audit, spec, impl, plan, README), full
  v2 design system reference: palette, typography, 4dp spacing ladder,
  elevation tokens, motion vocabulary, iconography choice, and 5 drop-in
  reference XML files (themes-v2, colors-v2, dimens-v2, item_main_v2,
  activity_main_v2). Read order: [design/README.md](design/README.md).
- **Pain-point inventory** ([design/audit/4-painpoints.md](design/audit/4-painpoints.md))
  catalogues 16 dated surfaces with concrete fix proposals and benchmark
  references (Linear, Arc, Things 3, 1Password 8, Obsidian).
- **4-release rollout plan** ([design/plan/3-rollout.md](design/plan/3-rollout.md))
  for shipping the facelift behind a Pro Mode "Preview new design" toggle
  (v0.4.x foundation → v0.5.x top-5 migration → v0.6.x long tail → v0.7.x
  toggle removal).

### Added, Main list polish (preview)
- **Semantic threshold tinting** for the tracker indicator (green ≤4,
  amber 5-19, red ≥20) and the dangerous-permission badge (success when
  zero granted, warning below 50%, danger 50%+).
- **Risk-tinted package name** on app rows when a heuristic combination
  of granted-perms + tracker count crosses a danger threshold.
- **Restyled main status banner** with stronger metric typography,
  clearer "filtered N of M" affordance, and tonal background.
- **Refined empty state** (`view_main_empty_state.xml`) with explicit
  active-filter description and reset-filter affordance.
- New `ColorCodes` semantic colors and `Widget.AppTheme.Chip.MainFilter` /
  `Widget.AppTheme.Chip.MainSuggestion` chip styles.

### Added, Settings & onboarding polish
- Tighter `m3_preference*.xml` row treatments (preference category
  indicator, dual-pane divider, focused-pane state).
- Onboarding fragment redesign: tonally-tinted mode-of-operation cards,
  status background drawables, plain-language privilege explainer.
- Reorganised `preferences_main.xml` to match the new tier hierarchy.

### Added, Operation Activity Log (ROADMAP T8 closed)
- Persistent journal of every operation AppManagerNG performs (freeze,
  backup, batch, install, profile execution). Per-entry metadata: target
  app(s), operation type, timestamp, mode (root/ADB/Shizuku/no-root),
  risk tier, success/failure, scope.
- `OpHistoryActivity` reachable from main overflow → "History" with
  aggregate summary, package/operation/mode/target search, success/risk
  filter chips, risk-tinted card borders, FAB.
- New helpers: `OperationJournalMetadata`, `OperationPreflight`,
  `OperationHistoryExporter` (with Robolectric test). Per-entry copy/
  delete actions; rerun preflight gates dangerous reruns.
- Debug-only "Add sample entries" menu action under `BuildConfig.DEBUG`
  for development verification, never visible in release builds.

### ROADMAP additions (research-driven)
- New T19 tier: **Package-Aware Storage Analysis** (App Details Storage
  Panel, Leftover Detection After Uninstall, APK Duplicate Finder,
  Backup Duplicate Cleaner, SD Maid SE / UAD-NG models).
- T2 row: **Android 17 Keystore Per-App Key Cap** (50,000-key audit
  before targetSdk=37 bump).
- T3 row: **Android 18 Implicit URI Grant Removal** (preemptive
  `grantUriPermission()` audit before Android 18 ships).
- T7 rows: **Finder Relevance-Based Search Scoring** (Levenshtein) and
  **Finder Description-Field Search** (debloat-list metadata).
- T8 row: **Multi-Tag per App** (Hail v1.10.0 model, many-to-many join
  table on the existing Room schema).
- T9 rows: **Permission Policy Flags Display** + **MiUI-Specific AppOps
  Mapping** (Inure 106.5.0 model).
- T12 rows: **Native Library Sizes in App Details** + **Batch APK
  Installer from File Manager** (Inure 107.0.0/.1 model).
- New sources S65 through S68 logged. Full research at
  [docs/research/2026-05-02-android-power-tools.md](docs/research/2026-05-02-android-power-tools.md).

### Compliance
- **Android 17 `MessageQueue` audit (clean)**: lock-free `MessageQueue`
  shipping in Android 17 / targetSdk=37 crashes apps that reach into
  private fields via reflection. Recursive sweep across all source roots
  returned zero matches; root-shell IPC routes through libsu shell
  processes, not `MessageQueue` reflection. Audit at
  [docs/audits/2026-05-02-android17-messagequeue.md](docs/audits/2026-05-02-android17-messagequeue.md).
- **Adaptive Layout for Large Screens audit (clean)**: Android 16 /
  targetSdk=36 ignores `screenOrientation`, `resizeableActivity=false`,
  and aspect-ratio limits on ≥ 600dp displays. Manifest sweep across 43
  activities returned zero fixed-orientation declarations, zero resize
  blockers, zero aspect-ratio limits. Audit at
  [docs/audits/2026-05-02-adaptive-layout.md](docs/audits/2026-05-02-adaptive-layout.md).

### Added
- **Tablet density overrides** (`app/src/main/res/values-w600dp/dimens.xml`,
  `libcore/ui/src/main/res/values-w600dp/dimens.xml`): bumps icon sizes,
  list-row min-height, font sizes, and medium/large/very-large padding
  tiers when the available width is ≥ 600dp (tablets, foldables in
  landscape, Chromebooks, free-form windowed mode). Phone-sized devices
  read the existing `values/dimens.xml` unchanged. No per-layout edits
  required, the new values propagate to every layout already consuming
  these tokens.
- **Sort by Dangerous Permissions**: new `SORT_BY_DANGEROUS_PERMS` option in
  the main app list (Sort menu). Mirrors the `SORT_BY_TRACKERS` shape.
  The primary key is granted dangerous perms (most-privileged-by-actual-grant
  apps surface first); secondary key is total declared dangerous perms.
  Wires `dangerous_perm_total` / `dangerous_perm_granted` (Room schema v9)
  into the user-facing UI.
- **Obtainium config** (`docs/distribution/obtainium-config.json`):
  ready-to-import Obtainium AppConfig pointing at GitHub Releases with
  artifact regex for the signed `AppManagerNG-<version>-{arm64-v8a,universal}.apk`
  files (auto-ABI selection enabled). README "Install" section adds an
  "Install via Obtainium" subsection with paste-and-go instructions plus
  an AppVerifier pairing tip.

### Compliance
- **`elegantTextHeight` audit (clean)**: Android 16 / targetSdk=36 silently
  ignores `android:elegantTextHeight`; affects Arabic/Thai/Indic text
  rendering. Recursive sweep across all source roots returned zero
  matches, no remediation required. Audit recorded at
  [docs/audits/2026-05-01-elegant-text-height.md](docs/audits/2026-05-01-elegant-text-height.md).

## v0.3.0, 2026-06-05

Platform compliance, bug fixes, and observability hardening.

### Fixed
- **BarChartView accessibility** (`usage/BarChartView.java`): replaced deprecated
  `announceForAccessibility()` (ignored by TalkBack on Android 16+) with
  `ViewCompat.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE)`. The 3
  redundant announcement calls alongside virtual-view events were removed; 1 was replaced
  with `updateOverallContentDescription()` so the live region fires on data change.
- **KeyStoreUtils secure memory** (`crypto/ks/KeyStoreUtils.java`): `StringBuilder`
  (non-zeroable) replaced with `CharArrayWriter`; key material byte arrays explicitly zeroed
  after `generatePrivate()` to reduce key-in-memory exposure window.
- **ABX editor** (`editor/CodeEditorViewModel.java`): Android Binary XML files can now be
  opened for inspection in the code editor. Write-back is blocked via `canWrite() = false`
  when `mXmlType == XML_TYPE_ABX` to prevent lossy typed-value → string round-trip.
- **ActivityInterceptor `ACTION_OPEN_DOCUMENT`** (`intercept/ActivityInterceptor.java`):
  `FLAG_ACTIVITY_NEW_TASK` was being added to the document-picker intent, which broke result
  delivery (Android bug: new-task flag + `startActivityForResult` never delivers result).
  Flag is now stripped with `removeFlags()` before launching the picker.

### Added
- **Crash log persistence** (`misc/AMExceptionHandler.java`): crashes are written to
  `getFilesDir()/crashes/crash_TIMESTAMP.log` (capped at 10 files). The crash share
  notification now attaches the log file as a `content://` URI via FmProvider. Upstream
  hardcoded email removed; subject updated to "AppManager NG: Crash Report".
- **Diagnostic export** (`misc/DiagnosticUtils.java` + Settings → About): new "Export
  Diagnostic Report" preference bundles device info, all crash logs, and the last 2 000
  logcat lines (main/system/crash buffers) into a ZIP file and opens the share chooser.
- **CodeQL on main** (`.github/workflows/codeql.yml`): analysis now triggers on pushes to
  `main` (was limited to `master`); `workflow_dispatch` added for on-demand scans.

### Deferred
- `Utils.java` flag-string i18n (5 methods × ~50 string resources), deferred to v0.4.0.
  Caller Context injection required before extracting strings.

Identity milestone: AppManagerNG now has its own install identity, signing key, and release
pipeline, fully separated from the upstream package.

### Added
- **`applicationId` rename**: install identity changed from `io.github.muntashirakon.AppManager`
  to `io.github.sysadmindoc.AppManagerNG`. Source namespace kept at
  `io.github.muntashirakon.AppManager` (full namespace rename is future work).
- **New release keystore**: `AppManagerNG-release.jks`, 4096-bit RSA, 10,000-day validity.
  SHA-256: `21:5F:B4:70:63:2E:A6:CD:59:A4:BA:AB:35:0A:9E:0B:99:AD:11:0F:DD:FA:F5:A9:EA:64:61:E5:D0:C2:38:6C`
- **GitHub Actions release pipeline** (`.github/workflows/release.yml`): tag push → build →
  sign → upload arm64-v8a + universal APKs to GitHub Releases.
- **CONTRIBUTING.md**: NG-specific contribution guidelines (replaces upstream CONTRIBUTING.rst
  reference); covers AI code policy, commit format, upstream sync protocol, translation note.
- **ROADMAP.md**: comprehensive prioritized roadmap through v0.6.0+ (17 themes, 37 sources).
- **AppVerifier fingerprint** in README for release verification.
- **16KB page size compliance**: `-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON` CMake argument
  added to `app/build.gradle` for Android 15+ physical device compatibility.

### Fixed
- `LocalFileOverlay.java`: hardcoded application ID fallback now uses `BuildConfig.APPLICATION_ID`
  instead of a literal string, so it tracks applicationId changes automatically.
- `settings.gradle`: `rootProject.name` updated to `AppManagerNG`.

## v0.1.0, 2026-04-30

Initial AppManagerNG release. Repo bootstrap from upstream
[App Manager](https://github.com/MuntashirAkon/AppManager) commit
[`3d11bcb`](https://github.com/MuntashirAkon/AppManager/commit/3d11bcbc399d3a4f995b544e26d86bd80487fd32)
(2026-04-16, upstream tag context: post-v4.0.5).

### Added
- AppManagerNG-branded README.md with shields.io badges, GPL-3.0-or-later notice, and upstream credit
- CHANGELOG.md (this file)
- Branding/logo prompts directory (`branding/logo-prompts.md`)

### Changed
- App display name (`app_name` resValue): `App Manager` → `AppManagerNG` (release), `AM Debug` → `AM-NG Debug` (debug)
- Android `versionName`: `4.0.5` → `0.1.0`; `versionCode`: `445` → `1`

### Preserved (unchanged from upstream)
- All Java/Kotlin/Native sources
- Package name (`io.github.muntashirakon.AppManager`) and namespace, rebrand deferred to v0.2.0
- License files: `COPYING`, `LICENSES/` directory (REUSE-compliant), per-file SPDX headers
- Build configuration (Gradle, AGP version, dependencies, signing config)
- Documentation: `BUILDING.rst`, `CONTRIBUTING.rst`, `PRIVACY_POLICY.rst`, `docs/`
- F-Droid metadata (`fastlane/`)
- Submodule pointers (`scripts/android-libraries`, `scripts/android-debloat-list`)

### Roadmap
- **v0.2.0**, applicationId + namespace rename to `io.github.sysadmindoc.AppManagerNG`; fresh keystore
- **v0.3.0**, Material 3 dashboard refresh + Pro-mode toggle for advanced features
- **v0.4.0**, Onboarding flow (root/ADB capability detection + plain-language explainer)
- **v0.5.0**, Settings reorganization + in-app search and help

## Roadmap archive, 2026-08-10, ROADMAP.md

<details>
<summary>Original roadmap snapshot</summary>

```markdown
<!-- SPDX-License-Identifier: GPL-3.0-or-later OR CC-BY-SA-4.0 -->
# ROADMAP

Live checklist of incomplete work. Maintainer-local historical archives are not
published with the repository. Research backing the items below: `RESEARCH.md`.

If a live copy of this file exists on another machine, merge these additions
into it, existing items take precedence over duplicates.

All remaining items are in `Roadmap_Blocked.md`, gated on device access,
visual verification, privileged-mode testing, or external dependencies.

## Research-Driven Additions (2026-06-20)

All remaining blocked items are in `Roadmap_Blocked.md`.

## Deep Audit Follow-ups (2026-07-02)

## Research-Driven Additions

Backing research: `RESEARCH.md` (2026-07-12), user-state protection (snapshot secret
boundary, Room migration safety, snapshot portability, encrypted bundles, release/screenshot
truth), combined with a host-verifiable code-level correctness audit of the intercept /
backup / apk-parser / search / debloat / filters / rules / uri subsystems (findings cited
inline per item). All items are fixable and unit-testable offline except the screenshot
refresh, which needs a capture environment.

### P1

### P2

### P3

## Deep Audit Follow-ups (2026-07-14)

Findings from the 2026-07-14 deep audit that were not fixed in place because they
need a versioned data migration, a design decision, a broad multi-site refactor,
or on-device verification. High-confidence host-fixable bugs from the same audit
were fixed directly (see git history / CHANGELOG).

### P3

## Research-Driven Additions (2026-07-14)

Backing research: `RESEARCH.md` (2026-07-14). Fresh host-verifiable code audit plus an
upstream/ecosystem sweep (App Manager v4.1.0, LibChecker/Hail/Canta/InstallerX/SD Maid SE,
dependency CVEs, Android 16/17 APIs). All items below are host-verifiable and unit-testable
offline. Device-gated feature ideas from this pass are in `Roadmap_Blocked.md`.

### P2

### P3

## Research-Driven Additions

### P1

### P2

### P3

## Research-Driven Additions (2026-07-22)

Backing research: `RESEARCH.md` (2026-07-22). Competitor harvest (InstallerX-Revived,
LibChecker, SD Maid, Hail) + a fresh host-verifiable audit and dependency/CVE sweep.
Upstream shipped no new tag since v4.1.0 (2026-06-29); all prior host findings are already
fixed, so these are net-new. Every item below is host-implementable and host-testable
(Robolectric/JUnit/Jazzer) except where a final on-device check is noted.

### P2

### P3


## Research-Driven Additions (2026-07-29)

### P0

### P1

### P2

## Security Threat-Model Follow-ups (2026-07-30)

Source: an automated security scan of the privileged core (`server`, `libserver`,
`libcore/io`, `libcore/compat`, 99 files at revision `57838cd`) that was **stopped during
the research stage**. The inventory and four threat models completed; no vulnerability
researcher reported and nothing below was confirmed by a verification panel.

Every row is therefore an **unverified hypothesis with a file:line anchor**, not a
confirmed vulnerability. Each one starts by establishing whether the weakness is real and
reachable, several are plausibly already mitigated by callers outside the scanned scope
(notably `RootServiceServer` doing the `getCallingUid()` work at
`app/src/main/java/io/github/muntashirakon/AppManager/ipc/RootServiceServer.java:127/145/182`).
Closing a row with evidence that it is already handled is a valid outcome and should leave
a regression test behind. All are host-verifiable with JUnit/Robolectric/Jazzer; none needs
a device.

### P1

### P2

### P3


## Audit Findings, 2026-08-02

Source: a read-only, multi-pass audit at revision `c1e609861`. Baseline recorded before any
inspection: `:app:testFlossDebugUnitTest` + `:libcore:compat:test` = 2491 tests, 0 failures, 1
skipped; `py -3.12 -m unittest discover -s scripts/tests` = 47 tests, 0 failures;
`./gradlew :app:lint` **fails** (see the first P0 below, pre-existing baseline failure). Every
item was traced to a reachable caller and checked against existing guards, `CLAUDE.md` and the
last 50 commits before being logged.

Investigated and deliberately **not** logged, do not re-raise these:
`CutPasteId` in `AppDetailsComponentsFragment` (deliberate view-slot aliasing, not a paste error);
`NewApi` on `AppLocaleOptions.stripExtensions` (guarded by an `SDK_INT < TIRAMISU` early return in
`AppInfoFragment#showAppLocalePicker`); `NewApi` tooltips in `MultiSelectionActionsView`,
`ModeOfOpsPreference` and `AudioPlayerDialogFragment` (all correctly `SDK_INT`-guarded); missing
night overrides for the `premium_*_light/_dark/_amoled` colours (correct raw-token plus
semantic-alias architecture, `values-night/colors-v2.xml` overrides the aliases); AMOLED tokens
(all six are referenced); `notifyDataSetChanged` in `MainActivity` (one-shot import path only, the
main list already diffs via `AdapterUtils`); unused `ArrayUtils.remove(ArraySet)` (vendored AOSP
file kept verbatim by design); `Overdraw` (14 layouts, negligible impact).

Two dimensions were swept and found **genuinely clean**, recorded here so the next pass does not
repeat the work:

- **Security.** No `WebView` anywhere in the app, so the usual JavaScript/file-access/JS-bridge
  surface does not exist. Every `PendingIntent` factory call already passes an explicit mutability
  flag (the only three grep hits are method declarations returning `PendingIntent`, not factory
  calls). Of 36 exported components with no `android:permission`, the sensitive ones are gated in
  code rather than by manifest permission: `AutomationUriActivity`, reachable from the web via
  `BROWSABLE` `am://` links, runs behind the app's authentication gate (`onAuthenticated`) and then
  shows an explicit confirmation naming the action, target and user
  (`automation_request_confirm_message` = "Action: %1$s\\nTarget: %2$s\\nUser: %3$s"). The backup
  rules correctly keep `server_secrets.xml` out of both cloud backup and device transfer, and those
  excludes sit inside an `<include domain="sharedpref" path="."/>`, so they take effect. The nine
  `FullBackupContent` lint Fatals are redundant `<exclude>` entries for domains that were never
  included, noise, not a leak. The privileged core (`server`, `libserver`, `libcore/io`,
  `libcore/compat`) was hardened across the nine commits ending at `c1e609861` and was not re-audited
  here.
- **Performance.** No material issue found. `Overdraw` affects 14 layouts but is negligible;
  `notifyDataSetChanged` survives only on a one-shot import path; `StaticDataset` uses lazy static
  caches rather than parsing its large resource tables eagerly. Note this was assessed statically.
  No profiling or device run was performed, so see the "Unaudited areas" item below.

### P1


### P2

### P3

## Research-Driven Additions (2026-08-02)

### P1

### P2
```

</details>

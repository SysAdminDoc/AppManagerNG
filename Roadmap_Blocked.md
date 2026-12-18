<!-- SPDX-License-Identifier: GPL-3.0-or-later OR CC-BY-SA-4.0 -->
# Blocked Roadmap Items

Items here wait on something the code can't settle, like an owner decision or a dependency release that doesn't exist yet. Move one back to ROADMAP.md once its blocker is gone.

## Owner decisions

- [ ] P1. Remove the hard-coded debug signing passwords
  Why: `app/build.gradle` has literal `storePassword` and `keyPassword` values in the debug signing branch, while `CONTRIBUTING.md` says no secrets in source.
  Blocker: the maintainer notes call the shared debug keystore intentional (debug builds install over each other on every machine), so changing it is the owner's call.
  Re-tested 2026-12-18: still at lines 53 and 54, and the notes haven't changed.
  Recommendation: leave it as it is. The keystore file is checked in next to it, so the password protects nothing, and moving it to an env var would break the shared debug key that lets debug builds install over each other. If you'd rather not have it in source, the fallback is reading it from `local.properties` with today's value as the default.
  Complexity: S

- [ ] P2. Release file names with the ABI and a short SHA-256 (issue #44)
  Why: #44 asks for release APKs named like `AppManagerNG-v0.8.0-full-universal-b32438a1.apk`, so a file carries its own checksum and the installer can check it.
  Blocker: the published names (`AppManagerNG-reproducible-floss-release.apk` and friends, unchanged since v0.6) are what Obtainium and other update trackers match on, so renaming them breaks updates for people tracking the old pattern. That's the owner's call, made at release time. The in-app parts of #44 (name tokens for saved APKs, the installer check of a checksum in the file name) don't wait on it.
  Re-tested 2026-12-18: v0.10.0's assets still use the old names (`AppManagerNG-reproducible-floss-release.apk` and friends, each with a `.sha256` next to it).
  Recommendation: keep the published names, because Obtainium and other trackers match on them and a rename silently stops updates for everyone tracking the old pattern. The checksum is already published beside each APK. If you want the new names anyway, ship both names for one release and say so in the notes, then drop the old ones.
  Complexity: S

- [ ] P2. Put the security policy in a SECURITY.md so the Security tab shows it
  Why: GitHub's Security tab only shows a policy from a `SECURITY.md` (repo root, `docs/` or `.github/`). The policy itself is written and live in the "Reporting A Security Problem" section of `CONTRIBUTING.md`, with private reporting on and the bug template and issue chooser pointing at it.
  Blocker: the roadmap drain's file rules allow no new Markdown files past README, CLAUDE, AGENTS, CHANGELOG, ROADMAP, RESEARCH and Roadmap_Blocked, so adding `.github/SECURITY.md` is the owner's call. Once it's allowed, move that section into `.github/SECURITY.md` and leave CONTRIBUTING a one-line link to it.
  Re-tested 2026-12-18: there's still no SECURITY.md anywhere in the repo, and the file rule hasn't changed.
  Recommendation: allow one `.github/SECURITY.md`, because the Security tab is where reporters look first and GitHub reads no other file for it. The risk is one more doc to keep in sync, which the one-line link from CONTRIBUTING avoids. If you say no, the CONTRIBUTING section stays the policy and nothing breaks.
  Complexity: S

- [ ] P3. On-device AI models (issue #46)
  Why: #46 proposes a small embedding model for meaning-based search in the toast, notification and app-op logs, and a Gemma-class model for an assistant, translation and screenshot help.
  Blocker: shipping or downloading a model and an inference runtime (LiteRT, ONNX Runtime or ExecuTorch) adds tens to thousands of MB and a native dependency to an offline-first GPL app. Whether the app takes that on, and where models would come from, is the owner's call. The search part of the request is covered without a model: Related words search in Toast, Notification and Operation history (`a28cf249c`, a built-in word list plus a stemmer). What's left here is the model-backed assistant, translation and screenshot help.
  Re-tested 2026-12-18: nothing in the app or its dependencies loads a model (no LiteRT, ONNX Runtime, ExecuTorch or TFLite in the Gradle files).
  Recommendation: don't ship a model runtime. It would add a large native dependency to an offline GPL app for features the related-words search already covers, and Android's own on-device model APIs go through Play services, which the floss build can't use. If you want to try it, the fallback is a full-flavor-only plugin that loads a model file the user picks, with no download in the app.
  Complexity: L

- [ ] P3. DDG Tracker Radar as a second tracker source
  Why: TrackerControl adds DuckDuckGo's mobile tracker list on top of Exodus for wider coverage.
  Blocker: the data's license. The LICENSE files in duckduckgo/tracker-radar and duckduckgo/tracker-blocklists say CC BY-NC-SA 4.0, and whether non-commercial data can ship inside a GPL app is the owner's call. Once that's settled there's still a design choice, since the list is domain-based and the scanner matches class names.
  Re-tested 2026-12-18: neither LICENSE file has changed since August 2022 (last commits 2022-08-05 and 2022-08-04), so both still say CC BY-NC-SA 4.0.
  Recommendation: keep it out. A non-commercial license can't ride inside a GPL app that anyone may sell, and Exodus already covers the class-name matching the scanner does. The fallback, if you want the coverage, is asking DuckDuckGo for a GPL-compatible grant before any code work.
  Complexity: M

## Outside services and dependencies

- [ ] P2. Hosted translation project and NG string catch-up
  Why: translators need a Weblate or Crowdin project to work in.
  Blocker: creating and running one needs the owner's account. Language files (issue #31) let people translate and share without it in the meantime.
  Re-tested 2026-12-18: Weblate's API still returns 404 for appmanagerng (upstream's app-manager returns 200), and there's no Crowdin project.
  Recommendation: open a free Hosted Weblate libre project when you want outside translators, because it's what upstream's translators already use and it syncs straight to the repo. The cost is reviewing their pull requests. Until then the language files from #31 cover it.
  Complexity: M

- [ ] P3. Show APK Signature Scheme v3.2 (PQC)
  Why: Android 17 adds hybrid ML-DSA signing, and the signing chip should say "v3.2 (PQC)" for those APKs.
  Blocker: no stable verifier exposes it yet. The app uses MuntashirAkon's apksig-android fork, which has had no commit since 2023-05-01.
  Re-tested 2026-12-18: Google's apksig 9.7.0-alpha01 (Google Maven) adds `ApkVerifier.Result.isVerifiedUsingV32Scheme()`, `getV32SchemeSigner()` and `V32SchemeSignerInfo.getClassicalSignerInfo()`, plus a hybrid signer config. It's an alpha, and checking the ML-DSA half needs ML-DSA from the platform's security providers.
  Recommendation: wait for the stable apksig 9.7.0, then swap the dormant fork for Google's artifact (minSdk 23 and desugaring should cover what the fork patched) and show "v3.2 (PQC)" from `isVerifiedUsingV32Scheme()`, checked on an Android 17 phone. Shipping an alpha signature verifier in a release isn't worth the risk for one label.
  Complexity: S

## Hands at a phone

- [ ] P1. Check the wireless reconnect after a reboot on a phone
  Why: the upstream wireless fixes are ported, and on the S22 on 2026-09-30 AppManagerNG paired, connected over Wireless debugging and came back on its own after Wi-Fi went off and on. The start at boot, which Android 15 only allows as a special use service, has host tests but hasn't run on a phone yet.
  Evidence: `self/BootReceiver.java`, `servermanager/WifiWaitService.java`; upstream `22d439d61` (connect on boot).
  Acceptance: with Wireless debugging as the mode, the network always allowed for Wireless debugging and the server stopped, `adb reboot` the S22 or S25 and unlock it; the server is running within two minutes of the unlock without the app being opened. Then join an access point Wireless debugging isn't allowed on yet: one system prompt and one AppManagerNG notification come up, not one per retry, and the server starts once the network is allowed. (Already seen on the S22 on 2026-11-15: the log shows the echo only as "(echo of the launch command, not logged)" and reaches "Success!", and the server came back over Wireless debugging from the app change job without the app being opened.)
  Blocker: both test phones unlock only with a pattern the owner draws, so after `adb reboot` the check waits for the owner at the phone. The access point half also needs a second Wi-Fi network that Wireless debugging hasn't been allowed on yet.
  Re-tested 2026-12-18: unchanged. Both phones still need the owner's pattern after a reboot.
  Recommendation: next time you're at your desk, reboot the S25 with Wireless debugging as the mode and unlock it, then I'll read the log for the port scan. Use a phone hotspot as the second network for the access point half. If that never happens, the emulator run above stays the evidence and the item stays here.
  Re-tested 2026-12-05 on the rooted Android 17 emulator: after a reboot the app process started without being opened, WifiWaitService saw Wi-Fi, the mDNS lookup of `_adb-tls-connect._tcp` failed (error 7) and the port scan timed out with "Could not find ADB port" even though adbd's TLS port was listening. It then fell back to 127.0.0.1:5555, which only an emulator has, and logged "Autoconnect success!" about 63 seconds after boot. So the start at boot works. Finding the wireless port after a reboot is still unproven and needs a phone (and the timed-out port scan is worth a look there), and the access point half can't be done on an emulator. The pattern unlock hasn't changed.
  Complexity: S

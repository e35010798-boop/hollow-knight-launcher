# Hollow Knight backend integration notes

## Current deliverable

`build/HollowKnightLauncher-0.1.0.apk` is a stage-1 test app:

- package `dev.hollowknight.launcher`, label `空洞骑士启动器`
- reuses our Silksong launcher UI (branding changed to Hollow Knight)
- Steam login uses the existing QR/password flow
- Steam download is redirected to Hollow Knight:
  - app 367520
  - Windows depot 367521
  - data directory `hollow_knight_Data`
  - `SetupActivity` stops after download (`HK_DOWNLOAD_ONLY`)
- GOG is not wired for Hollow Knight yet (still Silksong/Linux)
- game runtime is still the old Silksong shell; it cannot play Hollow Knight

## Dual Souls backend (igawa6/dualsouls 1.0.3)

Downloaded release APK to `/root/workspace/dualsouls/dualsouls-v1.0.3-thor-arm64.apk`.

Facts from the APK and source:

- package `igawa6.dualsouls`, versionCode 1
- one launchable activity: `com.unity3d.player.UnityPlayerActivity`
- game logic is precompiled into `lib/arm64-v8a/libil2cpp.so` (67.8 MB)
- scene 0 is the Hub (`Assets/HKBoot.cs`); `HKBoot.StartGame()` loads scene 1
- OBB name is `main.<versionCode>.<Application.identifier>.obb`
- touch controls, gamepad handling, rumble, mods and saves are compiled C#

### Why our exact gamepad/vibration features cannot be added to this runtime

- the virtual gamepad layout editor and vibration-source setting live in our C#
  Silksong patch and native shell code; reproducing them for Hollow Knight needs a
  rebuild of the Hollow Knight Unity project with those C# changes.
- the Dual Souls source repository has the added C# scripts, but not the exported
  Unity project or game content. `docs/BUILDING.md` requires a Unity
  6000.0.61f1 editor + Android module and an AssetRipper-exported Hollow Knight
  project.
- this phone environment has Unity player modules only; no Unity editor.
- Dual Souls's rumble code (`Assets/HKInputDebug.cs`) currently drives both the
  phone vibrator and external pads; it has no user-selectable source.
- its hub is rendered by Unity; our Android launcher UI cannot replace the hub
  without rebuilding the game runtime.

## Current decision

- The user chose the compromise path (`先按折中版做`): use the prebuilt Dual Souls
  runtime as the game backend, attach our launcher UI and Steam download, and
  approximate gamepad/vibration/layout features at the Android layer.
- The full rebuild path is not feasible on this phone: Unity 6000.0.61f1's Linux
  editor archive is 4,456,301,920 bytes before extraction, and there is no
  exported Unity project or editor on the device.
- Stage-1 app is installed on the phone as `dev.hollowknight.launcher`.
- Steam login/download still needs the user to enter their account inside the
  app, and ADB must be enabled to extract the downloaded PC files.

## Possible paths

1. Full parity: get a Unity 6000.0.61f1 build environment (PC with Unity + the
   user's Hollow Knight export) and rebuild the Dual Souls project with our
   launcher settings. Only this can provide our custom gamepad layout and
   vibration-source setting inside the game.
2. Best-effort integration on this phone: combine the prebuilt Dual Souls runtime
   with our Android launcher UI and use Dual Souls's built-in controls/haptics.
   The launcher can do Steam download and file management, but the custom gamepad
   layout editor and vibration source will not work.
3. External front-end: our UI launches an installed Dual Souls app. Weakest
   integration; no custom in-game controls.

## Before the next step

- Have the user log into the stage-1 app with a Steam account that owns
  Hollow Knight and download the Windows files; ADB is needed to pull them out
  for OBB/patch work.
- Ask the user which path above they accept.

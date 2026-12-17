# Hollow Knight launcher integration notes

## Backend choice

This fork uses the prebuilt Android runtime from
[igawa6/dualsouls](https://github.com/igawa6/dualsouls) 1.0.3 (MIT source release;
its APK contains Team Cherry compiled game code). The launcher UI and Android
overlay stay ours.

The normal path no longer opens the Dual Souls Hub:

1. `设置 → 游戏文件（Steam）` logs into Steam through JavaSteam and downloads
   Hollow Knight app 367520, Windows depot 367521 (1.5.12620).
2. 882MB of xdelta patch data is fetched from the Dual Souls 1.0.3 release if it
   is not already present.
3. `HkGameDataBuilder` rebuilds the 85,875,784-byte source stream from seven of the
   user's own files, runs xdelta3 3.3.0, checks the 1,095,338,033-byte result and
   its SHA-256, then installs `main.<versionCode>.dev.hollowknight.launcher.obb`.
4. `HkCompileActivity` shows progress only; existing OBBs go straight to game.
5. `GameActivity` is our own Unity host with the virtual controller overlay and
   `hk_auto_start=true`. It calls `UnitySendMessage("HKBoot", "StartGame", "")`
   until the Dual Souls boot scene starts, then reveals the game. The Hub is still
   available from Settings for save files/skins/mod menu.

## Save data

- Hollow Knight saves live directly in `Application.persistentDataPath`
  (`.../files/userN.dat`, its `_1.5.12620.dat` twin, and `shared.dat`).
- Steam Cloud uses app 367520 and the desktop path
  `%WinAppDataLocalLow%Team Cherry/Hollow Knight/`. Cloud sync uploads only the
  four slot files and their current-version twins, then re-enumerates and
  downloads every uploaded file to verify its bytes.
- If that detector fails, the uploader rotates through the hidden
  `SteamLoginRouter` route list and retries the whole upload until verification
  succeeds. The UI only shows the normal upload-in-progress state and the final
  success toast; the manual upload button also asks for confirmation before it
  can overwrite a cloud save.
- Local save transfer backs up first, replaces only the slots present in the
  archive, and fills in a missing version-suffixed twin. `shared.dat` is part of
  local transfer but not Steam Cloud.

## What is not wired yet

- Haptic source selection is not connected to the Dual Souls rumble code; that
  code's compiled implementation drives both phone and external pads.
- In-game touch controls are the prebuilt Dual Souls implementation; our overlay
  is present but the two control systems have not been fully reconciled.
- Home screen Mods button is inherited from the Silksong fork and is not adapted
  to Hollow Knight; use the Hub's Mod menu / Skins.
- GOG download is not implemented.
- Only 1.5.12620 is supported. A Steam update invalidates the patch/manifest.
- The release APK contains compiled Hollow Knight game code. The project is
  published publicly at the owner's request; review the copyright position before
  redistributing the APK further.

## Build environment

The fork uses the Silksong launcher's build infrastructure and expects the same
Unity 6000.0.61f1 Android player module. The backend APK is fetched separately:

    bash tools/fetch-dualsouls.sh

Then build the launcher AAR and package with `HK_BACKEND_APK` pointing at the
fetched file. See README.md.

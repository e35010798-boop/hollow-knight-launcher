# Hollow Knight Launcher (test fork)

This project is an independent experimental fork of our Silksong launcher for
Hollow Knight 1.5.12620.

- The launcher UI and Kotlin/C# foundation come from the Silksong launcher fork.
- The Hollow Knight game runtime is the prebuilt **Dual Souls** Android port
  (`igawa6/dualsouls` 1.0.3), embedded as a secondary dex/assets/native libs and
  launched by our custom `GameActivity`.
- Steam login/download uses the existing JavaSteam integration, targeting
  app 367520 / Windows depot 367521.
- The OBB is built entirely on the phone from the user's own seven source files
  plus the Dual Souls xdelta patch; no Hub file picker is involved.
- See README.md for what works, what is still Silksong-only, and build steps.

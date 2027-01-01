# GitHub Copilot Instructions for OriginHooks

Always follow the repository engineering rules in `AGENTS.md` (and Vietnamese contributor guide in `CONTRIBUTING.md`):
- **ALWAYS fetch and pull/branch off the latest `Doctor1911/OriginHooks:dev` BEFORE adding any feature or fixing any code** (never code on a stale local branch; warn the user first if local uncommitted edits exist).
- Target all PRs to `Doctor1911/OriginHooks:dev` (never push directly to `main` or `dev`).
- Make minimal, surgical edits to high-conflict shared files (`OriginHooksModule.kt`, `FeatureRegistry.kt`, `HookPreferences.kt`, `AppStrings.kt`, `MiuixShell.kt`).
- Every `module.hook(...)` must use `XposedInterface.ExceptionMode.PROTECTIVE`, guard reflection with `runCatching`, support OriginOS 5/6/7, and implement full `cleanupForHotReload()` + `onRemotePrefsChanged()`.
- Never use `rm -rf` with root/su, and never bump `versionCode`/`versionName` or release badges in feature PRs.
- Validate with `./gradlew :app:detekt :app:compileDebugKotlin :app:assembleDebug` and `python3 scripts/check_pr.py`.

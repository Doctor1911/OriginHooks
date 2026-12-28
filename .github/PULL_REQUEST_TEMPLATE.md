## Related Issue
<!-- Link the issue this PR solves, e.g. Closes #12 -->
Closes #

## Summary of Changes
- **Feature / Fix:**
- **LSPosed Target Scope(s):** (e.g. `com.android.systemui`, `com.bbk.launcher2`, `android`)
- **Files Touched:**

## Compatibility & Verification Checklist
- [ ] PR targets the `dev` branch of `Doctor1911/OriginHooks` (NOT `main`)
- [ ] Pass `./gradlew :app:detekt :app:compileDebugKotlin :app:assembleDebug`
- [ ] Pass `python3 scripts/check_pr.py`
- [ ] Every new/modified hook uses `ExceptionMode.PROTECTIVE`, `cleanupForHotReload()`, and `onRemotePrefsChanged()`
- [ ] Tested LSPosed Hot Reload (reinstall APK over existing install twice, 0 crashes in LSPosed logs)
- [ ] Verified toggling the feature OFF cleanly restores stock behavior
- [ ] Checked compatibility / fallbacks for OriginOS 5, 6 & 7
- [ ] Did NOT bump `versionCode`/`versionName` or modify release `FeatureBadge.NEW`/`FIX`

## Device Test Info & Evidence
- **Device & ROM:** (e.g. iQOO Neo 10 Pro+, OriginOS 6 / Android 16)
- **Screenshots / Video:** (attach below if UI changed)

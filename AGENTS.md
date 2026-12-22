# Repository Agent Guidelines (`moobook-888-launcher` / `momoBOOK`)

> Unofficial community project: not affiliated with or endorsed by Fubon Multimedia Technology / momoBOOK. Product names identify device compatibility only. Keep `applicationId` as `local.momobook.dashboard` for upgrade compatibility (changing it risks dual-HOME conflicts).

1. **Read E-Ink Best Practices First**: Before editing any UI screen, dialog, or font styling, read [`docs/EINK_DESIGN.md`](docs/EINK_DESIGN.md):
   - Keep UI text **>= 13sp–14sp** (never use `10sp–12sp` micro copy on 300dpi E-Ink).
   - Use **pure black (`Color.Black`) / near-black (`Color(0xFF1A1A1A)`)** for text (avoid `#444444` / `#555555` halftone gray dithering).
   - Never apply `FontFamily.Serif` or `FontStyle.Italic` to Traditional Chinese strings (`NotoSerifCJK-Regular.ttc` on `momoBOOK` lacks Bold/Italic weights). Reserve `FontFamily.Serif` strictly for pure Latin/numeric newspaper headings.
   - Respect user-selectable `AppFontChoice` (`SYSTEM`, `HUNINN` jf open 粉圓, `IANSUI` 芫荽) provided via `NoLauncherTheme`.
2. **Preserve Theme 1 Compatibility & Real-Device State**:
   - Keep Theme 1 (`classic`, up to 9 favorites with `104.dp` auto-compact height when widget is bound) as the non-destructive default.
   - Never overwrite `/data/mogu/1315464001.png` on a connected `momoBOOK` without explicit user intent, and always restore the device back to the user's active theme after automated screenshot checks.
3. **Monochrome vs Color E-Ink (Kaleido 3) Detection & Guardrails**:
   - **Always distinguish Monochrome (`EPD108 A03`) vs Color (`ME0701-C-N A06` / Kaleido 3)** before flashing or tuning: check `/vendor/lib64/librkcfa.so`, `persist.sys.mogu.color_saturation`, `ro.fota.version` (`_A03_` vs `_A06_`), and `waveform_version`. **If auto-detection is ambiguous or cannot confirm the panel type, STOP and ask the user explicitly** before writing loaders, `boot` images, or color-only properties (`persist.vendor.rkcfa.contgain`).
   - Follow Section 4 of [`docs/EINK_DESIGN.md`](docs/EINK_DESIGN.md): never flash monochrome `momobook/` SPL/boot images across different models/firmware versions (always dump and patch the device's own `boot_${SLOT}.img`); keep UI text/borders pure black/white (avoid low-DPI CFA color text); and for Kaleido 3 standby artwork use the R3 luminance recipe (`contrast 1.20`, `brightness 0.985`, `Y-only sharpen 1.8x`, zero shadow lift / zero saturation boost / zero black-level lift).
   - Never touch `persist.sys.mogu.refresh_type=4` (freezes screen), `persist.vendor.rkcfa.decolor=1` (turns color screen monochrome), or `/sys/devices/platform/ebc-dev/pmic_vcom` (panel drive voltage).
   - Never enable two **third-party `CATEGORY_DEFAULT` HOME launcher apps** simultaneously on momoBOOK (triggers `ResolverActivity` and `system_server` crash-loops). Factory `com.moan.momoeinkreader/.HomeActivity` lacks `CATEGORY_DEFAULT` and `com.android.settings/.FallbackHome` is a boot fallback — neither conflicts with `molauncher`, and **never disable `com.moan.momoeinkreader`**. Always verify `cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME -c android.intent.category.DEFAULT` resolves to `local.momobook.dashboard/com.saranomy.nolauncher.DashboardActivity` (not `ResolverActivity`) and keep USB debugging enabled until Home & reboot are verified.
4. **Update `CHANGELOG.md` & Verify Before Pushing**:
   - **Always update [`CHANGELOG.md`](CHANGELOG.md) BEFORE every `git commit` / `git push`** for any code, script, or documentation change: add or append under today's `## YYYY-MM-DD` section (`Added & Improved` / `Fixed` / `Changed & Docs`), matching the file's date-based format (no version numbers). Never push feature/fix/doc commits with a stale `CHANGELOG.md`.
   - Run `ANDROID_HOME=/opt/homebrew/share/android-commandlinetools ./gradlew --no-daemon :app:testDebugUnitTest :app:assembleDebug` and check `git status` after edits.
   - For device flashing/unblocking steps, follow the ADB unlock gates in [`README.md`](README.md) and [`momobook/README.md`](momobook/README.md).

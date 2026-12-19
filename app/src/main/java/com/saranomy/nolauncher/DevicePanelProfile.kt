// molauncher contributors: added for momoBOOK monochrome vs color (Kaleido 3) panel detection, 2026-12-19. SPDX-License-Identifier: AGPL-3.0-or-later
package com.saranomy.nolauncher

import android.content.Context
import android.os.Build
import java.io.File
import java.util.Locale

enum class PanelType(val id: String, val label: String) {
    MONOCHROME("monochrome", "黑白電子紙"),
    COLOR("color", "彩色電子紙 (Kaleido 3)");

    companion object {
        fun fromId(id: String?): PanelType? = entries.firstOrNull { it.id == id }
    }
}

enum class PanelOverride(val id: String, val label: String) {
    AUTO("auto", "自動偵測"),
    MONOCHROME("monochrome", "黑白版"),
    COLOR("color", "彩色版");

    companion object {
        fun fromId(id: String?): PanelOverride = entries.firstOrNull { it.id == id } ?: AUTO
    }
}

data class PanelDetectionResult(
    val detected: PanelType?,
    val reason: String
)

object PanelProfileRules {
    /**
     * Pure detection logic so JVM unit tests can verify both monochrome (EPD108 A03)
     * and color (ME0701-C-N A06 / Kaleido 3) heuristics as well as ambiguous devices.
     */
    fun detect(
        model: String,
        hardware: String,
        fotaVersion: String,
        displayId: String,
        colorSaturation: String,
        colorLuminance: String,
        colorDepth: String,
        rkcfaContgain: String,
        waveformVersion: String,
        hasRkcfaLib: Boolean,
        hasEbcSysfs: Boolean
    ): PanelDetectionResult {
        val combined = "$model $hardware $fotaVersion $displayId".lowercase(Locale.ROOT)
        val waveformUpper = waveformVersion.trim().uppercase(Locale.ROOT)

        if (hasRkcfaLib) {
            return PanelDetectionResult(PanelType.COLOR, "偵測到 Rockchip CFA 彩色函式庫")
        }
        if ("EC070KC1" in waveformUpper || "KC1C1" in waveformUpper) {
            return PanelDetectionResult(PanelType.COLOR, "偵測到彩色面板波形 ($waveformVersion)")
        }
        if ("me0701-c" in combined || "_a06_" in combined || "kaleido" in combined || "color" in combined) {
            return PanelDetectionResult(PanelType.COLOR, "偵測到彩色機型或 A06 韌體特徵")
        }

        if ("_a03_" in combined) {
            return PanelDetectionResult(PanelType.MONOCHROME, "偵測到黑白版韌體特徵 (A03)")
        }
        if (hasEbcSysfs && "ed070" in waveformUpper.lowercase(Locale.ROOT)) {
            return PanelDetectionResult(PanelType.MONOCHROME, "偵測到單色 E-Ink 面板波形 ($waveformVersion)")
        }

        val hasNonZeroColorProp = listOf(colorSaturation, colorLuminance, colorDepth, rkcfaContgain)
            .any { val v = it.trim(); v.isNotEmpty() && v != "0" }
        if (hasNonZeroColorProp) {
            return PanelDetectionResult(PanelType.COLOR, "偵測到系統彩色電子紙參數 (mogu.color / rkcfa)")
        }

        return PanelDetectionResult(null, "無法自動判斷黑白版或彩色版，請手動選擇機型")
    }
}

class DevicePanelPrefs(context: Context) {
    private val prefs = context.getSharedPreferences("device_panel_profile", Context.MODE_PRIVATE)

    var overrideMode: PanelOverride
        get() = PanelOverride.fromId(prefs.getString("override_mode", PanelOverride.AUTO.id))
        set(value) {
            prefs.edit().putString("override_mode", value.id).apply()
        }

    var userConfirmedType: PanelType?
        get() = PanelType.fromId(prefs.getString("user_confirmed_type", null))
        set(value) {
            prefs.edit().putString("user_confirmed_type", value?.id).apply()
        }

    fun detectHardware(): PanelDetectionResult {
        val fota = sysProp("ro.fota.version")
        val sat = sysProp("persist.sys.mogu.color_saturation")
        val lum = sysProp("persist.sys.mogu.color_luminance")
        val dep = sysProp("persist.sys.mogu.color_depth")
        val cont = sysProp("persist.vendor.rkcfa.contgain")
        val waveform = runCatching {
            File("/sys/devices/platform/ebc-dev/waveform_version").takeIf { it.isFile }?.readText()?.trim().orEmpty()
        }.getOrDefault("")
        val hasRkcfa = File("/vendor/lib64/librkcfa.so").exists() || File("/vendor/lib/librkcfa.so").exists()
        val hasEbc = File("/sys/devices/platform/ebc-dev").exists()

        return PanelProfileRules.detect(
            model = Build.MODEL.orEmpty(),
            hardware = Build.HARDWARE.orEmpty(),
            fotaVersion = fota,
            displayId = Build.DISPLAY.orEmpty(),
            colorSaturation = sat,
            colorLuminance = lum,
            colorDepth = dep,
            rkcfaContgain = cont,
            waveformVersion = waveform,
            hasRkcfaLib = hasRkcfa,
            hasEbcSysfs = hasEbc
        )
    }

    /**
     * Resolves active panel type, or null if AUTO mode cannot identify the hardware and the user
     * hasn't confirmed yet (so the UI can ask the user explicitly).
     */
    fun resolveActivePanel(autoResult: PanelDetectionResult = detectHardware()): PanelType? = when (overrideMode) {
        PanelOverride.MONOCHROME -> PanelType.MONOCHROME
        PanelOverride.COLOR -> PanelType.COLOR
        PanelOverride.AUTO -> autoResult.detected ?: userConfirmedType
    }

    companion object {
        fun sysProp(key: String): String = runCatching {
            val cls = Class.forName("android.os.SystemProperties")
            val get = cls.getMethod("get", String::class.java, String::class.java)
            (get.invoke(null, key, "") as? String).orEmpty()
        }.getOrDefault("")
    }
}

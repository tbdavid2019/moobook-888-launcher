package com.saranomy.nolauncher

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.graphics.Typeface as NativeTypeface
import android.graphics.fonts.Font as NativeFont
import android.graphics.fonts.FontFamily as NativeFontFamily
import android.graphics.fonts.FontStyle as NativeFontStyle
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.Typeface
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private val JetBrainsMonoFontFamily by lazy {
    FontFamily(
        Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
        Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
        Font(R.font.jetbrains_mono_semibold, FontWeight.SemiBold),
        Font(R.font.jetbrains_mono_bold, FontWeight.Bold)
    )
}

private fun bundledCjkFallbackFamily(resId: Int): FontFamily = FontFamily(
    Font(resId, FontWeight.Normal),
    Font(resId, FontWeight.Medium),
    Font(resId, FontWeight.SemiBold),
    Font(resId, FontWeight.Bold)
)

private val cachedCompositeFamilies = ConcurrentHashMap<Pair<AppFontChoice, String>, FontFamily>()

private fun buildBundledCjkResId(choice: AppFontChoice): Int = when (choice) {
    AppFontChoice.HUNINN -> R.font.huninn
    AppFontChoice.IANSUI -> R.font.iansui
    AppFontChoice.SYSTEM, AppFontChoice.CUSTOM -> 0
}

/**
 * Pairs crisp JetBrains Mono for Latin/digits with the selected CJK typeface.
 * On API 29+, Typeface.CustomFallbackBuilder combines multi-weight JetBrains Mono
 * with bundled SIL OFL CJK fonts or a user-selected local TTF/OTF before system fallback.
 */
fun resolveAppFontFamily(
    context: Context,
    choice: AppFontChoice,
    customFontPath: String? = null
): FontFamily {
    val customFile = if (choice == AppFontChoice.CUSTOM) {
        LocalCustomFontCatalog.resolveReadableFontFile(customFontPath)
    } else null
    val cacheKey = choice to (customFile?.absolutePath ?: "")
    cachedCompositeFamilies[cacheKey]?.let { return it }

    val cjkResId = buildBundledCjkResId(choice)
    val resolved = if (choice == AppFontChoice.SYSTEM || (choice == AppFontChoice.CUSTOM && customFile == null)) {
        // Multi-weight JetBrains Mono handles Latin/digits and automatically falls back to system NotoSansCJK.
        JetBrainsMonoFontFamily
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        runCatching {
            val res = context.resources
            val monoBuilder = NativeFontFamily.Builder(
                NativeFont.Builder(res, R.font.jetbrains_mono_regular)
                    .setWeight(NativeFontStyle.FONT_WEIGHT_NORMAL)
                    .setSlant(NativeFontStyle.FONT_SLANT_UPRIGHT)
                    .build()
            )
                .addFont(
                    NativeFont.Builder(res, R.font.jetbrains_mono_medium)
                        .setWeight(NativeFontStyle.FONT_WEIGHT_MEDIUM)
                        .setSlant(NativeFontStyle.FONT_SLANT_UPRIGHT)
                        .build()
                )
                .addFont(
                    NativeFont.Builder(res, R.font.jetbrains_mono_semibold)
                        .setWeight(NativeFontStyle.FONT_WEIGHT_SEMI_BOLD)
                        .setSlant(NativeFontStyle.FONT_SLANT_UPRIGHT)
                        .build()
                )
                .addFont(
                    NativeFont.Builder(res, R.font.jetbrains_mono_bold)
                        .setWeight(NativeFontStyle.FONT_WEIGHT_BOLD)
                        .setSlant(NativeFontStyle.FONT_SLANT_UPRIGHT)
                        .build()
                )
            val cjkFont = if (customFile != null) {
                NativeFont.Builder(customFile)
                    .setWeight(NativeFontStyle.FONT_WEIGHT_NORMAL)
                    .setSlant(NativeFontStyle.FONT_SLANT_UPRIGHT)
                    .build()
            } else {
                NativeFont.Builder(res, cjkResId)
                    .setWeight(NativeFontStyle.FONT_WEIGHT_NORMAL)
                    .setSlant(NativeFontStyle.FONT_SLANT_UPRIGHT)
                    .build()
            }
            val cjkBuilder = NativeFontFamily.Builder(cjkFont)
            val nativeTypeface = NativeTypeface.CustomFallbackBuilder(monoBuilder.build())
                .addCustomFallback(cjkBuilder.build())
                .setSystemFallback("sans-serif")
                .build()
            FontFamily(Typeface(nativeTypeface))
        }.getOrElse {
            if (customFile != null) {
                runCatching { FontFamily(Font(customFile, FontWeight.Normal)) }.getOrElse { JetBrainsMonoFontFamily }
            } else {
                bundledCjkFallbackFamily(cjkResId)
            }
        }
    } else if (customFile != null) {
        runCatching { FontFamily(Font(customFile, FontWeight.Normal)) }.getOrElse { JetBrainsMonoFontFamily }
    } else {
        bundledCjkFallbackFamily(cjkResId)
    }
    cachedCompositeFamilies[cacheKey] = resolved
    return resolved
}

private val cachedNativeTypefaces = ConcurrentHashMap<Triple<AppFontChoice, Boolean, String>, NativeTypeface>()

/**
 * Resolves and caches a native Android [NativeTypeface] pairing JetBrains Mono for Latin/digits
 * with the user's chosen CJK font (or system sans-serif), for Canvas renderers like
 * [ReadingStandbyRenderer]. Single-weight CJK fonts (Huninn/Iansui/custom) never receive
 * synthetic bold to comply with E-Ink typography guidelines (docs/EINK_DESIGN.md).
 */
fun resolveNativeAppTypeface(
    context: Context,
    choice: AppFontChoice,
    bold: Boolean,
    customFontPath: String? = null
): NativeTypeface {
    val customFile = if (choice == AppFontChoice.CUSTOM) {
        LocalCustomFontCatalog.resolveReadableFontFile(customFontPath)
    } else null
    val cacheKey = Triple(choice, bold, customFile?.absolutePath ?: "")
    cachedNativeTypefaces[cacheKey]?.let { return it }
    val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val monoWeight = if (bold) NativeFontStyle.FONT_WEIGHT_BOLD else NativeFontStyle.FONT_WEIGHT_NORMAL
        val monoResId = if (bold) R.font.jetbrains_mono_bold else R.font.jetbrains_mono_regular
        runCatching {
            val res = context.resources
            val monoFamily = NativeFontFamily.Builder(
                NativeFont.Builder(res, monoResId)
                    .setWeight(monoWeight)
                    .setSlant(NativeFontStyle.FONT_SLANT_UPRIGHT)
                    .build()
            ).build()
            val builder = NativeTypeface.CustomFallbackBuilder(monoFamily)
            val cjkResId = buildBundledCjkResId(choice)
            if (customFile != null || cjkResId != 0) {
                // Single-weight CJK fonts are registered at target weight without synthetic bold distortion.
                val cjkFontBuilder = if (customFile != null) {
                    NativeFont.Builder(customFile)
                } else {
                    NativeFont.Builder(res, cjkResId)
                }
                val cjkFamily = NativeFontFamily.Builder(
                    cjkFontBuilder
                        .setWeight(monoWeight)
                        .setSlant(NativeFontStyle.FONT_SLANT_UPRIGHT)
                        .build()
                ).build()
                builder.addCustomFallback(cjkFamily)
                    .setStyle(NativeFontStyle(monoWeight, NativeFontStyle.FONT_SLANT_UPRIGHT))
                    .setSystemFallback("sans-serif")
                    .build()
            } else {
                builder
                    .setStyle(NativeFontStyle(monoWeight, NativeFontStyle.FONT_SLANT_UPRIGHT))
                    .setSystemFallback("sans-serif")
                    .build()
            }
        }.getOrElse {
            NativeTypeface.create(
                NativeTypeface.DEFAULT,
                if (bold && choice == AppFontChoice.SYSTEM) NativeTypeface.BOLD else NativeTypeface.NORMAL
            )
        }
    } else if (customFile != null) {
        runCatching { NativeTypeface.createFromFile(customFile) }.getOrElse {
            NativeTypeface.create(NativeTypeface.DEFAULT, NativeTypeface.NORMAL)
        }
    } else {
        NativeTypeface.create(
            NativeTypeface.DEFAULT,
            if (bold && choice == AppFontChoice.SYSTEM) NativeTypeface.BOLD else NativeTypeface.NORMAL
        )
    }
    cachedNativeTypefaces[cacheKey] = resolved
    return resolved
}

private fun typographyWithFont(family: FontFamily): Typography {
    val base = Typography()
    return Typography(
        displayLarge = base.displayLarge.copy(fontFamily = family),
        displayMedium = base.displayMedium.copy(fontFamily = family),
        displaySmall = base.displaySmall.copy(fontFamily = family),
        headlineLarge = base.headlineLarge.copy(fontFamily = family),
        headlineMedium = base.headlineMedium.copy(fontFamily = family),
        headlineSmall = base.headlineSmall.copy(fontFamily = family),
        titleLarge = base.titleLarge.copy(fontFamily = family),
        titleMedium = base.titleMedium.copy(fontFamily = family),
        titleSmall = base.titleSmall.copy(fontFamily = family),
        bodyLarge = base.bodyLarge.copy(fontFamily = family),
        bodyMedium = base.bodyMedium.copy(fontFamily = family),
        bodySmall = base.bodySmall.copy(fontFamily = family),
        labelLarge = base.labelLarge.copy(fontFamily = family),
        labelMedium = base.labelMedium.copy(fontFamily = family),
        labelSmall = base.labelSmall.copy(fontFamily = family)
    )
}

private val EInkColorScheme = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    secondary = Color(0xFF333333),
    onSecondary = Color.White,
    background = Color.White,
    onBackground = Color.Black,
    surface = Color.White,
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFF3F3F3),
    onSurfaceVariant = Color(0xFF222222),
    outline = Color(0xFF444444),
    outlineVariant = Color(0xFFCCCCCC)
)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun applySystemBarsMode(window: Window, view: View, fullscreen: Boolean) {
    window.statusBarColor = AndroidColor.WHITE
    window.navigationBarColor = AndroidColor.WHITE
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val targetCutoutMode = if (fullscreen) {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        } else {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
        }
        if (window.attributes.layoutInDisplayCutoutMode != targetCutoutMode) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = targetCutoutMode
            }
        }
    }
    WindowCompat.setDecorFitsSystemWindows(window, !fullscreen)
    val insetsController = WindowCompat.getInsetsController(window, view)
    insetsController.isAppearanceLightStatusBars = true
    insetsController.isAppearanceLightNavigationBars = true
    if (fullscreen) {
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        insetsController.hide(WindowInsetsCompat.Type.systemBars())
    } else {
        insetsController.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        insetsController.show(WindowInsetsCompat.Type.systemBars())
    }
}

@Composable
fun NoLauncherTheme(
    fullscreen: Boolean = false,
    fontChoice: AppFontChoice = AppFontChoice.SYSTEM,
    customFontPath: String? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(view, fullscreen) {
            view.context.findActivity()?.window?.let { window ->
                applySystemBarsMode(window, view, fullscreen)
            }
        }
    }
    val family = remember(context, fontChoice, customFontPath) {
        resolveAppFontFamily(context, fontChoice, customFontPath)
    }
    val typography = remember(family) { typographyWithFont(family) }
    MaterialTheme(
        colorScheme = EInkColorScheme,
        typography = typography
    ) {
        CompositionLocalProvider(LocalTextStyle provides LocalTextStyle.current.copy(fontFamily = family)) {
            content()
        }
    }
}

/** Sharp high-contrast vertical scrollbar indicator drawn directly for E-Ink panels. */
fun Modifier.einkVerticalScrollbar(state: ScrollState): Modifier = drawWithContent {
    drawContent()
    val maxScroll = state.maxValue
    if (maxScroll <= 0 || size.height <= 0f) return@drawWithContent
    val barWidth = 4.dp.toPx()
    val x = (size.width - barWidth - 1.dp.toPx()).coerceAtLeast(0f)
    val trackHeight = size.height
    drawRect(
        color = Color(0xFFDDDDDD),
        topLeft = Offset(x, 0f),
        size = Size(barWidth, trackHeight)
    )
    val ratio = trackHeight / (trackHeight + maxScroll)
    val thumbHeight = (trackHeight * ratio).coerceIn(28.dp.toPx(), trackHeight)
    val thumbY = ((trackHeight - thumbHeight) * (state.value.toFloat() / maxScroll.toFloat()))
        .coerceIn(0f, (trackHeight - thumbHeight).coerceAtLeast(0f))
    drawRect(
        color = Color.Black,
        topLeft = Offset(x, thumbY),
        size = Size(barWidth, thumbHeight)
    )
}

/** High-contrast vertical scrollbar indicator for LazyColumn dialogs on E-Ink screens. */
fun Modifier.einkLazyListScrollbar(state: LazyListState): Modifier = drawWithContent {
    drawContent()
    val info = state.layoutInfo
    val total = info.totalItemsCount
    val visible = info.visibleItemsInfo.size
    if (total <= 0 || visible <= 0 || visible >= total && !state.canScrollForward && !state.canScrollBackward) {
        return@drawWithContent
    }
    val barWidth = 4.dp.toPx()
    val x = (size.width - barWidth - 1.dp.toPx()).coerceAtLeast(0f)
    val trackHeight = size.height
    drawRect(
        color = Color(0xFFDDDDDD),
        topLeft = Offset(x, 0f),
        size = Size(barWidth, trackHeight)
    )
    val thumbHeight = (trackHeight * (visible.toFloat() / total.toFloat())).coerceIn(28.dp.toPx(), trackHeight)
    val maxFirst = (total - visible).coerceAtLeast(1)
    val progress = (state.firstVisibleItemIndex.toFloat() / maxFirst.toFloat()).coerceIn(0f, 1f)
    val thumbY = ((trackHeight - thumbHeight) * progress).coerceIn(0f, (trackHeight - thumbHeight).coerceAtLeast(0f))
    drawRect(
        color = Color.Black,
        topLeft = Offset(x, thumbY),
        size = Size(barWidth, thumbHeight)
    )
}

/** Framed crisp 2dp-bordered white E-Ink modal shell shared across launcher dialogs. */
@Composable
fun EInkDialogFrame(
    onDismissRequest: () -> Unit,
    title: @Composable () -> Unit,
    footerHint: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color.White,
            contentColor = Color.Black,
            border = BorderStroke(2.dp, Color.Black),
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .widthIn(max = 560.dp)
                .heightIn(max = 780.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 10.dp)) {
                    title()
                }
                HorizontalDivider(thickness = 1.dp, color = Color.Black)
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    content = content
                )
                HorizontalDivider(thickness = 1.dp, color = Color(0xFFCCCCCC))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (footerHint != null) {
                        Box(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
                            footerHint()
                        }
                    }
                    actions()
                }
            }
        }
    }
}

package com.saranomy.nolauncher

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class AppItem(
    val name: String,
    val packageName: String,
    val activityName: String,
    val isSystemApp: Boolean
) : Comparable<AppItem> {
    override fun compareTo(other: AppItem): Int {
        return name.compareTo(other.name, ignoreCase = true)
    }
}

private val GrayscaleFilter = ColorFilter.colorMatrix(
    ColorMatrix().apply { setToSaturation(0f) }
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppCard(
    item: AppItem,
    icon: ImageBitmap?,
    cardHeight: Dp,
    columns: Int,
    showBorder: Boolean,
    grayscale: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val shape = RoundedCornerShape(14.dp)
    val baseFontSize = when {
        columns <= 3 && cardHeight >= 180.dp -> 19.sp
        columns <= 3 && cardHeight < 115.dp -> 16.5.sp
        columns <= 3 -> 17.5.sp
        columns == 4 -> 16.5.sp
        else -> 15.5.sp
    }

    val cardModifier = Modifier
        .fillMaxWidth()
        .height(cardHeight)
        .clip(shape)
        .background(Color(0xFFF5F5F5))
        .then(
            if (showBorder) {
                Modifier.border(BorderStroke(1.25.dp, Color(0xFF444444)), shape)
            } else {
                Modifier
            }
        )
        .combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick,
            onLongClick = onLongClick
        )
        .padding(horizontal = 6.dp, vertical = 8.dp)

    BoxWithConstraints(
        modifier = cardModifier,
        contentAlignment = Alignment.Center
    ) {
        val cardWidth = maxWidth
        val iconRatio = if (cardHeight < 115.dp) 0.52f else 0.56f
        val iconSize = minOf(
            maxHeight * iconRatio,
            maxWidth * 0.62f,
            when {
                columns <= 3 && cardHeight >= 180.dp -> 108.dp
                columns <= 3 -> 88.dp
                columns == 4 -> 76.dp
                else -> 64.dp
            }
        ).coerceAtLeast(40.dp)

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(iconSize)
                    .clip(RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (icon != null) {
                    Image(
                        bitmap = icon,
                        contentDescription = item.name,
                        contentScale = ContentScale.Fit,
                        colorFilter = if (grayscale) GrayscaleFilter else null,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Spacer(modifier = Modifier.height(if (cardHeight < 115.dp) 6.dp else 10.dp))
            AutoFitSingleLineText(
                text = item.name,
                color = Color.Black,
                baseFontSize = baseFontSize,
                minFontSize = 14.5.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                layoutKey = cardWidth,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** Single-line text that steps down font size on width overflow until legible or clamped. */
@Composable
fun AutoFitSingleLineText(
    text: String,
    color: Color,
    baseFontSize: androidx.compose.ui.unit.TextUnit,
    minFontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight,
    textAlign: TextAlign,
    layoutKey: Any?,
    modifier: Modifier = Modifier
) {
    var textSize by remember(text, baseFontSize, minFontSize, layoutKey) { mutableStateOf(baseFontSize) }
    var readyToDraw by remember(text, baseFontSize, minFontSize, layoutKey) { mutableStateOf(false) }
    val minValue = minFontSize.value.coerceAtMost(baseFontSize.value)

    Text(
        text = text,
        color = color,
        fontSize = textSize,
        fontWeight = fontWeight,
        lineHeight = (textSize.value + 4f).sp,
        textAlign = textAlign,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        onTextLayout = { result ->
            if (result.hasVisualOverflow && textSize.value > minValue) {
                textSize = (textSize.value * 0.9f).coerceAtLeast(minValue).sp
            } else {
                readyToDraw = true
            }
        },
        modifier = modifier.drawWithContent {
            if (readyToDraw) drawContent()
        }
    )
}

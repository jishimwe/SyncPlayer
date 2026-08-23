package com.jpishimwe.syncplayer.ui.effect

import android.graphics.BlurMaskFilter
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.theme.BrandAccent

fun Modifier.noRippleClickable(onClick: () -> Unit): Modifier =
    composed {
        clickable(
            indication = null,
            interactionSource = remember { MutableInteractionSource() },
            onClick = onClick,
        )
    }

fun Modifier.gradientBorderStroke(
    colors: List<Color> =
        listOf(
            BrandAccent.copy(alpha = 0.24f),
            BrandAccent.copy(alpha = 0.75f),
            BrandAccent.copy(alpha = 0.24f),
        ),
    shape: Shape = RoundedCornerShape(8.dp),
    width: Dp = 1.dp,
): Modifier {
    val accentBorderBrush =
        Brush.linearGradient(
            colors = colors,
        )

    return border(BorderStroke(width, accentBorderBrush), shape)
}

fun Modifier.cavedIn(
    shape: Shape = RoundedCornerShape(12.dp),
    color: Color = Color.Black,
): Modifier =
    this
        .clip(shape)
        .background(color.copy(alpha = 0.15f)) // base darkening
        .drawWithContent {
            drawContent()
            // Top inner shadow
            drawRect(
                brush =
                    Brush.verticalGradient(
                        colors = listOf(color.copy(alpha = 0.25f), Color.Transparent),
                        startY = 0f,
                        endY = 40.dp.toPx(),
                    ),
            )
            // Bottom highlight (light bounce = depth illusion)
            drawRect(
                brush =
                    Brush.verticalGradient(
                        colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.04f)),
                        startY = size.height - 30.dp.toPx(),
                        endY = size.height,
                    ),
            )
        }

fun Modifier.innerShadow(
    shape: Shape,
    color: Color = Color.Black,
    blur: Dp = 4.dp,
    offsetY: Dp = 2.dp,
    offsetX: Dp = 2.dp,
    spread: Dp = 0.dp,
) = this.drawWithContent {
    drawContent()

    drawIntoCanvas { canvas ->
        val shadowSize = Size(size.width + spread.toPx(), size.height + spread.toPx())
        val shadowOutline = shape.createOutline(shadowSize, layoutDirection, this)

        val paint = Paint()
        paint.color = color

        canvas.saveLayer(size.toRect(), paint)
        canvas.drawOutline(shadowOutline, paint)

        paint.asFrameworkPaint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            if (blur.toPx() > 0) {
                maskFilter = BlurMaskFilter(blur.toPx(), BlurMaskFilter.Blur.NORMAL)
            }
        }

        paint.color = Color.Black

        canvas.translate(offsetX.toPx(), offsetY.toPx())
        canvas.drawOutline(shadowOutline, paint)
        canvas.restore()
    }
}

private fun Outline.toAndroidGraphicsPath(): android.graphics.Path =
    when (this) {
        is Outline.Rectangle -> {
            android.graphics.Path().apply {
                addRect(
                    rect.left,
                    rect.top,
                    rect.right,
                    rect.bottom,
                    android.graphics.Path.Direction.CW,
                )
            }
        }

        is Outline.Rounded -> {
            android.graphics.Path().apply {
                addRoundRect(
                    android.graphics.RectF(
                        roundRect.left,
                        roundRect.top,
                        roundRect.right,
                        roundRect.bottom,
                    ),
                    roundRect.topLeftCornerRadius.x,
                    roundRect.topLeftCornerRadius.y,
                    android.graphics.Path.Direction.CW,
                )
            }
        }

        is Outline.Generic -> {
            path.asAndroidPath()
        }

        else -> {
            android.graphics.Path()
        }
    }

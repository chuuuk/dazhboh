package ua.dazhboh.widget.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

private val ProgressBarShape = RoundedCornerShape(4.dp)

@Composable
fun ProgressBarWithThumb(
    progress: Float,
    fillColor: Color,
    trackColor: Color,
    thumbBorderColor: Color,
    modifier: Modifier = Modifier
) {
    val barHeight = 8.dp
    val thumbSize = 16.dp
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
        label = "progressBarFraction"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(thumbSize),
        contentAlignment = Alignment.CenterStart
    ) {
        val totalWidth = maxWidth

        // Track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .background(trackColor, ProgressBarShape)
        )

        // Fill
        val fillWidth = totalWidth * animatedProgress
        if (animatedProgress > 0f) {
            Box(
                modifier = Modifier
                    .size(width = fillWidth, height = barHeight)
                    .background(fillColor, ProgressBarShape)
            )
        }

        // Thumb at end of fill (placement-phase offset avoids recomposing the thumb Box each frame)
        val thumbOffset = (fillWidth - thumbSize / 2)
            .coerceIn(0.dp, (totalWidth - thumbSize).coerceAtLeast(0.dp))
        Box(
            modifier = Modifier
                .offset { IntOffset(thumbOffset.roundToPx(), 0) }
                .size(thumbSize)
                .background(Color.White, CircleShape)
                .border(2.5.dp, thumbBorderColor, CircleShape)
        )
    }
}

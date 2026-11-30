package ua.dazhboh.widget.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ua.dazhboh.widget.data.model.State

@Composable
fun BulbIcon(
    state: State,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    isDarkShell: Boolean = false
) {
    when (state) {
        State.ON -> {
            // Glowing yellow bulb with halo
            Box(
                modifier = modifier.size(size),
                contentAlignment = Alignment.Center
            ) {
                // Outer glow halo
                Box(
                    modifier = Modifier
                        .size(size)
                        .background(Color(0xFFFFE08A), CircleShape)
                )
                // Inner bulb
                Box(
                    modifier = Modifier
                        .size(size * 0.72f)
                        .background(Color(0xFFFFC83D), CircleShape)
                        .border(1.5.dp, Color(0xFFF5A623), CircleShape)
                )
                // Base
                Box(
                    modifier = Modifier
                        .size(width = size * 0.35f, height = size * 0.18f)
                        .align(Alignment.BottomCenter)
                        .background(Color(0xFFBFA46A))
                )
            }
        }
        State.OFF -> {
            // Dim indigo/gray bulb
            Box(
                modifier = modifier.size(size),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(size * 0.75f)
                        .background(Color(0xFF5A5F94), CircleShape)
                        .border(1.5.dp, Color(0xFF9AA0D0), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(width = size * 0.35f, height = size * 0.18f)
                        .align(Alignment.BottomCenter)
                        .background(Color(0xFF9AA0D0))
                )
            }
        }
        State.EMERGENCY -> {
            // Warning triangle icon
            Icon(
                imageVector = Icons.Default.Warning,
                contentDescription = "Emergency",
                tint = if (isDarkShell) Color(0xFFFCA5A5) else Color(0xFF6B7280),
                modifier = modifier.size(size * 0.85f)
            )
        }
        State.NOT_CONFIGURED, State.NO_DATA, State.UNKNOWN -> {
            val accentColor = if (isDarkShell) Color(0xFFA5ADD8) else Color(0xFF6B7280)
            val fillColor = if (isDarkShell) Color(0xFF5A5F94) else Color(0xFF9CA3AF)
            // Neutral bulb
            Box(
                modifier = modifier.size(size),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(size * 0.75f)
                        .background(fillColor, CircleShape)
                        .border(1.5.dp, accentColor, CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(width = size * 0.35f, height = size * 0.18f)
                        .align(Alignment.BottomCenter)
                        .background(accentColor)
                )
            }
        }
    }
}

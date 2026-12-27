package ua.rivne.svitlo.ui

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDateTime

/**
 * Текст, який перераховується щосекунди з [clock]. Читає потік лише цей невеликий composable,
 * тому при тіканні секунд не перекомпоновується решта екрана.
 */
@Composable
fun TickingText(
    clock: StateFlow<LocalDateTime>,
    style: TextStyle,
    color: Color,
    fontWeight: FontWeight? = null,
    text: (LocalDateTime) -> String
) {
    val now by clock.collectAsState()
    Text(
        text = text(now),
        style = style,
        color = color,
        fontWeight = fontWeight
    )
}

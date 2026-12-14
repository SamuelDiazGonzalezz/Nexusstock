package com.nexusstock.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Text

/**
 * Muestra [full] si cabe en una sola línea con el ancho disponible; si no cabe
 * (pantalla estrecha, fuente grande de accesibilidad...), prueba [intermediate]
 * (por ejemplo el importe sin céntimos) y, si tampoco cabe, muestra [compact].
 * Así en pantallas anchas se ve "1.000.000" y en las estrechas "1M".
 */
@Composable
fun AdaptiveNumberText(
    full: String,
    compact: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    textAlign: TextAlign? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    intermediate: String? = null
) {
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier, contentAlignment = contentAlignment) {
        val maxWidth = constraints.maxWidth
        val shown = remember(full, intermediate, compact, style, maxWidth) {
            listOfNotNull(full, intermediate).firstOrNull {
                measurer.measure(it, style = style, softWrap = false, maxLines = 1).size.width <= maxWidth
            } ?: compact
        }
        Text(
            shown,
            style = style,
            color = color,
            textAlign = textAlign,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
    }
}

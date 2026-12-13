package com.nexusstock.ui.chat

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * Panel del modo conversación: sustituye al campo de texto mientras se habla con Nexus.
 * Muestra en qué fase está (escuchando, pensando, hablando), lo que se va entendiendo
 * y deja siempre a mano la salida (reglas de Shneiderman: feedback y control del usuario).
 * Mientras Nexus habla, el micrófono sigue abierto para que el usuario pueda cortarle hablando.
 */
@Composable
fun VoiceConversationPanel(
    voice: VoiceUiState,
    onInterrupt: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val status = when (voice.phase) {
        VoicePhase.LISTENING -> "Te escucho…"
        VoicePhase.THINKING -> "Nexus está pensando…"
        VoicePhase.SPEAKING -> "Nexus habla · interrúmpele hablando o tocando el círculo"
        VoicePhase.IDLE -> ""
    }

    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        VoiceOrb(voice, onInterrupt)
        Text(
            status,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            // TalkBack anuncia cada cambio de fase.
            modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
        )
        if (voice.partial.isNotBlank()) {
            Text(
                "«${voice.partial}»",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        FilledTonalButton(onClick = onStop, modifier = Modifier.padding(top = 12.dp)) {
            Icon(Icons.Outlined.Close, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Terminar conversación")
        }
    }
}

/** Círculo que late con la voz del usuario y cambia de color e icono según la fase. */
@Composable
private fun VoiceOrb(voice: VoiceUiState, onInterrupt: () -> Unit) {
    val pulse by rememberInfiniteTransition(label = "pulse").animateFloat(
        initialValue = 0.95f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 700), RepeatMode.Reverse),
        label = "pulseScale"
    )
    val scale by animateFloatAsState(
        targetValue = when (voice.phase) {
            VoicePhase.LISTENING -> 1f + voice.level * 0.35f
            VoicePhase.SPEAKING -> pulse
            else -> 1f
        },
        label = "orbScale"
    )
    val color = when (voice.phase) {
        VoicePhase.SPEAKING -> MaterialTheme.colorScheme.secondary
        VoicePhase.THINKING -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.primary
    }
    val icon = when (voice.phase) {
        VoicePhase.SPEAKING -> Icons.Outlined.GraphicEq
        VoicePhase.THINKING -> Icons.Outlined.AutoAwesome
        else -> Icons.Outlined.Mic
    }
    val speaking = voice.phase == VoicePhase.SPEAKING

    Box(Modifier.size(120.dp), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(96.dp)
                .graphicsLayer { scaleX = scale; scaleY = scale }
                .background(color.copy(alpha = 0.25f), CircleShape)
        )
        Box(
            Modifier
                .size(72.dp)
                .clip(CircleShape)
                .background(color)
                .clickable(enabled = speaking, onClickLabel = "Interrumpir a Nexus", role = Role.Button, onClick = onInterrupt),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(32.dp))
        }
    }
}

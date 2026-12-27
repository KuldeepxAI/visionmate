package com.visionmate.ui.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.visionmate.voice.VoicePhase
import com.visionmate.voice.VoiceUiState

@Composable
internal fun VoiceControl(
    voice: VoiceUiState, hindi: Boolean, speaking: Boolean,
    talk: () -> Unit, type: () -> Unit, tag: String,
) {
    val c = MaterialTheme.colorScheme
    val listening = voice.phase == VoicePhase.LISTENING || voice.phase == VoicePhase.FOLLOW_UP_WINDOW
    val text = when {
        speaking -> if (hindi) "रोकें और बोलें" else "Interrupt & talk"
        !voice.hasMicPermission -> if (hindi) "माइक चालू करें" else "Enable voice"
        listening -> if (hindi) "सुन रहा हूँ…" else "Listening…"
        else -> if (hindi) "Visi से पूछें" else "Ask Visi"
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Button(
            onClick = talk,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (listening) c.secondary else c.primary,
                contentColor = c.onPrimary,
            ),
            shape = MaterialTheme.shapes.medium,
            contentPadding = PaddingValues(12.dp),
            modifier = Modifier.weight(1f).heightIn(min = 66.dp).testTag(tag),
        ) {
            Icon(if (listening) Icons.Default.GraphicEq else Icons.Default.Mic, null, Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
            Text(text, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        }
        IconButton(
            onClick = type,
            modifier = Modifier.size(66.dp).background(c.surfaceContainerHigh, MaterialTheme.shapes.medium)
                .testTag("type_question_button"),
        ) {
            Icon(Icons.Default.Keyboard, if (hindi) "सवाल लिखें" else "Type a question", Modifier.size(30.dp), tint = c.onSurface)
        }
    }
}

@Composable
internal fun ActionKey(
    label: String, icon: ImageVector, tag: String, onClick: () -> Unit,
    modifier: Modifier = Modifier, destructive: Boolean = false,
) {
    val c = MaterialTheme.colorScheme
    Button(
        onClick = onClick, shape = MaterialTheme.shapes.medium,
        modifier = modifier.heightIn(min = 56.dp).testTag(tag),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (destructive) c.error else c.surfaceContainerHigh,
            contentColor = if (destructive) c.onError else c.onSurface,
        ),
    ) {
        Icon(icon, null, Modifier.size(23.dp), tint = if (destructive) c.onError else c.secondary)
        Spacer(Modifier.width(8.dp))
        Text(label, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun VoiceHint(voice: VoiceUiState) {
    val transcript = voice.partialTranscript.takeIf {
        voice.phase == VoicePhase.LISTENING || voice.phase == VoicePhase.FOLLOW_UP_WINDOW
    }.orEmpty()
    val text = transcript.ifBlank { voice.statusHint }
    if (text.isNotBlank()) {
        Text(
            text, style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth().semantics {
                if (transcript.isBlank()) liveRegion = LiveRegionMode.Polite
            },
        )
    }
}

package com.example.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.GreenAccent
import com.example.ui.theme.TextPrimary
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import com.example.data.model.PlayerSettings

/** Subtitle names first, the subtitle settings below them. [tracks] always starts with "Off". */
@Composable
fun SubtitlesPlayerSheet(
    selectedSubtitleTrack: String,
    onSelectSubtitleTrack: (String) -> Unit,
    settings: PlayerSettings,
    onStyleChange: (PlayerSettings) -> Unit,
    onDismiss: () -> Unit,
    tracks: List<String> = listOf("Off")
) {
    var size by remember { mutableFloatStateOf(settings.subTextSizeSp.toFloat()) }
    PlayerCenterDialog(title = "Subtitles", onDismiss = onDismiss) {
        tracks.forEach { track ->
            PlayerChoiceRow(
                label = track,
                selected = track == selectedSubtitleTrack,
                onClick = { onSelectSubtitleTrack(track) }
            )
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 16.dp)) {
            Text("Subtitle settings", color = GreenAccent, fontSize = 19.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(14.dp))

            Label("Size: ${size.toInt()}")
            Slider(
                value = size.coerceIn(10f, 40f),
                onValueChange = { size = it },
                onValueChangeFinished = { onStyleChange(settings.copy(subTextSizeSp = size.toInt())) },
                valueRange = 10f..40f,
                colors = SliderDefaults.colors(thumbColor = GreenAccent, activeTrackColor = GreenAccent)
            )

            Label("Text color")
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(vertical = 10.dp)) {
                listOf("#FFFFFF", "#FFFF00", "#00E676", "#448AFF").forEach { hex ->
                    val selected = settings.subTextColorHex.equals(hex, ignoreCase = true)
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Color(android.graphics.Color.parseColor(hex)))
                            .border(if (selected) 4.dp else 1.dp, if (selected) GreenAccent else Color.Gray, CircleShape)
                            .clickable { onStyleChange(settings.copy(subTextColorHex = hex)) }
                    )
                }
            }

            ToggleRow("Background", !settings.subBgColorHex.startsWith("#00")) { on ->
                onStyleChange(settings.copy(subBgColorHex = if (on) "#80000000" else "#00000000"))
            }
            ToggleRow("Bold", settings.subBold) { onStyleChange(settings.copy(subBold = it)) }
        }
    }
}

@Composable
private fun Label(text: String) {
    Text(text, color = TextPrimary, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun ToggleRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { Label(text) }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = GreenAccent)
        )
    }
}

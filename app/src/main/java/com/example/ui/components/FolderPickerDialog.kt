package com.example.ui.components

import android.content.Context
import android.os.Build
import android.os.Environment
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.FolderItem
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkSurfaceContainer
import com.example.ui.theme.GreenAccent
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import java.io.File

/** True when the app may read and write every folder itself ("All files access"). */
fun canBrowseAllFolders(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()

private fun storageRoots(context: Context): List<Pair<String, File>> {
    val phone = "Phone memory" to Environment.getExternalStorageDirectory()
    val cards = context.getExternalFilesDirs(null).filterNotNull().drop(1)
        .map { File(it.absolutePath.substringBefore("/Android/")) }
        .filter { it.isDirectory }
        .map { "SD card" to it }
    return listOf(phone) + cards
}

/**
 * The app's own folder browser for "Move to": open any folder on the phone or SD card, create new
 * folders, then "Move here". Nothing leaves the app.
 */
@Composable
fun FolderPickerDialog(
    title: String,
    sourcePaths: Set<String>,
    onMoveHere: (FolderItem) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val roots = remember { storageRoots(context) }
    var root by remember { mutableStateOf(roots.first().second) }
    var dir by remember { mutableStateOf(roots.first().second) }
    var version by remember { mutableIntStateOf(0) }
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val folders = remember(dir, version) {
        dir.listFiles { f -> f.isDirectory && !f.name.startsWith(".") && !(dir == root && f.name == "Android") }
            ?.sortedBy { it.name.lowercase() } ?: emptyList()
    }
    val isSource = sourcePaths.size == 1 && dir.absolutePath in sourcePaths

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = DarkSurface,
        title = { Text(title, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp) },
        text = {
            Column {
                if (roots.size > 1) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        roots.forEach { (label, file) ->
                            val selected = file == root
                            Text(
                                label,
                                color = if (selected) GreenAccent else TextPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) GreenAccent.copy(alpha = 0.15f) else DarkSurfaceContainer)
                                    .clickable { root = file; dir = file }
                                    .padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                val rootLabel = roots.firstOrNull { it.second == root }?.first ?: ""
                Text(
                    rootLabel + dir.absolutePath.removePrefix(root.absolutePath),
                    color = TextSecondary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
                PickerRow("New folder", GreenAccent, true) { newName = ""; error = null; creating = true }
                LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
                    if (dir != root) {
                        item { PickerRow(".. (back)", TextSecondary) { dir = dir.parentFile ?: root } }
                    }
                    items(folders, key = { it.absolutePath }) { folder ->
                        PickerRow(folder.name, TextPrimary) { dir = folder }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSource,
                onClick = {
                    onMoveHere(FolderItem(path = dir.absolutePath, name = if (dir == root) "storage" else dir.name, videoCount = 0, totalSizeBytes = 0L))
                },
                colors = ButtonDefaults.buttonColors(containerColor = GreenAccent, disabledContainerColor = TextSecondary.copy(alpha = 0.3f))
            ) { Text("Move here", color = Color.Black, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) } }
    )

    if (creating) {
        AlertDialog(
            onDismissRequest = { creating = false },
            containerColor = DarkSurface,
            title = { Text("New folder", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it; error = null },
                        singleLine = true,
                        placeholder = { Text("Folder name", color = TextSecondary) }
                    )
                    error?.let { Text(it, color = TextSecondary, fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        val clean = newName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").trimStart('.')
                        val made = File(dir, clean)
                        if (clean.isNotEmpty() && (made.isDirectory || made.mkdir())) {
                            creating = false
                            version++
                            dir = made
                        } else {
                            error = "Could not create this folder"
                        }
                    }
                ) { Text("Create", color = GreenAccent, fontWeight = FontWeight.Bold) }
            },
            dismissButton = { TextButton(onClick = { creating = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }
}

@Composable
private fun PickerRow(name: String, color: Color, isNew: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(if (isNew) Icons.Default.CreateNewFolder else Icons.Default.Folder, null, tint = if (isNew) GreenAccent else TextSecondary)
        Spacer(Modifier.width(12.dp))
        Text(name, color = color, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

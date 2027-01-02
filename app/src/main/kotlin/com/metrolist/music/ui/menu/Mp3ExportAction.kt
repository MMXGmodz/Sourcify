package com.metrolist.music.ui.menu

import android.content.ActivityNotFoundException
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.metrolist.music.R
import com.metrolist.music.models.MediaMetadata
import com.metrolist.music.ui.component.Material3MenuGroup
import com.metrolist.music.ui.component.Material3MenuItemData
import com.metrolist.music.viewmodels.Mp3ExportViewModel

internal val Mp3Document = ActivityResultContracts.CreateDocument("audio/mpeg")
internal val LocalMp3Export = staticCompositionLocalOf<Mp3ExportViewModel> { error("No export host") }

@Composable
internal fun Mp3ExportAction(song: MediaMetadata, onDismiss: () -> Unit) {
    val exporter = LocalMp3Export.current
    Material3MenuGroup(listOf(Material3MenuItemData(
        title = { Text(stringResource(R.string.export_mp3)) },
        icon = { Icon(painterResource(R.drawable.upload), null) },
        onClick = {
            exporter.prepare(song)
            onDismiss()
        },
    )))
}

// The result belongs to the selected song even after the menu closes or playback advances.
@Composable
internal fun Mp3ExportHost() {
    val exporter = LocalMp3Export.current
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(Mp3Document, exporter::save)
    val name = exporter.fileName
    LaunchedEffect(name) {
        if (name == null) return@LaunchedEffect
        try {
            picker.launch(name)
        } catch (_: ActivityNotFoundException) {
            exporter.save(null)
            Toast.makeText(context, R.string.export_mp3_failed, Toast.LENGTH_LONG).show()
        } finally {
            exporter.pickerOpened()
        }
    }
    if (exporter.busy) {
        AlertDialog(
            onDismissRequest = exporter::cancel,
            title = { Text(stringResource(R.string.export_mp3)) },
            text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
            confirmButton = {
                TextButton(onClick = exporter::cancel) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

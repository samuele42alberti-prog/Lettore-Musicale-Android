package com.example.musicplayer.UI

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun FormDownload(onScarica: (String, Boolean) -> Unit) {
    var url by remember { mutableStateOf("") }
    var playlist by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Link YouTube")},
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Scarica tutta la playlist")
            Switch(
                checked = playlist,
                onCheckedChange = { playlist = it }
            )
        }

        Button(
            onClick = { onScarica(url.trim(), playlist)},
            enabled = url.isNotBlank()
        ) {
            Text("Scarica")
        }
    }
}

@Composable
fun DownloadScreen(
    percentuale: Int,
    playlist: Boolean,
    videoCorrente: Int?,
    videoTotale: Int?,
    annullaDownload: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {

        if (percentuale > 0) {
            Text("Download in corso: $percentuale%")

            if (playlist) {
                Text("Canzone $videoCorrente di $videoTotale")
            }

            LinearProgressIndicator(
                progress = percentuale / 100f,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            )
        } else {
            Text("Preparazione del download...")

            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            )
        }

        Button(
            onClick = annullaDownload
        ) {
            Text("Annulla")
        }
    }
}
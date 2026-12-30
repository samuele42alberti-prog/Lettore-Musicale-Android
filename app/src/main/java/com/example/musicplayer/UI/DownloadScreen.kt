package com.example.musicplayer.UI

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.Icons
import androidx.compose.material3.IconButton

@Composable
fun FormDownload(
    viewModel: MusicPlayerViewModel,
    onScarica: (String) -> Unit,
    onIndietroSchermata: () -> Unit
) {
    var url by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Start
        ) {
            IconButton(
                onClick = onIndietroSchermata,
                modifier = Modifier.size(40.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Freccia indietro",
                    modifier = Modifier.size(25.dp)
                )
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OutlinedTextField(
                value = url,
                onValueChange = { url = it },
                label = { Text("Link YouTube")},
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = { onScarica(url.trim()) },
                enabled = url.isNotBlank()
            ) {
                Text("Scarica")
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth()
        ) {
            MiniPlayerArea(viewModel)
            MenuNavigazione(viewModel)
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
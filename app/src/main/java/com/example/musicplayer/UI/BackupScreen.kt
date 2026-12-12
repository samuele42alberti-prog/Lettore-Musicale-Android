package com.example.musicplayer.UI

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.LinearProgressIndicator

@Composable
fun BackupScreen(
    percentuale: Int?,
    annullaBackup: () -> Unit
) {
    Column (
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Backup in corso...")

        Spacer(modifier = Modifier.height(8.dp))

        Icon(
            imageVector = Icons.Default.Backup,
            contentDescription = "Backup",
            modifier = Modifier.size(50.dp)
        )

        Spacer(modifier = Modifier.height(8.dp))

        LinearProgressIndicator(
            progress = {
                (percentuale ?: 0) / 100f
            }
        )

        Text(
            text = "${percentuale ?: 0}%"
        )

        Spacer(modifier = Modifier.height(8.dp))

        TextButton(
            onClick = {
                annullaBackup()
            }
        ) {
            Text("Annulla")
        }
    }
}
package com.example.musicplayer.UI

import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun RipristinoScreen(
    percentuale: Int?,
    annullaRipristino: () -> Unit
) {
    Column (
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text("Ripristino in corso...")

        Spacer(modifier = Modifier.height(8.dp))

        Icon(
            imageVector = Icons.Default.Restore,
            contentDescription = "Ripristino",
            modifier = Modifier.size(50.dp)
        )

        Spacer(modifier = Modifier.height(8.dp))

        if (percentuale != null){
            LinearProgressIndicator(
                progress = {
                    (percentuale ?: 0) / 100f
                }
            )

            Text(
                text = "${percentuale ?: 0}%"
            )
        } else {
            LinearProgressIndicator()

            Text(
                text = "Preparazione del ripristino..."
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        TextButton(
            onClick = {
                annullaRipristino()
            }
        ) {
            Text("Annulla")
        }
    }
}
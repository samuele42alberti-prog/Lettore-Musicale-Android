package com.example.musicplayer.UI

import android.os.Bundle
import android.content.ContentValues
import android.provider.MediaStore
import android.os.Environment
import android.media.MediaMetadataRetriever
import android.content.Intent
import android.content.Context

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material3.CircularProgressIndicator

import androidx.lifecycle.viewmodel.compose.viewModel

import androidx.documentfile.provider.DocumentFile

import com.example.musicplayer.model.MetadatiCanzone

import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

import java.io.File
import java.util.UUID

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val viewModel: MusicPlayerViewModel = viewModel()

            MaterialTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MusicPlayerScreen(viewModel)
                }
            }
        }
    }
}

class OpenDocumentConScrittura : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent =
        super.createIntent(context, input).addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
}

@Composable
fun MusicPlayerScreen(viewModel: MusicPlayerViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    LaunchedEffect(viewModel.riproducendo.value) {
        while(viewModel.riproducendo.value) {
            viewModel.aggiornaPosizione()
            kotlinx.coroutines.delay(500)
        }
    }

    val selettoreFile = rememberLauncherForActivityResult(
        OpenDocumentConScrittura()
    ) { uri ->
        if(uri != null)
        {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION

            context.contentResolver.takePersistableUriPermission(
                uri,
                flags
            )

            scope.launch {
                val copiati = mutableListOf<File>()
                viewModel.caricamentoImportazione.value = true
                viewModel.idImportazione = UUID.randomUUID().toString()

                val file: DocumentFile? = DocumentFile.fromSingleUri(
                    context,
                    uri
                )

                try {
                    val metadati = withContext(Dispatchers.IO) {
                        val metadatiOriginali = leggiMetaDati(uri, context)

                        val percorsoPrivato = copiaFileInPrivato(uri, context, viewModel.idImportazione)

                        copiati.add(File(context.filesDir, percorsoPrivato))

                        metadatiOriginali.copy(
                            percorsoFile = percorsoPrivato
                        )
                    }

                    viewModel.fileImportati.value += copiati
                    viewModel.impostaMetadatiFile(metadati)

                    viewModel.salvaImportazioneTemporanea(viewModel.idImportazione, "Locale", null, null)

                    viewModel.fileOriginali.value = listOfNotNull(file)
                    viewModel.cartellaOriginale.value = null

                    viewModel.importazioneInCorso.value = true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    copiati.forEach { it.delete() }
                    File(context.filesDir, "importazioni/${viewModel.idImportazione}").deleteRecursively()
                } finally {
                    viewModel.caricamentoImportazione.value = false
                }
            }
        }
    }

    val selettoreCartella = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if(uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION

            context.contentResolver.takePersistableUriPermission(
                uri,
                flags
            )

            scope.launch {
                val copiati = mutableListOf<File>()
                viewModel.caricamentoImportazione.value = true
                viewModel.idImportazione = UUID.randomUUID().toString()

                try {
                    val cartella: DocumentFile? = DocumentFile.fromTreeUri(
                        context,
                        uri
                    )

                    val (fileAudio, listaMetadati) = withContext(Dispatchers.IO) {

                        val audio = trovaFileAudio(uri, context)

                        val metadati = audio.mapIndexed { indice, canzone ->

                            val originali = leggiMetaDati(canzone.uri, context)

                            val percorso = copiaFileInPrivato(canzone.uri, context, viewModel.idImportazione)
                            copiati.add(File(context.filesDir, percorso))

                            originali.copy(
                                percorsoFile = percorso,
                                numeroTraccia = indice + 1
                            )
                        }
                        audio to metadati
                    }

                    viewModel.fileImportati.value += copiati
                    viewModel.fileOriginali.value = fileAudio
                    viewModel.cartellaOriginale.value = cartella

                    try {
                        viewModel.impostaMetadatiCartella(listaMetadati, uri, null)

                        viewModel.salvaImportazioneTemporanea(viewModel.idImportazione, "Locale", null, null)
                        viewModel.importazioneInCorso.value = true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        viewModel.annullaImportazione()
                    }
                    
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    copiati.forEach { it.delete() }
                    File(context.filesDir, "importazioni/${viewModel.idImportazione}").deleteRecursively()
                } finally {
                    viewModel.caricamentoImportazione.value = false
                }
            }
        }
    }

    val selettoreBackup = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )

            viewModel.ripristinoBackup(uri)
        }
    }

    val selettoreCopertina = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.cambiaCopertina(uri)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {

        Column(
            modifier = Modifier
                .fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Music Player",
                style = MaterialTheme.typography.headlineMedium
            )

            HomeScreen(
                viewModel,
                onApriDownload = { viewModel.apriSchermata(SchermataSecondaria.DOWNLOAD) },
                onImportaCanzone = { selettoreFile.launch(arrayOf("audio/*")) },
                onImportaAlbum = { selettoreCartella.launch(null) },
                onCreaBackup = {
                    val values = ContentValues().apply{
                        val dataOra = java.text.SimpleDateFormat(
                            "yyyy-MM-dd_HH-mm-ss",
                            java.util.Locale.ITALY
                        ).format(java.util.Date())

                        put(MediaStore.Downloads.DISPLAY_NAME, "LettoreMusicale_Backup_$dataOra.zip")
                        put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                    }

                    val uri = context.contentResolver.insert(
                        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                        values
                    )

                    if(uri != null) {
                        viewModel.creaBackup(uri)
                    }
                },
                onImportaCopertina = { selettoreCopertina.launch(arrayOf("image/*")) },
                onAvviaRipristino = {
                    selettoreBackup.launch(arrayOf("application/zip"))
                }
            )
        }

        if (viewModel.caricamentoImportazione.value) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.5f))
                    .pointerInput(Unit) {},
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        }
    }
}
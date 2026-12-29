package com.example.musicplayer.UI

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import android.provider.OpenableColumns

import android.media.MediaMetadataRetriever

import java.io.File

import com.example.musicplayer.model.MetadatiCanzone

fun leggiMetaDati(uri: android.net.Uri, context: android.content.Context): MetadatiCanzone {
    val retriever = MediaMetadataRetriever()

    retriever.setDataSource(context, uri)

    return try {
        val titolo = retriever.extractMetadata(
            MediaMetadataRetriever.METADATA_KEY_TITLE
        ) ?: "Titolo sconosciuto"

        val artista = retriever.extractMetadata(
            MediaMetadataRetriever.METADATA_KEY_ARTIST
        ) ?: "Artista sconosciuto"

        val album = retriever.extractMetadata(
            MediaMetadataRetriever.METADATA_KEY_ALBUM
        )

        val numeroTraccia = retriever.extractMetadata(
            MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER
        )?.substringBefore("/")?.toIntOrNull()

        val annoString = retriever.extractMetadata(
            MediaMetadataRetriever.METADATA_KEY_DATE
        )

        val anno = Regex("""\b(19|20)\d{2}\b""")
                .find(annoString ?: "")
                ?.value
                ?.toIntOrNull()

        val durata = retriever.extractMetadata(
            MediaMetadataRetriever.METADATA_KEY_DURATION
        )?.toIntOrNull() ?: 0

        MetadatiCanzone(
            titolo,
            artista,
            album,
            numeroTraccia,
            anno,
            durata / 1000,
            uri.toString()
        )
    } finally {
        retriever.release()
    }
}

fun trovaFileAudio(
    uriCartella: Uri,
    context: Context
): List<DocumentFile> {

    val cartella = DocumentFile.fromTreeUri(
        context,
        uriCartella
    )

    return cartella 
        ?.listFiles()
        ?.filter {
            it.isFile &&
            it.type?.startsWith("audio/") == true
        }
        ?.sortedBy { it.name?.lowercase() }
        ?: emptyList()
}

fun copiaFileInPrivato(uri: Uri, context: Context, idImportazione: String): String {
    val cartella = File(context.filesDir, "importazioni/$idImportazione")

    if(!cartella.exists() && !cartella.mkdirs()) {
        throw IllegalStateException("Impossibile creare la cartella importazione")
    }

    val nomeOriginale = context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
    )?.use { cursor ->
        if(cursor.moveToFirst()) {
            cursor.getString(0)
        } else null
    }

    val estensione = nomeOriginale
        ?.substringAfterLast('.', "")
        ?.takeIf { it.isNotBlank() && it.length <= 10 }
        ?.let { ".$it" }
        ?: ""

    val nomeFile = "${java.util.UUID.randomUUID()}$estensione"
    val fileDestinazione = File(cartella, nomeFile)

    try {
        val input = context.contentResolver.openInputStream(uri)
        ?: throw IllegalStateException("impossibile leggere il file audio")

        input.use {
            fileDestinazione.outputStream().use { output ->
                it.copyTo(output)
            }
        }
    } catch (e: Exception) {
        fileDestinazione.delete()
        throw e
    }

    return "importazioni/$idImportazione/$nomeFile"
}
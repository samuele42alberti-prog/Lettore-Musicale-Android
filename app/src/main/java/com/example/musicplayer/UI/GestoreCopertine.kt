package com.example.musicplayer.UI

import android.net.Uri
import android.content.Context

import androidx.documentfile.provider.DocumentFile

object GestoreCopertine {
    fun trovaCopertina(cartella: DocumentFile, context: Context, viewModel: MusicPlayerViewModel): Pair<String, String>? {
        val immagini = cartella.listFiles()
            .filter { file ->
                val nome = file.name?.lowercase() ?: return@filter false

                nome == "cover.jpg" ||
                nome == "cover.jpeg" ||
                nome == "cover.png" ||
                nome == "cover.webp" ||
                nome == "folder.jpg" ||
                nome == "folder.jpeg" ||
                nome == "folder.png" ||
                nome == "folder.webp" ||
                nome == "album.jpg" ||
                nome == "album.jpeg" ||
                nome == "album.png" ||
                nome == "album.webp"
            }
        
        val immagine = immagini.firstOrNull() ?: return null

        val copiaPrivata = copiaFileInPrivato(immagine.uri, context, viewModel.idImportazione)

        return Pair(immagine.uri.toString(), copiaPrivata)
    }
}
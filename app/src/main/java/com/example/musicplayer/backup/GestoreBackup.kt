package com.example.musicplayer.backup

import android.content.Context
import android.net.Uri

import androidx.room.withTransaction

import com.example.musicplayer.database.MusicDatabase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.io.FileOutputStream

object GestoreBackup {

    suspend fun creaBackup(
        context: Context,
        destinazione: Uri,
        database: MusicDatabase
    ) = withContext(Dispatchers.IO) {
        BloccoBackup.mutex.withLock {

            val fileTemporaneo = File(context.cacheDir, "backup_database.db")

            try {
                if (fileTemporaneo.exists()) {
                    fileTemporaneo.delete()
                }

                val percorso = fileTemporaneo.absolutePath
                    .replace("'", "''")

                database.openHelper.writableDatabase.execSQL(
                    "VACUUM INTO '$percorso'"
                )

                val cartellaMusicale = File(context.filesDir, "musica")

                context.contentResolver.openOutputStream(destinazione)?.use { output ->
                    ZipOutputStream(output).use { zip ->

                        aggiungiFileZip(
                            zip,
                            fileTemporaneo,
                            "music_database"
                        )

                        if(cartellaMusicale.exists()) {
                            cartellaMusicale.walkTopDown()
                                .filter { it.isFile }
                                .forEach { file ->
                                    val nome = "musica/" +
                                        file.relativeTo(cartellaMusicale).invariantSeparatorsPath

                                    aggiungiFileZip(zip, file, nome)
                                }
                        }
                    }
                } ?: throw IllegalStateException("impossibile creare il file di backup")
            } finally {
                fileTemporaneo.delete()
            }
        }
    }

    private fun aggiungiFileZip(
        zip: ZipOutputStream,
        file: File,
        nome: String
    ) {
        zip.putNextEntry(ZipEntry(nome))
        file.inputStream().use { input ->
            input.copyTo(zip)
        }
        zip.closeEntry()
    }
}
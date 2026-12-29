package com.example.musicplayer.backup

import android.content.Context
import android.net.Uri
import android.database.sqlite.SQLiteDatabase

import com.example.musicplayer.database.MusicDatabase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.CoroutineContext

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object GestoreBackup {

    suspend fun creaBackup(
        context: Context,
        destinazione: Uri,
        database: MusicDatabase,
        onProgress: suspend (Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        BloccoBackup.mutex.withLock {

            val fileTemporaneo = File(context.cacheDir, "backup_database.db")
            var backupCompletato = false
            val coroutineContext = currentCoroutineContext()

            try {
                coroutineContext.ensureActive()

                if (fileTemporaneo.exists()) {
                    fileTemporaneo.delete()
                }

                val percorso = fileTemporaneo.absolutePath
                    .replace("'", "''")

                database.openHelper.writableDatabase.execSQL(
                    "VACUUM INTO '$percorso'"
                )

                SQLiteDatabase.openDatabase(
                    percorso,
                    null,
                    SQLiteDatabase.OPEN_READWRITE
                ).use { databaseBackup ->
                    databaseBackup.execSQL("DELETE FROM importazioni_temporanee")
                }

                coroutineContext.ensureActive()

                val cartellaMusicale = File(context.filesDir, "musica")

                val fileMusicali = if (cartellaMusicale.exists()) {
                    cartellaMusicale.walkTopDown()
                        .filter { it.isFile }
                        .toList()
                } else {
                    emptyList()
                }

                val totaleBytes = fileTemporaneo.length() +
                        fileMusicali.sumOf { it.length() }

                var byteCopiati = 0L
                var ultimaPercentuale = -1

                suspend fun aggiornaProgresso() {
                    coroutineContext.ensureActive()

                    val percentuale = if (totaleBytes > 0L) {
                        ((byteCopiati.toDouble() / totaleBytes.toDouble()) * 100)
                            .toInt()
                            .coerceIn(0, 99)
                    } else {
                        99
                    }

                    if (percentuale != ultimaPercentuale) {
                        ultimaPercentuale = percentuale
                        onProgress(percentuale)
                    }
                }

                onProgress(0)
                ultimaPercentuale = 0

                context.contentResolver.openOutputStream(destinazione)?.use { output ->
                    ZipOutputStream(output).use { zip ->

                        aggiungiFileZip(
                            zip,
                            fileTemporaneo,
                            "music_database",
                            coroutineContext
                        ) { byte ->
                            byteCopiati += byte
                            aggiornaProgresso()
                        }

                        for (file in fileMusicali) {
                            coroutineContext.ensureActive()

                            val nome = "musica/" +
                                file.relativeTo(cartellaMusicale).invariantSeparatorsPath

                            aggiungiFileZip(zip, file, nome, coroutineContext) { byte ->
                                byteCopiati += byte
                                aggiornaProgresso()
                            }
                        }
                    }
                } ?: throw IllegalStateException("impossibile creare il file di backup")

                coroutineContext.ensureActive()
                backupCompletato = true
                onProgress(100)
            } finally {
                fileTemporaneo.delete()

                if(!backupCompletato) {
                    runCatching {
                        context.contentResolver.delete(
                            destinazione,
                            null,
                            null
                        )
                    }
                }
            }
        }
    }

    private suspend fun aggiungiFileZip(
        zip: ZipOutputStream,
        file: File,
        nome: String,
        coroutineContext: CoroutineContext,
        onBytesCopied: suspend (Long) -> Unit
    ) {
        coroutineContext.ensureActive()

        zip.putNextEntry(ZipEntry(nome))

        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(8192)

            while(true) {
               coroutineContext.ensureActive()
               
               val letti = input.read(buffer)

               if (letti == -1) break

               zip.write(buffer, 0, letti)

               onBytesCopied(letti.toLong())
            }
        }

        zip.closeEntry()
    }
}
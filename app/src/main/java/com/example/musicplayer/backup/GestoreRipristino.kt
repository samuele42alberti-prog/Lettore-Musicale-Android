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
import kotlinx.coroutines.NonCancellable

import java.io.File
import java.util.zip.ZipInputStream

object GestoreRipristino {

    suspend fun ripristinaBackup(
        context: Context,
        origine: Uri,
        onProgress: suspend (Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        BloccoBackup.mutex.withLock {
            val coroutineContext = currentCoroutineContext()
            coroutineContext.ensureActive()

            val cartellaTemporanea = File(context.cacheDir, "ripristino_temp")

            try {
                cartellaTemporanea.deleteRecursively()

                if(!cartellaTemporanea.mkdirs() && !cartellaTemporanea.isDirectory) {
                    throw IllegalStateException("Impossibile creare la cartella temporanea")
                }

                var totaleBytes = 0L

                context.contentResolver.openInputStream(origine)?.use { input ->
                    ZipInputStream(input).use { zip ->
                        var entry = zip.nextEntry
                        val buffer = ByteArray(8192)

                        while (entry != null) {
                            coroutineContext.ensureActive()

                            if (!entry.isDirectory) {
                                while (true) {
                                    coroutineContext.ensureActive()

                                    val letti = zip.read(buffer)
                                    if (letti == -1) break

                                    totaleBytes += letti
                                }
                            }

                            zip.closeEntry()
                            entry = zip.nextEntry
                        }
                    }
                } ?: throw IllegalStateException("Impossibile leggere il file di backup")

                var byteCopiati = 0L
                var ultimaPercentuale = -1

                suspend fun aggiornaProgresso() {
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

                coroutineContext.ensureActive()

                context.contentResolver.openInputStream(origine)?.use { input ->
                    ZipInputStream(input).use { zip ->
                        var entry = zip.nextEntry

                        while (entry != null) {
                            coroutineContext.ensureActive()

                            val fileDestinazione = File(cartellaTemporanea, entry.name)

                            if(!fileDestinazione.canonicalPath.startsWith(
                                cartellaTemporanea.canonicalPath + File.separator
                                )
                            ) {
                                throw IllegalStateException("Percorso ZIP non valido")
                            }

                            if(entry.isDirectory) {
                                fileDestinazione.mkdirs()
                            } else {
                                fileDestinazione.parentFile?.mkdirs()
                                fileDestinazione.outputStream().buffered().use { output ->
                                    val buffer = ByteArray(8192)

                                    while (true) {
                                        coroutineContext.ensureActive()

                                        val letti = zip.read(buffer)
                                        if (letti == -1) break

                                        output.write(buffer, 0, letti)

                                        byteCopiati += letti
                                        aggiornaProgresso()
                                    }
                                }
                            }

                            zip.closeEntry()

                            entry = zip.nextEntry
                        }
                    }
                } ?: throw IllegalStateException("Impossibile leggere il file di backup")

                val fileDatabase = File(cartellaTemporanea, "music_database")
                val cartellaMusica = File(cartellaTemporanea, "musica")

                if(!fileDatabase.exists() || !fileDatabase.isFile) {
                    throw IllegalStateException("Database mancante")
                }

                coroutineContext.ensureActive()

                SQLiteDatabase.openDatabase(
                    fileDatabase.absolutePath,
                    null,
                    SQLiteDatabase.OPEN_READONLY
                ).use { db ->

                    db.rawQuery("PRAGMA integrity_check", null).use { cursor ->

                        if (!cursor.moveToFirst() || cursor.getString(0) != "ok" || cursor.count != 1) {
                            throw IllegalStateException("Il database del backup è danneggiato")
                        }
                    }
                }

                if(!cartellaMusica.exists() || !cartellaMusica.isDirectory) {
                    throw IllegalStateException("Cartella musica mancante")
                }

                coroutineContext.ensureActive()

                MusicDatabase.chiudiDatabase()

                val cartellaMusicaOriginale = File(context.filesDir, "musica")
                val cartellaMusicaTemporanea = File(context.filesDir, "musica_backup_temp")

                val databaseOriginale = context.getDatabasePath("music_database")
                val databaseTemporaneo = File(databaseOriginale.parentFile, "database_backup_temp")

                val walOriginale = File("${databaseOriginale.path}-wal")
                val walTemporaneo = File("${databaseTemporaneo.path}-wal")

                val shmOriginale = File("${databaseOriginale.path}-shm")
                val shmTemporaneo = File("${databaseTemporaneo.path}-shm")

                cartellaMusicaTemporanea.deleteRecursively()
                databaseTemporaneo.delete()
                walTemporaneo.delete()
                shmTemporaneo.delete()

                var vecchiaMusicaSpostata = false
                var vecchioDatabaseSpostato = false
                var vecchioWalSpostato = false
                var vecchioShmSpostato = false

                var nuovaMusicaInstallata = false
                var nuovoDatabaseInstallato = false

                try {
                    if (cartellaMusicaOriginale.exists()) {
                        if (!cartellaMusicaOriginale.renameTo(cartellaMusicaTemporanea)) {
                            throw IllegalStateException("Impossibile spostare la cartella musicale originale")
                        }
                        vecchiaMusicaSpostata = true
                    }

                    if (!cartellaMusica.renameTo(cartellaMusicaOriginale)) {
                        throw IllegalStateException("Impossibile ripristinare la cartella musicale")
                    }
                    nuovaMusicaInstallata = true

                    if (walOriginale.exists()) {
                        if (!walOriginale.renameTo(walTemporaneo)) {
                            throw IllegalStateException("Impossibile spostare il file WAL")
                        }
                        vecchioWalSpostato = true
                    }

                    if (shmOriginale.exists()) {
                        if (!shmOriginale.renameTo(shmTemporaneo)) {
                            throw IllegalStateException("Impossibile spostare il file SHM")
                        }
                        vecchioShmSpostato = true
                    }

                    if (databaseOriginale.exists()) {
                        if (!databaseOriginale.renameTo(databaseTemporaneo)) {
                            throw IllegalStateException("Impossibile spostare il database originale")
                        }
                        vecchioDatabaseSpostato = true
                    }

                    if (!fileDatabase.renameTo(databaseOriginale)) {
                        throw IllegalStateException("Impossibile ripristinare il database")
                    }
                    nuovoDatabaseInstallato = true

                    onProgress(100)
                } catch (e: Throwable) {
                    withContext(NonCancellable) {
                        var erroreRollback: Exception? = null

                        fun registraErrore(errore: Exception) {
                            if(erroreRollback == null) {
                                erroreRollback = errore
                            } else {
                                erroreRollback!!.addSuppressed(errore)
                            }
                        }

                        try {
                            MusicDatabase.chiudiDatabase()
                        } catch (errore: Exception) {
                            registraErrore(errore)
                        }

                        if (nuovoDatabaseInstallato) {
                            try {
                                if (!databaseOriginale.delete()) {
                                    throw IllegalStateException("Impossibile eliminare il nuovo database")
                                }
                            } catch (rollbackException: Exception) {
                                registraErrore(rollbackException)
                            }
                        }

                        if (nuovaMusicaInstallata) {
                            try {
                                if (!cartellaMusicaOriginale.deleteRecursively()) {
                                    throw IllegalStateException("Impossibile eliminare la nuova cartella musicale")
                                }
                            } catch (rollbackException: Exception) {
                                registraErrore(rollbackException)
                            }
                        }

                        if (vecchioDatabaseSpostato) {
                            try {
                                if (!databaseTemporaneo.renameTo(databaseOriginale)) {
                                    throw IllegalStateException("Impossibile recuperare il vecchio database")
                                }
                            } catch (rollbackException: Exception) {
                                registraErrore(rollbackException)
                            }
                        }

                        if (vecchiaMusicaSpostata) {
                            try {
                                if (!cartellaMusicaTemporanea.renameTo(cartellaMusicaOriginale)) {
                                    throw IllegalStateException("Impossibile recuperare la vecchia cartella musicale")
                                }
                            } catch (rollbackException: Exception) {
                                registraErrore(rollbackException)
                            }
                        }

                        if (vecchioWalSpostato) {
                            try {
                                if (walOriginale.exists() && !walOriginale.delete()) {
                                    throw IllegalStateException("Impossibile eliminare il nuovo file WAL")
                                }

                                if (!walTemporaneo.renameTo(walOriginale)) {
                                    throw IllegalStateException("Impossibile recuperare il vecchio file WAL")
                                }
                            } catch (rollbackException: Exception) {
                                registraErrore(rollbackException)
                            }
                        }

                        if (vecchioShmSpostato) {
                            try {
                                if (shmOriginale.exists() && !shmOriginale.delete()) {
                                    throw IllegalStateException("Impossibile eliminare il nuovo file SHM")
                                }

                                if (!shmTemporaneo.renameTo(shmOriginale)) {
                                    throw IllegalStateException("Impossibile recuperare il vecchio file SHM")
                                }
                            } catch (rollbackException: Exception) {
                                registraErrore(rollbackException)
                            }
                        }

                        if(erroreRollback != null) {
                            throw IllegalStateException(
                                "Ripristino fallito e impossibile completare il rollback",
                                erroreRollback
                            )
                        }
                    }
                    throw e
                }

                runCatching {
                    cartellaMusicaTemporanea.deleteRecursively()

                    if (databaseTemporaneo.exists()) {
                        databaseTemporaneo.delete()
                    }

                    if (walTemporaneo.exists()) {
                        walTemporaneo.delete()
                    }

                    if(shmTemporaneo.exists()) {
                        shmTemporaneo.delete()
                    }
                }
            } finally {
                cartellaTemporanea.deleteRecursively()
            }
        }
    }
}
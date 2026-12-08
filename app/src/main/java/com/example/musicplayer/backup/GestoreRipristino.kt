package com.example.musicplayer.backup

import android.content.Context
import android.net.Uri
import android.database.sqlite.SQLiteDatabase

import com.example.musicplayer.database.MusicDatabase

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock

import java.io.File
import java.util.zip.ZipInputStream

object GestoreRipristino {

    suspend fun ripristinaBackup(
        context: Context,
        origine: Uri
    ) = withContext(Dispatchers.IO) {
        BloccoBackup.mutex.withLock {

            val cartellaTemporanea = File(context.cacheDir, "ripristino_temp")

            try {
                cartellaTemporanea.deleteRecursively()

                if(!cartellaTemporanea.mkdirs() && !cartellaTemporanea.isDirectory) {
                    throw IllegalStateException("Impossibile creare la cartella temporanea")
                }

                context.contentResolver.openInputStream(origine)?.use { input ->
                    ZipInputStream(input).use { zip ->
                        var entry = zip.nextEntry

                        while (entry != null) {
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
                                fileDestinazione.outputStream().use { output ->
                                    zip.copyTo(output)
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

                    val databaseRipristinato = MusicDatabase.getDatabase(context)
                    databaseRipristinato.openHelper.writableDatabase

                } catch (e: Exception) {

                    MusicDatabase.chiudiDatabase()

                    var erroreRollback: Exception? = null

                    fun registraErrore(errore: Exception) {
                        if(erroreRollback == null) {
                            erroreRollback = errore
                        } else {
                            erroreRollback!!.addSuppressed(errore)
                        }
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

                    throw e
                }

                /*if (!cartellaMusicaTemporanea.deleteRecursively()) {
                    throw IllegalStateException("Impossibile eliminare la vecchia cartella musicale")
                }

                if (databaseTemporaneo.exists() && !databaseTemporaneo.delete()) {
                    throw IllegalStateException("Impossibile eliminare il vecchio database")
                }

                if (walTemporaneo.exists() && !walTemporaneo.delete()) {
                    throw IllegalStateException("Impossibile eliminare il vecchio WAL")
                }

                if (shmTemporaneo.exists() && !shmTemporaneo.delete()) {
                    throw IllegalStateException("Impossibile eliminare il vecchio SHM")
                }*/
                
            } finally {
                cartellaTemporanea.deleteRecursively()
            }
        }
    }
}
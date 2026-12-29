package com.example.musicplayer.download

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.net.Uri
import android.util.Log

import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

import com.example.musicplayer.UI.leggiMetaDati
import com.example.musicplayer.database.MusicDatabase
import com.example.musicplayer.repository.MusicRepository

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException

import java.util.UUID

class DownloadWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {

        val url = inputData.getString(KEY_URL)
            ?: return Result.failure(
                workDataOf(KEY_ERRORE to "URL mancante")
            )

        val idImportazione = inputData.getString(KEY_ID_IMPORTAZIONE)
            ?: return Result.failure(
                workDataOf(KEY_ERRORE to "ID Importazione mancante")
            )
        
        val database = MusicDatabase.getDatabase(applicationContext)

        val repository = MusicRepository(
            database,
            database.artistaDao(),
            database.albumDao(),
            database.canzoneDao(),
            database.genereDao(),
            database.albumGenereDao(),
            database.albumArtistaDao(),
            database.canzoneArtistaDao(),
            database.ascoltoDao(),
            database.codaSalvataDao(),
            database.codaPrioritariaDao(),
            database.statoPlayerDao(),
            database.importazioneTemporaneaDao()
        )

        val cartella = java.io.File(
            applicationContext.filesDir,
            "importazioni/$idImportazione"
        )

        return try {

            setForeground(creaForegroundInfo(null))

            var percentualeCorrente = 0
            var videoCorrente = 0
            var totaleVideo = 0

            suspend fun scarica() = YoutubeDownloadManager().scaricaAudio(
                url = url,
                cartella = cartella,
                processId = idImportazione,
                onProgress = { percentuale ->
                    percentualeCorrente = percentuale.toInt()

                    runBlocking {
                        setProgress(
                            workDataOf(
                                KEY_PERCENTUALE to percentualeCorrente,
                                KEY_VIDEO_CORRENTE to videoCorrente,
                                KEY_VIDEO_TOTALE to totaleVideo
                            )
                        )
                    }
                },
                onPlaylistProgress = { corrente, totale ->
                    videoCorrente = corrente
                    totaleVideo = totale

                    runBlocking {
                        setProgress(
                            workDataOf(
                                KEY_PERCENTUALE to percentualeCorrente,
                                KEY_VIDEO_CORRENTE to videoCorrente,
                                KEY_VIDEO_TOTALE to totaleVideo
                            )
                        )
                    }
                }
            )

            val risultato = try {
                scarica()
            } catch (e: CancellationException) {
                throw e
            } catch (e: YoutubeDLException) {
                if (isStopped) throw e
                if (!aggiornaYoutubeDL()) throw e

                cartella.listFiles()?.forEach { it.deleteRecursively() }
                scarica()
            }

            if (risultato.first.isEmpty()) {
                throw IllegalStateException("Nessun file scaricato")
            }

            val metadati = risultato.first.mapIndexed { index, file ->
                val rinominato = java.io.File(cartella, "${UUID.randomUUID()}.mp3")
                val fileFinale = if(file.renameTo(rinominato)) rinominato else file

                leggiMetaDati(
                    Uri.fromFile(fileFinale),
                    applicationContext
                ).copy(
                    numeroTraccia = index + 1,
                    anno = risultato.third,
                    percorsoFile = "importazioni/$idImportazione/${fileFinale.name}"
                )
            }

            val copertina = risultato.second?.let { file ->
                val rinominata = java.io.File(cartella, "${UUID.randomUUID()}.jpg")

                val nome = if (file.renameTo(rinominata)) rinominata.name else file.name

                "importazioni/$idImportazione/$nome"
            }

            repository.completaImportazioneTemporanea(
                id = idImportazione,
                metadati = metadati,
                percorsoCopertina = copertina ?: null
            )

            Result.success(
                workDataOf(
                    KEY_PERCENTUALE to 100,
                    KEY_NUMERO_FILE to risultato.first.size
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val messaggio = e.message ?: "Download non riuscito"

            try {
                repository.completaImportazioneTemporanea(
                    id = idImportazione,
                    errore = messaggio
                )
            } catch (_: Exception) {

            }

            Result.failure(
                workDataOf(
                    KEY_ERRORE to messaggio
                )
            )
        }
    }

    private fun creaForegroundInfo(percentuale: Int?): ForegroundInfo {
        val notificationManager =
            applicationContext.getSystemService(Context.NOTIFICATION_SERVICE)
                    as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Download musicali",
                NotificationManager.IMPORTANCE_LOW
            )

            notificationManager.createNotificationChannel(channel)
        }

        val testo = if (percentuale == null) "Preparazione del Download..."
                    else "Download: $percentuale%"

        val builder = NotificationCompat.Builder(
            applicationContext,
            CHANNEL_ID
        )

            .setContentTitle("Download YouTube")
            .setContentText(testo)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (percentuale == null) {
            builder.setProgress(0, 0, true)
        } else {
            builder.setProgress(100, percentuale, false)
        }

        val notification = builder.build()

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC                    
            )
        } else {
            ForegroundInfo(NOTIFICATION_ID, notification)
        }
    }

    private suspend fun aggiornaYoutubeDL(): Boolean = withContext(Dispatchers.IO) {
        try {
            YoutubeDL.getInstance().updateYoutubeDL(
                applicationContext,
                YoutubeDL.UpdateChannel.STABLE
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("DownloadWorker", "Aggiornamento yt-dlp fallito", e)
            false
        }
    }

    companion object {
        const val KEY_URL = "download_url"
        const val KEY_ID_IMPORTAZIONE = "download_id"
        const val KEY_ERRORE = "download_errore"
        const val KEY_PERCENTUALE = "download_percentuale"
        const val KEY_VIDEO_CORRENTE = "download_video_corrente"
        const val KEY_VIDEO_TOTALE = "download_video_totale"
        const val KEY_NUMERO_FILE = "download_numero_file"

        private const val CHANNEL_ID = "download_channel"
        private const val NOTIFICATION_ID = 1002
    }
}
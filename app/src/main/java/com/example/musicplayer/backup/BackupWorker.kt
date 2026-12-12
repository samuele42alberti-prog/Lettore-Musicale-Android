package com.example.musicplayer.backup

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build

import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf

import com.example.musicplayer.R
import com.example.musicplayer.database.MusicDatabase

import kotlinx.coroutines.CancellationException

class BackupWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val uriString = inputData.getString(KEY_URI)
            ?: return Result.failure(
                workDataOf(KEY_ERRORE to "Destinazione backup mancante")
            )

        val uri = Uri.parse(uriString)
        var completato = false

        return try {
            setForeground(creaForegroundInfo(null))

            GestoreBackup.creaBackup(
                applicationContext,
                uri,
                MusicDatabase.getDatabase(applicationContext)
            ) { percentuale ->

                setProgress(
                    workDataOf(KEY_PERCENTUALE to percentuale)
                )

                if(percentuale < 100) {
                    setForeground(creaForegroundInfo(percentuale))
                }
            }

            completato = true
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                workDataOf(KEY_ERRORE to (e.message ?: "Errore durante il backup"))
            )
        } finally {
            if (!completato) {
                runCatching {
                    applicationContext.contentResolver.delete(uri, null, null)
                }
            }
        }
    }

    private fun creaForegroundInfo(percentuale: Int?): ForegroundInfo {
        val notificationManager =
            applicationContext.getSystemService(Context.NOTIFICATION_SERVICE)
                    as NotificationManager

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Backup e ripristino",
                NotificationManager.IMPORTANCE_LOW
            )

            notificationManager.createNotificationChannel(channel)
        }

        val testo = if (percentuale == null) {
            "Preparazione del backup..."
        } else {
            "Creazione del backup: $percentuale%"
        }

        val builder = NotificationCompat.Builder(
            applicationContext,
            CHANNEL_ID
        )

            .setContentTitle("Backup in corso")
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

    companion object {
        const val KEY_URI = "backup_uri"
        const val KEY_ERRORE = "backup_errore"
        const val TAG_URI_PREFIX = "backup_uri:"
        const val KEY_PERCENTUALE = "backup_percentuale"

        private const val CHANNEL_ID = "backup_channel"
        private const val NOTIFICATION_ID = 1001
    }
}
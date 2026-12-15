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

class RipristinoWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {
    
    override suspend fun doWork(): Result {
        val uriString = inputData.getString(KEY_URI)
            ?: return Result.failure(
                workDataOf(KEY_ERRORE to "Origine backup non trovato")
            )

        val uri = Uri.parse(uriString)

        return try {
            setForeground(creaForegroundInfo(null))

            GestoreRipristino.ripristinaBackup(
                applicationContext,
                uri
            ) { percentuale ->

                setProgress(
                    workDataOf(KEY_PERCENTUALE to percentuale)
                )

                if (percentuale < 100) {
                    setForeground(creaForegroundInfo(percentuale))
                }
            }

            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(
                workDataOf(KEY_ERRORE to (e.message ?: "Errore durante il ripristino"))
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
                "Backup e ripristino",
                NotificationManager.IMPORTANCE_LOW
            )

            notificationManager.createNotificationChannel(channel)
        }

        val testo = if (percentuale == null) {
            "Preparazione del ripristino..."
        } else {
            "Effettuando il ripristino: $percentuale%"
        }

        val builder = NotificationCompat.Builder(
            applicationContext,
            CHANNEL_ID
        )

            .setContentTitle("Ripristino in corso")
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
        const val KEY_URI = "ripristino_uri"
        const val KEY_ERRORE = "ripristino_errore"
        const val TAG_URI_PREFIX = "ripristino_uri:"
        const val KEY_PERCENTUALE = "ripristino_percentuale"

        private const val CHANNEL_ID = "backup_channel"
        private const val NOTIFICATION_ID = 1001
    }
}
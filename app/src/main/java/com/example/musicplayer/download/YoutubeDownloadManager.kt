package com.example.musicplayer.download

import java.io.File

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import com.yausername.youtubedl_android.YoutubeDLResponse
import com.yausername.youtubedl_android.YoutubeDLException

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import android.util.Log

class YoutubeDownloadManager {

    suspend fun scaricaAudio(url: String, cartellaOutput: File): YoutubeDLResponse? {
        val richiesta = creaRichiesta(url, cartellaOutput) ?: return null
        return scarica(richiesta)
    }

    fun creaRichiesta(url: String, cartellaOutput: File): YoutubeDLRequest? {
        if(!preparaCartella(cartellaOutput)) return null

        val richiesta = YoutubeDLRequest(url)

        richiesta.addOption("-o", "${cartellaOutput.absolutePath}/%(title)s.%(ext)s")

        richiesta.addOption("-x")
        richiesta.addOption("--audio-format", "mp3")

        return richiesta
    }

    suspend fun scarica(richiesta: YoutubeDLRequest): YoutubeDLResponse? {
        return withContext(Dispatchers.IO) {
            try {
                YoutubeDL.getInstance().execute(richiesta)
            } catch (e: YoutubeDLException) {
                Log.e("YoutubeDownload", "Errore durante il download", e)
                null
            }
        }
    }

    private fun preparaCartella(cartella: File): Boolean {
        if(!cartella.exists()) {
            return cartella.mkdirs()
        }

        return cartella.isDirectory
    }
}
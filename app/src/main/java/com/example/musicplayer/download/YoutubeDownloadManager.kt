package com.example.musicplayer.download

import java.io.File

import android.net.Uri

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class YoutubeDownloadManager {

    private val regexPercentuale = Regex("""\[download\]\s+(\d+(?:\.\d+)?)%""")

    private val regexVideoPlaylist = Regex(
        """Downloading item (\d+) of (\d+)"""
    )

    suspend fun scaricaAudio(
        url: String, 
        cartella: File,
        processId: String,
        playlist: Boolean,
        onProgress: (Float) -> Unit,
        onPlaylistProgress: (Int, Int) -> Unit
    ): Pair<List<File>, File?> = withContext(Dispatchers.IO) {
        cartella.deleteRecursively()

        if (!cartella.mkdirs()) {
            throw IllegalStateException("Impossibile creare la cartella temporanea")
        }

        val prefisso = if (playlist) "%(playlist_index)03d - " else ""

        val urlDownload = if (playlist) {
            val playlistId = Uri.parse(url).getQueryParameter("list")
                ?: throw IllegalStateException("Inserisci il link di una playlist YouTube")

            "https://www.youtube.com/playlist?list=$playlistId"
        } else {
            url
        }

        val richiesta = YoutubeDLRequest(urlDownload).apply {
            addOption("-o", "${cartella.absolutePath}/$prefisso%(title).100s.%(ext)s")
            addOption("-x")
            addOption("--audio-format", "mp3")
            addOption("--audio-quality", "0")
            addOption("--embed-metadata")
            addOption("--restrict-filenames")
            addOption(if (playlist) "--yes-playlist" else "--no-playlist")
            addOption("--write-thumbnail")
            addOption("--convert-thumbnails", "jpg")

            if (playlist) {
                addOption("--ignore-errors")

                addOption("-o", "thumbnail:")

                addOption("-o", "pl_thumbnail:${cartella.absolutePath}/copertina.%(ext)s")
            } else {
                addOption("-o", "thumbnail:${cartella.absolutePath}/copertina.%(ext)s")
            }
        }

        YoutubeDL.getInstance().execute(richiesta, processId) { progress, _, line ->

            val risultato = regexVideoPlaylist.find(line ?: "")

            if (risultato != null) {
                val videoCorrente = risultato.groupValues[1].toInt()
                val totaleVideo = risultato.groupValues[2].toInt()

                onPlaylistProgress(videoCorrente, totaleVideo)
            }

            val percentuale = regexPercentuale
                .find(line ?: "")
                ?.groupValues?.get(1)
                ?.toFloatOrNull()

            val valore = percentuale ?: progress.takeIf { it >= 0f }
            if (valore != null) onProgress(valore)
        }

        val files = cartella.listFiles { file -> file.extension == "mp3"}
            ?.sortedBy { it.name }
            ?: emptyList()

        val copertina = File(cartella, "copertina.jpg")
            .takeIf { it.exists() }

        Pair(files, copertina)
    }

    fun annulla(processId: String) {
        YoutubeDL.getInstance().destroyProcessById(processId)
    }
}
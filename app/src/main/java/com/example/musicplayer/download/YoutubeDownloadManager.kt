package com.example.musicplayer.download

import java.io.File

import android.net.Uri

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.runInterruptible

class YoutubeDownloadManager {

    private val regexPercentuale = Regex("""\[download\]\s+(\d+(?:\.\d+)?)%""")

    private val regexVideoPlaylist = Regex(
        """Downloading item (\d+) of (\d+)"""
    )

    @OptIn(InternalCoroutinesApi::class)
    suspend fun scaricaAudio(
        url: String, 
        cartella: File,
        processId: String,
        onProgress: (Float) -> Unit,
        onPlaylistProgress: (Int, Int) -> Unit
    ): Triple<List<File>, File?, Int?> = withContext(Dispatchers.IO) {

        val playlist = isPlaylist(url)

        val anniTrovati = mutableListOf<Int>()

        if (!cartella.exists() && !cartella.mkdirs()) {
            throw IllegalStateException("Impossibile creare la cartella temporanea")
        }

        if (!cartella.isDirectory) {
            throw IllegalStateException("il percorso temporaneo non è una cartella")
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
            addOption("--print", "after_move:ANNO=%(release_year)s|%(release_date)s|%(upload_date)s")
            addOption("--no-quiet")

            if (playlist) {
                addOption("--ignore-errors")
                addOption("-o", "thumbnail:")
                addOption("-o", "pl_thumbnail:${cartella.absolutePath}/copertina.%(ext)s")
            } else {
                addOption("-o", "thumbnail:${cartella.absolutePath}/copertina.%(ext)s")
            }
        }

        val job = currentCoroutineContext()[Job]!!

        val handle = job.invokeOnCompletion(onCancelling = true) { causa ->
            if (causa is CancellationException) {
                annulla(processId)
            }
        }

        try {
            runInterruptible(Dispatchers.IO) {
                YoutubeDL.getInstance().execute(richiesta, processId) { progress, _, line ->

                    val risultato = regexVideoPlaylist.find(line ?: "")

                    if (risultato != null) {
                        val videoCorrente = risultato.groupValues[1].toInt()
                        val totaleVideo = risultato.groupValues[2].toInt()

                        onPlaylistProgress(videoCorrente, totaleVideo)
                    }

                    if (line != null && line.trim().startsWith("ANNO=")) {
                        val anno = line.trim().removePrefix("ANNO=")
                            .split("|")
                            .firstNotNullOfOrNull { campo ->
                                Regex("""^(\d{4})""").find(campo)?.groupValues?.get(1)?.toIntOrNull()
                            }
                        if (anno != null) anniTrovati.add(anno)
                    }

                    val percentuale = regexPercentuale
                        .find(line ?: "")
                        ?.groupValues?.get(1)
                        ?.toFloatOrNull()

                    val valore = percentuale ?: progress.takeIf { it >= 0f }
                    if (valore != null) onProgress(valore)
                }
            }
        } finally {
            handle.dispose()
        }

        val files = cartella.listFiles { file -> file.extension == "mp3"}
            ?.sortedBy { it.name }
            ?: emptyList()

        val copertina = File(cartella, "copertina.jpg")
            .takeIf { it.exists() }

        val annoAlbum = anniTrovati
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key

        Triple(files, copertina, annoAlbum)
    }

    fun annulla(processId: String) {
        YoutubeDL.getInstance().destroyProcessById(processId)
    }

    fun isPlaylist(url: String): Boolean {
        val uri = Uri.parse(url)
        return uri.getQueryParameter("list") != null &&
                uri.getQueryParameter("v") == null
    }
}
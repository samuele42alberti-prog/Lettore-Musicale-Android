package com.example.musicplayer.UI

import android.app.Application
import android.net.Uri
import android.content.Intent
import android.os.Process
import android.util.Log

import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateListOf

import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import androidx.work.WorkInfo

import androidx.compose.foundation.lazy.LazyListState

import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.Observer
import androidx.lifecycle.LiveData

import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.common.MediaItem

import androidx.documentfile.provider.DocumentFile

import com.example.musicplayer.database.MusicDatabase
import com.example.musicplayer.repository.MusicRepository
import com.example.musicplayer.model.*
import com.example.musicplayer.download.YoutubeDownloadManager
import com.example.musicplayer.download.DownloadWorker
import com.example.musicplayer.backup.*

import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.isActive

import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

import java.io.File

import java.util.UUID

import com.yausername.youtubedl_android.YoutubeDL

enum class SchermataPrincipale {
    LIBRERIA,
    RICERCA,
    CRONOLOGIA,
    IMPORTAZIONE,
    LISTA_ARTISTI
}

enum class SchermataSecondaria {
    ALBUM,
    ARTISTA,
    PLAYER,
    CODA,
    DOWNLOAD
}

data class ElementoCoda(val uid: Long, val canzone: Canzone)

class MusicPlayerViewModel(application: Application): AndroidViewModel(application) {

    private val playerConnection = PlayerConnection(application)
    private var mediaController: MediaController? = null

    private lateinit var repository: MusicRepository

    private var playerController: PlayerController? = null

    private var ricercaGlobaleJob: Job? = null
    private var ricercaArtistaJob: Job? = null

    private var osservaAlbumJob: Job? = null
    private var osservaArtistiJob: Job? = null

    private var backupJob: Job? = null

    private val mutexSalvataggio = Mutex()

    private val downloadManager = YoutubeDownloadManager()

    private val ripristinoVerificato = CompletableDeferred<Unit>()

    private val observerDownload = mutableMapOf<
        UUID,
        Pair<LiveData<WorkInfo>, Observer<WorkInfo>>
    >()

    //BACKUP E RIPRISTINO
    var uriBackup = mutableStateOf<Uri?>(null)

    var backupInCorso = mutableStateOf(false)
        private set

    var ripristinoInCorso = mutableStateOf(false)
        private set

    var erroreBackupRipristino = mutableStateOf<String?>(null)
        private set

    var percentualeBackup = mutableStateOf<Int?>(null)
        private set

    var percentualeRipristino = mutableStateOf<Int?>(null)
        private set

    //DOWNLOAD
    var downloadInCorso = mutableStateOf(false)
        private set

    var downloadPlaylist = mutableStateOf(false)
        private set

    var erroreDownload = mutableStateOf<String?>(null)
        private set

    var percentualeDownload = mutableStateOf(0)

    private val idDownload = "download_youtube"
    private var downloadAnnullato = false

    val videoPlaylistCorrente = mutableStateOf(0)
    val totaleVideoPlaylist = mutableStateOf(0)

    //SLIDER
    var trascinandoSlider = mutableStateOf(false)
    var posizioneAttuale = mutableStateOf(0L)

    //CANZONE ATTUALE
    var canzoneSelezionata = mutableStateOf<Canzone?>(null)
    var albumSelezionato = mutableStateOf<Album?>(null)
    var artistiCanzoneAttuale = mutableStateOf<List<Artista>>(emptyList())
    
    //ALBUM
    var album = mutableStateOf<List<Album>>(emptyList())
    var canzoniAlbum = mutableStateOf<List<Canzone>>(emptyList())
    var artistiCanzoniAlbum = mutableStateOf<MutableMap<Canzone, List<Artista>>>(mutableMapOf())
    var ordinaAlbumPerNome = mutableStateOf(false)
    var posizioneListaAlbum = mutableStateOf(0)
    var offsetListaAlbum = mutableStateOf(0)

    //SCHERMATA ALBUM
    var albumCliccato = mutableStateOf<Album?>(null)
    var artistiAlbumCliccato = mutableStateOf<List<Artista>>(emptyList())

    //SCHERMATA ARTISTA
    var artistaCliccato = mutableStateOf<Artista?>(null)
    var albumPiuRecente = mutableStateOf<Album?>(null)
    var albumArtista = mutableStateOf<List<Album>>(emptyList())

    //ARTISTI
    var artisti = mutableStateOf<List<Artista>>(emptyList())
    var artistiAlbums = mutableStateOf<Map<Long, List<Artista>>>(mapOf())
    val lazyListStateListaArtisti = LazyListState()

    //IMPORTAZIONE ALBUM
    var idImportazione = UUID.randomUUID().toString()

    val fileOriginali = mutableStateOf<List<DocumentFile?>>(emptyList())
    val cartellaOriginale = mutableStateOf<DocumentFile?>(null)
    var eliminaOrigine = mutableStateOf(false)

    val fileImportati = mutableStateOf<List<File>>(emptyList())
    var importazioneInCorso = mutableStateOf(false)
    var listaMetadati = mutableStateOf<List<MetadatiCanzone>>(emptyList())
    var copertinaOriginaleImportata = mutableStateOf<Uri?>(null)
    var copertinaCopiaImportata = mutableStateOf<Uri?>(null)
    var albumProposto = mutableStateOf("")
    val tipoAlbum = mutableStateOf(TipoAlbum.ALBUM)
    var artistiSelezionati = mutableStateOf<List<Artista>>(emptyList())
    var artistiTrovati = mutableStateOf<List<Artista>>(emptyList())
    var ricercaArtista = mutableStateOf("")
    var generi = mutableStateOf<List<Genere>>(emptyList())
    var generiSelezionati = mutableStateOf<List<Genere>>(emptyList())
    var annoUscita = mutableStateOf<String>("")
    var titoloCanzoneImportata = mutableStateOf("")
    var nuovoGenere = mutableStateOf("")
    var erroreImportazione = mutableStateOf<String?>(null)
    val caricamentoImportazione = mutableStateOf(false)

    //STATO
    var riproducendo = mutableStateOf(false)

    //SCHERMATE UI
    val stackSchermate = mutableStateListOf<SchermataSecondaria>()
    var schermataPrincipale = mutableStateOf(SchermataPrincipale.LIBRERIA)
    val albumAperti = mutableStateListOf<Album>()
    val artistiAperti = mutableStateListOf<Artista>()

    //RICERCA GLOBALE
    var testoRicercaGlobale = mutableStateOf("")
    var albumRicerca = mutableStateOf<List<Album>>(emptyList())
    var canzoniRicerca = mutableStateOf<List<Canzone>>(emptyList())
    var artistiCanzoniRicerca = mutableStateOf<MutableMap<Canzone, List<Artista>>>(mutableMapOf())
    val lazyListStateRicerca = LazyListState()

    //ASCOLTI RECENTI
    val ascoltiRecentiMap = LinkedHashMap<String, MutableList<Canzone>>()
    val artistiCanzoniCronologia = mutableStateOf<MutableMap<Canzone, List<Artista>>>(mutableMapOf())

    //MODIFICA ALBUM
    var albumInModifica = mutableStateOf(false)
    var titoloModificato = mutableStateOf("")
    var annoModificato = mutableStateOf("")
    var erroreModificaAlbum = mutableStateOf<String?>(null)

    //MODIFICA ARTISTA
    var artistaInModifica = mutableStateOf(false)
    var nomeModificato = mutableStateOf("")
    var erroreModificaArtista = mutableStateOf<String?>(null)

    //AZIONI CANZONE
    var canzonePremuta = mutableStateOf<Canzone?>(null)
    var mostraAzioniCanzone = mutableStateOf(false)

    //CODA
    var canzoniInCoda = mutableStateOf<List<ElementoCoda>>(emptyList())
    var canzoniInCodaPrioritaria = mutableListOf<ElementoCoda>()
    var artistiCanzoniCoda = mutableStateOf<MutableMap<Canzone, List<Artista>>>(mutableMapOf())
    var indiceCorrente = mutableStateOf(0)
    private var prossimoUid = 0L
    private fun nuovoElemento(c: Canzone) = ElementoCoda(prossimoUid++, c)
    
    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(
            mediaItem: MediaItem?,
            reason: Int
        ) {
            posizioneAttuale.value = playerController?.posizioneAttuale() ?: 0L

            val nuovaCanzone = sincronizzaCanzoneCorrente()

            salvaStatoPlayer()

            val cambioReale = reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO ||
                              reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK ||
                              reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT

            if(nuovaCanzone != null && cambioReale) {
                aggiungiAdAscoltiRecenti(nuovaCanzone)

                val corrente = canzoniInCoda.value.getOrNull(indiceCorrente.value)
                if(corrente != null && canzoniInCodaPrioritaria.isNotEmpty()) {
                    if(canzoniInCodaPrioritaria.firstOrNull()?.uid == corrente.uid) {
                        canzoniInCodaPrioritaria.removeAt(0)
                    } else {
                        canzoniInCodaPrioritaria.clear()
                    }
                    salvaCodaInBackground()
                }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            riproducendo.value = isPlaying
        }
    }

    init {
        verificaBackupInCorso()

        viewModelScope.launch {
            try {
                verificaRipristinoInCorso()

                inizializzaRepository()

                recuperaImportazioneTemporanea()
                pulisciFileOrfani()

                osservaAlbum()
                caricaAscolti()
                osservaArtisti()
                caricaGeneri()
            } finally {
                ripristinoVerificato.complete(Unit)
            }
        }

        playerConnection.controllerFuture.addListener({
            mediaController = playerConnection.controllerFuture.get()
            mediaController?.addListener(playerListener)

            riproducendo.value = mediaController?.isPlaying == true

            playerController = PlayerController(mediaController!!, application)

            viewModelScope.launch {
                ripristinoVerificato.await()

                val numeroElementiCoda = playerController?.numeroElementiCoda()

                if((numeroElementiCoda ?: 0) > 0) {
                    sincronizzaCoda()
                } else {
                    caricaStatoPlayer()
                    caricaCoda()
                    ripristinaCoda()
                }
            }

        }, Runnable::run)
    }

    override fun onCleared() {
        mediaController?.removeListener(playerListener)
        mediaController?.release()

        observerDownload.values.forEach { (liveData, observer) ->
            liveData.removeObserver(observer)
        }

        observerDownload.clear()

        super.onCleared()
    }

    private fun inizializzaRepository() {
        val database = MusicDatabase.getDatabase(getApplication())

        repository = MusicRepository(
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
    }

    suspend fun pulisciFileOrfani() = withContext(Dispatchers.IO) {
        BloccoBackup.mutex.withLock {
            val context = getApplication<Application>()

            val usati = repository.tuttiIPercorsiFile().toHashSet()

            val cartella = File(context.filesDir, "musica")
            cartella.listFiles()?.forEach { file ->
                if ("musica/${file.name}" !in usati) file.delete()
            }

            val cartellaImportazioni = File(context.filesDir, "importazioni")
            val cartelle = cartellaImportazioni.listFiles() ?: emptyArray()

            cartelle.forEach { file ->
                if (file.name != idImportazione) {
                    file.deleteRecursively()
                }
            }
        }
    }

    suspend fun recuperaImportazioneTemporanea() {
        val importazione = repository.recuperaImportazioneTemporanea() ?: return

        if (importazione.inCorso && importazione.idWorker != null) {
            idImportazione = importazione.id
            downloadInCorso.value = true
            downloadPlaylist.value = importazione.playlist

            osservaDownload(UUID.fromString(importazione.idWorker))
            return
        }

        val context = getApplication<Application>()
        
        idImportazione = importazione.id

        val cartella = File(
            context.filesDir,
            "importazioni/$idImportazione"
        )

        fileImportati.value = cartella.listFiles()
            ?.filter { it.isFile }
            ?: emptyList()

        listaMetadati.value = importazione.metadatiCanzoni

        if (importazione.tipoAlbum == TipoAlbum.ALBUM && listaMetadati.value.size > 1) {
            impostaMetadatiCartella(
                metadati = listaMetadati.value,
                uriCartella = null,
                copertina = null
            )
        } else if (listaMetadati.value.isNotEmpty()) {
            impostaMetadatiFile(listaMetadati.value[0])
        }

        copertinaCopiaImportata.value = importazione.percorsoCopertina?.let {
            Uri.parse(it)
        }

        copertinaOriginaleImportata.value = 
            copertinaCopiaImportata.value?.let {
                Uri.fromFile(File(context.filesDir, it.toString()))
            }

        erroreDownload.value = importazione.errore

        importazioneInCorso.value = true
        downloadInCorso.value = false
        schermataPrincipale.value = SchermataPrincipale.IMPORTAZIONE
    }

    suspend fun salvaImportazioneTemporanea(
        id: String,
        origine: String, 
        url: String?,
        idWorker: String? = null
    ) {
        val artistiId = artistiSelezionati.value.map { it.id }

        val importazione = ImportazioneTemporanea(
            id = id,
            idWorker = idWorker,
            origine = origine,
            url = url,
            playlist = downloadPlaylist.value,
            inCorso = downloadInCorso.value,
            errore = erroreDownload.value,
            metadatiCanzoni = listaMetadati.value,
            tipoAlbum = tipoAlbum.value,
            percorsoCopertina = copertinaCopiaImportata.value?.toString()
        )

        repository.salvaImportazioneTemporanea(importazione)
    }

    suspend fun eliminaImportazioneTemporanea() {
        repository.eliminaImportazioneTemporanea()
    }

    private suspend fun osservaProgressoBackup(
        workManager: WorkManager,
        idLavoro: UUID
    ): WorkInfo? {
        return workManager
            .getWorkInfoByIdFlow(idLavoro)
            .first { info ->

                if (info != null) {
                    val percentuale = info.progress.getInt(
                        BackupWorker.KEY_PERCENTUALE,
                        -1
                    )

                    percentualeBackup.value = if (percentuale >= 0) percentuale else null
                }

                info?.state?.isFinished == true
            }
    }

    fun creaBackup(destinazione: Uri) {
        if(backupInCorso.value || ripristinoInCorso.value || downloadInCorso.value) return

        percentualeBackup.value = null
        
        val workManager = WorkManager.getInstance(getApplication())
        val nomeLavoro = "backup_musicale"

        val tagUri = BackupWorker.TAG_URI_PREFIX +
                Uri.encode(destinazione.toString())

        val richiesta = OneTimeWorkRequestBuilder<BackupWorker>()
            .setInputData(
                workDataOf(
                    BackupWorker.KEY_URI to destinazione.toString()
                )
            )
            .addTag(tagUri)
            .build()

        backupInCorso.value = true
        uriBackup.value = destinazione
        erroreBackupRipristino.value = null
        mediaController?.pause()

        viewModelScope.launch {
            try {
                svuotaPlayer()
                mediaController?.clearMediaItems()
                
                withContext(Dispatchers.IO) {
                    workManager.enqueueUniqueWork(
                        nomeLavoro,
                        ExistingWorkPolicy.KEEP,
                        richiesta
                    ).result.get()
                }

                val lavoriAggiornati = withContext(Dispatchers.IO) {
                    workManager.getWorkInfosForUniqueWork(nomeLavoro).get()
                }

                val lavoroEffettivo = lavoriAggiornati.firstOrNull {
                    it.id == richiesta.id
                } ?: lavoriAggiornati.firstOrNull {
                    !it.state.isFinished
                } ?: lavoriAggiornati.lastOrNull()
                    ?: throw IllegalStateException("Nessun lavoro di backup trovato")

                val idLavoro = lavoroEffettivo.id

                if (idLavoro != richiesta.id) {
                    getApplication<Application>()
                        .contentResolver.delete(destinazione, null, null)

                    uriBackup.value = lavoroEffettivo.tags
                        .firstOrNull {
                            it.startsWith(BackupWorker.TAG_URI_PREFIX)
                        }
                        ?.removePrefix(BackupWorker.TAG_URI_PREFIX)
                        ?.let { Uri.decode(it) }
                        ?.let { Uri.parse(it) }
                }

                val info = osservaProgressoBackup(
                    workManager,
                    idLavoro
                )

                backupInCorso.value = false
                uriBackup.value = null

                when (info?.state) {
                    WorkInfo.State.FAILED -> {
                        percentualeBackup.value = null
                        erroreBackupRipristino.value =
                            info.outputData.getString(BackupWorker.KEY_ERRORE)
                                ?: "Errore durante il backup"
                    }

                    WorkInfo.State.SUCCEEDED -> {
                        percentualeBackup.value = 100
                        erroreBackupRipristino.value = null
                    }

                    WorkInfo.State.CANCELLED -> {
                        percentualeBackup.value = null
                    }

                    else -> Unit
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                backupInCorso.value = false
                uriBackup.value = null
                percentualeBackup.value = null
                erroreBackupRipristino.value = 
                    e.message ?: "Errore durante l'avvio del backup"

                getApplication<Application>()
                    .contentResolver.delete(destinazione, null, null)
            }
        }
    }

    fun annullaBackup() {
        if (!backupInCorso.value) return

        WorkManager.getInstance(getApplication())
            .cancelUniqueWork("backup_musicale")
    }

    private fun verificaBackupInCorso() {
        val workManager = WorkManager.getInstance(getApplication())

        viewModelScope.launch {
            try {
                val lavori = withContext(Dispatchers.IO) {
                    workManager.getWorkInfosForUniqueWork("backup_musicale").get()
                }

                val lavoroAttivo = lavori.firstOrNull {
                    !it.state.isFinished
                } ?: return@launch

                backupInCorso.value = true
                percentualeBackup.value = null
                cambiaSchermata(SchermataPrincipale.IMPORTAZIONE)

                uriBackup.value = lavoroAttivo.tags
                    .firstOrNull {
                        it.startsWith(BackupWorker.TAG_URI_PREFIX)
                    }
                    ?.removePrefix(BackupWorker.TAG_URI_PREFIX)
                    ?.let { Uri.decode(it) }
                    ?.let { Uri.parse(it) }

                val info = osservaProgressoBackup(
                    workManager,
                    lavoroAttivo.id
                )

                backupInCorso.value = false
                uriBackup.value = null

                when (info?.state) {
                    WorkInfo.State.SUCCEEDED -> {
                        percentualeBackup.value = 100
                        erroreBackupRipristino.value = null
                    }

                    WorkInfo.State.FAILED -> {
                        percentualeBackup.value = null
                        erroreBackupRipristino.value = 
                            info.outputData.getString(BackupWorker.KEY_ERRORE)
                                ?: "Errore durante il backup"
                    }

                    WorkInfo.State.CANCELLED -> {
                        percentualeBackup.value = null
                    }

                    else -> Unit
                }

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                backupInCorso.value = false
                uriBackup.value = null
                percentualeBackup.value = null
                erroreBackupRipristino.value =
                    e.message ?: "Errore nel recupero dello stato del backup"
            }
        }
    }

    private suspend fun osservaProgressoRipristino(
        workManager: WorkManager,
        idLavoro: UUID
    ): WorkInfo? {
        return workManager
            .getWorkInfoByIdFlow(idLavoro)
            .first { info ->

                if (info != null) {
                    val percentuale = info.progress.getInt(
                        RipristinoWorker.KEY_PERCENTUALE,
                        -1
                    )

                    percentualeRipristino.value = if (percentuale >= 0) percentuale else null
                }

                info?.state?.isFinished == true
            }
    }

    fun ripristinoBackup(origine: Uri) {
        if(ripristinoInCorso.value || backupInCorso.value || downloadInCorso.value) return

        percentualeRipristino.value = null
        
        val workManager = WorkManager.getInstance(getApplication())
        val nomeLavoro = "ripristino_musicale"

        val tagUri = RipristinoWorker.TAG_URI_PREFIX +
                Uri.encode(origine.toString())

        val richiesta = OneTimeWorkRequestBuilder<RipristinoWorker>()
            .setInputData(
                workDataOf(
                    RipristinoWorker.KEY_URI to origine.toString()
                )
            )
            .addTag(tagUri)
            .build()

        ripristinoInCorso.value = true
        erroreBackupRipristino.value = null

        var riavvia = false

        viewModelScope.launch {
            try {
                sospendiOsservatori()
                mediaController?.pause()
                svuotaPlayer()
                mediaController?.clearMediaItems()
                
                withContext(Dispatchers.IO) {
                    workManager.enqueueUniqueWork(
                        nomeLavoro,
                        ExistingWorkPolicy.KEEP,
                        richiesta
                    ).result.get()
                }

                val lavoroRichiesto = withContext(Dispatchers.IO) {
                    workManager.getWorkInfoById(richiesta.id).get()
                }

                val lavoroEffettivo = lavoroRichiesto
                    ?: withContext(Dispatchers.IO) {
                        workManager.getWorkInfosForUniqueWork(nomeLavoro)
                            .get()
                            .firstOrNull { !it.state.isFinished }
                    }
                    ?: throw IllegalStateException("Nessun ripristino trovato")

                val info = osservaProgressoRipristino(
                    workManager,
                    lavoroEffettivo.id
                )

                when (info?.state) {
                    WorkInfo.State.FAILED -> {
                        percentualeRipristino.value = null
                        erroreBackupRipristino.value =
                            info.outputData.getString(RipristinoWorker.KEY_ERRORE)
                                ?: "Errore durante il ripristino"
                    }

                    WorkInfo.State.SUCCEEDED -> {
                        percentualeRipristino.value = 100
                        erroreBackupRipristino.value = null

                        riavvia = true
                    }

                    WorkInfo.State.CANCELLED -> {
                        percentualeRipristino.value = null
                    }

                    else -> Unit
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                percentualeRipristino.value = null
                erroreBackupRipristino.value = 
                    e.message ?: "Errore durante l'avvio del ripristino"
            } finally {

                if (riavvia) {
                    riavviaApp()
                } else if (isActive) {
                    inizializzaRepository()
                    riavviaOsservatori()
                    caricaGeneri()
                    caricaAscolti()
                }

                ripristinoInCorso.value = false
            }
        }
    }

    fun annullaRipristino() {
        if (!ripristinoInCorso.value) return

        WorkManager.getInstance(getApplication())
            .cancelUniqueWork("ripristino_musicale")
    }

    private suspend fun verificaRipristinoInCorso() {
        val workManager = WorkManager.getInstance(getApplication())

        var riavvia = false

            try {
                val lavori = withContext(Dispatchers.IO) {
                    workManager.getWorkInfosForUniqueWork("ripristino_musicale").get()
                }

                val lavoroAttivo = lavori.firstOrNull {
                    !it.state.isFinished
                } ?: return

                ripristinoInCorso.value = true
                cambiaSchermata(SchermataPrincipale.IMPORTAZIONE)

                sospendiOsservatori()

                val info = osservaProgressoRipristino(
                    workManager,
                    lavoroAttivo.id
                )

                when (info?.state) {
                    WorkInfo.State.SUCCEEDED -> {
                        percentualeRipristino.value = 100
                        erroreBackupRipristino.value = null

                        riavvia = true
                    }

                    WorkInfo.State.FAILED -> {
                        percentualeRipristino.value = null
                        erroreBackupRipristino.value = 
                            info.outputData.getString(RipristinoWorker.KEY_ERRORE)
                                ?: "Errore durante il ripristino"
                    }

                    WorkInfo.State.CANCELLED -> {
                        percentualeRipristino.value = null
                    }

                    else -> Unit
                }

            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                percentualeRipristino.value = null
                erroreBackupRipristino.value =
                    e.message ?: "Errore nel recupero dello stato del ripristino"
            } finally {
                if(riavvia) {
                    riavviaApp()
                }

                ripristinoInCorso.value = false
            }
    }

    private fun riavviaApp() {
        val app = getApplication<Application>()
        val intent = app.packageManager
            .getLaunchIntentForPackage(app.packageName)!!
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        app.startActivity(intent)
        Process.killProcess(Process.myPid())
    }

    private suspend fun svuotaPlayer() {
        canzoneSelezionata.value = null
        indiceCorrente.value = 0
        posizioneAttuale.value = 0L
        canzoniInCoda.value = emptyList()
        canzoniInCodaPrioritaria.clear()

        repository.salvaStatoPlayer(
            canzoneSelezionata.value?.id,
            indiceCorrente.value,
            posizioneAttuale.value
        )
        salvaCoda()
    }

    fun scaricaAudio(url: String) {
        if(downloadInCorso.value || backupInCorso.value ||
            ripristinoInCorso.value || importazioneInCorso.value) return

        stackSchermate.remove(SchermataSecondaria.DOWNLOAD)

        viewModelScope.launch {
            val app = getApplication<Application>()

            downloadAnnullato = false
            downloadInCorso.value = true
            percentualeDownload.value = 0
            videoPlaylistCorrente.value = 0
            totaleVideoPlaylist.value = 0
            erroreDownload.value = null

            downloadPlaylist.value = downloadManager.isPlaylist(url)
            idImportazione = UUID.randomUUID().toString()

            try {
                val cartella = File(app.filesDir, "importazioni/$idImportazione")

                if(!cartella.mkdirs() && !cartella.isDirectory) {
                    throw IllegalStateException("Impossibile creare la cartella temporanea")
                }

                val richiesta = OneTimeWorkRequestBuilder<DownloadWorker>()
                    .setInputData(
                        workDataOf(
                            DownloadWorker.KEY_URL to url,
                            DownloadWorker.KEY_ID_IMPORTAZIONE to idImportazione
                        )
                    )
                    .build()

                if (downloadPlaylist.value) {
                    tipoAlbum.value = TipoAlbum.ALBUM
                } else {
                    tipoAlbum.value = TipoAlbum.SINGOLO
                }

                salvaImportazioneTemporanea(idImportazione, "YouTube", url, richiesta.id.toString())

                WorkManager.getInstance(app).enqueueUniqueWork(
                    "download_$idImportazione",
                    ExistingWorkPolicy.KEEP,
                    richiesta
                )

                osservaDownload(richiesta.id)
            } catch (e: Exception) {
                downloadInCorso.value = false
                erroreDownload.value = e.message ?: "Impossibile avviare il download"
            }
        }
    }

    private fun osservaDownload(id: UUID) {
        if (observerDownload.containsKey(id)) return

        val workManager = WorkManager.getInstance(getApplication<Application>())

        val workLiveData = workManager.getWorkInfoByIdLiveData(id)

        val observer = object : Observer<WorkInfo> {
            override fun onChanged(info: WorkInfo) {

                percentualeDownload.value = 
                    info.progress.getInt(DownloadWorker.KEY_PERCENTUALE, 0)

                videoPlaylistCorrente.value =
                    info.progress.getInt(DownloadWorker.KEY_VIDEO_CORRENTE, 0)

                totaleVideoPlaylist.value =
                    info.progress.getInt(DownloadWorker.KEY_VIDEO_TOTALE, 0)

                when (info.state) {
                    WorkInfo.State.SUCCEEDED -> {
                        observerDownload.remove(id)
                        workLiveData.removeObserver(this)

                        downloadInCorso.value = false
                        downloadPlaylist.value = false
                        percentualeDownload.value = 100

                        viewModelScope.launch {
                            recuperaImportazioneTemporanea()
                        }
                    }

                    WorkInfo.State.FAILED -> {
                        observerDownload.remove(id)
                        workLiveData.removeObserver(this)

                        val context = getApplication<Application>()

                        val cartella = File(context.filesDir, "importazioni/$idImportazione")
                        cartella.deleteRecursively()
                        
                        downloadInCorso.value = false
                        downloadPlaylist.value = false

                        erroreDownload.value =
                            info.outputData.getString(DownloadWorker.KEY_ERRORE)
                                ?: "Download non riuscito"

                        viewModelScope.launch {
                            eliminaImportazioneTemporanea()
                        }
                    }

                    WorkInfo.State.CANCELLED -> {
                        observerDownload.remove(id)
                        workLiveData.removeObserver(this)

                        val context = getApplication<Application>()

                        val cartella = File(context.filesDir, "importazioni/$idImportazione")

                        cartella.deleteRecursively()

                        viewModelScope.launch {
                            eliminaImportazioneTemporanea()
                        }

                        downloadInCorso.value = false
                        downloadPlaylist.value = false
                    }

                    else -> Unit
                }
            }
        }

        observerDownload[id] = workLiveData to observer

        workLiveData.observeForever(observer)
    }

    fun annullaDownload() {
        downloadAnnullato = true
        
        WorkManager.getInstance(getApplication<Application>())
            .cancelUniqueWork("download_$idImportazione")
    }

    suspend fun caricaStatoPlayer() {
        val stato = repository.leggiStatoPlayer() ?: return
        val canzoneCorrente = stato.canzoneId?.let { repository.cercaCanzonePerId(it) }

        canzoneSelezionata.value = canzoneCorrente
        indiceCorrente.value = stato.indiceCorrente
        posizioneAttuale.value = stato.posizione
    }

    fun salvaStatoPlayer() {
        viewModelScope.launch {
            repository.salvaStatoPlayer(
                canzoneSelezionata.value?.id,
                indiceCorrente.value,
                posizioneAttuale.value
            )
        }
    }

    suspend fun caricaCoda() {
        canzoniInCoda.value = emptyList()
        val nuovaCoda = canzoniInCoda.value.toMutableList()
        canzoniInCodaPrioritaria.clear()

        val coda = repository.leggiCodaSalvata()
        val codaPrioritaria = repository.leggiCodaPrioritaria()

        coda.forEachIndexed { indice, elemento ->
            val canzone = repository.cercaCanzonePerId(elemento.canzoneId)

            if(canzone != null) {
                val el = nuovoElemento(canzone)
                nuovaCoda.add(el)

                if(codaPrioritaria
                    .any { it.posizione == indice && it.canzoneId == canzone.id } &&
                    indice > indiceCorrente.value
                ) {
                    canzoniInCodaPrioritaria.add(el)
                }
            }
        }

        canzoniInCoda.value = nuovaCoda
    }

    fun salvaCodaInBackground() {
        viewModelScope.launch {
            salvaCoda()
        }
    }

    suspend fun salvaCoda() = mutexSalvataggio.withLock {
        val coda = canzoniInCoda.value.map { it.canzone }
        repository.salvaCoda(coda)

        val uidPrioritarie = canzoniInCodaPrioritaria.map { it.uid }.toSet()
        val codaPrioritariaMap = mutableMapOf<Int, Canzone>()

        canzoniInCoda.value.forEachIndexed{ indice, elemento ->
            if(elemento.uid in uidPrioritarie) {
                codaPrioritariaMap[indice] = elemento.canzone
            }
        }

        repository.salvaCodaPrioritaria(codaPrioritariaMap)
    }

    fun canzonePremuta(canzone: Canzone) {
        canzonePremuta.value = canzone
        mostraAzioniCanzone.value = true
    }

    fun pulisciCanzonePremuta() {
        canzonePremuta.value = null
        mostraAzioniCanzone.value = false
    }

    fun onModificaAlbum() {
        if(albumInModifica.value) {
            erroreModificaAlbum.value = null

            if(titoloModificato.value.isBlank()) {
                erroreModificaAlbum.value = "Inserisci un titolo per l'album/singolo"
                return
            }

            if(annoModificato.value.isBlank()) {
                erroreModificaAlbum.value = "Inserisci l'anno di uscita"
                return
            } 

            if(artistiSelezionati.value.isEmpty()) {
                erroreModificaAlbum.value = "Inserisci almeno un artista"
                return
            } 

            val artistiId = artistiSelezionati.value.map { it.id }

            val titolo = titoloModificato.value.trim()

            viewModelScope.launch {
                if(repository.controllaEsistenzaAlbum(
                    titolo, 
                    artistiId, 
                    albumCliccato.value!!.tipoAlbum,
                    albumCliccato.value!!.id
                )) {
                    erroreModificaAlbum.value = "Questo album/singolo è già presente nella libreria"
                    return@launch
                }

                modificaCampiAlbum(titolo, annoModificato.value)

                annullaModificaAlbum()
            }
        } else {
            titoloModificato.value = albumCliccato.value?.titolo ?: ""
            annoModificato.value = albumCliccato.value?.anno?.toString() ?: ""
            artistiSelezionati.value = artistiAlbumCliccato.value
            albumInModifica.value = true
        }
    }

    fun annullaModificaAlbum() {
        albumInModifica.value = false
        artistiTrovati.value = emptyList()
        artistiSelezionati.value = emptyList()
        ricercaArtista.value = ""
        erroreModificaAlbum.value = null
    }

    suspend fun modificaCampiAlbum(nuovoTitolo: String, nuovoAnno: String) {
        val albumCorrente = albumCliccato.value ?: return

        val anno = nuovoAnno.toIntOrNull() ?: return

        repository.modificaCampiAlbum(
            nuovoTitolo, 
            artistiSelezionati.value, 
            anno, 
            canzoniAlbum.value,
            albumCorrente.id
        )

        val albumModificato = albumCorrente.copy(
            titolo = nuovoTitolo,
            anno = anno
        )

        caricaCanzoniAlbum(albumModificato)
        caricaArtistiAlbum(album.value)

        val indice = albumAperti.lastIndex
        albumAperti[indice] = albumModificato

        val canzone = canzoniAlbum.value.find {
            it.id == canzoneSelezionata.value?.id
        }

        if(canzone != null) {
            aggiornaDatiCanzone(canzone)
        }
    }

    suspend fun eliminaAlbum(album: Album): Boolean {

        val annullaRiproduzione = canzoneSelezionata.value?.albumId == album.id

        val listaFile = mutableListOf<File>()
        val context = getApplication<Application>()

        if (album.percorsoCopertina != null) {
            val fileCopertina = File(context.filesDir, album.percorsoCopertina)
            listaFile.add(fileCopertina)
        }

        val pair = repository.eliminaAlbumCompleto(album.id)

        val eliminato = pair.first
        val listaPercorsi = pair.second

        listaFile.addAll(listaPercorsi.map { File(context.filesDir, it) })
        
        if(eliminato) {
            listaFile.forEach { file ->
                file.delete()
            }

            caricaAscolti()
            
            if(annullaRiproduzione) {
                annullaCanzoneRiprodotta()
            }

            val coda = canzoniInCoda.value

            canzoniInCoda.value = coda.filter { it.canzone.albumId != album.id }
            canzoniInCodaPrioritaria = canzoniInCodaPrioritaria
                .filter { it.canzone.albumId != album.id }
                .toMutableList()

            for (i in coda.indices.reversed()) {
                if(coda[i].canzone.albumId == album.id) {
                    playerController?.cancellaCanzoneDaCoda(i)
                }
            }

            salvaCodaInBackground()
            sincronizzaCanzoneCorrente()
        }

        return eliminato
    }

    fun onModificaArtista() {
        if(artistaInModifica.value) {
            erroreModificaArtista.value = null

            if(nomeModificato.value.isBlank()) {
                erroreModificaArtista.value = "Inserisci un nome per l'artista"
                return
            }

            viewModelScope.launch {
                val nome = nomeModificato.value.trim()
                val artista = repository.cercaArtistaPerNomeEsterna(nome)

                if(artista != null && artista.id != artistaCliccato.value?.id) {
                    erroreModificaArtista.value = "Questo artista è già presente nel database"
                    return@launch
                }

                modificaCampiArtista(nome)

                annullaModificaArtista()
            }
        } else {
            nomeModificato.value = artistaCliccato.value?.nome ?: ""
            artistaInModifica.value = true
        }
    }

    fun annullaModificaArtista() {
        artistaInModifica.value = false
        erroreModificaArtista.value = null
    }

    suspend fun modificaCampiArtista(nuovoNome: String) {
        val artistaCorrente = artistaCliccato.value ?: return

        repository.modificaCampiArtista(
            nuovoNome,
            artistaCorrente.id
        )

        val artistaModificato = artistaCorrente.copy(
            nome = nuovoNome
        )

        caricaArtistaEAlbum(artistaModificato)
        caricaArtistiAlbum(album.value)

        val indice = artistiAperti.lastIndex
        artistiAperti[indice] = artistaModificato

        var canzone: Canzone?
        canzone = null

        val artistiCanzoneSelezionata = trovaArtistiCanzone(canzoneSelezionata.value!!.id)

        if(artistiCanzoneSelezionata?.contains(artistaModificato) == true)
        {
            canzone = canzoneSelezionata.value
        }

        if(canzone != null) {
            aggiornaDatiCanzone(canzone)
        }
    }

    fun eliminaArtista(): Boolean {
        val id = artistaCliccato.value?.id ?: return false

        if(albumArtista.value.size > 0) return false

        viewModelScope.launch {
            repository.eliminaArtista(id)
        }
        return true
    }

    suspend fun apriArtista(artista: Artista) {
        caricaArtistaEAlbum(artista)
        apriSchermata(SchermataSecondaria.ARTISTA)
    }

    fun azzeraPosizioneListaArtisti() {
        viewModelScope.launch {
            lazyListStateListaArtisti.scrollToItem(0)
        }
    }

    suspend fun caricaArtistaEAlbum(artista: Artista) {
        artistaCliccato.value = artista
        albumArtista.value = emptyList()

        val albumArtistaId = repository.trovaAlbumArtistaPerAnno(artista)

        albumArtistaId.forEach{ id ->
            val album = repository.cercaAlbumPerId(id)

            if(album != null) {
                albumArtista.value = albumArtista.value + album
            }
        }
            
        albumPiuRecente.value = albumArtista.value.firstOrNull()
    }

    fun cambiaSchermata(schermata: SchermataPrincipale) {
        schermataPrincipale.value = schermata
    }

    fun apriSchermata(schermata: SchermataSecondaria) {
        stackSchermate.add(schermata)
        if(schermata == SchermataSecondaria.ALBUM) {
            albumAperti.add(albumCliccato.value!!)
        } else if (schermata == SchermataSecondaria.ARTISTA) {
            artistiAperti.add(artistaCliccato.value!!)
        }
    }

    suspend fun tornaIndietroSchermata() {
        if(stackSchermate.isNotEmpty()) {

            if(stackSchermate.lastOrNull() == SchermataSecondaria.ALBUM && albumAperti.isNotEmpty()) {
                albumAperti.removeAt(albumAperti.lastIndex)
                albumCliccato.value = null
                artistiAlbumCliccato.value = emptyList()

                if (albumInModifica.value == true) {
                    annullaModificaAlbum()
                }
            } else if (stackSchermate.lastOrNull() == SchermataSecondaria.ARTISTA && artistiAperti.isNotEmpty()) {
                artistiAperti.removeAt(artistiAperti.lastIndex)
                artistaCliccato.value = null
                albumPiuRecente.value = null
                albumArtista.value = emptyList()
                annullaModificaArtista()
            }
            stackSchermate.removeAt(stackSchermate.lastIndex)

            if(stackSchermate.lastOrNull() == SchermataSecondaria.ALBUM && albumAperti.isNotEmpty()) {
                val indice = albumAperti.lastIndex
                caricaCanzoniAlbum(albumAperti[indice])
            } else if (stackSchermate.lastOrNull() == SchermataSecondaria.ARTISTA && artistiAperti.isNotEmpty()) {
                val indice = artistiAperti.lastIndex
                caricaArtistaEAlbum(artistiAperti[indice])
            }
        }
    }

    fun chiudiTutteSchermateSecondarie() {
        stackSchermate.clear()
        albumAperti.clear()
        artistiAperti.clear()
    }

    private fun sincronizzaCoda() {

        viewModelScope.launch{
            indiceCorrente.value  = playerController?.indiceCanzoneCorrente() ?: return@launch

            val idCanzoniInCoda = playerController?.idCanzoniInCoda() ?: return@launch

            val coda = idCanzoniInCoda.mapNotNull {
                repository.cercaCanzonePerId(it)
            }.map { nuovoElemento(it) }

            canzoniInCoda.value = coda

            canzoniInCodaPrioritaria.clear()

            val codaPrioritaria = repository.leggiCodaPrioritaria()

            coda.forEachIndexed { indice, elemento ->
                if(codaPrioritaria
                    .any { it.posizione == indice && it.canzoneId == elemento.canzone.id } &&
                    indice > indiceCorrente.value
                ) {
                    canzoniInCodaPrioritaria.add(elemento)
                }
            }

            sincronizzaCanzoneCorrente()
        }
    }

    fun ripristinaCoda() {
        val coda = canzoniInCoda.value.map { it.canzone }

        if(coda.isEmpty()) return

        viewModelScope.launch{
            artistiCanzoniCoda.value = caricaArtistiCanzoni(coda)

            playerController?.impostaCoda(
                artistiCanzoniCoda.value,
                coda,
                album.value,
                indiceCorrente.value,
                posizioneAttuale.value,
                false
            )
        }
    }

    private fun sincronizzaCanzoneCorrente(): Canzone? {
        indiceCorrente.value = playerController?.indiceCanzoneCorrente() ?: return null

        if(indiceCorrente.value < 0 || 
            indiceCorrente.value >= canzoniInCoda.value.size
        ) {
            return null
        }

        val canzone = canzoniInCoda.value[indiceCorrente.value].canzone

        aggiornaDatiCanzone(canzone)

        return canzone
    }

    fun aggiungiAdAscoltiRecenti(canzone: Canzone) {
        val oggi = LocalDate.now().toString()

        if(ascoltiRecentiMap.containsKey(oggi)) {
            ascoltiRecentiMap[oggi]?.add(canzone)
        } else {
            ascoltiRecentiMap[oggi] = mutableListOf(canzone)
        }

        viewModelScope.launch{
            artistiCanzoniCronologia.value[canzone] = trovaArtistiCanzone(canzone.id)

            val timestamp = System.currentTimeMillis()
            repository.inserisciAscolto(canzone.id, timestamp)
        }
    }

    private fun aggiornaDatiCanzone(canzone: Canzone) {
        canzoneSelezionata.value = canzone

        posizioneAttuale.value = playerController?.posizioneAttuale() ?: 0L

        viewModelScope.launch {
            artistiCanzoneAttuale.value = repository.cercaArtistiPerCanzoneId(canzone.id)
            albumSelezionato.value = canzone.albumId?.let { repository.cercaAlbumPerId(it) }
        }
    }

    fun aggiornaRicercaGlobale(testo: String) {
        viewModelScope.launch {

            testoRicercaGlobale.value = testo

            ricercaGlobaleJob?.cancel()

            ricercaGlobaleJob = viewModelScope.launch {
                delay(300)
                lazyListStateRicerca.scrollToItem(0)

                if(!testo.isBlank()) {
                    val parole = testo.trim().split(Regex("\\s+"))

                    albumRicerca.value = repository.ricercaAlbum(parole, testo.trim())
                    canzoniRicerca.value = repository.ricercaCanzoni(parole, testo.trim())
                    artistiCanzoniRicerca.value = caricaArtistiCanzoni(canzoniRicerca.value)
                } else {
                    albumRicerca.value = emptyList()
                    canzoniRicerca.value = emptyList()
                    artistiCanzoniRicerca.value = mutableMapOf()
                }
            }
        }
    }

    fun azzeraPosizioneRicerca() {
        viewModelScope.launch {
            lazyListStateRicerca.scrollToItem(0)
        }
    }

    fun aggiornaRicercaArtista(testo: String) {
        ricercaArtista.value = testo

        ricercaArtistaJob?.cancel()

        ricercaArtistaJob = viewModelScope.launch {
            delay(300)

            if(!testo.isBlank()) {
                artistiTrovati.value = repository.ricercaArtista(testo)
            } else {
                artistiTrovati.value = emptyList()
            }
        }
    }

    private fun sospendiOsservatori() {
        osservaAlbumJob?.cancel()
        osservaArtistiJob?.cancel()
    }

    private fun riavviaOsservatori() {
        osservaAlbum()
        osservaArtisti()
    }

    fun osservaAlbum() {
        viewModelScope.launch{
            snapshotFlow { ordinaAlbumPerNome.value }
                .distinctUntilChanged()
                .flatMapLatest { perNome ->
                    if(perNome) {
                        repository.osservaAlbumPerNome()
                    } else {
                        repository.osservaAlbumPerData()
                    }
                }
                .collect { albums ->
                    album.value = albums
                    caricaArtistiAlbum(albums)
                }
        }
    }

    fun osservaArtisti() {
        viewModelScope.launch {
            repository.osservaArtisti().collect { listaArtisti ->
                artisti.value = listaArtisti
            }
        }
    }

    fun caricaGeneri() {
        viewModelScope.launch {
            generi.value = repository.leggiTuttiGeneri()
        }
    }

    fun caricaAscolti() {
        viewModelScope.launch{
            val ascoltiRecenti = repository.leggiAscoltiRecenti()
            caricaAscoltiMap(ascoltiRecenti)
        }
    }

    suspend fun caricaAscoltiMap(ascoltiRecenti: List<Ascolto>) {
        ascoltiRecentiMap.clear()

        var canzoniCronologia = mutableListOf<Canzone>()

        ascoltiRecenti.forEach{ ascolto ->
            val giorno = formattaTimestamp(ascolto.timestamp)
            val canzone = repository.cercaCanzonePerId(ascolto.canzoneId)

            if(ascoltiRecentiMap.containsKey(giorno) && canzone != null) {
                canzoniCronologia.add(canzone)
                ascoltiRecentiMap[giorno]?.add(canzone)
            } else if(canzone != null) {
                canzoniCronologia.add(canzone)
                ascoltiRecentiMap[giorno] = mutableListOf(canzone)
            }
        }

        artistiCanzoniCronologia.value = caricaArtistiCanzoni(canzoniCronologia)
    }

    fun cliccaArtista(artista: Artista) {
        if(artistiSelezionati.value.contains(artista)) {
            artistiSelezionati.value = artistiSelezionati.value - artista
        } else {
            artistiSelezionati.value = artistiSelezionati.value + artista
        }
        ricercaArtista.value = ""
        artistiTrovati.value = emptyList()
    }

    fun aggiungiArtista(nome: String) {
        viewModelScope.launch {
            if(!nome.isBlank()) {
                val id = repository.inserisciArtista(nome.trim())
                val artista = repository.cercaArtistaPerId(id)

                if(artista != null) {
                    cliccaArtista(artista)
                }
            }

            ricercaArtista.value = ""
        }
    }

    fun cliccaGenere(genere: Genere) {
        if(generiSelezionati.value.contains(genere)) {
            generiSelezionati.value = generiSelezionati.value - genere
        } else {
            generiSelezionati.value = generiSelezionati.value + genere
        }
    }

    fun aggiungiGenere(nome: String) {
        viewModelScope.launch {
            if(!nome.isBlank()) {
                repository.inserisciGenere(nome.trim())
            }

            caricaGeneri()
            nuovoGenere.value = ""
        }
    }

    suspend fun cercaAlbumPerId(id: Long): Album? {
        return repository.cercaAlbumPerId(id)
    }

    suspend fun apriAlbum(album: Album) {
        caricaCanzoniAlbum(album)
        apriSchermata(SchermataSecondaria.ALBUM)
    }

    suspend fun caricaCanzoniAlbum(album: Album) {
        canzoniAlbum.value = emptyList()

        albumCliccato.value = album
        artistiAlbumCliccato.value = repository.cercaArtistiPerAlbumId(album.id)
        canzoniAlbum.value = repository.trovaCanzoniAlbumEsterna(album.id)
        artistiCanzoniAlbum.value = caricaArtistiCanzoni(canzoniAlbum.value)
    }

    suspend fun trovaArtistiCanzone(canzoneId: Long): List<Artista> {
        return repository.cercaArtistiPerCanzoneId(canzoneId)
    }
    
    suspend fun trovaArtistiAlbum(albumId: Long): List<Artista> {
        return repository.cercaArtistiPerAlbumId(albumId)
    }

    suspend fun caricaArtistiCanzoni(canzoni: List<Canzone>): MutableMap<Canzone, List<Artista>> {
        val artistiCanzoni = mutableMapOf<Canzone, List<Artista>>()

        canzoni.forEach{ canzone ->
            artistiCanzoni[canzone] = trovaArtistiCanzone(canzone.id)
        }

        return artistiCanzoni
    }

    suspend fun caricaArtistiAlbum(albums: List<Album>) {
        val artistiAlbumsMap = mutableMapOf<Long, List<Artista>>()

        albums.forEach{ album ->
            val artistiAlbum = trovaArtistiAlbum(album.id)
            artistiAlbumsMap[album.id] = artistiAlbum
        }

        artistiAlbums.value = artistiAlbumsMap
    }

    fun trovaCanzoneInCodaDaIndice(indice: Int): ElementoCoda {
        val indiceFinale = indiceCorrente.value + indice
        return canzoniInCoda.value[indiceFinale]
    }

    fun riproduci(canzone: Canzone) {
        viewModelScope.launch {
            var coda: List<ElementoCoda>
            val indice: Int

            coda = if(stackSchermate.lastOrNull() == SchermataSecondaria.ALBUM && albumCliccato.value != null)
                canzoniAlbum.value.map { nuovoElemento(it) }
            else listOf(nuovoElemento(canzone))

            indice = coda.indexOfFirst { it.canzone.id == canzone.id }

            canzoniInCodaPrioritaria.clear()

            if(indice == -1) return@launch

            canzoniInCoda.value = coda

            val codaCanzoni = coda.map { it.canzone }

            salvaCodaInBackground()

            aggiornaDatiCanzone(canzone)

            artistiCanzoniCoda.value = caricaArtistiCanzoni(codaCanzoni)
            
            playerController?.impostaCoda(
                artistiCanzoniCoda.value, 
                codaCanzoni, 
                album.value, 
                indice,
                0L,
                true
            )

            aggiungiAdAscoltiRecenti(canzone)
        }
    }

    fun riproduciDaCoda(canzone: Canzone, indiceInCoda: Int) {
        viewModelScope.launch {
            val indice = indiceCorrente.value + indiceInCoda

            canzoniInCodaPrioritaria = canzoniInCodaPrioritaria.drop(maxOf(indiceInCoda - 1, 0)).toMutableList()

            salvaCodaInBackground()

            aggiornaDatiCanzone(canzone)

            playerController?.vaiACanzone(indice)
        }
    }

    fun aggiungiCanzoneACoda(canzone: Canzone) {
        val indiceCorrente = playerController?.indiceCanzoneCorrente() ?: return
        if(canzoneSelezionata.value == null) return

        val el = nuovoElemento(canzone)

        canzoniInCodaPrioritaria.add(el)

        val indiceFinale = indiceCorrente + canzoniInCodaPrioritaria.size

        val nuovaCoda = canzoniInCoda.value.toMutableList()
        nuovaCoda.add(indiceFinale, el)
        canzoniInCoda.value = nuovaCoda

        salvaCodaInBackground()

        val coda = canzoniInCoda.value.map { it.canzone }

        viewModelScope.launch {
            artistiCanzoniCoda.value = caricaArtistiCanzoni(coda)

            playerController?.aggiungiCanzoneACoda(
                indiceFinale, 
                el.canzone,
                artistiCanzoniCoda.value[el.canzone] ?: emptyList(),
                album.value.find { it.id == el.canzone.albumId }
            )
        }
    }

    fun spostaCanzone(indiceVecchio: Int, indiceNuovo: Int) {
        val indiceCorrente = playerController?.indiceCanzoneCorrente() ?: return

        var lunghezzaPrioritaria = canzoniInCodaPrioritaria.size

        val indiceVecchioReale = indiceCorrente + indiceVecchio
        val indiceNuovoReale = indiceCorrente + indiceNuovo

        playerController?.spostaCanzone(indiceVecchioReale, indiceNuovoReale)
        
        val nuovaCoda = canzoniInCoda.value.toMutableList()

        val spostata = nuovaCoda.removeAt(indiceVecchioReale)
        nuovaCoda.add(indiceNuovoReale, spostata)

        canzoniInCoda.value = nuovaCoda

        if(indiceVecchio - 1 < lunghezzaPrioritaria) {
            canzoniInCodaPrioritaria.removeAt(indiceVecchio - 1)
            lunghezzaPrioritaria = canzoniInCodaPrioritaria.size
        }

        if(indiceNuovo - 1 <= lunghezzaPrioritaria) {
            canzoniInCodaPrioritaria.add(indiceNuovo - 1, spostata)
        }

        salvaCodaInBackground()
    }

    fun cancellaCanzoneDaCoda(indice: Int) {
        val indiceCorrente = playerController?.indiceCanzoneCorrente() ?: return

        val indiceReale = indiceCorrente + indice

        val lunghezzaPrioritaria = canzoniInCodaPrioritaria.size

        if(indice - 1 < lunghezzaPrioritaria) {
            canzoniInCodaPrioritaria.removeAt(indice - 1)
        }

        playerController?.cancellaCanzoneDaCoda(indiceReale)

        val nuovaCoda = canzoniInCoda.value.toMutableList()

        nuovaCoda.removeAt(indiceReale)

        canzoniInCoda.value = nuovaCoda

        salvaCodaInBackground()
    }
 
    fun playPausa() {
        if(riproducendo.value) {
            playerController?.pausa()
            salvaStatoPlayer()
        }
        else {
            playerController?.riprendi()
        }
    }

    fun avanti() {
        playerController?.avanti()
    }

    fun indietro() {
        playerController?.indietro()
    }

    fun aggiornaPosizione() {
        if(!trascinandoSlider.value) {
            posizioneAttuale.value = playerController?.posizioneAttuale() ?: 0L
        }
    }

    fun regolaPosizione(posizione: Long) {
        posizioneAttuale.value = posizione
        playerController?.regolaPosizione(posizione)
        salvaStatoPlayer()
    }

    fun impostaMetadatiFile(metadati: MetadatiCanzone) {
        listaMetadati.value = listOf(metadati)

        ricercaArtista.value = metadati.artista
        albumProposto.value = metadati.album ?: metadati.titolo
        titoloCanzoneImportata.value = metadati.titolo
        tipoAlbum.value = TipoAlbum.SINGOLO
        annoUscita.value = metadati.anno?.toString() ?: ""
        aggiornaRicercaArtista(ricercaArtista.value)
    }

    fun impostaMetadatiCartella(metadati: List<MetadatiCanzone>, uriCartella: Uri?, copertina: File?) {

        val cartella = uriCartella?.let {
            DocumentFile.fromTreeUri(getApplication(), it)
        }

        val context = getApplication<Application>()
        
        if(cartella != null) {
            val percorsi = GestoreCopertine.trovaCopertina(cartella, getApplication(), this)

            if(percorsi != null) {
                copertinaOriginaleImportata.value = Uri.parse(percorsi.first)
                copertinaCopiaImportata.value = Uri.parse(percorsi.second)

                fileImportati.value += File(context.filesDir, percorsi.second)
            }

            copertinaOriginaleImportata.value?.let { 
                DocumentFile.fromSingleUri(context, it)?.let { file ->
                    fileOriginali.value += file
                }
            }
        } else if (copertina != null) {
            val nome = "importazioni/$idImportazione/${UUID.randomUUID()}.jpg"
            val destinazione = File(context.filesDir, nome)
            destinazione.parentFile?.mkdirs()

            copertina.copyTo(destinazione, overwrite = true)

            copertinaOriginaleImportata.value = Uri.fromFile(destinazione)
            copertinaCopiaImportata.value = Uri.parse(nome)

            fileImportati.value += destinazione
        }

        listaMetadati.value = metadati

        val albumPiuFrequente = metadati
            .mapNotNull { it.album }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key

        val artistaPiuFrequente = metadati
            .mapNotNull { it.artista }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key

        val annoPiuFrequente = metadati
            .mapNotNull { it.anno }
            .groupingBy { it }
            .eachCount()
            .maxByOrNull { it.value }
            ?.key
        
        albumProposto.value = albumPiuFrequente ?: ""
        ricercaArtista.value = artistaPiuFrequente ?: ""
        titoloCanzoneImportata.value = ""
        if (metadati.size > 1) {
            tipoAlbum.value = TipoAlbum.ALBUM
        } else {
            tipoAlbum.value = TipoAlbum.SINGOLO
        }
        annoUscita.value = annoPiuFrequente?.toString() ?: ""
        aggiornaRicercaArtista(ricercaArtista.value)
    }

    fun cambiaCopertina(uri: Uri) {
        val context = getApplication<Application>()

        val vecchio = copertinaCopiaImportata.value?.toString()?.let { File(context.filesDir, it) }

        fileImportati.value.find {
            it == vecchio
        }?.let {
            it.delete()
            fileImportati.value -= it
        }
        
        val copertina = copiaFileInPrivato(uri, context, idImportazione)

        copertinaOriginaleImportata.value = uri
        copertinaCopiaImportata.value = Uri.parse(copertina)

        fileImportati.value += File(context.filesDir, copertina)

        viewModelScope.launch {
            repository.aggiornaCopertinaImportazioneTemporanea(idImportazione, copertina)
        }
    }

    fun confermaImportazione() {
        viewModelScope.launch {
            erroreImportazione.value = null

            albumProposto.value = albumProposto.value.trim()

            val anno = annoUscita.value.toIntOrNull()

            if (albumProposto.value.isBlank()) {
                erroreImportazione.value = "Inserisci un titolo per l'album/singolo"
                return@launch
            }

            if (artistiSelezionati.value.isEmpty()) {
                erroreImportazione.value = "Inserisci almeno un artista"
                return@launch
            }
            val artistiId = artistiSelezionati.value.map { it.id }

            if (anno == null) {
                erroreImportazione.value = "Inserisci l'anno di uscita"
                return@launch
            }

            if (listaMetadati.value.isEmpty()) {
                erroreImportazione.value = "Non sono state trovate canzoni"
                return@launch
            }

            if(repository.controllaEsistenzaAlbum(
                albumProposto.value, 
                artistiId, 
                tipoAlbum.value,
                null
            )) {
                erroreImportazione.value = "Questo album/singolo è già presente nella libreria"
                return@launch
            }

            try {
                caricamentoImportazione.value = true
                
                repository.importaAlbum(
                    albumProposto.value, 
                    artistiId, 
                    generiSelezionati.value, 
                    copertinaCopiaImportata.value?.toString(),
                    anno,
                    tipoAlbum.value,
                    listaMetadati.value,
                    cartellaImportazione = File(
                        getApplication<Application>().filesDir,
                        "importazioni/$idImportazione"
                    ),
                    cartellaMusica = File(
                        getApplication<Application>().filesDir,
                        "musica"
                    ),
                    eliminaOrigine.value,
                    cartellaOriginale.value,
                    fileOriginali.value
                )

                repository.eliminaImportazioneTemporanea()

                withContext(Dispatchers.IO) {
                    File(
                        getApplication<Application>().filesDir,
                        "importazioni/$idImportazione"
                    ).deleteRecursively()
                }

                albumCliccato.value = null
                artistiAlbumCliccato.value = emptyList()
                pulisciDatiImportazione()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                erroreImportazione.value = "Errore durante l'importazione: ${e.message}"
            } finally {
                caricamentoImportazione.value = false
            }
        }
    }

    fun annullaImportazione() {
        fileImportati.value.forEach { file ->
            file.delete()
        }
        pulisciDatiImportazione()

        val context = getApplication<Application>()

        if (idImportazione.isNotBlank()) {
            File(context.filesDir, "importazioni/$idImportazione").deleteRecursively()
        }

        viewModelScope.launch {
            eliminaImportazioneTemporanea()
        }
    }

    fun pulisciDatiImportazione() {
        cartellaOriginale.value = null
        fileOriginali.value = emptyList()
        eliminaOrigine.value = false
        albumProposto.value = ""
        ricercaArtista.value = ""
        artistiSelezionati.value = emptyList()
        nuovoGenere.value = ""
        generiSelezionati.value = emptyList()
        annoUscita.value = ""
        listaMetadati.value = emptyList()
        importazioneInCorso.value = false
        copertinaOriginaleImportata.value = null
        copertinaCopiaImportata.value = null
        titoloCanzoneImportata.value = ""
        erroreImportazione.value = null
        fileImportati.value = emptyList()
    }

    fun annullaCanzoneRiprodotta() {
        playerController?.pausa()

        canzoneSelezionata.value = null
        albumSelezionato.value = null
        artistiCanzoneAttuale.value = emptyList()

        salvaStatoPlayer()
    }

    fun formattaTimestamp(timestamp: Long): String {
        return Instant
            .ofEpochMilli(timestamp)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .format(DateTimeFormatter.ofPattern("yyyy-MM-dd"))
    }
}
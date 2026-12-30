package com.example.musicplayer.repository

import com.example.musicplayer.database.*
import com.example.musicplayer.model.*
import com.example.musicplayer.backup.BloccoBackup

import java.time.LocalDate
import java.time.ZoneId

import java.io.File

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

import androidx.room.withTransaction
import androidx.documentfile.provider.DocumentFile

import android.util.Log

class MusicRepository (
    private val database: MusicDatabase,
    private val artistaDao: ArtistaDao,
    private val albumDao: AlbumDao,
    private val canzoneDao: CanzoneDao,
    private val genereDao: GenereDao,
    private val albumGenereDao: AlbumGenereDao,
    private val albumArtistaDao: AlbumArtistaDao,
    private val canzoneArtistaDao: CanzoneArtistaDao,
    private val ascoltoDao: AscoltoDao,
    private val codaSalvataDao: CodaSalvataDao,
    private val codaPrioritariaDao: CodaPrioritariaDao,
    private val statoPlayerDao: StatoPlayerDao,
    private val importazioneTemporaneaDao: ImportazioneTemporaneaDao
) {
    //COLLEGAMENTI

    //INTERNA
    private suspend fun inserisciAlbumGenere(albumId: Long, genereId: Long) {
        val nuovoAlbumGenere = AlbumGenere(albumId = albumId, genereId = genereId)
        albumGenereDao.inserisci(nuovoAlbumGenere)
    }

    //INUTILIZZATA
    suspend fun inserisciAlbumArtista(albumId: Long, artistaId: Long) {
        val nuovoAlbumArtista = AlbumArtista(albumId = albumId, artistaId = artistaId)
        albumArtistaDao.inserisci(nuovoAlbumArtista)
    }

    //INTERNA
    private suspend fun eliminaAlbumArtista(albumId: Long) {
        albumArtistaDao.eliminaAlbum(albumId)
    }

    //INTERNA
    private suspend fun eliminaCanzoneArtista(canzoneId: Long) {
        canzoneArtistaDao.eliminaCanzone(canzoneId)
    }

    //ARTISTA

    //ESTERNA
    suspend fun inserisciArtista(nome: String): Long {
        return BloccoBackup.mutex.withLock {
            val artista = cercaArtistaPerNomeInterna(nome)
        
            if(artista != null) {
                artista.id
            } else {
                val nuovoArtista = Artista(nome = nome)
                artistaDao.inserisci(nuovoArtista)
            }
        }
    }

    //ESTERNA
    fun osservaArtisti(): Flow<List<Artista>> {
        return artistaDao.osservaPerNome()
    }

    //ESTERNA
    suspend fun cercaArtistaPerId(id: Long): Artista? {
        return BloccoBackup.mutex.withLock {
            artistaDao.cercaPerId(id)
        }
    }

    //INTERNA
    private suspend fun cercaArtistaPerNomeInterna(nome: String): Artista? {
        return artistaDao.cercaPerNome(nome)
    }

    //ESTERNA
    suspend fun cercaArtistaPerNomeEsterna(nome: String): Artista? {
        return BloccoBackup.mutex.withLock {
            artistaDao.cercaPerNome(nome)
        }
    }

    //ESTERNA
    suspend fun cercaArtistiPerCanzoneId(canzoneId: Long): List<Artista> {
        return BloccoBackup.mutex.withLock {
            val artistiId = canzoneArtistaDao.trovaArtistiCanzone(canzoneId)

            val artisti = mutableListOf<Artista>()

            artistiId.forEach{ id ->
                val artista = artistaDao.cercaPerId(id)?.let { artisti.add(it) }
            }
            artisti
        }
    }

    //ESTERNA
    suspend fun cercaArtistiPerAlbumId(albumId: Long): List<Artista> {
        return BloccoBackup.mutex.withLock {
            val artistiId = albumArtistaDao.trovaArtistiAlbum(albumId)

            val artisti = mutableListOf<Artista>()

            artistiId.forEach{ id ->
                val artista = artistaDao.cercaPerId(id)?.let { artisti.add(it) }
            }
            artisti
        }
    }

    //ESTERNA
    suspend fun ricercaArtista(ricerca: String): List<Artista> {
        return BloccoBackup.mutex.withLock {
            artistaDao.ricerca(ricerca)
        }
    }

    //ESTERNA
    suspend fun modificaCampiArtista(
        nuovoNome: String,
        artistaId: Long
    ) {
        BloccoBackup.mutex.withLock {
            artistaDao.modificaNome(nuovoNome, artistaId)
        }
    }

    //ESTERNA
    suspend fun eliminaArtista(id: Long) {
        BloccoBackup.mutex.withLock {
            artistaDao.elimina(id)
        }
    }

    //ALBUM

    //ESTERNA
    fun osservaAlbumPerNome(): Flow<List<Album>> {
        return albumDao.osservaPerNome()
    }

    //ESTERNA
    fun osservaAlbumPerData(): Flow<List<Album>> {
        return albumDao.osservaPerData()
    }

    //INTERNA
    private suspend fun eliminaAlbum(id: Long) {
        albumDao.elimina(id)
    }

    //ESTERNA
    suspend fun eliminaAlbumCompleto(id: Long): Pair<Boolean, List<String>> {
        return BloccoBackup.mutex.withLock {
            val listaFile = mutableListOf<String>()
            try {
                database.withTransaction {
                    val canzoni = trovaCanzoniAlbumInterna(id)

                    canzoni.forEach{ canzone ->
                        listaFile.add(canzone.percorsoFile)

                        eliminaAscolto(canzone.id)
                        eliminaCanzoneArtista(canzone.id)
                        eliminaCanzone(canzone.id)
                    }

                    eliminaAlbumArtista(id)
                    eliminaAlbum(id)
                }

                Pair(true, listaFile)
            } catch (e: CancellationException) {
                throw e
            } catch ( e: Exception) {
                Pair(false, emptyList())
            } 
        }
    }

    //INTERNA
    private suspend fun inserisciAlbum(
        titolo: String, 
        artistiId: List<Long>, 
        copertinaImportata: String?,
        anno: Int,
        tipoAlbum: TipoAlbum
    ): Long = database.withTransaction {
        val nuovoAlbum = Album(
            titolo = titolo, 
            percorsoCopertina = copertinaImportata,
            anno = anno,
            dataImportazione = System.currentTimeMillis(),
            tipoAlbum = tipoAlbum
        )

        val nuovoAlbumId = albumDao.inserisci(nuovoAlbum)

        artistiId.forEach{ id ->
            val nuovoAlbumArtista = AlbumArtista(nuovoAlbumId, id)
            albumArtistaDao.inserisci(nuovoAlbumArtista)
        }

        nuovoAlbumId
    }

    //ESTERNA
    suspend fun trovaAlbumArtistaPerAnno(artista: Artista): List<Long> {
        return BloccoBackup.mutex.withLock {
            albumArtistaDao.trovaAlbumArtistaPerAnno(artista.id)
        }
    }

    //ESTERNA
    suspend fun controllaEsistenzaAlbum(
        titolo: String, 
        artistiId: List<Long>, 
        tipoAlbum: TipoAlbum,
        albumDaEscludere: Long?
    ): Boolean {
        return BloccoBackup.mutex.withLock {
            val album = albumDao.cercaPerNomeEArtisti(titolo, artistiId, artistiId.size, tipoAlbum)

            album != null && album.id != albumDaEscludere
        }
    }

    //ESTERNA
    suspend fun modificaCampiAlbum(
        nuovoTitolo: String, 
        nuoviArtisti: List<Artista>, 
        nuovoAnno: Int, 
        canzoniAlbum: List<Canzone>,
        albumId: Long
    ) {
        BloccoBackup.mutex.withLock {
            database.withTransaction{
                albumDao.modificaTitolo(nuovoTitolo, albumId)
                albumDao.modificaAnno(nuovoAnno, albumId)

                sostituisciArtistiAlbum(nuoviArtisti, albumId)

                canzoniAlbum.forEach{ canzone ->
                    sostituisciArtistiCanzone(nuoviArtisti, canzone.id)
                }
            }
        }
    }

    //INTERNA
    private suspend fun sostituisciArtistiAlbum(nuoviArtisti: List<Artista>, albumId: Long) {
        albumArtistaDao.eliminaAlbum(albumId)

        nuoviArtisti.forEach{ artista ->
            val albumArtista = AlbumArtista(
                albumId,
                artista.id
            )

            albumArtistaDao.inserisci(albumArtista)
        }
    }

    //ESTERNA
    suspend fun cercaAlbumPerId(id: Long): Album? {
        return BloccoBackup.mutex.withLock {
            albumDao.cercaPerId(id)
        }
    }

    //INTERNA
    private suspend fun trovaCanzoniAlbumInterna(id: Long): List<Canzone> {
        return albumDao.trovaCanzoniAlbum(id)
    }

    //ESTERNA
    suspend fun trovaCanzoniAlbumEsterna(id: Long): List<Canzone> {
        return BloccoBackup.mutex.withLock {
            albumDao.trovaCanzoniAlbum(id)
        }
    }

    //ESTERNA
    suspend fun ricercaAlbum(ricercaSeparata: List<String>, ricercaIntera: String): List<Album> {
        return BloccoBackup.mutex.withLock {
            val paroleTrovate = mutableMapOf<Album, Int>()
            val punteggi = mutableMapOf<Album, Int>()

            ricercaSeparata.forEach{ parola ->
                val albumParola = albumDao.ricercaSeparata(parola)

                albumParola.forEach{ risultato ->
                    paroleTrovate[risultato.album] = (paroleTrovate[risultato.album] ?: 0) + 1
                    punteggi[risultato.album] = (punteggi[risultato.album] ?: 0) + risultato.punteggio
                }
            }

            val albumTestoIntero = albumDao.ricercaIntera(ricercaIntera)

            albumTestoIntero.forEach{ risultato ->
                punteggi[risultato.album] = (punteggi[risultato.album] ?: 0) + risultato.punteggio
            }

            paroleTrovate
                .filter { it.value == ricercaSeparata.size }
                .keys
                .sortedByDescending { punteggi[it] ?: 0 }
        }
    }

    //GENERE

    //ESTERNA
    suspend fun inserisciGenere(nome: String): Long {
        return BloccoBackup.mutex.withLock {
            val genere = genereDao.cercaPerNome(nome)

            if(genere != null) {
                genere.id
            } else {
                val nuovoGenere = Genere(nome = nome)
                genereDao.inserisci(nuovoGenere)
            }
        }
    }

    //ESTERNA
    suspend fun leggiTuttiGeneri(): List<Genere> {
        return BloccoBackup.mutex.withLock {
            genereDao.leggiTutti()
        }
    }

    //INUTILIZZATA
    suspend fun cercaGenerePerId(id: Long): Genere? {
        return genereDao.cercaPerId(id)
    }

    //CANZONE

    //INTERNA
    private suspend fun inserisciCanzone(
        titolo: String, 
        durata: Int, 
        percorsoFile: String, 
        metadatiArtista: String,
        artistiId: List<Long>, 
        albumId: Long?,
        numeroTraccia: Int?
    ): Long {
        val canzone = canzoneDao.cercaPerPercorso(percorsoFile)

        if(canzone != null) {
            return canzone.id
        }

        val nuovaCanzone = Canzone(
            titolo = titolo,
            durata = durata, 
            percorsoFile = percorsoFile,
            metadatiArtista = metadatiArtista,
            albumId = albumId,
            numeroTraccia = numeroTraccia
        )

        val nuovaCanzoneId = canzoneDao.inserisci(nuovaCanzone)

        artistiId.forEach{ id ->
            val nuovaCanzoneArtista = CanzoneArtista(nuovaCanzoneId, id)
            canzoneArtistaDao.inserisci(nuovaCanzoneArtista)
        }

        return nuovaCanzoneId
    }

    //INTERNA
    private suspend fun eliminaCanzone(id: Long) {
        canzoneDao.elimina(id)
    }

    //INTERNA
    private suspend fun sostituisciArtistiCanzone(nuoviArtisti: List<Artista>, canzoneId: Long) {
        canzoneArtistaDao.eliminaCanzone(canzoneId)

        nuoviArtisti.forEach{ artista ->
            val canzoneArtista = CanzoneArtista(
                canzoneId,
                artista.id
            )

            canzoneArtistaDao.inserisci(canzoneArtista)
        }
    }

    //ESTERNA
    suspend fun cercaCanzonePerId(id: Long): Canzone? {
        return BloccoBackup.mutex.withLock {
            canzoneDao.cercaPerId(id)
        }
    }

    //ESTERNA
    suspend fun ricercaCanzoni(ricercaSeparata: List<String>, ricercaIntera: String): List<Canzone> {
        return BloccoBackup.mutex.withLock {
            val paroleTrovate = mutableMapOf<Canzone, Int>()
            val punteggi = mutableMapOf<Canzone, Int>()

            ricercaSeparata.forEach{ parola ->
                val canzoniParola = canzoneDao.ricercaSeparata(parola)

                canzoniParola.forEach{ risultato ->
                    paroleTrovate[risultato.canzone] = (paroleTrovate[risultato.canzone] ?: 0) + 1
                    punteggi[risultato.canzone] = (punteggi[risultato.canzone] ?: 0) + risultato.punteggio
                }
            }

            val canzoniTestoIntero = canzoneDao.ricercaIntera(ricercaIntera)

            canzoniTestoIntero.forEach{ risultato ->
                punteggi[risultato.canzone] = (punteggi[risultato.canzone] ?: 0) + risultato.punteggio
            }

            paroleTrovate
                .filter { it.value == ricercaSeparata.size }
                .keys
                .sortedByDescending { punteggi[it] ?: 0 }
        }
    }

    //ASCOLTO

    //ESTERNA
    suspend fun inserisciAscolto(canzoneId: Long, timestamp: Long): Long {
        return BloccoBackup.mutex.withLock {
            val ascolto = Ascolto(
                canzoneId = canzoneId,
                timestamp = timestamp
            )

            ascoltoDao.inserisci(ascolto)
        }
    }

    //INTERNA
    private suspend fun eliminaAscolto(canzoneId: Long) {
        ascoltoDao.elimina(canzoneId)
    }

    //ESTERNA
    suspend fun leggiAscoltiRecenti(): List<Ascolto> {
        return BloccoBackup.mutex.withLock {
            val limite = LocalDate
                .now()
                .minusDays(6)
                .atStartOfDay(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli()

            ascoltoDao.leggiAscoltiRecenti(limite)
        }
    }

    //IMPORTAZIONE

    //ESTERNA
    suspend fun importaAlbum(
        albumProposto: String,
        artistiId: List<Long>,
        generiSelezionati: List<Genere>,
        copertinaImportata: String?,
        anno: Int,
        tipoAlbum: TipoAlbum,
        canzoni: List<MetadatiCanzone>,
        cartellaImportazione: File,
        cartellaMusica: File,
        eliminaOrigine: Boolean,
        cartellaOriginale: DocumentFile?,
        fileOriginali: List<DocumentFile?>
    ) {
        BloccoBackup.mutex.withLock {
            val filesDir = cartellaMusica.parentFile
                ?: throw IllegalStateException("Percorso della libreria non valido")

            cartellaMusica.mkdirs()

            val fileSpostati = mutableListOf<Pair<File, File>>()

            fun spostaFile(sorgente: File, destinazione: File) {
                if (!sorgente.exists()) {
                    throw IllegalStateException("File non trovato: ${sorgente.name}")
                }

                if (destinazione.exists()) {
                    throw IllegalStateException("Il file esiste già: ${destinazione.name}")
                }

                if (!sorgente.renameTo(destinazione)) {
                    sorgente.copyTo(destinazione)
                    sorgente.delete()
                }

                fileSpostati.add(sorgente to destinazione)
            }

            try {
                val prefix = "importazioni/${cartellaImportazione.name}/"

                val canzoniAggiornate = canzoni.map { metadati ->
                    if (metadati.percorsoFile.startsWith(prefix)) {
                        val sorgente = File(filesDir, metadati.percorsoFile)
                        val destinazione = File(cartellaMusica, sorgente.name)

                        spostaFile(sorgente, destinazione)

                        metadati.copy(
                            percorsoFile = "musica/${destinazione.name}"
                        )
                    } else {
                        metadati
                    }
                }

                val copertinaAggiornata = if (
                    copertinaImportata?.startsWith(prefix) == true
                ) {
                    val sorgente = File(filesDir, copertinaImportata)
                    val destinazione = File(cartellaMusica, sorgente.name)

                    spostaFile(sorgente, destinazione)

                    "musica/${destinazione.name}"
                } else {
                    copertinaImportata
                }

                database.withTransaction {
                    val albumId = inserisciAlbum(
                        albumProposto,
                        artistiId,
                        copertinaAggiornata,
                        anno,
                        tipoAlbum
                    )

                    generiSelezionati.forEach { genere ->
                        inserisciAlbumGenere(albumId, genere.id)
                    }

                    canzoniAggiornate.forEach { metadati ->
                        inserisciCanzone(
                            metadati.titolo,
                            metadati.durata,
                            metadati.percorsoFile,
                            metadati.artista,
                            artistiId,
                            albumId,
                            metadati.numeroTraccia
                        )
                    }
                }
            } catch (e: Exception) {
                fileSpostati.asReversed().forEach { (sorgente, destinazione) ->
                    if (destinazione.exists()) {
                        if (!destinazione.renameTo(sorgente)) {
                            destinazione.copyTo(sorgente, overwrite = true)
                            destinazione.delete()
                        }
                    }
                }

                throw e
            }

            if (eliminaOrigine) {
                try {
                    eliminaOrigineFile(cartellaOriginale, fileOriginali)
                } catch(e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("Importazione", "Eliminazione originali fallita", e)
                }
            }
        }
    }

    private suspend fun eliminaOrigineFile(cartella: DocumentFile?, files: List<DocumentFile?>): Unit = withContext(Dispatchers.IO) {
        files.forEach{ file ->
            file?.delete()
        }
            
        if (cartella != null && cartella.listFiles().isEmpty()) {
            cartella.delete()
        }
    }

    //ESTERNA
    suspend fun tuttiIPercorsiFile(): List<String> {
            return canzoneDao.tuttiIPercorsiFile() + albumDao.tuttiIPercorsiCopertine()
    }

    //CODA SALVATA

    //ESTERNA
    suspend fun salvaCoda(canzoni: List<Canzone>) {
        BloccoBackup.mutex.withLock {
            database.withTransaction {
                codaSalvataDao.eliminaTutto()

                canzoni.forEachIndexed { indice, canzone ->
                    val elemento = CodaSalvata(canzoneId = canzone.id, posizione = indice)

                    codaSalvataDao.inserisci(elemento)
                }
            }
        }
    }

    //ESTERNA
    suspend fun leggiCodaSalvata(): List<CodaSalvata> {
        return BloccoBackup.mutex.withLock {
            codaSalvataDao.leggiTutto()
        }
    }

    //CODA PRIORITARIA

    //ESTERNA
    suspend fun salvaCodaPrioritaria(canzoni: Map<Int, Canzone>) {
        BloccoBackup.mutex.withLock {
            database.withTransaction {
                codaPrioritariaDao.eliminaTutto()

                canzoni.forEach { (indice, canzone) ->
                    val elemento = CodaPrioritaria(canzoneId = canzone.id, posizione = indice)

                    codaPrioritariaDao.inserisci(elemento)
                }
            }
        }
    }

    //ESTERNA
    suspend fun leggiCodaPrioritaria(): List<CodaPrioritaria> {
        return BloccoBackup.mutex.withLock {
            codaPrioritariaDao.leggiTutto()
        }
    }

    //STATO PLAYER

    //ESTERNA
    suspend fun salvaStatoPlayer(
        canzoneId: Long?,
        indiceCorrente: Int,
        posizione: Long
    ) {
        BloccoBackup.mutex.withLock {
            val stato = StatoPlayer(
                id = 1,
                canzoneId = canzoneId, 
                indiceCorrente = indiceCorrente, 
                posizione = posizione
            )

            statoPlayerDao.inserisci(stato)
        }
    }

    //ESTERNA
    suspend fun leggiStatoPlayer(): StatoPlayer? {
        return BloccoBackup.mutex.withLock {
            statoPlayerDao.leggi()
        }
    }

    //IMPORTAZIONE TEMPORANEA

    //ESTERNA
    suspend fun salvaImportazioneTemporanea(importazione: ImportazioneTemporanea) {
        BloccoBackup.mutex.withLock {
            importazioneTemporaneaDao.salva(importazione)
        }
    }

    //ESTERNA
    suspend fun completaImportazioneTemporanea(
        id: String,
        metadati: List<MetadatiCanzone>? = null,
        percorsoCopertina: String? = null,
        errore: String? = null
    ) {
        BloccoBackup.mutex.withLock {
            val importazione = importazioneTemporaneaDao.cercaPerId(id)
                ?: throw IllegalStateException("Importazione temporanea non trovata")

            importazioneTemporaneaDao.salva(
                importazione.copy(
                    inCorso = false,
                    errore = errore,
                    metadatiCanzoni = metadati ?: importazione.metadatiCanzoni,
                    percorsoCopertina = percorsoCopertina ?: importazione.percorsoCopertina
                )
            )
        }
    }

    //ESTERNA
    suspend fun recuperaImportazioneTemporanea(): ImportazioneTemporanea? {
        return BloccoBackup.mutex.withLock {
            importazioneTemporaneaDao.recupera()
        }
    }

    //ESTERNA
    suspend fun aggiornaCopertinaImportazioneTemporanea(id: String, copertina: String?) {
        BloccoBackup.mutex.withLock {
            importazioneTemporaneaDao.aggiornaCopertina(id, copertina)
        }
    }

    //ESTERNA
    suspend fun eliminaImportazioneTemporanea() {
        BloccoBackup.mutex.withLock {
            importazioneTemporaneaDao.eliminaTutte()
        }
    }

    //INUTILIZZATA
    fun osservaImportazioneTemporanea(): Flow<List<ImportazioneTemporanea>> {
        return importazioneTemporaneaDao.osserva()
    }
}
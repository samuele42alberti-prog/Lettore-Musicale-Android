package com.example.musicplayer.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "importazioni_temporanee")
data class ImportazioneTemporanea(
    @PrimaryKey
    val id: String,
    val idWorker: String? = null,

    val origine: String, //YouTube o Locale
    val url: String? = null,
    val playlist: Boolean = false,

    val inCorso: Boolean,
    val errore: String? = null,

    val metadatiCanzoni: List<MetadatiCanzone>,

    val tipoAlbum: TipoAlbum = TipoAlbum.ALBUM,

    val percorsoCopertina: String? = null
)
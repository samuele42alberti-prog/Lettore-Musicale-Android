package com.example.musicplayer.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.musicplayer.model.ImportazioneTemporanea
import kotlinx.coroutines.flow.Flow

@Dao
interface ImportazioneTemporaneaDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun salva(importazione: ImportazioneTemporanea)

    @Query("SELECT * FROM importazioni_temporanee WHERE id = :id LIMIT 1")
    suspend fun cercaPerId(id: String): ImportazioneTemporanea?

    @Query("SELECT * FROM importazioni_temporanee LIMIT 1")
    suspend fun recupera(): ImportazioneTemporanea?

    @Query("SELECT * FROM importazioni_temporanee")
    fun osserva(): Flow<List<ImportazioneTemporanea>>

    @Query("UPDATE importazioni_temporanee SET percorsoCopertina = :copertina WHERE id = :id")
    suspend fun aggiornaCopertina(id: String, copertina: String?)

    @Query("DELETE FROM importazioni_temporanee WHERE id = :id")
    suspend fun elimina(id: String)

    @Query("DELETE FROM importazioni_temporanee")
    suspend fun eliminaTutte()
}
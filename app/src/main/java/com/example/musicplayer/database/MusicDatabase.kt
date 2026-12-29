package com.example.musicplayer.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

import android.content.Context
import androidx.room.Room
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

import com.example.musicplayer.model.*

@TypeConverters(Converters::class)

@Database(
    entities = [
        Artista::class,
        Album::class,
        Canzone::class,
        Genere::class,
        AlbumGenere::class,
        AlbumArtista::class,
        CanzoneArtista::class,
        Ascolto::class,
        CodaSalvata::class,
        CodaPrioritaria::class,
        StatoPlayer::class,
        ImportazioneTemporanea::class
    ],
    version = 15
)
abstract class MusicDatabase : RoomDatabase() {

    abstract fun artistaDao(): ArtistaDao

    abstract fun albumDao(): AlbumDao

    abstract fun canzoneDao(): CanzoneDao

    abstract fun genereDao(): GenereDao

    abstract fun albumGenereDao(): AlbumGenereDao

    abstract fun albumArtistaDao(): AlbumArtistaDao

    abstract fun canzoneArtistaDao(): CanzoneArtistaDao

    abstract fun ascoltoDao(): AscoltoDao

    abstract fun codaSalvataDao(): CodaSalvataDao

    abstract fun codaPrioritariaDao(): CodaPrioritariaDao

    abstract fun statoPlayerDao(): StatoPlayerDao

    abstract fun importazioneTemporaneaDao(): ImportazioneTemporaneaDao

    companion object {
        @Volatile
        private var INSTANCE: MusicDatabase? = null

        fun getDatabase(context: Context): MusicDatabase {

            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    MusicDatabase::class.java,
                    "music_database"
                )
                .fallbackToDestructiveMigration()
                .addMigrations(MIGRATION_14_15)
                .build()
                .also {
                    INSTANCE = it
                }
            }
        }

        fun chiudiDatabase() {
            synchronized(this) {
                INSTANCE?.close()
                INSTANCE = null
            }
        }

        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {

                db.execSQL("""
                    CREATE TABLE importazioni_temporanee_nuova (
                        id TEXT NOT NULL PRIMARY KEY,
                        idWorker TEXT,
                        origine TEXT NOT NULL,
                        url TEXT,
                        playlist INTEGER NOT NULL,
                        inCorso INTEGER NOT NULL,
                        errore TEXT,
                        metadatiCanzoni TEXT NOT NULL,
                        tipoAlbum TEXT NOT NULL,
                        percorsoCopertina TEXT
                    )
                """)

                db.execSQL("""
                    INSERT INTO importazioni_temporanee_nuova (
                        id, idWorker, origine, url, playlist,
                        inCorso, errore, metadatiCanzoni,
                        tipoAlbum, percorsoCopertina
                    )
                    SELECT
                        id, idWorker, origine, url, playlist,
                        inCorso, errore, metadatiCanzoni,
                        tipoAlbum, percorsoCopertina
                    FROM importazioni_temporanee
                """)

                db.execSQL("DROP TABLE importazioni_temporanee")

                db.execSQL("""
                    ALTER TABLE importazioni_temporanee_nuova
                    RENAME TO importazioni_temporanee
                """)
            }
        }
    }
}
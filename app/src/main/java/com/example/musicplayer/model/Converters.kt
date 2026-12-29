package com.example.musicplayer.database

import androidx.room.TypeConverter

import com.example.musicplayer.model.TipoAlbum
import com.example.musicplayer.model.MetadatiCanzone

class Converters {
    @TypeConverter
    fun daTipoAlbum(tipo: TipoAlbum): String = tipo.name

    @TypeConverter
    fun aTipoAlbum(tipo: String): TipoAlbum = TipoAlbum.valueOf(tipo)

    @TypeConverter
    fun metadatiCanzoneToString(lista: List<MetadatiCanzone>): String {
        val array = org.json.JSONArray()
        lista.forEach { metadati ->
            val oggetto = org.json.JSONObject().apply {
                put("titolo", metadati.titolo)
                put("artista", metadati.artista)
                put("album", metadati.album)
                put("numeroTraccia", metadati.numeroTraccia)
                put("anno", metadati.anno)
                put("durata", metadati.durata)
                put("percorsoFile", metadati.percorsoFile)
            }
            array.put(oggetto)
        }
        return array.toString()
    }

    @TypeConverter
    fun stringToMetadatiCanzone(json: String): List<MetadatiCanzone> {
        val array = org.json.JSONArray(json)
        return List(array.length()) { i ->
            val oggetto = array.getJSONObject(i)
            MetadatiCanzone(
                titolo = oggetto.getString("titolo"),
                artista = oggetto.getString("artista"),
                album = if (oggetto.isNull("album")) null else oggetto.getString("album"),
                numeroTraccia = if (oggetto.isNull("numeroTraccia")) null else oggetto.getInt("numeroTraccia"),
                anno = if (oggetto.isNull("anno")) null else oggetto.getInt("anno"),
                durata = oggetto.getInt("durata"),
                percorsoFile = oggetto.getString("percorsoFile")
            )
        }
    }

    @TypeConverter
    fun listaLongToString(lista: List<Long>): String =
        lista.joinToString(",")

    @TypeConverter
    fun stringToListaLong(stringa: String): List<Long> =
        if (stringa.isBlank()) emptyList()
        else stringa.split(",").map { it.toLong() }
}
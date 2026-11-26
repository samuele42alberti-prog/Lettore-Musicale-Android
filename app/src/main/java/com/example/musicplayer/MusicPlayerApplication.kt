package com.example.musicplayer

import android.app.Application

import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLException
import com.yausername.ffmpeg.FFmpeg

class MusicPlayerApplication : Application() {

    override fun onCreate() {
        super.onCreate()

        try {
            YoutubeDL.getInstance().init(this)
            FFmpeg.getInstance().init(this)
        } catch(e: YoutubeDLException) {
            android.util.Log.e("MusicPlayer", "Errore inizializzazione yt-dlp", e)
        }
    }
}
package com.example.musicplayer.backup

import kotlinx.coroutines.sync.Mutex

object BloccoBackup {
    val mutex = Mutex()
}
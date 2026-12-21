package com.meinmusicplayer

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.meinmusicplayer.data.LibraryRepositoryImpl
import com.meinmusicplayer.data.SettingsStoreImpl
import com.meinmusicplayer.playback.PlayerControllerImpl
import com.meinmusicplayer.ui.MeinPlayerRoot
import com.meinmusicplayer.ui.MeinPlayerTheme

class MainActivity : ComponentActivity() {
    private lateinit var playerController: PlayerControllerImpl

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repository = LibraryRepositoryImpl(applicationContext)
        val settings = SettingsStoreImpl(applicationContext)
        playerController = PlayerControllerImpl(applicationContext) { track ->
            repository.recordPlay(track.id)
        }
        playerController.connect()
        setContent {
            MeinPlayerTheme {
                MeinPlayerRoot(
                    repository = repository,
                    player = playerController,
                    settings = settings,
                )
            }
        }
    }

    override fun onDestroy() {
        if (::playerController.isInitialized) playerController.release()
        super.onDestroy()
    }
}

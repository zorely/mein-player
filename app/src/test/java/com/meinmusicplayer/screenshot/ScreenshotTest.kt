package com.meinmusicplayer.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.github.takahirom.roborazzi.captureRoboImage
import com.meinmusicplayer.model.AlbumGroup
import com.meinmusicplayer.ui.AlbumDetailScreen
import com.meinmusicplayer.ui.AlbumsScreen
import com.meinmusicplayer.ui.ArtworkCache
import com.meinmusicplayer.ui.LyricsScreen
import com.meinmusicplayer.ui.MeinActions
import com.meinmusicplayer.ui.MeinColors
import com.meinmusicplayer.ui.MeinPlayerRoot
import com.meinmusicplayer.ui.MeinPlayerTheme
import com.meinmusicplayer.ui.PlayerScreen
import com.meinmusicplayer.ui.SettingsScreen
import com.meinmusicplayer.ui.SongsScreen
import com.meinmusicplayer.ui.SpecCache
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val OUT = "/home/hatch/workspace/goals/melune-arm64/files/verify-mein-player-100"

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
class ScreenshotTest {

    private val repository = FakeRepository()
    private val emptyRepository = FakeRepository(populated = false)
    private val player = FakePlayer()
    private val settings = FakeSettings()
    private val actions = MeinActions(
        openAlbum = {}, openArtist = {}, openFolder = { _, _ -> }, openPlaylist = {},
        trackMenu = { _, _, _ -> }, showSpec = {}, addToPlaylist = {},
        showSleepTimer = {}, scanMedia = {}, pickFolder = {}, rescanFolder = {},
        importM3u = {}, exportPlaylist = { _, _ -> }, createPlaylist = {},
        deletePlaylist = {}, openPlayer = {}, openLyrics = {}, openQueue = {},
    )

    @Composable
    private fun Frame(content: @Composable () -> Unit) {
        MeinPlayerTheme {
            Box(Modifier.fillMaxSize().background(MeinColors.Background)) { content() }
        }
    }

    @Test
    fun emptyState() {
        captureRoboImage("$OUT/01-empty-state.png") {
            Frame { MeinPlayerRoot(emptyRepository, player, settings) }
        }
    }

    @Test
    fun songs() {
        captureRoboImage("$OUT/02-songs.png") {
            Frame {
                SongsScreen(repository, player, ArtworkCache(repository), SpecCache(repository), actions)
            }
        }
    }

    @Test
    fun albums() {
        captureRoboImage("$OUT/03-albums.png") {
            Frame {
                AlbumsScreen(repository, player, ArtworkCache(repository), SpecCache(repository), actions)
            }
        }
    }

    @Test
    fun albumDetail() {
        val tracks = FakeData.tracks.take(3)
        val album = AlbumGroup("a1", "依然范特西", "周杰倫", "Jay Chou", tracks, 2006)
        captureRoboImage("$OUT/04-album-detail.png") {
            Frame {
                AlbumDetailScreen(album, repository, player, ArtworkCache(repository), SpecCache(repository), actions) {}
            }
        }
    }

    @Test
    fun playerPortrait() {
        captureRoboImage("$OUT/05-player-portrait.png") {
            Frame {
                PlayerScreen(repository, player, settings, ArtworkCache(repository), SpecCache(repository), actions) {}
            }
        }
    }

    @Test
    fun lyrics() {
        captureRoboImage("$OUT/06-lyrics.png") {
            Frame { LyricsScreen(repository, player, settings, ArtworkCache(repository)) {} }
        }
    }

    @Test
    fun settings() {
        captureRoboImage("$OUT/07-settings.png") {
            Frame { SettingsScreen(repository, player, settings, actions) }
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w891dp-h411dp")
class ScreenshotDuoTest {
    @Test
    fun playerDuo() {
        val repository = FakeRepository()
        val actions = MeinActions(
            openAlbum = {}, openArtist = {}, openFolder = { _, _ -> }, openPlaylist = {},
            trackMenu = { _, _, _ -> }, showSpec = {}, addToPlaylist = {},
            showSleepTimer = {}, scanMedia = {}, pickFolder = {}, rescanFolder = {},
            importM3u = {}, exportPlaylist = { _, _ -> }, createPlaylist = {},
            deletePlaylist = {}, openPlayer = {}, openLyrics = {}, openQueue = {},
        )
        captureRoboImage("$OUT/08-player-duo-landscape.png") {
            MeinPlayerTheme {
                Box(Modifier.fillMaxSize().background(MeinColors.Background)) {
                    PlayerScreen(repository, FakePlayer(), FakeSettings(), ArtworkCache(repository), SpecCache(repository), actions) {}
                }
            }
        }
    }
}

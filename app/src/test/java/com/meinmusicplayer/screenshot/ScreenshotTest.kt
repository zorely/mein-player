package com.meinmusicplayer.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.meinmusicplayer.model.AlbumGroup
import com.meinmusicplayer.model.ArtistGroup
import com.meinmusicplayer.ui.AlbumDetailScreen
import com.meinmusicplayer.ui.ArtistDetailScreen
import com.meinmusicplayer.ui.AlbumsScreen
import com.meinmusicplayer.ui.ArtworkCache
import com.meinmusicplayer.ui.CoverVisionScreen
import com.meinmusicplayer.ui.LyricsScreen
import com.meinmusicplayer.ui.MeinActions
import com.meinmusicplayer.ui.MeinColors
import com.meinmusicplayer.ui.MeinPlayerRoot
import com.meinmusicplayer.ui.MeinPlayerTheme
import com.meinmusicplayer.ui.PlayerScreen
import com.meinmusicplayer.ui.SettingsScreen
import com.meinmusicplayer.ui.HideStatusBarRow
import com.meinmusicplayer.ui.SectionHeader
import com.meinmusicplayer.ui.SongsScreen
import com.meinmusicplayer.ui.SplashScreen
import com.meinmusicplayer.ui.SpecDetailContent
import com.meinmusicplayer.ui.AudioAnalysisScreen
import com.meinmusicplayer.ui.SpecCache
import com.github.takahirom.roborazzi.captureRoboImage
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
    fun splash() {
        captureRoboImage("$OUT/00-splash.png") {
            Frame { SplashScreen(onSkip = {}, animate = false) }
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
                SongsScreen(repository, player, settings, ArtworkCache(repository), SpecCache(repository), actions)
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
    fun artistDetail() {
        val tracks = FakeData.tracks.filter { it.artist == "周杰倫" }
        val artist = ArtistGroup("周杰倫", "周杰倫", "Jay Chou", tracks, 2)
        captureRoboImage("$OUT/17-artist-detail.png") {
            Frame {
                ArtistDetailScreen(artist, repository, player, ArtworkCache(repository), SpecCache(repository), actions) {}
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
    fun playerLyricsTranslation() {
        // Current line + translation sub-line; chorus marker on waveform.
        captureRoboImage("$OUT/18-player-lyrics-translation.png") {
            Frame {
                PlayerScreen(repository, player, settings, ArtworkCache(repository), SpecCache(repository), actions) {}
            }
        }
    }

    @Test
    fun playerLyricsTwoLine() {
        // No translation/transliteration: current + next line.
        val plainRepository = FakeRepository(lyricsOverride = FakeData.lyricsPlain)
        captureRoboImage("$OUT/19-player-lyrics-two-line.png") {
            Frame {
                PlayerScreen(plainRepository, player, settings, ArtworkCache(plainRepository), SpecCache(plainRepository), actions) {}
            }
        }
    }


    @Test
    fun playerLongTitle() {
        val longTrack = FakeData.tracks[0].copy(title = "最愛演唱會 with 陳奕迅 (Live Version)")
        val longPlayer = FakePlayer(firstTrack = longTrack)
        captureRoboImage("$OUT/23-player-long-title.png") {
            Frame {
                PlayerScreen(repository, longPlayer, settings, ArtworkCache(repository), SpecCache(repository), actions) {}
            }
        }
    }

    @Test
    fun lyricsControlsHidden() {
        captureRoboImage("$OUT/24-lyrics-controls-hidden.png") {
            Frame {
                LyricsScreen(repository, player, settings, ArtworkCache(repository), actions, onClose = {}, animateGradient = false, initialControlsVisible = false)
            }
        }
    }

    @Test
    fun dacOutput() {
        captureRoboImage("$OUT/20-dac-output.png") {
            Frame {
                Column(Modifier.fillMaxSize().padding(20.dp)) {
                    Text("設定 · 輸出", color = MeinColors.TextPrimary)
                    com.meinmusicplayer.ui.DacOutputSection()
                }
            }
        }
    }

    @Test
    fun audioFx() {
        captureRoboImage("$OUT/27-audio-fx.png") {
            Frame {
                Column(Modifier.fillMaxSize().padding(20.dp)) {
                    Text("設定 · 輸出與音效", color = MeinColors.TextPrimary)
                    com.meinmusicplayer.ui.DacOutputSection()
                    com.meinmusicplayer.ui.AudioFxSection()
                }
            }
        }
    }

    @Test
    fun qualityPicker() {
        val current = FakeData.tracks[0]
        val versions = listOf(
            current,
            current.copy(
                id = "1-flac16", album = "依然范特西", fileName = "01 夜的第七章.flac",
                folder = "Music/周杰倫/依然范特西 FLAC", sizeBytes = 24_000_000,
                spec = com.meinmusicplayer.model.AudioSpec(
                    "FLAC", "FLAC", 44100, 16, 2, null, true, false, false,
                ),
            ),
            current.copy(
                id = "1-aac", album = "依然范特西 - Single", fileName = "夜的第七章.m4a",
                folder = "Music/周杰倫/Single", sizeBytes = 7_400_000,
                spec = com.meinmusicplayer.model.AudioSpec(
                    "AAC", "M4A", 48000, null, 2, 256, false, false, false,
                ),
            ),
            current.copy(
                id = "1-atmos", album = "依然范特西（Dolby Atmos）",
                fileName = "01 夜的第七章 Atmos.m4a",
                folder = "Music/周杰倫/Atmos", sizeBytes = 18_000_000,
                spec = com.meinmusicplayer.model.AudioSpec(
                    "E-AC-3", "M4A", 48000, null, 6, 768, false, true, false,
                ),
            ),
        )
        captureRoboImage("$OUT/21-quality-picker.png") {
            Frame {
                Box(Modifier.fillMaxSize()) {
                    PlayerScreen(
                        repository, player, settings, ArtworkCache(repository),
                        SpecCache(repository), actions, onClose = {},
                    )
                    Box(
                        Modifier.align(androidx.compose.ui.Alignment.Center)
                            .padding(horizontal = 24.dp)
                            .background(
                                MeinColors.Surface,
                                androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
                            )
                            .padding(20.dp),
                    ) {
                        Column {
                            Text(
                                "選擇音質", color = MeinColors.TextPrimary,
                            )
                            com.meinmusicplayer.ui.QualityPickerContent(
                                current, versions,
                            ) {}
                        }
                    }
                }
            }
        }
    }

    @Test
    fun playerMenu() {
        // DropdownMenu popup needs app resources Robolectric lacks here;
        // render the real menu items as an overlay card for the mockup.
        captureRoboImage("$OUT/16-player-menu.png") {
            Frame {
                Box(Modifier.fillMaxSize()) {
                    PlayerScreen(
                        repository, player, settings, ArtworkCache(repository),
                        SpecCache(repository), actions, onClose = {},
                    )
                    Box(
                        Modifier.align(androidx.compose.ui.Alignment.BottomEnd)
                            .padding(end = 20.dp, bottom = 190.dp)
                            .width(240.dp)
                            .background(
                                MeinColors.Surface,
                                androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                            )
                            .padding(vertical = 4.dp),
                    ) {
                        com.meinmusicplayer.ui.PlayerMenuItems(FakeData.tracks[0], actions) {}
                    }
                }
            }
        }
    }

    @Test
    fun lyrics() {
        captureRoboImage("$OUT/06-lyrics.png") {
            Frame { LyricsScreen(repository, player, settings, ArtworkCache(repository), onClose = {}, animateGradient = false) }
        }
    }

    @Test
    fun lyricsPronunciation() {
        captureRoboImage("$OUT/11-lyrics-pronunciation.png") {
            Frame { LyricsScreen(repository, player, settings, ArtworkCache(repository), onClose = {}, animateGradient = false) }
        }
    }

    @Test
    fun lyricsPronunciationMenu() {
        captureRoboImage("$OUT/12-lyrics-pronunciation-menu.png") {
            Frame {
                LyricsScreen(
                    repository, player, settings, ArtworkCache(repository),
                    onClose = {}, animateGradient = false, initialLyricMenuExpanded = true,
                )
            }
        }
    }

    @Test
    fun lyricsOffsetMenu() {
        val offsetSettings = FakeSettings(
            mapOf(com.meinmusicplayer.model.LYRIC_OFFSET_GLOBAL_KEY to 500L)
        )
        captureRoboImage("$OUT/25-lyrics-offset-menu.png") {
            Frame {
                LyricsScreen(
                    repository, player, offsetSettings, ArtworkCache(repository),
                    onClose = {}, animateGradient = false, initialLyricMenuExpanded = true,
                )
            }
        }
    }

    @Test
    fun lyricsFontSizeMenu() {
        captureRoboImage("$OUT/27-lyrics-font-size-menu.png") {
            Frame {
                LyricsScreen(
                    repository, player, FakeSettings(fontScale = 1.2f),
                    ArtworkCache(repository),
                    onClose = {}, animateGradient = false, initialLyricMenuExpanded = true,
                )
            }
        }
    }

    @Test
    fun lyricsSettingsMenu() {
        captureRoboImage("$OUT/32-lyrics-settings-menu.png") {
            Frame {
                LyricsScreen(
                    repository, player, FakeSettings(fontScale = 1.0f),
                    ArtworkCache(repository),
                    onClose = {}, animateGradient = false, initialLyricMenuExpanded = true,
                )
            }
        }
    }

    @Test
    fun mpeghDecoderSettings() {
        captureRoboImage("$OUT/33-mpegh-decoder-settings.png") {
            Frame {
                Column(Modifier.fillMaxSize().padding(20.dp)) {
                    Text("設定 · 360RA 解碼", color = MeinColors.TextPrimary)
                    Spacer(Modifier.height(12.dp))
                    com.meinmusicplayer.ui.MpeghDecoderSection(FakeSettings())
                }
            }
        }
    }

    @Test
    fun songsSortMenu() {
        captureRoboImage("$OUT/28-songs-sort-menu.png") {
            Frame {
                SongsScreen(
                    repository, player, FakeSettings(songSort = "YEAR", songSortDescending = true),
                    ArtworkCache(repository), SpecCache(repository), actions,
                    initialSortMenuOpen = true,
                )
            }
        }
    }

    @Test
    fun playerSpacious() {
        captureRoboImage("$OUT/29-player-spacious.png") {
            Frame {
                PlayerScreen(repository, player, settings, ArtworkCache(repository), SpecCache(repository), actions) {}
            }
        }
    }

    @Test
    fun playerButtonsWaveformSpec() {
        // Mockup: smaller heart/more buttons, waveform moved up, larger
        // spec capsule with more distance from the waveform.
        val track = FakeData.tracks[0].copy(
            title = "你，好不好？",
            artist = "周興哲", artistEn = "Eric Chou",
            album = "你，好不好？ - Single",
            spec = com.meinmusicplayer.model.AudioSpec(
                "MPEG-H", "M4A", 48000, null, 2, 1612, false, false, false,
                is360RA = true,
            ),
        )
        captureRoboImage("$OUT/34-player-buttons-waveform-spec.png") {
            Frame {
                PlayerScreen(
                    repository, FakePlayer(firstTrack = track), settings,
                    ArtworkCache(repository), SpecCache(repository), actions,
                ) {}
            }
        }
    }

    @Test
    fun lyricsSublineCenter() {
        // Mockup: pronunciation/translation sub-lines centre-aligned
        // with the main lyric line.
        captureRoboImage("$OUT/35-lyrics-subline-center.png") {
            Frame {
                LyricsScreen(
                    repository, player, FakeSettings(lyricCenterAlign = true),
                    ArtworkCache(repository),
                    onClose = {}, animateGradient = false,
                )
            }
        }
    }

    @Test
    fun playerFullscreenCover() {
        // Mockup: fullscreen cover backdrop (dynamic first), bottom
        // gradient melting into the control area.
        val track = FakeData.tracks[0].copy(
            title = "燃點 (360 Reality Audio)",
            artist = "胡夏", artistEn = null,
            album = "燃點",
            spec = com.meinmusicplayer.model.AudioSpec(
                "MPEG-H", "M4A", 48000, null, 2, 1618, false, false, false,
                is360RA = true,
            ),
        )
        captureRoboImage("$OUT/36-player-fullscreen-cover.png") {
            Frame {
                PlayerScreen(
                    repository, FakePlayer(firstTrack = track), settings,
                    ArtworkCache(repository), SpecCache(repository), actions,
                    animateWaveform = false,
                ) {}
            }
        }
    }

    @Test
    fun audioAnalysisLibmpegh() {
        // Mockup: 360RA analysis via libmpegh shows 24Bit, not 16Bit.
        val track = FakeData.tracks[0].copy(
            title = "燃點 (360 Reality Audio)",
            artist = "胡夏", artistEn = null,
            album = "燃點",
            spec = com.meinmusicplayer.model.AudioSpec(
                "MPEG-H", "M4A", 48000, null, 2, 1618, false, false, false,
                is360RA = true,
            ),
        )
        captureRoboImage("$OUT/37-audio-analysis-libmpegh.png") {
            Frame { AudioAnalysisScreen(track, repository, onClose = {}) }
        }
    }

    @Test
    fun playerLyricCoverColor() {
        // Mockup 1: player-page lyric colour follows the cover, lyric
        // size follows the shared setting (here 130%).
        val track = FakeData.tracks[0].copy(
            title = "罪過", artist = "陳慧琳", artistEn = "Kelly Chen",
            album = "罪過 - Single",
        )
        val repo = FakeRepository(lyricsOverride = com.meinmusicplayer.model.Lyrics(
            lines = listOf(
                com.meinmusicplayer.model.LyricLine(8000, 12000,
                    "誰人看他都比你更虔誠去愛惜我", null, null),
                com.meinmusicplayer.model.LyricLine(12000, 16000,
                    "誰人看他都比你更在意 還投入得比較多", null, null),
            ), source = "LRC",
        ))
        captureRoboImage("$OUT/38-player-lyric-cover-color.png") {
            Frame {
                PlayerScreen(
                    repo, FakePlayer(firstTrack = track),
                    FakeSettings(fontScale = 1.3f),
                    ArtworkCache(repo), SpecCache(repo), actions,
                    animateWaveform = false,
                ) {}
            }
        }
    }

    @Test
    fun playerControlsBottom() {
        // Mockup 2: control zone anchored to the bottom (no blank band
        // underneath), bigger spectrum, smaller play circle.
        val track = FakeData.tracks[0].copy(
            title = "我愛過你 (360 Reality Audio)",
            artist = "周興哲", artistEn = "Eric Chou",
            album = "我愛過你 - Single",
            spec = com.meinmusicplayer.model.AudioSpec(
                "MPEG-H", "M4A", 48000, null, 2, 1635, false, false, false,
                is360RA = true,
            ),
        )
        val repo = FakeRepository(lyricsOverride = com.meinmusicplayer.model.Lyrics(
            lines = listOf(
                com.meinmusicplayer.model.LyricLine(8000, 12000,
                    "我愛過你 如此幸運遇見最美的你", null,
                    "wo ai guo ni ru ci xing yun yu jian zui mei de ni"),
            ), source = "TTML",
        ))
        captureRoboImage("$OUT/39-player-controls-bottom.png") {
            Frame {
                PlayerScreen(
                    repo, FakePlayer(firstTrack = track), settings,
                    ArtworkCache(repo), SpecCache(repo), actions,
                    animateWaveform = false,
                ) {}
            }
        }
    }

    @Test
    fun playerDynamicAdaptive() {
        // Mockup 3: dynamic-cover adaptive UI (fade starts higher,
        // smaller play circle, bottom icons auto-hidden until tapped,
        // controls anchored low). Video itself is not in the screenshot;
        // the adaptive UI state is forced on.
        val track = FakeData.tracks[0].copy(
            title = "裝置藝術", artist = "徐佳瑩", artistEn = "Lala Hsu",
            album = "聲音的隱喻",
        )
        val repo = FakeRepository(lyricsOverride = com.meinmusicplayer.model.Lyrics(
            lines = listOf(
                com.meinmusicplayer.model.LyricLine(8000, 12000,
                    "把絕情 拖延成最後一顆恆星", null,
                    "ba jue qing tuo yan cheng zui hou yi ke heng xing"),
            ), source = "TTML",
        ))
        captureRoboImage("$OUT/40-player-dynamic-adaptive.png") {
            Frame {
                PlayerScreen(
                    repo, FakePlayer(firstTrack = track), settings,
                    ArtworkCache(repo), SpecCache(repo), actions,
                    animateWaveform = false,
                    initialBottomIconsVisible = false,
                    forceDynamicCoverUi = true,
                ) {}
            }
        }
    }

    @Test
    fun playerLyricsGradientZone() {
        // Mockup (revised): title/singer/album moved UP to the black
        // gradient line; lyrics moved DOWN to just above the spectrum.
        val track = FakeData.tracks[0].copy(
            title = "無答案", artist = "林家謙", artistEn = "Terence Lam",
            album = "ISFP",
        )
        val repo = FakeRepository(lyricsOverride = com.meinmusicplayer.model.Lyrics(
            lines = listOf(
                com.meinmusicplayer.model.LyricLine(8000, 12000,
                    "只敢將不安心裡藏入被窩", null,
                    "幽房釋出的光猶如被蠶食過"),
            ), source = "TTML",
        ))
        captureRoboImage("$OUT/44-player-title-blackline-lyrics-spectrum.png") {
            Frame {
                PlayerScreen(
                    repo, FakePlayer(firstTrack = track), settings,
                    ArtworkCache(repo), SpecCache(repo), actions,
                    animateWaveform = false,
                ) {}
            }
        }
    }

    @Test
    fun playerLowerCoverTone() {
        // Mockup items 1+2+4: title block and lyric/spectrum/control
        // stack moved down (bottom icons hidden collapse, no blank
        // band); gradient delayed into a deep cover tone, not pure black.
        val track = FakeData.tracks[0].copy(
            title = "有色眼鏡 (隱形)", artist = "林家謙", artistEn = null,
            album = "隱形色",
        )
        val repo = FakeRepository(lyricsOverride = com.meinmusicplayer.model.Lyrics(
            lines = listOf(
                com.meinmusicplayer.model.LyricLine(8000, 12000,
                    "不想去證明 人的心 天的陰晴", null,
                    "綠燈太昏黃 我至少不敢冒進"),
            ), source = "TTML",
        ))
        captureRoboImage("$OUT/45-player-lower-cover-tone.png") {
            Frame {
                PlayerScreen(
                    repo, FakePlayer(firstTrack = track), settings,
                    ArtworkCache(repo), SpecCache(repo), actions,
                    animateWaveform = false,
                    initialBottomIconsVisible = false,
                ) {}
            }
        }
    }

    @Test
    fun playerTitleLowerButtonsAligned() {
        // Mockup correction: title block moves further down; heart /
        // more button centres align horizontally with the title line.
        val track = FakeData.tracks[0].copy(
            title = "有色眼鏡 (隱形)", artist = "林家謙", artistEn = null,
            album = "隱形色",
        )
        val repo = FakeRepository(lyricsOverride = com.meinmusicplayer.model.Lyrics(
            lines = listOf(
                com.meinmusicplayer.model.LyricLine(8000, 12000,
                    "不想去證明 人的心 天的陰晴", null,
                    "綠燈太昏黃 我至少不敢冒進"),
            ), source = "TTML",
        ))
        captureRoboImage("$OUT/47-player-title-lower-buttons-aligned.png") {
            Frame {
                PlayerScreen(
                    repo, FakePlayer(firstTrack = track), settings,
                    ArtworkCache(repo), SpecCache(repo), actions,
                    animateWaveform = false,
                    initialBottomIconsVisible = false,
                ) {}
            }
        }
    }

    @Test
    fun playerAtmosBadgeBesideTitle() {
        // Mockup: Dolby Atmos badge beside the title (HR position);
        // spec row keeps only "48kHz 768kbps" + chorus.
        val track = FakeData.tracks[0].copy(
            title = "失去控制", artist = "黃奇斌", artistEn = null,
            album = "虛華的夢想是一支刀",
            spec = com.meinmusicplayer.model.AudioSpec(
                "E-AC-3", "M4A", 48000, null, 6, 768, false, true, false,
            ),
        )
        val repo = FakeRepository(lyricsOverride = com.meinmusicplayer.model.Lyrics(
            lines = listOf(
                com.meinmusicplayer.model.LyricLine(8000, 12000,
                    "想欲來和你變做親情", null,
                    "其實阮兜有錢閣噹噹"),
            ), source = "TTML",
        ))
        captureRoboImage("$OUT/48-player-atmos-badge-title.png") {
            Frame {
                PlayerScreen(
                    repo, FakePlayer(firstTrack = track), settings,
                    ArtworkCache(repo), SpecCache(repo), actions,
                    animateWaveform = false,
                    initialBottomIconsVisible = false,
                ) {}
            }
        }
    }

    @Test
    fun lyricsLongEnglishNoClip() {
        // Mockup item 3: enlarged current line wraps inside the side
        // margins (never past the right edge); header title shrinks
        // to fit instead of being clipped by the star.
        val track = FakeData.tracks[5].copy(
            title = "Hong Kong (feat. 王菲季)", artist = "The Weeknd",
        )
        val repo = FakeRepository(lyricsOverride = com.meinmusicplayer.model.Lyrics(
            lines = listOf(
                com.meinmusicplayer.model.LyricLine(0, 4000, "然後是場空 加上不死的心痛", null, null),
                com.meinmusicplayer.model.LyricLine(4000, 8000, "Still remember when we met", null, null),
                com.meinmusicplayer.model.LyricLine(8000, 12000,
                    "A thing that never started already comes to an end", null, null),
                com.meinmusicplayer.model.LyricLine(12000, 16000,
                    "And I know God would separate us", null, null),
                com.meinmusicplayer.model.LyricLine(16000, 20000,
                    "Anytime it felt this good, it ends in tragic song", null, null),
            ), source = "TTML",
        ))
        captureRoboImage("$OUT/46-lyrics-long-english-no-clip.png") {
            Frame {
                LyricsScreen(
                    repo, FakePlayer(firstTrack = track), settings,
                    ArtworkCache(repo), onClose = {}, animateGradient = false,
                    animateTitleMarquee = false, initialControlsVisible = false,
                )
            }
        }
    }

    @Test
    fun playerAtmosSpecNoEac3() {
        // Mockup: spec capsule drops the E-AC-3 word, keeps
        // "48kHz 768kbps" beside the Dolby Atmos badge.
        val track = FakeData.tracks[0].copy(
            title = "夏之風物語", artist = "林家謙", artistEn = "Terence Lam",
            album = "夏之風物語 - Single",
            spec = com.meinmusicplayer.model.AudioSpec(
                "E-AC-3", "M4A", 48000, null, 6, 768, false, true, false,
            ),
        )
        val repo = FakeRepository(lyricsOverride = com.meinmusicplayer.model.Lyrics(
            lines = listOf(
                com.meinmusicplayer.model.LyricLine(8000, 12000,
                    "吃一口西瓜就活著 踢開小風波", null,
                    "快好好呼吸為仲夏 擦出小花火"),
            ), source = "TTML",
        ))
        captureRoboImage("$OUT/42-player-atmos-spec.png") {
            Frame {
                PlayerScreen(
                    repo, FakePlayer(firstTrack = track), settings,
                    ArtworkCache(repo), SpecCache(repo), actions,
                    animateWaveform = false,
                ) {}
            }
        }
    }

    @Test
    fun settingsCrashLog() {
        // Mockup: Settings 診斷 section, 上次閃退紀錄 always visible.
        captureRoboImage("$OUT/43-settings-crash-log.png") {
            Frame {
                Column(Modifier.fillMaxSize().padding(20.dp)) {
                    Text("設定 · 診斷", color = MeinColors.TextPrimary)
                    Spacer(Modifier.height(12.dp))
                    com.meinmusicplayer.ui.CrashLogSection()
                }
            }
        }
    }

    @Test
    fun trackMenuDelete() {
        val track = FakeData.tracks[0]
        captureRoboImage("$OUT/30-track-menu-delete.png") {
            Frame {
                Box(
                    Modifier.fillMaxSize().background(MeinColors.Background),
                    contentAlignment = androidx.compose.ui.Alignment.BottomCenter,
                ) {
                    com.meinmusicplayer.ui.TrackMenuContent(
                        com.meinmusicplayer.ui.MenuRequest(track, FakeData.tracks, 0),
                        isFavorite = true, artwork = ArtworkCache(repository),
                        onPlay = {}, onPlayNext = {}, onAddToQueue = {},
                        onAddToPlaylist = {}, onFavorite = {}, onSpec = {},
                        onLocate = {},
                    )
                }
            }
        }
    }

    @Test
    fun deleteFileConfirm() {
        captureRoboImage("$OUT/31-delete-file-confirm.png") {
            Frame {
                com.meinmusicplayer.ui.DeleteConfirmContent(
                    track = FakeData.tracks[0], deleteFile = true,
                    onDismiss = {}, onConfirm = {},
                )
            }
        }
    }

    @Test
    fun lyricsLongTitle() {
        val longTrack = FakeData.tracks[0].copy(
            title = "最愛演唱會 with 陳奕迅 (Live Version) 超長歌名跑馬燈測試",
        )
        captureRoboImage("$OUT/26-lyrics-long-title.png") {
            Frame {
                LyricsScreen(
                    repository, FakePlayer(firstTrack = longTrack), settings,
                    ArtworkCache(repository), onClose = {}, animateGradient = false,
                    animateTitleMarquee = false,
                )
            }
        }
    }

    @Test
    fun specDetail() {
        captureRoboImage("$OUT/13-spec-detail.png") {
            Frame {
                Column(
                    Modifier.fillMaxSize().background(MeinColors.Surface)
                        .padding(24.dp)
                ) {
                    Text("歌曲規格詳情", color = MeinColors.TextPrimary)
                    SpecDetailContent(
                        FakeData.tracks[0], FakeData.tracks[0].spec, loading = false, playCount = 42,
                        lastPlayedAtMs = 1766000000000L,
                        tags = com.meinmusicplayer.meta.TrackTags(
                            composer = "周杰倫", comment = "範例註解", releaseDate = "2006-09-05",
                        ),
                        artworkInfo = "1000x1000 JPEG 已嵌入專輯封面 (133402 位元組)",
                        onOpenAnalysis = {},
                    )
                }
            }
        }
    }

    @Test
    fun audioAnalysis() {
        captureRoboImage("$OUT/14-audio-analysis.png") {
            Frame { AudioAnalysisScreen(FakeData.tracks[0], repository, onClose = {}) }
        }
    }

    @Test
    fun audioAnalysisBottom() {
        captureRoboImage("$OUT/15-audio-analysis-bottom.png") {
            Frame { AudioAnalysisScreen(FakeData.tracks[0], repository, onClose = {}, scrollToBottom = true) }
        }
    }

    @Test
    fun coverVision() {
        captureRoboImage("$OUT/09-cover-vision.png") {
            Frame {
                CoverVisionScreen(repository, ArtworkCache(repository), actions, onClose = {}, onOpenQueue = {})
            }
        }
    }

    @Test
    fun homeCapsule() {
        captureRoboImage("$OUT/10-home-capsule.png") {
            Frame { MeinPlayerRoot(repository, player, settings, animateCoverRotation = false) }
        }
    }


    @Test
    fun analysisLibmpegh32() {
        // Mockup 51: default libmpegh 32Bit analysis label.
        val track = FakeData.tracks[0].copy(
            title = "怎麼了 (360 Reality Audio)", artist = "周興哲",
            artistEn = "Eric Chou", album = "怎麼了",
            spec = com.meinmusicplayer.model.AudioSpec(
                "MPEG-H", "M4A", 48000, null, 2, 1627, false, false, false,
                is360RA = true,
            ),
        )
        captureRoboImage("$OUT/51-analysis-libmpegh-32bit.png") {
            Frame { AudioAnalysisScreen(track, repository, onClose = {}) }
        }
    }

    @Test
    fun playerItunesAdm() {
        // Mockup 52: iTunes purchase AAC + [M] Apple Digital Master mark.
        val track = FakeData.tracks[0].copy(
            title = "拔腿就跑", artist = "徐佳瑩", artistEn = null,
            album = "聲音的隱喻",
            spec = com.meinmusicplayer.model.AudioSpec(
                "AAC", "M4A", 44100, null, 2, 256, false, false, false,
                isItunesPurchase = true, isAppleDigitalMaster = true,
            ),
        )
        captureRoboImage("$OUT/52-player-itunes-adm.png") {
            Frame {
                PlayerScreen(
                    repository, FakePlayer(firstTrack = track), settings,
                    ArtworkCache(repository), SpecCache(repository), actions,
                    animateWaveform = false,
                ) {}
            }
        }
    }

    @Test
    fun playerOutputLineKnob() {
        // Mockup 53: output-vs-file line + round progress knob.
        val track = FakeData.tracks[0].copy(
            title = "有色眼鏡 (隱形)", artist = "林家謙", artistEn = null,
            album = "隱形色",
        )
        captureRoboImage("$OUT/53-player-output-line-knob.png") {
            Frame {
                PlayerScreen(
                    repository, FakePlayer(firstTrack = track), settings,
                    ArtworkCache(repository), SpecCache(repository), actions,
                    animateWaveform = false,
                ) {}
            }
        }
    }

    @Test
    fun playerLayout55() {
        // Mockup 55: redistributed portrait spacing, spec + output capsules.
        val track = FakeData.tracks[0].copy(
            title = "萬一你是個好人", artist = "林家謙", artistEn = null,
            album = "萬一你是個好人 - Single",
            spec = com.meinmusicplayer.model.AudioSpec(
                "ALAC", "M4A", 48000, 24, 2, 1757, true, false, false,
            ),
        )
        com.meinmusicplayer.playback.DacOutput.setStatusForTest("已路由至 USB DAC")
        try {
            captureRoboImage("$OUT/55-player-layout.png") {
                Frame {
                    PlayerScreen(
                        repository, FakePlayer(firstTrack = track), settings,
                        ArtworkCache(repository), SpecCache(repository), actions,
                        animateWaveform = false,
                    ) {}
                }
            }
        } finally {
            com.meinmusicplayer.playback.DacOutput.setStatusForTest("")
        }
    }

    @Test
    fun playerCoverBlend56() {
        // Mockup 56: dynamic cover full-bleed, bottom melts through
        // eased cover-tone stops into the blurred colour extension;
        // artwork itself stays sharp, no seam.
        val track = FakeData.tracks[0].copy(
            title = "燃點 (360 Reality Audio)", artist = "胡夏", artistEn = null,
            album = "燃點",
            spec = com.meinmusicplayer.model.AudioSpec(
                "MPEG-H", "M4A", 48000, null, 2, 1618, is360RA = true,
            ),
        )
        captureRoboImage("$OUT/56-player-cover-blend.png") {
            Frame {
                PlayerScreen(
                    repository, FakePlayer(firstTrack = track), settings,
                    ArtworkCache(repository), SpecCache(repository), actions,
                    animateWaveform = false,
                ) {}
            }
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

    @Test
    fun landscapeLyricsCoverBlend() {
        // Mockup 49: landscape lyrics, our Mein online effect
        // rewritten compactly — cover full-height left, cover-colour
        // melt to the right, lyrics centred with pronunciation
        // sublines, current line bright, neighbours faded, no seam.
        val track = FakeData.tracks[0].copy(
            title = "拔腿就跑", artist = "徐佳瑩", artistEn = null,
            album = "聲音的隱喻",
        )
        val repository = FakeRepository(lyricsOverride = com.meinmusicplayer.model.Lyrics(
            lines = listOf(
                com.meinmusicplayer.model.LyricLine(0, 4000,
                    "這是第幾次夢見你", "zhe shi di ji ci meng jian ni", null),
                com.meinmusicplayer.model.LyricLine(4000, 8000,
                    "出現在門外的驚喜", "chu xian zai men wai de jing xi", null),
                com.meinmusicplayer.model.LyricLine(8000, 12000,
                    "現實生活 多少歡慶笑語",
                    "xian shi sheng huo duo shao huan qing xiao yu", null),
                com.meinmusicplayer.model.LyricLine(12000, 16000,
                    "都激不起的漣漪", "dou ji bu qi de lian yi", null),
                com.meinmusicplayer.model.LyricLine(16000, 20000,
                    "不至於真的去追尋", "bu zhi yu zhen de qu zhui xun", null),
                com.meinmusicplayer.model.LyricLine(20000, 24000,
                    "其實像水火的距離", "qi shi xiang shui huo de ju li", null),
            ), source = "TTML",
        ))
        captureRoboImage("$OUT/49-landscape-lyrics-cover-blend.png") {
            MeinPlayerTheme {
                Box(Modifier.fillMaxSize().background(MeinColors.Background)) {
                    LyricsScreen(
                        repository, FakePlayer(firstTrack = track),
                        FakeSettings(fontScale = 0.85f),
                        ArtworkCache(repository), onClose = {},
                        animateGradient = false, animateTitleMarquee = false,
                        initialControlsVisible = false,
                    )
                }
            }
        }
    }

    @Test
    fun hideStatusBar() {
        // Mockup 50: 設定「顯示 → 隱藏通知欄」開關（已開啟）＋
        // 播放頁隱藏狀態列後沉浸畫面（封面直達頂部、無時間/電量列）。
        val repository = FakeRepository()
        val actions = MeinActions(
            openAlbum = {}, openArtist = {}, openFolder = { _, _ -> }, openPlaylist = {},
            trackMenu = { _, _, _ -> }, showSpec = {}, addToPlaylist = {},
            showSleepTimer = {}, scanMedia = {}, pickFolder = {}, rescanFolder = {},
            importM3u = {}, exportPlaylist = { _, _ -> }, createPlaylist = {},
            deletePlaylist = {}, openPlayer = {}, openLyrics = {}, openQueue = {},
        )
        captureRoboImage("$OUT/50-hide-status-bar.png") {
            MeinPlayerTheme {
                Row(Modifier.fillMaxSize().background(MeinColors.Background)) {
                    Column(
                        Modifier.weight(1f).fillMaxHeight()
                            .padding(horizontal = 24.dp, vertical = 16.dp)
                    ) {
                        Text("設定", color = MeinColors.TextPrimary)
                        SectionHeader("顯示")
                        HideStatusBarRow(FakeSettings(hideStatusBar = true))
                        Spacer(Modifier.height(12.dp))
                        Text(
                            "開啟後重新啟動 App，全 App 隱藏狀態列沉浸顯示；" +
                                "從螢幕上緣滑動可暫時叫出。",
                            color = MeinColors.TextSecondary,
                        )
                    }
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        PlayerScreen(
                            repository, FakePlayer(),
                            FakeSettings(hideStatusBar = true),
                            ArtworkCache(repository), SpecCache(repository), actions,
                            animateWaveform = false,
                        ) {}
                    }
                }
            }
        }
    }
}

# Mein Player (Beta)

> Beta 版：最新公開版本以 beta 名義發布，功能持續迭代中。

純本地音樂播放器，原生 Kotlin + Jetpack Compose + Media3，從零打造。

## 效果圖

| 播放頁（動態封面） | 歌曲規格詳情 | 音訊分析 |
| --- | --- | --- |
| ![播放頁](docs/screenshots/player-live.gif) | ![規格詳情](docs/screenshots/spec.jpg) | ![音訊分析](docs/screenshots/analysis.jpg) |

| 歌詞設定 | 專輯牆 | 歌曲列表 |
| --- | --- | --- |
| ![歌詞設定](docs/screenshots/lyrics.jpg) | ![專輯牆](docs/screenshots/albums.png) | ![歌曲列表](docs/screenshots/songs.png) |

## 主打功能

1. **純本地零聯網**：不宣告網路權限、無帳號、無插件、無線上功能，播放本地音樂永遠不受網路影響。
2. **真規格音質標示**：ALAC／FLAC／AAC／WAV／AIFF／AC-3／E-AC-3，HR（24-bit 無損）、Dolby Atmos（E-AC-3 JOC 證據）、保真壓縮按檔案真實規格顯示，專輯有什麼音質列什麼；ALAC 走 FFmpeg 軟解。
3. **本地動態封面**：專輯資料夾影片作播放背景，靜態封面大圖不模糊。
4. **歌詞系統**：TTML／LRC／內置歌詞、翻譯與發音副行、滿屏雙指縮放字體、顏色依封面主色。
5. **Duo 自適應介面**：直屏方形封面置中；橫屏／平板左封面漸層、右純歌詞。
6. **手動掃描曲庫**：不自動掃描、定位當前歌曲、列表全部顯示、無「載入更多」。

另含：無縫播放、睡眠定時、收藏／最近播放／播放次數、佇列操作（下一首播放／加入佇列／排序）、本地搜尋與排序、本地歌單與 .m3u 匯入匯出、歌曲規格詳情、桌面小工具。

## 架構

- `model/`：純資料模型與層間介面（LibraryRepository／PlayerController／SettingsStore）
- `data/`：手動掃描（MediaStore＋SAF）、本機持久化、收藏／統計／歌單
- `playback/`：Media3 MediaSessionService＋ExoPlayer，FFmpeg 軟解路徑
- `meta/`：clean-room 容器解析（MP4/FLAC/ID3/WAV/AIFF/Ogg）、歌詞解析、內置封面
- `ui/`：Compose 介面，封面主色驅動的深色沉浸設計
- `widget/`：桌面小工具

## 建置

需要 JDK 17+ 與 Android SDK（platform 35、build-tools 35）。

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=/path/to/android-sdk
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

APK 產出於 `app/build/outputs/apk/release/`，applicationId `com.meinmusicplayer`，僅 arm64-v8a。

## 第三方函式庫

AndroidX（Compose、Media3、Lifecycle、Palette）、Kotlin Coroutines、Guava、
Jellyfin media3-ffmpeg-decoder（FFmpeg 軟解）。各自授權見其專案。

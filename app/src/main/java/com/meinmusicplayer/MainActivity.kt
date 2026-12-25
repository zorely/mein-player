package com.meinmusicplayer

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.meinmusicplayer.data.LibraryRepositoryImpl
import com.meinmusicplayer.data.SettingsStoreImpl
import com.meinmusicplayer.playback.PlayerControllerImpl
import com.meinmusicplayer.playback.UsbDac
import com.meinmusicplayer.ui.MeinPlayerRoot
import com.meinmusicplayer.ui.MeinPlayerTheme

class MainActivity : ComponentActivity() {
    private var playerController: PlayerControllerImpl? = null
    private var unregisterUsbReceiver: (() -> Unit)? = null
    private var hideStatusBar = false

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUsbAttach(intent)
    }

    /** DAC just plugged in (or app opened from the USB chooser). */
    private fun handleUsbAttach(intent: Intent?) {
        val device = UsbDac.attachedDevice(intent) ?: return
        if (UsbDac.isAudioDevice(device)) {
            runCatching { UsbDac.requestPermission(this, device) }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching { enableEdgeToEdge() }
        // 隱藏通知欄：設定持久化，重新啟動後生效（全 App 沉浸，
        // 從邊緣滑動可暫時叫出狀態列）。
        hideStatusBar = runCatching {
            getSharedPreferences("settings", Context.MODE_PRIVATE)
                .getBoolean("hide_status_bar", false)
        }.getOrDefault(false)
        if (hideStatusBar) {
            runCatching {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.systemBarsBehavior =
                    WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                controller.hide(WindowInsetsCompat.Type.statusBars())
            }
        }

        // If the previous run crashed, show the report first instead of
        // walking straight back into the crashing path.
        val previousCrash = CrashLog.read(applicationContext)
        if (previousCrash != null) {
            setContent {
                MeinPlayerTheme {
                    CrashReportScreen(
                        report = previousCrash,
                        onCopy = {
                            runCatching {
                                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE)
                                    as ClipboardManager
                                clipboard.setPrimaryClip(
                                    ClipData.newPlainText("Mein Player 閃退紀錄", previousCrash)
                                )
                            }
                        },
                        onContinue = {
                            // Archive, don't delete: the log stays
                            // readable in Settings → 診斷 afterwards.
                            CrashLog.archive(applicationContext)
                            recreate()
                        },
                    )
                }
            }
            return
        }

        val started = runCatching {
            val repository = LibraryRepositoryImpl(applicationContext)
            val settings = SettingsStoreImpl(applicationContext)
            val controller = PlayerControllerImpl(applicationContext) { track ->
                repository.recordPlay(track.id)
            }
            playerController = controller
            unregisterUsbReceiver = UsbDac.registerPermissionReceiver(this) { _, _ -> }
            handleUsbAttach(intent)
            // Playback connection must never take the UI down with it.
            runCatching { controller.connect() }
            // Restore last song + progress once the library loads.
            Thread {
                runCatching {
                    while (repository.tracks.value.isEmpty()) Thread.sleep(300)
                    runOnUiThread { controller.restoreLastQueue(repository.tracks.value) }
                }
            }.start()
            setContent {
                MeinPlayerTheme {
                    MeinPlayerRoot(
                        repository = repository,
                        player = controller,
                        settings = settings,
                    )
                }
            }
        }
        started.exceptionOrNull()?.let { error ->
            // Startup failure: show it plainly instead of flashing away.
            val report = android.util.Log.getStackTraceString(error)
            setContent {
                MeinPlayerTheme {
                    CrashReportScreen(
                        report = "Mein Player 啟動失敗\n\n$report",
                        onCopy = {
                            runCatching {
                                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE)
                                    as ClipboardManager
                                clipboard.setPrimaryClip(
                                    ClipData.newPlainText("Mein Player 啟動失敗", report)
                                )
                            }
                        },
                        onContinue = { recreate() },
                    )
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && hideStatusBar) {
            runCatching {
                WindowCompat.getInsetsController(window, window.decorView)
                    .hide(WindowInsetsCompat.Type.statusBars())
            }
        }
    }

    override fun onDestroy() {
        runCatching { unregisterUsbReceiver?.invoke() }
        unregisterUsbReceiver = null
        runCatching { playerController?.release() }
        playerController = null
        super.onDestroy()
    }
}

@Composable
private fun CrashReportScreen(
    report: String,
    onCopy: () -> Unit,
    onContinue: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().background(Color.Black)
            .statusBarsPadding().navigationBarsPadding()
            .padding(24.dp),
    ) {
        Text("Mein Player 上次閃退了", color = Color.White, fontSize = 24.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            "把下面這份紀錄複製傳給開發者，就能定位問題。按「繼續」會把紀錄存到設定頁的「診斷」區，再重新進入 App。",
            color = Color(0xFFB8B2D9),
            fontSize = 15.sp,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            report,
            color = Color(0xFFF6F3FF),
            fontSize = 12.sp,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f).fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        )
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = onCopy,
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("複製閃退紀錄") }
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = onContinue,
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("保存紀錄並繼續", color = Color.White) }
    }
}

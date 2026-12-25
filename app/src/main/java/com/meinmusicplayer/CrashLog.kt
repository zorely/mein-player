package com.meinmusicplayer

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Last-resort crash capture: any uncaught exception is written to a
 * private file before the process dies, and the next cold start shows
 * it on a plain error page instead of crashing silently again.
 *
 * Two gaps this also covers:
 * - Continuing past the crash page used to DELETE the only copy, so
 *   the user could never find the log afterwards. It is now archived
 *   and stays readable from Settings （診斷 → 上次閃退紀錄）.
 * - Native crashes (codec .so) and OOM/low-memory kills never reach
 *   the uncaught-exception handler, so no file is written at all.
 *   [lastExitInfo] reads the system's historical exit reasons
 *   (Android 11+) so Settings can still show why the process died.
 */
object CrashLog {
    private const val FILE_NAME = "last-crash.txt"
    private const val ARCHIVE_NAME = "archived-crash.txt"

    fun install(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                File(context.filesDir, FILE_NAME).writeText(
                    "Mein Player 閃退紀錄\n" +
                        "時間：${java.util.Date()}\n" +
                        "Android：${android.os.Build.VERSION.RELEASE} " +
                        "(SDK ${android.os.Build.VERSION.SDK_INT})\n" +
                        "裝置：${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}\n" +
                        "執行緒：${thread.name}\n\n$sw"
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Fresh crash awaiting the cold-start report page, if any. */
    fun read(context: Context): String? = runCatching {
        File(context.filesDir, FILE_NAME)
            .takeIf { it.isFile && it.length() > 0 }
            ?.readText()
    }.getOrNull()

    /** Fresh or archived crash text for the Settings entry. */
    fun readAny(context: Context): String? = read(context) ?: runCatching {
        File(context.filesDir, ARCHIVE_NAME)
            .takeIf { it.isFile && it.length() > 0 }
            ?.readText()
    }.getOrNull()

    /** Move the fresh crash to the archive instead of deleting it. */
    fun archive(context: Context) {
        runCatching {
            val fresh = File(context.filesDir, FILE_NAME)
            if (fresh.isFile) {
                fresh.copyTo(File(context.filesDir, ARCHIVE_NAME), overwrite = true)
                fresh.delete()
            }
        }
    }

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
        runCatching { File(context.filesDir, ARCHIVE_NAME).delete() }
    }

    /**
     * Why the system says this app's process last exited. Covers the
     * deaths the exception handler cannot see: native crash, ANR,
     * low-memory kill. Null when the platform has nothing recorded.
     */
    fun lastExitInfo(context: Context): String? {
        if (android.os.Build.VERSION.SDK_INT < 30) return null
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE)
                as? ActivityManager ?: return null
            val info = am.getHistoricalProcessExitReasons(
                context.packageName, 0, 1,
            ).firstOrNull() ?: return null
            val reason = when (info.reason) {
                ApplicationExitInfo.REASON_CRASH -> "Java/Kotlin 例外閃退"
                ApplicationExitInfo.REASON_CRASH_NATIVE -> "原生程式碼閃退（解碼器 .so）"
                ApplicationExitInfo.REASON_ANR -> "無回應（ANR）"
                ApplicationExitInfo.REASON_LOW_MEMORY -> "記憶體不足被系統結束"
                ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "資源用量過高被系統結束"
                ApplicationExitInfo.REASON_USER_REQUESTED -> "使用者結束"
                ApplicationExitInfo.REASON_USER_STOPPED -> "使用者強制停止"
                ApplicationExitInfo.REASON_EXIT_SELF -> "程式自行結束"
                ApplicationExitInfo.REASON_SIGNALED -> "收到系統訊號結束"
                ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "初始化失敗"
                ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "權限變更"
                ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "相依程序結束"
                ApplicationExitInfo.REASON_OTHER -> "其他"
                else -> "未知（代碼 ${info.reason}）"
            }
            buildString {
                append("上次程序結束原因：").append(reason).append('\n')
                append("時間：").append(java.util.Date(info.timestamp)).append('\n')
                info.description?.takeIf { it.isNotBlank() }?.let {
                    append("系統說明：").append(it).append('\n')
                }
                if (info.pss > 0) append("結束時記憶體 PSS：${info.pss / 1024} MB\n")
                if (info.rss > 0) append("結束時記憶體 RSS：${info.rss / 1024} MB\n")
                append("狀態碼：${info.status}")
            }
        }.getOrNull()
    }
}

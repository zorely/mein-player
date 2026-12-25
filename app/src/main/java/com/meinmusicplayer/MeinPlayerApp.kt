package com.meinmusicplayer

import android.app.Application
import android.content.Context

class MeinPlayerApp : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        // Install as early as possible so even provider/activity
        // startup crashes leave a readable report for next launch.
        CrashLog.install(base)
    }
}

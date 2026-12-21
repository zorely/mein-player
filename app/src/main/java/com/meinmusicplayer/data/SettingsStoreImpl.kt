package com.meinmusicplayer.data

import android.content.Context
import android.content.SharedPreferences
import com.meinmusicplayer.model.SettingsStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Small persisted settings backed by SharedPreferences. Local only.
 */
class SettingsStoreImpl(context: Context) : SettingsStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val _lyricFontScale = MutableStateFlow(
        prefs.getFloat(KEY_LYRIC_FONT_SCALE, 1f).coerceIn(MIN_SCALE, MAX_SCALE)
    )
    override val lyricFontScale: StateFlow<Float> = _lyricFontScale.asStateFlow()

    private val _safFolderLabel = MutableStateFlow(prefs.getString(KEY_SAF_LABEL, null))
    override val safFolderLabel: StateFlow<String?> = _safFolderLabel.asStateFlow()

    override fun setLyricFontScale(scale: Float) {
        val clamped = scale.coerceIn(MIN_SCALE, MAX_SCALE)
        _lyricFontScale.value = clamped
        prefs.edit().putFloat(KEY_LYRIC_FONT_SCALE, clamped).apply()
    }

    override fun setSafFolder(uri: String?, label: String?) {
        _safFolderLabel.value = label
        prefs.edit().apply {
            if (uri == null) remove(KEY_SAF_URI) else putString(KEY_SAF_URI, uri)
            if (label == null) remove(KEY_SAF_LABEL) else putString(KEY_SAF_LABEL, label)
        }.apply()
    }

    override fun safFolderUri(): String? = prefs.getString(KEY_SAF_URI, null)

    private companion object {
        const val PREFS_NAME = "settings"
        const val KEY_LYRIC_FONT_SCALE = "lyric_font_scale"
        const val KEY_SAF_URI = "saf_folder_uri"
        const val KEY_SAF_LABEL = "saf_folder_label"
        const val MIN_SCALE = 0.6f
        const val MAX_SCALE = 2.0f
    }
}

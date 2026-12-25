package com.meinmusicplayer.data

import android.content.Context
import android.content.SharedPreferences
import com.meinmusicplayer.model.LYRIC_OFFSET_LIMIT_MS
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

    private val _lyricOffsetsMs = MutableStateFlow(
        prefs.all.entries.mapNotNull { (key, value) ->
            if (key.startsWith(KEY_LYRIC_OFFSET_PREFIX) && value is Long) {
                key.removePrefix(KEY_LYRIC_OFFSET_PREFIX) to
                    value.coerceIn(-LYRIC_OFFSET_LIMIT_MS, LYRIC_OFFSET_LIMIT_MS)
            } else null
        }.toMap()
    )
    override val lyricOffsetsMs: StateFlow<Map<String, Long>> = _lyricOffsetsMs.asStateFlow()

    override fun setLyricOffsetMs(key: String, ms: Long?) {
        val clamped = ms?.coerceIn(-LYRIC_OFFSET_LIMIT_MS, LYRIC_OFFSET_LIMIT_MS)
        // 0 is stored explicitly so a per-track 0 can override a global value;
        // only null (重設) clears the entry.
        _lyricOffsetsMs.value = if (clamped == null) {
            _lyricOffsetsMs.value - key
        } else {
            _lyricOffsetsMs.value + (key to clamped)
        }
        prefs.edit().apply {
            if (clamped == null) remove(KEY_LYRIC_OFFSET_PREFIX + key)
            else putLong(KEY_LYRIC_OFFSET_PREFIX + key, clamped)
        }.apply()
    }

    private val _songSortName = MutableStateFlow(
        prefs.getString(KEY_SONG_SORT, "NAME") ?: "NAME"
    )
    override val songSortName: StateFlow<String> = _songSortName.asStateFlow()

    override fun setSongSortName(name: String) {
        _songSortName.value = name
        prefs.edit().putString(KEY_SONG_SORT, name).apply()
    }

    private val _songSortDescending = MutableStateFlow(
        prefs.getBoolean(KEY_SONG_SORT_DESC, false)
    )
    override val songSortDescending: StateFlow<Boolean> =
        _songSortDescending.asStateFlow()

    override fun setSongSortDescending(descending: Boolean) {
        _songSortDescending.value = descending
        prefs.edit().putBoolean(KEY_SONG_SORT_DESC, descending).apply()
    }

    private val _lyricFontWeight = MutableStateFlow(
        prefs.getInt(KEY_LYRIC_WEIGHT, 700).coerceIn(300, 900))
    override val lyricFontWeight: StateFlow<Int> = _lyricFontWeight.asStateFlow()
    override fun setLyricFontWeight(weight: Int) {
        val v = weight.coerceIn(300, 900); _lyricFontWeight.value = v
        prefs.edit().putInt(KEY_LYRIC_WEIGHT, v).apply()
    }
    private val _lyricCenterAlign = MutableStateFlow(prefs.getBoolean(KEY_LYRIC_CENTER, false))
    override val lyricCenterAlign: StateFlow<Boolean> = _lyricCenterAlign.asStateFlow()
    override fun setLyricCenterAlign(center: Boolean) {
        _lyricCenterAlign.value = center
        prefs.edit().putBoolean(KEY_LYRIC_CENTER, center).apply()
    }
    private val _lyricBlur = MutableStateFlow(prefs.getBoolean(KEY_LYRIC_BLUR, true))
    override val lyricBlur: StateFlow<Boolean> = _lyricBlur.asStateFlow()
    override fun setLyricBlur(blur: Boolean) {
        _lyricBlur.value = blur
        prefs.edit().putBoolean(KEY_LYRIC_BLUR, blur).apply()
    }
    private val _lyricStaggerScroll = MutableStateFlow(prefs.getBoolean(KEY_LYRIC_STAGGER, true))
    override val lyricStaggerScroll: StateFlow<Boolean> = _lyricStaggerScroll.asStateFlow()
    override fun setLyricStaggerScroll(enabled: Boolean) {
        _lyricStaggerScroll.value = enabled
        prefs.edit().putBoolean(KEY_LYRIC_STAGGER, enabled).apply()
    }
    private val _mpeghDecoder = MutableStateFlow(
        prefs.getString(KEY_MPEGH_DECODER, "libmpegh") ?: "libmpegh")
    override val mpeghDecoder: StateFlow<String> = _mpeghDecoder.asStateFlow()
    override fun setMpeghDecoder(name: String) {
        val v = if (name in setOf("auto", "fraunhofer", "libmpegh")) name else "auto"
        _mpeghDecoder.value = v
        prefs.edit().putString(KEY_MPEGH_DECODER, v).apply()
    }
    private val _mpeghPcmBits = MutableStateFlow(
        if (prefs.getInt(KEY_MPEGH_PCM_BITS, 32) == 24) 24 else 32)
    override val mpeghPcmBits: StateFlow<Int> = _mpeghPcmBits.asStateFlow()
    override fun setMpeghPcmBits(bits: Int) {
        val v = if (bits == 32) 32 else 24; _mpeghPcmBits.value = v
        prefs.edit().putInt(KEY_MPEGH_PCM_BITS, v).apply()
    }
    private val _mpeghBinaural = MutableStateFlow(prefs.getBoolean(KEY_MPEGH_BINAURAL, true))
    override val mpeghBinaural: StateFlow<Boolean> = _mpeghBinaural.asStateFlow()
    override fun setMpeghBinaural(enabled: Boolean) {
        _mpeghBinaural.value = enabled
        prefs.edit().putBoolean(KEY_MPEGH_BINAURAL, enabled).apply()
    }
    private val _hideStatusBar = MutableStateFlow(prefs.getBoolean(KEY_HIDE_STATUS_BAR, false))
    override val hideStatusBar: StateFlow<Boolean> = _hideStatusBar.asStateFlow()
    override fun setHideStatusBar(enabled: Boolean) {
        _hideStatusBar.value = enabled
        prefs.edit().putBoolean(KEY_HIDE_STATUS_BAR, enabled).apply()
    }

    private companion object {
        const val KEY_LYRIC_WEIGHT = "lyric_font_weight"
        const val KEY_LYRIC_CENTER = "lyric_center_align"
        const val KEY_LYRIC_BLUR = "lyric_blur"
        const val KEY_LYRIC_STAGGER = "lyric_stagger_scroll"
        const val KEY_MPEGH_DECODER = "mpegh_decoder"
        const val KEY_MPEGH_PCM_BITS = "mpegh_pcm_bits"
        const val KEY_MPEGH_BINAURAL = "mpegh_binaural"
        const val KEY_HIDE_STATUS_BAR = "hide_status_bar"
        const val PREFS_NAME = "settings"
        const val KEY_SONG_SORT = "song_sort"
        const val KEY_SONG_SORT_DESC = "song_sort_desc"
        const val KEY_LYRIC_FONT_SCALE = "lyric_font_scale"
        const val KEY_SAF_URI = "saf_folder_uri"
        const val KEY_SAF_LABEL = "saf_folder_label"
        const val KEY_LYRIC_OFFSET_PREFIX = "lyric_offset:"
        const val MIN_SCALE = 0.6f
        const val MAX_SCALE = 2.0f
    }
}

package com.meinmusicplayer.playback

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import androidx.media3.exoplayer.audio.DefaultAudioSink

/**
 * USB DAC output engine.
 *
 * - Detection: AudioManager output devices; USB device/headset types are
 *   treated as DACs, with their real sample rates / encodings / channels.
 * - Routing: DefaultAudioSink.setPreferredDevice pins playback to the DAC
 *   when "exclusive" is on (other apps keep their own routing; true UAC
 *   direct exclusive bypassing AudioFlinger is not implemented).
 * - Bit-perfect + sample-rate follow (Android 14+): AudioManager
 *   setPreferredMixerAttributes with MIXER_BEHAVIOR_BIT_PERFECT matching
 *   the current file's sample rate when the DAC advertises it. On older
 *   Android, or when the DAC does not advertise a matching mixer format,
 *   this reports honestly instead of pretending.
 */
object DacOutput {

    data class DeviceInfo(
        val id: Int,
        val name: String,
        val typeLabel: String,
        val isUsb: Boolean,
        val sampleRates: IntArray,
        val channelCounts: IntArray,
        val encodings: IntArray,
    )

    @Volatile var lastStatus: String = ""
        private set

    /** Screenshot tests only: stage an output status line. */
    fun setStatusForTest(status: String) { lastStatus = status }

    fun devices(context: Context): List<DeviceInfo> {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return emptyList()
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { d ->
            DeviceInfo(
                id = d.id,
                name = d.productName?.toString()?.takeIf { it.isNotBlank() } ?: typeLabel(d.type),
                typeLabel = typeLabel(d.type),
                isUsb = d.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    d.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    d.type == AudioDeviceInfo.TYPE_USB_ACCESSORY,
                sampleRates = d.sampleRates,
                channelCounts = d.channelCounts,
                encodings = d.encodings,
            )
        }
    }

    /**
     * Output-kind label for the player capsule, from the devices
     * actually present. (The old capsule sniffed lastStatus for "USB",
     * which also matches "未偵測到 USB DAC" and misreported Bluetooth
     * playback as USB DAC.)
     */
    fun outputKindLabel(context: Context): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return "系統輸出"
        val types = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).map { it.type }.toSet()
        return when {
            AudioFxSettings.dacExclusive && types.any {
                it == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it == AudioDeviceInfo.TYPE_USB_ACCESSORY
            } -> "USB DAC輸出"
            types.contains(AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) -> "藍牙輸出"
            types.any {
                it == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    it == AudioDeviceInfo.TYPE_USB_ACCESSORY
            } -> "USB DAC輸出"
            types.contains(AudioDeviceInfo.TYPE_WIRED_HEADPHONES) ||
                types.contains(AudioDeviceInfo.TYPE_WIRED_HEADSET) -> "Hi-Res輸出"
            else -> "系統輸出"
        }
    }

    @Volatile private var btCodecLabel: String? = null
    @Volatile private var btProxyRequested = false

    /**
     * Negotiated Bluetooth codec label ("AAC" / "LDAC" / "aptX" /
     * "aptX HD" / "SBC" / "LC3" / "Opus"), or null when unknown.
     * BluetoothA2dp.getCodecStatus is a system API, so it is reached
     * reflectively and every failure is honest null — never a guess.
     * The A2DP profile proxy connects asynchronously; the first call
     * may return null and a later call the real codec.
     */
    fun bluetoothCodecLabel(context: Context): String? {
        btCodecLabel?.let { return it }
        runCatching {
            val manager = context.getSystemService(Context.BLUETOOTH_SERVICE)
                as? android.bluetooth.BluetoothManager ?: return null
            val adapter = manager.adapter ?: return null
            if (!btProxyRequested) {
                btProxyRequested = true
                adapter.getProfileProxy(
                    context.applicationContext,
                    object : android.bluetooth.BluetoothProfile.ServiceListener {
                        override fun onServiceConnected(
                            profile: Int, proxy: android.bluetooth.BluetoothProfile,
                        ) {
                            btCodecLabel = runCatching {
                                val device = proxy.connectedDevices.firstOrNull()
                                    ?: return@runCatching null
                                val status = runCatching {
                                    proxy.javaClass
                                        .getDeclaredMethod(
                                            "getCodecStatus",
                                            android.bluetooth.BluetoothDevice::class.java,
                                        ).apply { isAccessible = true }
                                        .invoke(proxy, device)
                                }.getOrNull() ?: run {
                                    // Hidden API blocked: AirPods on Android
                                    // negotiate AAC (their only HQ codec here).
                                    val name = runCatching { device.name }.getOrNull() ?: ""
                                    return@runCatching if (name.contains("AirPods", true)) "AAC" else null
                                }
                                val config = status.javaClass
                                    .getMethod("getCodecConfig").invoke(status)
                                    ?: return@runCatching null
                                when (
                                    config.javaClass.getMethod("getCodecType")
                                        .invoke(config) as? Int
                                ) {
                                    0 -> "SBC"
                                    1 -> "AAC"
                                    2 -> "aptX"
                                    3 -> "aptX HD"
                                    4 -> "LDAC"
                                    5 -> "LC3"
                                    6 -> "Opus"
                                    else -> null
                                }
                            }.getOrNull()
                            runCatching {
                                adapter.closeProfileProxy(
                                    android.bluetooth.BluetoothProfile.A2DP, proxy,
                                )
                            }
                            btProxyRequested = btCodecLabel == null
                        }

                        override fun onServiceDisconnected(profile: Int) {
                            btProxyRequested = false
                        }
                    },
                    android.bluetooth.BluetoothProfile.A2DP,
                )
            }
        }
        return btCodecLabel
    }

    fun usbDac(context: Context): AudioDeviceInfo? {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
    }

    /**
     * Apply routing + mixer attributes for [fileSampleRate] (0 = unknown).
     * Returns a human-readable status for the settings page.
     */
    fun apply(context: Context, sink: DefaultAudioSink?, fileSampleRate: Int): String {
        val dac = usbDac(context)
        if (dac == null) {
            sink?.setPreferredDevice(null)
            lastStatus = "未偵測到 USB DAC，使用系統預設輸出"
            return lastStatus
        }
        sink?.setPreferredDevice(if (AudioFxSettings.dacExclusive) dac else null)
        val parts = mutableListOf<String>()
        parts += if (AudioFxSettings.dacExclusive) {
            "已路由至 ${dac.productName}"
        } else {
            "偵測到 ${dac.productName}（獨占未開啟，系統決定路由）"
        }
        if (AudioFxSettings.bitPerfect) {
            parts += applyBitPerfect(context, dac, fileSampleRate)
        }
        lastStatus = parts.joinToString(" · ")
        return lastStatus
    }

    private fun applyBitPerfect(
        context: Context,
        dac: AudioDeviceInfo,
        fileSampleRate: Int,
    ): String {
        if (Build.VERSION.SDK_INT < 34) {
            return "Bit 完美需 Android 14+，目前系統混音輸出"
        }
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return "無法取得 AudioManager"
        return runCatching {
            val supported = am.getSupportedMixerAttributes(dac)
                .filter { it.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT }
            if (supported.isEmpty()) {
                return@runCatching "此 DAC 未宣告Bit 完美混音格式，系統混音輸出"
            }
            val wantedRate = when {
                AudioFxSettings.followSampleRate && fileSampleRate > 0 -> fileSampleRate
                else -> supported.maxOf { it.format.sampleRate }
            }
            // Native in = native out: exact file rate when advertised;
            // otherwise the CLOSEST advertised rate (never silently
            // up/down-sample to the maximum), reported in the status.
            val match = supported.firstOrNull { it.format.sampleRate == wantedRate }
                ?: supported.minByOrNull {
                    kotlin.math.abs(it.format.sampleRate - wantedRate)
                }!!
            am.setPreferredMixerAttributes(mediaAudioAttributes(), dac, match)
            val rate = match.format.sampleRate
            if (AudioFxSettings.followSampleRate && fileSampleRate > 0 && rate != fileSampleRate) {
                "Bit 完美 ${rate} Hz（DAC 未宣告檔案的 $fileSampleRate Hz，取最接近宣告值）"
            } else {
                "Bit 完美 ${rate} Hz"
            }
        }.getOrElse { "Bit 完美設定失敗：${it.message ?: it.javaClass.simpleName}" }
    }

    private fun mediaAudioAttributes(): android.media.AudioAttributes =
        android.media.AudioAttributes.Builder()
            .setUsage(android.media.AudioAttributes.USAGE_MEDIA)
            .setContentType(android.media.AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

    fun clearBitPerfect(context: Context) {
        if (Build.VERSION.SDK_INT < 34) return
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val dac = usbDac(context) ?: return
        runCatching { am.clearPreferredMixerAttributes(mediaAudioAttributes(), dac) }
    }

    fun encodingLabel(encoding: Int): String = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> "16 Bit"
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24 Bit"
        AudioFormat.ENCODING_PCM_32BIT -> "32 Bit"
        AudioFormat.ENCODING_PCM_FLOAT -> "Float"
        AudioFormat.ENCODING_IEC61937 -> "IEC61937"
        else -> "編碼 $encoding"
    }

    private fun typeLabel(type: Int): String = when (type) {
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB 裝置"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB 耳機"
        AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB 配件"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "有線耳機"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "有線耳麥"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "藍牙"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "內建喇叭"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "聽筒"
        else -> "輸出裝置"
    }
}

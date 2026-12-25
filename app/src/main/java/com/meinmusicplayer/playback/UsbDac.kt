package com.meinmusicplayer.playback

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Build

/**
 * USB host side of DAC support: find USB Audio Class devices and ask
 * the user for USB permission (UsbManager.requestPermission). The
 * manifest declares USB_DEVICE_ATTACHED with res/xml/device_filter
 * (UAC class), so plugging in a DAC offers Mein Player in the system
 * chooser; granting there also grants this permission.
 */
object UsbDac {

    const val ACTION_USB_PERMISSION = "com.meinmusicplayer.USB_PERMISSION"

    data class UsbDacInfo(
        val deviceName: String,
        val productName: String?,
        val hasPermission: Boolean,
    )

    private fun usbManager(context: Context): UsbManager? =
        context.getSystemService(Context.USB_SERVICE) as? UsbManager

    /** True when any interface of the device is USB Audio Class. */
    fun isAudioDevice(device: UsbDevice): Boolean {
        if (device.deviceClass == UsbConstants.USB_CLASS_AUDIO) return true
        for (i in 0 until device.interfaceCount) {
            if (device.getInterface(i).interfaceClass == UsbConstants.USB_CLASS_AUDIO) {
                return true
            }
        }
        return false
    }

    fun audioDevices(context: Context): List<UsbDevice> {
        val manager = usbManager(context) ?: return emptyList()
        return manager.deviceList.values.filter(::isAudioDevice)
    }

    fun info(context: Context): UsbDacInfo? {
        val manager = usbManager(context) ?: return null
        val device = audioDevices(context).firstOrNull() ?: return null
        return UsbDacInfo(
            deviceName = device.deviceName,
            productName = runCatching { device.productName }.getOrNull(),
            hasPermission = manager.hasPermission(device),
        )
    }

    /**
     * Ask for USB permission for the first attached UAC device that
     * lacks it. Returns false when there is nothing to ask for.
     */
    fun requestPermission(context: Context): Boolean {
        val manager = usbManager(context) ?: return false
        val device = audioDevices(context).firstOrNull { !manager.hasPermission(it) }
            ?: return false
        requestPermission(context, device)
        return true
    }

    fun requestPermission(context: Context, device: UsbDevice) {
        val manager = usbManager(context) ?: return
        if (manager.hasPermission(device)) return
        val intent = Intent(ACTION_USB_PERMISSION).setPackage(context.packageName)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
        val pending = PendingIntent.getBroadcast(context, 0, intent, flags)
        manager.requestPermission(device, pending)
    }

    /**
     * Register a receiver for the permission result; call the returned
     * lambda to unregister. [onResult] receives (granted, deviceName).
     */
    fun registerPermissionReceiver(
        context: Context,
        onResult: (Boolean, String?) -> Unit,
    ): () -> Unit {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action != ACTION_USB_PERMISSION) return
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                val device: UsbDevice? = if (Build.VERSION.SDK_INT >= 33) {
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
                }
                onResult(granted, device?.deviceName)
            }
        }
        val filter = IntentFilter(ACTION_USB_PERMISSION)
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        return { runCatching { context.unregisterReceiver(receiver) } }
    }

    /** Device carried by a USB_DEVICE_ATTACHED intent, if any. */
    fun attachedDevice(intent: Intent?): UsbDevice? {
        if (intent?.action != UsbManager.ACTION_USB_DEVICE_ATTACHED) return null
        return if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE, UsbDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(UsbManager.EXTRA_DEVICE)
        }
    }
}

package com.andrewdebug.astraly.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaRouter
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import com.andrewdebug.astraly.data.SoundRoute
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow

// Observe for active reports or opted-in profiles. Connected devices alone do not establish the music route.
@RequiresApi(33)
internal suspend fun observeRoutes(context: Context, route: MutableStateFlow<SoundRoute?>) {
    val manager = context.getSystemService(AudioManager::class.java) ?: return
    val router = context.getSystemService(MediaRouter::class.java)
    val handler = Handler(Looper.getMainLooper())
    val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()

    val refresh = Runnable {
        val device = try { manager.getAudioDevicesForAttributes(attributes).singleOrNull() }
            catch (_: RuntimeException) { null }
        route.value = when (device?.type) {
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER, AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE -> SoundRoute.SPEAKER
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> SoundRoute.WIRED
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
            AudioDeviceInfo.TYPE_BLE_HEADSET, AudioDeviceInfo.TYPE_BLE_SPEAKER -> SoundRoute.BLUETOOTH
            AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_ACCESSORY, AudioDeviceInfo.TYPE_USB_HEADSET -> SoundRoute.USB
            else -> null
        }
    }
    var closed = false
    fun changed() {
        if (closed) return
        handler.removeCallbacks(refresh)
        handler.postDelayed(refresh, 350)
    }
    val devices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = changed()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = changed()
    }
    val routes = object : MediaRouter.SimpleCallback() {
        override fun onRouteSelected(router: MediaRouter, type: Int, info: MediaRouter.RouteInfo) = changed()
        override fun onRouteUnselected(router: MediaRouter, type: Int, info: MediaRouter.RouteInfo) = changed()
    }
    try {
        manager.registerAudioDeviceCallback(devices, handler)
        router?.addCallback(MediaRouter.ROUTE_TYPE_LIVE_AUDIO, routes)
        refresh.run()
        awaitCancellation()
    } finally {
        closed = true
        runCatching { manager.unregisterAudioDeviceCallback(devices) }
        runCatching { router?.removeCallback(routes) }
        handler.removeCallbacks(refresh)
        route.value = null
    }
}

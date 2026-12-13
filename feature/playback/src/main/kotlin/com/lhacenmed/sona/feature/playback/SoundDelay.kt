package com.lhacenmed.sona.feature.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.lhacenmed.sona.core.common.di.ApplicationScope
import com.lhacenmed.sona.core.datastore.VideoSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Android moves the sound a moment after a device comes or goes. */
private const val REROUTE_MS = 1_000L

/** What sound comes out of, the most particular first: where Android does not say, it plays to the first there is. */
private val OutputTypes = listOf(
    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
    AudioDeviceInfo.TYPE_USB_HEADSET,
    AudioDeviceInfo.TYPE_USB_DEVICE,
    AudioDeviceInfo.TYPE_WIRED_HEADSET,
    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
    AudioDeviceInfo.TYPE_HDMI,
    AudioDeviceInfo.TYPE_BUILTIN_SPEAKER,
)

/**
 * How much later than the picture videos' sound is heard - earlier while negative: what a headset's own lag is made up for
 * with. Each output - a headset, the phone's speaker - has its own, taken up as the sound moves to it.
 */
@Singleton
class SoundDelay @Inject constructor(
    @ApplicationContext context: Context,
    private val settings: VideoSettings,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var output = currentOutput()

    private val _delayMs = MutableStateFlow(settings.soundDelays.value[output] ?: 0L)
    val delayMs: StateFlow<Long> = _delayMs.asStateFlow()

    init {
        audioManager.registerAudioDeviceCallback(
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = followOutput()
                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = followOutput()
            },
            handler,
        )
    }

    /** Gives the current output [delayMs], at once - stored after, so a held button's steps each build on the last. */
    fun set(delayMs: Long) {
        _delayMs.value = delayMs.coerceIn(-MAX_MS, MAX_MS)
        val delay = _delayMs.value
        val device = output
        scope.launch { settings.setSoundDelay(device, delay) }
    }

    /** Takes up the delay of whatever the sound comes out of now - which the system's own output switcher changes unannounced. */
    fun refresh() {
        val now = currentOutput()
        if (now == output) return
        output = now
        _delayMs.value = settings.soundDelays.value[now] ?: 0L
    }

    private fun followOutput() {
        refresh()
        handler.postDelayed(::refresh, REROUTE_MS)
    }

    /** The output videos play to, by its kind and name. */
    private fun currentOutput(): String {
        val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            audioManager.getAudioDevicesForAttributes(VideoSound).firstOrNull()
        } else {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            OutputTypes.firstNotNullOfOrNull { type -> devices.firstOrNull { it.type == type } }
        }
        return device?.let { "${it.type}:${it.productName}" }.orEmpty()
    }

    companion object {
        /** The furthest the sound can be moved either way: past any headset's lag, and any file's. */
        const val MAX_MS = 2_000L

        private val VideoSound = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
            .build()
    }
}

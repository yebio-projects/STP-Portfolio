package service

import korlibs.audio.sound.PlaybackParameters
import korlibs.audio.sound.Sound
import korlibs.audio.sound.SoundChannel
import korlibs.audio.sound.infinitePlaybackTimes
import korlibs.audio.sound.playing
import korlibs.audio.sound.readSound
import korlibs.io.file.std.resourcesVfs
import kotlinx.coroutines.SupervisorJob
import utils.Constants

object SoundEffects {
    private const val CLICK_SOUND_COOLDOWN_MS = 120L

    private enum class Effect(val path: String) {
        CONGESTION_WARNING("sounds/horn.wav"),
        DEADLOCK("sounds/deadlock.wav"),
        CLICK("sounds/click.wav"),
        SUCCESS("sounds/success.wav")
    }

    private val sounds = mutableMapOf<Effect, Sound>()
    private var loaded = false
    private var congestionWarningChannel: SoundChannel? = null
    private var lastClickSoundAtMillis = 0L

    suspend fun load() {
        if (loaded) return
        loaded = true

        Effect.entries.forEach { effect ->
            runCatching {
                resourcesVfs[effect.path].readSound()
            }.onSuccess { sound ->
                sounds[effect] = sound
            }.onFailure { cause ->
                if (Constants.DEBUG_SIMULATION) println("[SoundEffects] Could not load ${effect.path}: ${cause.message}")
            }
        }
    }

    fun playClick() {
        val now = System.currentTimeMillis()
        if (now - lastClickSoundAtMillis < CLICK_SOUND_COOLDOWN_MS) return
        lastClickSoundAtMillis = now
        playOneShot(Effect.CLICK)
    }

    fun playDeadlock() = playOneShot(Effect.DEADLOCK)

    fun playSuccess() = playOneShot(Effect.SUCCESS)

    fun startCongestionWarning(volume: Double) {
        if (!Constants.soundEffectsEnabled) return

        val sound = sounds[Effect.CONGESTION_WARNING] ?: return
        val normalizedVolume = volume.coerceIn(0.0, 1.0)
        val currentChannel = congestionWarningChannel

        if (currentChannel != null && currentChannel.playing) {
            currentChannel.volume = normalizedVolume
            return
        }

        congestionWarningChannel = sound.play(
            sound.defaultCoroutineContext + SupervisorJob(),
            PlaybackParameters(
                times = infinitePlaybackTimes,
                volume = normalizedVolume
            )
        )
    }

    fun stopCongestionWarning() {
        congestionWarningChannel?.stop()
        congestionWarningChannel = null
    }

    fun stopAll() {
        stopCongestionWarning()
    }

    fun setEnabled(enabled: Boolean) {
        Constants.soundEffectsEnabled = enabled
        if (!enabled) stopAll()
    }

    fun isEnabled(): Boolean = Constants.soundEffectsEnabled

    private fun playOneShot(effect: Effect) {
        if (!Constants.soundEffectsEnabled) return

        val sound = sounds[effect] ?: return
        sound.play(sound.defaultCoroutineContext + SupervisorJob())
    }
}

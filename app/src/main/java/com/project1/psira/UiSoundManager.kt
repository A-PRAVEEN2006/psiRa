package com.project1.psira

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool
import android.util.Log
import androidx.core.content.edit
import java.util.concurrent.ConcurrentHashMap

/**
 * Centralized tactile UI sound engine backed by SoundPool.
 *
 * - Plays minimal, crisp WAV assets from res/raw/
 * - Respects system ringer mode (plays only when RINGER_MODE_NORMAL)
 * - Controlled by master toggle & volume slider stored in "PsiRaPrefs"
 */
object UiSoundManager {

    private const val TAG = "UiSoundManager"
    private const val PREFS_NAME = "PsiRaPrefs"
    const val KEY_ENABLED = "UI_SOUNDS_ENABLED"
    const val KEY_VOLUME = "UI_SOUNDS_VOLUME"
    const val DEFAULT_VOLUME = 0.6f

    enum class UiSound(val resId: Int) {
        TAP(R.raw.ui_tap),
        TOGGLE_ON(R.raw.ui_toggle_on),
        TOGGLE_OFF(R.raw.ui_toggle_off),

        MSG_SENT(R.raw.ui_msg_sent),
        MSG_RECEIVED(R.raw.ui_msg_received),
        REPLY_TICK(R.raw.ui_reply_tick),
        ERROR(R.raw.ui_error),

        KEY_CLICK(R.raw.ui_key_click),
        VAULT_UNLOCK(R.raw.ui_vault_unlock),
        VAULT_LOCK(R.raw.ui_vault_lock),

        CALL_DIAL(R.raw.ui_call_dial),
        CALL_CONNECT(R.raw.ui_call_connect),
        CALL_MUTE(R.raw.ui_call_mute),
        CALL_END(R.raw.ui_call_end),

        GAME_POP(R.raw.ui_game_pop),
        GAME_CLEAR(R.raw.ui_game_clear),
        GAME_OVER(R.raw.ui_game_over)
    }

    @Volatile
    private var appContext: Context? = null
    @Volatile
    private var soundPool: SoundPool? = null
    private val sampleIds = ConcurrentHashMap<UiSound, Int>()
    private val loadedIds = ConcurrentHashMap.newKeySet<Int>()

    @Synchronized
    fun init(context: Context) {
        if (soundPool != null) return
        val ctx = context.applicationContext
        appContext = ctx
        try {
            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()

            val pool = SoundPool.Builder()
                .setMaxStreams(6)
                .setAudioAttributes(attrs)
                .build()

            pool.setOnLoadCompleteListener { _, sampleId, status ->
                if (status == 0) {
                    loadedIds.add(sampleId)
                }
            }

            soundPool = pool
            for (sound in UiSound.entries) {
                sampleIds[sound] = pool.load(ctx, sound.resId, 1)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to initialize SoundPool: ${e.message}")
        }
    }

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putBoolean(KEY_ENABLED, enabled)
        }
    }

    fun getVolume(context: Context): Float =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_VOLUME, DEFAULT_VOLUME)
            .coerceIn(0f, 1f)

    fun setVolume(context: Context, volume: Float) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit {
            putFloat(KEY_VOLUME, volume.coerceIn(0f, 1f))
        }
    }

    fun play(sound: UiSound) {
        val ctx = appContext ?: return
        play(ctx, sound)
    }

    fun play(context: Context, sound: UiSound, ignoreEnabled: Boolean = false) {
        try {
            if (soundPool == null) init(context)
            val pool = soundPool ?: return
            if (!ignoreEnabled && !isEnabled(context)) return

            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (audioManager != null && audioManager.ringerMode != AudioManager.RINGER_MODE_NORMAL) {
                return
            }

            val sampleId = sampleIds[sound] ?: return
            if (!loadedIds.contains(sampleId)) return

            val vol = getVolume(context)
            if (vol <= 0f) return
            pool.play(sampleId, vol, vol, 1, 0, 1.0f)
        } catch (e: Exception) {
            Log.w(TAG, "Error playing ${sound.name}: ${e.message}")
        }
    }

    fun playToggle(context: Context, enabled: Boolean) {
        play(context, if (enabled) UiSound.TOGGLE_ON else UiSound.TOGGLE_OFF)
    }

    fun release() {
        try {
            soundPool?.release()
        } catch (_: Exception) {
        } finally {
            soundPool = null
            sampleIds.clear()
            loadedIds.clear()
        }
    }
}

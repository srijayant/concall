package com.aiconference.app.audio

import android.content.Context
import android.media.AudioManager
import android.util.Log

/**
 * Builds the AudioManager WebView uses for playback focus.
 *
 * Returns null when the platform constructor cannot be called. Tiles then
 * keep Chromium's default, and only one tile stays audible at a time.
 */
object SharedPlayback {
    private const val TAG = "SharedPlayback"

    fun create(context: Context): AudioManager? = runCatching {
        exemptAudioManagerConstructor()
        val real = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val type = Class.forName("com.aiconference.app.audio.MixingAudioManager")
        val ctor = type.getConstructor(Context::class.java, AudioManager::class.java)
        ctor.newInstance(context.applicationContext, real) as AudioManager
    }.onFailure {
        Log.w(TAG, "Tiles will pause each other: shared playback is unavailable", it)
    }.getOrNull()

    /**
     * The AudioManager constructor is public on the phone and absent from the
     * public SDK. Asking for it through reflection, from a reflected call,
     * is what lets this process call it on current Android.
     */
    private fun exemptAudioManagerConstructor() {
        runCatching {
            val forName = Class::class.java.getDeclaredMethod("forName", String::class.java)
            val getDeclaredMethod = Class::class.java.getDeclaredMethod(
                "getDeclaredMethod",
                String::class.java,
                arrayOf<Class<*>>()::class.java,
            )
            val vmRuntime = forName.invoke(null, "dalvik.system.VMRuntime") as Class<*>
            val getRuntime = getDeclaredMethod.invoke(vmRuntime, "getRuntime", null) as java.lang.reflect.Method
            val setExemptions = getDeclaredMethod.invoke(
                vmRuntime,
                "setHiddenApiExemptions",
                arrayOf(Array<String>::class.java),
            ) as java.lang.reflect.Method
            val runtime = getRuntime.invoke(null)
            setExemptions.invoke(runtime, arrayOf(arrayOf("Landroid/media/AudioManager;")))
        }
    }
}

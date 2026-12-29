package com.aiconference.app.turns

/**
 * Ends a turn only after the current reply has actually been heard and then
 * gone quiet. A tile that has not started speaking does not get skipped just
 * because it has nothing to say yet, and a short dip in the middle of a reply
 * does not count as the end.
 */
class SilenceGate(
    private val speakThreshold: Float = 0.02f,
    private val speakMs: Long = 400,
    private val silenceMs: Long = 1400,
) {
    var heardSpeech: Boolean = false
        private set

    private var speechAccum = 0L
    private var silenceAccum = 0L

    fun reset() {
        heardSpeech = false
        speechAccum = 0
        silenceAccum = 0
    }

    /** Returns true once, when the reply has ended. */
    fun onLevel(level: Float, dtMs: Long): Boolean {
        if (level >= speakThreshold) {
            speechAccum += dtMs
            silenceAccum = 0
            if (speechAccum >= speakMs) heardSpeech = true
            return false
        }
        if (!heardSpeech) return false
        silenceAccum += dtMs
        return silenceAccum >= silenceMs
    }
}

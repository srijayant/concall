package android.media;

import android.content.Context;

/**
 * Compile-only stand-in. The real constructor is public on the phone and
 * hidden from the SDK stub, so the app subclass is compiled against this
 * class and runs against the platform class. Not packaged in the apk.
 */
public class AudioManager {
    public static final int AUDIOFOCUS_REQUEST_GRANTED = 1;

    public AudioManager(Context context) {}

    public int requestAudioFocus(AudioFocusRequest focusRequest) {
        return 0;
    }

    public int abandonAudioFocusRequest(AudioFocusRequest focusRequest) {
        return 0;
    }

    public int requestAudioFocus(OnAudioFocusChangeListener listener, int streamType, int durationHint) {
        return 0;
    }

    public int abandonAudioFocus(OnAudioFocusChangeListener listener) {
        return 0;
    }

    public interface OnAudioFocusChangeListener {
        void onAudioFocusChange(int focusChange);
    }
}

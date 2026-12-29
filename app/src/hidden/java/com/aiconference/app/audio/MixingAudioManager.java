package com.aiconference.app.audio;

import android.content.Context;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;

import java.util.IdentityHashMap;

/**
 * Lets every tile keep playing when another tile starts talking.
 *
 * Chromium asks for exclusive audio focus per WebView. The next tile to
 * speak then pauses the one already talking, so only one AI is audible.
 * Focus requests made through the WebView's application context come here
 * instead. Each tile is told it has focus, and a later loss is not
 * delivered, so playback continues and Android mixes the streams.
 *
 * The platform constructor is public and marked hidden. This class is
 * compiled against a stub; see hidden-stubs/.
 */
public class MixingAudioManager extends AudioManager {
    private final AudioManager real;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final IdentityHashMap<AudioFocusRequest, AudioFocusRequest> issued = new IdentityHashMap<>();
    private final IdentityHashMap<OnAudioFocusChangeListener, OnAudioFocusChangeListener> legacy =
            new IdentityHashMap<>();

    public MixingAudioManager(Context context, AudioManager real) {
        super(context);
        this.real = real;
    }

    @Override
    public int requestAudioFocus(AudioFocusRequest request) {
        AudioFocusRequest wrapped = wrap(request);
        issued.put(request, wrapped);
        // Always grant. A refusal makes Chromium refuse to play.
        real.requestAudioFocus(wrapped);
        return AUDIOFOCUS_REQUEST_GRANTED;
    }

    @Override
    public int abandonAudioFocusRequest(AudioFocusRequest request) {
        AudioFocusRequest wrapped = issued.remove(request);
        return real.abandonAudioFocusRequest(wrapped != null ? wrapped : request);
    }

    @Override
    public int requestAudioFocus(OnAudioFocusChangeListener listener, int streamType, int durationHint) {
        OnAudioFocusChangeListener wrapped = wrap(listener);
        if (listener != null) legacy.put(listener, wrapped);
        real.requestAudioFocus(wrapped, streamType, durationHint);
        return AUDIOFOCUS_REQUEST_GRANTED;
    }

    @Override
    public int abandonAudioFocus(OnAudioFocusChangeListener listener) {
        OnAudioFocusChangeListener wrapped = listener == null ? null : legacy.remove(listener);
        return real.abandonAudioFocus(wrapped != null ? wrapped : listener);
    }

    private AudioFocusRequest wrap(AudioFocusRequest request) {
        return new AudioFocusRequest.Builder(request)
                .setOnAudioFocusChangeListener(change -> {
                    // A loss is another tile, or another app, starting to play.
                    // The conference keeps this tile audible.
                }, main)
                .build();
    }

    private OnAudioFocusChangeListener wrap(OnAudioFocusChangeListener listener) {
        return change -> {
            // Same rule as the AudioFocusRequest path.
        };
    }
}

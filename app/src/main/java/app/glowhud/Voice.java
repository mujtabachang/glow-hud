package app.glowhud;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.media.ToneGenerator;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.Locale;

/** Spoken directions and warnings. Music gets quieter while it talks. */
final class Voice extends UtteranceProgressListener {
    private TextToSpeech tts;
    private boolean ready;
    private final AudioManager audio;
    private final AudioFocusRequest focus;

    Voice(Context c) {
        AudioAttributes a = new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build();
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(a).build();
        tts = new TextToSpeech(c, s -> {
            if (s != TextToSpeech.SUCCESS || tts == null) return;
            tts.setLanguage(Locale.getDefault().getLanguage().equals("en") ? Locale.getDefault() : Locale.US);
            tts.setAudioAttributes(a);
            tts.setOnUtteranceProgressListener(this);
            ready = true;
        });
    }

    void say(String s) {
        if (!ready) return;
        audio.requestAudioFocus(focus);
        tts.speak(s, TextToSpeech.QUEUE_ADD, null, "g");
    }

    static void beep() {
        try {
            ToneGenerator t = new ToneGenerator(AudioManager.STREAM_MUSIC, 80);
            t.startTone(ToneGenerator.TONE_PROP_BEEP2, 180);
            new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(t::release, 400);
        } catch (RuntimeException ignored) { }   // no free audio track
    }

    void close() {
        ready = false;
        if (tts != null) tts.shutdown();
        tts = null;
        audio.abandonAudioFocusRequest(focus);
    }

    private void done() { audio.abandonAudioFocusRequest(focus); }
    @Override public void onStart(String id) { }
    @Override public void onDone(String id) { done(); }
    @Override public void onError(String id) { done(); }
}

package com.carplayqol;

import android.content.Context;
import android.media.AudioManager;
import com.hkmc.media.MicomAudioManager;

/** Mute also pauses CarPlay, un-mute plays again. The mute key never reaches apps, so the car's mute
 *  state is polled.
 *  To pause, we ask Android for the speakers for a moment. The stock CarPlay app then borrows the audio from the
 *  iPhone, which pauses by itself and goes on when it gets the audio back. We never play anything, and the
 *  car's source and its mute stay as they are.
 *  Not the stock app's Play/Pause command: on wireless CarPlay it always means Play, and un-mutes the car. */
final class Mute implements AudioManager.OnAudioFocusChangeListener {
    private final Context c;
    private final AudioManager speakers;
    private final MutePress press = new MutePress();
    private MicomAudioManager audio;

    Mute(Context c) {
        this.c = c;
        speakers = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        try { audio = new MicomAudioManager(c); } catch (Throwable t) { L.w("audio manager", t); }
    }

    /** @return how soon to look again, in ms */
    int poll() {
        if (audio == null) return 1000;
        try {
            boolean ours = CarPlay.up(c) && Conf.load().on("mute_pauses") && CarPlay.playing(c) && !CarPlay.inCall(c);
            switch (press.step(audio.getUserMuteState(), ours)) {
                case MutePress.PAUSE:
                    int r = borrow();
                    L.i("mute: pause" + (r == AudioManager.AUDIOFOCUS_REQUEST_GRANTED ? "" : ": the car said no (" + r + ")"));
                    break;
                case MutePress.RESUME:
                    close();
                    L.i("mute: play");
                    break;
            }
        } catch (Throwable t) { L.w("mute", t); close(); audio = null; }
        return 200;
    }

    /** The car's own form of requestAudioFocus, with a media mode; -1 is none. The usual form means mode 0, and
     *  that switches the car's source and un-mutes it. */
    private int borrow() throws Exception {
        return (Integer) AudioManager.class.getMethod("requestAudioFocus", AudioManager.OnAudioFocusChangeListener.class, int.class, int.class, int.class)
                .invoke(speakers, this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT, -1);
    }

    /** Hands the speakers back. */
    void close() { speakers.abandonAudioFocus(this); }

    @Override public void onAudioFocusChange(int change) { L.i("mute: speakers " + change); }
}

package com.carplayqol;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.media.AudioManager;
import android.os.IBinder;
import android.os.Parcel;
import android.os.SystemClock;
import com.hkmc.media.MicomAudioManager;

/** Mute also pauses CarPlay, un-mute plays again. The mute key never reaches apps, so the car's mute
 *  state is polled. */
final class Mute implements ServiceConnection {
    private final Context c;
    private MicomAudioManager audio;
    private IBinder remote;
    private Boolean was;                    // null: CarPlay isn't up
    private boolean paused;
    private long pausedAt;

    Mute(Context c) {
        this.c = c;
        try { audio = new MicomAudioManager(c); } catch (Throwable t) { L.w("audio manager", t); }
        bind();
    }

    @Override public void onServiceConnected(ComponentName n, IBinder b) { remote = b; }
    @Override public void onServiceDisconnected(ComponentName n) { remote = null; }

    private void bind() {
        try { c.bindService(new Intent("android.intent.action.REMOTE_CARPLAY_SERVICE").setPackage("com.daudio.app.dipo"), this, Context.BIND_AUTO_CREATE); }
        catch (Throwable t) { L.w("CarPlay remote", t); }
    }
    void close() { try { c.unbindService(this); } catch (Throwable t) { /* not bound */ } }

    void poll() {
        if (audio == null) return;
        if (!CarPlay.up(c)) { was = null; paused = false; return; }
        boolean muted;
        try { muted = audio.getUserMuteState(); } catch (Throwable t) { L.w("mute state", t); audio = null; return; }
        if (was == null || muted == was) { was = muted; return; }
        was = muted;
        if (!Conf.load().on("mute_pauses")) return;
        if (((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).getMode() != AudioManager.MODE_NORMAL) return;   // in a call
        long now = SystemClock.elapsedRealtime();
        if (muted && !paused) {
            paused = toggle("pause");
            pausedAt = now;
        } else if (muted) {                 // muted while paused: the press was meant to play
            toggle("play");
            paused = false;
            try { audio.unMuteAV(); } catch (Throwable t) { L.w("un-mute", t); }
        } else if (paused && now - pausedAt >= 1000) {   // sooner is the car un-muting by itself after the pause
            toggle("play");
            paused = false;
        }
    }

    /** IRemoteCarPlayService.sendCommand(3, 0): Pause while playing, else Play. Its pause() and play() only log. */
    private boolean toggle(String what) {
        if (remote == null) { bind(); return false; }
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken("com.hkmc.remote.media.IRemoteCarPlayService");
            d.writeInt(3);
            d.writeInt(0);
            remote.transact(1, d, r, 0);
            r.readException();
            L.i("mute: " + what);
            return true;
        } catch (Throwable t) { L.w("mute: " + what, t); remote = null; return false; }
        finally { d.recycle(); r.recycle(); }
    }
}

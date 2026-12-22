package com.carplayqol;

import android.app.Service;
import android.content.Intent;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import com.hkmc.mode.ModeKeyListener;
import com.hkmc.mode.ModeManager;

/** Stays up: watches mute and the star and MEDIA keys, and runs phone switches on their own thread. */
public class MainService extends Service {
    private static final int KEY_MEDIA = 251;           // KEYCODE_SHORTCUT_MEDIA
    private final Handler main = new Handler();
    private HandlerThread thread;
    private Handler worker;
    private Switcher switcher;
    private Mute mute;
    private ModeManager modes;

    private final ModeKeyListener keys = new ModeKeyListener() {
        @Override public void onAllKeyForService(int action, int flags, int dev, final int key, int scan, int meta, int rep, boolean handled) {
            if (action != 1) return;
            if (key == Star.KEY) main.post(new Runnable() { public void run() { Star.press(MainService.this, Conf.load()); } });
            // twice: after the car's own media screen has opened, and once more in case that was slow
            if (key == KEY_MEDIA) for (long d : new long[] {400, 1100}) main.postDelayed(new Runnable() { public void run() {
                if (Conf.load().on("media_button") && CarPlay.up(MainService.this)) CarPlay.show(MainService.this, CarPlay.URL, "nowplaying:");
            } }, d);
        }
    };

    private final Runnable poll = new Runnable() { public void run() { mute.poll(); main.postDelayed(this, 200); } };
    private final Runnable step = new Runnable() { public void run() {
        try { switcher.step(SystemClock.elapsedRealtime()); } catch (Throwable t) { L.w("switch", t); switcher.stop(); }
        if (switcher.busy()) worker.postDelayed(this, Switcher.POLL);
    } };

    @Override public void onCreate() {
        super.onCreate();
        thread = new HandlerThread("switch");
        thread.start();
        worker = new Handler(thread.getLooper());
        switcher = new Switcher(new Car(this));
        mute = new Mute(this);
        Star.warm();
        try { modes = new ModeManager(this); modes.registerModeKeyListener(keys, CarPlay.MODE); }
        catch (Throwable t) { L.w("key listener", t); }
        main.post(poll);
        L.i("service up");
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        final String a = i == null ? null : i.getAction(), to = i == null ? null : i.getStringExtra("to");
        if (a != null) worker.post(new Runnable() { public void run() {
            Conf c = Conf.load();
            try {
                if (a.endsWith("STATUS")) { switcher.status(c.str("phones")); return; }
                boolean was = switcher.busy();
                switcher.start(to, c.str("phones"), SystemClock.elapsedRealtime());
                if (!was && switcher.busy()) worker.postDelayed(step, Switcher.POLL);
            } catch (Throwable t) { L.w("switch", t); switcher.stop(); }
        } });
        return START_STICKY;
    }
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        thread.quit();
        mute.close();
        try { modes.unregisterModeKeyListener(keys); } catch (Throwable t) { /* never registered */ }
        super.onDestroy();
    }
}

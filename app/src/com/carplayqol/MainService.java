package com.carplayqol;

import android.app.Service;
import android.content.Intent;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.SystemClock;
import com.hkmc.mode.ModeKeyListener;
import com.hkmc.mode.ModeManager;

/** Stays up: watches mute and the home and MEDIA keys, and runs phone switches on their own thread. */
public class MainService extends Service {
    private final Handler main = new Handler();
    private HandlerThread thread;
    private Handler worker;
    private Switcher switcher;
    private Auto auto;
    private Mute mute;
    static Remote remote;               // KeyFilter uses it too
    private ModeManager modes;

    private final ModeKeyListener keys = new ModeKeyListener() {
        @Override public void onAllKeyForService(final int action, int flags, int dev, final int key, int scan, int meta, int rep, boolean handled) {
            if (action == 0 && rep == 0 || action == 1) main.post(new Runnable() { public void run() { key(action, key); } });
        }
    };

    private void key(int action, int key) {
        Conf conf = Conf.load();
        int a = conf.action(key);
        if (a < 0 || !Buttons.told(a, key)) return;         // the rest: see KeyFilter
        if (a == Conf.HOME) {
            if (action == 0) Home.down(this);
            else if (key != Buttons.MAP && key != Buttons.NAV) Home.press(this, conf, false);     // those two: see Receiver
        } else if (a == Conf.MUSIC && key == Buttons.MEDIA && action == 1) {
            // twice: after the car's own media screen has opened, and once more in case that was slow
            for (long d : new long[] {400, 1100}) main.postDelayed(new Runnable() { public void run() {
                if (CarPlay.up(MainService.this)) CarPlay.show(MainService.this, CarPlay.URL, "nowplaying:");
            } }, d);
        }
    }

    private final Runnable poll = new Runnable() { public void run() { main.postDelayed(this, mute.poll()); } };
    private final Runnable step = new Runnable() { public void run() {
        try { switcher.step(SystemClock.elapsedRealtime()); } catch (Throwable t) { L.w("switch", t); switcher.stop(); }
        if (switcher.busy()) worker.postDelayed(this, Switcher.POLL);
    } };

    /** On the switches' own thread, so the two never run at the same time. */
    private final Runnable watch = new Runnable() { public void run() {
        try {
            long now = SystemClock.elapsedRealtime();
            if (auto.step(Conf.load().on("auto_reconnect"), switcher.busy(), now)) {
                switcher.reconnect(now);
                if (switcher.busy()) worker.postDelayed(step, Switcher.POLL);
            }
        } catch (Throwable t) { L.w("auto", t); }
        worker.postDelayed(this, Auto.POLL);
    } };

    @Override public void onCreate() {
        super.onCreate();
        thread = new HandlerThread("switch");
        thread.start();
        worker = new Handler(thread.getLooper());
        Car car = new Car(this);
        switcher = new Switcher(car);
        auto = new Auto(car);
        worker.postDelayed(watch, Auto.POLL);
        remote = new Remote(this);
        mute = new Mute(this);
        Root.sweep();
        Home.warm(this);
        try { modes = new ModeManager(this); modes.registerModeKeyListener(keys, CarPlay.MODE); }
        catch (Throwable t) { L.w("key listener", t); }
        main.post(poll);
        KeyFilter.sync(this, false);
        L.i("service up");
    }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        final String a = i == null ? null : i.getAction(), to = i == null ? null : i.getStringExtra("to");
        if (a != null) worker.post(new Runnable() { public void run() {
            Conf c = Conf.load();
            try {
                if (a.endsWith("STATUS")) { switcher.status(c.str("phones")); return; }
                if (to == null && CarPlay.inCall(MainService.this)) { L.i("switch: not during a call"); return; }
                boolean was = switcher.busy();
                if (a.endsWith("RECONNECT")) switcher.reconnect(SystemClock.elapsedRealtime());
                else switcher.start(to, c.str("phones"), SystemClock.elapsedRealtime());
                if (!was && switcher.busy()) worker.postDelayed(step, Switcher.POLL);
            } catch (Throwable t) { L.w("switch", t); switcher.stop(); }
        } });
        return START_STICKY;
    }
    @Override public IBinder onBind(Intent i) { return null; }

    @Override public void onDestroy() {
        main.removeCallbacksAndMessages(null);
        mute.close();
        thread.quit();
        remote.close();
        try { modes.unregisterModeKeyListener(keys); } catch (Throwable t) { /* never registered */ }
        super.onDestroy();
    }
}

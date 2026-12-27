package com.carplayqol;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.util.SparseIntArray;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/** Gets the car's button presses before the car does, and can keep them from it. Only switched on while a
 *  setting needs it: a button the car gives apps no say in, a star button
 *  the car has set to something else, swapped track buttons, or choosing a button on
 *  the settings screen. If this app hangs, Android passes the press on after half a second. */
public class KeyFilter extends AccessibilityService {
    interface Learner { boolean pressed(int key); }     // false: leave this press to the car

    static volatile Learner learner;
    static volatile boolean connected;
    private static final int JUST_EATEN = 1, SEEKING = 2;
    private final SparseIntArray eaten = new SparseIntArray();      // keys that are down, and kept from the car

    @Override protected void onServiceConnected() { connected = true; L.i("key filter on"); }
    @Override public boolean onUnbind(android.content.Intent i) { connected = false; L.i("key filter off"); return false; }
    @Override public void onDestroy() { connected = false; super.onDestroy(); }
    @Override public void onAccessibilityEvent(AccessibilityEvent e) { }
    @Override public void onInterrupt() { }

    @Override protected boolean onKeyEvent(KeyEvent e) {
        int key = e.getKeyCode(), was = eaten.get(key);
        try {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                eaten.delete(key);
                if (was == SEEKING) MainService.remote.send(Remote.LET_GO);
                return was != 0;
            }
            if (e.getRepeatCount() > 0) return was != 0;
            int now = down(key);
            if (now != 0) eaten.put(key, now); else eaten.delete(key);
            return now != 0;
        } catch (Throwable t) { L.w("key filter", t); return was != 0; }
    }

    private int down(int key) {
        Learner l = learner;
        if (l != null) return l.pressed(key) ? JUST_EATEN : 0;
        Conf conf = Conf.load();
        int a = Buttons.taken(conf, key), cmd = a < 0 && conf.yes("swap_tracks") ? Buttons.swapped(key) : 0;
        if (Buttons.covered(conf, key, CarPlay.opensCarPlay(this, key))) a = Conf.HOME;
        if (a < 0 && cmd == 0 || !CarPlay.up(this) || CarPlay.inCall(this)) return 0;
        // The car itself passes its voice button on to Siri or its own assistant while one of them is on
        if (a == Conf.SIRI && (!Siri.ready(this) || key == Buttons.VOICE && (Siri.on(this) || CarPlay.carAssistant(this)))) return 0;
        if (a >= 0) {
            CarPlay.open(this, conf, a);
            return JUST_EATEN;
        }
        // Down and up go separately, so holding still winds
        if (!CarPlay.playing(this) || MainService.remote == null || !MainService.remote.send(cmd)) return 0;
        L.i("track buttons swapped: " + (cmd == Remote.HOLD_NEXT ? "next" : "previous"));
        return SEEKING;
    }

    /** Switches the filter on or off to suit the settings. Done by the package's script, as root.
     *  @param learning the settings screen wants the next press */
    static void sync(final Context c, final boolean learning) {
        new Thread("key-filter") { @Override public void run() {
            Conf conf = Conf.load();
            int home = conf.key(Conf.HOME);
            boolean want = learning || Buttons.needsFilter(conf) || Buttons.covered(conf, home, CarPlay.opensCarPlay(c, home));
            if (want != connected) Root.run(c.getFilesDir(),
                    "sh /data/nemesis/apps/carplay.qol/bin/key-filter.sh " + (want ? "on" : "off") + " </dev/null >/dev/null 2>&1 & true");
        } }.start();
    }
}

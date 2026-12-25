package com.carplayqol;

import android.content.Context;
import android.os.SystemClock;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** The home button (star, unless settings.conf names another) -> CarPlay Home. CarPlay has no "go home"
 *  request, so this touches its Home icon: raw events written to the touchscreen through one open root
 *  shell ("input tap" takes over 2 s here). */
final class Home implements HomePress.Env {
    private static final long HELD = 1000;  // longer is the car's own long press: star opens its settings
    private static long last, downAt;
    private static boolean downFront, busy;
    private static int touch = 700;
    private static String screen;

    private final Context c;
    private final File dir;
    private final int x, y;

    private Home(Context c, Conf conf) {
        this.c = c;
        dir = c.getFilesDir();
        x = conf.num("home_x", 60, 0, 4000);
        y = conf.num("home_y", 660, 0, 4000);
    }

    static synchronized void down(Context c) {
        downAt = SystemClock.elapsedRealtime();
        downFront = CarPlay.front(c);
    }

    /** On release. One press can arrive as a key and as a broadcast.
     *  @param stopped the car's own action for the button was stopped */
    static synchronized void press(Context ctx, Conf conf, boolean stopped) {
        final Context c = ctx.getApplicationContext();
        long now = SystemClock.elapsedRealtime(), held = downAt == 0 ? 0 : now - downAt;
        boolean seen = downAt != 0 && held < 10000;
        downAt = 0;
        if (now - last < 600 || !CarPlay.up(c)) return;
        last = now;
        if (busy) { L.i("home: still busy with the last press"); return; }
        if (seen && held >= HELD) { L.i("home: held " + held + " ms, left to the car"); return; }
        final boolean front = seen ? downFront : CarPlay.front(c), stays = stopped || CarPlay.opensCarPlay(c, conf.key(Conf.HOME));
        final long settle = conf.num("home_wait_ms", 700, 0, 5000);
        final Home h = new Home(c, conf);
        busy = true;
        if (!stays) KeyFilter.sync(c, false);       // the car's setting for star may have changed: next time it's stopped
        L.i("home: pressed, CarPlay " + (front ? "in front" : "not in front") + (stays ? "" : ", the car's own action runs too"));
        new Thread("home") { @Override public void run() {
            try {
                if (stopped && !front) h.show();
                HomePress.go(h, stays, front, settle);
            } catch (Throwable t) { L.w("home", t); }
            finally { synchronized (Home.class) { busy = false; } }
        } }.start();
    }

    static void warm(final Context c) {
        new Thread("home-warm") { @Override public void run() { Root.run(c.getFilesDir(), "true"); } }.start();
    }

    @Override public boolean front() { return CarPlay.front(c); }
    @Override public void show() { CarPlay.show(c, CarPlay.URL, ""); }
    @Override public void sleep(long ms) { SystemClock.sleep(ms); }
    @Override public void log(String s) { L.i(s); }

    @Override public boolean touch() {
        try {
            String dev = screen();
            if (dev == null) { L.i("home: no touchscreen found"); return false; }
            int id = ++touch, px = x + (id & 1);   // never the same spot twice running: the stock app drops
                                                   // a touch where it thinks a finger already is
            String down = events("down.bin", new int[][] {{3,47,0},{3,57,id},{1,330,1},{1,325,1},{3,53,px},{3,54,y},{3,58,10},{3,48,10},{0,0,0}});
            String up = events("up.bin", new int[][] {{3,57,-1},{1,330,0},{1,325,0},{0,0,0}});
            boolean ok = Root.run(dir, "cat " + down + " > " + dev);
            SystemClock.sleep(80);                 // from when it's really down: CarPlay ignores a touch of 0 ms
            ok &= Root.run(dir, "cat " + up + " > " + dev);   // even if down failed: no finger may stay on the screen
            L.i(ok ? "home: touched " + px + "," + y + (Root.blind() ? ", no answer from the root shell" : "") : "home: the root shell didn't answer");
            return ok;
        } catch (Throwable t) { L.w("home", t); return false; }
    }

    private static String screen() {
        for (int n = 0; screen == null && n < 16; n++) {
            try (BufferedReader r = new BufferedReader(new FileReader("/sys/class/input/event" + n + "/device/name"))) {
                String s = r.readLine();
                if (s != null && s.contains("touch")) screen = "/dev/input/event" + n;
            } catch (Throwable t) { /* no such device */ }
        }
        return screen;
    }

    private String events(String name, int[][] ev) throws Exception {
        ByteBuffer b = ByteBuffer.allocate(16 * ev.length).order(ByteOrder.LITTLE_ENDIAN);
        for (int[] e : ev) b.putInt(0).putInt(0).putShort((short) e[0]).putShort((short) e[1]).putInt(e[2]);
        File f = new File(dir, name);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); }
        f.setReadable(true, false);
        return f.getAbsolutePath();
    }
}

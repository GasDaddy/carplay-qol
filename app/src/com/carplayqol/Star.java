package com.carplayqol;

import android.content.Context;
import android.os.SystemClock;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Star button -> CarPlay Home. CarPlay has no "go home" request, so this touches its Home icon: raw
 *  events written to the touchscreen through one open root shell ("input tap" takes over 2 s here). */
final class Star {
    static final int KEY = 294;             // KEYCODE_SHORTCUT_SWRC_CUSTOM
    private static long last;
    private static int touch = 700;
    private static Process sh;
    private static String screen;

    /** One press arrives as a key and as a broadcast. */
    static synchronized void press(Context c, final Conf conf) {
        long now = SystemClock.elapsedRealtime();
        if (!conf.on("star_button") || now - last < 1200 || !CarPlay.up(c)) return;
        last = now;
        final File dir = c.getFilesDir();
        new Thread("star") { @Override public void run() {
            try { tap(dir, conf.num("star_x", 60, 0, 4000), conf.num("star_y", 660, 0, 4000)); }
            catch (Throwable t) { L.w("star", t); }
        } }.start();
    }

    static void warm() {
        new Thread("star-warm") { @Override public void run() { root("true"); } }.start();
    }

    private static void tap(File dir, int x, int y) throws Exception {
        String dev = screen();
        if (dev == null) { L.i("star: no touchscreen found"); return; }
        int id = ++touch;
        dir.setExecutable(true, false);
        String down = events(new File(dir, "down.bin"), new int[][] {{3,47,0},{3,57,id},{1,330,1},{1,325,1},{3,53,x},{3,54,y},{3,58,10},{3,48,10},{0,0,0}});
        String up = events(new File(dir, "up.bin"), new int[][] {{3,57,-1},{1,330,0},{1,325,0},{0,0,0}});
        Thread.sleep(30);
        if (!root("cat " + down + " > " + dev)) { L.i("star: no root shell"); return; }
        Thread.sleep(80);                   // CarPlay ignores a touch of 0 ms
        root("cat " + up + " > " + dev);
        L.i("star: touched " + x + "," + y);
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

    private static String events(File f, int[][] ev) throws Exception {
        ByteBuffer b = ByteBuffer.allocate(16 * ev.length).order(ByteOrder.LITTLE_ENDIAN);
        for (int[] e : ev) b.putInt(0).putInt(0).putShort((short) e[0]).putShort((short) e[1]).putInt(e[2]);
        try (FileOutputStream o = new FileOutputStream(f)) { o.write(b.array()); }
        f.setReadable(true, false);
        return f.getAbsolutePath();
    }

    private static synchronized boolean root(String cmd) {
        for (int i = 0; i < 2; i++) {
            try {
                if (sh == null) sh = Runtime.getRuntime().exec(new String[] {"nemesis", "root"});   // reads commands from stdin
                OutputStream o = sh.getOutputStream();
                o.write((cmd + "\n").getBytes("US-ASCII"));
                o.flush();
                try { sh.exitValue(); sh = null; } catch (IllegalThreadStateException alive) { return true; }
            } catch (Throwable t) { sh = null; }
        }
        return false;
    }
}

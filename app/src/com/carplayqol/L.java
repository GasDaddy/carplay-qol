package com.carplayqol;

import android.util.Log;
import java.io.File;
import java.io.FileWriter;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** logcat + /sdcard/carplay-qol/log.txt: the head unit's own log only keeps a minute or two. */
final class L {
    static final File DIR = new File("/sdcard/carplay-qol"), F = new File(DIR, "log.txt");

    static synchronized void i(String s) {
        Log.i("CarPlayQoL", s);
        try {
            DIR.mkdirs();
            if (F.length() > 256 * 1024) F.renameTo(new File(DIR, "log.old.txt"));
            try (FileWriter w = new FileWriter(F, true)) {
                w.write(new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(new Date()) + " " + s + "\n");
            }
        } catch (Throwable t) { /* logcat has it */ }
    }
    static void w(String s, Throwable t) { i(s + ": " + t + (t.getCause() == null ? "" : " / " + t.getCause())); }
}

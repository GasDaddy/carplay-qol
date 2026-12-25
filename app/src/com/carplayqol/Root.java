package com.carplayqol;

import android.os.SystemClock;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.OutputStream;

/** One open root shell for the whole app: starting one takes too long for a button press. Quick commands only: the next
 *  button press waits behind them. */
final class Root {
    private static final Object SHELL = new Object();
    private static boolean blind;
    private static int ack;
    private static Process sh;

    /** When Android ends the app (every update does), its root shell stays behind and keeps a processor core
     *  busy. Android only lets us end processes of our own, so other apps' are safe. */
    static void sweep() {
        String[] all = new File("/proc").list();
        if (all != null) for (String p : all) {
            if (!p.matches("[0-9]+")) continue;
            try (BufferedReader r = new BufferedReader(new FileReader("/proc/" + p + "/stat"))) {
                String s = r.readLine();
                if (s != null && s.matches("[0-9]+ \\(nemesis\\) . 1 .*")) android.os.Process.killProcess(Integer.parseInt(p));
            } catch (Exception gone) { /* next */ }
        }
    }

    /** Whether the last command was sent without an answer. */
    static boolean blind() { synchronized (SHELL) { return blind; } }

    /** Runs a command in the root shell and waits until it's done: the shell then writes a number to
     *  files/ack. A shell that doesn't answer is replaced, and the command is sent once more. If that
     *  doesn't help either (blind), commands are sent with hardly any wait until an answer comes again.
     *  Its own lock: the main thread takes the class's, and may not wait for a shell. */
    static boolean run(File dir, String cmd) {
        synchronized (SHELL) {
            File f = new File(dir, "ack");
            boolean sent = false;
            for (int i = 0; i < 2; i++) {
                try {
                    if (!f.exists()) new FileOutputStream(f).close();    // made here, so it stays readable for us
                    f.setWritable(true, false);
                    dir.setExecutable(true, false);
                    if (sh == null) sh = Runtime.getRuntime().exec(new String[] {"nemesis", "root"});   // reads commands from stdin
                    String n = ++ack + "." + android.os.Process.myPid();
                    OutputStream o = sh.getOutputStream();
                    o.write((cmd + "; echo " + n + " > " + f.getAbsolutePath() + "\n").getBytes("US-ASCII"));
                    o.flush();
                    sent = true;
                    for (long end = SystemClock.elapsedRealtime() + (blind ? 60 : 1500); SystemClock.elapsedRealtime() < end; SystemClock.sleep(5)) {
                        try (BufferedReader r = new BufferedReader(new FileReader(f))) {
                            if (n.equals(r.readLine())) { blind = false; return true; }
                        }
                    }
                    try { sh.exitValue(); } catch (IllegalThreadStateException alive) { if (blind) return true; }
                    L.i("root shell: no answer, starting a new one");
                } catch (Throwable t) { sent = false; L.w("root shell", t); }
                if (sh != null) sh.destroy();
                sh = null;
            }
            if (sent && !blind) { blind = true; L.i("root shell: not waiting for answers any more"); }
            return false;
        }
    }
}

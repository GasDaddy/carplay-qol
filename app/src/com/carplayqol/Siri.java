package com.carplayqol;

import android.content.Context;

/** Siri. The car starts it when its voice button is held; a short press is the car's own assistant. So this has the car
 *  get a held press of that button, which Android only lets root put in.
 *  Not through the car's own ModeManager.generateKeyEvent: its three events don't belong together (the repeat has another
 *  scan code), so Android thinks the button is still down and lets go of it when the screen changes, as a long press.
 *  That started the car's assistant as soon as CarPlay was left. */
final class Siri {
    private static int code = -1;

    /** What injectInputEvent is called on this software; it's a number that can differ between versions. 0: not there. */
    private static synchronized int code() {
        if (code < 0) try {
            java.lang.reflect.Field f = Class.forName("android.hardware.input.IInputManager$Stub").getDeclaredField("TRANSACTION_injectInputEvent");
            f.setAccessible(true);
            code = f.getInt(null);
        } catch (Throwable t) { L.w("Siri", t); code = 0; }
        return code;
    }

    /** The CarPlay session is there and the car can make the press. */
    static boolean ready(Context c) { return CarPlay.active(c) && code() > 0; }

    /** Siri has the microphone or is talking. */
    static boolean on(Context c) {
        try {
            Object d = c.getSystemService("dipo"), m = d.getClass().getMethod("getCurrentDiPOMode").invoke(d);
            return ((Integer) m.getClass().getMethod("getSpeech").invoke(m)) == 1;
        } catch (Throwable t) { L.w("Siri status", t); return false; }
    }

    /** The button going down, repeating (that's what makes it a held press) and coming up. While Siri is on, a short press
     *  is what the car passes on to it. All three have the same time, device and scan code, so nothing stays down. */
    static String command(int code, boolean held, long now) {
        return "{ " + event(code, 0, 0, 0, now) + (held ? event(code, 0, 1, 0x80, now) : "") + event(code, 1, 0, 0, now) + "} >/dev/null 2>&1";
    }

    /** injectInputEvent(KeyEvent, don't wait), with the KeyEvent as Android 4.4 writes it: device, source, action, key,
     *  repeat, meta, scan code, flags, time it went down, time of this event. The other numbers are the car's own. */
    private static String event(int code, int action, int repeat, int flags, long now) {
        String t = " i32 " + (int) now + " i32 " + (int) (now >>> 32);
        return "service call input " + code + " i32 1 i32 2 i32 3 i32 0 i32 " + action + " i32 " + Buttons.VOICE + " i32 " + repeat
                + " i32 5 i32 0 i32 " + flags + t + t + " i32 0; ";
    }

    static void press(Context ctx) {
        final Context c = ctx.getApplicationContext();
        new Thread("siri") { @Override public void run() {
            if (!ready(c)) { L.i("Siri: no CarPlay session"); return; }
            boolean on = on(c), ok = Root.run(c.getFilesDir(), command(code(), !on, android.os.SystemClock.uptimeMillis()));
            L.i("Siri: " + (on ? "pressed again" : "asked for") + (!ok ? ", but the root shell didn't answer" : Root.blind() ? ", no answer from the root shell" : ""));
        } }.start();
    }
}

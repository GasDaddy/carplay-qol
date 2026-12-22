package com.carplayqol;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import com.hkmc.mode.ModeManager;

/** The stock CarPlay app: whether it runs, and asking the iPhone to show something. */
final class CarPlay {
    static final int MODE = 0x73;                       // CarPlay in the car's list of media modes
    static final int MAPS = 1, PHONE = 2, URL = 4;      // DipoActivity's CarPlayMode extra
    private static ModeManager modes;

    /** Wired: the USB mode says so. Wireless: the stock app lists itself as a media mode while a session
     *  runs (and for up to 40 s while it waits for the phone to join Wi-Fi). */
    static boolean up(Context c) {
        String usb = prop("sys.usb.state");
        return usb != null && usb.contains("carplay") || listed(c);
    }

    static synchronized boolean listed(Context c) {
        try {
            if (modes == null) modes = new ModeManager(c.getApplicationContext());
            int[] m = modes.getAvailableMediaModes();
            if (m != null) for (int x : m) if (x == MODE) return true;
        } catch (Throwable t) { L.w("media modes", t); }
        return false;
    }

    static void show(Context c, int mode, String url) {
        Intent i = new Intent()
                .setComponent(new ComponentName("com.daudio.app.dipo", "com.daudio.app.dipo.ui.DipoActivity"))
                .putExtra("CarPlayMode", mode).addFlags(0x34000000);
        if (url != null) i.putExtra("UVO_URL", url);
        try { c.startActivity(i); L.i("show " + (url != null ? url : mode == MAPS ? "Maps" : "Phone")); }
        catch (Throwable t) { L.w("show", t); }
    }

    static String prop(String k) {
        try { return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, k); }
        catch (Throwable t) { return null; }
    }
}

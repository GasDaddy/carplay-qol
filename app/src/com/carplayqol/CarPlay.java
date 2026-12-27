package com.carplayqol;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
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

    /** The iPhone's session has really started. The stock app sets this value to 1 only when a session starts,
     *  2 while it waits for one, 0 after it. (Its connect status isn't enough: "activated" while it still waits.)
     *  If the car can't say, go by the list. */
    static boolean active(Context c) {
        try {
            Object d = c.getSystemService("dipo");
            return ((Integer) d.getClass().getMethod("getCurrentDiPOStat").invoke(d)) == 1;
        } catch (Throwable t) { L.w("CarPlay status", t); return listed(c); }
    }

    /** The CarPlay screen is in front. If the car can't say, assume it is. */
    static synchronized boolean front(Context c) {
        try {
            if (modes == null) modes = new ModeManager(c.getApplicationContext());
            return modes.isForegroundPackage("com.daudio.app.dipo");
        } catch (Throwable t) { L.w("screen in front", t); return true; }
    }

    /** The car's own voice assistant is on the screen. */
    static synchronized boolean carAssistant(Context c) {
        try {
            if (modes == null) modes = new ModeManager(c.getApplicationContext());
            return modes.isForegroundPackage("com.mobis.voicehandler");
        } catch (Throwable t) { L.w("screen in front", t); return false; }
    }

    /** The car's Wi-Fi screen: it turns the hotspot off as soon as it opens, for Wi-Fi to be switched on. */
    static synchronized boolean wifiScreen(Context c) {
        try {
            if (modes == null) modes = new ModeManager(c.getApplicationContext());
            return modes.isForegroundPackage("com.hkmc.wifisettings");
        } catch (Throwable t) { L.w("screen in front", t); return false; }
    }

    /** Whether the car's own setting for a star button is to open CarPlay. */
    static synchronized boolean opensCarPlay(Context c, int key) {
        if (key != 294 && key != 279) return false;
        try {
            if (modes == null) modes = new ModeManager(c.getApplicationContext());
            String a = key == 294 ? modes.getSwrcCustomKey() : modes.getCustomKey();
            return a != null && a.endsWith(".CONNECTIVITY_SHORTCUT");
        } catch (Throwable t) { L.w("star setting", t); return false; }
    }

    /** CarPlay is what the car is playing, not just connected behind the radio. */
    static synchronized boolean playing(Context c) {
        try {
            if (modes == null) modes = new ModeManager(c.getApplicationContext());
            return modes.getCurrentMode() == MODE;
        } catch (Throwable t) { L.w("media mode", t); return false; }
    }

    static boolean inCall(Context c) {      // or ringing
        return ((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).getMode() != AudioManager.MODE_NORMAL;
    }

    /** One of Conf's actions, for a press the car itself does nothing with. */
    static void open(Context c, Conf conf, int action) {
        switch (action) {
            case Conf.HOME: Home.press(c, conf, true); break;
            case Conf.MAPS: show(c, MAPS, null); break;
            case Conf.PHONE: show(c, PHONE, null); break;
            case Conf.MUSIC: show(c, URL, "nowplaying:"); break;
            case Conf.APP:
                String url = Apps.url(conf);
                if (url != null) show(c, URL, url); else L.i("app: can't open \"" + conf.str("app") + "\"");
                break;
            case Conf.SIRI: Siri.press(c); break;
        }
    }

    static void show(Context c, int mode, String url) {
        Intent i = new Intent()
                .setComponent(new ComponentName("com.daudio.app.dipo", "com.daudio.app.dipo.ui.DipoActivity"))
                .putExtra("CarPlayMode", mode).addFlags(0x34000000);
        if (url != null) i.putExtra("UVO_URL", url);
        try { c.startActivity(i); L.i("show " + (url != null ? url.isEmpty() ? "CarPlay" : url : mode == MAPS ? "Maps" : "Phone")); }
        catch (Throwable t) { L.w("show", t); }
    }

    static String prop(String k) {
        try { return (String) Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, k); }
        catch (Throwable t) { return null; }
    }
}

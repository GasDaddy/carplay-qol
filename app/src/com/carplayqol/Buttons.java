package com.carplayqol;

import java.util.Map;
import java.util.TreeMap;

/** The car's buttons: their key codes and names, and who has to handle a press. No Android in here. */
final class Buttons {
    static final int PHONE = 5, TRACK_UP = 166, TRACK_DOWN = 167, SEEK_UP = 225, SEEK_DOWN = 226;
    static final int MAP = 260, NAV = 255, MEDIA = 251, STAR = 294, SCREEN_STAR = 279;
    private static final Object[][] ALL = {         // code, name in settings.conf, name on the screen
        {STAR, "star", "Star, on the wheel"}, {SCREEN_STAR, "screen_star", "Star, by the screen"},
        {MAP, "map", "MAP"}, {NAV, "nav", "NAV"}, {MEDIA, "media", "MEDIA"}, {PHONE, "phone", "Phone, on the wheel"},
        {254, "mode", "MODE, on the wheel"}, {264, "voice", "Voice, on the wheel"},
        {TRACK_UP, "track_up", "Track up, on the wheel"}, {TRACK_DOWN, "track_down", "Track down, on the wheel"},
        {SEEK_UP, "seek_up", "SEEK up"}, {SEEK_DOWN, "seek_down", "SEEK down"},
        {223, "tune_up", "TUNE up"}, {224, "tune_down", "TUNE down"}, {252, "radio", "RADIO"}, {267, "setup", "SETUP"},
    };

    static int code(String setting) {
        for (Object[] b : ALL) if (b[1].equals(setting)) return (Integer) b[0];
        return -1;
    }
    static String setting(int key) {
        for (Object[] b : ALL) if ((Integer) b[0] == key) return (String) b[1];
        return key > 0 ? "" + key : "off";
    }
    static String title(int key) {
        for (Object[] b : ALL) if ((Integer) b[0] == key) return (String) b[2];
        return key > 0 ? "Button " + key : "Off";
    }

    /** Volume, mute, power, back and home: needed for what they do. */
    static boolean fixed(int key) {
        return key == 3 || key == 4 || key == 24 || key == 25 || key == 26 || key == 91 || key == 164 || key == 232;
    }

    /** The car tells apps about these presses, or lets them stop its own action. Any other has to be taken
     *  from the car by KeyFilter before it acts on it. */
    static boolean told(int action, int key) {
        return key == MAP || key == NAV || action == Conf.HOME && (key == STAR || key == SCREEN_STAR || key == MEDIA)
                || action == Conf.MUSIC && key == MEDIA || action == Conf.PHONE && key == PHONE;
    }

    /** What KeyFilter opens for this key, -1 for nothing. */
    static int taken(Conf c, int key) {
        int a = c.action(key);
        return a >= 0 && !told(a, key) ? a : -1;
    }

    /** A star button for CarPlay Home that the car has set to something else: its own screen would open first. */
    static boolean covered(Conf c, int key, boolean opensCarPlay) {
        return (key == STAR || key == SCREEN_STAR) && c.action(key) == Conf.HOME && !opensCarPlay;
    }

    static boolean needsFilter(Conf c) {
        if (c.yes("swap_tracks")) return true;
        for (int a = 0; a < Conf.ACTIONS; a++) if (taken(c, c.key(a)) >= 0) return true;
        return false;
    }

    /** The opposite of what the car does with the key, as a Remote command; 0 for other keys.
     *  The car has track up as previous and SEEK up as next. */
    static int swapped(int key) {
        return key == TRACK_UP || key == SEEK_DOWN ? Remote.HOLD_NEXT : key == TRACK_DOWN || key == SEEK_UP ? Remote.HOLD_PREVIOUS : 0;
    }

    /** The settings to change so that this key opens this action. If it opened something else, that gets the
     *  button this one had. Null: the button can't be used. */
    static Map<String, String> assign(Conf c, int action, int key) {
        if (fixed(key) || key == PHONE && action != Conf.PHONE) return null;
        Map<String, String> r = new TreeMap<>();
        int other = c.action(key), old = c.key(action);
        if (other >= 0 && other != action) r.put(Conf.setting(other), old == PHONE ? "off" : setting(old));
        r.put(Conf.setting(action), setting(key));
        return r;
    }
}

package com.carplayqol;

import java.io.BufferedReader;
import java.io.FileReader;
import java.util.HashMap;
import java.util.Map;

/** settings.conf, read again for every use so a change needs no restart of the app. */
final class Conf {
    static final String FILE = "/data/nemesis/carplay-qol/settings.conf";
    private final Map<String, String> m = new HashMap<>();

    static Conf load() {
        Conf c = new Conf();
        try (BufferedReader r = new BufferedReader(new FileReader(FILE))) {
            for (String l; (l = r.readLine()) != null; ) c.line(l);
        } catch (Throwable t) { /* defaults */ }
        return c;
    }

    /** The file's text with these settings changed. Comments and everything else stay; new ones go at the end. */
    static String edit(String text, Map<String, String> change) {
        Map<String, String> left = new java.util.TreeMap<>(change);
        StringBuilder b = new StringBuilder();
        for (String l : text.isEmpty() ? new String[0] : text.split("\n")) {
            int h = l.indexOf('#'), e = l.indexOf('=');
            String k = e > 0 && (h < 0 || e < h) ? l.substring(0, e).trim() : "";
            if (change.containsKey(k)) {
                String v = left.remove(k), s = k + "=" + (v == null ? change.get(k) : v);
                b.append(s);
                if (h >= 0) {
                    for (int i = s.length(); i < Math.max(h, s.length() + 1); i++) b.append(' ');
                    b.append(l.substring(h));
                }
            } else b.append(l);
            b.append('\n');
        }
        for (Map.Entry<String, String> x : left.entrySet()) b.append(x.getKey()).append('=').append(x.getValue()).append('\n');
        return b.toString();
    }

    void line(String l) {
        int h = l.indexOf('#');
        if (h >= 0) l = l.substring(0, h);
        int e = l.indexOf('=');
        if (e > 0) m.put(l.substring(0, e).trim(), l.substring(e + 1).trim());
    }

    static final int HOME = 0, MAPS = 1, PHONE = 2, MUSIC = 3, APP = 4, SIRI = 5, ACTIONS = 6;    // what a button can open
    private static final String[] SETTING = {"home_button", "map_button", "phone_button", "media_button", "app_button", "siri_button"};
    private static final int[] DEFAULT = {294, 260, 5, 251, -1, Buttons.VOICE};     // the app has no button until you pick one

    /** The action's button as an Android key code, -1 for none. 1 is the default button, as in 1.0.0. */
    int key(int action) {
        String v = str(SETTING[action]).toLowerCase(java.util.Locale.US);
        // Settings from before 1.3.0 don't mention Siri: it gets the voice button, unless that already has a job here
        if (action == SIRI && v.isEmpty()) for (int a = 0; a < SIRI; a++) if (key(a) == Buttons.VOICE) return -1;
        if (v.isEmpty() || v.equals("1")) return DEFAULT[action];
        int n = Buttons.code(v);
        if (n < 0) n = num(SETTING[action], -1, 2, 999);
        return n == Buttons.PHONE && action != PHONE ? -1 : n;      // that one answers calls and switches phones
    }

    /** What a key opens, -1 for nothing. If two have the same button, the first in the list above has it. */
    int action(int key) {
        for (int a = 0; a < SETTING.length; a++) if (key > 0 && key(a) == key) return a;
        return -1;
    }
    static String setting(int action) { return SETTING[action]; }

    boolean on(String k) { return !"0".equals(m.get(k)); }      // every feature is on unless set to 0
    boolean yes(String k) { return "1".equals(m.get(k)); }       // the few that are off unless set to 1
    String str(String k) { String v = m.get(k); return v == null ? "" : v; }
    int num(String k, int d, int min, int max) {
        try { int v = Integer.parseInt(str(k)); return v < min || v > max ? d : v; }
        catch (NumberFormatException x) { return d; }
    }
}

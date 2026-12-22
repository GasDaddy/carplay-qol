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

    void line(String l) {
        int h = l.indexOf('#');
        if (h >= 0) l = l.substring(0, h);
        int e = l.indexOf('=');
        if (e > 0) m.put(l.substring(0, e).trim(), l.substring(e + 1).trim());
    }

    boolean on(String k) { return !"0".equals(m.get(k)); }      // every feature is on unless set to 0
    String str(String k) { String v = m.get(k); return v == null ? "" : v; }
    int num(String k, int d, int min, int max) {
        try { int v = Integer.parseInt(str(k)); return v < min || v > max ? d : v; }
        catch (NumberFormatException x) { return d; }
    }
}

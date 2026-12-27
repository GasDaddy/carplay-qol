package com.carplayqol;

import java.util.Locale;

/**
 * Presses Reconnect by itself when a phone is linked with the car but its CarPlay doesn't start. No Android classes
 * here, so it runs in host tests.
 *
 * One try each time a phone connects, and never after CarPlay has run on that connection: then somebody ended it, or
 * went to the radio. Only the car's own Wi-Fi starts it over, because that takes CarPlay's hotspot away. After a try
 * that didn't help it stays quiet for a while, also if the phone comes and goes.
 *
 * A phone that linked while the car was on Wi-Fi needs no wait: the car gave up on that link after 40 s, and the hotspot
 * coming back doesn't change that (Dec 26, 23:32). Only then: NEMESIS also restarts the hotspot during a normal start.
 */
final class Auto {
    static final long POLL = 2000;
    static final long LINKED_MS = 20000;        // CarPlay is normally up within 10 s of the link
    static final long NO_SPOT_MS = 10000;       // NEMESIS brings the hotspot back about 7 s after the car's Wi-Fi goes off
    static final long SETTLE_MS = 4000;         // the hotspot is on again, but the link is from before that
    static final long GONE_MS = 15000;          // a phone often drops off and comes back while it's connecting
    static final long QUIET_MS = 5 * 60000;

    interface Env {
        boolean session();      // CarPlay runs, on a cable or without
        String linked();        // address of the phone whose CarPlay link is up, or null
        int hotspot();          // as in Switcher.Env
        boolean held();         // not now: a call, or the driver is on the Wi-Fi screen or adding a phone
        void log(String s);
    }

    private final Env e;
    private String phone;
    private boolean done, old;      // old: linked while the car was on Wi-Fi
    private long since = -1, noSpot = -1, spotAt = -1, goneAt = -1, triedAt = -1;

    Auto(Env e) { this.e = e; }

    /** Every POLL ms. busy: a switch or reconnect is under way. True: reconnect now. */
    boolean step(boolean on, boolean busy, long now) {
        if (busy) { done = true; old = false; restart(); return false; }       // by hand, or ours: that was the try
        if (e.session()) { done = true; old = false; triedAt = goneAt = -1; restart(); return false; }
        int spot = e.hotspot();
        if (spot != Switcher.ON) spotAt = -1; else if (spotAt < 0) spotAt = now;
        String p = e.linked();
        if (spot == Switcher.WIFI) { done = false; old = p != null; restart(); return false; }
        if (p == null) {
            old = false;
            restart();
            if (goneAt < 0) goneAt = now;
            if (now - goneAt >= GONE_MS) { phone = null; done = false; }
            return false;
        }
        goneAt = -1;
        p = p.toUpperCase(Locale.US);
        if (!p.equals(phone)) { old &= phone == null; phone = p; done = false; restart(); }
        if (!on || done || e.held() || triedAt >= 0 && now - triedAt < QUIET_MS) { restart(); return false; }
        if (since < 0) since = now;
        if (spot != Switcher.OFF) noSpot = -1; else if (noSpot < 0) noSpot = now;
        boolean off = noSpot >= 0 && now - noSpot >= NO_SPOT_MS;
        boolean late = old && spotAt >= 0 && now - spotAt >= SETTLE_MS;
        if (!off && !late && now - since < LINKED_MS) return false;
        e.log("auto: " + (late ? "linked before the hotspot was on" : (off ? "no hotspot " : "no CarPlay ") + (now - since) / 1000 + " s after the link came up") + ", reconnecting");
        done = true;
        old = false;
        triedAt = now;
        restart();
        return true;
    }

    private void restart() { since = noSpot = -1; }
}

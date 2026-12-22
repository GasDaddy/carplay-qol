package com.carplayqol;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Moves wireless CarPlay to another paired iPhone. No Android classes here, so it runs in host tests.
 *
 * Connecting Bluetooth alone isn't enough (all seen in logs from a car):
 *  - PPManager's "CarPlay phone" address stays on the old phone after its session ends, and NEMESIS's
 *    Bluetooth part then ignores the new phone's CarPlay (SPP) link: "another phone already runs a
 *    projection". So it is cleared once no session runs.
 *  - A link that opened before that is never looked at again: it is closed and opened once more.
 *  - If the phone doesn't open the link itself, we do, as the car's own CarPlay button does.
 *  - The old phone is still on the car's Wi-Fi and takes the session back within a second. The root
 *    service (scripts/common.sh, hold_off) keeps it out for a while; accepted() tells it when.
 */
final class Switcher {
    static final long POLL = 250;
    static final long SWITCH_MS = 45000, BACK_MS = 30000;
    static final long ACCEPT_AFTER = 1000, OPEN_AFTER = 3000, OPEN_EVERY = 8000, REDO_AFTER = 20000, REOPEN = 700, BT_AGAIN = 12000;

    interface Env {
        List<String[]> phones();        // paired iPhones: {address, name}
        boolean live();                 // the stock app has CarPlay running or starting
        String address();               // PPManager's CarPlay phone, "" if none
        void clearAddress();
        String handsFree();             // hands-free phone's address or null
        boolean linkUp(String a);       // CarPlay (SPP) link
        boolean openLink(String a);
        boolean closeLink(String a);
        boolean connect(String a);
        void accepted(String a);        // a switch to a is under way
        void notice(String s);
        void log(String s);
    }

    private final Env e;
    private String[] to, back;
    private boolean busy, returning, told, stale;
    private long start, hfAt, upAt, openedAt, reopenAt, noHfAt;
    private int opens, redos, connects;

    Switcher(Env e) { this.e = e; }

    boolean busy() { return busy; }
    void stop() { busy = false; }

    /** wanted: part of a name or an address, or null for the next phone. order: the phones setting. */
    void start(String wanted, String order, long now) {
        if (busy) { e.notice("Already switching CarPlay."); return; }
        List<String[]> all = candidates(e.phones(), order);
        String on = current();
        boolean session = on != null;
        if (!session) on = e.handsFree();
        String[] t = pick(all, wanted, on);
        e.log("switch: phones " + names(all) + ", on " + (on == null ? "none" : name(all, on)) + ", to " + (t == null ? "none" : t[1]));
        if (t == null) { e.notice(wanted != null ? "No paired iPhone matches \"" + wanted + "\"." : "No other iPhone is paired."); return; }
        if (session && t[0].equalsIgnoreCase(on)) { e.notice("CarPlay is already on " + t[1] + "."); return; }
        back = on == null || on.equalsIgnoreCase(t[0]) ? null : new String[] {on, name(all, on)};
        e.notice("Switching CarPlay to " + t[1] + "...");
        if (!e.connect(t[0])) { e.notice("Couldn't start the switch to " + t[1] + "."); return; }
        begin(t, false, now);
    }

    void status(String order) {
        List<String[]> all = candidates(e.phones(), order);
        String on = current(), hf = e.handsFree();
        String s = "CarPlay: " + (on == null ? "none" : name(all, on)) + ". Phones: " + names(all);
        e.log("status: " + s + "; hands-free " + (hf == null ? "none" : name(all, hf)));
        e.notice(s);
    }

    private String current() {
        String a = e.address();
        return a == null || a.isEmpty() || !e.live() ? null : a;
    }

    private void begin(String[] t, boolean ret, long now) {
        to = t; returning = ret; busy = true; told = stale = false; start = now;
        hfAt = upAt = openedAt = reopenAt = noHfAt = -1;
        opens = redos = connects = 0;
    }

    /** Every POLL ms while busy(). */
    void step(long now) {
        if (!busy) return;
        if (to[0].equalsIgnoreCase(current())) {
            busy = false;
            e.notice(returning ? "Couldn't reach the other iPhone. CarPlay is back on " + to[1] + "." : "CarPlay: " + to[1]);
            return;
        }
        if (now - start >= (returning ? BACK_MS : SWITCH_MS)) {
            if (returning || back == null) {
                busy = false;
                e.notice("CarPlay didn't start on " + to[1] + ". Pick a phone in Device Connections.");
            } else {
                e.notice("Couldn't reach " + to[1] + ". Going back to " + back[1] + ".");
                begin(back, true, now);
                e.accepted(to[0]);          // lets the old phone back in
                told = true;
                e.connect(to[0]);
            }
            return;
        }
        if (!told && now - start >= ACCEPT_AFTER) { told = true; e.accepted(to[0]); }
        link(now);
    }

    private void link(long now) {
        if (e.live()) { upAt = -1; return; }        // the old session is still ending
        String a = e.address(), t = to[0];
        boolean up = e.linkUp(t);
        if (a != null && !a.isEmpty() && !a.equalsIgnoreCase(t)) {
            if (up) stale = true;
            e.clearAddress();
            e.log("link: cleared the old phone's CarPlay address" + (up ? ", link was already up" : ""));
        }
        if (reopenAt >= 0) {
            if (now < reopenAt) return;
            reopenAt = -1; openedAt = now; upAt = -1;
            e.log("link: opening again -> " + e.openLink(t));
        } else if (up) {
            if (upAt < 0) { upAt = now; e.log("link: up"); }
            if (redos < 2 && (stale || now - upAt >= REDO_AFTER)) {
                redos++;
                e.log("link: " + (stale ? "opened too early" : "no CarPlay on it") + ", closing -> " + e.closeLink(t));
                stale = false; upAt = -1; reopenAt = now + REOPEN;
            }
        } else if (t.equalsIgnoreCase(e.handsFree())) {
            upAt = noHfAt = -1; stale = false;
            if (hfAt < 0) hfAt = now;
            if (opens < 3 && now - hfAt >= OPEN_AFTER && (openedAt < 0 || now - openedAt >= OPEN_EVERY)) {
                opens++; openedAt = now;
                e.log("link: opening, try " + opens + " -> " + e.openLink(t));
            }
        } else {
            upAt = hfAt = -1; stale = false;
            if (noHfAt < 0) noHfAt = now;
            if (connects < 2 && now - noHfAt >= BT_AGAIN) {
                connects++; noHfAt = now;
                e.log("link: not on Bluetooth yet, connecting again -> " + e.connect(t));
            }
        }
    }

    // ---- which phone ----
    static List<String[]> candidates(List<String[]> all, String order) {
        if (order == null || order.trim().isEmpty()) return all;
        List<String[]> r = new ArrayList<>();
        for (String w : order.split(","))
            if (!w.trim().isEmpty()) for (String[] p : all) if (matches(p, w.trim()) && !r.contains(p)) r.add(p);
        return r;
    }

    static String[] pick(List<String[]> l, String wanted, String on) {
        if (wanted != null && !wanted.trim().isEmpty()) {
            for (String[] p : l) if (matches(p, wanted.trim())) return p;
            return null;
        }
        if (l.isEmpty()) return null;
        for (int i = 0; i < l.size(); i++)
            if (l.get(i)[0].equalsIgnoreCase(on)) return l.size() == 1 ? null : l.get((i + 1) % l.size());
        return l.get(0);
    }

    static boolean matches(String[] p, String w) {
        return p[0].equalsIgnoreCase(w) || p[1] != null && p[1].toLowerCase(Locale.US).contains(w.toLowerCase(Locale.US));
    }
    static String name(List<String[]> l, String a) {
        for (String[] p : l) if (p[0].equalsIgnoreCase(a)) return p[1];
        return "the phone ending " + a.substring(Math.max(0, a.length() - 5));
    }
    static String names(List<String[]> l) {
        StringBuilder b = new StringBuilder();
        for (String[] p : l) b.append(b.length() == 0 ? "" : ", ").append(p[1]);
        return "[" + b + "]";
    }
}

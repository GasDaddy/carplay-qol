package com.carplayqol;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Moves wireless CarPlay to another paired iPhone. No Android classes here, so it runs in host tests.
 *
 * Connecting Bluetooth alone isn't enough (all seen in logs from a car):
 *  - PPManager's "CarPlay phone" address stays on the old phone after its session ends, and NEMESIS's
 *    Bluetooth part then ignores the new phone's CarPlay (SPP) link: "another phone already runs a
 *    projection". So it is cleared once no session runs.
 *  - A link that opened before that is never looked at again: it is closed and opened once more.
 *  - If the phone doesn't open the link itself, we do, as the car's own CarPlay button does.
 *  - Connecting the new phone ends the old one's CarPlay at once. So first we ask over Bluetooth whether the
 *    new phone is there at all, and leave CarPlay alone if it isn't. An iPhone that answers joins by itself
 *    within seconds, next to the one with CarPlay: we wait for that, because it can also drop off again.
 *  - The old phone can come back on its own first. Then the car waits up to 40 s for its CarPlay, which can't
 *    start while the root service keeps it out, and nothing else can. So its link is closed at once.
 *  - The car can have two phones on Bluetooth, and refuses to connect one that already is. Then only the
 *    link has to be opened.
 *  - When it has to go back, the old phone's link is up, but nothing runs on it: that is opened afresh too.
 *  - The car lists CarPlay as running for up to 40 s while it only waits for the phone to start AirPlay over
 *    Wi-Fi. That isn't a switch yet: only active() is. If it takes too long, the link is opened afresh.
 *  - Sometimes CarPlay doesn't start at all until the head unit is restarted. What can keep it from starting is only
 *    in memory: that same address, NEMESIS's mark that CarPlay "was ended, waits for its button" (each switch leaves
 *    it on the old phone; opening the link takes it off), or a link nothing runs on. reconnect() clears all three.
 *  - The iPhone needs the car's hotspot. The car's Wi-Fi screen turns that off, and with the car's Wi-Fi off nothing
 *    turned it back on (Dec 26, 22:18: link up, CarPlay icon in Device Connections, no hotspot to join). So without a
 *    session the hotspot comes first. While the car itself is on Wi-Fi it can't have one.
 *  - The old phone is still on the car's Wi-Fi and takes the session back within a second. The root
 *    service (scripts/common.sh, hold_off) keeps it out for a while; accepted() tells it when.
 */
final class Switcher {
    static final long POLL = 250;
    static final long LOOK_MS = 14000, SETTLE = 500, SETTLE_MAX = 5000, SWITCH_MS = 35000, NO_BT_MS = 15000, BACK_MS = 30000;
    static final long ACCEPT_AFTER = 1000, OPEN_AFTER = 3000, OPEN_EVERY = 8000, REDO_AFTER = 15000, REOPEN = 700, BT_AGAIN = 7000, FRESH_AFTER = 1500;
    static final long SKIP_MS = 5 * 60000, ENDED = 1500, EVICT_EVERY = 3000, HOTSPOT_MS = 15000, HOTSPOT_AGAIN = 5000;
    static final int ON = 1, OFF = 0, CHANGING = 2, WIFI = -1;

    interface Env {
        List<String[]> phones();        // paired iPhones: {address, name}
        boolean live();                 // the stock app has CarPlay running or starting
        boolean active();               // the iPhone's CarPlay session has really started
        String address();               // PPManager's CarPlay phone, "" if none
        void clearAddress();
        String handsFree();             // hands-free phone's address or null
        boolean joined(String a);       // on Bluetooth with the car, for calls or music
        boolean linkUp(String a);       // CarPlay (SPP) link
        boolean openLink(String a);
        boolean closeLink(String a);
        boolean connect(String a);
        void look(String a);            // starts asking whether the phone is there
        int near(String a);             // 1: it is, -1: it isn't, 0: don't know yet
        void accepted(String a);        // a switch to a is under way
        void reconnecting(String a);    // the same phone again: nobody is kept out, and the car's log is saved
        boolean front();                // CarPlay is on screen
        int hotspot();                  // the car's own: ON, OFF, CHANGING, or WIFI: the car is on someone else's
        void startHotspot();
        void show();                    // puts it there, if the car doesn't by itself
        void notice(String s);
        void log(String s);
    }

    private final Env e;
    private final Map<String, Long> missed = new HashMap<>();   // address -> when a switch to it failed
    private String[] to, back;
    private boolean busy, looking, returning, again, told, stale, fresh, ended, front, needsHotspot;
    private long start, hfAt, upAt, openedAt, reopenAt, noHfAt, thereAt, joinedAt, seenAt, idleAt, evictAt, askedAt;
    private int opens, redos, connects;

    Switcher(Env e) { this.e = e; }

    boolean busy() { return busy; }
    void stop() { busy = false; }

    /** wanted: part of a name or an address, or null for the next phone. order: the phones setting. */
    void start(String wanted, String order, long now) {
        if (busy) { e.notice("Already switching CarPlay."); return; }
        front = e.front();
        List<String[]> all = candidates(e.phones(), order);
        String on = current();
        boolean session = on != null;
        if (!session && !e.live() && (wanted == null || wanted.trim().isEmpty())) {     // a hold, and CarPlay isn't up at all
            String[] h = here(e.phones());
            Long at = h == null ? null : missed.get(key(h));
            if (h != null && (at == null || now - at >= SKIP_MS)) { reconnect(now); return; }   // next hold: the next phone
        }
        if (!session) on = e.handsFree();
        String[] t = pick(all, wanted, on);
        if (wanted == null || wanted.trim().isEmpty()) t = skipMissed(all, on, t, now);
        e.log("switch: phones " + names(all) + ", on " + (on == null ? "none" : name(all, on)) + ", to " + (t == null ? "none" : t[1]));
        if (t == null) { e.notice(wanted != null ? "No paired iPhone matches \"" + wanted + "\"." : "No other iPhone is paired."); return; }
        if (session && t[0].equalsIgnoreCase(on)) { e.notice("CarPlay is already on " + t[1] + "."); return; }
        back = on == null || on.equalsIgnoreCase(t[0]) ? null : new String[] {on, name(all, on)};
        if (!session) { if (!onWifi()) go(t, true, now); return; }       // nothing to lose
        e.notice("Looking for " + t[1] + "...");
        to = t; busy = looking = true; start = now; thereAt = joinedAt = -1;
        e.look(t[0]);
    }

    /** CarPlay again on the phone that's here, for when it doesn't start by itself. */
    void reconnect(long now) {
        if (busy) { e.notice("Already switching CarPlay."); return; }
        List<String[]> all = e.phones();
        String on = current();
        if (on != null && e.active()) { e.notice("CarPlay is already on " + name(all, on) + "."); return; }
        String[] t = here(all);
        if (t == null) for (String[] p : all) if (p[0].equalsIgnoreCase(e.address())) t = p;
        if (t == null && !all.isEmpty()) t = all.get(0);
        if (t == null) { e.notice("No iPhone is paired."); return; }
        String a = e.address();
        e.log("reconnect: " + t[1] + (e.joined(t[0]) ? ", on Bluetooth" : ", not on Bluetooth") + (e.linkUp(t[0]) ? ", link up" : ", no link")
                + ", hotspot " + (e.hotspot() == ON ? "on" : e.hotspot() == OFF ? "off" : e.hotspot() == WIFI ? "off, car's Wi-Fi on" : "changing")
                + ", CarPlay phone " + (a == null || a.isEmpty() ? "none" : name(all, a)) + (e.live() ? ", car is waiting for CarPlay" : ""));
        if (onWifi()) return;
        e.notice("Reconnecting CarPlay on " + t[1] + "...");
        front = true;
        back = null;
        e.reconnecting(t[0]);
        if (!e.active()) e.clearAddress();
        e.connect(t[0]);        // refused if it's connected, or just coming or going: step() finds out
        begin(t, false, now);
        again = told = needsHotspot = true;
    }

    private boolean onWifi() {
        if (e.hotspot() != WIFI) return false;
        e.notice("The car's Wi-Fi is on. CarPlay can't start until you turn it off.");
        return true;
    }

    /** False while the hotspot isn't up yet. The time limits count from when it is. */
    private boolean hotspot(long now) {
        int h = e.hotspot();
        if (h == ON) {
            needsHotspot = false;
            if (askedAt < 0) return true;
            e.log("hotspot: on after " + (now - start) + " ms");
            stale = !again && e.linkUp(to[0]);      // opened while there was nothing to join
            start = seenAt = now;
            return true;
        }
        if (onWifi()) { busy = false; return false; }
        if (h == OFF && (askedAt < 0 || now - askedAt >= HOTSPOT_AGAIN)) {
            askedAt = now;
            e.log("hotspot: off, turning it on");
            e.startHotspot();
        } else if (askedAt < 0) askedAt = now;       // somebody else is at it
        if (now - start >= HOTSPOT_MS) { busy = false; e.notice("The car's hotspot doesn't start, and CarPlay needs it. Restart the head unit."); }
        return false;
    }

    /** The phone that's on Bluetooth with the car, hands-free first. */
    private String[] here(List<String[]> all) {
        String hf = e.handsFree();
        for (String[] p : all) if (p[0].equalsIgnoreCase(hf)) return p;
        for (String[] p : all) if (e.joined(p[0]) || e.linkUp(p[0])) return p;
        return null;
    }

    private void go(String[] t, boolean hotspot, long now) {
        busy = false;
        e.notice("Switching CarPlay to " + t[1] + "...");
        if (!e.connect(t[0]) && !e.joined(t[0])) { missed(t, now); e.notice("Couldn't start the switch to " + t[1] + "."); return; }
        begin(t, false, now);
        needsHotspot = hotspot;
    }

    private void looked(long now) {
        int n = e.near(to[0]);
        boolean in = e.joined(to[0]) || e.linkUp(to[0]);
        if (n <= 0) thereAt = -1; else if (thereAt < 0) thereAt = now;
        if (!in) joinedAt = -1; else if (joinedAt < 0) joinedAt = now;
        boolean ready = joinedAt >= 0 && now - joinedAt >= SETTLE || thereAt >= 0 && now - thereAt >= SETTLE_MAX;
        if (!ready && n >= 0 && now - start < LOOK_MS) return;
        looking = false;
        e.log("look: " + (ready ? in ? "connected" : "there, not connected" : n < 0 ? "not there" : "no steady answer") + " after " + (now - start) + " ms");
        if (ready) { go(to, false, now); return; }
        busy = false;
        missed(to, now);
        e.notice(to[1] + " isn't nearby. CarPlay stays on " + back[1] + ".");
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
        to = t; returning = ret; busy = true; looking = again = told = stale = fresh = ended = needsHotspot = false; start = seenAt = now;
        hfAt = upAt = openedAt = reopenAt = noHfAt = idleAt = evictAt = askedAt = -1;
        opens = redos = connects = 0;
    }

    /** Every POLL ms while busy(). */
    void step(long now) {
        if (!busy) return;
        if (looking) { looked(now); return; }
        if (needsHotspot && !hotspot(now)) return;
        String on = current();
        boolean active = on != null && e.active();
        if (active) idleAt = -1; else if (idleAt < 0) idleAt = now;
        ended |= !e.live() || idleAt >= 0 && now - idleAt >= ENDED;       // the old session is over
        if (reopenAt < 0 && active && to[0].equalsIgnoreCase(on)) {
            busy = false;
            missed.remove(key(to));
            if (!returning || front) e.show();
            e.notice(returning ? "Couldn't switch iPhones. CarPlay is back on " + to[1] + "." : "CarPlay: " + to[1]);
            return;
        }
        if (ended && active && !returning && back != null && back[0].equalsIgnoreCase(on)) {      // it took CarPlay back
            busy = false;
            missed(to, now);
            e.accepted(on);
            if (front) e.show();
            e.notice("Couldn't switch iPhones. CarPlay is back on " + back[1] + ".");
            return;
        }
        if ((returning || again) && !fresh) {                  // it may look as if CarPlay is back, waiting on the old link
            if (now - start < FRESH_AFTER) return;
            fresh = true;
            if (e.linkUp(to[0])) {
                redos++;
                e.log("link: starting afresh, closing -> " + e.closeLink(to[0]));
                e.clearAddress();
                reopenAt = now + REOPEN;
            }
            return;
        }
        if (e.joined(to[0]) || e.linkUp(to[0]) || to[0].equalsIgnoreCase(on)) seenAt = now;
        if (now - start >= (returning ? BACK_MS : SWITCH_MS) || !returning && now - seenAt >= NO_BT_MS) {
            if (!returning) missed(to, now);
            if (returning || back == null) {
                busy = false;
                if (again && now - seenAt >= NO_BT_MS) e.notice("Couldn't reach " + to[1] + ". Is its Bluetooth on?");
                else e.notice("CarPlay didn't start on " + to[1] + (again ? ". Restart the head unit if it doesn't work the next time either." : ". Pick a phone in Device Connections."));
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
        String a = e.address(), t = to[0];
        boolean waiting = t.equalsIgnoreCase(a) && !e.active();     // for this phone to start AirPlay
        if (ended && e.live() && !e.active() && !waiting && a != null && !a.isEmpty()) {
            if (evictAt >= 0 && now - evictAt < EVICT_EVERY) return;
            evictAt = now; upAt = hfAt = -1; noHfAt = now;
            boolean closed = e.closeLink(a);
            e.clearAddress();
            e.log("link: the other phone came back first, closing -> " + closed + (e.joined(t) ? "" : ", connecting again -> " + e.connect(t)));
            return;
        }
        if (e.live() && !waiting && !((returning || again) && reopenAt >= 0)) { upAt = -1; return; }     // the old session is still ending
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
        } else if (e.joined(t)) {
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

    private static String key(String[] p) { return p[0].toUpperCase(Locale.US); }
    private void missed(String[] p, long now) { missed.put(key(p), now); }

    /** With three or more phones, one that isn't there would get every turn: pass over those that failed
     *  in the last few minutes. If that leaves none, all of them get another turn. */
    private String[] skipMissed(List<String[]> l, String on, String[] first, long now) {
        String[] t = first;
        for (int i = 0; t != null && i < l.size(); i++, t = pick(l, null, t[0])) {
            if (t[0].equalsIgnoreCase(on)) break;       // all the way round
            Long at = missed.get(key(t));
            if (at == null || now - at >= SKIP_MS) {
                if (t != first) e.log("switch: passing over " + first[1] + ", not reached a moment ago");
                return t;
            }
        }
        missed.clear();
        return first;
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

package com.carplayqol;

import java.util.*;

/** A small model of the car, with the traps found in its logs. */
public class SwitcherTest {
    static final String A = "AA:00:00:00:00:0A", B = "BB:00:00:00:00:0B";
    static class Car implements Switcher.Env {
        List<String[]> phones = new ArrayList<>(Arrays.asList(new String[] {A, "Ann's"}, new String[] {B, "Bob's"}));
        Set<String> away = new HashSet<>(); String addr = A, hf = A, target; boolean live = true, up, reachable = true, opensItself = true, accepts = true;
        long now, t0 = -1, oldEnds = 1000, sessAt = -1; int opens, closes, connects; List<String> said = new ArrayList<>(), told = new ArrayList<>();
        boolean dead; List<String> kept = new ArrayList<>(); public void reconnecting(String a) { kept.add(a); }     // dead: links open, CarPlay never starts
        // the car's hotspot: without it links open, but CarPlay can't start
        int spot = 1, spotAsks; long spotAt = -1; boolean spotWorks = true;
        public int hotspot() { return spotAt >= 0 ? now >= spotAt ? (spot = 1) : 2 : spot; }
        public void startHotspot() { spotAsks++; if (spotWorks) spotAt = now + 2000; }
        void link() { up = true; if (dead || hotspot() != 1) return; if (B.equals(target)) links++; if (addr.isEmpty() || addr.equals(target)) sessAt = now + 1000; }
        void advance(long t) { now = t; if (t0 < 0) return; long d = t - t0;
            if (d >= oldEnds && sessAt < 0) live = false;
            if (sneaks && d == 2000 && target.equals(B)) { sneaks = reachable = false; sneaked = waiting = live = true; addr = hf = A; }
            if (reachable && d == 3300 && opensItself) link();
            if (reachable && d >= 3800) hf = target;
            if (waitsAgain && !reachable && d == 3000 && target.equals(B)) { waiting = live = true; addr = A; }
            if (sessAt >= 0 && t >= sessAt) { live = true; addr = target; } }
        public List<String[]> phones() { return phones; }
        public boolean live() { return live; }
        // airplayOn: which opening of the link makes the phone start AirPlay (1: the first); until then the car only waits
        int airplayOn = 1, links; public boolean active() { return live && !waiting && (!addr.equals(B) || links >= airplayOn); }
        public String address() { return addr; }
        public void clearAddress() { addr = ""; }
        public String handsFree() { return hf; }
        boolean both;       // B is on Bluetooth already, for music only
        // looking for it makes a phone that's there join next to the other one, and 'drops': it's gone again after that long
        long drops = -1; int evicted; boolean joinsNext = true, sneaks, sneaked;
        boolean next(String a) { return joinsNext && t0 < 0 && a.equals(looked) && !away.contains(a) && near > 0 && now - lookAt >= 2000 && (drops < 0 || now - lookAt < 2000 + drops); }
        public boolean joined(String a) { return a.equals(hf) || both && a.equals(B) || next(a); }
        public boolean linkUp(String a) { return waiting && a.equals(A) || up && a.equals(target); }
        public boolean openLink(String a) { opens++; link(); return true; }
        public boolean closeLink(String a) { closes++; if (sneaked && a.equals(A)) { sneaked = waiting = live = false; evicted++; t0 = now; reachable = !away.contains(B); return true; } up = false; if (a.equals(A) && waiting) { waiting = false; live = false; } return true; }
        public boolean connect(String a) { connects++; if (!accepts) return false; if (both && a.equals(B)) { reachable = opensItself = false; if (!live) { target = a; t0 = now; return false; } } if (!a.equals(target)) { target = a; t0 = now; sessAt = -1; up = false; if (a.equals(A)) reachable = true; if (!away.isEmpty()) reachable = !away.contains(a); } return true; }
        boolean waitsAgain; String looked; long lookAt; int near = 1; boolean waiting;     // waiting: the old phone's link is up, no CarPlay on it
        public void look(String a) { looked = a; lookAt = now; }
        public int near(String a) { return now - lookAt < 1500 ? 0 : drops >= 0 && now - lookAt >= 2000 + drops ? 0 : away.contains(a) ? now - lookAt < 10000 ? 0 : -1 : near; }
        public void accepted(String a) { told.add(a); }
        boolean front = true; int shows; public boolean front() { return front; } public void show() { shows++; }
        public void notice(String s) { said.add(s); }
        public void log(String s) { }
    }
    static Car run(Car c) {
        Switcher s = new Switcher(c); s.start(null, "", 0);
        for (long t = 50; t <= 120000 && s.busy(); t += 50) { c.advance(t); if (t % 250 == 0) s.step(t); }
        ok(!s.busy(), "finishes"); return c;
    }
    /** Holds the button at c.now and returns the phone tried first, then lets it finish. */
    static String hold(Switcher s, Car c, String order) {
        s.start(null, order, c.now); String t = c.looked;
        for (long i = c.now + 50, end = i + 120000; i <= end && s.busy(); i += 50) { c.advance(i); if (i % 250 == 0) s.step(i); }
        ok(!s.busy(), "finishes"); return t;
    }
    static int home(String v) { Conf c = new Conf(); c.line("home_button=" + v); return c.key(Conf.HOME); }
    /** CarPlay comes to the front at frontAt, the iPhone draws it 500 ms later; a touch before that is lost. */
    static class H implements HomePress.Env {
        long now, frontAt, coversAt = -1; int shows, touches; boolean hit, was, canShow = true;
        H(boolean was, long frontAt) { this.was = was; this.frontAt = was ? -500 : frontAt; if (!was && frontAt < 0) this.frontAt = Long.MAX_VALUE; }
        public boolean front() { return now >= frontAt && !(coversAt >= 0 && now >= coversAt && frontAt < coversAt); }
        public void show() { shows++; if (canShow) frontAt = now + 150; }
        public boolean touch() { touches++; hit = front() && now >= frontAt + 500; return true; }
        public void sleep(long ms) { now += ms; }
        public void log(String s) { }
    }
    static int n;
    static void ok(boolean b, String w) { if (!b) throw new AssertionError(w); n++; }
    static String last(Car c) { return c.said.get(c.said.size() - 1); }

    public static void main(String[] x) {
        Car c = run(new Car());
        ok(c.addr.equals(B) && c.closes == 0 && c.opens == 0 && last(c).equals("CarPlay: Bob's"), "plain switch");
        ok(c.told.equals(Arrays.asList(B)), "root service told once");
        ok(c.shows == 1, "CarPlay put on screen");
        c = new Car(); c.front = false; c.reachable = false; run(c);
        ok(c.addr.equals(A) && c.shows == 0, "back on the old phone: the screen stays as it was");
        c = new Car(); c.reachable = false; run(c);
        ok(c.addr.equals(A) && c.shows == 1, "back on the old phone, CarPlay was on screen: again");
        c = new Car(); c.oldEnds = 4000; run(c);
        ok(c.addr.equals(B) && c.closes == 1 && c.now < 14000, "link opened too early: reopened");
        c = new Car(); c.opensItself = false; run(c);
        ok(c.addr.equals(B) && c.opens == 1, "phone doesn't open the link: we do");
        c = new Car(); c.reachable = false; run(c);
        ok(c.addr.equals(A) && last(c).contains("back on Ann's") && c.told.equals(Arrays.asList(B, A)) && c.now < 25000, "answers, but doesn't connect: goes back within 25 s, was " + c.now);
        c = new Car(); c.reachable = false; c.waitsAgain = true; run(c);
        ok(c.addr.equals(A) && c.live && !c.waiting && last(c).contains("back on Ann's") && c.now <= 22000, "Dec 24, 16:44: old link without CarPlay is opened afresh, was " + c.now);
        c = new Car(); c.away.add(B); run(c);
        ok(c.live && c.connects == 0 && c.closes == 0 && c.told.isEmpty() && last(c).equals("Bob's isn't nearby. CarPlay stays on Ann's.") && c.now < 11000, "not nearby: CarPlay isn't touched");
        c = new Car(); c.near = 0; run(c);
        ok(c.addr.equals(A) && c.live && c.connects == 0 && last(c).contains("stays on Ann's"), "can't tell: CarPlay isn't touched");
        c = new Car(); c.drops = 250; run(c);
        ok(c.live && c.connects == 0 && c.told.isEmpty() && last(c).contains("stays on Ann's"), "Dec 25, 10:01: answers, drops off again: CarPlay isn't touched");
        c = new Car(); c.joinsNext = false; run(c);
        ok(c.addr.equals(B) && c.now < 14000, "there, but doesn't join by itself: goes ahead, was " + c.now);
        c = new Car(); c.sneaks = true; run(c);
        ok(c.evicted == 1 && c.addr.equals(B) && last(c).equals("CarPlay: Bob's") && c.now < 15000, "Dec 25, 10:01: old phone comes back first: put off at once, was " + c.now + c.said);
        c = new Car(); c.live = false; run(c);
        ok(c.looked == null, "no CarPlay running: nothing to protect");
        c = new Car(); c.accepts = c.joinsNext = false; run(c);
        ok(c.told.isEmpty() && last(c).startsWith("Couldn't start"), "refused: nothing blocked");
        c = new Car(); c.both = true; c.live = false; finish(new Switcher(c), c, "bob");
        ok(c.connects == 1 && c.opens == 1 && c.addr.equals(B) && last(c).equals("CarPlay: Bob's"), "both on Bluetooth, no CarPlay: connect refused, link opened");
        c = new Car(); c.live = false; c.spot = 0; finish(new Switcher(c), c, "bob");
        ok(c.spotAsks == 1 && c.addr.equals(B) && last(c).equals("CarPlay: Bob's"), "no CarPlay, no hotspot: turned on for a switch too, was " + c.now + c.said);
        c = new Car(); run(c); ok(c.spotAsks == 0, "CarPlay runs: the hotspot isn't touched");
        c = new Car(); c.airplayOn = 2; run(c);
        ok(c.addr.equals(B) && c.closes == 1 && last(c).equals("CarPlay: Bob's") && c.now > 15000 && c.now < 30000, "Dec 25, 09:44: AirPlay doesn't start: link opened afresh, was " + c.now);
        c = new Car(); c.airplayOn = 99; run(c);
        ok(!c.said.contains("CarPlay: Bob's") && c.addr.equals(A) && last(c).contains("back on Ann's") && c.told.equals(Arrays.asList(B, A)) && c.now < 80000, "never starts: not called done, goes back, was " + c.now + " " + c.said);
        c = new Car(); c.both = true; run(c);
        ok(c.opens == 1 && c.addr.equals(B) && last(c).equals("CarPlay: Bob's"), "both on Bluetooth, CarPlay on the first");
        c = new Car(); c.phones.remove(1); run(c);
        ok(c.connects == 0 && last(c).equals("No other iPhone is paired."), "one phone");
        c = new Car(); c.live = false; c.hf = null; run(c);
        ok(c.target.equals(A), "stale address without a session isn't the current phone");
        String C = "CC:00:00:00:00:0C";
        c = new Car(); c.phones.add(new String[] {C, "Cat's"}); c.away.add(B); Switcher s = new Switcher(c);
        ok(hold(s, c, "").equals(B) && c.addr.equals(A), "three phones: the next one isn't there, back to the first");
        ok(hold(s, c, "").equals(C) && c.addr.equals(C), "next hold passes over it");
        ok(hold(s, c, "").equals(A) && c.addr.equals(A), "and round again");
        c.now += Switcher.SKIP_MS; ok(hold(s, c, "").equals(B), "tried again after a few minutes");
        c.away.add(C); ok(hold(s, c, "").equals(C) && hold(s, c, "").equals(B), "none there: all get another turn");
        s.start("bob", "", c.now); ok(c.looked.equals(B), "asked for by name: never passed over"); s.stop();
        c = new Car(); c.away.add(B); s = new Switcher(c);
        ok(hold(s, c, "").equals(B) && hold(s, c, "").equals(B), "two phones: same one again");
        c.away.clear(); c.away.add("x"); ok(hold(s, c, "").equals(B) && c.addr.equals(B), "and it works once it's there");
        c = new Car(); List<String[]> l = c.phones; l.add(new String[] {"CC", "Bob's iPad"}); l.add(new String[] {B, "Bob's"});
        ok(Switcher.names(Switcher.candidates(l, "bob, ann")).startsWith("[Bob's, Bob's iPad"), "order setting");
        ok(Switcher.pick(l, "zed", A) == null && Switcher.pick(l, B.toLowerCase(), A)[0].equals(B), "by name or address");
        Conf k = new Conf(); k.line("a = 0 # off"); k.line("#b=0"); k.line("n=99"); k.line("phones=Ann,Bob ");
        ok(!k.on("a") && k.on("b") && k.num("n", 5, 0, 50) == 5 && k.str("phones").equals("Ann,Bob"), "settings");
        ok(new Conf().key(Conf.HOME) == 294 && home("Screen_Star") == 279 && home("map") == 260 && home("off") == -1 && home("300") == 300
                && home("5") == -1 && home("sta") == -1, "home button setting");
        H h = new H(true, 0); ok(HomePress.go(h, true, true, 700) && h.hit && h.now < 100 && h.shows == 0, "CarPlay up: at once");
        h = new H(false, 70); ok(HomePress.go(h, true, false, 700) && h.hit && h.shows == 0, "star brings CarPlay up: touch waits for it");
        h = new H(false, -1); ok(HomePress.go(h, true, false, 700) && h.hit && h.shows == 1, "it doesn't: we do");
        h = new H(true, -1); h.coversAt = 100; ok(HomePress.go(h, false, true, 700) && h.hit && h.shows == 1, "the car's own screen covers CarPlay");
        h = new H(true, 0); ok(HomePress.go(h, false, true, 700) && h.hit && h.shows == 0, "or doesn't");
        h = new H(false, -1); h.canShow = false; ok(!HomePress.go(h, true, false, 700) && h.touches == 0, "never in front: no blind touch");
        auto(); reconnect();
        report();
        buttons();
        apps();
        siri();
        mute();
        System.out.println(n + " checks passed");
    }

    /** wanted: a name, or null for Reconnect on the settings screen. */
    static Car finish(Switcher s, Car c, String wanted) {
        long from = c.now;
        if (wanted == null) s.reconnect(from); else s.start(wanted, "", from);
        for (long i = from + 50; i <= from + 120000 && s.busy(); i += 50) { c.advance(i); if (i % 250 == 0) s.step(i); }
        ok(!s.busy(), "finishes"); return c;
    }
    static void reconnect() {
        Car c = new Car(); c.live = false; c.addr = B; finish(new Switcher(c), c, null);
        ok(c.addr.equals(A) && last(c).equals("CarPlay: Ann's") && c.kept.equals(Arrays.asList(A)) && c.told.isEmpty() && c.now < 8000, "reconnect: the car still remembered the other phone, was " + c.now + c.said);
        c = new Car(); c.waiting = true; c.opensItself = false; finish(new Switcher(c), c, null);
        ok(c.addr.equals(A) && c.closes == 1 && c.opens == 1 && last(c).equals("CarPlay: Ann's") && c.now < 6000, "reconnect: link up, nothing on it, was " + c.now + c.said);
        c = new Car(); c.live = false; c.addr = ""; c.opensItself = false; finish(new Switcher(c), c, null);
        ok(c.opens == 1 && c.addr.equals(A) && last(c).equals("CarPlay: Ann's"), "reconnect: 'ended, waits for its button': we open the link");
        c = new Car(); c.live = false; c.hf = null; c.addr = B; finish(new Switcher(c), c, null);
        ok(c.connects > 0 && c.addr.equals(B), "reconnect: none on Bluetooth: the last CarPlay phone");
        c = new Car(); finish(new Switcher(c), c, null);
        ok(c.connects == 0 && c.closes == 0 && c.addr.equals(A) && c.live && last(c).equals("CarPlay is already on Ann's."), "reconnect: running CarPlay isn't touched");
        c = new Car(); c.phones.clear(); c.live = false; c.hf = null; finish(new Switcher(c), c, null); ok(last(c).equals("No iPhone is paired."), "reconnect: no phones");
        c = new Car(); c.live = false; c.addr = ""; c.waiting = true; c.spot = 0; finish(new Switcher(c), c, null);
        ok(c.spotAsks == 1 && c.closes == 1 && c.opens == 1 && c.addr.equals(A) && last(c).equals("CarPlay: Ann's") && c.now < 9000, "Dec 26, 22:18: no hotspot: that first, then the link, was " + c.now + c.said);
        c = new Car(); c.live = false; c.addr = ""; c.spot = 0; c.spotAt = 3000; finish(new Switcher(c), c, null);
        ok(c.spotAsks == 0 && c.addr.equals(A), "reconnect: the car is turning its hotspot on itself: waits");
        c = new Car(); c.live = false; c.addr = ""; c.spot = 0; c.spotWorks = false; finish(new Switcher(c), c, null);
        ok(c.closes == 0 && last(c).contains("hotspot doesn't start") && c.now <= 16000, "reconnect: no hotspot, says so, was " + c.now + c.said);
        c = new Car(); c.live = false; c.addr = ""; c.spot = -1; finish(new Switcher(c), c, null);
        ok(c.spotAsks == 0 && c.connects == 0 && c.closes == 0 && c.kept.isEmpty() && last(c).startsWith("The car's Wi-Fi is on."), "reconnect: the car is on Wi-Fi: left alone");
        c = new Car(); c.live = c.accepts = false; c.addr = A; c.hf = null; finish(new Switcher(c), c, null);
        ok(c.connects == 2 && last(c).equals("Couldn't reach Ann's. Is its Bluetooth on?") && c.now >= 15000 && c.now < 17000, "Dec 26, 22:20: refused at first isn't the end, was " + c.connects + " " + c.now + c.said);
        c = new Car(); c.live = false; c.addr = B; Switcher s = new Switcher(c); s.start(null, "", 0);
        ok(c.kept.equals(Arrays.asList(A)) && c.target.equals(A) && s.busy(), "a hold without CarPlay reconnects the phone that's here"); s.stop();
        c = new Car(); c.live = false; c.addr = ""; c.dead = true; s = new Switcher(c); finish(s, c, null);
        ok(last(c).contains("didn't start on Ann's. Restart the head unit") && c.told.isEmpty() && c.now <= 36000, "reconnect: gives up, was " + c.now + c.said);
        s.start(null, "", c.now); ok(B.equals(c.target) && c.kept.size() == 1, "and the next hold tries the other phone"); s.stop();
    }

    static class Link implements Auto.Env {
        String phone; int spot = 1; boolean session, held; long now; Auto a = new Auto(this);
        public boolean session() { return session; } public String linked() { return phone; }
        public int hotspot() { return spot; } public boolean held() { return held; } public void log(String s) { }
        /** Seconds until it reconnects, or -1 if it doesn't within s seconds. */
        int in(int s) { return in(s, true, false); }
        int in(int s, boolean on, boolean busy) {
            for (long from = now, end = now + s * 1000L; now < end; ) { now += Auto.POLL; if (a.step(on, busy, now)) return (int) (now - from) / 1000; }
            return -1;
        }
    }
    static void auto() {
        Link l = new Link(); ok(l.in(300) == -1, "auto: no phone linked");
        l.phone = A; int s = l.in(60); ok(s >= 20 && s <= 24, "auto: linked, no CarPlay, was " + s);
        ok(l.in(3600) == -1, "auto: once");
        l.phone = null; l.in(20); l.phone = A; s = l.in(60); ok(s >= 20 && s <= 24, "auto: next time the phone connects");
        l.phone = null; l.in(20); l.phone = A; ok(l.in(200) == -1, "auto: quiet after a try that didn't help, also if the phone comes back");
        l = new Link(); l.phone = A; l.in(8); l.session = true; l.in(60); l.session = false; ok(l.in(3600) == -1, "auto: CarPlay was ended: stays ended");
        l.spot = -1; ok(l.in(600) == -1, "auto: not while the car is on Wi-Fi");
        l.spot = 2; l.in(4); l.spot = 0; s = l.in(60); ok(s >= 10 && s <= 14, "Dec 26, 23:01: no hotspot after the car's Wi-Fi, was " + s);
        l = new Link(); l.phone = A; l.spot = 0; l.in(8); l.spot = 2; l.in(2); l.spot = 1; l.in(4); l.session = true; ok(l.in(60) == -1, "auto: NEMESIS brought the hotspot back in time");
        l = new Link(); l.phone = A; l.spot = 0; l.held = true; ok(l.in(120) == -1, "auto: not in a call or on the Wi-Fi screen");
        l.held = false; s = l.in(60); ok(s >= 10 && s <= 14, "auto: afterwards it counts from the start, was " + s);
        l = new Link(); l.phone = A; ok(l.in(120, false, false) == -1, "auto: switched off");
        l = new Link(); l.phone = A; l.in(10); l.in(2, true, true); ok(l.in(600) == -1, "auto: not after a switch or reconnect by hand");
        l = new Link(); l.phone = A; l.in(10); l.phone = null; l.in(6); l.phone = A; s = l.in(60); ok(s >= 20 && s <= 24, "auto: a link that drops starts the wait again");
        l = new Link(); l.phone = A; l.in(60); l.phone = B; ok(l.in(200) == -1, "auto: another phone right after a failed try waits too");
        // Dec 26, 23:32, now without the wait
        l = new Link(); l.phone = A; l.spot = -1; l.in(144); l.held = true; l.spot = 2; l.in(2); l.spot = 0; l.in(4); l.spot = 2; l.in(2); l.spot = 1;
        ok(l.in(10) == -1, "auto: still on the Wi-Fi screen"); l.held = false; s = l.in(60); ok(s <= 2, "auto: linked while on Wi-Fi, no wait, was " + s); ok(l.in(600) == -1, "auto: and once");
        l = new Link(); l.phone = A; l.spot = -1; l.in(10); l.spot = 0; l.in(4); l.spot = 1; s = l.in(60); ok(s >= 4 && s <= 6, "auto: left the screen first, hotspot later, was " + s);
        l = new Link(); l.phone = A; l.spot = -1; l.in(10); l.spot = 1; l.in(2); l.session = true; ok(l.in(60) == -1, "auto: CarPlay started by itself after Wi-Fi");
        l = new Link(); l.spot = -1; l.in(10); l.spot = 1; l.in(10); l.phone = A; s = l.in(60); ok(s >= 20 && s <= 24, "auto: linked after Wi-Fi: the usual wait, was " + s);
        l = new Link(); l.phone = A; l.spot = -1; l.in(10); l.spot = 1; l.phone = null; l.in(2); l.phone = A; s = l.in(60); ok(s >= 20 && s <= 24, "auto: linked again by itself: the usual wait, was " + s);
        l = new Link(); l.phone = A; l.in(8); l.spot = 0; l.in(2); l.spot = 2; l.in(2); l.spot = 1; s = l.in(60); ok(s >= 8 && s <= 12, "Dec 26, 21:56: NEMESIS restarting the hotspot doesn't cut the wait short, was " + s);
        // a try that worked: the next connection isn't kept waiting
        l = new Link(); l.phone = A; l.in(60); l.session = true; l.in(10); l.session = false; l.phone = null; l.in(20); l.phone = A; s = l.in(60); ok(s >= 20 && s <= 24, "auto: after one that worked");
    }

    static void report() {
        List<String> raw = Arrays.asList("== settings", "phones=Ann,Zoë   # mine", "app=podcasts",
                "== app log", "12-25 10:10:39.100 switch: phones [Ann's, Bob's 16], on Ann's, to Bob's 16", "12-25 10:10:39.200 Bluetooth: Old Phone gone",
                "12-25 10:10:39.300 notice: CarPlay: BOB'S 16", "12-25 10:10:39.400 notice: No paired iPhone matches \"Granny\".", "12-25 10:10:40 Granny and Old Phone, Anna, Annex",
                "== service log", "12-25 10:10:41 hotspot client ending 61:af: 3 connections", "12-25 10:10:42 hotspot: 61:AF REACHABLE", "12-25 10:10:43 sent SWITCH to Mum", "Mum fe80::1c46:ae75:640:55b0 at 10:10:43",
                "== head unit log, now", "12-25 10:10:44.100 I/WlcpBridge( 1639): sppConnected addr=AA:BB:CC:DD:61:AF bound=true", "12-25 10:10:44.200 I/CarPlay_( 1118): [ DipoService ] song: Secret Song",
                "12-25 10:10:44.300 I/[1313164544]( 1148): dipo iap2 wireless: waiting for AirPlay", "12-25 10:10:44.350 I/[1313164544]( 1148): nav: 1 Secret Street", "12-25 10:10:44.400 I/hostapd ( 4179): wlan0: AP-STA-CONNECTED 11:22:33:44:55:66 peer=LEGACY",
                "12-25 10:10:44.500 D/hostapd ( 4179): passphrase=secret", "12-25 10:10:44.600 I/CarPlay_( 1118): [ DipoService ] onSessionStarted()", "--------- beginning of /dev/log/main");
        String r = Report.scrub(raw, Arrays.asList("Ann's", null, "Bob's 16"));
        for (String s : new String[] {"Ann's", "Ann,", "Zo", "Bob", "BOB", "Old Phone", "Granny", "Mum", "61:", "AA:BB", "11:22", "ae75", "ecret", "beginning"}) ok(!r.contains(s), "report: no " + s + " in\n" + r);
        for (String s : new String[] {"app=podcasts", "Anna, Annex", "phones [Phone1, Phone2], on Phone1, to Phone2", "notice: CarPlay: Phone2", "client ending address", "AP-STA-CONNECTED address", "waiting for AirPlay", "onSessionStarted()", "10:10:43"}) ok(r.contains(s), "report: has " + s + " in\n" + r);
        String a = r.substring(r.indexOf("ending address") + 7, r.indexOf(": 3 conn")); ok(r.contains("hotspot: " + a + " REACHABLE") && r.contains("addr=" + a + " bound"), "report: one address, one label");
        List<String> big = new ArrayList<>(); big.add("== app log"); for (int i = 0; i < 1600; i++) big.add("line " + i + ".");
        r = Report.scrub(big, new ArrayList<String>()); ok(!r.contains("line 99.") && r.contains("line 100.") && r.contains("(100 earlier lines left out)"), "report: the last lines");
    }

    static Conf conf(String... l) { Conf c = new Conf(); for (String x : l) c.line(x); return c; }
    static void buttons() {
        Conf d = conf("siri_button=off"), old = conf("map_button=1", "phone_button=0", "media_button=1", "home_button=star", "siri_button=off");
        ok(d.action(260) == Conf.MAPS && d.action(5) == Conf.PHONE && d.action(251) == Conf.MUSIC && d.action(294) == Conf.HOME
                && d.action(255) == -1 && d.action(0) == -1 && d.action(-1) == -1, "default buttons");
        ok(old.action(260) == Conf.MAPS && old.action(5) == -1 && old.action(251) == Conf.MUSIC && old.action(294) == Conf.HOME, "1.0.0's 1 and 0");
        ok(!Buttons.needsFilter(d) && !Buttons.needsFilter(old) && !Buttons.needsFilter(conf("home_button=media", "map_button=nav", "siri_button=off"))
                && !Buttons.needsFilter(conf("home_button=off", "map_button=off", "phone_button=off", "media_button=off", "siri_button=off")), "filter stays off unless needed");
        ok(Buttons.needsFilter(conf("swap_tracks=1")) && Buttons.needsFilter(conf("home_button=mode")) && Buttons.needsFilter(conf("media_button=star", "home_button=off")), "and on when it is");
        ok(conf("home_button=map").action(260) == Conf.HOME && Buttons.taken(conf("home_button=map"), 260) == -1, "home first when two share a button");
        ok(Buttons.taken(conf("home_button=mode"), 254) == Conf.HOME && Buttons.taken(conf("map_button=300"), 300) == Conf.MAPS && Buttons.taken(d, 254) == -1 && Buttons.taken(d, 294) == -1, "taken from the car");
        ok(Buttons.swapped(166) == Remote.HOLD_NEXT && Buttons.swapped(167) == Remote.HOLD_PREVIOUS && Buttons.swapped(225) == Remote.HOLD_PREVIOUS
                && Buttons.swapped(226) == Remote.HOLD_NEXT && Buttons.swapped(254) == 0, "swapped tracks");
        ok(Buttons.assign(d, Conf.HOME, 254).toString().equals("{home_button=mode}"), "a free button");
        ok(Buttons.assign(d, Conf.MAPS, 294).toString().equals("{home_button=map, map_button=star}"), "a used one: they trade");
        ok(Buttons.assign(conf("map_button=off"), Conf.MAPS, 294).toString().equals("{home_button=off, map_button=star}"), "nothing to trade");
        ok(Buttons.assign(d, Conf.PHONE, 251).toString().equals("{media_button=off, phone_button=media}"), "nobody else gets the phone button");
        ok(Buttons.assign(d, Conf.HOME, 5) == null && Buttons.assign(d, Conf.HOME, 24) == null && Buttons.assign(d, Conf.PHONE, 5) != null, "buttons that can't be used");
        ok(Buttons.assign(d, Conf.HOME, 294).toString().equals("{home_button=star}"), "the same one again");
        Conf o = after(d, Buttons.turnOff(d, Conf.HOME)); ok(o.key(Conf.HOME) == -1 && Buttons.back(o, Conf.HOME) == 294, "off, and it remembers the button");
        Conf nav = conf("app_button=nav"); o = after(nav, Buttons.turnOff(nav, Conf.APP)); ok(o.key(Conf.APP) == -1 && Buttons.back(o, Conf.APP) == 255, "the app's too");
        o.line("map_button=nav"); ok(Buttons.back(o, Conf.APP) == -1, "its button opens something else by now: pick one");
        ok(Buttons.back(conf("app_button=off"), Conf.APP) == -1 && Buttons.back(conf("home_button=off"), Conf.HOME) == 294 && Buttons.back(conf("siri_button=off"), Conf.SIRI) == 264
                && Buttons.back(conf("siri_button=off", "app_button=voice"), Conf.SIRI) == -1, "turned off by hand or before 1.3.0: the usual button, if it's free");
        ok(Buttons.back(conf("home_button=off", "home_button_was=phone"), Conf.HOME) == -1 && Buttons.back(conf("phone_button=off"), Conf.PHONE) == 5, "never the phone button for something else");
        ok(Buttons.title(260).equals("MAP button") && Buttons.title(300).equals("Button 300"), "button names");
        for (int a = 0; a < Conf.ACTIONS; a++) for (int k : new int[] {294, 279, 260, 255, 251, 5, 254, 264, 166, 300}) {
            Map<String, String> m = Buttons.assign(d, a, k); if (m == null) continue;
            Conf c = conf(); for (Map.Entry<String, String> e : m.entrySet()) c.line(e.getKey() + "=" + e.getValue());
            int seen = 0; for (int b = 0; b < Conf.ACTIONS; b++) if (c.key(b) == k) seen++;
            if (c.action(k) != a || seen != 1) throw new AssertionError("assign " + a + " " + k + " " + m);
        }
        ok(true, "every choice opens what was asked, and only that");
        String t = "# home_button=x\nhome_button = star   # mine\n\nhold_ms=3000        # y\nphones=Ann,Bob";
        Map<String, String> m = new TreeMap<>(); m.put("home_button", "map"); m.put("swap_tracks", "1");
        String e = Conf.edit(t, m);
        ok(e.equals("# home_button=x\nhome_button=map      # mine\n\nhold_ms=3000        # y\nphones=Ann,Bob\nswap_tracks=1\n"), "settings file edited: [" + e + "]");
        ok(Conf.edit(e, m).equals(e) && Conf.edit("", m).equals("home_button=map\nswap_tracks=1\n"), "same again, and an empty file");
    }

    /** The settings after a change, as the file would have them. */
    static Conf after(Conf c, Map<String, String> change) {
        Conf n = new Conf();
        for (int a = 0; a < Conf.ACTIONS; a++) n.line(Conf.setting(a) + "=" + Buttons.setting(c.key(a)));
        for (Map.Entry<String, String> e : change.entrySet()) n.line(e.getKey() + "=" + e.getValue());
        return n;
    }

    static void apps() {
        Conf d = conf("siri_button=off"), on = conf("app_button=nav", "siri_button=off");
        ok(d.key(Conf.APP) == -1 && conf("app_button=1").key(Conf.APP) == -1 && conf("app_button=off").key(Conf.APP) == -1, "app: no button until one is picked");
        ok(on.action(255) == Conf.APP && Buttons.told(Conf.APP, 255) && !Buttons.needsFilter(on), "app: the car tells us about NAV");
        ok(Buttons.taken(conf("app_button=screen_star"), 279) == Conf.APP && Buttons.needsFilter(conf("app_button=screen_star")), "app: any other button is taken from the car");
        ok(conf("app_button=phone").action(5) == Conf.PHONE && Buttons.assign(d, Conf.APP, 5) == null, "app: never the phone button");
        ok(Buttons.assign(d, Conf.APP, 294).toString().equals("{app_button=star, home_button=off}"), "app: takes star from Home");
        ok("podcasts:".equals(Apps.url(d)) && Apps.title(d).equals("Podcasts"), "app: Podcasts unless set");
        ok("waze:".equals(Apps.url(conf("app=Waze"))) && "example:".equals(Apps.url(conf("app=example:")))
                && "https://example.com/x".equals(Apps.url(conf("app=https://example.com/x"))), "app: by name, one of your own");
        ok(Apps.url(conf("app=podcats")) == null && Apps.url(conf("app=a b:c")) == null && Apps.url(conf("app=com.example.app")) == null, "app: nonsense");
        Set<String> seen = new HashSet<>();
        for (String[] a : Apps.ALL) ok(a.length == 3 && a[0].matches("[a-z_]+") && a[2].matches("[a-z0-9]+:") && seen.add(a[0]) && seen.add(a[1]) && seen.add(a[2]), "app list: " + a[0]);
        ok(Buttons.covered(d, 294, false) && !Buttons.covered(d, 294, true), "star: taken from the car only if it opens something else there");
        ok(!Buttons.covered(d, 279, false) && Buttons.covered(conf("home_button=screen_star"), 279, false) && !Buttons.covered(conf("home_button=off"), 294, false)
                && !Buttons.covered(conf("home_button=nav"), 255, false), "star: only a star that opens CarPlay Home");
    }

    static void siri() {
        Conf d = conf("siri_button=off"), on = new Conf();
        ok(d.key(Conf.SIRI) == -1 && d.action(Buttons.VOICE) == -1 && conf("siri_button=1").key(Conf.SIRI) == 264 && !Buttons.needsFilter(d), "Siri: turned off");
        ok(on.action(264) == Conf.SIRI && Buttons.taken(on, 264) == Conf.SIRI && Buttons.needsFilter(on) && conf("siri_button=voice").action(264) == Conf.SIRI, "Siri: on the voice button unless set, taken from the car");
        ok(conf("app_button=voice", "siri_button=voice").action(264) == Conf.APP && conf("app_button=voice").key(Conf.SIRI) == -1 && conf("home_button=264").key(Conf.SIRI) == -1
                && conf("siri_button=mode").action(264) == -1, "Siri: a voice button that already has a job keeps it");
        ok(Buttons.assign(on, Conf.APP, 264).toString().equals("{app_button=voice, siri_button=off}") && Buttons.assign(on, Conf.HOME, 264).toString().equals("{home_button=voice, siri_button=off}") && Buttons.assign(on, Conf.SIRI, 294) == null, "Siri: gives it up, never moves to another button");
        ok(Buttons.assign(d, Conf.SIRI, 264).toString().equals("{siri_button=voice}") && Buttons.assign(d, Conf.SIRI, 5) == null, "Siri: picked by pressing it, never the phone button");
        ok(Buttons.assign(conf("app_button=voice"), Conf.SIRI, 264).toString().equals("{app_button=off, siri_button=voice}"), "Siri: takes it from the app");
        ok(Buttons.told(Conf.SIRI, Buttons.MAP) && !Buttons.told(Conf.SIRI, Buttons.STAR) && !Buttons.told(Conf.SIRI, Buttons.MEDIA), "Siri: on other buttons");
        String ev = "service call input 5 i32 1 i32 2 i32 3 i32 0 ", at = " i32 1234 i32 1 i32 1234 i32 1 i32 0; ";
        long when = (1L << 32) + 1234;
        ok(Siri.command(5, true, when).equals("{ " + ev + "i32 0 i32 264 i32 0 i32 5 i32 0 i32 0" + at + ev + "i32 0 i32 264 i32 1 i32 5 i32 0 i32 128" + at
                + ev + "i32 1 i32 264 i32 0 i32 5 i32 0 i32 0" + at + "} >/dev/null 2>&1"), "Siri: held to start, every event of the same press");
        ok(Siri.command(5, false, when).equals("{ " + ev + "i32 0 i32 264 i32 0 i32 5 i32 0 i32 0" + at + ev + "i32 1 i32 264 i32 0 i32 5 i32 0 i32 0" + at + "} >/dev/null 2>&1"),
                "Siri: short while it's on");
    }

    static MutePress press;
    static void m(boolean muted, boolean ours, int want, String name) {
        int got = press.step(muted, ours);
        ok(got == want, name + " (got " + got + ")");
    }
    static void mute() {
        press = new MutePress();
        m(false, true, 0, "mute: first look"); m(true, true, MutePress.PAUSE, "mute: pressed"); m(true, true, 0, "mute: holding");
        m(false, true, MutePress.RESUME, "mute: un-muted, by button or volume"); m(false, true, 0, "mute: playing"); m(true, true, MutePress.PAUSE, "mute: again");
        m(false, true, MutePress.RESUME, "mute: and back");
        press = new MutePress();
        m(false, false, 0, "mute: radio"); m(true, false, 0, "mute: leaves the phone alone"); m(true, true, 0, "mute: CarPlay comes up muted"); m(false, true, 0, "mute: was never ours");
        press = new MutePress();
        m(false, true, 0, "mute: start"); m(true, true, MutePress.PAUSE, "mute: then a call"); m(true, false, MutePress.RESUME, "mute: the speakers go back for it");
        m(false, false, 0, "mute: the call un-mutes"); m(false, true, 0, "mute: after the call"); m(true, true, MutePress.PAUSE, "mute: works again");
        press = new MutePress(); m(true, true, 0, "mute: already muted when we started"); m(false, true, 0, "mute: un-muted, was never ours");
    }
}

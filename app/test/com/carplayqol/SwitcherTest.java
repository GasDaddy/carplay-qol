package com.carplayqol;

import java.util.*;

/** A small model of the car, with the traps found in its logs. */
public class SwitcherTest {
    static final String A = "AA:00:00:00:00:0A", B = "BB:00:00:00:00:0B";
    static class Car implements Switcher.Env {
        List<String[]> phones = new ArrayList<>(Arrays.asList(new String[] {A, "Ann's"}, new String[] {B, "Bob's"}));
        String addr = A, hf = A, target; boolean live = true, up, reachable = true, opensItself = true, accepts = true;
        long now, t0 = -1, oldEnds = 1000, sessAt = -1; int opens, closes, connects; List<String> said = new ArrayList<>(), told = new ArrayList<>();
        void link() { up = true; if (addr.isEmpty() || addr.equals(target)) sessAt = now + 1000; }
        void advance(long t) { now = t; if (t0 < 0) return; long d = t - t0;
            if (d >= oldEnds && sessAt < 0) live = false;
            if (reachable && d == 3300 && opensItself) link();
            if (reachable && d >= 3800) hf = target;
            if (sessAt >= 0 && t >= sessAt) { live = true; addr = target; } }
        public List<String[]> phones() { return phones; }
        public boolean live() { return live; }
        public String address() { return addr; }
        public void clearAddress() { addr = ""; }
        public String handsFree() { return hf; }
        public boolean linkUp(String a) { return up; }
        public boolean openLink(String a) { opens++; link(); return true; }
        public boolean closeLink(String a) { closes++; up = false; return true; }
        public boolean connect(String a) { connects++; if (!accepts) return false; if (!a.equals(target)) { target = a; t0 = now; sessAt = -1; up = false; if (a.equals(A)) reachable = true; } return true; }
        public void accepted(String a) { told.add(a); }
        public void notice(String s) { said.add(s); }
        public void log(String s) { }
    }
    static Car run(Car c) {
        Switcher s = new Switcher(c); s.start(null, "", 0);
        for (long t = 50; t <= 120000 && s.busy(); t += 50) { c.advance(t); if (t % 250 == 0) s.step(t); }
        ok(!s.busy(), "finishes"); return c;
    }
    static int n;
    static void ok(boolean b, String w) { if (!b) throw new AssertionError(w); n++; }
    static String last(Car c) { return c.said.get(c.said.size() - 1); }

    public static void main(String[] x) {
        Car c = run(new Car());
        ok(c.addr.equals(B) && c.closes == 0 && c.opens == 0 && last(c).equals("CarPlay: Bob's"), "plain switch");
        ok(c.told.equals(Arrays.asList(B)), "root service told once");
        c = new Car(); c.oldEnds = 4000; run(c);
        ok(c.addr.equals(B) && c.closes == 1 && c.now < 12000, "link opened too early: reopened");
        c = new Car(); c.opensItself = false; run(c);
        ok(c.addr.equals(B) && c.opens == 1, "phone doesn't open the link: we do");
        c = new Car(); c.reachable = false; run(c);
        ok(c.addr.equals(A) && last(c).contains("back on Ann's") && c.told.equals(Arrays.asList(B, A)), "not there: goes back and lets it in");
        c = new Car(); c.accepts = false; run(c);
        ok(c.told.isEmpty() && last(c).startsWith("Couldn't start"), "refused: nothing blocked");
        c = new Car(); c.phones.remove(1); run(c);
        ok(c.connects == 0 && last(c).equals("No other iPhone is paired."), "one phone");
        c = new Car(); c.live = false; c.hf = null; run(c);
        ok(c.target.equals(A), "stale address without a session isn't the current phone");
        List<String[]> l = c.phones; l.add(new String[] {"CC", "Bob's iPad"}); l.add(new String[] {B, "Bob's"});
        ok(Switcher.names(Switcher.candidates(l, "bob, ann")).startsWith("[Bob's, Bob's iPad"), "order setting");
        ok(Switcher.pick(l, "zed", A) == null && Switcher.pick(l, B.toLowerCase(), A)[0].equals(B), "by name or address");
        Conf k = new Conf(); k.line("a = 0 # off"); k.line("#b=0"); k.line("n=99"); k.line("phones=Ann,Bob ");
        ok(!k.on("a") && k.on("b") && k.num("n", 5, 0, 50) == 5 && k.str("phones").equals("Ann,Bob"), "settings");
        System.out.println(n + " checks passed");
    }
}

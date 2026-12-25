package com.carplayqol;

/** One press of the home button, without Android: when to touch CarPlay's Home icon. A touch sent before
 *  CarPlay is on screen lands on whatever was there, and looks like a dead button. */
final class HomePress {
    interface Env {
        boolean front();                // CarPlay is the screen in front
        void show();                    // ask for it
        boolean touch();                // touch the Home icon
        void sleep(long ms);
        void log(String s);
    }
    static final long CAR = 400, OPENS = 800, SHOWS = 4000, STEP = 50;

    /** @param stays    the car's own action for this button keeps or brings CarPlay up, or was stopped
     *  @param wasFront CarPlay was in front when the button went down
     *  @param settle   ms from CarPlay coming to the front until the iPhone has drawn it */
    static boolean go(Env e, boolean stays, boolean wasFront, long settle) {
        if (stays && wasFront) {
            e.sleep(30);
            return e.touch();
        }
        if (!stays) e.sleep(CAR);                       // the car opens its own screen first
        boolean f = stays ? await(e, OPENS) : e.front();
        if (f && wasFront) return e.touch();            // the car's action didn't cover it after all
        if (!f) {
            e.show();
            if (!await(e, SHOWS)) { e.log("home: CarPlay didn't come to the front"); return false; }
        }
        e.sleep(settle);
        return e.touch();
    }

    private static boolean await(Env e, long ms) {
        for (long t = 0; t < ms; t += STEP) {
            if (e.front()) return true;
            e.sleep(STEP);
        }
        return e.front();
    }
}

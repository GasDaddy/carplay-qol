package com.carplayqol;

/** What to do about a change of the car's mute. No Android in here. */
final class MutePress {
    static final int NOTHING = 0, PAUSE = 1, RESUME = 2;
    private Boolean was;                    // null: not known
    private boolean paused;                 // by us

    /** @param ours CarPlay is what's playing, and there's no call */
    int step(boolean muted, boolean ours) {
        boolean change = was != null && was != muted;
        was = muted;
        if (paused && (!muted || !ours)) { paused = false; return RESUME; }     // also for a call, or the radio
        if (change && muted && ours) { paused = true; return PAUSE; }
        return NOTHING;
    }
}

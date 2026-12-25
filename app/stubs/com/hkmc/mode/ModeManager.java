package com.hkmc.mode;
/** compile-only stand-in */
public class ModeManager {
    public ModeManager(android.content.Context c) {}
    public void registerModeKeyListener(ModeKeyListener l, int... modes) {}
    public void unregisterModeKeyListener(ModeKeyListener l) {}
    public int getCurrentMode() { return 0; }
    public int[] getAvailableMediaModes() { return null; }
    public boolean isForegroundPackage(String p) { return false; }
    public String getSwrcCustomKey() { return null; }
    public String getCustomKey() { return null; }
    public boolean changeMode(Integer mode) { return false; }
}

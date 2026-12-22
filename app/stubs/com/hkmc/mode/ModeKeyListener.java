package com.hkmc.mode;
/** compile-only stand-in for the head unit's automotive.jar class */
public class ModeKeyListener {
    public ModeKeyListener() {}
    public void onAllKeyForService(int action, int flags, int deviceId, int keyCode, int scanCode, int metaState, int repeatCount, boolean isViewHandled) {}
    public void onKeyForService(int action, int flags, int deviceId, int keyCode, int scanCode, int metaState, int repeatCount, boolean isViewHandled) {}
    public void onKey(int action, int flags, int deviceId, int keyCode, int scanCode, int metaState, int repeatCount) {}
    public void onKeyLock(boolean b) {}
    public void onKeyStuck(String s, boolean b) {}
    public void onKeySwap(boolean b) {}
    public void onRSELock(int i) {}
}

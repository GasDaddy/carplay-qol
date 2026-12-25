package com.carplayqol;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.IBinder;
import android.os.Parcel;

/** The stock CarPlay app's remote control. */
final class Remote implements ServiceConnection {
    static final int HOLD_NEXT = 4, HOLD_PREVIOUS = 5, LET_GO = 6;
    private final Context c;
    private IBinder remote;

    Remote(Context c) { this.c = c; bind(); }

    @Override public void onServiceConnected(ComponentName n, IBinder b) { remote = b; }
    @Override public void onServiceDisconnected(ComponentName n) { remote = null; }

    private void bind() {
        try { c.bindService(new Intent("android.intent.action.REMOTE_CARPLAY_SERVICE").setPackage("com.daudio.app.dipo"), this, Context.BIND_AUTO_CREATE); }
        catch (Throwable t) { L.w("CarPlay remote", t); }
    }
    void close() { try { c.unbindService(this); } catch (Throwable t) { /* not bound */ } }
    boolean ready() { return remote != null; }

    /** IRemoteCarPlayService.sendCommand(cmd, 0). Its pause() and play() only log. */
    boolean send(int cmd) {
        if (remote == null) { bind(); return false; }
        Parcel d = Parcel.obtain(), r = Parcel.obtain();
        try {
            d.writeInterfaceToken("com.hkmc.remote.media.IRemoteCarPlayService");
            d.writeInt(cmd);
            d.writeInt(0);
            remote.transact(1, d, r, 0);
            r.readException();
            return true;
        } catch (Throwable t) { L.w("CarPlay remote", t); remote = null; return false; }
        finally { d.recycle(); r.recycle(); }
    }
}

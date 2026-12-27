package com.carplayqol;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import dalvik.system.PathClassLoader;
import java.io.File;
import java.io.OutputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The head unit for Switcher: Broadcom's Bluetooth manager and PPManager, both hidden, by reflection. */
final class Car implements Switcher.Env, Auto.Env {
    private static final String BTCM = "com.broadcom.bt.hfdevice.hfbtcm.HfDeviceBTCMManager";
    private static final int APPLE = 0x4c;
    private final Context c;            // one Car for the app's life: it listens to Bluetooth
    private Object bt;

    Car(Context c) {
        this.c = c.getApplicationContext();
        IntentFilter f = new IntentFilter(BluetoothDevice.ACTION_ACL_CONNECTED);
        f.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
        f.addAction(BluetoothDevice.ACTION_UUID);
        this.c.registerReceiver(ear, f);
    }

    @Override public List<String[]> phones() {
        List<String[]> r = new ArrayList<>();
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a != null) for (BluetoothDevice d : a.getBondedDevices()) {
            String n = d.getName();
            if (iPhone(d, n)) r.add(new String[] {d.getAddress(), n == null ? d.getAddress() : n});
        }
        return r;
    }

    /** People rename their iPhones, so not by name alone: a phone whose Bluetooth vendor is Apple. */
    private static boolean iPhone(BluetoothDevice d, String name) {
        if (name != null && name.toLowerCase(java.util.Locale.US).contains("iphone")) return true;
        BluetoothClass k = d.getBluetoothClass();
        if (k != null && k.getMajorDeviceClass() != BluetoothClass.Device.Major.PHONE
                && k.getMajorDeviceClass() != BluetoothClass.Device.Major.UNCATEGORIZED) return false;
        try { return ((Integer) BluetoothDevice.class.getMethod("getVendor").invoke(d)) == APPLE; }
        catch (Throwable t) { return k != null && k.getMajorDeviceClass() == BluetoothClass.Device.Major.PHONE; }
    }

    @Override public boolean live() { return CarPlay.listed(c); }
    @Override public boolean front() { return CarPlay.front(c); }
    /** The car mostly opens CarPlay itself within a second of its start, but not always. */
    @Override public void show() {
        final Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(new Runnable() { int n; public void run() {
            if (!CarPlay.active(c) || CarPlay.front(c) || CarPlay.inCall(c)) return;
            L.i("switch: CarPlay isn't on screen, opening it");
            CarPlay.show(c, CarPlay.URL, "");
            if (++n < 2) h.postDelayed(this, 2000);
        } }, 1500);
    }
    @Override public boolean active() { return CarPlay.active(c); }

    @Override public int hotspot() {
        try {
            WifiManager w = (WifiManager) c.getSystemService(Context.WIFI_SERVICE);
            int ap = (Integer) w.getClass().getMethod("getWifiApState").invoke(w), wifi = w.getWifiState();
            return ap == 13 ? Switcher.ON : ap == 10 || ap == 12 || wifi == WifiManager.WIFI_STATE_DISABLING ? Switcher.CHANGING     // 10 to 14: hidden WIFI_AP_STATE_...
                    : wifi == WifiManager.WIFI_STATE_ENABLED || wifi == WifiManager.WIFI_STATE_ENABLING ? Switcher.WIFI : Switcher.OFF;
        } catch (Throwable t) { L.w("hotspot", t); return Switcher.ON; }        // can't tell: go on without it
    }
    /** As the car does for CarPlay, with the name and password it has saved. By root: it writes a system setting too. */
    @Override public void startHotspot() {
        try {
            java.lang.reflect.Field f = Class.forName("android.net.wifi.IWifiManager$Stub").getDeclaredField("TRANSACTION_setWifiApEnabledForConnectivity");
            f.setAccessible(true);
            if (!Root.run(c.getFilesDir(), "service call wifi " + f.getInt(null) + " i32 0 i32 1 >/dev/null 2>&1")) L.i("hotspot: the root shell didn't answer");
        } catch (Throwable t) { L.w("start hotspot", t); }
    }

    private Object pp() { return c.getSystemService("phoneprojection"); }
    @Override public String address() {
        try { Object p = pp(); return (String) p.getClass().getMethod("getCPConnectedBTAddress").invoke(p); }
        catch (Throwable t) { L.w("CarPlay address", t); return ""; }
    }
    @Override public void clearAddress() {
        try { Object p = pp(); p.getClass().getMethod("setCPConnectedBTAddress", String.class).invoke(p, ""); }
        catch (Throwable t) { L.w("clear CarPlay address", t); }
    }

    @Override public String handsFree() { return device("IbtcmGetHfpConnectedDevice"); }
    @Override public boolean joined(String a) {
        return a.equalsIgnoreCase(handsFree()) || a.equalsIgnoreCase(device("IbtcmGetA2dpConnectedDevice1"))
                || a.equalsIgnoreCase(device("IbtcmGetA2dpConnectedDevice2"));
    }
    private String device(String which) {
        try {
            Object m = manager(), d = m == null ? null : m.getClass().getMethod(which).invoke(m);
            return d == null ? null : ((BluetoothDevice) d).getAddress();
        } catch (Throwable t) { L.w(which, t); return null; }
    }
    @Override public boolean linkUp(String a) { return call("IbtcmIsSppConnectedDevice", a); }
    @Override public boolean openLink(String a) { return call("IbtcmSppConnect", a); }
    @Override public boolean closeLink(String a) { return call("IbtcmSppDisconnect", a); }
    @Override public boolean connect(String a) { return call("IbtcmConnect", a); }

    // Asking a paired phone for its services makes the car call it over Bluetooth, and leaves CarPlay and the
    // connected phone alone. A phone that's there connects; for one that isn't, the list the car already had
    // comes back after about five seconds, without a connection. One that was connected before we started listening
    // answers too, but quickly.
    private final Set<String> linked = Collections.synchronizedSet(new HashSet<String>());
    private static final int QUICK_MS = 3500;
    private volatile String asked;
    private volatile int silent;
    private volatile long askedAt, answerAt;
    private volatile boolean quick;
    private final BroadcastReceiver ear = new BroadcastReceiver() { @Override public void onReceive(Context x, Intent i) {
        BluetoothDevice d = i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
        if (d == null) return;
        String a = d.getAddress();
        if (BluetoothDevice.ACTION_UUID.equals(i.getAction())) {
            if (!a.equalsIgnoreCase(asked) || linked.contains(a)) return;
            long now = SystemClock.elapsedRealtime();
            if (silent > 0 && now - answerAt < QUICK_MS) quick = true;
            answerAt = now;
            silent++;
            return;
        }
        boolean on = BluetoothDevice.ACTION_ACL_CONNECTED.equals(i.getAction());
        if (on ? linked.add(a) : linked.remove(a)) L.i("Bluetooth: " + d.getName() + (on ? " connected" : " gone"));
    } };
    @Override public void look(String a) {
        silent = 0;
        quick = false;
        askedAt = SystemClock.elapsedRealtime();
        asked = a;
        ask(a);
    }
    private void ask(String a) {
        try { BluetoothAdapter.getDefaultAdapter().getRemoteDevice(a).fetchUuidsWithSdp(); }
        catch (Throwable t) { L.w("look", t); }
    }
    @Override public int near(String a) {
        if (quick || linked.contains(a) || a.equalsIgnoreCase(handsFree()) || linkUp(a)) return 1;
        // Once could be a busy radio. Without CarPlay the car keeps calling its phones itself, and ours has to wait.
        if (silent >= 2 || silent == 1 && SystemClock.elapsedRealtime() - askedAt > 12000) return -1;
        if (silent == 1) ask(a);            // does nothing while it's still asking
        return 0;
    }

    private boolean call(String name, String a) {
        try {
            Object m = manager();
            return m != null && Boolean.TRUE.equals(m.getClass().getMethod(name, String.class).invoke(m, a));
        } catch (Throwable t) { L.w(name, t); return false; }
    }

    private Object manager() throws Exception {
        if (bt != null) return bt;
        Class<?> k = managerClass();
        if (k == null) { L.i(BTCM + " not found"); return null; }
        for (Method m : k.getMethods()) {
            Class<?>[] p = m.getParameterTypes();
            if (!m.getName().equals("getLocalBTCMService") || p.length != 2) continue;
            Object listener = Proxy.newProxyInstance(p[1].getClassLoader(), new Class<?>[] {p[1]}, new InvocationHandler() {
                @Override public Object invoke(Object self, Method q, Object[] args) {
                    switch (q.getName()) {
                        case "hashCode": return System.identityHashCode(self);
                        case "equals": return self == args[0];
                        case "toString": return "CarPlayQoL";
                        default: return zero(q.getReturnType());
                    }
                }
            });
            Object o = m.invoke(null, c, listener);
            if (o == null) return null;
            Method ready = o.getClass().getMethod("IbtcmIsReady");
            for (int i = 0; i < 30 && !Boolean.TRUE.equals(ready.invoke(o)); i++) Thread.sleep(100);
            return bt = o;
        }
        return null;
    }

    private static Object zero(Class<?> r) {
        return r == boolean.class ? (Object) false : r == int.class ? (Object) 0 : r == long.class ? (Object) 0L : null;
    }

    private static Class<?> managerClass() {
        try { return Class.forName(BTCM); } catch (Throwable t) { /* not on the boot class path */ }
        File[] jars = new File("/system/framework").listFiles();
        if (jars != null) for (File f : jars) {
            String n = f.getName().toLowerCase(java.util.Locale.US);
            if (n.endsWith(".jar") && n.contains("broadcom"))
                try { return Class.forName(BTCM, true, new PathClassLoader(f.getPath(), Car.class.getClassLoader())); }
                catch (Throwable t) { /* next */ }
        }
        return null;
    }

    // ---- for Auto
    @Override public boolean session() {
        String usb = CarPlay.prop("sys.usb.state");
        return usb != null && usb.contains("carplay") || CarPlay.active(c);
    }
    @Override public String linked() {
        for (String[] p : phones()) if (linkUp(p[0])) return p[0];
        return null;
    }
    @Override public boolean held() {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        return CarPlay.inCall(c) || CarPlay.wifiScreen(c) || a != null && a.isDiscovering();
    }

    /** files/switch, read by the root service. */
    @Override public void accepted(String a) { tell(a); }
    @Override public void reconnecting(String a) {
        tell(a + " keep");
        new Thread("trace") { @Override public void run() {
            Root.run(c.getFilesDir(), "sh /data/nemesis/apps/carplay.qol/bin/trace.sh </dev/null >/dev/null 2>&1 & true");
        } }.start();
    }
    private void tell(String s) {
        try (OutputStream o = c.openFileOutput("switch", 0)) { o.write((System.currentTimeMillis() + " " + s + "\n").getBytes("US-ASCII")); }
        catch (Throwable t) { L.w("files/switch", t); }
    }

    @Override public void notice(String s) {
        L.i("notice: " + s);
        if (Conf.load().on("notices")) toast(c, s);
    }
    static void toast(Context c, String s) {
        c.sendBroadcast(new Intent("com.hkmc.intent.action.TOAST")
                .putExtra("com.hkmc.intent.extra.TOAST_MESSAGE", s).putExtra("com.hkmc.intent.extra.TOAST_POPUPSHOWING", true));
    }
    @Override public void log(String s) { L.i(s); }
}

package com.carplayqol;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothClass;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.content.Intent;
import dalvik.system.PathClassLoader;
import java.io.File;
import java.io.OutputStream;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

/** The head unit for Switcher: Broadcom's Bluetooth manager and PPManager, both hidden, by reflection. */
final class Car implements Switcher.Env {
    private static final String BTCM = "com.broadcom.bt.hfdevice.hfbtcm.HfDeviceBTCMManager";
    private static final int APPLE = 0x4c;
    private final Context c;
    private Object bt;

    Car(Context c) { this.c = c.getApplicationContext(); }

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

    private Object pp() { return c.getSystemService("phoneprojection"); }
    @Override public String address() {
        try { Object p = pp(); return (String) p.getClass().getMethod("getCPConnectedBTAddress").invoke(p); }
        catch (Throwable t) { L.w("CarPlay address", t); return ""; }
    }
    @Override public void clearAddress() {
        try { Object p = pp(); p.getClass().getMethod("setCPConnectedBTAddress", String.class).invoke(p, ""); }
        catch (Throwable t) { L.w("clear CarPlay address", t); }
    }

    @Override public String handsFree() {
        try {
            Object m = manager(), d = m == null ? null : m.getClass().getMethod("IbtcmGetHfpConnectedDevice").invoke(m);
            return d == null ? null : ((BluetoothDevice) d).getAddress();
        } catch (Throwable t) { L.w("hands-free phone", t); return null; }
    }
    @Override public boolean linkUp(String a) { return call("IbtcmIsSppConnectedDevice", a); }
    @Override public boolean openLink(String a) { return call("IbtcmSppConnect", a); }
    @Override public boolean closeLink(String a) { return call("IbtcmSppDisconnect", a); }
    @Override public boolean connect(String a) { return call("IbtcmConnect", a); }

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

    /** files/switch, read by the root service. */
    @Override public void accepted(String a) {
        try (OutputStream o = c.openFileOutput("switch", 0)) { o.write((System.currentTimeMillis() + " " + a + "\n").getBytes("US-ASCII")); }
        catch (Throwable t) { L.w("files/switch", t); }
    }

    @Override public void notice(String s) {
        L.i("notice: " + s);
        if (Conf.load().on("notices")) c.sendBroadcast(new Intent("com.hkmc.intent.action.TOAST")
                .putExtra("com.hkmc.intent.extra.TOAST_MESSAGE", s).putExtra("com.hkmc.intent.extra.TOAST_POPUPSHOWING", true));
    }
    @Override public void log(String s) { L.i(s); }
}

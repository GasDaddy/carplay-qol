package com.carplayqol;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;
import android.os.SystemClock;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One text file to send with a problem: settings, our logs, and the few lines of the head unit's own log that say
 *  why CarPlay did or didn't start. Phone names and addresses are replaced. */
final class Report {
    static final String NAME = "carplay-qol-report.txt";
    private static final int LINES = 1500;          // of each part, the last ones
    private static final Pattern
            // From the head unit's log only what's listed here: the rest has songs, callers and places in it
            KEEP = Pattern.compile("^[0-9-]+ [0-9:.]+ ./(?:(?:WlcpBridge|CarPlayQoL) *\\(.*|\\[1313164544\\] *\\( *[0-9]+\\): (?:bt|dipo) .*"
                    + "|hostapd *\\(.*(?:AP-STA-(?:DIS)?CONNECTED|AP-ENABLED|AP-DISABLED).*"
                    + "|CarPlay_ *\\(.*\\[ DipoService \\] (?:onSessionStarted|onSessionFinalized|setCPConnectedBTAddress)\\(\\))$"),
            MAC = Pattern.compile("(?<![0-9A-Fa-f:])(?:[0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}(?![0-9A-Fa-f:])"),
            TAIL = Pattern.compile("((?:ending|hotspot:) )([0-9A-Fa-f]{2}:[0-9A-Fa-f]{2})(?![0-9A-Fa-f]|:[0-9A-Fa-f]{2})"),
            V6 = Pattern.compile("(?i)\\b(?:fe80|f[cd][0-9a-f]{2}|2[0-9a-f]{3}):[0-9a-f:]+"),
            LIST = Pattern.compile("[Pp]hones:? \\[(.*?)\\](?:, on |; hands-free |$)"),
            NAMED = Pattern.compile("Bluetooth: (.+) (?:connected|gone)$|sent SWITCH to (.+)$|matches \"(.+)\"|(?:Looking for|Switching CarPlay to|Reconnecting CarPlay on) (.+?)\\.\\.\\.$"),
            SETTING = Pattern.compile("^\\s*phones\\s*=([^#]*)");

    /** @param raw    parts, each starting with a line "== name"
     *  @param paired names of the paired phones */
    static String scrub(List<String> raw, List<String> paired) {
        List<String> names = new ArrayList<>();
        for (String s : paired) add(names, s);
        for (String l : raw) {
            Matcher m = LIST.matcher(l);
            if (m.find()) for (String s : m.group(1).split(", ")) add(names, s);
            m = NAMED.matcher(l);
            if (m.find()) for (int i = 1; i <= m.groupCount(); i++) add(names, m.group(i));
            m = SETTING.matcher(l);
            if (m.find()) for (String s : m.group(1).split(",")) add(names, s);
        }
        final Map<String, String> label = new HashMap<>();
        for (String s : names) label.put(s, "Phone" + (label.size() + 1));
        Collections.sort(names, new Comparator<String>() { public int compare(String a, String b) { return b.length() - a.length(); } });
        List<Pattern> find = new ArrayList<>();
        for (String s : names) find.add(Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(s) + "(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE));

        Map<String, String> macs = new HashMap<>();
        StringBuilder out = new StringBuilder();
        List<String> part = new ArrayList<>();
        boolean car = false;
        for (String l : raw) {
            if (l.startsWith("== ")) {
                flush(part, out);
                out.append('\n').append(l).append('\n');
                car = l.startsWith("== head unit");
                continue;
            }
            if (car && !KEEP.matcher(l).matches()) continue;
            l = swap(MAC, l, macs);
            l = swap(TAIL, l, macs);
            l = V6.matcher(l).replaceAll("(address)");
            for (int i = 0; i < find.size(); i++) l = find.get(i).matcher(l).replaceAll(label.get(names.get(i)));
            part.add(l);
        }
        flush(part, out);
        return out.toString();
    }

    private static void add(List<String> names, String s) {
        s = s == null ? "" : s.trim();
        if (s.length() >= 2 && !s.equals("none") && !names.contains(s)) names.add(s);
    }

    private static void flush(List<String> part, StringBuilder out) {
        int skip = Math.max(0, part.size() - LINES);
        if (skip > 0) out.append("(").append(skip).append(" earlier lines left out)\n");
        for (String l : part.subList(skip, part.size())) out.append(l).append('\n');
        part.clear();
    }

    /** The same address gets the same label, also where only its end was logged. */
    private static String swap(Pattern p, String l, Map<String, String> macs) {
        Matcher m = p.matcher(l);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String a = m.group(m.groupCount() == 0 ? 0 : 2), k = a.substring(a.length() - 5).toUpperCase(Locale.US);
            if (!macs.containsKey(k)) macs.put(k, "address" + (macs.size() + 1));
            m.appendReplacement(b, Matcher.quoteReplacement((m.groupCount() == 0 ? "" : m.group(1)) + macs.get(k)));
        }
        return m.appendTail(b).toString();
    }

    // ---- on the car. Not on the main thread: it takes a few seconds.

    /** @return where it is: a USB stick's folder, "" for the head unit's own storage only, null if it failed */
    static String save(Context c) {
        File dir = c.getFilesDir(), raw = new File(dir, "report.raw"), txt = new File(dir, "report.txt");
        try {
            if (!script(dir, "collect")) { L.i("report: the root shell didn't collect the logs"); return null; }
            List<String> l = new ArrayList<>();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(raw), "UTF-8"))) { for (String s; (s = r.readLine()) != null; ) l.add(s); }
            List<String> paired = new ArrayList<>();
            BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
            if (a != null) for (BluetoothDevice d : a.getBondedDevices()) paired.add(d.getName());
            byte[] b = ("CarPlay Quality of Life report\nPhone names and addresses are replaced. Look through it before you share it.\n" + scrub(l, paired)).getBytes("UTF-8");
            L.DIR.mkdirs();
            for (File f : new File[] {txt, new File(L.DIR, NAME)}) try (OutputStream o = new FileOutputStream(f)) { o.write(b); }
            txt.setReadable(true, false);
            String usb = script(dir, "usb") ? line(new File(dir, "report.done")) : "";
            L.i("report: saved, " + b.length + " bytes" + (usb.isEmpty() ? ", no USB stick" : ", also on the USB stick"));
            return usb;
        } catch (Throwable t) { L.w("report", t); return null; }
        finally { raw.delete(); txt.delete(); }
    }

    /** Runs bin/report.sh behind the root shell's back, so buttons keep working, and waits for its report.done. */
    private static boolean script(File dir, String what) {
        File done = new File(dir, "report.done");
        done.delete();
        Root.run(dir, "sh /data/nemesis/apps/carplay.qol/bin/report.sh " + what + " </dev/null >/dev/null 2>&1 & true");
        for (long end = SystemClock.elapsedRealtime() + 20000; SystemClock.elapsedRealtime() < end; SystemClock.sleep(100)) if (done.exists()) return true;
        return false;
    }
    private static String line(File f) throws Exception {
        try (BufferedReader r = new BufferedReader(new FileReader(f))) { String s = r.readLine(); return s == null ? "" : s; }
    }
}

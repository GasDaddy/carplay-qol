package com.carplayqol;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/** The settings on the car's screen. They're kept in settings.conf, which only root may change. */
public class SettingsActivity extends Activity implements KeyFilter.Learner {
    private static final int BACK = 0xff0e1216, CARD = 0xff1b2127, LINE = 0xff2b333b, TEXT = 0xfff2f4f6, DIM = 0xffa3adb7,
            BLUE = 0xff2f80ed, GREY = 0xff39434d;
    private static final String[] OPENS = {"CarPlay Home Screen", "CarPlay Map Screen", "CarPlay Phone Screen", "CarPlay Now Playing Screen", "Fav App", "Siri"};
    private static final int[] ORDER = {Conf.HOME, Conf.MAPS, Conf.PHONE, Conf.MUSIC, Conf.SIRI, Conf.APP};
    private static final int WAIT = 15000;
    private static final Map<String, String> SAVING = new HashMap<>();     // chosen, not in the file yet

    private final Handler main = new Handler();
    private LinearLayout left, right;
    private View ask, apps;
    private LinearLayout appRows;
    private TextView askTitle, askText, auto, reconnect, tryApp;
    private boolean running;                // CarPlay, when the screen was last drawn
    private final Runnable look = new Runnable() { public void run() {
        if (CarPlay.active(SettingsActivity.this) != running) show();
        main.postDelayed(this, 2000);
    } };
    private volatile int choosing = -1;
    private int taken = -1;                 // the key that was pressed for us, until it is let go
    private final Runnable giveUp = new Runnable() { public void run() { stopAsking(); } };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        startService(new android.content.Intent(this, MainService.class));
        FrameLayout all = new FrameLayout(this);
        all.setBackgroundColor(BACK);
        LinearLayout page = column();
        page.setPadding(px(28), px(8), px(28), px(10));
        LinearLayout top = row();
        TextView t = text("CarPlay Button Preferences", 26, TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(text("Force wireless CarPlay reconnect", 18, DIM));
        top.addView(auto = button("On", BLUE, new View.OnClickListener() { public void onClick(View v) {
            save(Collections.singletonMap("auto_reconnect", conf().on("auto_reconnect") ? "0" : "1"));
        } }));
        top.addView(reconnect = button("Reconnect now", GREY, new View.OnClickListener() { public void onClick(View v) {
            startService(new android.content.Intent(SettingsActivity.this, MainService.class).setAction("com.carplayqol.action.RECONNECT"));
        } }));
        top.addView(button("Close", GREY, new View.OnClickListener() { public void onClick(View v) { finish(); } }));
        page.addView(top, new LinearLayout.LayoutParams(-1, px(54)));
        ScrollView s = new ScrollView(this);
        LinearLayout cards = row();
        cards.setGravity(Gravity.TOP);
        cards.addView(left = card(), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.leftMargin = px(20);
        cards.addView(right = card(), p);
        s.addView(cards);
        page.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
        all.addView(page);
        all.addView(ask = ask());
        all.addView(apps = apps());
        setContentView(all);
    }

    @Override protected void onResume() { super.onResume(); show(); main.postDelayed(look, 2000); }
    @Override protected void onPause() { main.removeCallbacks(look); stopAsking(); super.onPause(); }

    @Override public void onBackPressed() { if (apps.getVisibility() == View.VISIBLE) apps.setVisibility(View.GONE); else if (ask.getVisibility() == View.VISIBLE) stopAsking(); else finish(); }

    /** The file, with what's still being saved on top. */
    private static Conf conf() {
        Conf c = Conf.load();
        synchronized (SAVING) { for (Map.Entry<String, String> e : SAVING.entrySet()) c.line(e.getKey() + "=" + e.getValue()); }
        return c;
    }

    private void show() {
        final Conf c = conf();
        running = CarPlay.active(this);
        boolean by = c.on("auto_reconnect");
        auto.setText(by ? "On" : "Off");
        auto.setBackground(round(by ? BLUE : GREY, 10));
        reconnect.setBackground(round(running ? GREY : BLUE, 10));
        left.removeAllViews();
        right.removeAllViews();
        heading(left, "Buttons, while CarPlay is on");
        for (final int a : ORDER) {
            final int key = c.key(a), back = key > 0 ? key : Buttons.back(c, a);
            String b = back > 0 ? Buttons.title(back) : "No button yet";
            final boolean siri = a == Conf.SIRI;       // stays on the voice button: a switch, nothing to choose
            LinearLayout r = siri ? line(left, "Disable car's voice assistant", (key > 0 && key != Buttons.VOICE ? b : "Voice button tap (wheel)") + " starts Siri")
                    : line(left, OPENS[a], a == Conf.APP ? b + ": " + Apps.title(c) : b);
            if (a == Conf.APP) r.addView(button("Pick app", GREY, new View.OnClickListener() { public void onClick(View v) { chooseApp(); } }));
            if (!siri) r.addView(button("Change", GREY, new View.OnClickListener() { public void onClick(View v) { choose(a); } }));
            r.addView(button(key > 0 ? "On" : "Off", key > 0 ? BLUE : GREY, new View.OnClickListener() { public void onClick(View v) {
                if (key > 0) save(Buttons.turnOff(c, a));
                else if (back > 0) save(Collections.singletonMap(Conf.setting(a), Buttons.setting(back)));
                else if (siri) save(Buttons.assign(c, a, Buttons.VOICE));       // from whatever has it now
                else choose(a);
            } }));
        }
        heading(right, "More settings");
        toggle(right, "Mute button (wheel) pauses media", "Press again to play", "mute_pauses", c.on("mute_pauses"));
        toggle(right, "Swap fast forward and rewind", "Track buttons, while CarPlay is playing", "swap_tracks", c.yes("swap_tracks"));
        final boolean sw = c.on("phone_switch");
        final int ms = c.num("hold_ms", 3000, 300, 5000);
        LinearLayout r = line(right, "Hold phone button to switch iPhones", !sw ? "Moves wireless CarPlay to another iPhone"
                : "Hold for " + (ms % 1000 == 0 ? ms / 1000 + (ms == 1000 ? " second" : " seconds") : ms / 1000f + " seconds"));
        if (sw) {
            r.addView(narrow(button("\u2212", GREY, new View.OnClickListener() { public void onClick(View v) { hold(ms - 500); } })));
            r.addView(narrow(button("+", GREY, new View.OnClickListener() { public void onClick(View v) { hold(ms + 500); } })));
        }
        onOff(r, "phone_switch", sw);
        toggle(right, "Show popup overlay", "When switching phones", "notices", c.on("notices"));
        LinearLayout h = line(right, "Home button not working?", running ? "Teach home icon press" : "Start CarPlay to teach home icon press");
        if (running) h.addView(button("Teach", GREY, new View.OnClickListener() { public void onClick(View v) { Teach.start(SettingsActivity.this); } }));
        line(right, "Something not working?", "Saves a file with no personal identifiers").addView(
                button("Save report", GREY, new View.OnClickListener() { public void onClick(View v) { report(); } }));
    }

    private void chooseApp() {
        appRows.removeAllViews();
        Conf c = conf();
        String now = Apps.title(c);
        tryApp.setVisibility(CarPlay.active(this) && Apps.url(c) != null ? View.VISIBLE : View.GONE);
        LinearLayout r = null;
        for (int i = 0; i < Apps.ALL.length; i++) {
            final String[] a = Apps.ALL[i];
            if (i % 3 == 0) appRows.addView(r = row(), new LinearLayout.LayoutParams(-1, px(52)));
            TextView b = button(a[1], a[1].equals(now) ? BLUE : GREY, new View.OnClickListener() { public void onClick(View v) {
                apps.setVisibility(View.GONE);
                save(Collections.singletonMap("app", a[0]));
            } });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, px(42), 1);
            p.leftMargin = p.rightMargin = px(5);
            r.addView(b, p);
        }
        apps.setVisibility(View.VISIBLE);
    }

    private void report() {
        main.removeCallbacks(giveUp);
        askTitle.setText("Saving a report...");
        askText.setText("This takes a few seconds");
        ask.setVisibility(View.VISIBLE);
        final android.content.Context app = getApplicationContext();
        new Thread("report") { @Override public void run() {
            final String to = Report.save(app);
            main.post(new Runnable() { public void run() {
                askTitle.setText(to == null ? "Couldn't save the report" : to.isEmpty() ? "No USB stick found" : "Report saved on the USB stick");
                askText.setText(to == null ? "Try again. If it keeps happening, restart the head unit." : (to.isEmpty()
                        ? "The report is in the car's own storage: carplay-qol/" + Report.NAME + ". To take it with you, put in a USB stick and save again."
                        : "It's called " + Report.NAME + ".") + " Phone names and addresses are replaced, but look through it before you share it.");
            } });
        } }.start();
    }

    private void hold(int ms) { save(Collections.singletonMap("hold_ms", "" + Math.max(1000, Math.min(5000, ms / 500 * 500)))); }

    // ---- choosing a button by pressing it

    private void choose(int action) {
        choosing = action;
        askTitle.setText("Press the button for " + OPENS[action]);
        askText.setText("On the wheel or by the screen");
        ask.setVisibility(View.VISIBLE);
        KeyFilter.learner = this;
        KeyFilter.sync(this, true);         // keeps the press from the car; onKey below works without it
        main.removeCallbacks(giveUp);
        main.postDelayed(giveUp, WAIT);
    }

    private void stopAsking() {
        main.removeCallbacks(giveUp);
        ask.setVisibility(View.GONE);
        if (choosing < 0) return;
        choosing = -1;
        KeyFilter.learner = null;
        KeyFilter.sync(this, false);
    }

    @Override public boolean pressed(final int key) {
        if (choosing < 0 || Buttons.fixed(key) || CarPlay.inCall(this)) return false;
        main.post(new Runnable() { public void run() { chosen(key); } });
        return true;
    }

    private void chosen(int key) {
        int a = choosing;
        if (a < 0) return;                  // seen twice, or cancelled
        Conf c = conf();
        int other = c.action(key);
        Map<String, String> m = Buttons.assign(c, a, key);
        L.i("settings: pressed " + key + " for " + Conf.setting(a) + " -> " + m);
        if (m == null) {
            askText.setText("The phone button answers calls and switches iPhones, so it can only open the CarPlay Phone Screen. Press another one.");
            main.removeCallbacks(giveUp);
            main.postDelayed(giveUp, WAIT);
            return;
        }
        save(m);
        if (other >= 0 && other != a) {
            String now = m.get(Conf.setting(other));
            askTitle.setText(Buttons.title(key) + " now opens " + OPENS[a]);
            askText.setText(OPENS[other] + ": " + ("off".equals(now) ? "off" : Buttons.title(c.key(a))));
            choosing = -1;
            KeyFilter.learner = null;
            main.removeCallbacks(giveUp);
            main.postDelayed(giveUp, 3500);
        } else stopAsking();
    }

    /** Without the filter the window gets the press first; if it takes it, most of the car's own actions don't run. */
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int key = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
            if (!pressed(key)) return super.dispatchKeyEvent(e);
            taken = key;
        } else if (key != taken) return super.dispatchKeyEvent(e);
        else if (e.getAction() == KeyEvent.ACTION_UP) taken = -1;
        return true;
    }

    // ---- saving

    private void save(final Map<String, String> change) {
        synchronized (SAVING) { SAVING.putAll(change); }
        show();
        final android.content.Context app = getApplicationContext();
        new Thread("save") { @Override public void run() {
            final boolean ok = write(app.getFilesDir());
            KeyFilter.sync(app, choosing >= 0);
            main.post(new Runnable() { public void run() {
                if (ok) return;
                show();
                askTitle.setText("Couldn't save that");
                askText.setText("Try again. If it keeps happening, restart the head unit.");
                ask.setVisibility(View.VISIBLE);
                main.postDelayed(giveUp, 5000);
            } });
        } }.start();
    }

    /** For Teach. */
    static boolean store(android.content.Context c, Map<String, String> change) {
        synchronized (SAVING) { SAVING.putAll(change); }
        return write(c.getFilesDir());
    }

    private static synchronized boolean write(File dir) {
        Map<String, String> m;
        synchronized (SAVING) { m = new HashMap<>(SAVING); }
        if (m.isEmpty()) return true;
        boolean ok = false;
        try {
            StringBuilder b = new StringBuilder();
            try (BufferedReader r = new BufferedReader(new FileReader(Conf.FILE))) { for (String l; (l = r.readLine()) != null; ) b.append(l).append('\n'); }
            catch (java.io.FileNotFoundException none) { /* start a new one */ }
            File f = new File(dir, "settings.new");
            try (FileOutputStream o = new FileOutputStream(f)) { o.write(Conf.edit(b.toString(), m).getBytes("UTF-8")); }
            f.setReadable(true, false);
            Root.run(dir, "cat " + f + " > " + Conf.FILE + ".new && chmod 644 " + Conf.FILE + ".new && mv " + Conf.FILE + ".new " + Conf.FILE);
            Conf c = Conf.load();
            ok = true;
            for (Map.Entry<String, String> e : m.entrySet()) ok &= e.getValue().equals(c.str(e.getKey()));
        } catch (Throwable t) { L.w("settings", t); }
        L.i("settings: " + m + (ok ? " saved" : " NOT saved"));
        synchronized (SAVING) { for (Map.Entry<String, String> e : m.entrySet()) if (e.getValue().equals(SAVING.get(e.getKey()))) SAVING.remove(e.getKey()); }
        return ok;
    }

    // ---- views

    private View ask() {
        LinearLayout back = column();
        back.setGravity(Gravity.CENTER);
        back.setBackgroundColor(0xd9000000);
        back.setClickable(true);                // nothing behind it can be touched
        LinearLayout box = card();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(px(40), px(30), px(40), px(30));
        askTitle = text("", 28, TEXT);
        askTitle.setGravity(Gravity.CENTER);
        askText = text("", 19, DIM);
        askText.setGravity(Gravity.CENTER);
        askText.setPadding(0, px(10), 0, px(24));
        box.addView(askTitle);
        box.addView(askText);
        box.addView(button("Close", GREY, new View.OnClickListener() { public void onClick(View v) { stopAsking(); } }));
        back.addView(box, new LinearLayout.LayoutParams(px(660), -2));
        back.setVisibility(View.GONE);
        return back;
    }

    private View apps() {
        LinearLayout back = column(), box = card(), top = row();
        back.setGravity(Gravity.CENTER);
        back.setBackgroundColor(0xd9000000);
        back.setClickable(true);
        box.setPadding(px(24), px(16), px(24), px(20));
        top.addView(text("Which app is your Fav App?", 24, TEXT), new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(tryApp = button("Try it", GREY, new View.OnClickListener() { public void onClick(View v) {
            apps.setVisibility(View.GONE);
            CarPlay.open(SettingsActivity.this, conf(), Conf.APP);
        } }));
        top.addView(button("Close", GREY, new View.OnClickListener() { public void onClick(View v) { apps.setVisibility(View.GONE); } }));
        box.addView(top, new LinearLayout.LayoutParams(-1, px(54)));
        box.addView(appRows = column());
        back.addView(box, new LinearLayout.LayoutParams(px(760), -2));
        back.setVisibility(View.GONE);
        return back;
    }

    private void toggle(LinearLayout to, String title, String sub, String setting, boolean on) {
        onOff(line(to, title, sub), setting, on);
    }
    private void onOff(LinearLayout r, final String setting, final boolean on) {
        r.addView(button(on ? "On" : "Off", on ? BLUE : GREY, new View.OnClickListener() { public void onClick(View v) {
            save(Collections.singletonMap(setting, on ? "0" : "1"));
        } }));
    }

    private void heading(LinearLayout to, String s) {
        TextView t = text(s, 17, DIM);
        t.setPadding(0, px(6), 0, px(6));
        to.addView(t);
    }

    private LinearLayout line(LinearLayout to, String title, String sub) {
        View l = new View(this);
        l.setBackgroundColor(LINE);
        to.addView(l, new LinearLayout.LayoutParams(-1, 1));
        LinearLayout r = row(), words = column();
        words.addView(text(title, 20, TEXT));
        words.addView(text(sub, 16, DIM));
        r.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        to.addView(r, new LinearLayout.LayoutParams(-1, px(48)));        // six rows just fit under the car's status bar
        return r;
    }

    private TextView button(String s, int color, View.OnClickListener l) {
        TextView t = text(s, 18, Color.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(px(72));
        t.setPadding(px(18), 0, px(18), 0);
        t.setBackground(round(color, 10));
        t.setOnClickListener(l);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, px(42));
        p.leftMargin = px(10);
        t.setLayoutParams(p);
        return t;
    }

    private TextView narrow(TextView t) { t.setMinWidth(px(50)); return t; }

    private LinearLayout card() {
        LinearLayout l = column();
        l.setBackground(round(CARD, 16));
        l.setPadding(px(22), px(8), px(22), px(8));
        return l;
    }
    private LinearLayout column() { LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL); return l; }
    private LinearLayout row() { LinearLayout l = new LinearLayout(this); l.setGravity(Gravity.CENTER_VERTICAL); return l; }
    private TextView text(String s, int dp, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(dp));
        return t;
    }
    private static GradientDrawable round(int color, int r) { GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(r * 1.5f); return d; }
    private int px(int dp) { return Math.round(dp * getResources().getDisplayMetrics().density); }
}

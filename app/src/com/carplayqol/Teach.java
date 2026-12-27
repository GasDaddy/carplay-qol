package com.carplayqol;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.HashMap;
import java.util.Map;

/** Where CarPlay's Home icon is: a clear pane over CarPlay catches one touch, and that spot goes into settings.conf.
 *  Then the home button is tried there, so you can see that it's right. */
final class Teach {
    private static final int WAIT = 20000;
    private static Teach now;

    private final Context c;
    private final WindowManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private View pane;
    private int looks;
    private final Runnable end = new Runnable() { public void run() { close(); } };

    private Teach(Context c) { this.c = c; wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE); }

    /** On the main thread. */
    static void start(Context c) {
        if (now != null) now.close();
        now = new Teach(c.getApplicationContext());
        CarPlay.show(now.c, CarPlay.URL, "");
        now.open();
    }

    /** Once CarPlay is on screen and drawn. */
    private void open() {
        main.postDelayed(new Runnable() { public void run() {
            if (now != Teach.this) return;
            if (CarPlay.front(c)) main.postDelayed(new Runnable() { public void run() { if (now == Teach.this) cover(); } }, 700);
            else if (++looks < 20) open();
            else { now = null; say("CarPlay didn't open. Try again when it's running."); }
        } }, 200);
    }

    private void cover() {
        FrameLayout f = new FrameLayout(c);
        f.setBackgroundColor(0x55000000);
        LinearLayout box = new LinearLayout(c);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(px(30), px(18), px(30), px(18));
        box.setBackground(round(0xf01b2127));
        box.setClickable(true);                 // a touch on the box isn't the spot
        box.addView(text("Touch the Home button (square) in the bottom left of the CarPlay screen", 28, Color.WHITE));
        TextView t = text("This saves the spot. CarPlay should then go to its Home screen.", 18, 0xffa3adb7);
        t.setPadding(0, px(6), 0, px(14));
        box.addView(t);
        TextView no = text("Cancel", 18, Color.WHITE);
        no.setPadding(px(24), px(9), px(24), px(9));
        no.setBackground(round(0xff39434d));
        no.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { close(); } });
        box.addView(no, new LinearLayout.LayoutParams(-2, -2));
        f.addView(box, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER));
        f.setOnTouchListener(new View.OnTouchListener() { public boolean onTouch(View v, MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_UP) touched(Math.round(e.getRawX()), Math.round(e.getRawY()));
            return true;
        } });
        try {
            wm.addView(pane = f, new WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_SYSTEM_ALERT,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT));
        } catch (Throwable x) { pane = null; now = null; L.w("teach", x); say("Couldn't show the pane over CarPlay."); return; }
        main.postDelayed(end, WAIT);
    }

    private void close() {
        main.removeCallbacks(end);
        if (pane != null) try { wm.removeView(pane); } catch (Throwable t) { L.w("teach", t); }
        pane = null;
        if (now == this) now = null;
    }

    private void touched(final int x, final int y) {
        close();
        final Map<String, String> m = new HashMap<>();
        m.put("home_x", "" + x);
        m.put("home_y", "" + y);
        new Thread("teach") { @Override public void run() {
            final boolean ok = SettingsActivity.store(c, m);        // takes long enough for the pane to be gone
            main.postDelayed(new Runnable() { public void run() {
                if (ok) Home.press(c, Conf.load(), true);
                say(ok ? "Saved. CarPlay should now go to its Home screen." : "Couldn't save the spot. Try again.");
            } }, 400);
        } }.start();
    }

    private void say(String s) { Car.toast(c, s); }
    private int px(int dp) { return Math.round(dp * c.getResources().getDisplayMetrics().density); }
    private TextView text(String s, int dp, int color) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextColor(color);
        t.setGravity(Gravity.CENTER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(dp));
        return t;
    }
    private static GradientDrawable round(int color) { GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(20); return d; }
}

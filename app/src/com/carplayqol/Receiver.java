package com.carplayqol;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** The car's shortcut broadcasts, plus the requests of the package's root service and scripts. */
public class Receiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (a == null) return;
        Intent s = new Intent(c, MainService.class);
        if (a.startsWith("com.carplayqol.action.")) s.setAction(a).putExtra("to", i.getStringExtra("to"));
        c.startService(s);
        if (s.getAction() != null || a.endsWith("BOOT_COMPLETED") || !CarPlay.up(c)) return;   // no CarPlay: stock
        Conf conf = Conf.load();
        if (a.endsWith(".MAP_SHORTCUT") || a.endsWith(".NAVI_SHORTCUT")) {
            int x = conf.action(a.endsWith(".MAP_SHORTCUT") ? Buttons.MAP : Buttons.NAV);
            if (x < 0) return;
            if (isOrderedBroadcast()) abortBroadcast();             // keep the stock navigation closed
            CarPlay.open(c, conf, x);
        } else if (a.endsWith(".CARPLAY_CALL_SHORTCUT") && conf.action(Buttons.PHONE) == Conf.PHONE) {
            if (!CarPlay.inCall(c)) CarPlay.show(c, CarPlay.PHONE, null);   // in a call the press answers or hangs up
        } else if (a.endsWith(".SWRC_CUSTOM_SHORTCUT") && conf.action(Buttons.STAR) == Conf.HOME) {
            Home.press(c, conf, false);
        }
    }
}

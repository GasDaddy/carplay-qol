package com.carplayqol;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;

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
        if (a.endsWith(".MAP_SHORTCUT") && conf.on("map_button")) {
            if (isOrderedBroadcast()) abortBroadcast();             // keep the stock navigation closed
            CarPlay.show(c, CarPlay.MAPS, null);
        } else if (a.endsWith(".CARPLAY_CALL_SHORTCUT") && conf.on("phone_button")) {
            // ringing or in a call, the press answers or hangs up: leave it alone
            if (((AudioManager) c.getSystemService(Context.AUDIO_SERVICE)).getMode() == AudioManager.MODE_NORMAL)
                CarPlay.show(c, CarPlay.PHONE, null);
        } else if (a.endsWith(".SWRC_CUSTOM_SHORTCUT")) {
            Star.press(c, conf);
        }
    }
}

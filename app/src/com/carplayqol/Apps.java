package com.carplayqol;

/** The iPhone app a button can open, by the app's own link ("podcasts:"). By app ID ("app:com.apple.podcasts") nothing
 *  happened in a real car. No answer comes back either way. No Android in here. */
final class Apps {
    static final String[][] ALL = {         // name in settings.conf, name on the screen, link
        {"podcasts", "Podcasts", "podcasts:"},
        {"music", "Apple Music", "music:"},
        {"books", "Apple Books", "ibooks:"},
        {"spotify", "Spotify", "spotify:"},
        {"youtube_music", "YouTube Music", "youtubemusic:"},
        {"amazon_music", "Amazon Music", "amznmp3:"},
        {"pandora", "Pandora", "pandora:"},
        {"siriusxm", "SiriusXM", "sxm:"},
        {"iheart", "iHeart", "iheartradio:"},
        {"tunein", "TuneIn", "tunein:"},
        {"overcast", "Overcast", "overcast:"},
        {"pocket_casts", "Pocket Casts", "pktc:"},
        {"audible", "Audible", "audible:"},
        {"libby", "Libby", "libby:"},
        {"waze", "Waze", "waze:"},
        {"google_maps", "Google Maps", "comgooglemaps:"},
        {"whatsapp", "WhatsApp", "whatsapp:"},
        {"home_assistant", "Home Assistant", "homeassistant:"},
    };

    private static String[] find(String app) {
        if (app.isEmpty()) return ALL[0];
        for (String[] a : ALL) if (a[0].equalsIgnoreCase(app)) return a;
        return null;
    }

    static String title(Conf c) {
        String[] a = find(c.str("app"));
        return a == null ? c.str("app") : a[1];
    }

    /** What to ask the iPhone for, null if the setting makes no sense. A link that isn't in the list is used as it is. */
    static String url(Conf c) {
        String v = c.str("app");
        String[] a = find(v);
        return a != null ? a[2] : v.matches("[A-Za-z][A-Za-z0-9+.-]*:\\S*") ? v : null;
    }
}

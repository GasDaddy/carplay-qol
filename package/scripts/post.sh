#!/system/bin/sh
# The owner's settings are only seeded on the first install.
. "${QOL_HERE:-/data/nemesis/apps/carplay.qol}/scripts/common.sh"
mkdir -p "$STATE"
chmod 755 "$STATE"
[ -f "$STATE/settings.conf" ] || cp "$HERE/defaults/settings.conf" "$STATE/settings.conf"
upgrade_conf
chmod 644 "$STATE/settings.conf"      # the app reads it
# A new app is in Android's "stopped" state and gets no broadcasts until one of its parts is started
load_android_env
am broadcast -n $APP/.Receiver -a android.intent.action.BOOT_COMPLETED >/dev/null 2>&1
log "installed"
exit 0

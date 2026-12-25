#!/system/bin/sh
# Runs for updates too. postun.sh removes the settings and logs after a real uninstall.
. "${QOL_HERE:-/data/nemesis/apps/carplay.qol}/scripts/common.sh"
unblock
key_filter off      # the app switches it back on after an update, if it is needed
log "uninstalling"
exit 0

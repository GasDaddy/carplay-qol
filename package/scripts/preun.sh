#!/system/bin/sh
# Runs for updates too. postun.sh removes the settings and logs after a real uninstall.
. ${QOL_HERE:-/data/nemesis/apps/carplay.qol}/scripts/common.sh
unblock
log "uninstalling"
exit 0

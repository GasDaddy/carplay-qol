#!/system/bin/sh
# After an uninstall nothing should be left. An update runs this hook too, and must keep the owner's
# settings, so wait a minute and only clean up if the package hasn't come back.
# Self-contained: NEMESIS runs a copy of this file, and the package's folder is deleted after it.
APPDIR=${QOL_HERE:-/data/nemesis/apps/carplay.qol}
STATE=${QOL_STATE:-/data/nemesis/carplay-qol}
SD=${QOL_SD:-/sdcard/carplay-qol}
(
    sleep ${QOL_WAIT:-60}
    [ -f "$APPDIR/NEMESIS.data" ] && exit 0
    for _f in settings.conf service.log service.log.old clients block.id holding trace.n \
              trace-0.log trace-1.log trace-2.log trace-3.log trace-4.log; do
        rm -f "$STATE/$_f"
    done
    rm -f "$STATE"/press.* "$SD/log.txt" "$SD/log.old.txt" "$SD/mute.txt" "$SD/carplay-qol-report.txt"
    rmdir "$STATE" "$SD"            # only if nothing else is in there
) </dev/null >/dev/null 2>&1 &
exit 0

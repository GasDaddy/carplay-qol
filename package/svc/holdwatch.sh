#!/system/bin/sh
# Root service (mode=restart): watches the wheel's phone button and asks the app to move CarPlay to
# the other iPhone when it's held and let go. It only reads the events: the car still gets every press.
. ${QOL_HERE:-/data/nemesis/apps/carplay.qol}/scripts/common.sh

wait_for_boot
trim_log
load_conf
if [ "$C_SWITCH" != 1 ]; then
    log "phone_switch=0: not watching"
    while true; do sleep 3600; done
fi
unblock   # nothing may stay blocked from before a restart
if ! wheel_dev; then
    log "holdwatch: steering wheel controller not found"
    sleep 30
    exit 1
fi
exec 3< "$DEV" || { log "holdwatch: can't read $DEV"; sleep 30; exit 1; }
log "holdwatch up: $DEV key 0x$C_KEY, hold ${C_HOLD_MS}-${C_MAX_MS} ms"
# fd 3 stays open between reads, so events that arrive while one is handled wait in the kernel.
_nl="
"
while true; do
    _raw=$(dd bs=256 count=1 <&3 2>/dev/null | hd /proc/self/fd/0 2>/dev/null)
    case "$_raw" in *:*) ;; *) break ;; esac
    # split into lines without a here-document: mksh would write a temp file for every press
    _ifs=$IFS
    IFS=$_nl
    set -f
    set -- $_raw
    IFS=$_ifs
    for line in "$@"; do
        raw_line "$line"
        if [ -n "$W_FIRE" ]; then
            log "button held $W_FIRE ms"
            trace
            session_macs
            send SWITCH
            hold_off "$MACS" &
        fi
    done
done
log "holdwatch: reading $DEV ended"
sleep 5

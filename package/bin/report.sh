#!/system/bin/sh
# For "Save report" in CarPlay Buttons. collect: the logs, for the app, which takes names and addresses out.
# usb: puts the finished report on a USB stick. files/report.done says it's finished, and where the stick is.
. "${QOL_HERE:-/data/nemesis/apps/carplay.qol}/scripts/common.sh"
F=${APPFILE%/*}
MOUNTS=${QOL_MOUNTS:-/proc/mounts}
SD=${QOL_SD:-/sdcard/carplay-qol}

part() { # part <title> <file>...
    print -r -- "== $1"; shift
    for _p in "$@"; do [ -f "$_p" ] && cat "$_p"; done
    print
}

versions() {
    print -r -- "== versions"
    for _p in ro.product.model ro.build.display.id ro.build.version.incremental; do print -r -- "$_p=$(getprop $_p)"; done
    for _p in "${HERE%/*}"/*/NEMESIS.data; do
        case "$_p" in *projection*|*carplay*) ;; *) continue ;; esac
        _i=; _v=
        while IFS= read -r _line; do
            case "$_line" in id=*) _i=${_line#id=} ;; package-version=*) _v=${_line#*=} ;; esac
        done < "$_p"
        print -r -- "$_i $_v"
    done
    if on_hotspot; then print "hotspot: on"; else print "hotspot: off"; fi
}

WHERE=
case "$1" in
    collect)
        {
            versions
            part settings "$STATE/settings.conf"
            part "service log" "$LOG.old" "$LOG"
            part "app log" "$SD/log.old.txt" "$SD/log.txt"
            for _n in 0 1 2 3 4; do [ -f "$STATE/trace-$_n.log" ] && part "head unit log, connection $_n" "$STATE/trace-$_n.log"; done
            print "== head unit log, now"
            logcat -d -b main -b system -b events -v time '[1313164544]:V' hostapd:V CarPlayQoL:V WlcpBridge:V CarPlay_:I '*:S'
        } > "$F/report.raw" 2>/dev/null
        chmod 644 "$F/report.raw" ;;
    usb)
        while read -r _dev _m _x; do
            case "$_m" in "${QOL_USB:-/storage/usb}"*) ;; *) continue ;; esac
            cat "$F/report.txt" > "$_m/carplay-qol-report.txt" && sync && WHERE=$_m && break
        done < "$MOUNTS" 2>/dev/null ;;
esac
print -r -- "$WHERE" > "$F/report.tmp"
chmod 644 "$F/report.tmp"
mv "$F/report.tmp" "$F/report.done"

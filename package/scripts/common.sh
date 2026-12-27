#!/system/bin/sh
# CarPlay Quality of Life: shared by the service and the scripts. mksh + toolbox only.
# Settings are parsed key by key; nothing read from a file is run as code.

ID=carplay.qol
APP=com.carplayqol
HERE=${QOL_HERE:-/data/nemesis/apps/$ID}
STATE=${QOL_STATE:-/data/nemesis/carplay-qol}     # settings and logs, kept across updates
LOG=$STATE/service.log

log() { print -r -- "$(date '+%m-%d %H:%M:%S') $*" >> "$LOG" 2>/dev/null; true; }

# trim_log: at service start, so the log can't grow without end (toolbox ls -l: the size is the 4th word)
trim_log() {
    [ -f "$LOG" ] || return 0
    set -- $(ls -l "$LOG")
    is_uint "$4" && [ "$4" -gt 200000 ] && mv "$LOG" "$LOG.old"
    true
}

is_uint() { case "$1" in ''|*[!0-9]*) return 1 ;; esac; return 0; }

# Services may start without init's environment; am needs BOOTCLASSPATH.
load_android_env() {
    [ -n "$BOOTCLASSPATH" ] && return 0
    [ -r /init.environ.rc ] || return 1
    while read _cmd _name _value; do
        [ "$_cmd" = export ] && export "$_name=$_value"
    done < /init.environ.rc
    true
}

wait_for_boot() {
    while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 3; done
}

# upgrade_conf: brings the owner's settings.conf from 1.0.0 to 1.1.0. Files with home_button are left alone.
upgrade_conf() {
    _f=$STATE/settings.conf
    [ -f "$_f" ] || return 0
    while IFS= read -r _line || [ -n "$_line" ]; do
        case "$_line" in home_button*=*) return 0 ;; esac
    done < "$_f"
    _home=star
    {
        while IFS= read -r _line || [ -n "$_line" ]; do
            _k=${_line%%=*}; _v=${_line#*=}; _v=${_v%%#*}
            while [ "${_k% }" != "$_k" ]; do _k=${_k% }; done
            while [ "${_v% }" != "$_v" ]; do _v=${_v% }; done
            while [ "${_v# }" != "$_v" ]; do _v=${_v# }; done
            case "$_k" in
                star_button) [ "$_v" = 0 ] && _home=off ;;
                star_x) print -r -- "home_x=$_v" ;;
                star_y) print -r -- "home_y=$_v" ;;
                hold_ms) if [ "$_v" = 800 ]; then print -r -- "hold_ms=3000        # how long to hold before letting go"
                         else print -r -- "$_line"; fi ;;
                *) print -r -- "$_line" ;;
            esac
        done < "$_f"
        print -r -- ""
        print -r -- "# The button for CarPlay Home: star, screen_star, map, nav, media, off, or an Android key code"
        print -r -- "home_button=$_home"
        print -r -- "home_wait_ms=700    # if CarPlay wasn't on screen: how long the iPhone gets to draw it"
    } > "$_f.$$" && chmod 644 "$_f.$$" && mv "$_f.$$" "$_f" && log "settings.conf brought up to 1.1.0"
    true
}

load_conf() {
    C_SWITCH=1; C_KEY=002a; C_HOLD_MS=3000; C_COOLDOWN_MS=5000; C_DEBUG=0; HOLD_OFF_S=50
    _f=$STATE/settings.conf
    [ -f "$_f" ] || _f=$HERE/defaults/settings.conf
    [ -f "$_f" ] || return 0
    while IFS= read -r _line || [ -n "$_line" ]; do
        _line=${_line%%#*}
        case "$_line" in *=*) ;; *) continue ;; esac
        _k=${_line%%=*}; _v=${_line#*=}
        while [ "${_k% }" != "$_k" ]; do _k=${_k% }; done
        while [ "${_v% }" != "$_v" ]; do _v=${_v% }; done
        while [ "${_v# }" != "$_v" ]; do _v=${_v# }; done
        case "$_k" in
            phone_switch)  case "$_v" in 0|1) C_SWITCH=$_v ;; esac ;;
            debug)         case "$_v" in 0|1) C_DEBUG=$_v ;; esac ;;
            switch_key)    case "$_v" in [0-9a-f][0-9a-f][0-9a-f][0-9a-f]) C_KEY=$_v ;; esac ;;
            hold_ms)       is_uint "$_v" && [ "$_v" -ge 300 ] && [ "$_v" -le 5000 ] && C_HOLD_MS=$_v ;;
            hold_off_s)    is_uint "$_v" && [ "$_v" -le 120 ] && HOLD_OFF_S=$_v ;;
        esac
    done < "$_f"
    true
}

# send <SWITCH|STATUS> [phone]: hands the request to the app
send() {
    load_android_env
    if [ -n "$2" ]; then am broadcast -n $APP/.Receiver -a $APP.action.$1 --es to "$2" >/dev/null 2>&1
    else am broadcast -n $APP/.Receiver -a $APP.action.$1 >/dev/null 2>&1; fi
    log "sent $1${2:+ to $2}"
}

# key_filter on|off: our entry in the accessibility services; "on" also restarts one that isn't running
key_filter() {
    load_android_env
    _cur=$(settings get secure enabled_accessibility_services)
    [ "$_cur" = null ] && _cur=
    _rest=; _had=
    _o=$IFS; IFS=:
    for _e in $_cur; do
        case "$_e" in "$APP"/*) _had=1 ;; ?*) _rest=${_rest:+$_rest:}$_e ;; esac
    done
    IFS=$_o
    if [ -n "$_had" ]; then
        settings put secure enabled_accessibility_services "$_rest"
        [ -n "$_rest" ] || settings put secure accessibility_enabled 0
    fi
    [ "$1" = on ] || return 0
    settings put secure enabled_accessibility_services "${_rest:+$_rest:}$APP/$APP.KeyFilter"
    settings put secure accessibility_enabled 1
}

# ---- the hold: the button down for hold_ms ----------------------------------------------------
# The car sends no separate code for a long press, and says nothing while a button is held. So each
# press starts a timer, which switches when it runs out if the button is still down (press.N is there).
# The timer is never killed: on the car, that took the whole service down with it.

W_DOWN=
W_N=0              # presses so far
W_LAST=            # when the last switch fired; empty: none yet

# hw_line <line>: sets W_EV to down, short (let go too soon) or held when the line is one of ours.
# Runs in the caller's shell (no subshell), so it keeps W_DOWN between lines.
hw_line() {
    W_EV=
    set -- $1
    _ts=
    while [ $# -gt 3 ]; do
        case "$1" in *.*\]) _ts=${1#\[} ; _ts=${_ts%\]} ;; esac
        shift
    done
    [ $# -eq 3 ] || return 0
    [ "$1" = 0001 ] || return 0
    [ "$2" = "$C_KEY" ] || return 0
    [ -n "$_ts" ] || return 0
    _s=${_ts%%.*}; _u=${_ts#*.}
    is_uint "$_s" && is_uint "$_u" || return 0
    _ms=$(( 10#$_s * 1000 + 10#$_u / 1000 ))
    case "$3" in
        00000001)
            # Event times are clock times, so _ms wraps in mksh's 32-bit maths. Differences stay right;
            # a negative one means the clock was set back or it was long ago, so it's no cooldown.
            _since=$C_COOLDOWN_MS
            [ -n "$W_LAST" ] && _since=$(( _ms - W_LAST ))
            [ "$_since" -lt 0 ] && _since=$C_COOLDOWN_MS
            [ "$_since" -ge "$C_COOLDOWN_MS" ] || return 0
            W_DOWN=$_ms
            W_EV=down ;;
        00000000)
            [ -n "$W_DOWN" ] || return 0
            _held=$(( _ms - W_DOWN ))
            W_DOWN=
            if [ "$_held" -ge "$C_HOLD_MS" ]; then W_LAST=$_ms; W_EV=held; else W_EV=short; fi ;;
    esac
}

now_ms() { read -r _a _b < /proc/uptime; _a=${_a%%.*}${_a#*.}; NOW=$(( 10#$_a * 10 )); }

# hold_timer: in the background, from the moment the button goes down
hold_timer() {
    exec 3<&-
    now_ms; _end=$((NOW + C_HOLD_MS))
    [ "$C_HOLD_MS" -ge 1000 ] && sleep $((C_HOLD_MS / 1000))       # toolbox sleep: whole seconds only
    now_ms
    while [ "$NOW" -lt "$_end" ]; do sleep 0; now_ms; done
    [ -f "$STATE/press.$1" ] || exit 0          # let go
    log "button held for $C_HOLD_MS ms"
    trace
    session_macs
    send SWITCH
    hold_off "$MACS"
}

# hold_event: acts on what hw_line found
hold_event() {
    case "$W_EV" in
        down)
            load_conf             # so changes on the settings screen work from the next press
            [ "$C_SWITCH" = 1 ] || { W_DOWN=; return 0; }
            rm -f "$STATE/press.$W_N"      # by name: the service runs with set -f, so no wildcards
            W_N=$((W_N + 1)); : > "$STATE/press.$W_N"
            hold_timer $W_N & ;;
        short|lost)
            rm -f "$STATE/press.$W_N" ;;
    esac
}

# ---- raw events ------------------------------------------------------------------------------
# getevent holds its output back when it's piped (seen on the car), so the service reads
# the input device itself: dd takes what's waiting, hd prints it, 16 bytes (one event) a line.

# wheel_dev: sets DEV to the steering wheel controller's device (not its _can or _knob twins)
wheel_dev() {
    DEV=
    for _d in /sys/class/input/event*; do
        _n=
        read -r _n < "$_d/device/name" 2>/dev/null
        case "$_n" in
            *_knob|*_can) ;;
            daudio_*) DEV=/dev/input/${_d##*/}; return 0 ;;
        esac
    done
    return 1
}

# raw_line <hd line>: feeds one event to hw_line. Little-endian: sec(4) usec(4) type(2) code(2) value(4)
raw_line() {
    W_EV=
    set -- $1
    [ $# -ge 17 ] || return 0
    case "$1" in *:) ;; *) return 0 ;; esac
    shift
    # SYN_DROPPED: events were lost, so forget a half-seen press
    [ "${10}${9}${12}${11}" = 00000003 ] && { W_DOWN=; W_EV=lost; return 0; }
    [ "${10}${9}" = 0001 ] || return 0
    _us=$(( 0x$8$7$6$5 ))
    while [ ${#_us} -lt 6 ]; do _us=0$_us; done
    hw_line "[ $(( 0x$4$3$2$1 )).$_us] ${10}${9} ${12}${11} ${16}${15}${14}${13}"
}

# ---- debug=1: 100 s of the head unit's log for each switch ------------------------------------
# Its own log only keeps about a minute. Five files, reused in turn. They hold phone names and
# Bluetooth addresses: look before sharing one.
trace() {
    [ "$C_DEBUG" = 1 ] || return 0
    TRACE_N=0
    [ -f "$STATE/trace.n" ] && read -r TRACE_N < "$STATE/trace.n"
    is_uint "$TRACE_N" || TRACE_N=0
    _t=$STATE/trace-$TRACE_N.log
    print -r -- $(( (TRACE_N + 1) % 5 )) > "$STATE/trace.n"
    rm -f "$_t"
    (
        logcat -b main -b system -b events -v time -f "$_t" '[1313164544]:V' hostapd:V SoftapController:V dnsmasq:V Netd:V CarPlayQoL:V WlcpBridge:V BTCMService:V CarPlay_:I Iap2Service:V PhoneProjection:I NemWifiAp:V WifiMonitor:D WifiService:D '*:S' 3<&- &
        _lp=$!
        sleep 100
        kill $_lp
    ) >/dev/null 2>&1 3<&- &
}

# ---- keep the old phone off CarPlay while the other one joins ----------------------------------
# The old phone stays on the car's Wi-Fi after its session ends, and takes CarPlay back within a
# second of it being offered to the new phone. So its traffic on the car's own
# hotspot is dropped for up to HOLD_OFF_S seconds, by Wi-Fi address, in the mangle table (NEMESIS's
# fw.sh keeps its own chain first in INPUT). Nothing is written to disk: a restart clears it.
CH=CARPLAY_QOL
AP_NET=${QOL_AP_NET:-192.168.0.}
APPFILE=${QOL_APPFILE:-/data/data/$APP/files/switch}

hex2() { # 0..255 -> R, two upper-case hex digits
    _hx=0123456789ABCDEF
    R=${_hx:$(($1 / 16)):1}${_hx:$(($1 % 16)):1}
}

# hexkey <address from ip neigh>: sets K to how /proc/net/tcp{,6} ends that address, else empty
hexkey() {
    K=
    _o=$IFS
    case "$1" in
        *.*.*.*) IFS=.; set -- $1; IFS=$_o
            for _b in $4 $3 $2 $1; do hex2 $_b; K=$K$R; done ;;
        fe80::*) IFS=:; set -- ${1#fe80::}; IFS=$_o
            _g=
            for _b in "$@"; do while [ ${#_b} -lt 4 ]; do _b=0$_b; done; _g=$_g$_b; done
            while [ ${#_g} -lt 16 ]; do _g=0$_g; done
            typeset -u _u=$_g
            K=${_u:6:2}${_u:4:2}${_u:2:2}${_u:0:2}${_u:14:2}${_u:12:2}${_u:10:2}${_u:8:2} ;;
    esac
}

on_hotspot() {
    case "$(ip -4 addr show wlan0 2>/dev/null)" in *"inet $AP_NET"*) return 0 ;; esac
    return 1
}

# session_macs: sets MACS to the hotspot client with the most open connections to the car
session_macs() {
    MACS=
    read_app
    S_LAST=$S_NOW
    on_hotspot || { log "not on the car's hotspot: no phone to hold off"; return 0; }
    _est=
    for _f in /proc/net/tcp /proc/net/tcp6; do
        while read -r _n _l _r _s _x; do [ "$_s" = 01 ] && _est="$_est ${_r%:*}"; done < $_f
    done
    _seen=
    ip neigh | while read -r _a _d1 _dev _d2 _m _x; do
        [ "$_dev" = wlan0 ] && [ "$_d2" = lladdr ] || continue
        hexkey "$_a"
        [ -n "$K" ] || continue
        _c=0
        for _e in $_est; do case "$_e" in *"$K") _c=$((_c + 1)) ;; esac; done
        [ $_c -gt 0 ] && print -r -- "$_c $_m"
    done > "$STATE/clients"
    _best=0
    while read -r _c _m; do
        log "hotspot client ending ${_m#??:??:??:??:}: $_c connections"
        [ "$_c" -gt "$_best" ] && { _best=$_c; MACS=$_m; }
    done < "$STATE/clients"
    [ -n "$MACS" ] || log "no phone with an open connection on the hotspot"
}

unblock() {
    for _t in iptables ip6tables; do
        while $_t -t mangle -D PREROUTING -j $CH >/dev/null 2>&1; do :; done
        $_t -t mangle -F $CH >/dev/null 2>&1
        $_t -t mangle -X $CH >/dev/null 2>&1
    done
    true
}

block() {
    unblock
    for _t in iptables ip6tables; do
        $_t -t mangle -N $CH && $_t -t mangle -A $CH -i wlan0 -m mac --mac-source "$1" -j DROP \
            && $_t -t mangle -I PREROUTING 1 -j $CH || log "$_t: block failed"
    done
}

read_app() { S_NOW=; [ -f "$APPFILE" ] && read -r S_NOW < "$APPFILE"; true; }

# clients_now: for debug=1, who is on the car's hotspot
clients_now() {
    on_hotspot || { log "hotspot: off"; return 0; }
    ip neigh | while read -r _a _d1 _dev _d2 _m _x; do
        [ "$_dev" = wlan0 ] && [ "$_d2" = lladdr ] && log "hotspot: ${_m#??:??:??:??:} $_x"
    done
}

# hold_off <mac>: in the background. Waits for the app to accept the switch (files/switch changes),
# then blocks the old phone until the time is up or the app goes back to it (it changes again).
hold_off() {
    exec 3<&-
    [ -n "$1" ] && [ "$HOLD_OFF_S" -gt 0 ] || return 0
    _was=$S_LAST
    _i=0
    while [ $_i -lt 18 ]; do        # the app first looks whether the other phone is there
        _i=$((_i + 1))
        sleep 1
        read_app
        [ -n "$S_NOW" ] && [ "$S_NOW" != "$_was" ] && break
        S_NOW=
    done
    [ -n "$S_NOW" ] || { log "switch not started: nothing blocked"; return 0; }
    case "$S_NOW" in *" keep") log "reconnecting: nothing blocked"; return 0 ;; esac    # the phone we'd block is the one we want
    _mine=$S_NOW
    print -r -- "$_mine" > "$STATE/block.id"
    block "$1"
    log "holding off the phone ending ${1#??:??:??:??:}"
    _i=0
    while [ $_i -lt $HOLD_OFF_S ]; do
        sleep 1
        _i=$((_i + 1))
        read_app
        [ "$S_NOW" = "$_mine" ] || break
        [ "$C_DEBUG" = 1 ] && [ $((_i % 5)) = 0 ] && clients_now
    done
    read -r _id < "$STATE/block.id"
    [ "$_id" = "$_mine" ] || return 0      # a newer switch took over
    unblock
    log "phone let back in after $_i s"
}

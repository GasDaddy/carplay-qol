#!/bin/mksh
# Host test of package/scripts/common.sh in mksh, the head unit's shell.
D=$(mktemp -d); export QOL_HERE=/w/package QOL_STATE=$D QOL_APPFILE=$D/switch
. /w/package/scripts/common.sh
n=0; eq() { [ "$1" = "$2" ] || { echo "FAIL $3: [$1] != [$2]"; exit 1; }; n=$((n + 1)); }
load_conf; eq "$C_SWITCH $C_KEY $C_HOLD_MS $HOLD_OFF_S $C_DEBUG" "1 002a 3000 50 0" "defaults"
print 'hold_ms = 1200  # slow\nswitch_key=003b\nhold_ms2=1\nhold_off_s=x\nphone_switch=0' > $D/settings.conf
load_conf; eq "$C_SWITCH $C_KEY $C_HOLD_MS $HOLD_OFF_S" "0 003b 1200 50" "own settings"
rm $D/settings.conf; load_conf
cp /w/package/defaults/settings.conf $D/settings.conf; upgrade_conf; cmp -s /w/package/defaults/settings.conf $D/settings.conf; eq $? 0 "new settings left alone"
print 'map_button=0   # mine\nstar_button=1  # x\nstar_x=60\nstar_y=650\nphones=Ann,Bob\nhold_ms=800         # y\nswitch_key=003b' > $D/settings.conf
upgrade_conf; load_conf; eq "$C_HOLD_MS $C_KEY" "3000 003b" "1.0.0 settings: longer hold"
t=$(cat $D/settings.conf); for w in 'map_button=0   # mine' home_x=60 home_y=650 phones=Ann,Bob home_button=star; do case "$t" in *"$w"*) ok=1 ;; *) ok="no $w" ;; esac; eq "$ok" 1 "1.0.0 settings kept"; done
case "$t" in *star_*) ok=old ;; *) ok=1 ;; esac; eq "$ok" 1 "old names gone"
print 'hold_ms=800\n' >> $D/settings.conf; upgrade_conf; load_conf; eq "$C_HOLD_MS" 800 "own choice after the upgrade stays"
print 'star_button=0\nhold_ms=1500' > $D/settings.conf; upgrade_conf; load_conf; t=$(cat $D/settings.conf)
case "$t" in *home_button=off*) ok=1 ;; *) ok=0 ;; esac; eq "$ok $C_HOLD_MS" "1 1500" "star off and own hold kept"
rm $D/settings.conf; load_conf
ev() { hw_line "[ $1] 0001 002a 0000000$2"; }
ev 1797473380.679972 1; eq "$W_EV" down "press"; ev 1797473383.779972 0; eq "$W_EV" held "first hold, clock time"
ev 1797473385.000000 1; ev 1797473388.100000 0; eq "$W_EV" "" "cooldown"
ev 1797473393.000000 1; ev 1797473395.900000 0; eq "$W_EV" short "2.9 s is too short"
ev 1797473390.000000 1; ev 1797473390.200000 0; eq "$W_EV" short "short press"
ev 1797473400.000000 1; ev 1797473409.000000 0; eq "$W_EV" held "9 s: it switched long ago"
hw_line "[ 1797473420.000000] 0001 0022 00000001"; eq "$W_EV" "" "another button"
W_LAST=
raw_line "00000000: 64 6a 23 6b a0 86 01 00 01 00 2a 00 01 00 00 00 s 1"; eq "${W_DOWN:+down}" down "raw event"
raw_line "00000010: 64 6a 23 6b a0 86 01 00 00 00 03 00 00 00 00 00 s 1"; eq "$W_DOWN $W_EV" " lost" "lost events"
hexkey 192.168.0.147; eq "$K" 9300A8C0 "IPv4 key"
hexkey fe80::1c46:ae75:640:55b0; eq "$K" 75AE461CB0554006 "IPv6 key"

set -f        # as in the service
# the timer: switches while the button is still down, and not if it's let go sooner
print 'hold_ms=1000' > $D/settings.conf
session_macs() { :; }; send() { print x >> $D/sent; }; hold_off() { sleep 1; : > $D/held-off; }
at() { W_EV=; hw_line "[ $1] 0001 002a 0000000$2"; hold_event; }
fired() { [ -f $D/sent ] && print $(cat $D/sent | wc -l) || print 0; }
at 100.000000 1; sleep 0.6; eq "$(fired)" 0 "not yet"; sleep 0.8; eq "$(fired)" 1 "switched while still held"
at 101.400000 0; eq "$W_EV" held "let go after"; sleep 1.2; eq "$(ls $D/held-off)" $D/held-off "letting go doesn't stop the switch"
at 110.000000 1; sleep 0.5; at 110.500000 0; sleep 1; eq "$(fired)" 1 "let go too soon"
at 120.000000 1; at 120.200000 0; at 121.000000 1; sleep 1.3; eq "$(fired)" 2 "short press, then a hold"; at 122.300000 0
print 'hold_ms=1000\nphone_switch=0' > $D/settings.conf; at 140.000000 1; sleep 1.3; at 141.300000 0; eq "$(fired)" 2 "turned off on the settings screen"
print 'hold_ms=1300' > $D/settings.conf; at 150.000000 1; sleep 1.1; eq "$(fired)" 2 "1.3 s: not after 1.1"; sleep 0.5; eq "$(fired)" 3 "but after 1.6"; at 151.700000 0; sleep 1.2
print 'hold_ms=1000' > $D/settings.conf
# press and release handled at the same instant (a busy car): the timer must not outlive the press
rm -f $D/sent; i=0; while [ $i -lt 150 ]; do at $((200 + i)).000000 1; at $((200 + i)).100000 0; i=$((i + 1)); done
sleep 2.5; eq "$(fired)" 0 "150 quick taps"; set +f

# the accessibility list: other services stay
load_android_env() { :; }
settings() { if [ $1 = get ]; then [ -f $D/s.$3 ] && cat $D/s.$3 || print null; else print -r -- "$4" > $D/s.$3; fi; }
S=enabled_accessibility_services; ME=com.carplayqol/com.carplayqol.KeyFilter
key_filter off; eq "$(ls $D/s.* 2>/dev/null)" "" "off when never on: nothing touched"
key_filter on; eq "$(settings get secure $S) $(settings get secure accessibility_enabled)" "$ME 1" "on"
key_filter on; eq "$(settings get secure $S)" "$ME" "on twice"
key_filter off; eq "$(settings get secure $S) $(settings get secure accessibility_enabled)" " 0" "off"
print a/b:c/d > $D/s.$S; print 1 > $D/s.accessibility_enabled; key_filter on; eq "$(settings get secure $S)" "a/b:c/d:$ME" "beside others"
key_filter off; eq "$(settings get secure $S) $(settings get secure accessibility_enabled)" "a/b:c/d 1" "others stay on"
# reconnecting must not shut out the phone it's for; a switch does shut out the old one
(
    . /w/package/scripts/common.sh; load_conf; HOLD_OFF_S=2; block() { print "$1" > $D/blocked; }; unblock() { rm -f $D/blocked; }; sleep() { command sleep 0.2; }
    print "1 AA keep" > $D/switch; S_LAST="0 AA"; hold_off xx; [ -f $D/block.id ] && print bad > $D/r1 || print ok > $D/r1
    block() { print "$1" > $D/was; }; print "2 BB" > $D/switch; S_LAST="1 AA keep"; hold_off yy; cat $D/was > $D/r2
)
eq "$(cat $D/r1)" ok "reconnect: nothing blocked"; eq "$(cat $D/r2)" yy "switch: old phone blocked"

# the report: collected for the app, and put on a stick only if there is one
R=$D/rep; mkdir -p $R/apps/carplay.qol/scripts $R/apps/projection.x $R/state $R/files $R/sd $R/usb0 $R/bin
cp /w/package/scripts/common.sh $R/apps/carplay.qol/scripts/; print 'id=projection.x\npackage-version=1.0.16' > $R/apps/projection.x/NEMESIS.data
print 'map_button=map' > $R/state/settings.conf; print 'service line' > $R/state/service.log; print 'app line' > $R/sd/log.txt; print 'trace line' > $R/state/trace-2.log
for c in getprop logcat; do print '#!/bin/mksh\nprint "'$c' $*"' > $R/bin/$c; chmod 755 $R/bin/$c; done
rep() { PATH=$R/bin:$PATH QOL_HERE=$R/apps/carplay.qol QOL_STATE=$R/state QOL_APPFILE=$R/files/switch QOL_SD=$R/sd QOL_MOUNTS=$R/mounts QOL_USB=$R/usb mksh /w/package/bin/report.sh $1; }
rep collect; t=$(cat $R/files/report.raw)
for w in '== settings' 'map_button=map' 'service line' 'app line' 'trace line' 'projection.x 1.0.16' 'hotspot: off' 'logcat -d'; do case "$t" in *"$w"*) ok=1 ;; *) ok="no $w" ;; esac; eq "$ok" 1 "report: collected"; done
eq "$(ls $R/files/report.done)" $R/files/report.done "report: says it's done"
print final > $R/files/report.txt; print "/dev/x /data ext4 rw" > $R/mounts; rep usb; eq "$(cat $R/files/report.done)" "" "report: no stick"
print "/dev/fuse $R/usb0 fuse rw 0 0" >> $R/mounts; rep usb; eq "$(cat $R/files/report.done) $(cat $R/usb0/carplay-qol-report.txt)" "$R/usb0 final" "report: on the stick"
print "/dev/fuse $R/usb9 fuse rw 0 0" > $R/mounts; rep usb; eq "$(cat $R/files/report.done)" "" "report: a stick that can't be written"
echo "$n shell checks passed"; rm -r $D

# the uninstall hook: an update keeps the settings, an uninstall leaves nothing of ours
D=$(mktemp -d); export QOL_HERE=$D/pkg QOL_STATE=$D/state QOL_SD=$D/sd QOL_WAIT=1; n=0
fill() { mkdir -p $D/pkg $D/state $D/sd; : > $D/pkg/NEMESIS.data; : > $D/state/settings.conf; : > $D/state/trace-3.log; : > $D/state/holding; : > $D/state/trace.n; : > $D/sd/log.txt; }
fill; rm -r $D/pkg; mksh /w/package/scripts/postun.sh; mkdir $D/pkg; : > $D/pkg/NEMESIS.data; sleep 2
[ -f $D/state/settings.conf ] && [ -f $D/sd/log.txt ] || { echo "FAIL update lost the settings"; exit 1; }
fill; rm -r $D/pkg; mksh /w/package/scripts/postun.sh; sleep 2
[ ! -e $D/state ] && [ ! -e $D/sd ] || { echo "FAIL uninstall left files"; exit 1; }
fill; : > $D/state/mine; rm -r $D/pkg; mksh /w/package/scripts/postun.sh; sleep 2
[ -f $D/state/mine ] && [ ! -e $D/state/settings.conf ] || { echo "FAIL someone else's file"; exit 1; }
echo "3 uninstall checks passed"; rm -r $D

# switch-now.sh must not keep NEMESIS Manager waiting while the old phone is held off
D=$(mktemp -d); mkdir -p "$D/a b/scripts"
print 'load_conf() { :; }; trace() { :; }; session_macs() { MACS=x; }; send() { :; }\nhold_off() { sleep 3; : > "$QOL_HERE/done"; }' > "$D/a b/scripts/common.sh"
s=$SECONDS; x=$(QOL_HERE="$D/a b" mksh /w/package/bin/switch-now.sh)
[ $((SECONDS - s)) -lt 2 ] || { echo "FAIL switch-now waits"; exit 1; }
sleep 4; [ -f "$D/a b/done" ] || { echo "FAIL hold-off didn't run"; exit 1; }
echo "switch-now check passed"; rm -r "$D"

# the app must start with the car: Android skips receivers without this permission (1.0.0 had that bug)
case "$(cat /w/app/src/com/carplayqol/Mute*.java)" in *"unMuteAV("*|*setMute*|*PLAY_PAUSE*) echo "FAIL mute: must leave the car's own mute alone"; exit 1 ;; *) echo "mute check passed" ;; esac
case "$(cat /w/app/AndroidManifest.xml)" in *'uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED"'*) echo "boot permission check passed" ;; *) echo "FAIL no boot permission"; exit 1 ;; esac
# closing a screen crashes on this car without this one
case "$(cat /w/app/AndroidManifest.xml)" in *'uses-permission android:name="android.permission.GET_TASKS"'*) echo "close permission check passed" ;; *) echo "FAIL no GET_TASKS permission"; exit 1 ;; esac

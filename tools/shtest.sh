#!/bin/mksh
# Host test of package/scripts/common.sh in mksh, the head unit's shell.
D=$(mktemp -d); export QOL_HERE=/w/package QOL_STATE=$D QOL_APPFILE=$D/switch
. /w/package/scripts/common.sh
n=0; eq() { [ "$1" = "$2" ] || { echo "FAIL $3: [$1] != [$2]"; exit 1; }; n=$((n + 1)); }
load_conf; eq "$C_SWITCH $C_KEY $C_HOLD_MS $HOLD_OFF_S $C_DEBUG" "1 002a 800 50 0" "defaults"
print 'hold_ms = 1200  # slow\nswitch_key=003b\nhold_ms2=1\nhold_off_s=x\nphone_switch=0' > $D/settings.conf
load_conf; eq "$C_SWITCH $C_KEY $C_HOLD_MS $HOLD_OFF_S" "0 003b 1200 50" "own settings"
rm $D/settings.conf; load_conf
ev() { W_FIRE=; hw_line "[ $1] 0001 002a 0000000$2"; }
ev 1797473380.679972 1; ev 1797473381.779972 0; eq "$W_FIRE" 1100 "first hold, clock time"
ev 1797473383.000000 1; ev 1797473384.000000 0; eq "$W_FIRE" "" "cooldown"
ev 1797473390.000000 1; ev 1797473390.200000 0; eq "$W_FIRE" "" "short press"
ev 1797473400.000000 1; ev 1797473409.000000 0; eq "$W_FIRE" "" "too long"
raw_line "00000000: 64 6a 23 6b a0 86 01 00 01 00 2a 00 01 00 00 00 s 1"; eq "${W_DOWN:+down}" down "raw event"
raw_line "00000010: 64 6a 23 6b a0 86 01 00 00 00 03 00 00 00 00 00 s 1"; eq "$W_DOWN" "" "lost events"
hexkey 192.168.0.147; eq "$K" 9300A8C0 "IPv4 key"
hexkey fe80::1c46:ae75:640:55b0; eq "$K" 75AE461CB0554006 "IPv6 key"
echo "$n shell checks passed"; rm -r $D

# the uninstall hook: an update keeps the settings, an uninstall leaves nothing of ours
D=$(mktemp -d); export QOL_HERE=$D/pkg QOL_STATE=$D/state QOL_SD=$D/sd QOL_WAIT=1; n=0
fill() { mkdir -p $D/pkg $D/state $D/sd; : > $D/pkg/NEMESIS.data; : > $D/state/settings.conf; : > $D/state/trace-3.log; : > $D/sd/log.txt; }
fill; rm -r $D/pkg; mksh /w/package/scripts/postun.sh; mkdir $D/pkg; : > $D/pkg/NEMESIS.data; sleep 2
[ -f $D/state/settings.conf ] && [ -f $D/sd/log.txt ] || { echo "FAIL update lost the settings"; exit 1; }
fill; rm -r $D/pkg; mksh /w/package/scripts/postun.sh; sleep 2
[ ! -e $D/state ] && [ ! -e $D/sd ] || { echo "FAIL uninstall left files"; exit 1; }
fill; : > $D/state/mine; rm -r $D/pkg; mksh /w/package/scripts/postun.sh; sleep 2
[ -f $D/state/mine ] && [ ! -e $D/state/settings.conf ] || { echo "FAIL someone else's file"; exit 1; }
echo "3 uninstall checks passed"; rm -r $D

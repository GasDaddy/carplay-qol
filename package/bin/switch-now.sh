#!/system/bin/sh
# Launch in NEMESIS Manager: move CarPlay to another iPhone now. From a shell: switch-now.sh [name]
. "${QOL_HERE:-/data/nemesis/apps/carplay.qol}/scripts/common.sh"
load_conf
trace
session_macs
send SWITCH "$1"
# In the background, with our output closed first: it takes up to 55 s and NEMESIS Manager would wait for it
exec </dev/null >/dev/null 2>&1
hold_off "$MACS" &

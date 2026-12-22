#!/system/bin/sh
# Launch in NEMESIS Manager: move CarPlay to the other iPhone now. From a shell: switch-now.sh [name]
. ${QOL_HERE:-/data/nemesis/apps/carplay.qol}/scripts/common.sh
load_conf
trace
session_macs
send SWITCH "$1"
hold_off "$MACS"

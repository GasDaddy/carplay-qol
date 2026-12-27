#!/system/bin/sh
# The app runs this when it reconnects CarPlay: saves the head unit's log around it, also without debug=1.
. "${QOL_HERE:-/data/nemesis/apps/carplay.qol}/scripts/common.sh"
load_conf
C_DEBUG=1
clients_now
trace

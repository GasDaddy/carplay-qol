#!/system/bin/sh
# key-filter.sh on|off: adds the app's key filter to Android's accessibility services, or takes it out.
# Any other service in the list stays. The app runs this when a setting needs it.
. "${QOL_HERE:-/data/nemesis/apps/carplay.qol}/scripts/common.sh"
key_filter "$1"

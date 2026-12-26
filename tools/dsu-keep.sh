#!/usr/bin/env bash
# Chooses what a normal reboot starts, while a trial is installed. Does NOT reboot.
#   dsu-keep.sh on    this build, at every boot. If it fails to start, the stock system comes back.
#   dsu-keep.sh off   the stock system. The trial and its data stay installed.
# The stock system is never written: both only change a file of Dynamic System Updates in /data.
set -eu
. "$(dirname "$0")/common.sh"
case "${1:-}" in
  on)  running_aosp; adb shell gsi_tool enable;;   # only from a build that has just booted
  off) adb shell gsi_tool disable;;
  *)   die "usage: dsu-keep.sh on|off";;
esac
adb shell gsi_tool status

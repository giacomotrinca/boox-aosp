#!/usr/bin/env bash
# Copies the panel waveform out of a dump of YOUR OWN tablet. It is specific to the panel and proprietary:
# do not share it.
# Usage: extract-waveform.sh <system_a.img>     (raw ext4; get it from a super.img dump with lpunpack)
set -euo pipefail
. "$(dirname "$0")/common.sh"
IMG=$(realpath "${1:?usage: extract-waveform.sh <system_a.img>}")
D="$AOSP_ROOT/device/onyx/maxlumi2/private"; mkdir -p "$D"
debugfs -R "dump /waveform/eink_waveform.wbf $D/eink_waveform.wbf" "$IMG" 2>/dev/null
[ -s "$D/eink_waveform.wbf" ] || { rm -f "$D/eink_waveform.wbf"; die "no /waveform/eink_waveform.wbf in $IMG"; }
ls -l "$D/eink_waveform.wbf"

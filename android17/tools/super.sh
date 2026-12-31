#!/usr/bin/env bash
# For the main system, not the trial: builds on the PC the super partition with our image in place of the stock one,
# and the vbmeta_system that goes with it. Vendor, product and system_ext stay those of the tablet, bit by bit.
# Does NOT touch the tablet. usage: super.sh <folder with the full dump> <output folder>
set -euo pipefail
. "$(dirname "$0")/common.sh"
B=$(cd "${1:?usage: super.sh DUMP OUT}" && pwd); O=${2:?usage: super.sh DUMP OUT}; mkdir -p "$O"; O=$(cd "$O" && pwd)
I=$PRODUCT_OUT/system.img; K=$AOSP_ROOT/external/avb/test/data/testkey_rsa2048.pem
G=4290772992; S=4294967296; W=$(mktemp -d "$O/tmp.XXXX"); trap 'rm -rf "$W"' EXIT
(cd "$B" && grep -E ' \*?(\./)?(super|vbmeta_a|vbmeta_system_a)\.img$' SHA256SUMS | sha256sum --check --quiet --strict)
for p in vendor_a product_a system_ext_a; do lpunpack -p $p "$B/super.img" "$W" >/dev/null; done
z() { stat -c %s "$1"; }
[ "$(head -c 4 "$I" | xxd -p)" != 3aff26ed ] || die "system.img is sparse, a raw one is needed"
e2fsck -fn "$I" >/dev/null 2>&1 || die "the file system of system.img has errors"
sum=$(( $(z "$I") + $(z "$W/vendor_a.img") + $(z "$W/product_a.img") + $(z "$W/system_ext_a.img") ))
[ $sum -lt $G ] || die "too big: $sum bytes of $G"
echo "used $((sum/1048576)) MiB of $((G/1048576))"
a=(); for p in system_a vendor_a product_a system_ext_a; do
  f=$W/$p.img; [ $p != system_a ] || f=$I
  a+=(--partition "$p:readonly:$(z "$f"):qti_dynamic_partitions_a" --image "$p=$f"); done
lpmake --metadata-size 65536 --metadata-slots 3 --super-name super --virtual-ab --device "super:$S" \
  --group "qti_dynamic_partitions_a:$G" "${a[@]}" --output "$O/super.img" 2>&1 | grep -viE "will resize|^$" || true
# The public test key is the one vbmeta_a already expects here, and the rollback index stays that of the stock one.
ln -s "$I" "$W/system.img"; ln -s product_a.img "$W/product.img"; ln -s system_ext_a.img "$W/system_ext.img"
avbtool make_vbmeta_image --algorithm SHA256_RSA2048 --key "$K" --rollback_index 1706745600 \
  --include_descriptors_from_image "$W/system.img" --include_descriptors_from_image "$W/product.img" \
  --include_descriptors_from_image "$W/system_ext.img" --padding_size 4096 --output "$O/vbmeta_system_a.img"
truncate -s 65536 "$O/vbmeta_system_a.img"
# Taken apart again, everything must come back as it went in
[ "$(z "$O/super.img")" = $S ] || die "super.img is $(z "$O/super.img") bytes instead of $S"
mkdir "$W/back"; lpunpack "$O/super.img" "$W/back" >/dev/null
cmp "$I" "$W/back/system_a.img"; for p in vendor_a product_a system_ext_a; do cmp "$W/$p.img" "$W/back/$p.img"; done
echo "super: every partition comes back identical"
k() { avbtool info_image --image "$1" | grep -A3 "$2" | grep "Public key (sha1)" | awk '{print $NF}'; }
avbtool verify_image --image "$O/vbmeta_system_a.img" --key "$K" >/dev/null 2>&1 || (cd "$W" && cp "$O/vbmeta_system_a.img" vbmeta_system.img && avbtool verify_image --image vbmeta_system.img --key "$K" | tail -4)
[ "$(avbtool info_image --image "$O/vbmeta_system_a.img" | awk '/Public key \(sha1\)/{print $NF; exit}')" = \
  "$(avbtool info_image --image "$B/vbmeta_a.img" | grep -A3 "vbmeta_system" | awk '/Public key/{print $NF; exit}')" ] || die "vbmeta_a expects another key"
echo "vbmeta_system: signed with the key vbmeta_a expects"
(cd "$O" && sha256sum super.img vbmeta_system_a.img > SHA256SUMS)

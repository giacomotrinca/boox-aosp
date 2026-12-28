#!/usr/bin/env bash
# Joins the policy of Android 17 with the one of the vendor partition, as init does at boot on the tablet.
# usage: check-policy.sh VENDOR   (VENDOR: folder with the content of your own vendor partition)
. "$(dirname "$0")/common.sh"
V=${1:?folder with your vendor partition}/etc/selinux; S=$PRODUCT_OUT/system; O=$(mktemp); trap 'rm -f "$O"' EXIT
f=("$S/etc/selinux/plat_sepolicy.cil" -m -M true -G -N -c 30 "$S/etc/selinux/mapping/30.0.cil")
for x in etc/selinux/mapping/30.0.compat.cil system_ext/etc/selinux/system_ext_sepolicy.cil \
  system_ext/etc/selinux/mapping/30.0.cil system_ext/etc/selinux/mapping/30.0.compat.cil \
  product/etc/selinux/product_sepolicy.cil product/etc/selinux/mapping/30.0.cil; do
  [ ! -f "$S/$x" ] || f+=("$S/$x")
done
"$AOSP_ROOT/out/host/linux-x86/bin/secilc" "${f[@]}" "$V/plat_pub_versioned.cil" "$V/vendor_sepolicy.cil" -o "$O" -f /dev/null && echo "policy: ok"

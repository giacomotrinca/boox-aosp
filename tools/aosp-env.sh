#!/usr/bin/env bash
# Runs a command in the AOSP 11 build environment, with fixes for current Linux distributions.
# Usage: aosp-env.sh m -j12 systemimage
. "$(dirname "$0")/common.sh"
cd "$AOSP_ROOT" || exit 1
unset JAVA_HOME ANDROID_HOME CFLAGS CXXFLAGS LDFLAGS PYTHONPATH LD_LIBRARY_PATH
export LC_ALL=C
# The bundled mke2fs (2019) does not understand newer features named in the host's /etc/mke2fs.conf.
export MKE2FS_CONFIG="$PWD/system/extras/ext4_utils/mke2fs.conf"
# Some prebuilt tools want ncurses 5, which distributions dropped: use the copies in the tree.
_nc="$PWD/prebuilts/gcc/linux-x86/host/x86_64-linux-glibc2.17-4.8/sysroot/usr"
for _d in out/soong/host/linux-x86 out/host/linux-x86; do
  mkdir -p "$_d/lib64" "$_d/lib"
  for _l in libncurses.so.5 libtinfo.so.5; do
    ln -sfn "$_nc/lib/$_l" "$_d/lib64/$_l"
    ln -sfn "$_nc/lib32/$_l" "$_d/lib/$_l"
  done
done
source build/envsetup.sh >/dev/null
lunch "${PRODUCT:-aosp_arm64-userdebug}" || exit 1
"$@"

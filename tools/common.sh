# Sourced by the other scripts.
: "${AOSP_ROOT:?set AOSP_ROOT to the root of your android-11.0.0_r48 tree}"
REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PRODUCT_OUT="$AOSP_ROOT/out/target/product/generic_arm64"
die() { echo "error: $*" >&2; exit 1; }
[ -f "$AOSP_ROOT/build/envsetup.sh" ] || die "$AOSP_ROOT is not an AOSP tree"
running_aosp() { adb shell getprop ro.build.flavor | grep -q aosp || die "the tablet is not running this build"; }
running_stock() { adb shell getprop ro.build.flavor | grep -q aosp && die "the tablet is running this build, reboot it to the stock system first"; adb get-state >/dev/null; }

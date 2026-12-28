# Sourced by the other scripts.
: "${AOSP_ROOT:?set AOSP_ROOT to the root of your Android 17 (android17-qpr2-release) tree}"
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
REPO_ROOT="$(cd "$HERE/.." && pwd)"
PRODUCT_OUT="$AOSP_ROOT/out/target/product/maxlumi2"
die() { echo "error: $*" >&2; exit 1; }
[ -f "$AOSP_ROOT/build/envsetup.sh" ] || die "$AOSP_ROOT is not an AOSP tree"

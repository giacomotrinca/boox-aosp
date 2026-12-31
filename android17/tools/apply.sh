#!/usr/bin/env bash
# Puts this project into an Android 17 tree: one patch per project, on a branch called lumi2, then the device
# folder and the home app. It can be run again: it starts every time from Google's branch. Projects with
# changes of yours that are not committed are left alone.
set -euo pipefail
. "$(dirname "$0")/common.sh"
A=$AOSP_ROOT; bad=0
while read -r f; do
  p=${f#./}; p=${p%.patch}
  [ -d "$A/$p" ] || { echo "MISSING $p"; bad=1; continue; }
  if [ -n "$(git -C "$A/$p" status --porcelain)" ]; then echo "SKIPPED $p: it has changes that are not committed"; bad=1; continue; fi
  up=$(git -C "$A/$p" rev-parse -q --verify m/android17-qpr2-release || git -C "$A/$p" rev-parse aosp/android17-qpr2-release)
  if git -C "$A/$p" checkout -q -B lumi2 "$up" && git -C "$A/$p" apply --index --whitespace=nowarn "$HERE/patches/$p.patch" \
      && git -C "$A/$p" -c user.name=boox -c user.email=boox@localhost commit -qm "Boox Max Lumi 2"; then echo "patched $p"
  else echo "FAILED $p"; bad=1; fi
done < <(cd "$HERE/patches" && find . -name '*.patch' | sort)
mkdir -p "$A/device/onyx/maxlumi2/private" "$A/packages/inputmethods/LatinIME/java/res/font"
rsync -a --delete --exclude /private --exclude /su --exclude /fonts/choice "$HERE/device/onyx/maxlumi2/" "$A/device/onyx/maxlumi2/"
for a in BooxHome BooxUi BooxWeb; do rsync -a --delete "$REPO_ROOT/packages/apps/$a" "$A/packages/apps/"; done
rsync -a --delete "$REPO_ROOT/device/onyx/maxlumi2/su" "$A/device/onyx/maxlumi2/"
# The keyboard writes with the same type
cp "$REPO_ROOT/packages/apps/BooxUi/res/font/atkinson.ttf" "$A/packages/inputmethods/LatinIME/java/res/font/"
grep -qs java/res/font "$A/packages/inputmethods/LatinIME/.git/info/exclude" || echo /java/res/font/ >> "$A/packages/inputmethods/LatinIME/.git/info/exclude"

# Tests, cars and emulators: nothing of them is in the image, but reading them takes more than 64 GB of memory.
for d in cts test/cts-root test/mlts test/vts test/vts-testcase test/catbox platform_testing development/samples \
  system/software_defined_vehicle device/google/sdv device/google/sdv_display_safety device/google/atv \
  device/google/contexthub device/google/cuttlefish device/google_car packages/services/Car \
  frameworks/hardware/interfaces/automotive/power/aidl/vts hardware/interfaces/automotive/vehicle/aidl/aidl_test \
  trusty/vendor/google/aosp/scripts packages/services/display_safety \
  $(cd "$A" && grep -rl trendy_team_aaos hardware/interfaces/automotive --include=Android.bp | xargs -rn1 dirname); do
  [ ! -d "$A/$d" ] || touch "$A/$d/.find-ignore"
done

# The few pieces of those folders that the image does need, copied apart.
X=$A/lumi2-extra; mkdir -p $X
c() { # from to [rsync options]
  rsync -a --delete "${@:3}" $A/$1/ $X/$2/; }
c platform_testing/libraries/motion/compose/values motion-values
sed -i '/default_team:/d' $X/motion-values/Android.bp
c platform_testing/libraries/annotations annotations
c platform_testing/libraries/flag-helpers/libflagtest flagtest
sed -i '/default_team:/d' $X/flagtest/Android.bp
c device/google/cuttlefish/apex/keys cf-keys   # only for the emulator
c cts/libs/json json --exclude fuzzers
c test/vts-testcase/hal/treble/vintf/libvts_vintf_test_common vintf-common
mkdir -p $X/aconfig-demo $X/car
cp $A/development/samples/AconfigDemo/aconfig_demo_flags.aconfig $X/aconfig-demo/
cp $A/prebuilts/sdk/36/public/android.car.jar $X/car/
cat > $X/aconfig-demo/Android.bp <<'B'
package {
    default_applicable_licenses: ["Android-Apache-2.0"],
}

aconfig_declarations {
    name: "aconfig_demo_flags",
    package: "com.example.android.aconfig.demo.flags",
    container: "system",
    srcs: ["aconfig_demo_flags.aconfig"],
}

java_aconfig_library {
    name: "aconfig_demo_flags_java_lib",
    aconfig_declarations: "aconfig_demo_flags",
    preserve_legacy_impl_interface: true,
}
B
cat > $X/car/Android.bp <<'B'
package {
    default_applicable_licenses: ["Android-Apache-2.0"],
}

// Only to compile the parts of PermissionController for cars, never used on a tablet.
java_import {
    name: "android.car-stubs",
    jars: ["android.car.jar"],
    sdk_version: "current",
}
B
[ $bad = 0 ] || die "some projects are not as they should be, see above"

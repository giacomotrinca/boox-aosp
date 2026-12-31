#!/usr/bin/env bash
# Before installing: is what the boot needs, and what this project changes, really in the folder just built?
. "$(dirname "$0")/common.sh"
P=${1:-$PRODUCT_OUT}; S=$P/system; e=0
si(){ if [ -e "$1" ]; then echo "ok  $2"; else echo "NO  $2 ($1)"; e=1; fi; }
no(){ n=$(find "$S" -name "$1.apk" | wc -l); if [ "$n" = 0 ]; then echo "ok  without $1"; else echo "NO  $1 is still there"; e=1; fi; }
prop(){ grep -rqsxF "$1" $S/build.prop $S/product/etc/build.prop $S/system_ext/etc/build.prop && echo "ok  $1" || { echo "NO  $1"; e=1; }; }
testo(){ grep -qs -- "$2" "$1" && echo "ok  $3" || { echo "NO  $3"; e=1; }; }
si $P/root/waveform/eink_waveform.wbf "waveform of the panel"
si $S/etc/selinux/mapping/30.0.cil "sepolicy map 30.0"
si $S/etc/vintf/compatibility_matrix.5.xml "compatibility matrix, level 5"
si $S/system_ext/bin/hwservicemanager "hwservicemanager"
ls $S/system_ext/apex/com.android.vndk.v30* >/dev/null 2>&1 && echo "ok  VNDK 30" || { echo "NO  VNDK 30"; e=1; }
testo $S/etc/ueventd.rc "import /vendor/ueventd.rc" "ueventd reads the one of the vendor"
testo $S/etc/cgroups.json schedtune "schedtune group"
testo $S/etc/task_profiles.json schedtune "schedtune profiles"
si $S/system_ext/etc/init/init.maxlumi2.rc "init.maxlumi2.rc"
for d in dsp persist firmware; do [ -L $P/root/$d ] && echo "ok  /$d" || { echo "NO  /$d"; e=1; }; done
for x in debug.hwui.renderer=skiagl debug.renderengine.backend=skiaglthreaded ro.surface_flinger.supports_background_blur=0 \
  dalvik.vm.heapminfree=8m ro.surface_flinger.primary_display_orientation=ORIENTATION_270 ro.sf.lcd_density=212; do prop "$x"; done
for a in BooxHome Launcher3QuickStep LatinIME SystemUI webview; do n=$(find $S -name "$a.apk" | wc -l); [ $n -ge 1 ] && echo "ok  $a" || { echo "NO  $a"; e=1; }; done
for a in Browser2 Camera2 Contacts Dialer Gallery2 QuickSearchBox messaging MmsService SecureElement DeviceAsWebcam Traceur; do no $a; done
prop ro.adb.secure=1
if [ "${RELEASE:-}" = 1 ]; then # nothing of who built it
  k=$(find "$S" "$P/root" -name "adb_keys*" -type f 2>/dev/null | head -1); [ -z "$k" ] && echo "ok  no adb keys" || { echo "NO  adb keys: $k"; e=1; }
  grep -qsx "ro.build.user=boox" $S/build.prop && echo "ok  no name of the builder" || { echo "NO  name of the builder"; e=1; }
fi
si $S/product/etc/fonts_customization.xml "list of the fonts"
testo $S/product/usr/keylayout/qpnp_pon.kl "key 158 *BACK *WAKE" "the bottom button wakes up"
grep -aq persist.boox.epdc.motion $S/bin/surfaceflinger && echo "ok  few grays while something moves" || { echo "NO  few grays while something moves"; e=1; }
unzip -p $S/product/media/bootanimation.zip desc.txt | grep -q "^c 1 0 part2 " && echo "ok  Ising boot animation" || { echo "NO  Ising boot animation"; e=1; }
unzip -l $(find $S -name BooxHome.apk) | grep -q classes && echo "ok  code of BooxHome" || { echo "NO  code of BooxHome"; e=1; }
for x in GoogleSansFlex AtkinsonHyperlegibleNext; do si $S/product/fonts/$x.ttf "font $x"; done
for a in Carta BooxVoice BooxManga BooxWeb; do si $S/product/app/$a/$a.apk "$a"; done
si $S/product/app/Carta/oat/arm64/Carta.odex "Carta already compiled: the pen must not wait"
testo $S/system_ext/etc/permissions/com.android.systemui.xml android.permission.RECOVERY "the boot menu may restart into recovery"
unzip -l $(find $S -name Launcher3QuickStep.apk) | grep -q classes && echo "ok  code of the launcher" || { echo "NO  code of the launcher"; e=1; }
si $S/product/media/bootanimation-last.png "last frame of the boot animation, for the home page"
# This kernel cannot read EROFS: one such module and the system does not start
n=$(for a in $(find $S -name "*.apex"); do unzip -p $a apex_payload.img 2>/dev/null | head -c 1028 | tail -c 4 | xxd -p | grep -q e2e1f5e0 && basename $a; done); [ -z "$n" ] && echo "ok  no EROFS module" || { echo "NO  EROFS: $n"; e=1; }
exit $e

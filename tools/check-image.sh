#!/usr/bin/env bash
# Checks that the e-ink defaults really are in the built image (product partition).
. "$(dirname "$0")/common.sh"
O="$PRODUCT_OUT/system/product/overlay"; A="$AOSP_ROOT/prebuilts/sdk/tools/linux/bin/aapt2"; e=0
c() {
  v=$("$A" dump resources "$O/$1" 2>/dev/null | grep -A1 "/$2\$" | sed -n 2p | awk '{print $NF}')
  if [[ "$v" =~ ^($3)$ ]]; then echo "ok  $2 = $v"; else echo "NO  $2 = '$v' (expected $3)"; e=1; fi
}
F=framework-res__auto_generated_rro_product.apk; S=SettingsProvider__auto_generated_rro_product.apk
for r in config_voice_capable config_sms_capable config_mobile_data_capable; do c $F $r false; done
c $F config_navBarInteractionMode 2; c $F config_disableLockscreenByDefault true
c $F config_appTransitionAnimationDurationScaleDefault '0|0\.0+'
c $S def_window_animation_scale '0%|0\.0+%'; c $S def_window_transition_scale '0%|0\.0+%'
unzip -l "$O/$F" | grep -q default_wallpaper && echo "ok  white wallpaper" || { echo "NO  wallpaper"; e=1; }
for a in Browser2 Camera2 Contacts Dialer QuickSearchBox messaging; do   # overridden by BooxHome
  n=$(find "$PRODUCT_OUT/system" -name "$a.apk" | wc -l); [ "$n" = 0 ] || { echo "NO  $a.apk is in the image"; e=1; }
done
exit $e

#!/bin/bash
# Starts the emulator with the size and density of the panel, in portrait. Needs lunch aosp_maxlumi2_emu.
exec "$ANDROID_BUILD_TOP/prebuilts/android-emulator/linux-x86_64/emulator" \
    -skin 1650x2200 -dpi-device 212 -memory 6144 -cores 6 -gpu swiftshader_indirect -no-snapshot -no-audio "$@"

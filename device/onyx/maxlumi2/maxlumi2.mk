# Onyx Boox Max Lumi 2, on top of the generic aosp_arm64 system image.
#
# Files that cannot be shared live in private/ (see docs/building.md):
#   eink_waveform.wbf  waveform of your own panel, read from your tablet
#   adb_keys           optional: public keys authorized without the on-screen prompt
#   local.mk           optional: time zone, language, extra packages

MAXLUMI2 := device/onyx/maxlumi2

# The kernel loads the panel waveform from /waveform. Without it the screen stays blank.
ifeq ($(wildcard $(MAXLUMI2)/private/eink_waveform.wbf),)
$(error Missing $(MAXLUMI2)/private/eink_waveform.wbf: run tools/extract-waveform.sh first)
endif
PRODUCT_COPY_FILES += \
    $(MAXLUMI2)/private/eink_waveform.wbf:root/waveform/eink_waveform.wbf
PRODUCT_ARTIFACT_PATH_REQUIREMENT_ALLOWED_LIST += root/waveform/eink_waveform.wbf

ifneq ($(wildcard $(MAXLUMI2)/private/adb_keys),)
PRODUCT_ADB_KEYS := $(MAXLUMI2)/private/adb_keys
endif

# The vendor sets ro.sf.hwrotation=270, which init rejects on this image.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.surface_flinger.primary_display_orientation=ORIENTATION_270 \
    ro.sf.lcd_density=212 \
    vendor.onyx_dump_enable=0

# E-ink defaults (white wallpaper, no animations, gestures) and no telephony.
# PRODUCT (not DEVICE): with enforced RRO, DEVICE overlays land in /vendor, which a GSI does not ship.
PRODUCT_PACKAGE_OVERLAYS := $(MAXLUMI2)/overlay $(PRODUCT_PACKAGE_OVERLAYS)

# E-ink home and lock screen, with front light, warmth and rotation controls.
PRODUCT_PACKAGES += BooxHome

# After a lock the tablet does not wait a minute for a network that will not come.
PRODUCT_PACKAGES += BooxConnectivityOverlay

# Root for apps, asked and granted on the tablet (su/). Never on a "user" build.
PRODUCT_PACKAGES_DEBUG += booxsu booxsud

# Boot logo: the Gasometer going up (bootanimation/make.py).
PRODUCT_COPY_FILES += \
    $(MAXLUMI2)/bootanimation/bootanimation.zip:$(TARGET_COPY_OUT_PRODUCT)/media/bootanimation.zip

# Report the real device identity (from the vendor partition) instead of the generic one.
PRODUCT_PRODUCT_PROPERTIES += ro.product.property_source_order=odm,vendor,product,system_ext,system

-include $(MAXLUMI2)/private/local.mk

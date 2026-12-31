# Onyx Boox Max Lumi 2: Android 17 system image for a tablet whose kernel (4.19) and vendor partition
# (Android 11) stay the ones of the manufacturer.

MAXLUMI2 := device/onyx/maxlumi2

$(call inherit-product, $(SRC_TARGET_DIR)/product/core_64_bit.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/generic_system.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/handheld_system_ext.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/telephony_system_ext.mk)
$(call inherit-product, $(SRC_TARGET_DIR)/product/aosp_product.mk)
PRODUCT_ENFORCE_ARTIFACT_PATH_REQUIREMENTS := relaxed

AB_OTA_UPDATER := true
AB_OTA_PARTITIONS ?= system
MODULE_BUILD_FROM_SOURCE ?= true
$(call inherit-product, $(SRC_TARGET_DIR)/product/gsi_release.mk)

PRODUCT_NAME := aosp_maxlumi2
PRODUCT_DEVICE := maxlumi2
PRODUCT_BRAND := Android
PRODUCT_MODEL := Max Lumi 2

# --- What an Android 11 vendor and a 4.19 kernel need -------------------------------------------

# The vendor libraries link against the VNDK of Android 11, which Google dropped after Android 16.
PRODUCT_EXTRA_VNDK_VERSIONS := 30

# No EROFS and no 16 KB pages in this kernel.
PRODUCT_DEFAULT_APEX_PAYLOAD_TYPE := ext4
PRODUCT_FORCE_APEX_PAYLOAD_TYPE := ext4
PRODUCT_COMPRESSED_APEX := false
PRODUCT_MAX_PAGE_SIZE_SUPPORTED := 4096
PRODUCT_NO_BIONIC_PAGE_SIZE_MACRO := false

# userfaultfd came with the features ART wants only in 5.7: concurrent copying instead.
PRODUCT_ENABLE_UFFD_GC := false

PRODUCT_BUILD_PVMFW_IMAGE := false

# --- The tablet ---------------------------------------------------------------------------------

# The kernel loads the panel waveform from /waveform. Without it the screen stays blank.
ifeq ($(wildcard $(MAXLUMI2)/private/eink_waveform.wbf),)
$(error Missing $(MAXLUMI2)/private/eink_waveform.wbf: run tools/extract-waveform.sh first)
endif
PRODUCT_COPY_FILES += \
    $(MAXLUMI2)/private/eink_waveform.wbf:root/waveform/eink_waveform.wbf
PRODUCT_ARTIFACT_PATH_REQUIREMENT_ALLOWED_LIST += root/waveform/eink_waveform.wbf

# What is meant for others (RELEASE=1 tools/build.sh) has nothing of who built it: no keys, no preferences.
ifneq ($(MAXLUMI2_RELEASE),true)
ifneq ($(wildcard $(MAXLUMI2)/private/adb_keys),)
PRODUCT_ADB_KEYS := $(MAXLUMI2)/private/adb_keys
endif
endif

# gsi_release.mk opens adb to any computer, and here adb can ask for root: only to those authorized on the tablet.
PRODUCT_PRODUCT_PROPERTIES += ro.adb.secure=1

# The vendor sets ro.sf.hwrotation=270, which init rejects on this image.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.surface_flinger.primary_display_orientation=ORIENTATION_270 \
    ro.sf.lcd_density=212 \
    vendor.onyx_dump_enable=0

# Report the real device identity (from the vendor partition) instead of the generic one.
PRODUCT_PRODUCT_PROPERTIES += ro.product.property_source_order=odm,vendor,product,system_ext,system

# The digitizers are mounted like the panel, rotated with respect to the tablet.
PRODUCT_COPY_FILES += \
    $(MAXLUMI2)/keylayout/qpnp_pon.kl:$(TARGET_COPY_OUT_PRODUCT)/usr/keylayout/qpnp_pon.kl \
    $(MAXLUMI2)/idc/pt_mt.idc:$(TARGET_COPY_OUT_PRODUCT)/usr/idc/pt_mt.idc \
    $(MAXLUMI2)/idc/Boox_EMR_Pen.idc:$(TARGET_COPY_OUT_PRODUCT)/usr/idc/Boox_EMR_Pen.idc

# Google Sans Flex (OFL), the typeface Android 17 is drawn with, and those one can choose: Atkinson is the default.
PRODUCT_COPY_FILES += \
    $(MAXLUMI2)/fonts/GoogleSansFlex.ttf:$(TARGET_COPY_OUT_PRODUCT)/fonts/GoogleSansFlex.ttf \
    $(call find-copy-subdir-files,*.ttf,$(MAXLUMI2)/fonts/choice,$(TARGET_COPY_OUT_PRODUCT)/fonts) \
    $(MAXLUMI2)/fonts/fonts_customization.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/fonts_customization.xml

# E-ink defaults (white wallpaper, no animations, gestures) and no telephony.
# PRODUCT (not DEVICE): with enforced RRO, DEVICE overlays land in /vendor, which we do not build.
PRODUCT_PACKAGE_OVERLAYS := $(MAXLUMI2)/overlay $(PRODUCT_PACKAGE_OVERLAYS)

# A tablet, not a phone: the texts that say so, and Settings in two columns (at each touch only one is redrawn).
PRODUCT_CHARACTERISTICS := tablet
PRODUCT_PRODUCT_PROPERTIES += persist.settings.large_screen_opt.enabled=true

# E-ink home and lock screen, with front light, warmth and rotation controls.
PRODUCT_PACKAGES += BooxHome BooxWeb

# Notebooks and books, the recorder and the comics: there from the first start, if tools/apps.sh has put them in apps/.
PRODUCT_PACKAGES += $(patsubst $(MAXLUMI2)/apps/%.apk,%,$(wildcard $(MAXLUMI2)/apps/*.apk))

# Root for apps, asked and granted on the tablet (su/). Never on a "user" build.
PRODUCT_PACKAGES_DEBUG += booxsu booxsud

# Boot: the Ising model from noise to the sky of the home page, which begins from the last frame (bootanimation/make.py).
PRODUCT_COPY_FILES += \
    $(MAXLUMI2)/bootanimation/bootanimation.zip:$(TARGET_COPY_OUT_PRODUCT)/media/bootanimation.zip \
    $(MAXLUMI2)/bootanimation/last.png:$(TARGET_COPY_OUT_PRODUCT)/media/bootanimation-last.png

# --- Tuned for this tablet: Snapdragon 662, 6 GB, a 40 Hz e-ink panel ------------------------------

PRODUCT_PACKAGES += BooxLean init.maxlumi2.rc

# Compiled ahead of time in full: what is always on screen must not be interpreted at first.
PRODUCT_DEXPREOPT_SPEED_APPS += BooxHome Carta LatinIME Launcher3QuickStep Settings SystemUI

# Debug information of the Java code and the debug build of ART: space and pages for nothing.
PRODUCT_SYSTEM_SERVER_DEBUG_INFO := false
PRODUCT_OTHER_JAVA_DEBUG_INFO := false
PRODUCT_ART_TARGET_INCLUDE_DEBUG_BUILD := false

# OpenGL: with nothing said Android 17 draws with Vulkan, too new for the Adreno driver of Android 11.
PRODUCT_PRODUCT_PROPERTIES += \
    debug.hwui.renderer=skiagl \
    debug.renderengine.backend=skiaglthreaded

# Reports of slow disk use, one file each: for who writes Android, not for who uses it.
PRODUCT_PRODUCT_PROPERTIES += persist.sys.strictmode.disable=true

# No blur: on e-ink it is only a gray smudge.
PRODUCT_PRODUCT_PROPERTIES += \
    ro.surface_flinger.supports_background_blur=0 \
    persist.sysui.disableBlur=true

# Java heap for 6 GB of memory: the vendor asks for one so small that apps stop often to clean it.
PRODUCT_PRODUCT_PROPERTIES += \
    dalvik.vm.heapstartsize=16m \
    dalvik.vm.heaptargetutilization=0.5 \
    dalvik.vm.heapminfree=8m \
    dalvik.vm.heapmaxfree=32m

# Apps are compiled with all the cores at boot, and only with the slow ones in the background.
PRODUCT_PRODUCT_PROPERTIES += \
    dalvik.vm.boot-dex2oat-threads=8 \
    dalvik.vm.dex2oat-threads=6 \
    dalvik.vm.background-dex2oat-threads=4 \
    dalvik.vm.background-dex2oat-cpu-set=0,1,2,3

ifneq ($(MAXLUMI2_RELEASE),true)
-include $(MAXLUMI2)/private/local.mk
endif

# The interface of the tablet in the Android emulator of a PC: same overlays, typeface and apps, same
# size of the screen. Not the tablet: no e-ink, no pen, no vendor partition of the manufacturer.
#
#   lunch aosp_maxlumi2_emu cp4a userdebug && m && device/onyx/maxlumi2/emulator/run.sh

MAXLUMI2 := device/onyx/maxlumi2

$(call inherit-product, device/generic/goldfish/64bitonly/product/sdk_tablet_x86_64.mk)

PRODUCT_NAME := aosp_maxlumi2_emu
PRODUCT_DEVICE := emu64x
PRODUCT_BRAND := Android
PRODUCT_MODEL := Max Lumi 2 (emulator)

PRODUCT_COPY_FILES += \
    $(MAXLUMI2)/fonts/GoogleSansFlex.ttf:$(TARGET_COPY_OUT_PRODUCT)/fonts/GoogleSansFlex.ttf \
    $(MAXLUMI2)/fonts/fonts_customization.xml:$(TARGET_COPY_OUT_PRODUCT)/etc/fonts_customization.xml \
    $(MAXLUMI2)/bootanimation/bootanimation.zip:$(TARGET_COPY_OUT_PRODUCT)/media/bootanimation.zip

PRODUCT_PACKAGE_OVERLAYS := $(MAXLUMI2)/overlay $(PRODUCT_PACKAGE_OVERLAYS)
PRODUCT_PACKAGES += BooxHome

PRODUCT_PRODUCT_PROPERTIES += \
    ro.surface_flinger.supports_background_blur=0 \
    persist.sysui.disableBlur=true

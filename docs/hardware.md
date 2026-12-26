# Hardware

Read from a Max Lumi 2 with firmware 4.2.

| Part | Details |
| --- | --- |
| SoC | Qualcomm Snapdragon 662 (SM6115, platform `bengal`) |
| Memory | 6 GB RAM, 128 GB UFS 2.1 |
| Kernel | 4.19.157, Android 11 vendor, VNDK 30, A/B slots |
| Bootloader | Unlocked as delivered |
| Panel | 13.3 inches, 2200 × 1650, `ES133TT3P1`, mounted rotated by 270° |
| Front light | LM3630, two channels: `/sys/class/backlight/onyx_bl_br` and `onyx_bl_ct`, 0 to 32 (warmth: 32 is warm) |
| Pen | `/dev/input/event3`, Wacom EMR, 27060 × 20295, 4096 pressure levels, tilt |
| Touch | `/dev/input/event4`, `pt_mt` |
| Motion sensors | None |
| Modem | None. With telephony features enabled, `com.android.phone` hangs at startup |

The axes of pen and touch follow the panel, not the natural orientation of the device.

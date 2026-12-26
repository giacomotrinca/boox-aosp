Files for your own build go here. Git ignores them: do not publish them.

| File | Needed | What it is |
| --- | --- | --- |
| `eink_waveform.wbf` | yes | The waveform of your panel, put here by `tools/extract-waveform.sh` |
| `adb_keys` | no | Your `~/.android/adbkey.pub`, to use adb without the on-screen prompt |
| `local.mk` | no | Your defaults, for example `PRODUCT_PRODUCT_PROPERTIES += persist.sys.timezone=Europe/Rome` |

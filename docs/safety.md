# Safety

An earlier attempt on this tablet, made by flashing, ended in a boot failure and a recovery through Qualcomm EDL. These rules come from there.

## Rules

1. **Do not use `fastboot flash`.** On firmware 4.2, fastbootd accepts resizing and erasing partitions but rejects writing them. `fastboot flash system` shrinks `system_a` first and then fails, and the tablet no longer boots.
2. **Use Dynamic System Updates (DSU).** The image lives in its own space on the data partition and boots once. The next reboot returns to the stock system, unless you ask for more with `tools/dsu-keep.sh on`.
3. **Have a full dump first**, read through EDL with [bkerler/edl](https://github.com/bkerler/edl), and keep it private. It contains the serial number, other identifiers and the keys of your tablet.
4. **If a "wipe data" screen appears, choose nothing** until you know why it is there.

## Things that bite

| What | Effect | What to do |
| --- | --- | --- |
| Hardware layer composition | The kernel driver reads past a layer smaller than the panel and panics | Keep GPU composition forced, as the patch does |
| Black or frozen screen, USB ID `05c6:901d` | The tablet is in ramdump mode after a panic | Hold power for 15 to 20 seconds |
| `/onyxconfig` folder in the image | The vendor `fstab` mounts the real partition there, writable | `tools/dsu-prepare.sh` refuses such an image |
| Files `pip2_enter_bl` and `pip2_exit_bl` under the touch controller in `/sys` | From their names, they switch the touch controller to its bootloader | Do not even read them |
| `GET_EBC_BUFFER` (`0x7000`) on `/dev/ebc` | Reported to hang other Boox models for good | Do not call it |

## If nothing starts any more: the keys

Read from the bootloader of firmware 4.2 (`GetBootIntoMode…`). Tried on 2026-12-31: the first row, and EDL from there.

| Keys | From where | Result |
| --- | --- | --- |
| Tablet off, cable out. Hold **only the bottom button**, plug the cable into the PC, keep holding 20 s | tried | Recovery |
| The same, but let go 5 to 10 s after the bootloader starts | read in the code, not tried | EDL (`05c6:9008`) |
| Tablet off, **no cable**: start it with power, holding the bottom button for over 10 s | read in the code, not tried | Fastboot |
| Hold only power 3 to 10 s, let go, then 5 short presses less than 2 s apart | read in the code, not tried | Recovery |

Power and the bottom button held together for 15 s did not work. The stock recovery does not let the PC in; one with
your adb key in `/adb_keys` does, and then `adb reboot edl` works from there.

## Making it the main system

Done on 2026-12-31, after a trial of the same image. It erases everything on the tablet.

1. `android17/tools/super.sh BACKUP FOLDER` makes `super.img` and `vbmeta_system_a.img` and verifies them.
2. `tools/dsu-keep.sh off`, then `adb reboot edl`. Check with `printgpt` that the sizes are those of the files.
3. Write `super` and `vbmeta_system_a`, read each one back and compare it. If one differs, do not reboot: write it again.
4. In `misc`, leave the message `boot-recovery` with `recovery\n--wipe_data\n` at byte 64: at the next start the recovery erases `/data` and `/metadata`, which hold the keys of the old system, then Android starts.

Boot, recovery and bootloader stay those of the stock system, so the keys above still work. To go back, write the backup of `super` and `vbmeta_system_a` and wipe again.

## Going back

Reboot. After `tools/dsu-keep.sh on`, run `tools/dsu-keep.sh off` first. Android is also meant to go back to the stock system by itself when a kept build fails to start; that has not been tried on this tablet. To remove the trial completely, discard it from its notification or from the *Dynamic System Updates* page in the developer options, then delete `Download/system.raw.gz`.

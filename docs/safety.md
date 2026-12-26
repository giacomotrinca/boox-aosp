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

## Going back

Reboot. After `tools/dsu-keep.sh on`, run `tools/dsu-keep.sh off` first. Android is also meant to go back to the stock system by itself when a kept build fails to start; that has not been tried on this tablet. To remove the trial completely, discard it from its notification or from the *Dynamic System Updates* page in the developer options, then delete `Download/system.raw.gz`.

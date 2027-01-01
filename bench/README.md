# How the two kernels are compared

`kbench.c` is one static program, without a C library, that runs as root on both kernels with Android 17 at rest, two minutes after the start. Each test is repeated 31 times in batches of at least 5 ms; waking up is measured 180 times, one for each frame of the panel. It looks at one small core (Cortex-A53) and one fast core (Cortex-A73). The real speed of the cores is measured too, and the charts are not drawn if it differs by more than 3 %.

**The rule is in favour of Onyx.** Its kernel often parks the fast cores: in those runs the same tests took up to 17 times as long, or could not run at all. So the chart takes the *best* of its 13 runs for every test, and for Onsager the *median* of 5.

`speed.svg` shows the fast core. Out of it, from the same files:

- `fork_exit` and `page_fault` ask for memory in pages of 4 KB only, on both. There Onsager is slower: 2.5 ms against 1.5, and 2.5 μs against 1.7. Programs do not ask for that, and get blocks of 64 KB: these are `fork_as_system` and `fault_as_system`, the ones in the chart.
- `wake_idle_fifo`, in favour of Onsager (0.19 ms against 0.87).
- The small core: in favour of Onsager for waking up, messages and new memory, of Onyx for system calls.

Runs 9 to 13 of Onyx come from an earlier version of the program, without the two `as_system` tests.

`start.svg` compares kernels that do not do the same work yet: Onsager has no drivers for Wi-Fi, Bluetooth, sound and front light. Its start and its size will grow a little.

`python3 charts.py` draws both charts from `results/`.

## To run it again

It needs clang with lld, and the Linux sources for `nolibc` and the headers (`make ARCH=arm64 headers_install INSTALL_HDR_PATH=hdr`).

```sh
clang --target=aarch64-linux-gnu -O2 -static -nostdlib -ffreestanding \
  -fno-stack-protector -fno-asynchronous-unwind-tables -fno-builtin \
  -I linux/tools/include/nolibc -isystem hdr/include \
  -fuse-ld=lld -Wl,-s -o kbench kbench.c
adb push kbench /data/local/tmp/ && adb shell su 0 /data/local/tmp/kbench
```

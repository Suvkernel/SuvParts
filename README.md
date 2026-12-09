# SuvParts

Control app for Suvkernel on redwood (POCO X5 Pro 5G). Kotlin, Jetpack Compose,
Material 3. Works on any ROM through root (KernelSU or Magisk).

## Suvkernel only

SuvParts checks the running kernel first. It works only when the kernel is
Suvkernel (its release name, and the DC dimming switch only Suvkernel has).
On any other kernel it shows a notice and changes nothing, and the boot
receiver applies nothing.

## How it looks

A dark, plain layout with numbered sections and a liquid glass navigation bar
(the same one SuvMusic uses, built on miuix-blur). Every control has a **?**
that opens three short notes: what it does, when to change it, and the default.

## Tabs

- **Home**: kernel release, build and uptime; battery level and live watts;
  how fast each CPU group and the GPU run right now; how much of the time since
  boot the phone spent in deep sleep, and what kept it awake the longest (with
  plain names like "Mobile data" or "USB cable or charger"); RAM and ZRAM use.
- **Power**: live watts, volts and current; charge limit (55–95%, starts again
  5% lower); a switch to run the phone from the charger without charging the
  battery; battery health and cycles.
- **Display**: DC dimming switch and threshold, and how it works in three steps.
  Also a Quick Settings tile.
- **Tuning**:
  - one-tap profiles: Battery, Balanced, Gaming
  - CPU governor, min and max frequency for each cluster (little, big, prime)
  - GPU min and max frequency
  - energy-aware scheduling
  - swappiness, swap read size, multi-gen LRU, huge pages, VFS cache pressure,
    dirty ratio
  - I/O scheduler and read-ahead for all UFS LUNs
  - TCP congestion control
  - **Kernel files**: every file above with its value, plus any file under
    `/sys` or `/proc/sys` opened by path. Read it, write it, and choose whether
    it is set again at boot.
  - **Kernel log**: the last 400 lines of `dmesg`, with a filter. Errors are
    red and warnings amber.
- **Update**: kernel OTA from this org's
  [releases](https://github.com/Suvkernel/redwood-6.18-kernel/releases).
  Downloads the zip, checks its SHA-256, and flashes it with the zip's own
  AnyKernel3 installer. It offers only newer builds, or the same one again,
  never an older one.

Every change is applied again at boot, except "ignore the charger". "Clear saved
settings" in Tuning forgets them all; the kernel defaults come back after a
reboot.

## Kernel files used

| Control | File |
| --- | --- |
| DC dimming | `/sys/module/msm_drm/parameters/dc_dimming`, `dc_dimming_threshold` |
| Charge limit | `/sys/class/power_supply/battery/charge_control_end_threshold` |
| Power | `/sys/class/power_supply/{usb,battery}/power_now` |
| CPU | `/sys/devices/system/cpu/cpufreq/policy{0,4,7}/scaling_*` |
| GPU | `/sys/class/kgsl/kgsl-3d0/{max,min}_pwrlevel` |
| Charger input | `/sys/class/qcom-battery/input_suspend` |
| Memory | `/proc/sys/vm/*`, `/sys/kernel/mm/lru_gen/enabled`, `/sys/kernel/mm/transparent_hugepage/enabled` |
| Deep sleep | `/sys/class/wakeup/*`, `/sys/power/suspend_stats` |
| Storage | `/sys/block/sd*/queue/{scheduler,read_ahead_kb}` |
| Network | `/proc/sys/net/ipv4/tcp_congestion_control` |

## Build

```
./gradlew assembleRelease
```

Needs JDK 21 and the Android SDK with API 37.

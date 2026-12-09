# SuvParts

Control app for Suvkernel on redwood (POCO X5 Pro 5G). Kotlin, Jetpack Compose,
Material 3. Works on any ROM through root (KernelSU or Magisk).

## Suvkernel only

SuvParts checks the running kernel first. It works only when the kernel is
Suvkernel (its release name, and the DC dimming switch only Suvkernel has).
On any other kernel it shows a notice and changes nothing, and the boot
receiver applies nothing.

## Tabs

- **Home**: kernel release, build and uptime; live CPU cluster and GPU clocks;
  battery and board temperature; RAM and ZRAM use.
- **Power**: live charging watts, charger type, power into the battery;
  charge limit (55–95%, starts again 5% lower); battery health and cycles.
- **Display**: DC dimming switch and threshold. Also a Quick Settings tile.
- **Tuning**:
  - CPU governor, min and max frequency for each cluster (little, big, prime)
  - GPU min and max frequency
  - energy-aware scheduling
  - swappiness, VFS cache pressure, dirty ratio, multi-gen LRU
  - I/O scheduler and read-ahead for all UFS LUNs
  - TCP congestion control
  - **Kernel files**: every file above with its value, plus any file under
    `/sys` or `/proc/sys` opened by path. Read it, write it, and choose whether
    it is set again at boot.
- **Update**: kernel OTA from this org's
  [releases](https://github.com/Suvkernel/redwood-6.18-kernel/releases).
  Downloads the zip, checks its SHA-256, and flashes it with the zip's own
  AnyKernel3 installer. It offers only newer builds, or the same one again,
  never an older one.

Every change is applied again at boot. "Clear saved settings" in Tuning forgets
them all; the kernel defaults come back after a reboot.

## Kernel files used

| Control | File |
| --- | --- |
| DC dimming | `/sys/module/msm_drm/parameters/dc_dimming`, `dc_dimming_threshold` |
| Charge limit | `/sys/class/power_supply/battery/charge_control_end_threshold` |
| Power | `/sys/class/power_supply/{usb,battery}/power_now` |
| CPU | `/sys/devices/system/cpu/cpufreq/policy{0,4,7}/scaling_*` |
| GPU | `/sys/class/kgsl/kgsl-3d0/{max,min}_pwrlevel` |
| Memory | `/proc/sys/vm/*`, `/sys/kernel/mm/lru_gen/enabled` |
| Storage | `/sys/block/sd*/queue/{scheduler,read_ahead_kb}` |
| Network | `/proc/sys/net/ipv4/tcp_congestion_control` |

## Build

```
./gradlew assembleRelease
```

Needs JDK 21 and the Android SDK with API 37.

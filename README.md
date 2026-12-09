# SuvParts

Control app for Suvkernel on redwood (POCO X5 Pro 5G). Kotlin, Jetpack Compose,
Material 3. Works on any ROM through root (KernelSU or Magisk).

## What it does

- **Live power**: charger input in watts, volts and amps, power going into the
  battery, battery voltage, current and temperature (refreshed every second).
- **Charge limit**: stop charging at 55–95%. The phone keeps running from the
  charger and charging starts again 5% below the limit.
- **DC dimming**: switch and the backlight level it starts below. Also a Quick
  Settings tile.
- **Battery health**: full charge against design capacity, and charge cycles.
- **Kernel and memory**: kernel release and build, RAM, ZRAM algorithms and
  compression ratio.

Settings the user changes are applied again at every boot.

## Kernel files used

| Control | File |
| --- | --- |
| DC dimming | `/sys/module/msm_drm/parameters/dc_dimming`, `dc_dimming_threshold` |
| Charge limit | `/sys/class/power_supply/battery/charge_control_end_threshold` |
| Power | `/sys/class/power_supply/{usb,battery}/power_now` |

## Build

```
./gradlew assembleRelease
```

Needs JDK 21 and the Android SDK with API 37.

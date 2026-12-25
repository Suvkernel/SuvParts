# SuvParts

Control app for Suvkernel on redwood (POCO X5 Pro 5G). Kotlin, Jetpack Compose,
Material 3. Works on any ROM through root (KernelSU or Magisk).

## Suvkernel only

SuvParts checks the running kernel's release name first. On any other kernel it
shows a notice and changes nothing, and the boot receiver applies nothing.

It runs on every Suvkernel build. A control that an older build does not have
(DC dimming before #110, the charge limit and real watts before #111) shows a
"Not in this kernel build" note in its place that says which build brings it.

## How it looks

A dark, plain layout with numbered sections and a liquid glass navigation bar
(the same one SuvMusic uses, built on miuix-blur). Every control has a **?**
that opens three short notes: what it does, when to change it, and the default.

## Tabs

- **Home**: kernel release, build and uptime; battery level and live watts;
  how fast each CPU group and the GPU run right now; how much of the time since
  boot the phone spent in deep sleep, and what kept it awake the longest (with
  plain names like "Mobile data" or "USB cable or charger"); RAM and ZRAM use.
  **Heat**: the hottest parts of the phone, what the kernel's thermal limits are
  slowing down right now, and CPU caps the ROM set on its own.
- **Restart menu** (power button on Home): reboot, recovery, bootloader,
  fastbootd, soft reboot, restart SystemUI, power off. Each asks first.
- **Power**: live watts, volts and current; a graph of the current or last
  charge (battery %, watts, time, hottest point, time to full), recorded by a
  small root shell loop every 10 seconds while plugged in, even with the app
  closed; charge limit (55–95%, starts again
  5% lower); a switch to run the phone from the charger without charging the
  battery; battery health and cycles.
- **Display**: DC dimming switch and threshold, and how it works in three steps.
  Also a Quick Settings tile. Touch sampling (240 or 480 Hz) and touch game
  mode for the Goodix panel; vibration strength for the Awinic motor, with a
  test buzz.
- **Tuning**:
  - one-tap profiles: Battery, Balanced, Gaming
  - CPU governor, min and max frequency for each cluster (little, big, prime)
  - GPU min and max frequency
  - energy-aware scheduling, a power save mode for the scheduler, and BORE on
    the 7.3 kernel
  - swappiness, swap read size, multi-gen LRU, huge pages, VFS cache pressure,
    dirty ratio
  - I/O scheduler and read-ahead for all UFS LUNs
  - TCP congestion control
  - **Extras**: extra speed for the app you are using, keep internet speed
    after a pause, and lower lag in calls and games. A choice that uses more
    battery asks first.
  - **Keep my settings** (on by default): if another kernel app such as
    Franco Kernel Manager changes a setting saved in SuvParts, SuvParts puts
    it back a few minutes after boot and then every 15 minutes. Only settings
    saved in SuvParts are touched, and a per-app profile in use is left alone.
  - **Kernel files**: Suvkernel's own files grouped by topic (processor,
    graphics, memory, storage, network, battery), and a browser for any folder
    of /sys and /proc/sys with a preview of every file, jump-to places and
    breadcrumbs. Tap a file for its full value; writable ones can be changed,
    with the accepted values as chips (governors, frequencies, schedulers), and
    kept for every boot.
  - **Card details**: every Home card (kernel, battery, processor, heat,
    sleep, memory) opens a full screen of live kernel values, searchable and
    copyable.
  - **Battery monitor**: a notification with live level, current, power and
    temperature, and below it one plain line each for screen on, screen off,
    deep sleep, since unplugged, how long the battery lasts, and mAh left,
    from the fuel gauge's 1 mAh counter. Refreshes only while the screen is
    on. Pick which values it shows.
  - **Kernel default profile**: puts back the processor and graphics values the
    kernel booted with (recorded at boot) and stops setting them.
  - **Smart charging**: pause charging while the battery is hot, and hold at the
    charge limit overnight, then fill to 100% by a set time. Runs in the charge
    log loop, so it works with the app closed.
  - **Battery use by app**: processor time and storage writes per app since the
    last unplug, from the kernel's own per-app counters.
  - **Kernel modules**: every loaded module with its size, what needs it, its
    version, taint and parameters (writable ones can be changed); unload ones
    nothing depends on. A library of your own .ko files in
    `/data/adb/suvparts/modules`: add from storage, check which kernel each was
    built for, load with parameters, unload, or load at every boot.
  - **Per-app profiles**: pick an app and give it a profile, 480 Hz touch, or
    running from the charger. An accessibility service (window changes only,
    no window content) tells SuvParts which app is open; every file is put
    back when you leave the app.
  - **Kernel log**: the kernel's messages as they are written (`dmesg -w`
    with su, no polling), up to the last 5000 lines. Each line shows its time
    since boot, the driver it came from in its own colour, and errors in red
    and warnings in amber, with All / Warnings / Errors chips that also count
    them. Filter by text, wrap or scroll long lines, three text sizes, and a
    full screen view. It follows new lines while at the bottom; scroll up to
    read, or tap LIVE to pause. Long-press a line to copy it; copy or share
    the lines shown, or save the whole log as a text file.
- **Update**: kernel OTA from this org's
  [7.3 releases](https://github.com/xiaomi-sm7325-devs/redwood-7.3-kernel/releases).
  A phone on the older 6.18 kernel is offered the latest 7.3 build as its
  update, with a note that it moves to the 7.3 line; a 7.3 phone is never
  offered 6.18.
  Downloads the zip, checks its SHA-256, and flashes it with the zip's own
  AnyKernel3 installer. On the same line it offers only newer builds, or the
  same one again, never an older one. The running kernel (boot and dtbo of the active slot) is
  backed up first, with SHA-256, to `/data/adb/suvparts/backup`; Restore puts
  it back. The last releases' notes are listed under "What changed".

Every change is applied again at boot, except "ignore the charger".
**Boot safety** (Tuning, off by default): when on, if the phone restarts twice
in a row within two minutes of SuvParts applying settings, the next boot
applies nothing and Home says so. "Clear saved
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
| Touch | `/sys/bus/spi/devices/*/switch_report_rate`, `game_mode` |
| Vibration | `/sys/bus/i2c/drivers/awinic_haptic/*/gain` |
| Heat | `/sys/class/thermal/thermal_zone*`, `cooling_device*` |
| Backup | `/dev/block/by-name/{boot,dtbo}<slot>` |
| Deep sleep | `/sys/class/wakeup/*`, `/sys/power/suspend_stats` |
| Storage | `/sys/block/sd*/queue/{scheduler,read_ahead_kb}` |
| Network | `/proc/sys/net/ipv4/tcp_congestion_control` |

## Build

```
./gradlew assembleRelease
```

Needs JDK 21 and the Android SDK with API 37.

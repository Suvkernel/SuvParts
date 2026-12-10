package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Records each charge so the Power tab can draw it. A small root shell loop
 * does the recording, so it runs with the app closed and needs no service or
 * notification; it only reads a few files every [SAMPLE_SEC] while plugged in.
 */
object ChargeLog {
    private const val DIR = Nodes.APP_ROOT_DIR
    private const val SCRIPT = "$DIR/chglog.sh"
    private const val PID = "$DIR/chglog.pid"
    private const val LOG = "$DIR/charge.csv"
    /** Seconds between samples while charging, and between checks while not */
    private const val SAMPLE_SEC = 10
    private const val IDLE_SEC = 30
    /** About a day of samples; an older start of a very long charge is dropped */
    private const val MAX_SAMPLES = 8640
    /** Bump when the script changes, so a running old copy is replaced */
    private const val VERSION = 5

    private val script = """
        |#!/system/bin/sh
        |# SuvParts charge log v$VERSION
        |B=/sys/class/power_supply/battery; U=/sys/class/power_supply/usb
        |IS=${Nodes.INPUT_SUSPEND}; END=${Nodes.CHARGE_END}; SB=${Nodes.SMART_BATT}; TR=${Nodes.THERMAL_REMOVE}
        |CONF=${SmartCharge.CONF}; STATE=${SmartCharge.STATE}
        |echo ${'$'}${'$'} > $PID
        |inwin(){ if [ ${'$'}2 -le ${'$'}3 ]; then [ ${'$'}1 -ge ${'$'}2 ] && [ ${'$'}1 -lt ${'$'}3 ]; else [ ${'$'}1 -ge ${'$'}2 ] || [ ${'$'}1 -lt ${'$'}3 ]; fi; }
        |setend(){ [ "${'$'}(cat ${'$'}END)" = "${'$'}1" ] || echo ${'$'}1 > ${'$'}END; }
        |# Smart charging, while plugged in: pause when hot, hold overnight, fill by morning
        |rules(){
        |  HEAT=0; FULLBY=-1; ROMOFF=0; FAST=0; [ -f ${'$'}CONF ] && . ${'$'}CONF
        |  # The charger firmware forgets these when the ADSP restarts; keep them as set
        |  if [ ${'$'}ROMOFF = 1 ]; then
        |    [ -w ${'$'}SB ] && [ "${'$'}(cat ${'$'}SB)" != 0 ] && echo 0 > ${'$'}SB
        |    [ -w ${'$'}TR ] && [ "${'$'}(cat ${'$'}TR)" != ${'$'}FAST ] && echo ${'$'}FAST > ${'$'}TR
        |  fi
        |  st=""; t=${'$'}(( ${'$'}(cat ${'$'}B/temp) / 10 ))
        |  if [ ${'$'}HEAT -gt 0 ]; then
        |    if [ ${'$'}paused = 0 ] && [ ${'$'}t -ge ${'$'}HEAT ]; then echo 1 > ${'$'}IS; paused=1
        |    elif [ ${'$'}paused = 1 ] && [ ${'$'}t -le ${'$'}((HEAT - COOL)) ]; then echo 0 > ${'$'}IS; paused=0; fi
        |  elif [ ${'$'}paused = 1 ]; then echo 0 > ${'$'}IS; paused=0; fi
        |  [ ${'$'}paused = 1 ] && st="hot ${'$'}t"
        |  if [ ${'$'}FULLBY -ge 0 ]; then
        |    h=${'$'}(date +%H); mi=${'$'}(date +%M); m=${'$'}(( ${'$'}{h#0} * 60 + ${'$'}{mi#0} ))
        |    top=${'$'}(( (FULLBY - TOPUP + 1440) % 1440 )); after=${'$'}(( (FULLBY + AFTER) % 1440 ))
        |    if inwin ${'$'}m ${'$'}top ${'$'}after; then setend 100; st="${'$'}{st:-fill}"
        |    elif inwin ${'$'}m ${'$'}NIGHT ${'$'}top; then setend ${'$'}HOLD; st="${'$'}{st:-hold}"
        |    else setend ${'$'}DAY; fi
        |  fi
        |  echo "${'$'}st" > ${'$'}STATE
        |}
        |# Per-app use counts from here; taken at every unplug and on a fresh boot
        |snap(){ ${Drain.SNAP_CMD}; }
        |[ -f ${Drain.BASE} ] && [ "${'$'}(head -1 ${Drain.BASE} | cut -d' ' -f3)" = "${'$'}(cat ${Drain.BOOT_ID})" ] || snap
        |paused=0; case "${'$'}(cat ${'$'}STATE 2>/dev/null)" in hot*) paused=1;; esac
        |prev=0; n=0
        |while :; do
        |  # A pause cuts the charger off, so it still counts as plugged in until it ends
        |  if [ "${'$'}(cat ${'$'}U/online)" = 1 ] || [ ${'$'}paused = 1 ]; then
        |    # A new charge starts a new log
        |    [ ${'$'}prev = 0 ] && : > $LOG
        |    echo "${'$'}(date +%s),${'$'}(cat ${'$'}B/capacity),${'$'}(cat ${'$'}U/power_now),${'$'}(cat ${'$'}B/power_now),${'$'}(cat ${'$'}B/temp)" >> $LOG
        |    rules
        |    prev=1; n=${'$'}((n+1))
        |    if [ ${'$'}((n % 360)) = 0 ] && [ ${'$'}(wc -l < $LOG) -gt $MAX_SAMPLES ]; then
        |      tail -n $MAX_SAMPLES $LOG > $LOG.t && mv $LOG.t $LOG
        |    fi
        |    sleep $SAMPLE_SEC
        |  else
        |    [ ${'$'}prev = 1 ] && { snap; : > ${'$'}STATE; }
        |    prev=0; sleep $IDLE_SEC
        |  fi
        |done
    """.trimMargin()

    /** Starts the recorder unless the current version is already running */
    /** The app and the boot receiver can both start it at once; one at a time */
    private val starting = Mutex()

    suspend fun ensureRunning(): Boolean = starting.withLock {
        val running = "[ -f $PID ] && kill -0 \$(cat $PID) 2>/dev/null && grep -q 'charge log v$VERSION\$' $SCRIPT"
        if (RootShell.run(running).ok) return true
        val start = // Every copy, not just the one in the pid file: an older race could leave two
            "mkdir -p $DIR && { pkill -9 -f $SCRIPT; true; }; " +
            "printf '%s\\n' ${SysFs.quote(script)} > $SCRIPT && chmod 700 $SCRIPT && " +
            // Its own session, so it outlives the app's root shell
            "setsid sh $SCRIPT </dev/null >/dev/null 2>&1 &"
        return RootShell.run(start).ok
    }

    data class Sample(val atSec: Long, val percent: Int, val usbW: Float, val battW: Float, val tempC: Float)

    suspend fun read(): List<Sample> =
        RootShell.run("cat $LOG 2>/dev/null").out.mapNotNull { line ->
            val p = line.split(',')
            if (p.size < 5) return@mapNotNull null
            Sample(
                atSec = p[0].toLongOrNull() ?: return@mapNotNull null,
                percent = p[1].toIntOrNull() ?: return@mapNotNull null,
                usbW = (p[2].toLongOrNull() ?: 0) / MICRO,
                // The battery reads negative while it charges
                battW = -(p[3].toLongOrNull() ?: 0) / MICRO,
                tempC = (p[4].toIntOrNull() ?: 0) / DECI,
            )
        }

    private const val MICRO = 1_000_000f
    private const val DECI = 10f
}

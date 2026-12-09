package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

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
    private const val VERSION = 1

    private val script = """
        |#!/system/bin/sh
        |# SuvParts charge log v$VERSION
        |B=/sys/class/power_supply/battery; U=/sys/class/power_supply/usb
        |echo ${'$'}${'$'} > $PID
        |prev=0; n=0
        |while :; do
        |  if [ "${'$'}(cat ${'$'}U/online)" = 1 ]; then
        |    # A new charge starts a new log
        |    [ ${'$'}prev = 0 ] && : > $LOG
        |    echo "${'$'}(date +%s),${'$'}(cat ${'$'}B/capacity),${'$'}(cat ${'$'}U/power_now),${'$'}(cat ${'$'}B/power_now),${'$'}(cat ${'$'}B/temp)" >> $LOG
        |    prev=1; n=${'$'}((n+1))
        |    if [ ${'$'}((n % 360)) = 0 ] && [ ${'$'}(wc -l < $LOG) -gt $MAX_SAMPLES ]; then
        |      tail -n $MAX_SAMPLES $LOG > $LOG.t && mv $LOG.t $LOG
        |    fi
        |    sleep $SAMPLE_SEC
        |  else
        |    prev=0; sleep $IDLE_SEC
        |  fi
        |done
    """.trimMargin()

    /** Starts the recorder unless the current version is already running */
    suspend fun ensureRunning(): Boolean {
        val running = "[ -f $PID ] && kill -0 \$(cat $PID) 2>/dev/null && grep -q 'charge log v$VERSION\$' $SCRIPT"
        if (RootShell.run(running).ok) return true
        val start = "mkdir -p $DIR && { [ -f $PID ] && kill \$(cat $PID) 2>/dev/null; }; " +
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

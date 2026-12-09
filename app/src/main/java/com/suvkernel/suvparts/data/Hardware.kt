package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/** Touch and vibration driver files, found once on this phone */
object Hardware {
    data class Paths(val touchRate: String?, val touchGame: String?, val hapticGain: String?)

    @Volatile private var cached: Paths? = null

    suspend fun paths(): Paths {
        cached?.let { return it }
        val r = RootShell.run("ls -d ${Nodes.TOUCH_RATE_GLOB} ${Nodes.HAPTIC_GAIN_GLOB} 2>/dev/null")
        if (r.code == -1) return Paths(null, null, null)
        val rate = r.out.firstOrNull { it.endsWith("/switch_report_rate") }
        val gain = r.out.firstOrNull { it.endsWith("/gain") }
        val game = rate?.substringBeforeLast('/')?.let { "$it/${Nodes.TOUCH_GAME_FILE}" }
        return Paths(rate, game, gain).also { cached = it }
    }

    data class Feel(
        val paths: Paths,
        val fastTouch: Boolean = false,
        val gameMode: Boolean = false,
        /** Vibration strength, 0..[HAPTIC_GAIN_MAX] */
        val hapticGain: Int = HAPTIC_GAIN_DEFAULT,
    )

    const val HAPTIC_GAIN_MAX = 255
    /** What the awinic driver starts with (0x80) */
    const val HAPTIC_GAIN_DEFAULT = 128

    suspend fun feel(): Feel {
        val p = paths()
        val v = SysFs.readMany(listOfNotNull(p.touchRate, p.touchGame, p.hapticGain))
        return Feel(
            paths = p,
            fastTouch = p.touchRate?.let { v[it]?.trim() } == Nodes.TOUCH_RATE_FAST_READ,
            gameMode = p.touchGame?.let { v[it]?.trim() } == "1",
            hapticGain = p.hapticGain?.let { v[it]?.trim() }?.let(::parseInt) ?: HAPTIC_GAIN_DEFAULT,
        )
    }

    /** "0x80" or "128" */
    private fun parseInt(s: String) =
        if (s.startsWith("0x")) s.removePrefix("0x").toIntOrNull(16) else s.toIntOrNull()

    fun touchValues(p: Paths, fast: Boolean, game: Boolean): Map<String, String> = buildMap {
        p.touchRate?.let { put(it, if (fast) Nodes.TOUCH_RATE_FAST else Nodes.TOUCH_RATE_NORMAL) }
        p.touchGame?.let { put(it, if (game) "1" else "0") }
    }

    fun gainValue(p: Paths, gain: Int): Map<String, String> =
        p.hapticGain?.let { mapOf(it to "0x%02x".format(gain.coerceIn(0, HAPTIC_GAIN_MAX))) }.orEmpty()

    /**
     * Turns a value read back from a file into one the file accepts again; the
     * touch rate reads as "480HZ" but only takes 0 or 1.
     */
    fun writable(path: String, read: String): String = when {
        path.endsWith("/switch_report_rate") ->
            if (read.trim() == Nodes.TOUCH_RATE_FAST_READ) Nodes.TOUCH_RATE_FAST else Nodes.TOUCH_RATE_NORMAL
        else -> read.trim()
    }
}

package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/** Read-only views of what the kernel has been doing */
object Insights {
    private const val TOP_WAKEUPS = 8
    private const val LOG_LINES = 400

    data class Wakeup(val name: String, val totalMs: Long, val count: Long) {
        /** What the source is in plain words, for the ones that show up most on this phone */
        val plain: String? get() = PLAIN_NAMES.firstOrNull { (re, _) -> re.containsMatchIn(name) }?.second
    }

    private val PLAIN_NAMES = listOf(
        Regex("ssusb|usb", RegexOption.IGNORE_CASE) to "USB cable or charger",
        Regex("rmnet|IPA_|ipa", RegexOption.IGNORE_CASE) to "Mobile data",
        Regex("smp2p|modem|mpss|qmi", RegexOption.IGNORE_CASE) to "Modem",
        Regex("lsm|audio|snd", RegexOption.IGNORE_CASE) to "Audio or voice wake",
        Regex("wlan|wifi|cnss", RegexOption.IGNORE_CASE) to "Wi-Fi",
        Regex("alarm|rtc", RegexOption.IGNORE_CASE) to "Alarms and timers",
        Regex("battery|charger|pmic|glink", RegexOption.IGNORE_CASE) to "Battery and charging",
        Regex("touch|goodix|fts", RegexOption.IGNORE_CASE) to "Touch screen",
        Regex("sensor|ssc|slpi", RegexOption.IGNORE_CASE) to "Sensors",
        Regex("bt|bluetooth", RegexOption.IGNORE_CASE) to "Bluetooth",
    )

    /** Wakeup sources that held the phone awake the longest since boot */
    suspend fun topWakeups(): List<Wakeup> {
        // The shell's own read: hundreds of wakeup sources, no process for each
        val script = "for w in ${Nodes.WAKEUP_CLASS}/*; do " +
            "t=0; c=0; n=; read t < \$w/total_time_ms; read c < \$w/active_count; read n < \$w/name; " +
            "echo \"\$t \$c \$n\"; done 2>/dev/null | sort -rn | head -n $TOP_WAKEUPS"
        val r = RootShell.run(script)
        return r.out.mapNotNull { line ->
            val p = line.trim().split(Regex("\\s+"), limit = 3)
            val ms = p.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
            if (ms <= 0) return@mapNotNull null
            Wakeup(p.getOrNull(2).orEmpty(), ms, p.getOrNull(1)?.toLongOrNull() ?: 0)
        }
    }

    suspend fun kernelLog(): List<String> = RootShell.run("dmesg | tail -n $LOG_LINES").out
}

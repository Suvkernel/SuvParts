package com.suvkernel.suvparts.data

import android.content.Context
import android.provider.Settings
import com.suvkernel.suvparts.root.RootShell

/**
 * Vibration strength through Android's own intensity levels. The vibrator
 * service sets the haptic chip's gain again for every vibration, so a value
 * written to the driver is lost on the next buzz; these levels are what the
 * service scales each vibration by.
 */
object Haptics {
    enum class Level(val value: Int) { Off(0), Light(1), Medium(2), Strong(3) }
    enum class Kind(val keys: List<String>) {
        Touch(listOf("haptic_feedback_intensity", "hardware_haptic_feedback_intensity")),
        Alerts(listOf("notification_vibration_intensity", "ring_vibration_intensity")),
    }

    /** Android's default when a level was never set */
    private val DEFAULT = Level.Medium

    fun level(context: Context, kind: Kind): Level {
        val v = Settings.System.getInt(context.contentResolver, kind.keys.first(), DEFAULT.value)
        return Level.entries.firstOrNull { it.value == v } ?: DEFAULT
    }

    suspend fun set(kind: Kind, level: Level): Boolean {
        val puts = kind.keys.joinToString("; ") { "settings put system $it ${level.value}" }
        // Off for touch also turns off the switch Android checks before any touch buzz
        val enabled = if (kind == Kind.Touch) "; settings put system haptic_feedback_enabled ${if (level == Level.Off) 0 else 1}" else ""
        return RootShell.run(puts + enabled).ok
    }
}

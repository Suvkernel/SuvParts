package com.suvkernel.suvparts.apps

import com.suvkernel.suvparts.data.KernelRepo.Profile

/** What to change while one app is on screen */
data class AppRule(
    val pkg: String,
    /** Null keeps the processor and GPU as they are */
    val profile: Profile? = null,
    /** 480 Hz touch sampling and the touch panel's game mode */
    val fastTouch: Boolean = false,
    /** Run from the charger without charging the battery, so it stays cooler */
    val bypassCharging: Boolean = false,
) {
    val isEmpty get() = profile == null && !fastTouch && !bypassCharging

    fun encode() = listOf(profile?.name ?: "-", flag(fastTouch), flag(bypassCharging)).joinToString(SEP)

    companion object {
        private const val SEP = ";"
        private fun flag(b: Boolean) = if (b) "1" else "0"

        fun decode(pkg: String, s: String): AppRule {
            val p = s.split(SEP)
            return AppRule(
                pkg = pkg,
                profile = Profile.entries.firstOrNull { it.name == p.getOrNull(0) },
                fastTouch = p.getOrNull(1) == "1",
                bypassCharging = p.getOrNull(2) == "1",
            )
        }
    }
}

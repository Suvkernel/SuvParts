package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/**
 * SuvParts runs on any Suvkernel build. Older builds lack some controls; each
 * screen checks its own files and says what this build does not have, instead
 * of the whole app refusing to open.
 */
object Detect {
    private const val KERNEL_TAG = "Suvkernel"

    /**
     * The kernel lines Suvkernel for redwood is built on, each with its own
     * release repo. [next] is the line whose releases a phone on this line is
     * offered: 6.18 is no longer built, so its users move on to 7.3.
     */
    enum class Line(val prefix: String, val repo: String, val label: String) {
        V7_3("7.3.", "redwood-7.3-kernel", "7.3"),
        V6_18("6.18.", "redwood-6.18-kernel", "6.18");

        val next: Line get() = if (this == V6_18) V7_3 else this
    }

    /**
     * The kernel's own version, from the header of its built-in config
     * ("# Linux/arm64 6.18.67 Kernel Configuration"). SUSFS and similar tools spoof
     * uname and osrelease to a stock name, but they leave this alone.
     */
    private const val REAL_VERSION_CMD =
        "zcat /proc/config.gz 2>/dev/null | head -5 | sed -n 's/^# Linux\\/[^ ]* \\([0-9.]*\\) Kernel Configuration.*/\\1/p'"

    sealed interface Result {
        data object Ok : Result
        data object NoRoot : Result
        data class NotSuvkernel(val release: String) : Result
    }

    suspend fun check(): Result {
        val v = SysFs.readMany(listOf(Nodes.OSRELEASE))
        if (v.isEmpty()) return Result.NoRoot
        val release = v[Nodes.OSRELEASE].orEmpty().trim()
        if (release.contains(KERNEL_TAG, ignoreCase = true)) return Result.Ok
        // The name may be spoofed to a stock one (SUSFS); then trust the real version instead
        return if (lineOf(realVersion()) != null) Result.Ok else Result.NotSuvkernel(release)
    }

    private fun lineOf(version: String) = Line.entries.firstOrNull { version.startsWith(it.prefix) }

    /**
     * The running kernel's line, so updates come from the matching repo. Read from
     * the real version, as the name may be spoofed; 6.18 when it cannot be read,
     * as that was the only line before 7.3.
     */
    suspend fun line(): Line = lineOf(realVersion()) ?: Line.V6_18

    private suspend fun realVersion(): String =
        RootShell.run(REAL_VERSION_CMD).out.firstOrNull().orEmpty().trim()
}

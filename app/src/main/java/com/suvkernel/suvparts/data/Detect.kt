package com.suvkernel.suvparts.data

import com.suvkernel.suvparts.root.RootShell

/**
 * SuvParts runs on any Suvkernel build. Older builds lack some controls; each
 * screen checks its own files and says what this build does not have, instead
 * of the whole app refusing to open.
 */
object Detect {
    private const val KERNEL_TAG = "Suvkernel"

    /** Suvkernel for redwood is only built on this kernel line */
    private const val KERNEL_LINE = "6.18."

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
        return if (realVersion().startsWith(KERNEL_LINE)) Result.Ok else Result.NotSuvkernel(release)
    }

    private suspend fun realVersion(): String =
        RootShell.run(REAL_VERSION_CMD).out.firstOrNull().orEmpty().trim()
}

package com.suvkernel.suvparts.data

/**
 * SuvParts runs on any Suvkernel build. Older builds lack some controls; each
 * screen checks its own files and says what this build does not have, instead
 * of the whole app refusing to open.
 */
object Detect {
    private const val KERNEL_TAG = "Suvkernel"

    sealed interface Result {
        data object Ok : Result
        data object NoRoot : Result
        data class NotSuvkernel(val release: String) : Result
    }

    suspend fun check(): Result {
        val v = SysFs.readMany(listOf(Nodes.OSRELEASE))
        if (v.isEmpty()) return Result.NoRoot
        val release = v[Nodes.OSRELEASE].orEmpty().trim()
        return if (release.contains(KERNEL_TAG, ignoreCase = true)) Result.Ok else Result.NotSuvkernel(release)
    }
}

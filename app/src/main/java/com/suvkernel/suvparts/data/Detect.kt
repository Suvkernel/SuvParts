package com.suvkernel.suvparts.data

/** SuvParts only runs on Suvkernel: its controls are Suvkernel's own kernel files */
object Detect {
    private const val KERNEL_TAG = "Suvkernel"

    sealed interface Result {
        data object Ok : Result
        data object NoRoot : Result
        data class NotSuvkernel(val release: String) : Result
    }

    suspend fun check(): Result {
        val v = SysFs.readMany(listOf(Nodes.OSRELEASE, Nodes.DC_DIMMING))
        if (v.isEmpty()) return Result.NoRoot
        val release = v[Nodes.OSRELEASE].orEmpty().trim()
        // The name can be faked by any kernel; the DC dimming switch is Suvkernel's own
        val suv = release.contains(KERNEL_TAG, ignoreCase = true) && v[Nodes.DC_DIMMING] != null
        return if (suv) Result.Ok else Result.NotSuvkernel(release)
    }
}
